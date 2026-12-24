---
description: Show a remembered ball in AdvantageScope.
icon: globe
---

# Remember a ball

A camera sees a ball only while it looks at it. The **world model** remembers it for longer. In this step a made-up camera sees a ball for 5 seconds, then the ball is gone for 5 seconds.

{% stepper %}
{% step %}
### Write Robot.java

Open `src/main/java/first/robot/Robot.java` and replace everything in it:

{% code title="first/robot/Robot.java" %}
```java
package first.robot;

import java.util.List;
import org.wpilib.framework.TimedRobot;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.system.Timer;
import yaece.bridges.AdvantageScopeTelemetryBridge;
import yaece.bridges.TelemetryVerbosity;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.SeasonConfig;
import yaece.tactics.TacticalRecommendation;
import yaece.world.FieldWorldModel;
import yaece.world.WorldSnapshot;

public class Robot extends TimedRobot {
  // Made-up positions in meters, so that this works without a real robot.
  // Math.PI turns the robot toward the Red wall.
  private static final Pose3d ROBOT =
      new Pose3d(5.0, -2.0, 0.0, new Rotation3d(0.0, 0.0, Math.PI));
  private static final Pose3d BALL = new Pose3d(3.0, -2.0, 0.12, new Rotation3d());

  private final SeasonConfig season =
      SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
  private final FieldWorldModel world = new FieldWorldModel(season, 0.45);
  private final AdvantageScopeTelemetryBridge telemetry =
      new AdvantageScopeTelemetryBridge(TelemetryVerbosity.FULL_ADVANTAGESCOPE);

  @Override
  public void robotPeriodic() {
    double now = Timer.getTimestamp();
    WorldSnapshot snapshot = updateWorld(now);
    telemetry.publish(snapshot, TacticalRecommendation.idle(ROBOT, "Tutorial"));
  }

  private WorldSnapshot updateWorld(double now) {
    boolean ballOnField = now % 10.0 < 5.0; // 5 s there, 5 s gone
    world.updateEgoPose(ROBOT, now);
    if (ballOnField) {
      world.addGamePieceObservations(
          List.of(GamePieceObservation6DoF.field6DoF(1, BALL, 0.9, now)));
    }
    return world.step(now);
  }
}
```
{% endcode %}

* The **season file** describes the field and its game pieces. YAECE brings this example with it.
* `0.45` is the radius of your robot in meters, bumpers included.
* `1` is the camera's number for this kind of piece. In the example file, `1` is a ball.
* `0.9` is the confidence: how sure the camera is, from 0 to 1.

**Check it:** Run **WPILib: Build Robot Code**. It ends with `BUILD SUCCESSFUL`.

**If it does not work:**

* **`package yaece... does not exist`**: The vendordep is missing. See [Install YAECE](../install-yaece.md).
* **`package first.robot does not match`**: Keep the file in the folder `first/robot`.
{% endstep %}

{% step %}
### Watch it in AdvantageScope

1. Run **WPILib: Simulate Robot Code** and choose the simulation GUI.
2. Open AdvantageScope and choose **File**, then **Connect to Simulator**.
3. Open a **3D Field** tab. From `yaece/telemetry`, drag `egoPose` onto the field as a robot and `gamePieces` as a game piece.

**Check it:** Watch `gamePieces` for 10 seconds. The ball disappears and comes back.

**If it does not work:**

* **No `yaece` in the list**: The simulation is not running, or `telemetry.publish(...)` is missing.
* **The season file is not found**: The path has to start with `/`.
{% endstep %}
{% endstepper %}

## What you just saw

The ball was gone after 5 seconds, but it stayed on the screen for 1.8 seconds more. That is how long YAECE remembers a piece that nobody sees.

This memory helps when your robot turns away for a moment. It hurts when another robot takes the ball: you drive to a **ghost**. The next step removes ghosts.

On a real robot, the robot pose comes from your odometry and the ball from your camera.
