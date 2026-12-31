---
description: What changed in YAECE, newest first.
icon: clock-rotate-left
---

# Changelog

What changed in YAECE, newest first. The names below, like `v2027.6.6-alpha8`, are git tags. Up to `v2027.6.6-alpha8`, the number inside `yaece_commands3.json` was always `2027.6.6-alpha1`.

## Not released yet

### Changed

* **Exact field size**: `FieldType.WELDED` and both season files now have 16.54048 m by 8.06958 m (54 ft 3.2 in by 26 ft 5.7 in). They were rounded to 16.54 m by 8.07 m. In `season_2026_rebuilt.json`, the Red side moved with the walls, so it is still the exact mirror of the Blue side. No coordinate changes by more than 0.5 mm.
* **Tower positions**: In `season_2026_rebuilt.json`, the Towers now stand at their AprilTags, 0.289 m off the middle of the wall. From the Blue corner, the Blue Tower is at y = 3.746 m and the Red Tower at y = 4.32358 m. Both were at 4.03479 m. The endgame zone `opponent_tower_endgame_g420` moved with the Red Tower. The Red side is still the exact half turn of the Blue side.

### Added

* **Pit daemon files**: `TbaEventCache`, `ScoutingPriorRegistry` and the new [`PitDaemonBundle`](../api-reference/packages/yaece-scouting.md) read the Schema v1 files of `gears-scouting-2027`. `yaecePitSync -PpitBundleDir=...` copies them into a robot project without internet.

## v2027.6.6-beta1 (2026-12-26)

### Changed

* **The field origin moved.** WPILib 2027.1 puts (0, 0) at the center of the field, and +X points toward the Blue wall. YAECE now does the same. Give it poses, detections and speeds in this frame. Positions relative to the robot do not change.
* **Season files**: The new optional value [`fieldFrame`](https://github.com/HolyArtist31656/YAECE/blob/main/docs/SEASON_SCHEMA.md#fieldframe) says where positions start. Files without it still load. YAECE converts them from the Blue corner. New files should use `"fieldFrame": "CENTER"`.
* **`SeasonConfig` in Java**: Positions that you pass to the constructor, or read from a loaded season, start at the center.
* **`HonestZoneVisionFilter.Config`**: `allianceZoneMaxXMeters` is now `allianceZoneMinXMeters`, and `opposingZoneMinXMeters` is now `opposingZoneMaxXMeters`. The first must be the greater one. Old numbers throw.
* **`ZoneConstraintEnforcer`**: Blue is the high-X side. `clampOutsideOpponentEndgameZone(...)` takes `blueMinXMeters` and `redMaxXMeters`. The order is the same, so old code compiles. Convert its numbers.
* **Old recordings**: Files from `YaeceInputRecorder` do not store their origin. Do not replay files with Blue corner positions.
* **Before the first pose**: YAECE assumes that the robot is at (0, 0). That was the Blue corner and is now the center of the field.

### Fixed

* **The online install**: The published vendordep had the wrong `groupId`, `publishing`, and the library files were missing from the website. If you have such a file, delete it and [install YAECE again](../documentation/tutorials/install-yaece.md).
* `YaeceDataLogSink.logTick(...)` takes nanoseconds. Its parameter was named `timestampUs` and is now `timestampNs`.
* `clampOutsideOpponentEndgameZone(...)` can take the robot's radius, so the bumpers stay outside the zone too. Before, only the robot's center did. A target that is not a number now becomes the edge of the zone.
* The published library names the right license, LGPL-3.0-or-later. It said MIT.

### Added

* [`TacticalCycleArbiter`](../api-reference/packages/yaece-tactics.md) decides when to gather, score or shuttle pieces, and picks the best group of pieces. `EncounterIntent.SHUTTLE` is new. See [How do I choose the next game piece?](../documentation/how-to/choose-the-next-game-piece.md)
* `EncounterHeadingController` turns the intake into the direction of travel, or the robot toward the goal. `ZoneConstraintEnforcer` keeps a target inside the allowed part of the field.
* `MechanismSafetyConfig.isIntakeThreatened(...)` tells you when another robot is close to your intake.
* [`HonestZoneVisionFilter`](../documentation/how-to/filter-honest-vision-zones.md) removes detections that the real cameras could not have made. It also estimates how many pieces are left in the middle of the field.
* [`FunnelClearanceParabolaSolver`](../api-reference/packages/yaece-ballistics.md) finds a shot that clears the rim of a funnel.
* `TurretChassisAuthoritySolver.applyHardstopAssist(...)` turns the chassis when the turret gets close to its end stop. See [Share the turn with a turret](../documentation/how-to/cbf-safety-and-turret-authority.md#share-the-turn-with-a-turret).
* `ShotReadinessGate` can compute the aim limit from the size of the goal.
* [`VelocitySafetyFilter`](../api-reference/packages/yaece-control.md) is an interface, so you can replace `CbfSafetyFilter` with your own filter.
* `CoprocessorHealthMonitor` rejects camera frames that are old or have a wrong clock. See [Watch the link](../documentation/how-to/replay-datalog-and-coprocessor-wire.md#watch-the-link).
* `MatchScoreLedger.getEstimatedOpponentScore()`.

### New docs

* The docs follow the structure of the YAMS docs. The first tutorial starts with an empty project and needs no robot.
* New guides for [choosing pieces](../documentation/how-to/choose-the-next-game-piece.md), [planning the endgame](../documentation/how-to/plan-scoring-and-endgame.md) and [honest vision](../documentation/how-to/filter-honest-vision-zones.md), and a [troubleshooting page](../documentation/tutorials/troubleshooting.md).
* Every code example was compiled. Several old examples did not compile.
* **Corrected**: The README example for `evaluateDynamic(...)` passed the wrong inputs. See [How do I gate shots on the move?](../documentation/how-to/gate-shots-on-the-move.md)
* **Corrected**: NetworkTables times are in nanoseconds. Multiply by `1e-9` to get seconds.
* CI checks the docs with `scripts/check-docs-and-vendordep.sh`.

## v2027.6.6-alpha8 (2026-11-29)

* `YaecePitSyncClient` and the Gradle task `yaecePitSync` download event data in the pit, for use without internet.
* New classes for scouting: `TbaEventCache`, `EmpiricalBayesTeamEstimator`, `RobotCapabilityProfile` and `DisabledRobotDetector`.
* The new package [`yaece.strategy`](../api-reference/packages/yaece-strategy.md) helps with slots, timing, the endgame and teamwork.

## v2027.6.6-alpha7 (2026-11-28)

* `PitActuationSelfTest` checks motor direction, travel, current and the battery.
* `JpdaTrackAssociator` helps with pieces that are close together.
* Tests replay a binary `.wpilog` file, and run a fast and a slow thread at the same time.

## v2027.6.6-alpha6 (2026-11-28)

* `PreMatchSelfTest` checks the robot before a match without moving it.

## v2027.6.6-alpha5 (2026-11-28)

* New classes: `QuadraticPickupPlanner`, `CoprocessorLinkWatchdog`, `HardwareStampedParams`, `ShadowPoseComparator` and `EventBallisticTrim`.

## v2027.6.6-alpha4 (2026-11-28)

* `CbfSafetyFilter` stops the robot when it finds no safe velocity.
* `FieldWorldModel` ignores positions that arrive in the wrong order.
* Fixes in `TurretChassisAuthoritySolver`, `TRatioWaypointHandoff` and `ShootOnTheMoveSolver`.

## v2027.6.6-alpha1 (2026-11-27)

* Works with WPILib `2027.0.0-alpha-8` and Java 25.
* Cameras clear ghost pieces from memory.
* `ShotReadinessGate.evaluateDynamic(...)` waits after a bump.
* `MatchRoster` and `YallTargetBridge`.
