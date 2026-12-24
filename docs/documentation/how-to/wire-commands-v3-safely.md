---
description: Turn YAECE decisions into Commands v3 commands.
icon: bolt
---

# How do I run YAECE decisions as commands?

`YaeceEngine` puts the world model and all decisions into one object. `YaeceCommandFactory` starts your commands when the decision changes.

You need Commands v3 and a drivetrain that can drive to a pose.

{% code title="first/robot/RobotContainer.java" %}
```java
package first.robot;

import org.wpilib.command3.Command;
import org.wpilib.command3.Mechanism;
import org.wpilib.command3.button.CommandGamepad;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.system.Timer;
import yaece.commands3.CommandBindingGuard;
import yaece.commands3.YaeceCommandFactory;
import yaece.commands3.YaeceExecutionHooks;
import yaece.season.AllianceSide;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.tactics.RobotInventoryState;
import yaece.tactics.RobotKinematicsSpec;
import yaece.tactics.YaeceEngine;

public class RobotContainer {
  private final YaeceEngine engine =
      YaeceEngine.builder(
              SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json"))
          .withAlliance(AllianceSide.BLUE)
          .withKinematics(RobotKinematicsSpec.FRC_SWERVE_DEFAULT)
          .build();
  private final Drive drive = new Drive();
  private final CommandGamepad driver = new CommandGamepad(0);
  private final CommandBindingGuard bindings = new CommandBindingGuard();

  private final YaeceExecutionHooks hooks =
      new YaeceExecutionHooks(
          decision -> drive.driveTo(decision.targetPose3d().toPose2d()), // score
          decision -> drive.driveTo(decision.targetPose3d().toPose2d()), // collect
          decision -> drive.driveTo(decision.targetPose3d().toPose2d()), // wait
          decision -> drive.driveTo(decision.targetPose3d().toPose2d()), // defend
          null); // nothing to stow

  /** Call this from teleopStart(). */
  public void bindButtons() {
    bindings.bindOnce("autopilot", () -> driver.faceDown().onTrue(autopilot()));
  }

  /** Call this from robotPeriodic(), before the Scheduler runs. */
  public void updateDecisions(double secondsLeft) {
    engine.updateAndEvaluate(
        Timer.getTimestamp(), RobotInventoryState.empty(), MatchPeriod.TELEOP, secondsLeft);
  }

  private Command autopilot() {
    return YaeceCommandFactory.runAutonomousEncounter(
        engine, hooks, () -> driver.faceRight().getAsBoolean());
  }

  /** Stands for your drivetrain. */
  private static class Drive implements Mechanism {
    Command driveTo(Pose2d target) {
      return run(coroutine -> {
            while (true) {
              // Send one velocity toward the target here.
              coroutine.yield();
            }
          })
          .whenCanceled(() -> {}) // Stop the motors here.
          .named("Drive to pose");
    }
  }
}
```
{% endcode %}

{% stepper %}
{% step %}
### Update the engine first

In `robotPeriodic()`, do these in order:

1. Give the engine new data: `updateEgoPose`, `feedGamePieces` and `feedRobots`.
2. Call `updateDecisions(...)`.
3. Call `Scheduler.getDefault().run()`.

**Check it:** `engine.getLatestRecommendation().reason()` changes when you move the robot in simulation.

**If it does not work:** If it always says the same, `updateAndEvaluate` does not run.
{% endstep %}

{% step %}
### Bind each button once

`teleopStart()` runs again each time you enable the robot. Without `CommandBindingGuard`, the button would be bound again too.

**Check it:** Disable and enable the robot three times. `bindings.getBoundKeys()` still has one entry.

**If it does not work:** Call `bindOnce` with the same name every time. A new name is a new binding.
{% endstep %}

{% step %}
### Let the driver take over

The last input of `runAutonomousEncounter` ends the command. Here it is the right face button. A joystick that leaves its center also works well.

**Check it:** Press the button. `YAECE Autonomous Encounter` is no longer in the list of running commands.

**If it does not work:** The command does not start again by itself. Press the start button again.
{% endstep %}
{% endstepper %}

## Write your own commands

* Every loop needs `coroutine.yield()`. Without it, the whole robot stops.
* Clean up in `.whenCanceled(...)`. A Java `finally` block does not run when a Commands v3 command is canceled.
* Every command needs a name: `.named("...")`.

## Choose the right factory method

* **`runAutonomousEncounter`**: Starts a new command when the target changes. Use it with drive-to-pose commands.
* **`runContinuousEncounter`**: Keeps one drive command and changes its target. Use it if restarting is slow.
* **`withPossessionWatchdog`**: Stops a scoring command after the robot loses its piece.
