---
description: Slow down near other robots, pass them on one side, and aim a turret.
icon: car-burst
---

# How do I avoid robots and aim a turret while driving?

This page has three tools. You can use each one alone. All positions and speeds are **field-relative**: x points toward the Blue wall. If you look in that direction, y points left.

{% stepper %}
{% step %}
### Limit the speed near obstacles

`CbfSafetyFilter` takes the velocity you want and returns one that does not drive into anything. CBF stands for **control barrier function**: the closer the obstacle, the slower you may approach it.

```java
import java.util.List;
import org.wpilib.math.geometry.Translation2d;
import yaece.control.CbfSafetyFilter;
import yaece.control.CbfSafetyFilter.AgentRole;
import yaece.control.CbfSafetyFilter.BarrierObstacle;
import yaece.control.CbfSafetyFilter.FilterResult;

CbfSafetyFilter filter =
    new CbfSafetyFilter(
        1.0, // larger brakes later
        4.5); // top speed in m/s

FilterResult safe =
    filter.filter(
        new Translation2d(3.0, 4.0), // where the robot is
        new Translation2d(3.0, 0.0), // velocity you want, in m/s
        List.of(
            new BarrierObstacle(
                "opponent 1",
                new Translation2d(4.5, 4.0), // where it is
                new Translation2d(0.0, 0.0), // its velocity
                1.0, // both radii plus some space, in meters
                AgentRole.OPPONENT)));
Translation2d drive = safe.safeVelocityMps();
```

**Check it:** The robot wants 3.0 m/s. The obstacle is 0.5 m away from touching, so `drive` is `(0.5, 0.0)`.

**If it does not work:**

* **The robot stops completely**: No safe velocity exists, for example between two robots. This is on purpose.
* **The robot does not slow down**: The position of the obstacle is not a number (`NaN`). The filter skips such obstacles.
{% endstep %}

{% step %}
### Pass on one side

Two robots that meet head-on can both step left, then right, and never pass. `TopologicalPassingCommitment` picks a side and keeps it:

```java
import yaece.control.TopologicalPassingCommitment;
import yaece.control.TopologicalPassingCommitment.PassingSide;

TopologicalPassingCommitment passing =
    new TopologicalPassingCommitment(
        0.25, // the old side must cost over 25% more before it switches
        0.5); // shortest time on one side, in seconds

PassingSide side =
    passing.update(
        now,
        new Translation2d(0.0, 0.0), // robot
        new Translation2d(5.0, 0.0), // goal
        new Translation2d(2.0, 0.0), // obstacle
        1.0, // cost of the left way, for example its length
        1.1); // cost of the right way
```

**Check it:** This returns `LEFT`. If the right way later costs a little less, it stays `LEFT`.

**If it does not work:** If the side is `NONE`, the obstacle is beside or behind the robot.
{% endstep %}

{% step %}
### Share the turn with a turret

If you drive past the goal, the turret has to turn to keep its aim. `TurretChassisAuthoritySolver` computes the aim and splits the turn between turret and chassis:

```java
import yaece.ballistics.TurretChassisAuthoritySolver;
import yaece.ballistics.TurretChassisAuthoritySolver.AuthoritySolution;
import yaece.ballistics.TurretChassisAuthoritySolver.HardstopAssistConfig;

TurretChassisAuthoritySolver turret =
    new TurretChassisAuthoritySolver(
        1.25, // closest distance to compute with, in meters
        2.0, // fastest chassis turn in rad/s
        0.5); // share of the chassis, from 0 to 1

AuthoritySolution aim =
    turret.solve(
        new Translation2d(3.0, 4.0), // robot position
        new Translation2d(0.0, 1.5), // robot velocity
        new Translation2d(0.0, 0.0), // robot acceleration
        0.0, // chassis turn speed in rad/s
        new Translation2d(0.0, 0.0), // from robot center to muzzle
        0.0, // turret turn speed in rad/s
        new Translation2d(6.0, 4.0), // goal position
        0.6); // flight time in seconds
```

* **`fieldAimYawRad()`**: The direction to shoot.
* **`turretOmegaFeedforwardRadPerSec()`**: How fast the turret should turn.
* **`chassisOmegaFeedforwardRadPerSec()`**: How fast the chassis should turn.

No turret? Use `1.0` as the share, and the chassis does all of the turning.

**Check it:** The robot drives left at 1.5 m/s with the goal 3 m ahead. The aim is 17 degrees to the right, and each part turns at -0.25 rad/s.

**If it does not work:**

* **The aim leads to the wrong side**: The velocity is robot-relative. It has to be field-relative.
* **The result is `NaN`**: A position or the velocity was `NaN`. The solver does not check those.
{% endstep %}

{% step %}
### Keep the turret away from its end stop

A turret with cables cannot turn forever. This adds chassis rotation before the turret reaches its limit:

```java
HardstopAssistConfig limits =
    HardstopAssistConfig.withLimits(Math.toRadians(-180.0), Math.toRadians(180.0));
AuthoritySolution helped = turret.applyHardstopAssist(aim, turretAngleRad, limits);
```

The help starts 60 degrees before the limit and gets stronger from there.

**Check it:** At 90 degrees nothing changes. At 170 degrees the chassis turns left at 1.5 rad/s, and the turret turns back at 2.0 rad/s.

**If it does not work:** If the chassis turns the wrong way, the turret angle has the wrong sign. Left is positive.
{% endstep %}
{% endstepper %}

## Use a filter from another library

`CbfSafetyFilter` implements the interface `VelocitySafetyFilter`. If your path library has its own filter, wrap it in the same interface. The rest of your code stays the same. The interface has one method, so a lambda is enough.
