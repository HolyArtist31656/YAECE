---
description: "Tracks your robot, game pieces and other robots, plus self-tests and vision filters."
icon: earth-americas
---

# yaece.world

This package keeps a live picture of the field. It also holds pin timers, pre-match checks and vision filters.

Guides: [How do I clear ghost game pieces?](../../documentation/how-to/clear-ghost-game-pieces-fov.md), [How do I limit vision to what the robot can see?](../../documentation/how-to/filter-honest-vision-zones.md), [How do I test the robot before a match?](../../documentation/how-to/pit-and-prematch-self-tests.md), [How do I track close pieces and full slots?](../../documentation/how-to/dense-tracking-jpda-and-slot-occupancy.md)

**Field tracking**

* [`FieldWorldModel`](#fieldworldmodel): Tracks game pieces and other robots.
* [`WorldSnapshot`](#worldsnapshot): A frozen copy of the field at one moment.
* [`TrackedGamePiece`](#trackedgamepiece): One tracked piece.
* [`TrackedRobot`](#trackedrobot): One tracked robot.
* [`EgoPoseBuffer`](#egoposebuffer): Recent poses of your own robot.
* [`HonestZoneVisionFilter`](#honestzonevisionfilter): Limits which pieces your robot may "see".

**Matching and math**

* [`HungarianMatcher`](#hungarianmatcher): Pairs tracks with detections.
* [`JpdaTrackAssociator`](#jpdatrackassociator): Gives soft match weights.
* [`QuaternionSlerp`](#quaternionslerp): Blends two 3D rotations.
* [`SlotOccupancyGrid`](#slotoccupancygrid): Tracks which scoring slots are full.

**Pinning and robot health**

* [`PinGuardTracker`](#pinguardtracker): Times pins against opponents.
* [`PinStatus`](#pinstatus): The state of one pin timer.
* [`OpponentPinState`](#opponentpinstate): Pin details for one opponent.
* [`DisabledRobotDetector`](#disabledrobotdetector): Spots robots that stopped moving.
* [`TrackedRobotHealthStatus`](#trackedrobothealthstatus): The result of that check.
* [`RobotHealthState`](#robothealthstate): Trust values for your own robot.

**Self-tests**

* [`HardwareStampedParams`](#hardwarestampedparams): Checks encoder offsets.
* [`PreMatchSelfTest`](#prematchselftest): A GO or NO-GO check while disabled.
* [`PitActuationSelfTest`](#pitactuationselftest): Checks motors and battery in the pit.
* [`ShadowPoseComparator`](#shadowposecomparator): Compares each camera with the fused pose.

## FieldWorldModel

Tracks pieces and robots from any sensor. A **track** is the model's memory of one object over time. Field distances are in meters.

**All times are in seconds.** Use one clock, such as `Timer.getTimestamp()`, for poses, detections, camera frames and `step`.

**Feed it**

* **`new FieldWorldModel(season, egoBumperRadiusMeters)`**: `season` supplies piece types, field size and pin rules. A null `season` throws.
* **`updateEgoPose(egoPose3d, timestampSec)`**: Adds your robot's pose. A negative or non-finite time throws. A time older than the last one is ignored.
* **`addGamePieceObservations(observations)`**: Queues piece detections. A null or empty list is ignored.
* **`addRobotObservations(observations)`**: Queues robot detections. A null or empty list is ignored.
* **`recordCameraFrame(camera, observations, timestampSec)`**: Queues one whole camera frame: its detections and the fact that the camera looked. `observations` may be empty or null. A null `camera` throws.
* **`recordEmptyCameraObservation(camera, timestampSec)`**: Queues a frame that saw no pieces.

**Run it**

* **`step(nowSec)`**: Processes everything queued and returns a new `WorldSnapshot`. Call it once per loop.
* **`getSnapshot()`**: The latest snapshot. Before the first step it is `WorldSnapshot.EMPTY`.
* **`reset()`**: Clears tracks, poses, queues and pin timers. Track ID numbers keep counting up.

Pass `step` a finite time. It does not check for `NaN` (not a number).

### What step does

1. Moves old tracks forward. The time step is 0.02 s the first time, then at most 0.25 s.
2. Drops detections more than 0.25 s old.
3. Matches piece detections, then robot detections.
4. Applies queued camera frames.
5. Removes old or weak tracks, then updates pin timers.

A detection with `ROBOT` frame is moved onto the field using your pose at its time. With no pose yet, your robot is assumed to be at (0, 0), the center of the field.

### Piece tracks

* A piece with an unknown vision class ID is ignored.
* A piece more than 0.3 m outside the field is ignored.
* A detection can match only the same class, within 0.65 m in 3D.
* An unmatched detection starts a new track.
* A matched detection older than or equal to the track's last time changes no position.
* A track is removed after 1.8 s unseen, or when its confidence falls below 0.12.

Each track matches at most one detection per step. Two cameras that report one new piece in the same step can create two tracks.

### Robot tracks

* A detection more than 0.5 m outside the field is ignored.
* Matching uses flat distance, up to 1.25 m. An ally never matches an opponent.
* The model blends two ideas: "parked" and "moving". This is a small **IMM** (interacting multiple model) filter.
* Speed is limited to 6.5 m/s on each axis.
* A track is removed after 1.5 s unseen, or when its confidence falls below 0.15.

### Camera frames and ghost pieces

A **ghost piece** is a track for a piece that is gone. A camera frame that should show a tracked piece, but does not, counts as a miss.

* Frames are only queued by `recordCameraFrame`. They take effect in the next `step`.
* A frame more than 0.25 s old at that step is skipped.
* A piece must be between the camera's minimum and maximum range.
* It must be inside the horizontal view, minus the edge margin. Height and tilt of the view are not checked.
* A tracked robot between the camera and the piece blocks the view. Field structures do not.
* Each miss multiplies the piece's confidence by 0.45.
* The second miss removes the piece. A matching detection resets the miss count.

A weak track can drop below 0.12 and disappear after one miss. Misses from different cameras add up.

Give the frame and its detections the **same timestamp**. If the frame time is more than 0.0001 s later, a piece you just saw counts as missed.

### CameraFovSpec

Describes one camera's view. **FOV** means field of view.

* **`cameraName`** (`String`): Any name. Null throws.
* **`robotToCamera`** (`Transform3d`): Where the camera sits on the robot. Null throws.
* **`horizontalFovDeg`** (`double`): View width in deg, between 0 and 180.
* **`minRangeMeters`** (`double`): Closest distance for misses, 0 or more.
* **`maxRangeMeters`** (`double`): Farthest distance for misses, more than the minimum.
* **`negativeClearMarginDeg`** (`double`, default `4.0` with `of`): Strip ignored at each side edge, in deg. It must be less than half the view.

Bad numbers throw `IllegalArgumentException`.

* **`CameraFovSpec.of(cameraName, robotToCamera, horizontalFovDeg, minRangeMeters, maxRangeMeters)`**: Uses `DEFAULT_EDGE_MARGIN_DEG`, which is 4.0.

```java
package first.robot;

import java.util.List;
import org.wpilib.math.geometry.Transform3d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.world.FieldWorldModel;
import yaece.world.FieldWorldModel.CameraFovSpec;

public final class CameraFeed {
  private final CameraFovSpec front =
      CameraFovSpec.of("front", new Transform3d(), 70.0, 0.3, 4.0);

  public void loop(
      FieldWorldModel model, List<GamePieceObservation6DoF> seen, double captureSec, double nowSec) {
    model.recordCameraFrame(front, seen, captureSec);
    model.step(nowSec);
  }
}
```

Replace `new Transform3d()` with your real camera position.

## WorldSnapshot

A read-only copy of the field. It is safe to read from another thread.

* **`timestampSec`** (`double`): Time of the step, in seconds.
* **`egoPose3d`** (`Pose3d`): Your latest pose.
* **`egoVxMps`**, **`egoVyMps`** (`double`): Your field speed in m/s, from the last two poses.
* **`gamePieces`** (`List<TrackedGamePiece>`): All piece tracks.
* **`robots`** (`List<TrackedRobot>`): All robot tracks.
* **`pinStates`** (`Map<Integer, OpponentPinState>`): Pin details by robot track ID.

`EMPTY` is a snapshot with time 0 and nothing in it.

* **`opponents()`**: Only opponent robots.
* **`allies()`**: Only ally robots.
* **`anyPinBackoffRequired()`**: `true` if any pin timer says back off.

## TrackedGamePiece

* **`trackId`** (`int`): Number of this track.
* **`pieceId`** (`String`): Piece type from the season file.
* **`visionClassId`** (`int`): Class number from your camera.
* **`pose3d`** (`Pose3d`): Position and rotation on the field.
* **`velocityMps`** (`Translation3d`): Speed in m/s.
* **`positionUncertaintyMeters`** (`double`): How unsure the position is.
* **`orientationConfidence`** (`double`): Trust in the rotation, 0 to 1.
* **`existenceConfidence`** (`double`): Trust that the piece is still there, 0 to 1.
* **`lastSeenTimestampSec`** (`double`): Time of the last detection, in seconds.

**`predictPositionAt(dtSec)`**: Position after `dtSec` seconds at the current speed. A negative value counts as 0.

## TrackedRobot

* **`trackId`** (`int`): Number of this track.
* **`affiliation`** (`RobotAffiliation`): Ally, opponent or unknown.
* **`pose3d`** (`Pose3d`): Position. The rotation is always zero.
* **`vxMps`**, **`vyMps`** (`double`): Field speed in m/s.
* **`estimatedRadiusMeters`** (`double`): Size as a circle.
* **`stationaryProbability`** (`double`): Chance that it is parked, 0 to 1.
* **`positionUncertaintyMeters`** (`double`): How unsure the position is.
* **`existenceConfidence`** (`double`): Trust that it is there.
* **`occluded`** (`boolean`): `true` when unseen for more than 0.15 s.
* **`lastSeenTimestampSec`** (`double`): Time of the last detection, in seconds.

**Methods**

* **`speedMps()`**: Flat speed.
* **`predictPositionAt(dtSec)`**: A `Translation2d` after `dtSec` seconds.
* **`predictUncertaintyRadiusAt(dtSec)`**: An uncertainty radius that grows with time. Moving robots grow faster.

## EgoPoseBuffer

A **ring buffer** of your robot's poses. When full, the newest pose replaces the oldest. `FieldWorldModel` keeps 200 samples.

* **`new EgoPoseBuffer(capacity)`**: At least 2, or it throws.
* **`addSample(pose3d, timestampSec)`**: Time is in seconds. Negative or non-finite throws. Older samples are ignored. A time within 0.000001 s replaces the last pose.
* **`latestPose()`**: The newest pose, or empty.
* **`sampleAt(queryTimestampSec)`**: The pose at a past time, blended between samples. Outside the stored range you get the oldest or newest.
* **`estimatePlanarVelocity()`**: `[vx, vy]` in m/s from the last two samples. Zeros if it cannot tell.
* **`maxAbsYawRateInWindow(startSec, endSec)`**: Fastest turn rate in rad/s during the time window. Returns 0 with too little data.
* **`clear()`**: Removes all samples.

## HonestZoneVisionFilter

Limits a full list of pieces to what a real robot could see. This is useful when a simulator knows every piece.

You call it yourself. `FieldWorldModel` and `YaeceEngine` do not use it. Coordinates start at the field center, and your alliance wall is at +X. If you are Red, change the sign of every x and y first.

* **`new HonestZoneVisionFilter()`**: Uses `Config.REBUILT_2026_BLUE`.
* **`new HonestZoneVisionFilter(config)`**: Your own settings. Null throws.
* **`filter(timestampSec, robotXMeters, robotYMeters, candidates)`**: Returns a `FilterResult`. Time is in seconds. A null list throws.
* **`reportSelfScoredPieces(count)`**: Adds half of `count` to each Neutral belief, up to the maximum. Zero or less is ignored.
* **`getBeliefNeutralNorth()`**, **`getBeliefNeutralSouth()`**: Current beliefs.
* **`reset()`**: Sets both beliefs to the start value and forgets the last time.
* **`isOccludedByCircle(ax, ay, bx, by, cx, cy, radius)`**: A static test. `true` if a circle blocks the line from A to B. A radius of 0 or less never blocks.

### How filter works

A **belief** is a guess of how many pieces sit in one half of the Neutral Zone.

1. Both beliefs shrink by the decay rate times the seconds since the last call.
2. Null pieces and pieces with non-finite positions are skipped.
3. Pieces at or past the opposing zone line (X at or below it) are dropped.
4. **Onboard list:** pieces in range and not hidden by your Hub. The nearest come first, up to the cap.
5. **Driver station list:** other pieces in your Alliance Zone, nearest first, up to the cap.
6. Onboard Neutral pieces update the belief for their half.

A piece cut by the onboard cap does not move to the driver station list. A half with no visible pieces keeps its belief and only decays.

An update blends the old belief with `seen * sweepScaleFactor`. That estimate is capped at the start belief.

If a half shows no pieces and its belief is 6 or more, a **prior** is added. A prior is a guessed piece for the robot to go check. It has confidence 0.25.

* North: ID -101, at Y center minus 1.5 m.
* South: ID -102, at Y center plus 1.5 m.
* Both: X halfway between the two zone lines, Z 0.075 m.

A non-finite time skips the decay. The robot position is not checked for bad values.

```java
package first.robot;

import java.util.List;
import yaece.world.HonestZoneVisionFilter;
import yaece.world.HonestZoneVisionFilter.CandidatePiece;

public final class VisionLimit {
  private final HonestZoneVisionFilter filter = new HonestZoneVisionFilter();

  public List<CandidatePiece> visible(
      double nowSec, double x, double y, List<CandidatePiece> all) {
    return filter.filter(nowSec, x, y, all).allObservations();
  }
}
```

### Config

Defaults are from `REBUILT_2026_BLUE`.

* **`onboardRangeMeters`** (`double`, default `6.0`): Onboard sight range in meters.
* **`maxOnboardDetections`** (`int`, default `24`): Onboard cap per call.
* **`maxDriverStationDetections`** (`int`, default `12`): Driver station cap per call.
* **`allianceZoneMinXMeters`** (`double`, default `3.02`): Edge of your zone. Must be greater than `opposingZoneMaxXMeters`.
* **`opposingZoneMaxXMeters`** (`double`, default `-3.02`): Edge of their zone.
* **`fieldCenterYMeters`** (`double`, default `0.0`): Splits North (at or below) from South (above).
* **`hubCenterXMeters`** (`double`, default `3.645`): Hub center X.
* **`hubCenterYMeters`** (`double`, default `0.0`): Hub center Y.
* **`hubOcclusionRadiusMeters`** (`double`, default `0.75`): Size of the circle that blocks sight.
* **`initialNeutralHalfBelief`** (`double`, default `180.0`): Start belief per half, in pieces.
* **`maxNeutralHalfBelief`** (`double`, default `200.0`): Highest belief.
* **`neutralDecayPerSec`** (`double`, default `1.1`): Pieces removed per second.
* **`sweepBlendAlpha`** (`double`, default `0.15`): Weight of a new look, above 0 and up to 1.
* **`sweepScaleFactor`** (`double`, default `4.0`): Turns a seen count into an estimate.

Most bad values throw `IllegalArgumentException`. The field center and Hub center values are not checked.

### CandidatePiece

* **`id`** (`int`): Your ID for the piece. Keep -101 and -102 free.
* **`xMeters`**, **`yMeters`**, **`zMeters`** (`double`): Field position.
* **`confidence`** (`double`): Passed through. The filter does not use it.

### FilterResult

* **`onboardDetections`** (`List<CandidatePiece>`): The onboard list.
* **`driverStationDetections`** (`List<CandidatePiece>`): The driver station list.
* **`syntheticNeutralPriors`** (`List<CandidatePiece>`): The guessed pieces.
* **`beliefNeutralNorth`**, **`beliefNeutralSouth`** (`double`): Beliefs after this call.

**`allObservations()`** joins the three lists in that order.

## HungarianMatcher

The **Hungarian algorithm** finds the pairing with the lowest total cost.

* **`solve(cost, maxAllowedCost)`**: `cost[track][detection]` must be a rectangle of values 0 or more. It returns one detection index per track, or -1. Pairs above `maxAllowedCost` are never matched.

## JpdaTrackAssociator

**JPDA** (joint probabilistic data association) shares one detection between nearby tracks as weights. `FieldWorldModel` does not use it.

* **`new JpdaTrackAssociator(sigmaMeters, gateSigma, clutterDensity)`**: Position noise, match limit in multiples of noise, and the score for "no match". All must be positive.
* **`associate(tracks, detections)`**: Takes two lists of `Translation2d`. Returns `AssociationWeights`. Null lists throw.

A detection farther than `gateSigma * sigmaMeters` gets weight 0. A null or non-finite track gets a miss chance of 1.

### AssociationWeights

* **`trackToDetection`** (`double[][]`): Weight for each track and detection.
* **`missProbability`** (`double[]`): Chance each track matched nothing.

## QuaternionSlerp

**Slerp** turns smoothly from one rotation to another along the shortest path.

* **`slerp(a, b, alpha)`**: 0 gives `a` and 1 gives `b`. Values outside are limited.
* **`angularDistanceRad(a, b)`**: The angle between two rotations in radians.

## SlotOccupancyGrid

Remembers if each scoring slot is full. It uses **log-odds**, a running score that hits push up and misses push down.

* **`new SlotOccupancyGrid()`**: Uses the constants below.
* **`new SlotOccupancyGrid(pHit, pMiss, pMin, pMax, occupiedThreshold, freeThreshold)`**: Needs `pHit` above 0.5 and `pMiss` below 0.5. The thresholds are not checked.
* **`recordHit(slotId, timestampSec)`**: Saw a piece. Returns the new probability.
* **`recordMiss(slotId, timestampSec)`**: Saw it empty. Returns the new probability.
* **`getProbability(slotId)`**: An unknown slot gives 0.5.
* **`isOccupied(slotId)`**, **`isFree(slotId)`**: Compare with the thresholds.
* **`getLastUpdateSec(slotId)`**: Time of the last report, or `NaN`.
* **`getOccupiedSlotIds()`**: All full slots.
* **`clear()`**: Forgets every slot.
* **`probToLogOdds(p)`**, **`logOddsToProb(l)`**: Static converters.

The constants are `DEFAULT_P_HIT` 0.70, `DEFAULT_P_MISS` 0.40, `DEFAULT_P_MIN` 0.12 and `DEFAULT_P_MAX` 0.97. `DEFAULT_OCCUPIED_THRESHOLD` is 0.65 and `DEFAULT_FREE_THRESHOLD` is 0.35.

With defaults, a fully confirmed slot stops being "occupied" after 8 misses. It becomes "free" after 11.

## PinGuardTracker

A **pin** is holding an opponent so it cannot move. This class times each one. `FieldWorldModel` already runs it.

* **`new PinGuardTracker(rules, egoBumperRadiusMeters)`**: `rules` is a `PinRuleSpec`. Null throws.
* **`update(egoPosition, trackedRobots, dtSec)`**: Advances timers by `dtSec` seconds. Returns a read-only map by track ID. Only opponents are timed.
* **`reset()`**: Clears all timers.

A timer starts when the bumper gap is 0.22 m or less and the opponent moves at 0.35 m/s or less. Your own speed is not checked.

The timer counts until the gap reaches the rule's separation distance. A timer is lost if the track disappears.

## PinStatus

* **`FREE`**: No count.
* **`PINNING_ACTIVE`**: The count is running.
* **`COOLDOWN_PAUSED`**: You backed away, so the count is paused. It clears after the cooldown time.

If you come back early, the count resumes. `PinRuleSpec.FRC_DEFAULT` uses 1.83 m separation and 3.2 s cooldown.

## OpponentPinState

* **`trackId`** (`int`): The opponent's track.
* **`status`** (`PinStatus`): The state.
* **`activePinSeconds`** (`double`): Pin time so far.
* **`cooldownElapsedSeconds`** (`double`): Time backed away.
* **`backoffRequired`** (`boolean`): `true` once pin time reaches the trigger (2.2 s by default). It clears when the count resets.
* **`separationMeters`** (`double`): Bumper gap.

## DisabledRobotDetector

Flags robots that stopped moving. Nothing else in YAECE calls it, so you feed it yourself.

* **`new DisabledRobotDetector()`**: Dead after 4.0 s, suspect after 2.0 s, still within 0.12 m, recover at 0.30 m, turn limit 0.10 rad.
* **`new DisabledRobotDetector(deadPersistenceSec, suspectPersistenceSec, immobileRadiusMeters, recoveryRadiusMeters, immobileHeadingRad)`**: Your own values. Bad values throw.
* **`addExclusionZone(zone)`**: A place where standing still is fine, such as a shooting spot.
* **`setManualDisabled(robotId, disabled)`**: An operator override.
* **`update(robotId, pose, timestampSec)`**: Takes a `Pose2d` and a time in seconds. Returns the status. Non-finite values and older times are ignored.
* **`statusOf(robotId)`**: Unknown robots are `ACTIVE`.

Moving 0.12 m or turning 0.10 rad restarts the clock. A robot marked dead must move 0.30 m, or turn 0.10 rad, to recover.

### ExclusionZone

* **`minX`**, **`minY`**, **`maxX`**, **`maxY`** (`double`): A box in meters. Reversed or non-finite bounds throw.

**`contains(pos)`** is `true` inside the box or on its edge.

## TrackedRobotHealthStatus

* **`ACTIVE`**: Normal.
* **`SUSPECTED_DEAD`**: Still for the suspect time.
* **`DISABLED_MANUAL`**: Marked by the operator.
* **`DISCONNECTED_AUTO`**: Still for the dead time.

**`isConfirmedInactive()`** is `true` for the last two.

## RobotHealthState

Values about your own robot. `YaeceEngine.updateRobotHealth` stores them, but the engine does not use them to choose actions. You can log them with `YaeceDataLogSink`.

* **`odometryConfidence`** (`double`): Trust in your pose, limited to 0 to 1.
* **`isSkiddingOrTilted`** (`boolean`): Wheels slipping or robot tilted.
* **`maxSpeedThrottleFactor`** (`double`): Speed scale, limited to 0.25 to 1.
* **`collisionDetected`** (`boolean`): A recent hard hit.

`NOMINAL` is `(1.0, false, 1.0, false)`. `NaN` is not corrected.

## HardwareStampedParams

Checks that encoder magnet offsets match this robot's saved values. This catches a controller moved between robots.

* **`new HardwareStampedParams(chassisId, expectedMagnetOffsetsRot, toleranceRot)`**: Offsets are in rotations, by name. Tolerance must be positive. `DEFAULT_MAGNET_TOLERANCE_ROT` is 0.001.
* **`getChassisId()`**: The robot's name.
* **`validate(liveMagnetOffsetsRot)`**: Fails on a null map, a missing or non-finite value, or too big a difference.

Extra live entries are ignored. An empty expected map always passes. Make sure your expected values are real numbers.

### ValidationResult

* **`valid`** (`boolean`): Passed or not.
* **`mismatchReason`** (`String`): The first problem, or `"OK"`.

## PreMatchSelfTest

Runs checks while disabled. It moves nothing.

* **`new PreMatchSelfTest(hardwareParams, linkWatchdog, shadowComparator)`**: Null arguments throw.
* **`evaluate(inputs)`**: Returns a `Report`.

**The seven checks**

* Encoder offsets must match.
* Coprocessor link: degraded warns, failsafe fails.
* Cameras: the worst `ShadowPoseComparator` result. With no results it passes.
* Battery: below `FAIL_BATTERY_VOLTS` (11.8) or non-finite fails. Below `WARN_BATTERY_VOLTS` (12.3) warns.
* Start pose: missing fails. More than `MAX_AUTO_START_POS_ERR_METERS` (0.5) or `MAX_AUTO_START_HEADING_ERR_DEG` (10) fails.
* A practice profile while the field system (FMS) is attached fails.
* A field map hash mismatch warns. A null expected hash passes.

A hash is a short fingerprint of a file. A pose made of `NaN` values passes the start check, so check your inputs.

### Inputs

* **`batteryVolts`** (`double`): Volts.
* **`fmsAttached`** (`boolean`): Connected to the field.
* **`practiceProfileActive`** (`boolean`): Practice settings are on.
* **`expectedFieldMapHash`**, **`actualFieldMapHash`** (`String`): Map fingerprints.
* **`expectedAutoStartPose`**, **`actualRobotPose`** (`Pose2d`): Planned and real start.
* **`liveMagnetOffsetsRot`** (`Map<String, Double>`): Offsets in rotations.
* **`nowSec`** (`double`): Seconds, on the same clock as the link watchdog.

### Report, CheckItem and Severity

* **`Report`**: **`overall`** (`Severity`) and **`items`** (`List<CheckItem>`). **`isGoForMatch()`** is `true` unless overall is `FAIL`.
* **`CheckItem`**: **`name`**, **`severity`**, **`detail`**.
* **`Severity`**: **`PASS`**, **`WARN`**, **`FAIL`**.

## PitActuationSelfTest

Judges numbers you measured while moving each mechanism in the pit. It does not move motors itself.

* **`evaluate(mechanismSamples, batteryPulse)`**: Returns a `Report`. A null list throws. A null pulse skips the battery check.

For each mechanism, these fail: a null sample, non-finite data, no motion, wrong direction or too little travel. High peak current only warns.

The battery check finds **internal resistance**: rest volts minus load volts, divided by load amps. The load must be above 1 A.

* **`FAIL_LOAD_VOLTAGE_VOLTS`**: 10.5. Below this fails.
* **`FAIL_BATTERY_RINT_OHMS`**: 0.040. Above this fails.
* **`WARN_BATTERY_RINT_OHMS`**: 0.025. Above this warns.

An empty list with a null pulse reports `PASS`. Check that you sent samples.

### MechanismSample

* **`name`** (`String`): Mechanism name.
* **`commandedDutyCycle`** (`double`): Motor output you asked for.
* **`measuredDeltaUnits`** (`double`): How far the encoder moved.
* **`minExpectedAbsDeltaUnits`** (`double`): Smallest acceptable travel.
* **`peakCurrentAmps`**, **`maxAllowedCurrentAmps`** (`double`): Measured and allowed current.

### BatteryLoadPulse

* **`restVoltageVolts`**, **`loadVoltageVolts`** (`double`): Volts before and during the load.
* **`loadCurrentAmps`** (`double`): Amps during the load.

### Pit Report, CheckResult and Severity

* **`Report`**: **`overall`**, **`batteryInternalResistanceOhms`** (`NaN` if not measured) and **`results`**. **`isPitReady()`** is `true` unless overall is `FAIL`.
* **`CheckResult`**: **`name`**, **`severity`**, **`detail`**.
* **`Severity`**: **`PASS`**, **`WARN`**, **`FAIL`**.

## ShadowPoseComparator

Compares each camera's pose with your main fused pose, without using it to drive.

* **`new ShadowPoseComparator()`**: Warn above 6 deg. Fail above 15 deg or 1.0 m.
* **`new ShadowPoseComparator(warnHeadingDeg, failHeadingDeg, failTranslationMeters)`**: Your own limits. They are not checked.
* **`compare(sourceName, shadowPose, fusedPose)`**: Returns a `SourceHealth` and stores it. Null arguments throw.
* **`getLatestHealth()`**: The newest result for each camera. Results never expire.

A `NaN` pose reads as `OK`, so filter bad poses first.

### SourceHealth and HealthLevel

* **`sourceName`** (`String`): Camera name.
* **`translationErrorMeters`** (`double`): Distance apart.
* **`headingErrorDeg`** (`double`): Angle apart.
* **`level`** (`HealthLevel`): **`OK`**, **`WARN`** or **`FAIL`**.
