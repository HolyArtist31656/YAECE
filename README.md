# YAECE - Yet Another Encounter & Control Engine

[![CI](https://github.com/HolyArtist31656/YAECE/actions/workflows/publish-pages.yml/badge.svg)](https://github.com/HolyArtist31656/YAECE/actions/workflows/publish-pages.yml)
[![WPILib](https://img.shields.io/badge/WPILib-2027.0.0--alpha--8-blue)](https://github.com/wpilibsuite/allwpilib/releases)
[![Java](https://img.shields.io/badge/Java-25-orange)](https://openjdk.org/)
[![License: LGPL-3.0](https://img.shields.io/badge/License-LGPL--3.0-green.svg)](LICENSE.txt)

A deterministic, AdvantageKit-replayable **FRC 2027 tactical world-model and decision engine** - featuring occlusion-aware camera FOV ghost-piece clearing, distance-scaled post-bump shot gating, and 3v3 scouting-driven defense arbitration.

<p align="center">
  <img src="docs/documentation/.gitbook/assets/yaece-tactical-loop-architecture.png" alt="YAECE Tactical World-Model and Decision Architecture" width="900">
</p>

## Documentation

* **Guides & Tutorials:** [YAECE Documentation (`docs/documentation/`)](docs/documentation/README.md)
* **Why YAECE?:** [Why YAECE?](docs/documentation/why-yaece.md)
* **4-Step Tutorial:** [Your First Tactical Loop](docs/documentation/tutorials/first-tactical-loop/README.md)
* **How-To Guides:** [Clear Ghost Pieces (FOV)](docs/documentation/how-to/clear-ghost-game-pieces-fov.md) · [Gate Shots on the Move](docs/documentation/how-to/gate-shots-on-the-move.md) · [3v3 Scouting & Defense](docs/documentation/how-to/configure-3v3-scouting-and-defense.md) · [Safe Commands v3 Wiring](docs/documentation/how-to/wire-commands-v3-safely.md)
* **API Reference:** [API Overview](docs/api-reference/README.md)
* **Changelog:** [Release Notes](docs/changelog/README.md)
* **Full-Stack Example:** [YAECE-RebuiltSim-Example](https://github.com/HolyArtist31656/YAECE-RebuiltSim-Example)

## Key Features

* **Occlusion-Aware FOV Negative Clearing:** `FieldWorldModel` deletes unseen "ghost" game pieces inside your camera's inset clear cone while preserving real pieces occluded behind tracked robots.
* **Dynamic `ShotReadinessGate`:** Distance-scaled aim tolerance (`10°` close range → `2°` far range), `0.5 s` post-bump hold after `> 0.5 g` impacts, auto-safe max hold timeout, and bit-exact AdvantageKit replayability.
* **3v3 `MatchRoster` & `DefenseInterceptor`:** Combines opponent bumper dimensions, max speeds, and weighted preferred scoring sites with choke-point inflation and ally corridor keep-out penalties.
* **Nash & Stackelberg `EncounterArbiter`:** Cooperative 50/50 yielding with allies and 100% ego responsibility against opponents.
* **Safe WPILib 2027 Commands v3 Integration:** `CommandBindingGuard` prevents duplicate triggers across disable/re-enable cycles (`allwpilib#9558`).
* **Self-Contained Design:** Zero hard dependencies on YAMS or YAPL core classes; pairs cleanly with **YALL**, **QuestNav**, **YAPL**, and **YACS**.

## Installation (WPILib 2027 Vendordep)

Copy `vendordeps/yaece_commands3.json` into your robot project's `vendordeps/` directory (or publish locally via `./gradlew publishToMavenLocal`). See [Install YAECE](docs/documentation/tutorials/install-yaece.md) for details.

## Quick Example

```java
FieldWorldModel worldModel = new FieldWorldModel(seasonConfig, 0.45);
CameraFovSpec intakeCam = CameraFovSpec.of("YallFrontIntakeCam", robotToCam, 70.0, 0.4, 5.0);
ShotReadinessGate shotGate = new ShotReadinessGate();

// Inside robotPeriodic():
worldModel.updateEgoPose(robotPose3d, nowSec);
worldModel.recordCameraFrame(intakeCam, observedPieces6DoF, nowSec);
WorldSnapshot snapshot = worldModel.step(nowSec);

// Gate shots dynamically after defense hits or bumps:
shotGate.recordChassisAccelerationG(imuAccelDeltaG, nowSec);
ReadinessResult gate = shotGate.evaluateDynamic(
    robotPose3d, targetPose3d, distMeters, speedMps,
    visionFresh, visionTimeSec, nowSec, isAuto, aimErrorDeg, turretReady, flywheelReady
);
if (gate.readyToScore()) {
    feeder.feed();
}
```

## Visual Guides

<p align="center">
  <img src="docs/documentation/.gitbook/assets/yaece-fov-negative-clearing.png" alt="FieldWorldModel Occlusion-Aware Camera FOV Negative Clearing" width="850">
</p>

## License

YAECE is licensed under the **GNU Lesser General Public License v3.0 (LGPL-3.0-or-later)**. See [LICENSE.txt](LICENSE.txt) for details.

## Contributing

Contributions, bug reports, and feature requests are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md) to get started.
