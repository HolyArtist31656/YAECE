# Agent Instructions (YAECE)

Yet Another Encounter Control Engine (`HolyArtist31656/YAECE`): Java 25, WPILib `2027.0.0-alpha-8`, Commands v3-only, LGPL-3.0-or-later, zero third-party runtime JARs.

## Source of truth

- Source lives in `src/main/java/yaece/`, JUnit 5 tests in `src/test/java/yaece/`, season JSONs in `src/main/resources/yaece/seasons/`.
- Human documentation lives under `docs/` (`docs/documentation/SUMMARY.md`, `docs/COPROCESSOR_WIRE_PROTOCOL.md`).

## Build and verify

```sh
./gradlew spotlessCheck test javadoc stagePagesSite
```

- Spotless enforces Google Java Format (`1.28.0`, 100-character max line length).
- Unit tests run with `-Xmx256m` heap cap to mirror SystemCore memory headroom.
- Pure-Java unit tests do not load native `DataLogJNI`; use `DataLogReader(ByteBuffer)` for binary `.wpilog` replay tests.

## WPILib 2027 alpha-8 and safety rules

- Keep `wpilibVersion: "2027.1-1"` and `groupId: "io.github.holyartist31656.yaece"` in `vendordeps/yaece_commands3.json`.
- `Timer.getTimestamp()` is seconds; `RobotController.getTime()` and NT4 timestamps are nanoseconds; camera latency is milliseconds. Never mix timebases.
- Never act on stale or disconnected sensor frames: guard `CoprocessorLinkWatchdog`, `FieldWorldModel` out-of-order timestamps, and `Double.isFinite(...)` on all external inputs.
- Hard-stop hardware checks (`HardwareStampedParams`, `PreMatchSelfTest`, `PitActuationSelfTest`) must fail closed on invalid or null inputs.
- Commands v3 cleanup must use `.whenCanceled(...)` / `onExit`, never Java `finally`.

## Architecture and boundaries

- YAECE is strictly hardware-agnostic and sensor-agnostic. Never add motor controller, gyro, or vendor camera SDK dependencies.
- Vision pose filtering and camera wrappers belong in `YALL` (bridged via `YallTargetBridge`); low-level pathing belongs in `YAPL`; 3D CAD/RK4 simulation belongs in `YACS`.

## Git and PRs

- One feature per branch and PR; squash-merge into `main`.
- Zero em-dashes in documentation; follow `yams-docs-review` conventions (`SystemCore`, `first.robot`, GitBook steppers with `**Check it:**`).
