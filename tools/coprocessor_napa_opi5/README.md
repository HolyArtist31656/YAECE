# Orange Pi 5 Pro (RK3588S) NAPA v1.1.0 and Quest 3S Coprocessor Kit

Standalone out-of-process vision coprocessor kit for `YAECE` running `zwatx/NAPA` (`v1.1.0`, `napa-vision`) on an Orange Pi 5 Pro (`RK3588S`), plus an ADB setup script for a Meta Quest 3S running `QuestNav` (`2027-1.0.0-beta`) and `QuestNavKeepAwake`.

## Licensing guardrail (GPL-3.0-only vs LGPL-3.0-or-later)

Read this boundary before deploying or modifying this kit:

* `zwatx/NAPA` (`v1.1.0`, package `napa-vision`) is licensed under **`GPL-3.0-only`**.
* `YAECE` (`io.github.holyartist31656.yaece`) is licensed under **`LGPL-3.0-or-later`**.
* This daemon (`napa_nt4_daemon.py`) runs **strictly out-of-process** as an independent Python process on the Orange Pi 5 Pro (`RK3588S`) coprocessor.
* It communicates with `SystemCore` solely over standard **NetworkTables 4 (NT4)** topics.
* `napa-vision` is **NEVER** bundled, compiled, or linked into YAECE's Java artifact, Gradle dependencies, or vendordep JSON.

Keep `napa-vision` installed only inside the Python virtual environment on your Orange Pi 5 Pro. Do not add GPL-3.0-only jars, native libraries, or source files under `src/` or `vendordeps/`.

## Files in this kit

* `napa_nt4_daemon.py`: Out-of-process Python NT4 daemon with injectable camera, detector, exposure, clock, and NT4 publisher interfaces.
* `config.example.json`: Example Orange Pi 5 Pro (`RK3588S`) JSON config with `fit_tag_edges: false` and manual exposure policy.
* `quest3s_keepawake_setup.sh`: POSIX `sh` ADB script for Meta Quest 3S (`QuestNav 2027-1.0.0-beta` clean uninstall, Wi-Fi disable, and `QuestNavKeepAwake`).
* `tests/test_napa_nt4_daemon.py`: Offline `pytest` unit test suite (runs without cameras, `pyntcore`, or `napa_vision`).

## NAPA v1.1.0 daemon guardrails on RK3588S

### `fit_tag_edges=False` by default

NAPA `v1.1.0` adds opt-in `fit_tag_edges` corner refinement. On tag-dense frames, enabling it can cause 4-6x latency spikes on the Orange Pi 5 Pro (`RK3588S`).

`napa_nt4_daemon.py` defaults to `fit_tag_edges=False`. You can override it explicitly on the CLI (`--fit-tag-edges`) or in your JSON config (`"fit_tag_edges": true`) only after benchmarking your worst-case multi-tag frame time.

### Fixed manual exposure enforcement

Auto-exposure causes motion blur on a moving robot and ruins AprilTag corner localization. On startup and every frame, the daemon checks the camera exposure controller:

* Fails closed if auto-exposure is enabled (`auto_exposure_enabled == True`).
* Fails closed if exposure time is non-finite, `<= 0`, or outside `[min_exposure_us, max_exposure_us]`.
* Publishes `exposureLocked = false` and refuses to publish poses while exposure is invalid.

### Single-frame duplicate-tag-ID filter

If a single frame reports the same AprilTag ID more than once (for example due to a reflection or false decode), every detection with that ID is dropped for that frame.

* If no unique tags remain, the frame is rejected and not published.
* If a detector solved a pose before duplicate filtering and no filtered `pose_solver` is injected, the contaminated pose is rejected fail-closed.

### ROS 6x6 covariance to WPILib `[stdX, stdY, stdTheta]`

NAPA publishes ROS `geometry_msgs/PoseWithCovariance` 6x6 matrices in row-major `[x, y, z, rx, ry, rz]` order:

* `var_x` = index `0` (`cov[0][0]`), units `m^2`
* `var_y` = index `7` (`cov[1][1]`), units `m^2`
* `var_theta` = index `35` (`cov[5][5]`), units `rad^2` (yaw about Z)

`extract_wpilib_std_devs()` validates every matrix before publishing:

* Rejects wrong shape (anything other than 36 flat elements or 6x6).
* Rejects `NaN`, `+Inf`, `-Inf`, and strictly negative diagonal variances (`< 0.0`).
* Computes `sqrt(var)` for valid non-negative variances and clamps them to `[min_xy_std_m, max_xy_std_m]` (default `[0.01, 5.0]` m) and `[min_theta_std_rad, max_theta_std_rad]` (default `[0.005, pi]` rad) so a collapsed `0.0` variance never causes a pose-estimator singularity.

## NT4 publishing schema (YAECE vision consumers)

All coordinates use WPILib 2027 center-origin field meters and radians. All timestamps use `SystemCore` robot-clock seconds computed from NT4 server time offset (`(ntcore._now() + offset) * 1e-9 - latency_sec`), never `time.time()`.

If the NT4 server time offset is `None` (robot disconnected), or if a computed timestamp is non-finite, negative, or not strictly greater than the last published timestamp, the frame is dropped.

Root table (`/yaece/perception`):

* **`protocolVersion`** (`int`, read from robot): Robot publishes `1`. The daemon halts with `ProtocolVersionMismatchError` on a mismatch.
* **`heartbeatSeq`** (`int`, published): Strictly monotonic sequence counter (`1, 2, 3, ...`) for `CoprocessorHealthMonitor` and `CoprocessorLinkWatchdog`.

Camera subtable (`/yaece/perception/napa/<camera_name>`):

* **`poseWithStdDevs`** (`double[11]`): Atomic snapshot `[x_m, y_m, z_m, roll_rad, pitch_rad, yaw_rad, stdX_m, stdY_m, stdTheta_rad, captureTimestampSec, tagCount]`.
* **`poseEstimate`** (`double[8]`): `[x_m, y_m, z_m, roll_rad, pitch_rad, yaw_rad, captureTimestampSec, tagCount]`.
* **`stdDevs`** (`double[3]`): `[stdX_m, stdY_m, stdTheta_rad]` ready for WPILib `VecBuilder.fill(stdX, stdY, stdTheta)`.
* **`tagIds`** (`int[]`): Sorted non-duplicate AprilTag IDs used for the frame.
* **`captureTimestampSec`** (`double`): Strictly monotonic capture timestamp in robot seconds.
* **`frameSeq`** (`int`): Strictly monotonic published pose frame counter (`1, 2, 3, ...`).
* **`exposureLocked`** (`bool`): `true` only when fixed manual exposure check passed.
* **`latencyMs`** (`double`): Camera + processing latency in milliseconds.
* **`fitTagEdges`** (`bool`): Active NAPA `fit_tag_edges` flag (`false` by default).
* **`droppedDuplicateTags`** (`int`): Cumulative duplicate tag IDs dropped.
* **`rejectedCovarianceFrames`** (`int`): Cumulative frames rejected for invalid covariance.

## Running on Orange Pi 5 Pro (RK3588S)

Install runtime dependencies inside an isolated Python 3.12+ virtual environment on the Orange Pi 5 Pro (never on the `SystemCore` Java build):

```sh
python3 -m venv ~/.venvs/yaece-napa
. ~/.venvs/yaece-napa/bin/activate
pip install "napa-vision[opencv]==1.1.0" pyntcore
```

Copy and edit `config.example.json` for your team number, camera calibration JSON, and WPILib 2027 center-origin AprilTag layout JSON, then start the daemon:

```sh
python3 tools/coprocessor_napa_opi5/napa_nt4_daemon.py \
  --config tools/coprocessor_napa_opi5/config.example.json
```

**Check it:** In AdvantageScope or Glass connected to `SystemCore`, confirm `/yaece/perception/heartbeatSeq` increments smoothly, `exposureLocked` is `true`, and `fitTagEdges` is `false`.

## Meta Quest 3S and QuestNav `2027-1.0.0-beta` setup

Pair `yaece.bridges.QuestNavAdapter` on `SystemCore` with a Meta Quest 3S connected over wired USB-C to Ethernet. Before an event, provision the headset over USB-C ADB with `quest3s_keepawake_setup.sh`:

1. Preview commands safely first:

```sh
sh tools/coprocessor_napa_opi5/quest3s_keepawake_setup.sh --dry-run
```

2. Run the provisioning script with your downloaded APKs:

```sh
sh tools/coprocessor_napa_opi5/quest3s_keepawake_setup.sh \
  --questnav-apk ./QuestNav-2027-1.0.0-beta.apk \
  --keepawake-apk ./QuestNavKeepAwake.apk
```

What the script enforces:

* **Old-APK uninstall requirement (`2027-1.0.0-beta`)**: Uninstalls any prior `gg.QuestNav.QuestNav` package before installing `2027-1.0.0-beta` to prevent Android signature mismatch errors.
* **ADB Wi-Fi disable**: Runs `adb shell svc wifi disable` to block unscheduled Meta Horizon OS OTA updates that can break QuestNav or reset power settings.
* **`QuestNavKeepAwake` setup**: Installs `com.questnav.keepawake`, grants `android.permission.WRITE_SECURE_SETTINGS`, enables stay-on-while-plugged-in, and starts `com.questnav.keepawake/.MainActivity` so the headset stays awake inside a robot enclosure.

**Check it:** Confirm Wi-Fi is OFF on the Quest 3S, `QuestNavKeepAwake` is active, and `QuestNav` streams tracking frames to `QuestNavAdapter` over wired USB-C Ethernet.

## Running unit tests offline

The unit tests use injected fakes and do not require cameras, `pyntcore`, or `napa_vision`:

```sh
pytest -q tools/coprocessor_napa_opi5/tests
sh -n tools/coprocessor_napa_opi5/quest3s_keepawake_setup.sh
```
