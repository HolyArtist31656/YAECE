---
description: Shooter lookup tables, arc math and turret aiming help.
icon: bullseye
---

# yaece.ballistics

These classes help you aim and set up a shot. To gate the shot itself, read [How do I gate shots on the move?](../../documentation/how-to/gate-shots-on-the-move.md) For turret sharing, read [How do I avoid robots and aim a turret while driving?](../../documentation/how-to/cbf-safety-and-turret-authority.md)

* [`BallisticShotParams`](#ballisticshotparams): Shooter settings for one distance.
* [`BallisticTable`](#ballistictable): A lookup table of settings by distance.
* [`EventBallisticTrim`](#eventballistictrim): A small speed correction for one event.
* [`FunnelClearanceParabolaSolver`](#funnelclearanceparabolasolver): An arc that passes a funnel lip.
* [`TurretChassisAuthoritySolver`](#turretchassisauthoritysolver): Splits turning between turret and drivetrain.

## BallisticShotParams

* **`flywheelRps`** (`double`): Flywheel speed in rotations per second. Zero or more.
* **`hoodAngleRad`** (`double`): Hood angle in radians.
* **`timeOfFlightSec`** (`double`): Time the game piece is in the air, in seconds. Zero or more.
* **`headingToleranceRad`** (`double`): Allowed aim error in radians. Above zero.

A value that breaks these rules, or is not finite, throws `IllegalArgumentException`.

* **`interpolate(endValue, t)`**: Blends toward `endValue`. **Interpolate** means to estimate between two points. `t` is limited to 0 through 1.

## BallisticTable

You measure a few good shots. The table estimates every distance between them.

**Build it**

* **`builder(tableName)`**: Starts a table.
* **`put(distanceMeters, params)`**: Adds a row and returns the builder. A repeated distance replaces the old row. A negative or non-finite distance throws.
* **`build()`**: Creates the table. An empty table throws.
* **`fromJson(json)`**: Reads a table from JSON text.

The JSON has `tableName` and an `entries` list. Each entry needs `distanceMeters`, `flywheelRps`, `hoodAngleRad` and `timeOfFlightSec`. `tableName` defaults to `"default"`. `headingToleranceDeg` defaults to 3.5 deg.

**Use it**

* **`get(distanceMeters)`**: Returns the settings. Outside the table, it uses the nearest end row.
* **`tofLookup()`**: A function from distance to time of flight. `ShootOnTheMoveSolver` takes this.
* **Getters:** `tableName()`, `size()`, `minDistanceMeters()`, `maxDistanceMeters()`.

{% hint style="warning" %}
`get` does not reject `NaN`. It returns the **farthest** row. Check the distance before you call it.
{% endhint %}

### Builder

`BallisticTable.Builder` holds rows until you call `build()`.

## EventBallisticTrim

Game pieces wear down, so shots can change between events. This class holds one multiplier for exit speed. It starts at 1.0.

* **`MIN_SCALE`**: 0.80.
* **`MAX_SCALE`**: 1.20.
* **`setExitVelocityScale(scale)`**: Sets the multiplier, limited to that range. A non-finite value throws.
* **`getExitVelocityScale()`**: Returns it.
* **`applyToExitSpeed(nominalExitSpeedMps)`**: Speed times the multiplier. A non-finite input returns 0.
* **`applyToTimeOfFlight(nominalTofSec)`**: Time divided by the multiplier. A non-finite or non-positive input returns 0.

## FunnelClearanceParabolaSolver

A **parabola** is the arc of a thrown object with no air drag. This solver finds the one arc through three points:

* The shooter exit.
* A point above the front lip of the funnel.
* The center of the target.

The arc ignores air drag, spin and the size of the game piece. Add the piece radius to the lip height yourself.

**Method**

* **`calculateShotFromFunnelClearance(horizontalDistanceMeters, muzzleHeightMeters, targetHeightMeters, funnelFrontRadiusMeters, funnelClearanceHeightMeters)`**: Uses normal gravity, `DEFAULT_GRAVITY_MPS2` = 9.80665 m/s^2.
* **`calculateShotFromFunnelClearance(horizontalDistanceMeters, muzzleHeightMeters, targetHeightMeters, funnelFrontRadiusMeters, funnelClearanceHeightMeters, gravityMps2)`**: The same, with your own gravity.

All lengths are in meters. Heights are measured from the carpet. `funnelFrontRadiusMeters` is measured from the target center back toward the robot.

**It returns an empty `Optional` when**

* Any input is not finite.
* Distance, lip radius or gravity is zero or less.
* The lip radius is not smaller than the distance.
* The lip point is not above the straight line from shooter to target.

{% hint style="warning" %}
A solution can still be **rising** when it reaches the target. Require `entryAngleRad() < 0` if the piece must fall in.
{% endhint %}

### FunnelClearanceSolution

* **`launchSpeedMps`** (`double`): Exit speed in m/s.
* **`launchAngleRad`** (`double`): Angle above level, in radians.
* **`horizontalVelocityMps`** (`double`): Forward part of the speed.
* **`verticalVelocityMps`** (`double`): Upward part at launch.
* **`timeOfFlightSec`** (`double`): Seconds to reach the target.
* **`entryAngleRad`** (`double`): Angle at the target. Negative means falling.
* **`apexHeightMeters`** (`double`): Highest point of the whole arc. It may lie past the target.

## TurretChassisAuthoritySolver

This solver helps you shoot while driving. It gives an aim angle and a turn speed. It splits the turn speed between the drivetrain and the turret.

It uses flat floor distance, not the slanted 3D distance.

**Create it**

* **`new TurretChassisAuthoritySolver(minEffectiveDistanceMeters, maxChassisOmegaRadPerSec, chassisShareFraction)`**

The settings are:

* **`minEffectiveDistanceMeters`**: Smallest distance used to compute turn speed. This stops huge values up close. Must be positive.
* **`maxChassisOmegaRadPerSec`**: Limit on the drivetrain's turn speed. Zero or more.
* **`chassisShareFraction`**: Drivetrain's share, 0 to 1. Use 1.0 with no turret.

Values out of range throw. A `NaN` share is not caught.

**Solve**

* **`solve(robotPosMeters, robotVelMps, robotAccelMps2, robotOmegaRadPerSec, muzzleOffsetFieldMeters, turretOmegaRadPerSec, targetPosMeters, timeOfFlightSeconds)`**: For a turret pivot at the robot center.
* **`solve(robotPosMeters, robotVelMps, robotAccelMps2, robotOmegaRadPerSec, turretPivotOffsetFieldMeters, pivotToMuzzleOffsetFieldMeters, turretOmegaRadPerSec, targetPosMeters, timeOfFlightSeconds)`**: For an off-center pivot.

Use field coordinates for all vectors, including the offsets. Units are m, m/s, m/s^2, rad/s and seconds. `turretOmegaRadPerSec` is measured relative to the chassis.

The solver assumes a 0.03 s delay before the shot leaves. It cannot be changed.

**Bad input**

* `null` vectors throw `NullPointerException`.
* Non-finite turn speeds, acceleration or time of flight become 0.
* Positions and velocities are not checked for `NaN`.

### AuthoritySolution

* **`horizontalDistanceMeters`** (`double`): Muzzle to target on the floor.
* **`radialVelocityMps`** (`double`): Speed toward the target. Negative means away.
* **`tangentialVelocityMps`** (`double`): Sideways speed. Positive is left.
* **`fieldAimYawRad`** (`double`): Field direction to aim, with the lead for motion.
* **`totalRequiredOmegaRadPerSec`** (`double`): Turn speed needed to stay on target.
* **`chassisOmegaFeedforwardRadPerSec`** (`double`): Drivetrain part. A **feedforward** is a command you send before any error appears.
* **`turretOmegaFeedforwardRadPerSec`** (`double`): The rest, for the turret.
* **`virtualTargetMeters`** (`Translation2d`): The shifted point to aim at.

### Hardstop assist

A **hardstop** is the end of turret travel. When the turret gets close, the drivetrain can turn to give it room.

* **`computeHardstopChassisAssistRadPerSec(turretAngleRad, config)`**: Returns the extra drivetrain turn speed. Positive is counterclockwise. A non-finite angle returns 0.
* **`applyHardstopAssist(baseSolution, turretAngleRad, config)`**: Adds the assist to a solution. The total turn speed stays the same.

The combined drivetrain speed is still limited by `maxChassisOmegaRadPerSec`. If that is 0, the assist has no effect here.

### HardstopAssistConfig

`FRC_581_DEFAULT` uses these values:

* **`minTurretAngleRad`** (`double`, default `-pi`): Lower travel limit.
* **`maxTurretAngleRad`** (`double`, default `pi`): Upper travel limit.
* **`hardstopMarginRad`** (`double`, default 60 deg in radians): How close before help starts.
* **`assistGainPerSec`** (`double`, default `2.0`): Turn speed per radian inside the margin.
* **`maxAssistOmegaRadPerSec`** (`double`, default `2.0`): Limit on the help, in rad/s.

* **`withLimits(minTurretAngleRad, maxTurretAngleRad)`**: Your travel limits with the other defaults.

The minimum must be below the maximum, and the margin must be above zero. Gain and limit cannot be negative. Bad values throw.
