# Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
# SPDX-License-Identifier: LGPL-3.0-or-later
#
# Offline unit tests for the standalone out-of-process NAPA v1.1.0 -> NT4 daemon.
# Runs strictly with injected fakes (no physical cameras, no pyntcore, and no
# GPL-3.0-only napa_vision dependency required).

from __future__ import annotations

import json
import math
import subprocess
import sys
from collections.abc import Sequence
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import pytest

KIT_DIR = Path(__file__).resolve().parents[1]
if str(KIT_DIR) not in sys.path:
    sys.path.insert(0, str(KIT_DIR))

import napa_nt4_daemon as daemon_mod
from napa_nt4_daemon import (
    CovarianceClampBounds,
    CovarianceValidationError,
    DaemonConfig,
    ExposurePolicyError,
    ExposureReading,
    ManualExposurePolicy,
    NapaNt4Daemon,
    Pose3dObservation,
    ProtocolVersionMismatchError,
    PublishedFramePayload,
    TagDetection,
    VisionFrameResult,
    check_manual_exposure,
    compute_robot_capture_timestamp_sec,
    extract_wpilib_std_devs,
    filter_duplicate_tag_detections,
    load_config_from_args,
)


def make_ros_cov_flat(
    var_x: float = 0.04,
    var_y: float = 0.09,
    var_theta: float = 0.01,
    *,
    var_z: float = 0.25,
    var_rx: float = 0.5,
    var_ry: float = 0.5,
) -> list[float]:
    cov = [0.0] * 36
    cov[0] = var_x
    cov[7] = var_y
    cov[14] = var_z
    cov[21] = var_rx
    cov[28] = var_ry
    cov[35] = var_theta
    return cov


def make_ros_cov_matrix(
    var_x: float = 0.04,
    var_y: float = 0.09,
    var_theta: float = 0.01,
) -> list[list[float]]:
    flat = make_ros_cov_flat(var_x=var_x, var_y=var_y, var_theta=var_theta)
    return [flat[i : i + 6] for i in range(0, 36, 6)]


@dataclass
class FakeClock:
    times_ns: list[int]
    offset_ns: int | None = 5_000_000_000  # +5.0 s offset to robot clock
    _idx: int = 0

    def now_ns(self) -> int:
        if self._idx < len(self.times_ns):
            val = self.times_ns[self._idx]
            self._idx += 1
            return val
        return self.times_ns[-1]

    def server_time_offset_ns(self) -> int | None:
        return self.offset_ns


@dataclass
class FakeExposureController:
    reading: ExposureReading = field(
        default_factory=lambda: ExposureReading(auto_exposure_enabled=False, exposure_us=2000.0)
    )
    applied_targets: list[float] = field(default_factory=list)

    def apply_manual_exposure(self, target_exposure_us: float) -> None:
        self.applied_targets.append(target_exposure_us)
        self.reading = ExposureReading(
            auto_exposure_enabled=False,
            exposure_us=target_exposure_us,
        )

    def read_exposure(self) -> ExposureReading:
        return self.reading


@dataclass
class FakeFrameSource:
    frames: list[Any]
    _idx: int = 0

    def grab_frame(self) -> Any | None:
        if self._idx < len(self.frames):
            frame = self.frames[self._idx]
            self._idx += 1
            return frame
        return None


@dataclass
class FakeDetector:
    results: list[VisionFrameResult]
    fit_tag_edges: bool = False
    _idx: int = 0

    def process_frame(self, frame: Any, capture_timestamp_sec: float) -> VisionFrameResult:
        del frame, capture_timestamp_sec
        if self._idx < len(self.results):
            res = self.results[self._idx]
            self._idx += 1
            return res
        return self.results[-1]


@dataclass
class FakePoseSolver:
    pose_to_return: Pose3dObservation | None
    seen_tag_id_batches: list[tuple[int, ...]] = field(default_factory=list)

    def solve_pose(
        self,
        frame: Any,
        filtered_detections: Sequence[TagDetection],
        capture_timestamp_sec: float,
    ) -> Pose3dObservation | None:
        del frame, capture_timestamp_sec
        self.seen_tag_id_batches.append(tuple(det.tag_id for det in filtered_detections))
        return self.pose_to_return


@dataclass
class MockNt4Publisher:
    protocol_version: int | None = 1
    frames: list[PublishedFramePayload] = field(default_factory=list)
    heartbeats: list[int] = field(default_factory=list)
    health_updates: list[dict[str, Any]] = field(default_factory=list)
    flush_count: int = 0

    def get_protocol_version(self) -> int | None:
        return self.protocol_version

    def publish_frame(self, payload: PublishedFramePayload) -> None:
        self.frames.append(payload)

    def publish_heartbeat(self, heartbeat_seq: int) -> None:
        self.heartbeats.append(heartbeat_seq)

    def publish_health(
        self,
        *,
        exposure_locked: bool,
        fit_tag_edges: bool,
        dropped_duplicate_tags: int,
        rejected_covariance_frames: int,
    ) -> None:
        self.health_updates.append(
            {
                "exposureLocked": exposure_locked,
                "fitTagEdges": fit_tag_edges,
                "droppedDuplicateTags": dropped_duplicate_tags,
                "rejectedCovarianceFrames": rejected_covariance_frames,
            }
        )

    def flush(self) -> None:
        self.flush_count += 1


# ---------------------------------------------------------------------------
# 1. fit_tag_edges=False default & CLI/JSON configuration
# ---------------------------------------------------------------------------


def test_fit_tag_edges_defaults_false_in_config_and_cli() -> None:
    default_cfg = DaemonConfig()
    assert default_cfg.fit_tag_edges is False

    cli_cfg = load_config_from_args([])
    assert cli_cfg.fit_tag_edges is False

    example_cfg = DaemonConfig.from_json_file(KIT_DIR / "config.example.json")
    assert example_cfg.fit_tag_edges is False
    assert example_cfg.expected_protocol_version == 1


def test_fit_tag_edges_configurable_via_json_and_cli_override(tmp_path: Path) -> None:
    cfg_path = tmp_path / "custom.json"
    cfg_path.write_text(json.dumps({"fit_tag_edges": True, "camera_name": "rear"}), encoding="utf-8")

    from_json = load_config_from_args(["--config", str(cfg_path)])
    assert from_json.fit_tag_edges is True
    assert from_json.camera_name == "rear"

    cli_override_off = load_config_from_args(["--config", str(cfg_path), "--no-fit-tag-edges"])
    assert cli_override_off.fit_tag_edges is False

    cli_override_on = load_config_from_args(["--fit-tag-edges"])
    assert cli_override_on.fit_tag_edges is True


# ---------------------------------------------------------------------------
# 2. ROS 6x6 covariance conversion & NaN / Inf / negative variance rejection
# ---------------------------------------------------------------------------


def test_ros_6x6_covariance_flat_and_matrix_extract_std_x_y_theta() -> None:
    flat_cov = make_ros_cov_flat(var_x=0.04, var_y=0.25, var_theta=0.01)
    matrix_cov = make_ros_cov_matrix(var_x=0.04, var_y=0.25, var_theta=0.01)

    std_flat = extract_wpilib_std_devs(flat_cov)
    std_mat = extract_wpilib_std_devs(matrix_cov)

    assert std_flat == pytest.approx((0.2, 0.5, 0.1), rel=1e-9)
    assert std_mat == pytest.approx((0.2, 0.5, 0.1), rel=1e-9)


def test_ros_6x6_covariance_clamps_collapsed_zero_and_huge_variances() -> None:
    bounds = CovarianceClampBounds(
        min_xy_std_m=0.02,
        max_xy_std_m=3.0,
        min_theta_std_rad=0.01,
        max_theta_std_rad=1.5,
    )
    tiny_cov = make_ros_cov_flat(var_x=0.0, var_y=1e-10, var_theta=0.0)
    assert extract_wpilib_std_devs(tiny_cov, bounds=bounds) == pytest.approx((0.02, 0.02, 0.01))

    huge_cov = make_ros_cov_flat(var_x=1e4, var_y=25.0, var_theta=100.0)
    assert extract_wpilib_std_devs(huge_cov, bounds=bounds) == pytest.approx((3.0, 3.0, 1.5))


@pytest.mark.parametrize(
    ("index", "bad_value"),
    [
        (0, float("nan")),
        (7, float("nan")),
        (35, float("nan")),
        (0, float("inf")),
        (7, float("-inf")),
        (35, float("inf")),
        (0, -1e-6),
        (7, -0.04),
        (35, -0.001),
        (1, float("nan")),  # off-diagonal NaN rejected when check_all_finite=True
        (14, float("inf")),  # z-variance Inf rejected when check_all_finite=True
    ],
)
def test_ros_6x6_covariance_rejects_nan_inf_and_negative_variances(
    index: int, bad_value: float
) -> None:
    cov = make_ros_cov_flat()
    cov[index] = bad_value
    with pytest.raises(CovarianceValidationError):
        extract_wpilib_std_devs(cov)


@pytest.mark.parametrize(
    "bad_shape",
    [
        [0.0] * 35,
        [0.0] * 37,
        [[0.0] * 6 for _ in range(5)],
        [[0.0] * 5 for _ in range(6)],
        "not-a-matrix",
    ],
)
def test_ros_6x6_covariance_rejects_malformed_shapes(bad_shape: Any) -> None:
    with pytest.raises(CovarianceValidationError):
        extract_wpilib_std_devs(bad_shape)


# ---------------------------------------------------------------------------
# 3. Single-frame duplicate-tag-ID filtering
# ---------------------------------------------------------------------------


def test_filter_duplicate_tag_detections_drops_all_instances_of_duplicated_ids() -> None:
    detections = [
        TagDetection(tag_id=3),
        TagDetection(tag_id=7),
        TagDetection(tag_id=7),
        TagDetection(tag_id=11),
        TagDetection(tag_id=7),
        TagDetection(tag_id=-1),
    ]
    kept, duplicates = filter_duplicate_tag_detections(detections)

    assert tuple(d.tag_id for d in kept) == (3, 11)
    assert duplicates == (7,)


def test_filter_duplicate_tag_detections_keeps_all_unique_tags() -> None:
    detections = [TagDetection(tag_id=1), TagDetection(tag_id=2), TagDetection(tag_id=8)]
    kept, duplicates = filter_duplicate_tag_detections(detections)

    assert tuple(d.tag_id for d in kept) == (1, 2, 8)
    assert duplicates == ()


def test_daemon_rejects_frame_with_duplicate_tags_when_no_filtered_solver() -> None:
    pose = Pose3dObservation(1.2, -0.5, 0.0, 0.0, 0.0, 0.3, make_ros_cov_flat())
    detector = FakeDetector(
        results=[
            VisionFrameResult(
                detections=(TagDetection(7), TagDetection(7)),
                pose=pose,
                processing_latency_ms=4.0,
            ),
            VisionFrameResult(
                detections=(TagDetection(7), TagDetection(7), TagDetection(12)),
                pose=pose,
                processing_latency_ms=4.0,
                pose_includes_unfiltered_duplicates=True,
            ),
        ],
        fit_tag_edges=False,
    )
    pub = MockNt4Publisher()
    daemon = NapaNt4Daemon(
        DaemonConfig(),
        frame_source=FakeFrameSource(frames=["f1", "f2"]),
        detector=detector,
        exposure_controller=FakeExposureController(),
        clock=FakeClock(times_ns=[10_000_000_000, 10_020_000_000]),
        publisher=pub,
    )

    out1 = daemon.step()
    assert out1.published is False
    assert out1.filtered_duplicate_tag_ids == (7,)

    out2 = daemon.step()
    assert out2.published is False
    assert out2.filtered_duplicate_tag_ids == (7,)

    assert pub.frames == []
    assert daemon.stats.frames_rejected_duplicate_tags == 2
    assert daemon.stats.duplicate_tags_filtered == 2


def test_daemon_resolves_pose_with_filtered_tags_when_pose_solver_injected() -> None:
    contaminated_pose = Pose3dObservation(99.0, 99.0, 0.0, 0.0, 0.0, 0.0, make_ros_cov_flat())
    clean_pose = Pose3dObservation(1.5, 0.25, 0.0, 0.0, 0.0, 0.5, make_ros_cov_flat(0.04, 0.09, 0.01))
    solver = FakePoseSolver(pose_to_return=clean_pose)
    detector = FakeDetector(
        results=[
            VisionFrameResult(
                detections=(TagDetection(7), TagDetection(7), TagDetection(12)),
                pose=contaminated_pose,
                processing_latency_ms=5.0,
                pose_includes_unfiltered_duplicates=True,
            )
        ],
        fit_tag_edges=False,
    )
    pub = MockNt4Publisher()
    daemon = NapaNt4Daemon(
        DaemonConfig(camera_latency_ms=20.0),
        frame_source=FakeFrameSource(frames=["f1"]),
        detector=detector,
        exposure_controller=FakeExposureController(),
        clock=FakeClock(times_ns=[10_000_000_000]),
        publisher=pub,
        pose_solver=solver,
    )

    outcome = daemon.step()
    assert outcome.published is True
    assert outcome.filtered_duplicate_tag_ids == (7,)
    assert solver.seen_tag_id_batches == [(12,)]
    assert len(pub.frames) == 1
    assert pub.frames[0].tag_ids == (12,)
    assert pub.frames[0].pose_estimate[0] == pytest.approx(1.5)
    assert pub.frames[0].pose_estimate[1] == pytest.approx(0.25)


# ---------------------------------------------------------------------------
# 4. Fixed manual exposure enforcement
# ---------------------------------------------------------------------------


def test_manual_exposure_policy_validation() -> None:
    policy = ManualExposurePolicy(
        require_manual_exposure=True,
        target_exposure_us=2000.0,
        min_exposure_us=200.0,
        max_exposure_us=10000.0,
        tolerance_us=300.0,
        enforce_target_match=True,
    )
    assert check_manual_exposure(ExposureReading(False, 2100.0), policy).ok is True
    assert check_manual_exposure(ExposureReading(True, 2000.0), policy).ok is False
    assert check_manual_exposure(ExposureReading(False, 0.0), policy).ok is False
    assert check_manual_exposure(ExposureReading(False, float("nan")), policy).ok is False
    assert check_manual_exposure(ExposureReading(False, 12000.0), policy).ok is False
    assert check_manual_exposure(ExposureReading(False, 3000.0), policy).ok is False


def test_daemon_fails_closed_when_auto_exposure_enabled() -> None:
    pose = Pose3dObservation(1.0, 2.0, 0.0, 0.0, 0.0, 0.1, make_ros_cov_flat())
    exposure = FakeExposureController(
        reading=ExposureReading(auto_exposure_enabled=True, exposure_us=2000.0)
    )
    pub = MockNt4Publisher()
    daemon = NapaNt4Daemon(
        DaemonConfig(),
        frame_source=FakeFrameSource(frames=["f1"]),
        detector=FakeDetector(
            results=[VisionFrameResult(detections=(TagDetection(4),), pose=pose)]
        ),
        exposure_controller=exposure,
        clock=FakeClock(times_ns=[10_000_000_000]),
        publisher=pub,
    )

    outcome = daemon.step()
    assert outcome.published is False
    assert "auto-exposure" in outcome.reason
    assert pub.frames == []
    assert pub.health_updates[-1]["exposureLocked"] is False
    assert daemon.stats.frames_rejected_exposure == 1


def test_run_forever_raises_exposure_policy_error_if_startup_check_fails() -> None:
    class StuckAutoExposure:
        def apply_manual_exposure(self, target_exposure_us: float) -> None:
            del target_exposure_us

        def read_exposure(self) -> ExposureReading:
            return ExposureReading(auto_exposure_enabled=True, exposure_us=2000.0)

    daemon = NapaNt4Daemon(
        DaemonConfig(loop_sleep_sec=0.0),
        frame_source=FakeFrameSource(frames=[]),
        detector=FakeDetector(results=[VisionFrameResult(detections=())]),
        exposure_controller=StuckAutoExposure(),
        clock=FakeClock(times_ns=[10_000_000_000]),
        publisher=MockNt4Publisher(),
    )
    with pytest.raises(ExposurePolicyError):
        daemon.run_forever(max_iterations=1)


# ---------------------------------------------------------------------------
# 5. Mock NT4 publisher payloads, monotonic timestamps, and fail-closed guards
# ---------------------------------------------------------------------------


def test_mock_nt4_publisher_payload_schema_and_monotonic_counters() -> None:
    pose1 = Pose3dObservation(1.25, -0.75, 0.0, 0.01, -0.02, 0.5, make_ros_cov_flat(0.04, 0.09, 0.01))
    pose2 = Pose3dObservation(1.30, -0.70, 0.0, 0.01, -0.02, 0.52, make_ros_cov_matrix(0.01, 0.16, 0.04))

    detector = FakeDetector(
        results=[
            VisionFrameResult(
                detections=(TagDetection(14), TagDetection(5)),
                pose=pose1,
                processing_latency_ms=5.0,
            ),
            VisionFrameResult(
                detections=(TagDetection(5),),
                pose=pose2,
                processing_latency_ms=10.0,
            ),
        ],
        fit_tag_edges=False,
    )
    pub = MockNt4Publisher(protocol_version=1)
    # local_now_ns = 10.000s, 10.050s; server offset = +5.000s -> robot_now = 15.000s, 15.050s
    # total latency = 20ms + 5ms = 25ms (0.025s), then 20ms + 10ms = 30ms (0.030s)
    clock = FakeClock(times_ns=[10_000_000_000, 10_050_000_000], offset_ns=5_000_000_000)

    daemon = NapaNt4Daemon(
        DaemonConfig(camera_latency_ms=20.0),
        frame_source=FakeFrameSource(frames=["img1", "img2"]),
        detector=detector,
        exposure_controller=FakeExposureController(),
        clock=clock,
        publisher=pub,
    )

    out1 = daemon.step()
    out2 = daemon.step()

    assert out1.published is True
    assert out2.published is True
    assert len(pub.frames) == 2
    assert pub.heartbeats == [1, 2]
    assert pub.flush_count == 2

    p1, p2 = pub.frames
    assert p1.frame_seq == 1
    assert p2.frame_seq == 2
    assert p1.heartbeat_seq == 1
    assert p2.heartbeat_seq == 2

    assert p1.capture_timestamp_sec == pytest.approx(14.975, abs=1e-9)
    assert p2.capture_timestamp_sec == pytest.approx(15.020, abs=1e-9)
    assert p2.capture_timestamp_sec > p1.capture_timestamp_sec

    assert p1.tag_ids == (5, 14)  # sorted unique tag IDs
    assert p1.std_devs == pytest.approx((0.2, 0.3, 0.1), rel=1e-9)
    assert len(p1.pose_estimate) == 8
    assert p1.pose_estimate == pytest.approx((1.25, -0.75, 0.0, 0.01, -0.02, 0.5, 14.975, 2.0))
    assert len(p1.pose_with_std_devs) == 11
    assert p1.pose_with_std_devs == pytest.approx(
        (1.25, -0.75, 0.0, 0.01, -0.02, 0.5, 0.2, 0.3, 0.1, 14.975, 2.0)
    )
    assert p1.exposure_locked is True
    assert p1.latency_ms == pytest.approx(25.0)

    assert p2.std_devs == pytest.approx((0.1, 0.4, 0.2), rel=1e-9)
    assert p2.tag_ids == (5,)
    assert pub.health_updates[-1]["fitTagEdges"] is False
    assert pub.health_updates[-1]["exposureLocked"] is True


def test_daemon_rejects_bad_covariance_and_out_of_order_timestamps() -> None:
    good_pose = Pose3dObservation(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, make_ros_cov_flat())
    nan_cov = make_ros_cov_flat()
    nan_cov[0] = float("nan")
    bad_cov_pose = Pose3dObservation(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, nan_cov)
    neg_cov = make_ros_cov_flat(var_theta=-0.05)
    neg_cov_pose = Pose3dObservation(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, neg_cov)

    detector = FakeDetector(
        results=[
            VisionFrameResult(detections=(TagDetection(1),), pose=good_pose),
            VisionFrameResult(detections=(TagDetection(1),), pose=bad_cov_pose),
            VisionFrameResult(detections=(TagDetection(1),), pose=neg_cov_pose),
            # Out-of-order timestamp (earlier than frame 1):
            VisionFrameResult(detections=(TagDetection(1),), pose=good_pose),
        ]
    )
    pub = MockNt4Publisher()
    clock = FakeClock(
        times_ns=[
            10_000_000_000,  # frame 1: accepted (robot 14.975s)
            10_020_000_000,  # frame 2: NaN variance rejected
            10_040_000_000,  # frame 3: negative variance rejected
            9_990_000_000,  # frame 4: out-of-order timestamp rejected
        ],
        offset_ns=5_000_000_000,
    )
    daemon = NapaNt4Daemon(
        DaemonConfig(camera_latency_ms=25.0),
        frame_source=FakeFrameSource(frames=["f1", "f2", "f3", "f4"]),
        detector=detector,
        exposure_controller=FakeExposureController(),
        clock=clock,
        publisher=pub,
    )

    assert daemon.step().published is True
    assert daemon.step().published is False
    assert daemon.step().published is False
    out4 = daemon.step()
    assert out4.published is False
    assert "out-of-order" in out4.reason

    assert len(pub.frames) == 1
    assert daemon.frame_seq == 1
    assert daemon.stats.frames_rejected_covariance == 2
    assert daemon.stats.frames_rejected_out_of_order == 1
    assert pub.health_updates[-1]["rejectedCovarianceFrames"] == 2


def test_daemon_skips_frames_when_nt4_disconnected_and_guards_protocol_version() -> None:
    pose = Pose3dObservation(1.0, 0.0, 0.0, 0.0, 0.0, 0.0, make_ros_cov_flat())
    pub = MockNt4Publisher(protocol_version=1)
    daemon = NapaNt4Daemon(
        DaemonConfig(),
        frame_source=FakeFrameSource(frames=["f1"]),
        detector=FakeDetector(results=[VisionFrameResult(detections=(TagDetection(1),), pose=pose)]),
        exposure_controller=FakeExposureController(),
        clock=FakeClock(times_ns=[10_000_000_000], offset_ns=None),
        publisher=pub,
    )

    outcome = daemon.step()
    assert outcome.published is False
    assert daemon.stats.frames_skipped_disconnected == 1
    assert pub.frames == []
    assert pub.heartbeats == []

    # Protocol version mismatch must halt immediately.
    pub.protocol_version = 2
    with pytest.raises(ProtocolVersionMismatchError):
        daemon.step()


def test_compute_robot_capture_timestamp_rejects_disconnected_or_negative() -> None:
    assert compute_robot_capture_timestamp_sec(1_000_000_000, None, 20.0) is None
    assert compute_robot_capture_timestamp_sec(10_000_000, 0, 50.0) is None  # negative capture time
    assert compute_robot_capture_timestamp_sec(1_000_000_000, 0, float("nan")) is None
    assert compute_robot_capture_timestamp_sec(1_000_000_000, 0, -5.0) is None

    ts = compute_robot_capture_timestamp_sec(2_000_000_000, 500_000_000, 25.0)
    assert ts == pytest.approx(2.475, abs=1e-9)


def test_daemon_rejects_non_finite_pose_values() -> None:
    bad_pose = Pose3dObservation(math.nan, 0.0, 0.0, 0.0, 0.0, 0.0, make_ros_cov_flat())
    pub = MockNt4Publisher()
    daemon = NapaNt4Daemon(
        DaemonConfig(),
        frame_source=FakeFrameSource(frames=["f1"]),
        detector=FakeDetector(
            results=[VisionFrameResult(detections=(TagDetection(2),), pose=bad_pose)]
        ),
        exposure_controller=FakeExposureController(),
        clock=FakeClock(times_ns=[10_000_000_000]),
        publisher=pub,
    )

    out = daemon.step()
    assert out.published is False
    assert daemon.stats.frames_rejected_non_finite_pose == 1
    assert pub.frames == []


def test_module_has_no_top_level_gpl_napa_vision_import() -> None:
    # Confirms GPL-3.0-only napa_vision is never imported at module load time.
    assert "napa_vision" not in sys.modules
    assert hasattr(daemon_mod, "NapaNt4Daemon")


# ---------------------------------------------------------------------------
# 6. Quest 3S KeepAwake POSIX shell script verification
# ---------------------------------------------------------------------------


def test_quest3s_keepawake_script_syntax_and_dry_run() -> None:
    script = KIT_DIR / "quest3s_keepawake_setup.sh"
    syntax = subprocess.run(
        ["sh", "-n", str(script)],
        check=False,
        capture_output=True,
        text=True,
    )
    assert syntax.returncode == 0, syntax.stderr

    dry_run = subprocess.run(
        [
            "sh",
            str(script),
            "--dry-run",
            "--questnav-apk",
            "QuestNav-2027-1.0.0-beta.apk",
            "--keepawake-apk",
            "QuestNavKeepAwake.apk",
        ],
        check=False,
        capture_output=True,
        text=True,
    )
    assert dry_run.returncode == 0, dry_run.stderr
    assert "uninstall gg.QuestNav.QuestNav" in dry_run.stdout
    assert "install QuestNav-2027-1.0.0-beta.apk" in dry_run.stdout
    assert "shell svc wifi disable" in dry_run.stdout
    assert "pm grant com.questnav.keepawake android.permission.WRITE_SECURE_SETTINGS" in dry_run.stdout
    assert "am start -n com.questnav.keepawake/.MainActivity" in dry_run.stdout
