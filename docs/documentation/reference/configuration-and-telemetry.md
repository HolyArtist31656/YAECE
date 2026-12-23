---
description: Default values and NetworkTables topics on one page.
icon: table
---

# Defaults and topics

## Shot gate

`ShotReadinessGate.Config.FRC_DEFAULT`:

| Setting | Default |
| :--- | :--- |
| Position error | 0.08 m |
| Aim error, `evaluate` only | 3.0 deg |
| Tilt | 5.0 deg |
| Robot speed | 0.20 m/s |
| Age of camera pose | 0.10 s |
| Longest wait in auto | 0.45 s |

`DynamicGateConfig.FRC_DEFAULT`:

| Setting | Default |
| :--- | :--- |
| Aim error far away | 2.0 deg |
| Aim error close up | 10.0 deg |
| Close ends at | 1.5 m |
| Far starts at | 6.0 m |
| Bump limit | 0.5 g |
| Pause after a bump | 0.5 s |
| Longest wait in auto | 0.45 s |

`VolleyConfig.FRC_DEFAULT`:

| Setting | Default |
| :--- | :--- |
| Must be ready for | 0.04 s |
| Longest wait in teleop | 1.0 s |
| Aim limit while feeding | 2.0 times |
| Position limit while feeding | 1.5 times |

## World model

You cannot change these values.

| Value | Size |
| :--- | :--- |
| Oldest detection | 0.25 s |
| Forget a piece after | 1.8 s |
| Forget a robot after | 1.5 s |
| Misses until deleted | 2 |
| Ignored camera edge | 4.0 deg |

The camera edge is the default of `CameraFovSpec.of(...)`. The full constructor of `CameraFovSpec` takes your own value.

## Robot

`RobotKinematicsSpec.FRC_SWERVE_DEFAULT`:

| Setting | Default |
| :--- | :--- |
| Top speed | 4.5 m/s |
| Acceleration | 6.0 m/s^2 |
| Radius with bumpers | 0.45 m |
| Time to collect | 0.65 s |
| Time to score | 0.85 s |

Use your own numbers. YAECE compares travel times with them.

## Topics that YAECE publishes

`engine.enableAdvantageScopeTelemetry(...)` turns these on. All of them start with `/yaece/telemetry/`.

With `COMPETITION_MINIMAL` and `FULL_ADVANTAGESCOPE`:

* **`activeIntent`**: What to do, such as `SCORE`.
* **`activeTargetId`**: Name of the target.
* **`recommendedTarget`** (`Pose3d`): Where to go.
* **`reason`**: Why, in words.
* **`utilityScore`**: How good the choice is.
* **`activeDefenseStrategy`**: Style of defense.
* **`pinBackoffRequired`**: `true` if you have to let an opponent go.

Only with `FULL_ADVANTAGESCOPE`:

* **`egoPose`** (`Pose3d`): Your robot.
* **`gamePieces`**, **`opponents`**, **`allies`** (`Pose3d[]`): What YAECE remembers.

## Topics that YAECE reads

`engine.enableNetworkTablesConsole()` lets your drive team change settings from a dashboard. All of them start with `/yaece/console/`.

* **`playMode`**, **`defenseStrategy`**, **`optimizationObjective`**: What to focus on.
* **`observedAllianceScore`**, **`opponentObservedScore`**, **`teammateEstimatedPoints`**: Scores that a person enters.
* **`objectiveCount/<id>`**, **`opponentPieceCount/<id>`**: Counts that a person enters.

The [yaece.console page](../../api-reference/packages/yaece-console.md) has the types and allowed values. Coprocessors use other topics, listed in the [wire protocol](https://github.com/HolyArtist31656/YAECE/blob/main/docs/COPROCESSOR_WIRE_PROTOCOL.md).

## Units

* `Timer.getTimestamp()` and every YAECE time: **seconds**.
* `RobotController.getTime()`, NetworkTables and `DataLog`: **nanoseconds**.
* Delay of a camera: usually **milliseconds**. Divide by 1000 first.
