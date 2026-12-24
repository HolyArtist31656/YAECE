---
description: Let the feeder run only when a shot can score.
icon: bullseye
---

# Shoot only when it is safe

The **shot gate** answers one question in every tick: can we shoot now? It looks at your aim, your speed, your shooter and at bumps from other robots. In this step it controls a feeder, the wheel that pushes balls into the shooter.

{% stepper %}
{% step %}
### Ask the gate

Add these imports to `Robot.java`:

```java
import org.wpilib.command3.Command;
import org.wpilib.command3.Mechanism;
import org.wpilib.command3.Scheduler;
import org.wpilib.networktables.BooleanPublisher;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.networktables.StringPublisher;
import yaece.tactics.ShotReadinessGate;
import yaece.tactics.ShotReadinessGate.ReadinessResult;
```

Add the shooting spot below `OPPONENT_A`. The robot stands on it, but its aim is 5 degrees off:

```java
  private static final Pose3d SHOOTING_SPOT =
      new Pose3d(5.0, -2.0, 0.0, new Rotation3d(0.0, 0.0, Math.toRadians(185.0)));
  private static final double GOAL_DISTANCE = 3.0;
```

Add the gate below `camera`:

```java
  private final ShotReadinessGate gate = new ShotReadinessGate();
  private boolean readyToShoot = false;
  private final StringPublisher gateReason =
      NetworkTableInstance.getDefault().getStringTopic("/Tutorial/GateReason").publish();
```

Add this method. It bumps the robot once every 10 seconds:

```java
  private void updateGate(double now) {
    boolean bumped = now % 10.0 > 7.0 && now % 10.0 < 7.03;
    gate.recordChassisAccelerationG(bumped ? 1.2 : 0.0, now);
    ReadinessResult result =
        gate.evaluateDynamic(
            ROBOT, // where the robot is
            SHOOTING_SPOT, // where the robot should be, and which way it should face
            GOAL_DISTANCE,
            0.0, // robot speed in m/s
            true, // shooter wheels are at speed
            now,
            now, // time of the newest camera pose
            false, // not in autonomous
            0.0, // seconds the driver has waited for this shot
            false, // no manual override
            false); // the shot needs a known position
    readyToShoot = result.readyToScore();
    gateReason.set(result.reason());
  }
```

In `robotPeriodic`, call `updateGate(now);` below the line with `updateWorld`.

**Check it:** In AdvantageScope, `Tutorial/GateReason` says `Dynamic shot readiness gate satisfied`. Every 10 seconds it says `Post-bump hold active` for half a second.

**If it does not work:**

* **No `Tutorial` in the list**: `updateGate(now)` is not called.
* **There is never a bump**: The bump is in g, not in m/s^2. It needs more than 0.5 g.
{% endstep %}

{% step %}
### Run the feeder with a command

A **command** is a task that runs over many ticks. In Commands v3 you write it as a loop. `coroutine.yield()` ends the work for this tick, and the loop goes on in the next one.

Add the feeder below `gateReason`:

```java
  private final Feeder feeder = new Feeder();
  private final BooleanPublisher feeding =
      NetworkTableInstance.getDefault().getBooleanTopic("/Tutorial/Feeding").publish();
```

Add this class at the end, inside `Robot`:

```java
  private class Feeder implements Mechanism {
    Command feedWhenReady() {
      return run(coroutine -> {
            while (true) {
              feeding.set(readyToShoot); // on a real robot: run or stop the feeder motor
              coroutine.yield();
            }
          })
          .whenCanceled(() -> feeding.set(false))
          .named("Feed when ready");
    }
  }
```

Start it when teleop starts:

```java
  @Override
  public void teleopStart() {
    Scheduler.getDefault().schedule(feeder.feedWhenReady());
  }
```

Add this as the last line of `robotPeriodic`:

```java
    Scheduler.getDefault().run();
```

**Check it:** Select **Teleoperated** in the simulation GUI. `Tutorial/Feeding` turns `true`. After each bump it is `false` for half a second. If you disable the robot, it stays `false`.

**If it does not work:**

* **It is always `false`**: The robot is disabled, or `Scheduler.getDefault().run()` is missing.
* **`Missing call to coroutine.yield() inside loop`**: The loop needs `coroutine.yield()`. Without it, the whole robot stops.
{% endstep %}

{% step %}
### Shoot from farther away

Change the distance to `6.0`:

```java
  private static final double GOAL_DISTANCE = 6.0;
```

**Check it:** The feeder stays off, and the reason starts with `Outside dynamic gate`. At 3 m, 5 degrees is good enough. At 6 m the limit is 2 degrees. Then change it back to `3.0`.

**If it does not work:** If the feeder still runs, check that `SHOOTING_SPOT` is the second input, and not `ROBOT`.
{% endstep %}
{% endstepper %}

<figure><img src="../../.gitbook/assets/yaece-shot-gate.svg" alt="Line chart. Up to 1.5 m from the goal the robot may be off by 10 degrees. The limit falls in a straight line to 2 degrees at 6 m and stays there."><figcaption><p>The farther the goal, the better your aim has to be.</p></figcaption></figure>

The robot in this tutorial stands still. [How do I gate shots on the move?](../../how-to/gate-shots-on-the-move.md) has the settings for a moving robot.
