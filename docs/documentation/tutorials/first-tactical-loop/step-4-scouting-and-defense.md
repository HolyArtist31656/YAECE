---
description: Use scouting data to block the most dangerous opponent.
icon: shield
---

# Choose who to block

Two opponents drive toward their goal. You can block only one of them. The **defense interceptor** compares them and gives you a place to drive to.

{% stepper %}
{% step %}
### Compare two opponents

Add these imports to `Robot.java`:

```java
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.tactics.DefenseInterceptor;
import yaece.tactics.RobotKinematicsSpec;
import yaece.world.TrackedRobot;
```

Add a second opponent below `OPPONENT_A`:

```java
  private static final Pose3d OPPONENT_B = new Pose3d(-4.0, -1.5, 0.0, new Rotation3d());
```

In `updateWorld`, report both opponents:

```java
    world.addRobotObservations(
        List.of(
            RobotObservation.fieldRobot(OPPONENT_A, RobotAffiliation.OPPONENT, 0.9, now),
            RobotObservation.fieldRobot(OPPONENT_B, RobotAffiliation.OPPONENT, 0.9, now)));
```

Add the interceptor below `feeding`:

```java
  private final ScoutingPriorRegistry scouting = new ScoutingPriorRegistry();
  private final DefenseInterceptor defense =
      new DefenseInterceptor(season, RobotKinematicsSpec.FRC_SWERVE_DEFAULT, scouting);
```

Add this method:

```java
  private TacticalRecommendation planDefense(WorldSnapshot snapshot) {
    return defense.evaluate(
        snapshot,
        AllianceSide.BLUE,
        MatchPeriod.TELEOP,
        60.0, // seconds left in the match
        DefenseStrategyMode.HIGHEST_THREAT,
        null); // no score estimate
  }
```

In `robotPeriodic`, publish its answer:

```java
    telemetry.publish(snapshot, planDefense(snapshot));
```

**Check it:** `yaece/telemetry/reason` says `Blocking opponent #2`. That is opponent B, because it is closer to the goal. Drag `opponents` and `recommendedTarget` onto the 3D field to see it.

**If it does not work:**

* **The reason is still `Tutorial`**: The old `telemetry.publish(...)` line is still there. Replace it.
* **The numbers are swapped**: YAECE numbers robots in the order it sees them. Report opponent A first.
{% endstep %}

{% step %}
### Add what your scouts know

Your scouts say that team 9991 scores a lot and that team 9992 only plays defense. Add a constructor:

```java
  public Robot() {
    scouting.registerTeamProfile(OpponentProfile.of(9991, RobotRolePrior.PRIMARY_SCORER));
    scouting.registerTeamProfile(OpponentProfile.of(9992, RobotRolePrior.DEFENDER));
  }
```

A camera sees robots, but it does not know their team numbers. You have to say which robot is which. Add this at the start of `planDefense`:

```java
    for (TrackedRobot opponent : snapshot.opponents()) {
      int team = opponent.pose3d().getX() > -2.0 ? 9991 : 9992;
      scouting.bindTrackToTeam(opponent.trackId(), team);
    }
```

**Check it:** The reason changes to `Blocking opponent #1 (Team 9991, PRIMARY_SCORER)`. Opponent A is farther away, but it scores more.

**If it does not work:** If no team number appears in the reason, `bindTrackToTeam` does not run, or that team has no profile.
{% endstep %}
{% endstepper %}

On a real robot, use bumper numbers from a camera or a button for your drive team. See [How do I use scouting data for defense?](../../how-to/configure-3v3-scouting-and-defense.md)

## The complete file

{% code title="first/robot/Robot.java" %}
```java
package first.robot;

import java.util.List;
import org.wpilib.command3.Command;
import org.wpilib.command3.Mechanism;
import org.wpilib.command3.Scheduler;
import org.wpilib.framework.TimedRobot;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import org.wpilib.networktables.BooleanPublisher;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.networktables.StringPublisher;
import org.wpilib.system.Timer;
import yaece.bridges.AdvantageScopeTelemetryBridge;
import yaece.bridges.TelemetryVerbosity;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.RobotAffiliation;
import yaece.perception.RobotObservation;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.tactics.DefenseInterceptor;
import yaece.tactics.RobotKinematicsSpec;
import yaece.tactics.ShotReadinessGate;
import yaece.tactics.ShotReadinessGate.ReadinessResult;
import yaece.tactics.TacticalRecommendation;
import yaece.world.FieldWorldModel;
import yaece.world.FieldWorldModel.CameraFovSpec;
import yaece.world.TrackedRobot;
import yaece.world.WorldSnapshot;

public class Robot extends TimedRobot {
  // Made-up positions in meters, so that this works without a real robot.
  // Math.PI turns the robot toward the Red wall.
  private static final Pose3d ROBOT =
      new Pose3d(5.0, -2.0, 0.0, new Rotation3d(0.0, 0.0, Math.PI));
  private static final Pose3d BALL = new Pose3d(3.0, -2.0, 0.12, new Rotation3d());
  private static final Pose3d OPPONENT_A = new Pose3d(-1.0, 2.0, 0.0, new Rotation3d());
  private static final Pose3d OPPONENT_B = new Pose3d(-4.0, -1.5, 0.0, new Rotation3d());
  private static final Pose3d SHOOTING_SPOT =
      new Pose3d(5.0, -2.0, 0.0, new Rotation3d(0.0, 0.0, Math.toRadians(185.0)));
  private static final double GOAL_DISTANCE = 3.0;

  private final SeasonConfig season =
      SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
  private final FieldWorldModel world = new FieldWorldModel(season, 0.45);
  private final AdvantageScopeTelemetryBridge telemetry =
      new AdvantageScopeTelemetryBridge(TelemetryVerbosity.FULL_ADVANTAGESCOPE);

  private final CameraFovSpec camera =
      CameraFovSpec.of(
          "FrontCam",
          new Transform3d(new Translation3d(0.3, 0.0, 0.25), new Rotation3d()),
          70.0, // horizontal field of view in degrees
          0.4, // nearest visible distance in meters
          5.0); // farthest visible distance in meters

  private final ShotReadinessGate gate = new ShotReadinessGate();
  private final Feeder feeder = new Feeder();
  private boolean readyToShoot = false;
  private final StringPublisher gateReason =
      NetworkTableInstance.getDefault().getStringTopic("/Tutorial/GateReason").publish();
  private final BooleanPublisher feeding =
      NetworkTableInstance.getDefault().getBooleanTopic("/Tutorial/Feeding").publish();

  private final ScoutingPriorRegistry scouting = new ScoutingPriorRegistry();
  private final DefenseInterceptor defense =
      new DefenseInterceptor(season, RobotKinematicsSpec.FRC_SWERVE_DEFAULT, scouting);

  public Robot() {
    scouting.registerTeamProfile(OpponentProfile.of(9991, RobotRolePrior.PRIMARY_SCORER));
    scouting.registerTeamProfile(OpponentProfile.of(9992, RobotRolePrior.DEFENDER));
  }

  @Override
  public void robotPeriodic() {
    double now = Timer.getTimestamp();
    WorldSnapshot snapshot = updateWorld(now);
    updateGate(now);
    telemetry.publish(snapshot, planDefense(snapshot));
    Scheduler.getDefault().run();
  }

  @Override
  public void teleopStart() {
    Scheduler.getDefault().schedule(feeder.feedWhenReady());
  }

  private WorldSnapshot updateWorld(double now) {
    boolean ballOnField = now % 10.0 < 5.0; // 5 s there, 5 s gone
    world.updateEgoPose(ROBOT, now);
    world.addRobotObservations(
        List.of(
            RobotObservation.fieldRobot(OPPONENT_A, RobotAffiliation.OPPONENT, 0.9, now),
            RobotObservation.fieldRobot(OPPONENT_B, RobotAffiliation.OPPONENT, 0.9, now)));
    if (ballOnField) {
      world.recordCameraFrame(
          camera, List.of(GamePieceObservation6DoF.field6DoF(1, BALL, 0.9, now)), now);
    } else {
      world.recordEmptyCameraObservation(camera, now);
    }
    return world.step(now);
  }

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

  private TacticalRecommendation planDefense(WorldSnapshot snapshot) {
    for (TrackedRobot opponent : snapshot.opponents()) {
      int team = opponent.pose3d().getX() > -2.0 ? 9991 : 9992;
      scouting.bindTrackToTeam(opponent.trackId(), team);
    }
    return defense.evaluate(
        snapshot,
        AllianceSide.BLUE,
        MatchPeriod.TELEOP,
        60.0, // seconds left in the match
        DefenseStrategyMode.HIGHEST_THREAT,
        null); // no score estimate
  }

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
}
```
{% endcode %}

## What you built

Your robot remembers the field, deletes ghosts, holds shots after a bump and picks an opponent. Next, connect one part to your own robot. The [Welcome page](../../README.md) lists guides for each task.
