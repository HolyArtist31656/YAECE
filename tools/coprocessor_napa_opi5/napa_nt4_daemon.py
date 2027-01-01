#!/usr/bin/env python3
# Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
# SPDX-License-Identifier: LGPL-3.0-or-later
#
# LICENSING GUARDRAIL (STRICT OUT-OF-PROCESS BOUNDARY):
#   - zwatx/NAPA (v1.1.0, PyPI package `napa-vision`, module `napa_vision`) is
#     licensed under GPL-3.0-only.
#   - YAECE (`io.github.holyartist31656.yaece`) is licensed under
#     LGPL-3.0-or-later.
#   - This daemon runs strictly out-of-process on an Orange Pi 5 Pro (RK3588S)
#     vision coprocessor, communicating with the SystemCore robot controller
#     solely over standard NetworkTables 4 (NT4) topics.
#   - `napa-vision` is NEVER bundled, compiled, or linked into YAECE's Java
#     artifact or vendordep.

"""Standalone Orange Pi 5 Pro (RK3588S) NAPA v1.1.0 -> NT4 vision daemon for YAECE.

Key operational guardrails:
  1. Strict process isolation: imports optional GPL-3.0-only `napa_vision` lazily at
     runtime inside this standalone Python process; never linked into YAECE Java.
  2. `fit_tag_edges=False` by default (configurable via CLI or JSON) to avoid 4-6x
     tag-full frame latency spikes on Orange Pi 5 Pro (RK3588S).
  3. Fixed manual exposure enforcement check: fails closed if auto-exposure is active
     or exposure time is outside configured microsecond bounds.
  4. Single-frame duplicate-tag-ID filter: drops all occurrences of any AprilTag ID
     detected more than once in the same frame before pose publication.
  5. ROS 6x6 pose covariance -> WPILib/YAECE `[stdX, stdY, stdTheta]` extraction with
     strict rejection of NaN/Inf/negative variances and operational std-dev clamping.
  6. Monotonic robot-clock capture timestamps (seconds) and strictly increasing
     `frameSeq` / `heartbeatSeq` counters matching YAECE's `CoprocessorHealthMonitor`
     and `CoprocessorLinkWatchdog`.
"""

from __future__ import annotations

import argparse
import json
import logging
import math
import time
from collections import Counter
from collections.abc import Callable, Mapping, Sequence
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Protocol

LOGGER = logging.getLogger("yaece.napa_nt4_daemon")

DEFAULT_PROTOCOL_VERSION = 1
DEFAULT_TABLE_PATH = "yaece/perception"
DEFAULT_CAMERA_NAME = "front_apriltag"
DEFAULT_TAG_FAMILY = "tag36h11"
DEFAULT_TAG_SIZE_M = 0.1651  # 6.5 inch FRC AprilTag


class CovarianceValidationError(ValueError):
    """Raised when a ROS 6x6 covariance matrix is malformed or has invalid variances."""


class ExposurePolicyError(RuntimeError):
    """Raised when camera exposure violates the fixed manual exposure policy."""


class ProtocolVersionMismatchError(RuntimeError):
    """Raised when the robot NT4 server advertises an unsupported protocol version."""


@dataclass(frozen=True, slots=True)
class CovarianceClampBounds:
    """Operational std-dev clamp bounds for WPILib/YAECE vision pose fusion."""

    min_xy_std_m: float = 0.01
    max_xy_std_m: float = 5.0
    min_theta_std_rad: float = 0.005
    max_theta_std_rad: float = math.pi

    def __post_init__(self) -> None:
        for name, value in (
            ("min_xy_std_m", self.min_xy_std_m),
            ("max_xy_std_m", self.max_xy_std_m),
            ("min_theta_std_rad", self.min_theta_std_rad),
            ("max_theta_std_rad", self.max_theta_std_rad),
        ):
            if not math.isfinite(value) or value <= 0.0:
                raise ValueError(f"{name} must be finite and > 0, got {value!r}")
        if self.min_xy_std_m > self.max_xy_std_m:
            raise ValueError("min_xy_std_m must be <= max_xy_std_m")
        if self.min_theta_std_rad > self.max_theta_std_rad:
            raise ValueError("min_theta_std_rad must be <= max_theta_std_rad")


@dataclass(frozen=True, slots=True)
class ManualExposurePolicy:
    """Fixed manual exposure enforcement policy for motion-blur-free AprilTag capture."""

    require_manual_exposure: bool = True
    target_exposure_us: float = 2000.0
    min_exposure_us: float = 100.0
    max_exposure_us: float = 15000.0
    tolerance_us: float = 500.0
    enforce_target_match: bool = False

    def __post_init__(self) -> None:
        for name, value in (
            ("target_exposure_us", self.target_exposure_us),
            ("min_exposure_us", self.min_exposure_us),
            ("max_exposure_us", self.max_exposure_us),
        ):
            if not math.isfinite(value) or value <= 0.0:
                raise ValueError(f"{name} must be finite and > 0, got {value!r}")
        if not math.isfinite(self.tolerance_us) or self.tolerance_us < 0.0:
            raise ValueError(f"tolerance_us must be finite and >= 0, got {self.tolerance_us!r}")
        if self.min_exposure_us > self.max_exposure_us:
            raise ValueError("min_exposure_us must be <= max_exposure_us")
        if not (self.min_exposure_us <= self.target_exposure_us <= self.max_exposure_us):
            raise ValueError("target_exposure_us must be within [min_exposure_us, max_exposure_us]")


@dataclass(frozen=True, slots=True)
class ExposureReading:
    """Current camera exposure state reported by the capture driver."""

    auto_exposure_enabled: bool
    exposure_us: float


@dataclass(frozen=True, slots=True)
class ExposureCheckResult:
    """Result of validating a camera exposure reading against ManualExposurePolicy."""

    ok: bool
    reason: str
    reading: ExposureReading | None = None


@dataclass(frozen=True, slots=True)
class DaemonConfig:
    """Configuration for the standalone NAPA v1.1.0 -> NT4 coprocessor daemon."""

    team_number: int | None = None
    server_address: str = "127.0.0.1"
    client_name: str = "yaece-napa-opi5"
    table_path: str = DEFAULT_TABLE_PATH
    camera_name: str = DEFAULT_CAMERA_NAME
    expected_protocol_version: int = DEFAULT_PROTOCOL_VERSION
    # Default False to prevent 4-6x tag-full frame spikes on RK3588S (Orange Pi 5 Pro).
    fit_tag_edges: bool = False
    tag_family: str = DEFAULT_TAG_FAMILY
    tag_size_m: float = DEFAULT_TAG_SIZE_M
    camera_latency_ms: float = 25.0
    calibration_path: Path | None = None
    tag_layout_path: Path | None = None
    device_index: int = 0
    exposure_policy: ManualExposurePolicy = field(default_factory=ManualExposurePolicy)
    covariance_bounds: CovarianceClampBounds = field(default_factory=CovarianceClampBounds)
    strict_all_covariance_finite: bool = True
    publish_heartbeat: bool = True
    loop_sleep_sec: float = 0.002

    def __post_init__(self) -> None:
        if self.team_number is not None and self.team_number <= 0:
            raise ValueError(f"team_number must be > 0, got {self.team_number!r}")
        if not self.table_path.strip():
            raise ValueError("table_path must not be empty")
        if not self.camera_name.strip():
            raise ValueError("camera_name must not be empty")
        if self.expected_protocol_version < 1:
            raise ValueError("expected_protocol_version must be >= 1")
        if not math.isfinite(self.tag_size_m) or self.tag_size_m <= 0.0:
            raise ValueError("tag_size_m must be finite and > 0")
        if not math.isfinite(self.camera_latency_ms) or self.camera_latency_ms < 0.0:
            raise ValueError("camera_latency_ms must be finite and >= 0")
        if self.device_index < 0:
            raise ValueError("device_index must be >= 0")
        if not math.isfinite(self.loop_sleep_sec) or self.loop_sleep_sec < 0.0:
            raise ValueError("loop_sleep_sec must be finite and >= 0")

    @classmethod
    def from_mapping(cls, data: Mapping[str, Any]) -> DaemonConfig:
        """Builds a validated DaemonConfig from a JSON-compatible dictionary."""
        if not isinstance(data, Mapping):
            raise TypeError("Configuration root must be a JSON object")

        exposure_raw = data.get("exposure_policy", {})
        if not isinstance(exposure_raw, Mapping):
            raise TypeError("exposure_policy must be a JSON object")
        exposure_policy = ManualExposurePolicy(
            require_manual_exposure=_expect_bool(
                exposure_raw.get("require_manual_exposure", True),
                "exposure_policy.require_manual_exposure",
            ),
            target_exposure_us=_expect_float(
                exposure_raw.get("target_exposure_us", 2000.0),
                "exposure_policy.target_exposure_us",
            ),
            min_exposure_us=_expect_float(
                exposure_raw.get("min_exposure_us", 100.0),
                "exposure_policy.min_exposure_us",
            ),
            max_exposure_us=_expect_float(
                exposure_raw.get("max_exposure_us", 15000.0),
                "exposure_policy.max_exposure_us",
            ),
            tolerance_us=_expect_float(
                exposure_raw.get("tolerance_us", 500.0),
                "exposure_policy.tolerance_us",
            ),
            enforce_target_match=_expect_bool(
                exposure_raw.get("enforce_target_match", False),
                "exposure_policy.enforce_target_match",
            ),
        )

        bounds_raw = data.get("covariance_bounds", {})
        if not isinstance(bounds_raw, Mapping):
            raise TypeError("covariance_bounds must be a JSON object")
        covariance_bounds = CovarianceClampBounds(
            min_xy_std_m=_expect_float(
                bounds_raw.get("min_xy_std_m", 0.01),
                "covariance_bounds.min_xy_std_m",
            ),
            max_xy_std_m=_expect_float(
                bounds_raw.get("max_xy_std_m", 5.0),
                "covariance_bounds.max_xy_std_m",
            ),
            min_theta_std_rad=_expect_float(
                bounds_raw.get("min_theta_std_rad", 0.005),
                "covariance_bounds.min_theta_std_rad",
            ),
            max_theta_std_rad=_expect_float(
                bounds_raw.get("max_theta_std_rad", math.pi),
                "covariance_bounds.max_theta_std_rad",
            ),
        )

        team_raw = data.get("team_number")
        team_number = None if team_raw is None else _expect_int(team_raw, "team_number")

        cal_raw = data.get("calibration_path")
        calibration_path = None if cal_raw is None else Path(str(cal_raw))

        layout_raw = data.get("tag_layout_path")
        tag_layout_path = None if layout_raw is None else Path(str(layout_raw))

        return cls(
            team_number=team_number,
            server_address=str(data.get("server_address", "127.0.0.1")),
            client_name=str(data.get("client_name", "yaece-napa-opi5")),
            table_path=str(data.get("table_path", DEFAULT_TABLE_PATH)),
            camera_name=str(data.get("camera_name", DEFAULT_CAMERA_NAME)),
            expected_protocol_version=_expect_int(
                data.get("expected_protocol_version", DEFAULT_PROTOCOL_VERSION),
                "expected_protocol_version",
            ),
            fit_tag_edges=_expect_bool(data.get("fit_tag_edges", False), "fit_tag_edges"),
            tag_family=str(data.get("tag_family", DEFAULT_TAG_FAMILY)),
            tag_size_m=_expect_float(data.get("tag_size_m", DEFAULT_TAG_SIZE_M), "tag_size_m"),
            camera_latency_ms=_expect_float(
                data.get("camera_latency_ms", 25.0), "camera_latency_ms"
            ),
            calibration_path=calibration_path,
            tag_layout_path=tag_layout_path,
            device_index=_expect_int(data.get("device_index", 0), "device_index"),
            exposure_policy=exposure_policy,
            covariance_bounds=covariance_bounds,
            strict_all_covariance_finite=_expect_bool(
                data.get("strict_all_covariance_finite", True),
                "strict_all_covariance_finite",
            ),
            publish_heartbeat=_expect_bool(
                data.get("publish_heartbeat", True), "publish_heartbeat"
            ),
            loop_sleep_sec=_expect_float(data.get("loop_sleep_sec", 0.002), "loop_sleep_sec"),
        )

    @classmethod
    def from_json_file(cls, path: Path) -> DaemonConfig:
        """Loads and validates a DaemonConfig from a JSON file."""
        with path.open("r", encoding="utf-8") as handle:
            raw = json.load(handle)
        if not isinstance(raw, dict):
            raise TypeError(f"Expected JSON object in {path}")
        return cls.from_mapping(raw)


@dataclass(frozen=True, slots=True)
class TagDetection:
    """Single AprilTag detection within a camera frame."""

    tag_id: int
    decision_margin: float = 0.0
    hamming: int = 0
    corners: tuple[tuple[float, float], ...] | None = None


@dataclass(frozen=True, slots=True)
class Pose3dObservation:
    """3D field-frame robot pose and ROS 6x6 pose covariance from NAPA."""

    x_m: float
    y_m: float
    z_m: float
    roll_rad: float
    pitch_rad: float
    yaw_rad: float
    covariance_6x6: Sequence[float] | Sequence[Sequence[float]]

    def has_finite_pose(self) -> bool:
        """Returns True iff all 6 pose components are finite floats."""
        return all(
            math.isfinite(val)
            for val in (
                self.x_m,
                self.y_m,
                self.z_m,
                self.roll_rad,
                self.pitch_rad,
                self.yaw_rad,
            )
        )


@dataclass(frozen=True, slots=True)
class VisionFrameResult:
    """Output of running AprilTag detection and optional pose solve on one frame."""

    detections: tuple[TagDetection, ...]
    pose: Pose3dObservation | None = None
    processing_latency_ms: float = 0.0
    pose_includes_unfiltered_duplicates: bool = True


@dataclass(frozen=True, slots=True)
class PublishedFramePayload:
    """Validated, finite NT4 payload published to YAECE vision consumers.

    Schema (all coordinates in WPILib 2027 center-origin field meters/radians,
    capture timestamp in SystemCore robot-clock seconds):
      - `poseEstimate` (`double[8]`):
          `[x_m, y_m, z_m, roll_rad, pitch_rad, yaw_rad, capture_timestamp_sec, tag_count]`
      - `stdDevs` (`double[3]`):
          `[stdX_m, stdY_m, stdTheta_rad]`
      - `poseWithStdDevs` (`double[11]`):
          `[x_m, y_m, z_m, roll_rad, pitch_rad, yaw_rad, stdX_m, stdY_m, stdTheta_rad,
            capture_timestamp_sec, tag_count]`
      - `tagIds` (`int[]`): sorted accepted non-duplicate AprilTag IDs
      - `captureTimestampSec` (`double`): monotonic robot-clock capture time (seconds)
      - `frameSeq` (`int`): strictly monotonic camera frame counter (1, 2, 3, ...)
      - `heartbeatSeq` (`int`): strictly monotonic heartbeat counter for
        `CoprocessorHealthMonitor` / `CoprocessorLinkWatchdog`
      - `exposureLocked` (`bool`): fixed manual exposure check passed
      - `latencyMs` (`double`): total camera + processing latency in milliseconds
    """

    frame_seq: int
    heartbeat_seq: int
    capture_timestamp_sec: float
    pose_estimate: tuple[float, ...]
    std_devs: tuple[float, float, float]
    pose_with_std_devs: tuple[float, ...]
    tag_ids: tuple[int, ...]
    exposure_locked: bool
    latency_ms: float


@dataclass(frozen=True, slots=True)
class FrameStepOutcome:
    """Diagnostic outcome returned by `NapaNt4Daemon.step()`."""

    published: bool
    reason: str
    payload: PublishedFramePayload | None = None
    filtered_duplicate_tag_ids: tuple[int, ...] = ()


@dataclass(slots=True)
class DaemonStats:
    """Runtime counters for diagnostics and unit test assertions."""

    frames_grabbed: int = 0
    frames_published: int = 0
    frames_skipped_empty: int = 0
    frames_skipped_disconnected: int = 0
    frames_rejected_exposure: int = 0
    frames_rejected_out_of_order: int = 0
    frames_rejected_duplicate_tags: int = 0
    frames_rejected_covariance: int = 0
    frames_rejected_non_finite_pose: int = 0
    duplicate_tags_filtered: int = 0


class ClockSource(Protocol):
    """Injectable NT4 / monotonic clock source (nanoseconds)."""

    def now_ns(self) -> int: ...

    def server_time_offset_ns(self) -> int | None: ...


class ExposureController(Protocol):
    """Injectable camera manual-exposure controller and readback interface."""

    def apply_manual_exposure(self, target_exposure_us: float) -> None: ...

    def read_exposure(self) -> ExposureReading: ...


class FrameSource(Protocol):
    """Injectable camera frame capture source."""

    def grab_frame(self) -> Any | None: ...


class AprilTagDetector(Protocol):
    """Injectable AprilTag detector / processor interface."""

    @property
    def fit_tag_edges(self) -> bool: ...

    def process_frame(self, frame: Any, capture_timestamp_sec: float) -> VisionFrameResult: ...


class PoseSolver(Protocol):
    """Optional injectable pose re-solver invoked strictly on duplicate-filtered tags."""

    def solve_pose(
        self,
        frame: Any,
        filtered_detections: Sequence[TagDetection],
        capture_timestamp_sec: float,
    ) -> Pose3dObservation | None: ...


class Nt4Publisher(Protocol):
    """Injectable NT4 publisher interface (mockable without `pyntcore`)."""

    def get_protocol_version(self) -> int | None: ...

    def publish_frame(self, payload: PublishedFramePayload) -> None: ...

    def publish_heartbeat(self, heartbeat_seq: int) -> None: ...

    def publish_health(
        self,
        *,
        exposure_locked: bool,
        fit_tag_edges: bool,
        dropped_duplicate_tags: int,
        rejected_covariance_frames: int,
    ) -> None: ...

    def flush(self) -> None: ...


def _expect_bool(value: Any, name: str) -> bool:
    if not isinstance(value, bool):
        raise TypeError(f"{name} must be a boolean, got {type(value).__name__}")
    return value


def _expect_int(value: Any, name: str) -> int:
    if isinstance(value, bool) or not isinstance(value, int):
        raise TypeError(f"{name} must be an integer, got {type(value).__name__}")
    return value


def _expect_float(value: Any, name: str) -> float:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise TypeError(f"{name} must be a number, got {type(value).__name__}")
    return float(value)


def _flatten_ros_6x6_covariance(
    covariance: Sequence[float] | Sequence[Sequence[float]],
) -> list[float]:
    """Validates and flattens a ROS 6x6 covariance (flat 36 or nested 6x6) into 36 floats."""
    if isinstance(covariance, (str, bytes)):
        raise CovarianceValidationError("covariance must be a 36-element or 6x6 numeric sequence")

    try:
        length = len(covariance)
    except TypeError as exc:
        raise CovarianceValidationError("covariance must be a sized sequence") from exc

    if length == 36:
        flat: list[float] = []
        for idx, item in enumerate(covariance):
            if isinstance(item, bool) or not isinstance(item, (int, float)):
                raise CovarianceValidationError(
                    f"covariance[{idx}] must be numeric, got {type(item).__name__}"
                )
            flat.append(float(item))
        return flat

    if length == 6:
        flat = []
        for row_idx, row in enumerate(covariance):
            if isinstance(row, (str, bytes)):
                raise CovarianceValidationError(f"covariance row {row_idx} must be a 6-element row")
            try:
                row_len = len(row)  # type: ignore[arg-type]
            except TypeError as exc:
                raise CovarianceValidationError(
                    f"covariance row {row_idx} must be a 6-element sequence"
                ) from exc
            if row_len != 6:
                raise CovarianceValidationError(
                    f"covariance row {row_idx} must have length 6, got {row_len}"
                )
            for col_idx, item in enumerate(row):  # type: ignore[union-attr]
                if isinstance(item, bool) or not isinstance(item, (int, float)):
                    raise CovarianceValidationError(
                        f"covariance[{row_idx}][{col_idx}] must be numeric, "
                        f"got {type(item).__name__}"
                    )
                flat.append(float(item))
        return flat

    raise CovarianceValidationError(
        f"ROS 6x6 covariance must have 36 elements or shape 6x6, got length {length}"
    )


def extract_wpilib_std_devs(
    covariance: Sequence[float] | Sequence[Sequence[float]],
    bounds: CovarianceClampBounds = CovarianceClampBounds(),
    *,
    check_all_finite: bool = True,
) -> tuple[float, float, float]:
    """Converts a ROS 6x6 pose covariance into clamped WPILib/YAECE `[stdX, stdY, stdTheta]`.

    ROS `geometry_msgs/PoseWithCovariance` uses row-major order `[x, y, z, rx, ry, rz]`:
      - `var_x`     = `cov[0]`  (`cov[0][0]`), units m^2
      - `var_y`     = `cov[7]`  (`cov[1][1]`), units m^2
      - `var_theta` = `cov[35]` (`cov[5][5]`), units rad^2 (yaw about Z)

    Rejects `NaN`, `+/-Inf`, and strictly negative diagonal variances (`< 0.0`) with
    `CovarianceValidationError` so poisoned covariance matrices never reach WPILib's
    pose estimator. Valid finite non-negative variances are square-rooted and clamped to
    `bounds` to guard against singular zero-variance or unbounded std-dev spikes.
    """
    flat = _flatten_ros_6x6_covariance(covariance)

    if check_all_finite:
        for idx, value in enumerate(flat):
            if not math.isfinite(value):
                raise CovarianceValidationError(
                    f"Non-finite covariance entry at flat index {idx}: {value!r}"
                )

    diag_entries = (
        ("var_x (index 0)", flat[0]),
        ("var_y (index 7)", flat[7]),
        ("var_theta (index 35)", flat[35]),
    )
    for label, var in diag_entries:
        if not math.isfinite(var):
            raise CovarianceValidationError(f"Non-finite diagonal variance {label}: {var!r}")
        if var < 0.0:
            raise CovarianceValidationError(f"Negative diagonal variance {label}: {var!r}")

    std_x = _clamp(math.sqrt(flat[0]), bounds.min_xy_std_m, bounds.max_xy_std_m)
    std_y = _clamp(math.sqrt(flat[7]), bounds.min_xy_std_m, bounds.max_xy_std_m)
    std_theta = _clamp(math.sqrt(flat[35]), bounds.min_theta_std_rad, bounds.max_theta_std_rad)
    return (std_x, std_y, std_theta)


def _clamp(value: float, low: float, high: float) -> float:
    return max(low, min(high, value))


def filter_duplicate_tag_detections(
    detections: Sequence[TagDetection],
) -> tuple[tuple[TagDetection, ...], tuple[int, ...]]:
    """Filters out any AprilTag ID appearing more than once in a single frame.

    When a single camera frame contains duplicate IDs (for example from a reflection,
    duplicate field print artifact, or false decode), every occurrence of that ID is
    dropped fail-closed because the daemon cannot know which detection is physical.
    Negative tag IDs are also dropped.

    Returns:
      `(kept_detections, sorted_duplicate_tag_ids)`
    """
    valid_non_negative = [det for det in detections if det.tag_id >= 0]
    counts = Counter(det.tag_id for det in valid_non_negative)
    duplicate_ids = tuple(sorted(tag_id for tag_id, count in counts.items() if count > 1))
    duplicate_set = set(duplicate_ids)
    kept = tuple(det for det in valid_non_negative if det.tag_id not in duplicate_set)
    return kept, duplicate_ids


def check_manual_exposure(
    reading: ExposureReading,
    policy: ManualExposurePolicy,
) -> ExposureCheckResult:
    """Verifies that camera exposure satisfies the fixed manual exposure policy."""
    if policy.require_manual_exposure and reading.auto_exposure_enabled:
        return ExposureCheckResult(
            ok=False,
            reason="auto-exposure is enabled; fixed manual exposure is required",
            reading=reading,
        )
    if not math.isfinite(reading.exposure_us) or reading.exposure_us <= 0.0:
        return ExposureCheckResult(
            ok=False,
            reason=f"exposure_us must be finite and > 0, got {reading.exposure_us!r}",
            reading=reading,
        )
    if not (policy.min_exposure_us <= reading.exposure_us <= policy.max_exposure_us):
        return ExposureCheckResult(
            ok=False,
            reason=(
                f"exposure_us={reading.exposure_us:.1f} outside allowed bounds "
                f"[{policy.min_exposure_us:.1f}, {policy.max_exposure_us:.1f}]"
            ),
            reading=reading,
        )
    if policy.enforce_target_match:
        drift = abs(reading.exposure_us - policy.target_exposure_us)
        if drift > policy.tolerance_us:
            return ExposureCheckResult(
                ok=False,
                reason=(
                    f"exposure_us={reading.exposure_us:.1f} deviates from target "
                    f"{policy.target_exposure_us:.1f} by {drift:.1f} us "
                    f"(max tolerance {policy.tolerance_us:.1f} us)"
                ),
                reading=reading,
            )
    return ExposureCheckResult(ok=True, reason="", reading=reading)


def compute_robot_capture_timestamp_sec(
    local_now_ns: int,
    server_time_offset_ns: int | None,
    total_latency_ms: float,
) -> float | None:
    """Computes capture timestamp in SystemCore robot-clock seconds.

    Follows `docs/COPROCESSOR_WIRE_PROTOCOL.md`:
      `capture_sec = (ntcore_now_ns + server_time_offset_ns) * 1e-9 - latency_sec`
    Returns `None` if `server_time_offset_ns` is `None` (disconnected from robot) or if
    the resulting timestamp is non-finite or negative. Never falls back to `time.time()`.
    """
    if server_time_offset_ns is None:
        return None
    if not math.isfinite(total_latency_ms) or total_latency_ms < 0.0:
        return None
    capture_sec = (local_now_ns + server_time_offset_ns) * 1e-9 - (total_latency_ms * 1e-3)
    if not math.isfinite(capture_sec) or capture_sec < 0.0:
        return None
    return capture_sec


class NapaNt4Daemon:
    """Out-of-process NAPA v1.1.0 -> NT4 vision publisher with injectable boundaries."""

    def __init__(
        self,
        config: DaemonConfig,
        *,
        frame_source: FrameSource,
        detector: AprilTagDetector,
        exposure_controller: ExposureController,
        clock: ClockSource,
        publisher: Nt4Publisher,
        pose_solver: PoseSolver | None = None,
    ) -> None:
        self.config = config
        self._frame_source = frame_source
        self._detector = detector
        self._exposure_controller = exposure_controller
        self._clock = clock
        self._publisher = publisher
        self._pose_solver = pose_solver

        self._frame_seq = 0
        self._heartbeat_seq = 0
        self._last_published_timestamp_sec: float | None = None
        self.stats = DaemonStats()

    @property
    def frame_seq(self) -> int:
        return self._frame_seq

    @property
    def heartbeat_seq(self) -> int:
        return self._heartbeat_seq

    @property
    def last_published_timestamp_sec(self) -> float | None:
        return self._last_published_timestamp_sec

    def configure_camera_exposure(self) -> ExposureCheckResult:
        """Applies target manual exposure and verifies driver readback."""
        policy = self.config.exposure_policy
        if policy.require_manual_exposure:
            self._exposure_controller.apply_manual_exposure(policy.target_exposure_us)
        return self.check_exposure()

    def check_exposure(self) -> ExposureCheckResult:
        """Reads current camera exposure and validates against ManualExposurePolicy."""
        try:
            reading = self._exposure_controller.read_exposure()
        except Exception as exc:  # noqa: BLE001 - fail closed on driver readback error
            return ExposureCheckResult(
                ok=False,
                reason=f"failed to read camera exposure: {exc}",
                reading=None,
            )
        return check_manual_exposure(reading, self.config.exposure_policy)

    def verify_protocol_version(self) -> None:
        """Raises ProtocolVersionMismatchError if robot advertises a mismatched version."""
        remote_version = self._publisher.get_protocol_version()
        if remote_version is not None and remote_version != self.config.expected_protocol_version:
            raise ProtocolVersionMismatchError(
                f"Robot published protocolVersion={remote_version}, "
                f"expected {self.config.expected_protocol_version}"
            )

    def step(self) -> FrameStepOutcome:
        """Executes one grab -> exposure check -> detect -> filter -> publish cycle."""
        self.verify_protocol_version()

        exposure_result = self.check_exposure()
        if not exposure_result.ok:
            self.stats.frames_rejected_exposure += 1
            self._publish_health(exposure_locked=False)
            self._publisher.flush()
            return FrameStepOutcome(published=False, reason=exposure_result.reason)

        frame = self._frame_source.grab_frame()
        if frame is None:
            self.stats.frames_skipped_empty += 1
            return FrameStepOutcome(published=False, reason="no camera frame available")
        self.stats.frames_grabbed += 1

        local_now_ns = self._clock.now_ns()
        offset_ns = self._clock.server_time_offset_ns()
        preliminary_ts = compute_robot_capture_timestamp_sec(
            local_now_ns=local_now_ns,
            server_time_offset_ns=offset_ns,
            total_latency_ms=self.config.camera_latency_ms,
        )
        if preliminary_ts is None:
            self.stats.frames_skipped_disconnected += 1
            return FrameStepOutcome(
                published=False,
                reason="NT4 server time offset unavailable or invalid capture timestamp",
            )

        vision_result = self._detector.process_frame(frame, preliminary_ts)
        processing_ms = vision_result.processing_latency_ms
        if not math.isfinite(processing_ms) or processing_ms < 0.0:
            processing_ms = 0.0
        total_latency_ms = self.config.camera_latency_ms + processing_ms

        capture_ts = compute_robot_capture_timestamp_sec(
            local_now_ns=local_now_ns,
            server_time_offset_ns=offset_ns,
            total_latency_ms=total_latency_ms,
        )
        if capture_ts is None:
            self.stats.frames_skipped_disconnected += 1
            return FrameStepOutcome(
                published=False,
                reason="computed capture timestamp is invalid or negative",
            )

        if self.config.publish_heartbeat:
            self._heartbeat_seq += 1
            self._publisher.publish_heartbeat(self._heartbeat_seq)

        kept_detections, duplicate_ids = filter_duplicate_tag_detections(vision_result.detections)
        if duplicate_ids:
            self.stats.duplicate_tags_filtered += len(duplicate_ids)

        if not kept_detections:
            if duplicate_ids:
                self.stats.frames_rejected_duplicate_tags += 1
                reason = f"all detections dropped due to duplicate tag IDs: {list(duplicate_ids)}"
            else:
                reason = "no AprilTag detections in frame"
            self._publish_health(exposure_locked=True)
            self._publisher.flush()
            return FrameStepOutcome(
                published=False,
                reason=reason,
                filtered_duplicate_tag_ids=duplicate_ids,
            )

        pose = vision_result.pose
        if duplicate_ids:
            if self._pose_solver is not None:
                pose = self._pose_solver.solve_pose(frame, kept_detections, capture_ts)
            elif vision_result.pose_includes_unfiltered_duplicates:
                self.stats.frames_rejected_duplicate_tags += 1
                self._publish_health(exposure_locked=True)
                self._publisher.flush()
                return FrameStepOutcome(
                    published=False,
                    reason=(
                        f"pose contaminated by duplicate tag IDs {list(duplicate_ids)} "
                        "and no filtered pose_solver was provided"
                    ),
                    filtered_duplicate_tag_ids=duplicate_ids,
                )

        if pose is None:
            self._publish_health(exposure_locked=True)
            self._publisher.flush()
            return FrameStepOutcome(
                published=False,
                reason="detector returned no 3D pose estimate",
                filtered_duplicate_tag_ids=duplicate_ids,
            )

        if not pose.has_finite_pose():
            self.stats.frames_rejected_non_finite_pose += 1
            self._publish_health(exposure_locked=True)
            self._publisher.flush()
            return FrameStepOutcome(
                published=False,
                reason="non-finite pose component rejected",
                filtered_duplicate_tag_ids=duplicate_ids,
            )

        try:
            std_devs = extract_wpilib_std_devs(
                pose.covariance_6x6,
                bounds=self.config.covariance_bounds,
                check_all_finite=self.config.strict_all_covariance_finite,
            )
        except CovarianceValidationError as exc:
            self.stats.frames_rejected_covariance += 1
            self._publish_health(exposure_locked=True)
            self._publisher.flush()
            return FrameStepOutcome(
                published=False,
                reason=f"invalid covariance rejected: {exc}",
                filtered_duplicate_tag_ids=duplicate_ids,
            )

        if (
            self._last_published_timestamp_sec is not None
            and capture_ts <= self._last_published_timestamp_sec
        ):
            self.stats.frames_rejected_out_of_order += 1
            self._publish_health(exposure_locked=True)
            self._publisher.flush()
            return FrameStepOutcome(
                published=False,
                reason=(
                    f"out-of-order capture timestamp {capture_ts:.6f} <= "
                    f"last {self._last_published_timestamp_sec:.6f}"
                ),
                filtered_duplicate_tag_ids=duplicate_ids,
            )

        self._frame_seq += 1
        self._last_published_timestamp_sec = capture_ts
        tag_ids = tuple(sorted(det.tag_id for det in kept_detections))
        tag_count = float(len(tag_ids))

        pose_estimate = (
            pose.x_m,
            pose.y_m,
            pose.z_m,
            pose.roll_rad,
            pose.pitch_rad,
            pose.yaw_rad,
            capture_ts,
            tag_count,
        )
        pose_with_std_devs = (
            pose.x_m,
            pose.y_m,
            pose.z_m,
            pose.roll_rad,
            pose.pitch_rad,
            pose.yaw_rad,
            std_devs[0],
            std_devs[1],
            std_devs[2],
            capture_ts,
            tag_count,
        )

        payload = PublishedFramePayload(
            frame_seq=self._frame_seq,
            heartbeat_seq=self._heartbeat_seq,
            capture_timestamp_sec=capture_ts,
            pose_estimate=pose_estimate,
            std_devs=std_devs,
            pose_with_std_devs=pose_with_std_devs,
            tag_ids=tag_ids,
            exposure_locked=True,
            latency_ms=total_latency_ms,
        )

        self._publisher.publish_frame(payload)
        self._publish_health(exposure_locked=True)
        self._publisher.flush()
        self.stats.frames_published += 1
        return FrameStepOutcome(
            published=True,
            reason="",
            payload=payload,
            filtered_duplicate_tag_ids=duplicate_ids,
        )

    def run_forever(self, *, max_iterations: int | None = None) -> None:
        """Runs the daemon loop until interrupted or `max_iterations` is reached."""
        exposure_init = self.configure_camera_exposure()
        if not exposure_init.ok:
            raise ExposurePolicyError(
                f"Startup manual exposure check failed: {exposure_init.reason}"
            )

        iterations = 0
        while max_iterations is None or iterations < max_iterations:
            self.step()
            iterations += 1
            if self.config.loop_sleep_sec > 0.0:
                time.sleep(self.config.loop_sleep_sec)

    def _publish_health(self, *, exposure_locked: bool) -> None:
        self._publisher.publish_health(
            exposure_locked=exposure_locked,
            fit_tag_edges=self._detector.fit_tag_edges,
            dropped_duplicate_tags=self.stats.duplicate_tags_filtered,
            rejected_covariance_frames=self.stats.frames_rejected_covariance,
        )


# ---------------------------------------------------------------------------
# Concrete runtime adapters (lazy imports; only loaded on Orange Pi 5 Pro)
# ---------------------------------------------------------------------------


class NapaVisionDetectorAdapter:
    """Lazy runtime wrapper around optional GPL-3.0-only `napa_vision` (v1.1.0).

    Never imported during unit tests or inside YAECE's Java artifact.
    """

    def __init__(self, config: DaemonConfig) -> None:
        try:
            import napa_vision  # type: ignore[import-not-found]
        except ImportError as exc:
            raise ImportError(
                "Optional out-of-process dependency `napa-vision` (GPL-3.0-only) is not "
                "installed. Install it on the Orange Pi 5 Pro coprocessor only: "
                "`pip install 'napa-vision[opencv]==1.1.0'`."
            ) from exc

        self._fit_tag_edges = config.fit_tag_edges
        self._napa = napa_vision

        if config.calibration_path is None or config.tag_layout_path is None:
            self._detector = napa_vision.NapaDetector(
                family=config.tag_family,
                fit_tag_edges=config.fit_tag_edges,
            )
            self._processor = None
        else:
            calibration = napa_vision.load_calibration_data(str(config.calibration_path))
            with config.tag_layout_path.open("r", encoding="utf-8") as handle:
                layout = json.load(handle)
            self._processor = napa_vision.VisionProcessor(
                calibration=calibration,
                tag_size_m=config.tag_size_m,
                tag_layout=layout,
                fit_tag_edges=config.fit_tag_edges,
            )
            self._detector = None

    @property
    def fit_tag_edges(self) -> bool:
        return self._fit_tag_edges

    def process_frame(self, frame: Any, capture_timestamp_sec: float) -> VisionFrameResult:
        start_ns = time.monotonic_ns()
        if self._processor is not None:
            raw_result = self._processor.process(frame, timestamp=capture_timestamp_sec)
            raw_tags = getattr(raw_result, "detections", getattr(raw_result, "tags", ()))
            detections = tuple(
                TagDetection(
                    tag_id=int(tag.tag_id),
                    decision_margin=float(getattr(tag, "decision_margin", 0.0)),
                    hamming=int(getattr(tag, "hamming", 0)),
                )
                for tag in raw_tags
            )
            pose = _convert_napa_pose(getattr(raw_result, "pose", None))
        else:
            raw_tags = self._detector.detect(frame)
            detections = tuple(
                TagDetection(
                    tag_id=int(tag.tag_id),
                    decision_margin=float(getattr(tag, "decision_margin", 0.0)),
                    hamming=int(getattr(tag, "hamming", 0)),
                )
                for tag in raw_tags
            )
            pose = None

        elapsed_ms = (time.monotonic_ns() - start_ns) * 1e-6
        return VisionFrameResult(
            detections=detections,
            pose=pose,
            processing_latency_ms=elapsed_ms,
            pose_includes_unfiltered_duplicates=True,
        )


def _convert_napa_pose(raw_pose: Any) -> Pose3dObservation | None:
    if raw_pose is None:
        return None
    cov = getattr(raw_pose, "covariance", None)
    if cov is None:
        return None
    if hasattr(cov, "tolist"):
        cov = cov.tolist()
    return Pose3dObservation(
        x_m=float(raw_pose.x),
        y_m=float(raw_pose.y),
        z_m=float(getattr(raw_pose, "z", 0.0)),
        roll_rad=float(getattr(raw_pose, "roll", 0.0)),
        pitch_rad=float(getattr(raw_pose, "pitch", 0.0)),
        yaw_rad=float(raw_pose.yaw),
        covariance_6x6=cov,
    )


class OpenCvCameraAdapter:
    """Lazy OpenCV/V4L2 camera frame source and manual exposure controller."""

    # V4L2 auto-exposure modes exposed via OpenCV CAP_PROP_AUTO_EXPOSURE:
    # 1 = manual mode, 3 = aperture priority (auto) mode on Linux V4L2.
    _V4L2_MANUAL_MODE = 1.0

    def __init__(self, device_index: int) -> None:
        try:
            import cv2  # type: ignore[import-not-found]
        except ImportError as exc:
            raise ImportError(
                "OpenCV (`opencv-python-headless`) is required on the Orange Pi 5 Pro."
            ) from exc

        self._cv2 = cv2
        self._cap = cv2.VideoCapture(device_index, cv2.CAP_V4L2)
        if not self._cap.isOpened():
            raise RuntimeError(f"Failed to open V4L2 camera device index {device_index}")

    def apply_manual_exposure(self, target_exposure_us: float) -> None:
        # V4L2 exposure_time_absolute is commonly scaled in 100 us units via OpenCV.
        self._cap.set(self._cv2.CAP_PROP_AUTO_EXPOSURE, self._V4L2_MANUAL_MODE)
        self._cap.set(self._cv2.CAP_PROP_EXPOSURE, target_exposure_us / 100.0)

    def read_exposure(self) -> ExposureReading:
        auto_mode = float(self._cap.get(self._cv2.CAP_PROP_AUTO_EXPOSURE))
        raw_exposure = float(self._cap.get(self._cv2.CAP_PROP_EXPOSURE))
        auto_enabled = not math.isclose(auto_mode, self._V4L2_MANUAL_MODE, abs_tol=0.1)
        return ExposureReading(
            auto_exposure_enabled=auto_enabled,
            exposure_us=raw_exposure * 100.0,
        )

    def grab_frame(self) -> Any | None:
        ok, frame = self._cap.read()
        return frame if ok else None

    def close(self) -> None:
        self._cap.release()


class PyNtCoreAdapter:
    """Lazy `pyntcore` 2027 NT4 clock source and publisher adapter."""

    def __init__(self, config: DaemonConfig) -> None:
        try:
            import ntcore  # type: ignore[import-not-found]
        except ImportError as exc:
            raise ImportError(
                "`pyntcore` (WPILib 2027) is required on the Orange Pi 5 Pro."
            ) from exc

        self._ntcore = ntcore
        self._inst = ntcore.NetworkTableInstance.get_default()
        if config.team_number is not None:
            self._inst.set_server_team(config.team_number)
        else:
            self._inst.set_server(config.server_address)
        self._inst.start_client(config.client_name)

        root = self._inst.get_table(config.table_path)
        cam = root.get_sub_table(f"napa/{config.camera_name}")

        self._protocol_sub = root.get_integer_topic("protocolVersion").subscribe(-1)
        self._heartbeat_pub = root.get_integer_topic("heartbeatSeq").publish()

        self._pose_pub = cam.get_double_array_topic("poseEstimate").publish()
        self._std_devs_pub = cam.get_double_array_topic("stdDevs").publish()
        self._atomic_pub = cam.get_double_array_topic("poseWithStdDevs").publish()
        self._tag_ids_pub = cam.get_integer_array_topic("tagIds").publish()
        self._timestamp_pub = cam.get_double_topic("captureTimestampSec").publish()
        self._frame_seq_pub = cam.get_integer_topic("frameSeq").publish()
        self._exposure_pub = cam.get_boolean_topic("exposureLocked").publish()
        self._latency_pub = cam.get_double_topic("latencyMs").publish()
        self._fit_edges_pub = cam.get_boolean_topic("fitTagEdges").publish()
        self._dup_tags_pub = cam.get_integer_topic("droppedDuplicateTags").publish()
        self._bad_cov_pub = cam.get_integer_topic("rejectedCovarianceFrames").publish()

    def now_ns(self) -> int:
        # Documented WPILib 2027 pyntcore nanosecond clock accessor.
        return int(self._ntcore._now())

    def server_time_offset_ns(self) -> int | None:
        offset = self._inst.get_server_time_offset()
        return None if offset is None else int(offset)

    def get_protocol_version(self) -> int | None:
        val = int(self._protocol_sub.get())
        return None if val < 0 else val

    def publish_frame(self, payload: PublishedFramePayload) -> None:
        self._pose_pub.set(list(payload.pose_estimate))
        self._std_devs_pub.set(list(payload.std_devs))
        self._atomic_pub.set(list(payload.pose_with_std_devs))
        self._tag_ids_pub.set(list(payload.tag_ids))
        self._timestamp_pub.set(payload.capture_timestamp_sec)
        self._frame_seq_pub.set(payload.frame_seq)
        self._exposure_pub.set(payload.exposure_locked)
        self._latency_pub.set(payload.latency_ms)

    def publish_heartbeat(self, heartbeat_seq: int) -> None:
        self._heartbeat_pub.set(heartbeat_seq)

    def publish_health(
        self,
        *,
        exposure_locked: bool,
        fit_tag_edges: bool,
        dropped_duplicate_tags: int,
        rejected_covariance_frames: int,
    ) -> None:
        self._exposure_pub.set(exposure_locked)
        self._fit_edges_pub.set(fit_tag_edges)
        self._dup_tags_pub.set(dropped_duplicate_tags)
        self._bad_cov_pub.set(rejected_covariance_frames)

    def flush(self) -> None:
        self._inst.flush()


# ---------------------------------------------------------------------------
# CLI parsing and entry point
# ---------------------------------------------------------------------------


def build_arg_parser() -> argparse.ArgumentParser:
    """Builds the CLI argument parser with `fit_tag_edges=False` default."""
    parser = argparse.ArgumentParser(
        prog="napa_nt4_daemon.py",
        description=(
            "Standalone Orange Pi 5 Pro (RK3588S) NAPA v1.1.0 -> NT4 daemon for YAECE. "
            "Runs strictly out-of-process over NT4 to maintain GPL-3.0-only vs "
            "LGPL-3.0-or-later separation."
        ),
    )
    parser.add_argument(
        "--config",
        type=Path,
        default=None,
        help="Optional JSON config file path (CLI flags override JSON values).",
    )
    parser.add_argument(
        "--team",
        type=int,
        default=None,
        help="FRC team number for NT4 server discovery (overrides --server).",
    )
    parser.add_argument(
        "--server",
        type=str,
        default=None,
        help="NT4 server IP/hostname when --team is not set (default: 127.0.0.1).",
    )
    parser.add_argument(
        "--table-path",
        type=str,
        default=None,
        help=f"Root NT4 table path (default: {DEFAULT_TABLE_PATH}).",
    )
    parser.add_argument(
        "--camera-name",
        type=str,
        default=None,
        help=f"Camera subtable name under napa/ (default: {DEFAULT_CAMERA_NAME}).",
    )
    parser.add_argument(
        "--device-index",
        type=int,
        default=None,
        help="Linux V4L2 camera device index (default: 0).",
    )
    parser.add_argument(
        "--fit-tag-edges",
        action=argparse.BooleanOptionalAction,
        default=None,
        help=(
            "Enable NAPA v1.1.0 fit_tag_edges corner refinement. Defaults to False to "
            "avoid 4-6x tag-full frame latency spikes on RK3588S."
        ),
    )
    parser.add_argument(
        "--exposure-us",
        type=float,
        default=None,
        help="Target fixed manual exposure in microseconds (default: 2000.0).",
    )
    parser.add_argument(
        "--camera-latency-ms",
        type=float,
        default=None,
        help="Measured camera capture + transport latency in ms (default: 25.0).",
    )
    parser.add_argument(
        "--calibration",
        type=Path,
        default=None,
        help="Path to NAPA camera calibration JSON.",
    )
    parser.add_argument(
        "--tag-layout",
        type=Path,
        default=None,
        help="Path to WPILib 2027 center-origin AprilTag field layout JSON.",
    )
    return parser


def load_config_from_args(argv: Sequence[str] | None = None) -> DaemonConfig:
    """Parses CLI arguments and merges them over an optional JSON config file."""
    parser = build_arg_parser()
    ns = parser.parse_args(argv)

    base = DaemonConfig.from_json_file(ns.config) if ns.config is not None else DaemonConfig()

    exposure_policy = base.exposure_policy
    if ns.exposure_us is not None:
        exposure_policy = ManualExposurePolicy(
            require_manual_exposure=exposure_policy.require_manual_exposure,
            target_exposure_us=ns.exposure_us,
            min_exposure_us=exposure_policy.min_exposure_us,
            max_exposure_us=exposure_policy.max_exposure_us,
            tolerance_us=exposure_policy.tolerance_us,
            enforce_target_match=exposure_policy.enforce_target_match,
        )

    return DaemonConfig(
        team_number=ns.team if ns.team is not None else base.team_number,
        server_address=ns.server if ns.server is not None else base.server_address,
        client_name=base.client_name,
        table_path=ns.table_path if ns.table_path is not None else base.table_path,
        camera_name=ns.camera_name if ns.camera_name is not None else base.camera_name,
        expected_protocol_version=base.expected_protocol_version,
        fit_tag_edges=(
            ns.fit_tag_edges if ns.fit_tag_edges is not None else base.fit_tag_edges
        ),
        tag_family=base.tag_family,
        tag_size_m=base.tag_size_m,
        camera_latency_ms=(
            ns.camera_latency_ms if ns.camera_latency_ms is not None else base.camera_latency_ms
        ),
        calibration_path=(
            ns.calibration if ns.calibration is not None else base.calibration_path
        ),
        tag_layout_path=ns.tag_layout if ns.tag_layout is not None else base.tag_layout_path,
        device_index=ns.device_index if ns.device_index is not None else base.device_index,
        exposure_policy=exposure_policy,
        covariance_bounds=base.covariance_bounds,
        strict_all_covariance_finite=base.strict_all_covariance_finite,
        publish_heartbeat=base.publish_heartbeat,
        loop_sleep_sec=base.loop_sleep_sec,
    )


def create_default_daemon(
    config: DaemonConfig,
    *,
    detector_factory: Callable[[DaemonConfig], AprilTagDetector] = NapaVisionDetectorAdapter,
) -> tuple[NapaNt4Daemon, OpenCvCameraAdapter]:
    """Constructs the production daemon wired to V4L2, NAPA v1.1.0, and pyntcore."""
    camera = OpenCvCameraAdapter(config.device_index)
    nt_adapter = PyNtCoreAdapter(config)
    detector = detector_factory(config)
    daemon = NapaNt4Daemon(
        config,
        frame_source=camera,
        detector=detector,
        exposure_controller=camera,
        clock=nt_adapter,
        publisher=nt_adapter,
    )
    return daemon, camera


def main(argv: Sequence[str] | None = None) -> int:
    logging.basicConfig(
        level=logging.INFO,
        format="%(asctime)s %(levelname)s %(name)s: %(message)s",
    )
    config = load_config_from_args(argv)
    LOGGER.info(
        "Starting YAECE NAPA NT4 daemon (camera=%s, fit_tag_edges=%s, table=%s)",
        config.camera_name,
        config.fit_tag_edges,
        config.table_path,
    )
    daemon, camera = create_default_daemon(config)
    try:
        daemon.run_forever()
    except KeyboardInterrupt:
        LOGGER.info("Shutting down YAECE NAPA NT4 daemon.")
    finally:
        camera.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
