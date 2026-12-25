---
description: Choose the next action, plan the drive and decide when to shoot.
icon: chess
---

# yaece.tactics

This package decides what the robot should do next. It recommends actions and computes helper values. Your robot code still drives the motors.

Guides:

* [How do I choose the next game piece?](../../documentation/how-to/choose-the-next-game-piece.md)
* [How do I plan scoring and the endgame?](../../documentation/how-to/plan-scoring-and-endgame.md)
* [How do I gate shots on the move?](../../documentation/how-to/gate-shots-on-the-move.md)

**Main engine**

* [`YaeceEngine`](#yaeceengine): One object that runs the world model and the arbiter.
* [`EncounterArbiter`](#encounterarbiter): Picks the best action.
* [`TacticalRecommendation`](#tacticalrecommendation): The action it picked.
* [`EncounterIntent`](#encounterintent): The list of action types.
* [`RobotInventoryState`](#robotinventorystate): What the robot is holding.
* [`RobotKinematicsSpec`](#robotkinematicsspec): How fast your robot is.
* [`DynamicScoringState`](#dynamicscoringstate): Live scoring changes.
* [`YaeceDiagnostic`](#yaecediagnostic): Checks your setup at boot.

**Pickup cycles**

* [`TacticalCycleArbiter`](#tacticalcyclearbiter): Gather, score or shuttle, and which piece.
* [`TacticalCycleConfig`](#tacticalcycleconfig): When to score.
* [`ShuttleStrategyConfig`](#shuttlestrategyconfig): When to shuttle.
* [`TargetLockConfig`](#targetlockconfig): How long to chase one piece.
* [`ClumpSelectionConfig`](#clumpselectionconfig): How to rank groups of pieces.
* [`QuadraticPickupPlanner`](#quadraticpickupplanner): A curved pickup path.

**Aiming and alignment**

* [`ShotReadinessGate`](#shotreadinessgate): Says when to shoot.
* [`ShootOnTheMoveSolver`](#shootonthemovesolver): Aims while driving.
* [`EncounterHeadingController`](#encounterheadingcontroller): Turns the robot.
* [`EncounterHeadingConfig`](#encounterheadingconfig): Settings for turning.
* [`PolarAutoAlignController`](#polarautoaligncontroller): Drives to a pose.

**Field, safety and defense**

* [`FieldPathfinder`](#fieldpathfinder): A path around obstacles.
* [`LaneClearanceChecker`](#laneclearancechecker): Checks zones and blocked lanes.
* [`ZoneConstraintEnforcer`](#zoneconstraintenforcer): Keeps a point on one side of a line.
* [`DefenseInterceptor`](#defenseinterceptor): Where to play defense.
* [`CollisionDetector`](#collisiondetector): Notices a stalled drive.
* [`HazardAutoTuck`](#hazardautotuck): Says when to stow.
* [`MechanismSafetyConfig`](#mechanismsafetyconfig): Protects an extended intake.

## YaeceEngine

The engine takes your robot pose and camera results. Each loop, it returns one recommendation. A **pose** is a position plus a direction.

**Create it**

* **`builder(season)`**: Starts a `Builder` from a `SeasonConfig`.
* **`withAlliance(alliance)`**: Default `BLUE`.
* **`withKinematics(kinematics)`**: Default `FRC_SWERVE_DEFAULT`.
* **`withScoutingPriors(scoutingPriors)`**: Default is an empty registry.
* **`build()`**: Creates the engine.

A `null` value throws `NullPointerException`.

**Each loop**

* **`updateEgoPose(egoPose3d, timestampSec)`**: Your robot pose.
* **`feedGamePieces(observations)`**: Pieces your sensors saw.
* **`feedRobots(observations)`**: Other robots your sensors saw.
* **`updateAndEvaluate(fpgaTimestampSec, inventory, period, matchTimeRemainingSec)`**: Updates the world and returns the recommendation. A negative or non-finite timestamp throws.

Match time is limited to the season's range. A `NaN` match time is not caught.

**Modes**

* **`setAlliance(alliance)`**: Changes sides.
* **`setPlayMode(mode)`** and **`togglePlayMode()`**: Offense or defense. Starts on offense.
* **`setDefenseStrategyMode(mode)`**: Starts as `AUTO_ADAPTIVE`.
* **`setOptimizationObjective(objective)`** and **`toggleOptimizationObjective()`**: Match points or ranking points. Starts on match points.

**Live scoring** (see [`DynamicScoringState`](#dynamicscoringstate))

* **`setDynamicKeyActive(key, active)`**
* **`setDynamicKeyMultiplier(key, multiplier)`**
* **`setDynamicKeyBonusPoints(key, flatBonusPoints)`**
* **`setDynamicKeyTimeRemaining(key, secondsRemaining)`**
* **`getDynamicScoringState()`**

**Scores and scouting**

* **`recordSelfScored(siteId, pieceId, period, elapsedMatchSec)`**: Tells the score ledger that you scored.
* **`getScoreProjection(elapsedMatchSec)`**: A predicted score.
* **`bindOpponentTrackToTeam(trackId, teamNumber)`**: Links a tracked robot to scouting data.
* **Getters:** `getLedger()`, `getScoutingPriors()`, `getWorldSnapshot()`, `getLatestRecommendation()`.

**Dashboard and coprocessor**

* **`enableNetworkTablesConsole()`**: Turns on the driver console. Each update then reads its modes. Your mode setters also update it.
* **`enableAdvantageScopeTelemetry(verbosity)`**: Publishes data for AdvantageScope.
* **`enableCoprocessorNtBridge()`**: Reads pieces and LiDAR data from a coprocessor over NetworkTables.

**Health and reset**

* **`updateRobotHealth(health)`** and **`getRobotHealth()`**: Store and read a health value. The arbiter does not use it.
* **`resetForMatch()`**: Clears the world, scores, arbiter, live keys and team links. It keeps your modes.

### Builder

`YaeceEngine.Builder` holds the settings above until `build()`.

## EncounterArbiter

An **arbiter** picks one winner from many choices. This one ranks actions by points per second.

* **`new EncounterArbiter(season, kinematics)`**
* **`new EncounterArbiter(season, kinematics, scoutingPriors)`**
* **`evaluate(world, ledger, inventory, ourAlliance, period, matchTimeRemainingSec, playMode, defenseStrategyMode, optimizationObjective)`**: Returns a recommendation with no live scoring changes.
* **`evaluate(world, ledger, inventory, ourAlliance, period, matchTimeRemainingSec, playMode, defenseStrategyMode, optimizationObjective, dynamicScoring)`**: The same, with live changes. `null` means none.
* **`reset()`**: Forgets the last choice.

A `null` world, ledger or inventory throws.

**On defense** it asks `DefenseInterceptor`.

**On offense, scoring** is considered only if you hold a piece and can score:

* Full sites are skipped.
* A site that closes before you arrive is skipped.
* An inactive site may give `HOLD_STAGE`, if it opens within 3.5 s or you are full.
* A blocked lane also gives `HOLD_STAGE`.
* Unfinished bonus goals raise a site's value. Ranking point goals count only in ranking point mode.

**On offense, gathering** is considered only if you have room. It skips a piece when:

* The piece is in a no-entry area.
* Another robot would get there first.
* The piece is tilted too far for your intake.
* No site can score it.

**To stop flip-flopping**, the last choice gets a 15% bonus. It gets 30% during the first 0.35 s.

It never recommends `SHUTTLE`. Use `TacticalCycleArbiter` for that.

## TacticalRecommendation

* **`intent`** (`EncounterIntent`): What to do.
* **`targetPose3d`** (`Pose3d`): Where to go. It may be a detour point, not the final goal.
* **`targetId`** (`String`): A site, `piece:N`, `opponent:N` or `zone:` name.
* **`pieceId`** (`String`): The game piece type.
* **`utilityScore`** (`double`): The rank value. Scales differ between action types.
* **`estimatedTimeSec`** (`double`): Estimated time in seconds.
* **`stowMechanisms`** (`boolean`): `true` if you should pull mechanisms in.
* **`activeDefenseStrategy`** (`DefenseStrategyMode`): `null` on offense.
* **`reason`** (`String`): Text for the driver or logs.

A `null` intent or pose throws. `null` text becomes empty.

* **`idle(currentPose, reason)`**: Builds an `IDLE` result.

## EncounterIntent

* **`SCORE`**: Drive to a site and score.
* **`GATHER`**: Drive to a piece and pick it up.
* **`SHUTTLE`**: Move pieces back toward your side while your site is inactive.
* **`HOLD_STAGE`**: Wait at a staging pose.
* **`DEFEND_INTERCEPT`**: Block an opponent.
* **`DEFEND_PIN_RETREAT`**: Back away to end a pin. The distance comes from the season file.
* **`IDLE`**: Nothing useful to do.

## RobotInventoryState

* **`heldCountsByPieceId`** (`Map<String, Integer>`): How many of each type you hold.
* **`mechanismReadyToScore`** (`boolean`)
* **`mechanismReadyToIntake`** (`boolean`)

A `null` map becomes empty.

**Create one**

* **`empty()`**: Holding nothing, both mechanisms ready.
* **`holding(pieceId)`**: One piece.
* **`holding(pieceId, count)`**: `count` pieces. Zero or less gives `empty()`.

**Questions**

* **`totalHeld()`** and **`countOf(pieceId)`**: Counts.
* **`hasAnyHeld()`**: `true` if holding anything.
* **`canHoldAnother(season, spec)`**: Checks intake readiness, the total limit and the limit for that type.

## RobotKinematicsSpec

**Kinematics** describes motion: speed and acceleration. `FRC_SWERVE_DEFAULT` sets these values.

* **`maxSpeedMps`** (`double`, default `4.5`): m/s.
* **`maxAccelMps2`** (`double`, default `6.0`): m/s^2.
* **`bumperRadiusMeters`** (`double`, default `0.45`): m.
* **`nominalIntakeCycleSec`** (`double`, default `0.65`): Seconds to pick up.
* **`nominalScoreCycleSec`** (`double`, default `0.85`): Seconds to score.
* **`stowMechanismsInDefense`** (`boolean`, default `true`)

Speed, acceleration and radius must be positive. Times cannot be negative. Bad values throw.

* **`estimateTravelTimeSec(distanceMeters)`**: Time to drive that far, starting and ending stopped.

## DynamicScoringState

Some sites turn on and off during a match, or change their points. A **key** is the name a site uses for that switch.

* **`setKeyActive(key, active)`**: Turns a key on or off.
* **`setKeyMultiplier(key, multiplier)`**: Multiplies points. Default 1.0. Cannot be negative.
* **`setKeyBonusPoints(key, flatBonusPoints)`**: Adds points per piece. Default 0.
* **`setKeyTimeRemainingSec(key, secondsRemaining)`**: Time left in the current state. It does not count down by itself. Update it yourself.
* **`evaluateSite(season, site, period, elapsedMatchSec)`**: Combines timed rules from the season file with your keys.
* **`reset()`**: Clears all keys.

A blank key or bad number throws.

### EffectiveSiteScoring

* **`active`** (`boolean`): `false` if off, or worth zero points.
* **`effectiveBasePoints`** (`double`): Points now.
* **`activeWindowRemainingSec`** (`double`): Time left while on. Infinity if untimed.
* **`inactiveTimeUntilOpenSec`** (`double`): Time until it opens. Infinity if unknown.

## YaeceDiagnostic

Run this at robot boot to catch setup mistakes.

* **`generateReport(season, engine)`**
* **`generateReport(season, engine, hooks)`**: `hooks` are your command callbacks.
* **`printReport(season, engine, hooks)`**: Also prints the report.

Errors: no game pieces, or no scoring sites. Warnings: a site worth zero points, a timed rule that matches no site, or no stow hook.

`engine` and `hooks` may be `null`. A `null` season throws.

### DiagnosticReport

* **`healthy`** (`boolean`): `true` when there are no errors.
* **`warnings`** and **`errors`** (`List<String>`)
* **`formattedReport`** (`String`): Text to print.

## TacticalCycleArbiter

This class handles a gather and score loop for hopper robots. It is separate from `YaeceEngine`. You call it yourself.

A **Schmitt trigger** uses two limits: one to start and one to stop. This keeps the choice from flickering.

**Create it**

* **`new TacticalCycleArbiter()`**: All defaults.
* **`new TacticalCycleArbiter(cycleConfig, shuttleConfig, targetLockConfig)`**: Default clump settings.
* **`new TacticalCycleArbiter(cycleConfig, shuttleConfig, targetLockConfig, clumpConfig)`**

A `null` config throws.

**Choose the action**

* **`evaluateCycleIntent(siteActive, secondsRemainingInWindow, matchTimeRemainingSec, heldCount, maxCapacity)`**: Returns the action.

When your site is active:

* It enters `SCORE` at 40% full. Near the end of a window or match, 20%.
* It stays in `SCORE` until you hold 0 pieces.
* Otherwise it returns `GATHER`.

When your site is inactive:

* With shuttling on and more than 6.5 s left, it enters `SHUTTLE` at 40% full.
* It leaves `SHUTTLE` at 2 pieces or fewer.
* Otherwise it returns `HOLD_STAGE` if full, or `GATHER`.

{% hint style="warning" %}
With capacity 6 or less, default shuttle settings can flip between `SHUTTLE` and `GATHER` every call. Lower `shuttleExitMaxHeld` for small hoppers.
{% endhint %}

**Choose a piece**

* **`selectLockedTarget(egoPos, vxMps, vyMps, candidates, nowSec, fieldLengthMeters, fieldWidthMeters)`**: The simple version. It prefers close pieces in your driving direction.
* **`selectOptimalClumpTarget(egoPos, vxMps, vyMps, candidates, otherRobots, remainingCapacity, nowSec, fieldLengthMeters, fieldWidthMeters, minAllowedX, maxAllowedX)`**: Ranks pieces by expected pieces per second.

The clump version works like this:

* It drops pieces outside `minAllowedX` to `maxAllowedX`. X is 0 at the center line and positive on the Blue half.
* It estimates rolling speed from the last call and predicts where each piece will be.
* It keeps predicted points at least 0.2 m from the walls.
* It favors groups, short drives and small turns.
* It lowers the score if another robot will likely arrive first.

It returns the **predicted** point. Call it every loop. Speed is estimated only if calls are 0.25 s apart or less.

An empty list returns an empty `Optional`. Do not put `null` in the list, or the clump version throws.

**Target lock**

A lock keeps chasing the same piece for up to 2.4 s. Then that spot is ignored for 8 s, within 0.9 m. The clump version can return it once more before ignoring it.

**Helpers**

* **`offsetWallHuggingTarget(target, fieldLengthMeters, fieldWidthMeters)`**: Moves a point away from the walls so the robot fits.
* **`clearTargetLock()`**: Drops the lock.
* **`getLockedTarget()`** and **`getActiveCycleIntent()`**: Current values.
* **`reset()`**: Clears everything.

## TacticalCycleConfig

* **`scoreEnterFraction`** (`double`, default `0.40`): How full to start scoring. Above 0, up to 1.
* **`scoreExitMinHeld`** (`int`, default `0`): Stop scoring at this count. Keep it below the start count.
* **`lowWindowLeadSec`** (`double`, default `4.5`): When a window or match counts as ending, in seconds.
* **`lowWindowScoreFraction`** (`double`, default `0.20`): How full to start scoring then.

Out-of-range values throw.

**Methods**

* **`defaults()`**: The values above.
* **`builder()`** and **`toBuilder()`**: Make a changed copy.
* **`scoreEnterCount(maxCapacity)`**: The piece count to start scoring. At least 1.
* **`lowWindowScoreCount(maxCapacity)`**: The lower count near the end.

### Builder

Each config builder has one method per setting, then `build()`.

## ShuttleStrategyConfig

To **shuttle** is to move pieces toward your side while you cannot score.

* **`enableInactiveShuttling`** (`boolean`, default `true`)
* **`inactivePreloadLeadSec`** (`double`, default `6.5`): Stop shuttling this many seconds before your site opens.
* **`shuttleEnterFraction`** (`double`, default `0.40`): How full to start. Above 0, up to 1.
* **`shuttleExitMaxHeld`** (`int`, default `2`): Stop at this count.

Out-of-range values throw.

* **`defaults()`**, **`builder()`**, **`toBuilder()`**: Create settings.
* **`isShuttlingAllowed(siteActive, secondsRemainingInWindow)`**: `true` if enabled, inactive and early enough.
* **`shuttleEnterCount(maxCapacity)`**: The start count.

## TargetLockConfig

* **`trackingRadiusMeters`** (`double`, default `0.95`): How far a locked piece may move and still match.
* **`lockTimeoutSec`** (`double`, default `2.4`): Give up after this long.
* **`blacklistDurationSec`** (`double`, default `8.0`): Ignore it for this long.
* **`forwardSweepWeight`** (`double`, default `0.75`): Extra cost for turning, in the simple version.
* **`tightCornerExclusionMeters`** (`double`, default `0.18`): Ignore pieces this close to two walls. 0 turns it off.

Negative or non-finite values throw. The timeout must be above zero.

**Methods:** `defaults()`, `builder()`, `toBuilder()`.

## ClumpSelectionConfig

A **clump** is a group of pieces close together.

* **`clumpRadiusMeters`** (`double`, default `1.35`): Pieces this close add to the group.
* **`nominalGatherSpeedMps`** (`double`, default `3.8`): Your usual speed, m/s.
* **`rollingFrictionMps2`** (`double`, default `0.95`): How fast a ball slows, m/s^2.
* **`maxLeadTimeSec`** (`double`, default `1.25`): Longest look-ahead.
* **`maxEstimatedPieceSpeedMps`** (`double`, default `4.5`): Speed limit for estimates.
* **`frameMatchRadiusMeters`** (`double`, default `0.40`): Match radius between two calls.
* **`turnPenaltySec`** (`double`, default `0.55`): Time cost of turning around.
* **`sweepTimePerPieceSec`** (`double`, default `0.22`): Time per piece.
* **`approachOverheadSec`** (`double`, default `0.35`): Fixed time per trip.
* **`lockHysteresisMultiplier`** (`double`, default `1.15`): Bonus for the current target.
* **`contestedRobotRadiusMeters`** (`double`, default `2.2`): How close a rival must be to matter.
* **`contestedLeadMarginMeters`** (`double`, default `0.90`): How much closer it must be than you.
* **`contestedAvailabilityFactor`** (`double`, default `0.35`): Score multiplier if it is.
* **`wallApproachClearanceMeters`** (`double`, default `0.56`): Used by `offsetWallHuggingTarget`.

It throws if the clump radius, gather speed or overhead is zero or less. It also throws if the lock bonus is below 1. Other bad values are not checked.

**Methods:** `defaults()`, `builder()`, `toBuilder()`.

## QuadraticPickupPlanner

A **quadratic** path is a smooth curve with constant acceleration.

* **`new QuadraticPickupPlanner()`**: Tolerances of 1.0 m and 1.0 m/s.
* **`new QuadraticPickupPlanner(posToleranceMeters, velToleranceMps)`**: Both must be positive.
* **`fitThroughTarget(seqnum, startPos, startVel, targetPos, durationSec, reward)`**: Builds a curve that reaches the target. Duration is at least 0.1 s.
* **`offer(candidate, intakePos, intakeVel)`**: Accepts the curve if its start matches your intake now. Returns `false` for `null`, a negative `seqnum` or a mismatch.
* **`getActive()`**: The accepted curve, or `null`.
* **`clear()`**: Removes it.

The constants are `DEFAULT_POS_TOLERANCE_METERS`, `DEFAULT_VEL_TOLERANCE_MPS` and `DEFAULT_LOOKAHEAD_MAX_SEC`. The last one (3.0 s) is not enforced.

### QuadraticTrajectory

* **`seqnum`** (`long`): An ID number.
* **`x0`**, **`x1`**, **`x2`** (`double`): X is `x0 + x1*t + x2*t*t`.
* **`y0`**, **`y1`**, **`y2`** (`double`): Y uses the same form.
* **`reward`** (`double`): Stored for you. The planner ignores it.

**Methods:** `samplePosition(tSec)` and `sampleVelocity(tSec)`. A negative time counts as 0.

## ShotReadinessGate

This class answers one question: should the robot shoot now?

{% hint style="danger" %}
The volley and dynamic methods **release the shot after a timeout**, even when aim is bad. Add your own safety checks before you feed.
{% endhint %}

**What the target pose means**

`targetPose3d` is where the **robot** should stand, and which way it should face. It is **not** the goal. The position check compares your robot to this point, with a 0.08 m limit.

**Create it**

* **`new ShotReadinessGate()`**: All defaults.
* **`new ShotReadinessGate(config)`**
* **`new ShotReadinessGate(config, volleyConfig)`**
* **`new ShotReadinessGate(config, volleyConfig, dynamicConfig)`**

A `null` config throws.

**Three ways to ask**

* **`evaluate(egoPose3d, targetPose3d, chassisSpeedMps, mechanismReady, nowSec, lastVisionUpdateSec, isAutonomous, waitElapsedSec)`**: One strict check.
* **`evaluateVolley(egoPose3d, targetPose3d, chassisSpeedMps, mechanismReady, nowSec, lastVisionUpdateSec, isAutonomous, waitElapsedSec, operatorBypass, poseFreeSetShot)`**: For feeding many pieces in a row.
* **`evaluateDynamic(egoPose3d, targetPose3d, targetDistanceMeters, chassisSpeedMps, mechanismReady, nowSec, lastVisionUpdateSec, isAutonomous, waitElapsedSec, operatorBypass, poseFreeSetShot)`**: Volley, plus distance-based aim and a bump hold.

`targetDistanceMeters` is the distance to the goal. `waitElapsedSec` is how long you have waited. You track it yourself.

**Default limits**

* Position: 0.08 m from the target pose.
* Speed: **0.20 m/s**. This is nearly stopped. Raise it to shoot while driving.
* Tilt: 5 deg.
* Vision age: 0.10 s.
* Heading: 3 deg, or 2 to 10 deg in the dynamic method.

**What overrides the checks**, in this order:

1. `operatorBypass` returns ready, even if the mechanism is not ready.
2. A mechanism that is not ready returns not ready.
3. `poseFreeSetShot` returns ready without checking pose, speed or vision.

`evaluate` has only the second rule.

**In the volley and dynamic methods**, limits relax once feeding starts. Position grows 1.5 times and heading 2 times. Before that, all checks must hold for 0.04 s.

**Timeouts in `evaluateDynamic`**

- Bad position, heading, tilt or speed: teleop releases at 1.0 s, auto at 0.45 s.
- Stale vision: teleop releases at 1.0 s. Auto skips the vision check at 0.45 s.
- Bump hold: only auto can override it, at 0.45 s. That skips the other checks too.

In `evaluateVolley`, bad aim releases at 1.0 s in both periods. Stale vision is skipped in auto at 0.45 s.

**Timeouts in `evaluate`**: only stale vision in auto, at 0.45 s.

The volley and dynamic methods ignore `requireFreshVisionInTeleop`.

{% hint style="warning" %}
`evaluate` does not reject `NaN`. A `NaN` speed or pose can pass. Check `Double.isFinite` first.
{% endhint %}

**Example**

```java
package first.robot;

import org.wpilib.math.geometry.Pose3d;
import yaece.tactics.ShotReadinessGate;

public final class ShotCheck {
  private final ShotReadinessGate gate = new ShotReadinessGate();

  public boolean canShoot(
      Pose3d robot, Pose3d shootingSpot, double speedMps, double nowSec, double visionSec) {
    return gate.evaluate(robot, shootingSpot, speedMps, true, nowSec, visionSec, false, 0.0)
        .readyToScore();
  }
}
```

**Bumps and helpers**

* **`recordChassisAccelerationG(accelDeltaG, nowSec)`**: Report a shock in g, with gravity removed. Above 0.5 g starts a 0.5 s hold. Non-finite values are ignored.
* **`isInPostBumpHold(nowSec)`**: `true` during the hold. Only `evaluateDynamic` uses it.
* **`reset()`**: Clears timers and the hold. `evaluateVolley` also calls this when it says not ready.
* **`distanceScaledHeadingToleranceDeg(targetDistanceMeters, cfg)`**: Wide up close, tight far away. A non-finite distance gives the widest value.
* **`computeGeometricHeadingToleranceRad(goalLateralToleranceMeters, distanceMeters, minToleranceRad, maxToleranceRad)`**: The angle that keeps a miss within the given side distance. Bad limits throw. A bad distance gives the maximum.
* **`computeGeometricHeadingToleranceDeg(goalLateralToleranceMeters, distanceMeters, minToleranceDeg, maxToleranceDeg)`**: The same in deg.

### Config

`FRC_DEFAULT` sets these. The values are not validated.

* **`maxPositionErrorMeters`** (`double`, default `0.08`)
* **`maxHeadingErrorDeg`** (`double`, default `3.0`): Not used by `evaluateDynamic`.
* **`maxTiltDeg`** (`double`, default `5.0`): Roll and pitch combined.
* **`maxChassisSpeedMps`** (`double`, default `0.20`)
* **`maxVisionAgeSec`** (`double`, default `0.10`)
* **`autoMaxWaitSec`** (`double`, default `0.45`)
* **`requireFreshVisionInTeleop`** (`boolean`, default `true`): Used only by `evaluate`.

### VolleyConfig

`FRC_DEFAULT` sets these.

* **`settleHoldSec`** (`double`, default `0.04`)
* **`hardTimeoutSec`** (`double`, default `1.0`)
* **`keepFeedingHeadingMultiplier`** (`double`, default `2.0`)
* **`keepFeedingPositionMultiplier`** (`double`, default `1.5`)

### DynamicGateConfig

`FRC_DEFAULT` sets these. Bad values throw.

* **`minHeadingToleranceDeg`** (`double`, default `2.0`): Used far away.
* **`maxHeadingToleranceDeg`** (`double`, default `10.0`): Used up close.
* **`closeRangeMeters`** (`double`, default `1.5`)
* **`farRangeMeters`** (`double`, default `6.0`)
* **`bumpAccelThresholdG`** (`double`, default `0.5`)
* **`postBumpHoldSec`** (`double`, default `0.5`)
* **`autoMaxHoldTimeoutSec`** (`double`, default `0.45`)

### ReadinessResult

* **`readyToScore`** (`boolean`): Shoot or not.
* **`driverRumbleVisionStale`** (`boolean`): Old vision is a problem. Rumble the controller.
* **`reason`** (`String`): Why.

## ShootOnTheMoveSolver

A moving robot throws its motion into the shot. This solver aims at a **virtual target**, a shifted point that cancels that motion.

* **`new ShootOnTheMoveSolver(config, tofLookupByDistanceMeters)`**: The second value maps distance to time of flight.
* **`new ShootOnTheMoveSolver(config, tofLookupByDistanceMeters, exclusionZonesField)`**: Also takes no-shoot areas as polygons.
* **`solve(egoPoseField, vxFieldMps, vyFieldMps, omegaRadPerSec, targetField)`**: Speeds are field-relative. `targetField` is the goal.

Non-finite speeds become 0. The pose and target are not checked for `NaN`.

The result only reports range and zones. It does not stop a shot.

### Config

`REBUILT_DEFAULT` sets these.

* **`phaseDelaySec`** (`double`, default `0.03`): Delay to predict ahead.
* **`linearDragCoeff`** (`double`, default `0.375`): Air drag, 1/s. 0 turns it off.
* **`maxIterations`** (`int`, default `20`)
* **`launcherOffsetRobot`** (`Translation2d`, default zero): Shooter position on the robot, m.
* **`minRangeMeters`** (`double`, default `1.2`)
* **`maxRangeMeters`** (`double`, default `8.5`)

Negative values, zero iterations or a reversed range throw.

### SotmSolution

* **`virtualTargetField`** (`Translation3d`): The point to aim at.
* **`effectiveDistanceMeters`** (`double`): Distance to that point.
* **`rawTofSec`** (`double`): Table time of flight.
* **`effectiveTofSec`** (`double`): Time adjusted for drag.
* **`aimHeadingField`** (`Rotation2d`): Direction to aim.
* **`aimOmegaFfRadPerSec`** (`double`): Turn speed to stay on it.
* **`inRange`** (`boolean`)
* **`insideExclusionZone`** (`boolean`)
* **`iterations`** (`int`): Passes used.

## EncounterHeadingController

This picks the robot's direction and turn speed. While driving, the intake leads.

* **`new EncounterHeadingController()`**
* **`new EncounterHeadingController(config)`**
* **`compute(egoPose, actualVxMps, actualVyMps, actualOmegaRadPerSec, commandedSafeVxMps, commandedSafeVyMps, activeCycleIntent, aimForScoring, scoringTarget3d, lockedGatherTarget, sotmSolver)`**: Returns a `HeadingCommand`.

It aims for scoring when `aimForScoring` is `true` and both the target and solver exist.

{% hint style="warning" %}
When scoring, the heading points at the **real** target, not the virtual one. Only the turn feedforward uses the solver. To lead a moving shot, use `sotmSolution` yourself.
{% endhint %}

Otherwise it faces the driving direction. Near a gather target it blends toward the piece. It does not check for `NaN`.

### HeadingCommand

* **`desiredHeadingRad`** (`double`)
* **`omegaRadPerSec`** (`double`): Limited turn speed.
* **`sotmSolution`** (`Optional<SotmSolution>`): Present only when aiming.

## EncounterHeadingConfig

* **`intakeHeadingOffsetRad`** (`double`, default `0.0`): Intake direction from robot front.
* **`minTravelSpeedMps`** (`double`, default `0.30`): Below this, you are not "driving".
* **`terminalBlendMinDistMeters`** (`double`, default `0.35`)
* **`terminalBlendMaxDistMeters`** (`double`, default `1.25`)
* **`terminalBlendMaxAngleRad`** (`double`, default 50 deg in radians): No blend past this angle.
* **`terminalBlendMaxWeight`** (`double`, default `0.65`)
* **`travelHeadingKp`** (`double`, default `8.5`): Turn gain while driving.
* **`aimHeadingKp`** (`double`, default `5.0`): Turn gain while aiming.
* **`maxOmegaRadPerSec`** (`double`, default `10.0`)

It throws on a negative travel speed, a reversed blend range or a turn limit of zero or less.

**Methods:** `defaults()`, `builder()`, `toBuilder()`.

## PolarAutoAlignController

This drives in a straight line to a goal pose.

* **`new PolarAutoAlignController()`**
* **`new PolarAutoAlignController(config)`**
* **`calculate(currentPose, targetPose, timestampSec, mechanismExtensionPercent, omegaOverrideRadPerSec)`**: Returns field-relative speeds.
* **`reset()`**: Call this before each new alignment. The timeout starts at the first call.

`mechanismExtensionPercent` is 0 to 1. Above 0.35, top speeds drop. Never pass `NaN`: it can stick until `reset()`.

`omegaOverrideRadPerSec` is an `OptionalDouble`. Use it to let an aimer control turning. `null` arguments throw.

### Config

`FRC_DEFAULT` sets these. The values are not validated.

* **`driveKp`** (`double`, default `1.8`)
* **`thetaKp`** (`double`, default `5.0`)
* **`thetaKd`** (`double`, default `0.5`)
* **`maxLinearSpeedMps`** (`double`, default `4.0`)
* **`minDeratedLinearSpeedMps`** (`double`, default `1.5`): Top speed when fully extended.
* **`maxLinearAccelMps2`** (`double`, default `4.0`)
* **`maxAngularSpeedRadPerSec`** (`double`, default 500 deg/s in rad/s)
* **`minDeratedAngularSpeedRadPerSec`** (`double`, default 120 deg/s in rad/s)
* **`ffMinRadiusMeters`** (`double`, default `0.01`): Extra speed boost is off inside this.
* **`ffMaxRadiusMeters`** (`double`, default `0.05`): Boost is full outside this.
* **`positionToleranceMeters`** (`double`, default `0.02`)
* **`headingToleranceDeg`** (`double`, default `1.5`)
* **`convergenceHoldSec`** (`double`, default `0.12`): Stay in tolerance this long.
* **`timeoutSec`** (`double`, default `5.0`): 0 turns it off.

### ChassisVelocityCommand

* **`vxFieldMps`**, **`vyFieldMps`** (`double`)
* **`omegaRadPerSec`** (`double`)
* **`atGoal`** (`boolean`)
* **`timedOut`** (`boolean`): All speeds are 0 after a timeout.
* **`distanceErrorMeters`** (`double`)
* **`headingErrorDeg`** (`double`)

## FieldPathfinder

This finds a 2D path around obstacles and no-entry zones. Each shape is treated as a padded rectangle.

* **`new FieldPathfinder(season, egoBumperRadiusMeters)`**: The radius is at least 0.1 m.
* **`findPath(start, goal, alliance, period, matchTimeRemainingSec)`**: Picks a profile from the match period.
* **`findPath(start, goal, alliance, period, matchTimeRemainingSec, profile)`**: Uses your profile.
* **`bumpObstacleEpoch()`**: Call this when obstacles or timed zones change. It stops old cached paths from being used.
* **`getObstacleEpoch()`** and **`getCacheSize()`**: Cache info. The cache holds 128 paths.

{% hint style="danger" %}
Do not treat a path as proof of safety. A path may cut across a rectangle from corner to corner. If no path is found, it returns a straight line with `detourRequired` set to `false`.
{% endhint %}

The cache rounds points to 0.2 m and ignores match time.

### ClearanceProfile

Padding added beyond the bumper radius.

* **`AUTO_TRANSIT`**: 0.16 m.
* **`TELEOP_TIGHT`**: 0.08 m.
* **`HOLD_STAGE_BACKOFF`**: 0.24 m.

**Method:** `extraPadMeters()`.

### PathResult

* **`totalDistanceMeters`** (`double`): Path length. With no path, 1.35 times the straight distance.
* **`nextWaypoint`** (`Translation2d`): Drive here first.
* **`waypoints`** (`List<Translation2d>`): The points after the start.
* **`detourRequired`** (`boolean`): `true` if there is more than one point.

## LaneClearanceChecker

A **lane** is the straight line you want to drive. All methods are static.

* **`isPointRestricted(point, season, alliance, period, matchTimeRemainingSec, egoBumperRadiusMeters, checkNoContact)`**: `true` if the point is too close to an obstacle or no-entry zone. `checkNoContact` adds no-contact zones.
* **`clampOutsideRestrictedZones(desired, fallbackOutside, season, alliance, period, matchTimeRemainingSec, egoBumperRadiusMeters)`**: Moves a point toward the fallback until it is allowed. If none works, it returns the fallback, even if restricted.
* **`evaluateLaneCongestionPenaltySec(start, goal, arrivalTimeSec, world, egoBumperRadiusMeters)`**: Extra seconds for robots in the way. Infinity means a robot will be on the goal.

## ZoneConstraintEnforcer

These change only the X value of a point.

* **`clampToOwnHalfForAuto(pos, alliance, midlineXMeters, robotRadiusMeters)`**: Keeps the robot on its side of the midline. Blue is the high-X side. The center line is at X = 0.
* **`clampOutsideOpponentEndgameZone(pos, alliance, blueMinXMeters, redMaxXMeters)`**: Blue stays at or above `blueMinXMeters`. Red stays at or below `redMaxXMeters`. These limits are for the robot's center, so its bumpers reach past them.
* **`clampOutsideOpponentEndgameZone(pos, alliance, blueMinXMeters, redMaxXMeters, robotRadiusMeters)`**: The same, but for the bumpers. Use it when the limits are the edge of the zone.

A `null` point or alliance throws.

## DefenseInterceptor

* **`new DefenseInterceptor(season, kinematics)`**
* **`new DefenseInterceptor(season, kinematics, scoutingPriors)`**
* **`evaluate(world, ourAlliance, period, matchTimeRemainingSec, requestedMode, scoreProjection)`**: Returns a defense recommendation.

It decides in this order:

1. If a pin needs backoff, retreat.
2. In zone defense, pick a zone by its priority and the opponents in it.
3. Otherwise, block the biggest threat.

It skips opponents in a pin cooldown when picking a threat. With none left, it returns `IDLE`.

## CollisionDetector

A **stall** means the robot moves much slower than commanded. **Debounce** means it must last a short time.

* **`new CollisionDetector()`**: Stall at 45% of expected speed for 0.15 s. Off within 1.0 m of the goal or below 0.75 m/s commanded.
* **`new CollisionDetector(speedRatioThreshold, debounceSec, minGoalDistanceMeters, minExpectedSpeedMps)`**: Your own values. Bad values throw.
* **`update(timestampSec, actualSpeedMps, expectedSpeedMps, distanceToGoalMeters)`**: `true` when you should replan.
* **`reset()`**: Call between path segments.

Pass finite values. The inputs are not checked.

## HazardAutoTuck

* **`shouldAutoStow(egoPosition, egoVxMps, egoVyMps, season, alliance, period, matchTimeRemainingSec, stowDistanceMeters)`**: `true` if you should pull mechanisms in.

It checks active soft-avoidance zones. It is `true` inside a zone. It is also `true` near the zone's **center** while driving toward it.

The distance is to the center, not the edge. Use a larger value for big zones.

## MechanismSafetyConfig

This watches for robots near an intake that sticks out in front.

* **`intakeProtectionRadiusMeters`** (`double`, default `0.88`): Danger circle around the roller. 0 turns it off.
* **`rollerForwardOffsetMeters`** (`double`, default `0.58`): Roller distance ahead of center.
* **`minFrontLocalXMeters`** (`double`, default `0.20`): The other robot must be this far ahead.
* **`maxFrontAbsYMeters`** (`double`, default `0.85`): And no farther to the side.

Negative or non-finite radius and offset throw. The side limit must be above zero.

* **`isIntakeThreatened(egoPose, otherRobotPositions)`**: `true` if a robot is in the danger area. A `null` list gives `false`.
* **`defaults()`**, **`builder()`**, **`toBuilder()`**: Create settings.
