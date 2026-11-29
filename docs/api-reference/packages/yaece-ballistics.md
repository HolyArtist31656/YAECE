# `yaece.ballistics`

Public API types in `yaece.ballistics` (4 types).

## `BallisticShotParams` (`record`)

Immutable interpolated shooter setpoint parameters for a given horizontal distance to target.

**Key constructors and methods:**

- `BallisticShotParams interpolate(BallisticShotParams endValue, double t)`

## `BallisticTable` (`class`)

Zero-dependency distance-indexed ballistic interpolation table (supporting Hub scoring vs. Ferry passing tables) loadable from JSON via `MinimalJson` and directly compatible with `yaece.tactics.ShootOnTheMoveSolver`.

**Key constructors and methods:**

- `Builder builder(String tableName)`
- `String tableName()`
- `int size()`
- `double minDistanceMeters()`
- `double maxDistanceMeters()`
- `BallisticShotParams get(double distanceMeters)`
- `DoubleUnaryOperator tofLookup()`
- `BallisticTable fromJson(String json)`

## `EventBallisticTrim` (`class`)

FRC 2056-inspired per-event scalar exit-velocity trim multiplier (clamped `[0.80, 1.20]`) for compensating field-to-field game-piece wear without retuning entire lookup tables.

**Key constructors and methods:**

- `void setExitVelocityScale(double scale)`
- `double getExitVelocityScale()`
- `double applyToExitSpeed(double nominalExitSpeedMps)`
- `double applyToTimeOfFlight(double nominalTofSec)`

## `TurretChassisAuthoritySolver` (`class`)

High-precision Shoot-on-the-Move (SOTM) turret &amp; chassis angular authority solver addressing three verified field failure modes: Horizontal floor distance `d`: uses 2D floor distance rather than 3D slant range (which under-leads by ~15% at 4 m). Exact...

**Key constructors and methods:**

- `TurretChassisAuthoritySolver( double minEffectiveDistanceMeters, double maxChassisOmegaRadPerSec, double chassisShareFraction)`
- `AuthoritySolution solve( Translation2d robotPosMeters, Translation2d robotVelMps, Translation2d robotAccelMps2, doubl...`
- `AuthoritySolution solve( Translation2d robotPosMeters, Translation2d robotVelMps, Translation2d robotAccelMps2, doubl...`
