---
description: "Connects YAECE to coprocessors, cameras, swerve drives, simulators and dashboards."
icon: bridge
---

# yaece.bridges

A bridge moves data between YAECE and something else. **NT4** is NetworkTables, WPILib's way to share data over the network.

Guides: [How do I log, replay and connect a coprocessor?](../../documentation/how-to/replay-datalog-and-coprocessor-wire.md), [How do I run YAECE decisions as commands?](../../documentation/how-to/wire-commands-v3-safely.md)

* [`Coprocessor6DoFNtBridge`](#coprocessor6dofntbridge): Reads detections from NT4.
* [`CoprocessorWireCodec`](#coprocessorwirecodec): Packs detections into number arrays.
* [`CoprocessorLinkWatchdog`](#coprocessorlinkwatchdog): Watches for lost packets.
* [`CoprocessorHealthMonitor`](#coprocessorhealthmonitor): Also rejects old frames.
* [`AdvantageScopeTelemetryBridge`](#advantagescopetelemetrybridge): Publishes results for viewing.
* [`TelemetryVerbosity`](#telemetryverbosity): How much to publish.
* [`YallTargetBridge`](#yalltargetbridge): Converts YALL camera angles.
* [`QuestNavAdapter`](#questnavadapter): Converts a Quest headset pose.
* [`YamsSwerveHooks`](#yamsswervehooks): Connects your swerve drive.
* [`YacSim3dBridge`](#yacsim3dbridge): Runs YAECE from a simulator.

## Coprocessor6DoFNtBridge

A **coprocessor** is a second computer, often for vision. This class reads its NT4 data and feeds `YaeceEngine`.

* **`new Coprocessor6DoFNtBridge()`**: Default NT instance, table `yaece/perception`, default fuser.
* **`new Coprocessor6DoFNtBridge(nt, tablePath, robotFuser)`**: Your own choices. Null `nt` or `robotFuser` throws.
* **`getProtocolVersion()`**: Returns 1.
* **`pollInto(engine)`**: Reads the latest arrays, combines LiDAR with bearings and feeds the engine.
* **`close()`**: Closes the topics.

`engine.enableCoprocessorNtBridge()` creates one. The engine then polls it in every `updateAndEvaluate`.

**Topics**

* **`yaece/perception/protocolVersion`** (`int`): Published by the robot, value 1.
* **`yaece/perception/pieces6dof`** (`double[]`): Read by the robot.
* **`yaece/perception/lidarClusters`** (`double[]`): Read by the robot.
* **`yaece/perception/cameraBearings`** (`double[]`): Read by the robot.

The bridge does not check the coprocessor's version or watch the link. Each poll reads the latest value, even if it has not changed. `FieldWorldModel` drops data more than 0.25 s old.

## CoprocessorWireCodec

Turns detections into flat `double[]` arrays and back. A **stride** is the number of values for one item.

* **`PROTOCOL_VERSION`**: 1.
* **`PIECE_STRIDE`**: 11.
* **`LIDAR_STRIDE`**: 5.
* **`BEARING_STRIDE`**: 5.

**Piece layout, in order**

* Class ID, then x, y, z in meters.
* Roll, pitch, yaw in radians.
* Position confidence, then rotation confidence.
* Frame: 0 is field, 1 is robot.
* Time in seconds.

**LiDAR layout:** center x, center y, width, confidence, time in seconds.

**Bearing layout:** bearing in radians, affiliation, confidence, range in meters, time in seconds. Affiliation is 0 unknown, 1 ally, 2 opponent.

**Methods**

* **`encodePieces6DoF(pieces)`**, **`encodeLidarClusters(clusters)`**, **`encodeCameraBearings(bearings)`**: Make arrays. A null or empty list gives an empty array.
* **`decodePieces6DoF(raw)`**, **`decodeLidarClusters(raw)`**, **`decodeCameraBearings(raw)`**: Read arrays. A null or short array gives an empty list.

**Bad data**

* A record with any `NaN` or infinite value is skipped.
* A negative time is skipped. So is a negative class ID or a width of 0 or less.
* Extra values at the end are ignored.
* Confidences are limited to 0 to 1. A negative range becomes 0.
* A rotation confidence above 0.05 marks the rotation as measured.

### Which clock to use

Times must be **seconds on the robot's clock**, the one `Timer.getTimestamp()` uses. NetworkTables counts in **nanoseconds** in WPILib 2027 alpha 8. Multiply an NT time by `1e-9` to get seconds. Then subtract your camera delay.

## CoprocessorLinkWatchdog

Each packet carries a **sequence number** that goes up by one. Gaps mean lost packets.

* **`new CoprocessorLinkWatchdog(timeoutSeconds, degradedLossThreshold)`**: Timeout must be positive. The loss limit must be between 0 and 1.
* **`recordPacket(seqnum, nowSec)`**: `false` for a repeat, an old number, a negative number or a bad time.
* **`getPacketLossRatio()`**: Lost divided by total, since the start.
* **`evaluate(nowSec)`**: Returns a `LinkState`.
* **`getDroppedCount()`**: Lost packets.

If the coprocessor restarts and counts from 0 again, packets are rejected. They stay rejected until the number passes the old one. Create a new watchdog after a restart.

### LinkState

* **`HEALTHY`**: Fresh packets and low loss.
* **`DEGRADED`**: Loss is at or above the limit.
* **`LOCAL_FAILSAFE`**: No packet yet, too long since the last one, or a bad time.

## CoprocessorHealthMonitor

Adds a frame age check on top of the watchdog. You call it yourself. Times are in seconds.

* **`new CoprocessorHealthMonitor(watchdog, maxFrameAgeSec, maxFutureSkewSec)`**: Max age must be positive. Future allowance must be 0 or more.
* **`evaluateFrame(seqnum, frameTimestampSec, nowSec)`**: Returns a `HealthSnapshot`. It rejects bad times, old frames, future frames and repeats.
* **`pollWithoutFrame(nowSec)`**: Status when no frame came this loop.
* **`getAcceptedFrames()`**, **`getRejectedFrames()`**: Counters.

No YAECE class reads a sequence number from NT4. You must read it, for example from `yaece/perception/heartbeatSeq`, and pass it in.

Pass a real robot time. With a `NaN` or negative `nowSec`, `linkState` can read `HEALTHY`. Check `frameAccepted` too.

### HealthSnapshot

* **`linkState`** (`CoprocessorLinkWatchdog.LinkState`): Link state.
* **`packetLossRatio`** (`double`): 0 to 1.
* **`droppedCount`** (`long`): Lost packets.
* **`clockSkewSec`** (`double`): Frame age: now minus frame time. Positive means older.
* **`frameAccepted`** (`boolean`): Use this frame or not.
* **`rejectionReason`** (`String`): Empty when accepted.

Creating one with bad values throws.

## AdvantageScopeTelemetryBridge

Publishes the field and the current recommendation. AdvantageScope can show the poses in 3D.

* **`new AdvantageScopeTelemetryBridge(verbosity)`**: Default NT instance, table `yaece/telemetry`.
* **`new AdvantageScopeTelemetryBridge(nt, tablePath, verbosity)`**: Your own table. Null `nt` or `verbosity` throws.
* **`setVerbosity(verbosity)`**: Changes the level.
* **`publish(world, rec)`**: Takes a `WorldSnapshot` and a `TacticalRecommendation`.
* **`close()`**: Closes the topics.

`engine.enableAdvantageScopeTelemetry(verbosity)` creates one and publishes for you.

**Minimal and full topics** under `yaece/telemetry/`

* **`activeIntent`** (`string`)
* **`activeTargetId`** (`string`)
* **`activeDefenseStrategy`** (`string`): `"NONE"` if there is none.
* **`reason`** (`string`)
* **`utilityScore`** (`double`)
* **`pinBackoffRequired`** (`boolean`)
* **`recommendedTarget`** (`struct:Pose3d`)

**Full only**

* **`egoPose`** (`struct:Pose3d`)
* **`gamePieces`** (`struct:Pose3d[]`)
* **`opponents`** (`struct:Pose3d[]`)
* **`allies`** (`struct:Pose3d[]`)

Robots with unknown affiliation are not published.

## TelemetryVerbosity

* **`OFF`**: Sends no values.
* **`COMPETITION_MINIMAL`**: The minimal topics.
* **`FULL_ADVANTAGESCOPE`**: Everything.

## YallTargetBridge

Turns YALL-style camera angles into YAECE observations. YALL angles are in deg, with **yaw positive to the right** and pitch positive up.

* **`new YallTargetBridge(season, robotToCamera)`**: One bridge per camera. Null arguments throw.
* **`toFloorGamePiece(detectedClassId, targetYawRightDeg, targetPitchUpDeg, confidence, egoPose3d, captureTimestampSec)`**: Returns a field observation. It is empty for an unknown class or a ray that misses.
* **`toRobotBumperBearing(targetYawRightDeg, affiliation, confidence, optionalEstimatedRangeMeters, captureTimestampSec)`**: Returns a `CameraBumperBearing`. Use a range of 0 if unknown.

Non-finite numbers throw. So do negative times. The capture time is in seconds.

The bearing adds only the camera's yaw. It ignores the camera's offset and tilt.

## QuestNavAdapter

A Quest headset can report your position. This class converts the headset pose to the robot center.

* **`new QuestNavAdapter(robotToQuest, odometryFallback)`**: The mount position, and a supplier of your odometry pose.
* **`feedFrame(engine, questPose3d, dataTimestampSec, isTracking)`**: Sends the pose to the engine and returns it.

If `isTracking` is false or the pose is null, it uses odometry. The time is in seconds. A negative or non-finite time throws.

## YamsSwerveHooks

Builds the callbacks used by [`YaeceCommandFactory`](yaece-commands3.md#yaececommandfactory). **Commands v3** is WPILib's newer command system.

* **`create(driveToPose, scoreSequence, gatherSequence, stowMechanisms)`**: Returns `YaeceExecutionHooks`. `driveToPose` is required. A null score or gather sequence just drives to the pose. Hold and defend always drive.
* **`createContinuous(engine, continuousDriveToPose, stowMechanisms, driverOverride)`**: The same as `runContinuousEncounter`.

## YacSim3dBridge

Runs one YAECE loop from simulator data. It needs no simulator library.

* **`new YacSim3dBridge(engine)`**: Includes a default align controller. No shooting solver or recorder.
* **`new YacSim3dBridge(engine, alignController, sotmSolver, recorder)`**: The last three may be null.
* **`step(input)`**: Feeds the engine and returns a `YacSimTickOutput`.

Every simulated detection gets confidence 1.0 and the tick's time. **SOTM** means shoot on the move. It is solved only when the intent is `SCORE`. An align command is made when the intent is not `IDLE`.

The recorder always stores `OFFENSE`, `AUTO_ADAPTIVE` and `MATCH_POINTS`, whatever the engine is set to.

### YacSimTickInput

* **`fpgaTimestampSec`** (`double`): Time in seconds.
* **`matchTimeRemainingSec`** (`double`): Seconds left.
* **`period`** (`MatchPeriod`): Required.
* **`ego`** (`SimulatedRobotState`): Required.
* **`fieldPieces`** (`List<SimulatedPiecePose>`): Null means none.
* **`otherRobots`** (`List<SimulatedOtherRobot>`): Null means none.
* **`inventory`** (`RobotInventoryState`): Required.
* **`dynamicKeySnapshot`** (`Map<String, Boolean>`): Season on/off flags. Null means none.

### SimulatedRobotState

* **`pose3d`** (`Pose3d`): Required.
* **`vxFieldMps`**, **`vyFieldMps`** (`double`): Field speed in m/s.
* **`omegaRadPerSec`** (`double`): Turn rate in rad/s.
* **`mechanismExtensionNormalized`** (`double`): Limited to 0 to 1.

### SimulatedPiecePose

* **`classId`** (`int`): Vision class.
* **`pose3d`** (`Pose3d`): Field pose.

### SimulatedOtherRobot

* **`pose3d`** (`Pose3d`): Field pose.
* **`affiliation`** (`RobotAffiliation`): Who it is.

### YacSimTickOutput

* **`recommendation`** (`TacticalRecommendation`): What to do.
* **`alignCommand`** (`Optional<PolarAutoAlignController.ChassisVelocityCommand>`): Drive speeds.
* **`sotmSolution`** (`Optional<ShootOnTheMoveSolver.SotmSolution>`): Shot aim.
