---
description: Limit robot velocity near obstacles and pick a side to pass on.
icon: shield-halved
---

# yaece.control

These classes keep the robot from driving into things. To learn the ideas, read [How do I avoid robots and aim a turret while driving?](../../documentation/how-to/cbf-safety-and-turret-authority.md)

* [`VelocitySafetyFilter`](#velocitysafetyfilter): The interface for any velocity filter.
* [`CbfSafetyFilter`](#cbfsafetyfilter): The built-in filter.
* [`TopologicalPassingCommitment`](#topologicalpassingcommitment): Picks left or right and sticks with it.

## VelocitySafetyFilter

You give it the velocity you want. It gives back a velocity that is safer. It has one method, so a lambda can implement it.

* **`filter(egoPositionMeters, desiredVelocityMps, obstacles)`**: Position is in meters. Velocity is field-relative in m/s. It returns a `FilterResult`.

`CbfSafetyFilter` is the only implementation in YAECE. To use a filter from another library, write an adapter that implements this interface. YAECE does not switch filters for you.

## CbfSafetyFilter

A **Control Barrier Function** (CBF) is a rule about closing speed. The closer the robot is to an obstacle, the slower it may approach.

Each obstacle is a circle. The value **h** is the distance to the center minus the radius. A negative `h` means the robot is inside the safety circle.

**Create it**

* **`new CbfSafetyFilter(alpha, maxSpeedMps)`**: `alpha` sets how fast the robot may close the gap, in 1/s. Larger is less cautious. Both values must be positive and finite, or it throws.

The source suggests `alpha` from 0.5 to 1.0. The code accepts any positive number.

**Methods**

* **`filter(egoPositionMeters, desiredVelocityMps, obstacles)`**: Adjusts the velocity for each obstacle, limits the speed, then checks every obstacle again.
* **`getAlpha()`**: Returns `alpha`.

**What to expect**

* If it cannot satisfy every obstacle, it returns zero velocity. A moving robot could still drive into you.
* A non-finite desired velocity returns zero velocity with `minBarrierValue` set to `NaN`.
* A `null` argument throws `NullPointerException`.
* An obstacle with a `NaN` position or velocity is **ignored**. Check your inputs first.
* An alliance partner is a softer limit. The filter only stops for it when the robot is already inside its circle.

### AgentRole

The **responsibility** is how much of the correction your robot makes.

* **`STATIC_OBSTACLE`**: 1.0. A field part that does not move.
* **`ALLIANCE_PARTNER`**: 0.5. The filter assumes your partner does the other half.
* **`OPPONENT`**: 1.0. Your robot does all the avoiding.

**Method:** `defaultResponsibility()` returns the number.

### BarrierObstacle

* **`id`** (`String`): A name.
* **`positionMeters`** (`Translation2d`): Center on the field, in meters.
* **`velocityMps`** (`Translation2d`): Velocity in m/s. Use zero for a fixed part.
* **`combinedRadiusMeters`** (`double`): Your bumper radius plus theirs plus a margin, in meters.
* **`role`** (`AgentRole`): See above.

A `null` field throws. A radius that is not positive and finite also throws.

### FilterResult

* **`safeVelocityMps`** (`Translation2d`): The velocity to drive, in m/s.
* **`filterActive`** (`boolean`): `true` if an obstacle changed the velocity or forced a stop.
* **`minBarrierValue`** (`double`): The smallest `h` in meters. It is infinity with no obstacles.
* **`activeConstraintCount`** (`int`): Obstacles that changed the velocity on the first pass.

The speed limit alone does not set `filterActive`.

## TopologicalPassingCommitment

Two robots meeting head-on can keep switching sides. This class picks a side and holds it. **Hysteresis** means a change needs a clear reason, not a tiny one.

You supply the two costs. Lower is better.

**Create it**

* **`new TopologicalPassingCommitment(hysteresisRatio, minDwellSeconds)`**: Both must be zero or more, and finite, or it throws.

The old side's cost must be greater than the new cost times `1 + hysteresisRatio`. With 0.25, the new side must be more than 20% cheaper.

**Methods**

* **`update(nowSec, egoPos, goalPos, obstaclePos, leftCost, rightCost)`**: Returns the side to use. It switches only after `minDwellSeconds` and only if the cost rule passes.
* **`getCommittedSide()`**: Returns the current side.
* **`reset()`**: Forgets the side.

**Special cases**

* If the obstacle is beside or behind the robot, relative to the goal direction, the side becomes `NONE`.
* Equal costs pick `LEFT`.
* A `null` position throws. Costs are not checked, so do not pass `NaN`.

### PassingSide

* **`NONE`**: No side chosen.
* **`LEFT`**: Pass on the left.
* **`RIGHT`**: Pass on the right.
