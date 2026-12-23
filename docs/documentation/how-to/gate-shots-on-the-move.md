---
description: Set the shot gate for a robot that shoots while it drives.
icon: stopwatch
---

# How do I gate shots on the move?

With its default settings the gate opens only if the robot is almost still, at 0.20 m/s or less. This page shows how to raise that limit and set the aim limits for your goal.

{% stepper %}
{% step %}
### Allow more speed

```java
import yaece.tactics.ShotReadinessGate;
import yaece.tactics.ShotReadinessGate.Config;
import yaece.tactics.ShotReadinessGate.DynamicGateConfig;
import yaece.tactics.ShotReadinessGate.VolleyConfig;

Config moving =
    new Config(
        0.30, // allowed position error in meters
        3.0, // allowed aim error, not used by evaluateDynamic
        5.0, // allowed tilt in degrees
        3.0, // allowed speed in m/s
        0.10, // oldest camera pose in seconds
        0.45, // longest wait in autonomous, in seconds
        true);
DynamicGateConfig aim =
    new DynamicGateConfig(
        2.0, // allowed aim error far away, in degrees
        10.0, // allowed aim error close up, in degrees
        1.5, // "close" ends here, in meters
        6.0, // "far" starts here, in meters
        0.5, // a bump is more than this, in g
        0.5, // pause after a bump in seconds
        0.45); // longest wait in autonomous, in seconds
ShotReadinessGate gate = new ShotReadinessGate(moving, VolleyConfig.FRC_DEFAULT, aim);
```

**Check it:** Drive at 2.5 m/s in simulation with the correct aim. The gate opens. With `new ShotReadinessGate()` it stays closed.

**If it does not work:** Read `result.reason()`. It names the check that failed.
{% endstep %}

{% step %}
### Compute the aim limits for your goal

How far may the shot land from the center of the goal? Let us say 0.20 m. The gate can turn that into an angle:

```java
double closeDeg = ShotReadinessGate.computeGeometricHeadingToleranceDeg(0.20, 1.5, 1.0, 10.0);
double farDeg = ShotReadinessGate.computeGeometricHeadingToleranceDeg(0.20, 6.0, 1.0, 10.0);
```

This gives 7.6 degrees at 1.5 m and 1.9 degrees at 6 m. Use them as the first two numbers of `DynamicGateConfig`. The smaller one goes first.

**Check it:** Shoot ten times from the far spot with the largest allowed error. Every shot should score.

**If it does not work:** Your shooter spreads its shots too. Use a smaller distance than half of the opening.
{% endstep %}

{% step %}
### Report bumps

```java
gate.recordChassisAccelerationG(horizontalAccelerationInG, now);
```

The value is in g, without gravity. If your IMU gives m/s^2, divide by 9.81.

**Check it:** Push the robot. `gate.isInPostBumpHold(now)` is `true` for half a second.

**If it does not work:** If normal driving counts as a bump, raise the fifth number of `DynamicGateConfig`. Your log shows how hard you accelerate.
{% endstep %}

{% step %}
### Decide what happens after a long wait

The ninth input of `evaluateDynamic` is how long the robot has already waited, in seconds. After a limit, **the gate opens even with bad aim**:

* **Autonomous**: After 0.45 s.
* **Teleop**: After 1.0 s. A bump still keeps the gate closed.

Pass `0.0` if you never want this.

**Check it:** Turn the robot away from the goal and pass a growing time. The gate opens at the limit, and `reason()` contains `timeout`.

**If it does not work:** If the robot shoots at nothing, you never set the time back to 0. Start it again when the driver lets go of the button.
{% endstep %}
{% endstepper %}

{% hint style="warning" %}
The second input is the pose where the **robot** should be, and not the goal. If you pass the goal, the position error is always too large.
{% endhint %}

The robot may be anywhere while it shoots on the move. Compute the aim for the position it has now, and pass that as the second pose. [The aim solver](cbf-safety-and-turret-authority.md#share-the-turn-with-a-turret) gives you the angle.
