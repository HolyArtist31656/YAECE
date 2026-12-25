<h1 align="center">YAECE</h1>

<p align="center"><b>Yet Another Encounter Control Engine</b><br>
Help your robot decide what to do next in a match.</p>

<p align="center">
  <a href="https://github.com/HolyArtist31656/YAECE/actions/workflows/publish-pages.yml"><img src="https://github.com/HolyArtist31656/YAECE/actions/workflows/publish-pages.yml/badge.svg" alt="CI status"></a>
  <a href="https://github.com/wpilibsuite/allwpilib/releases"><img src="https://img.shields.io/badge/WPILib-2027.1--1.0--beta-blue" alt="WPILib 2027.1-1.0-beta"></a>
  <a href="https://openjdk.org/"><img src="https://img.shields.io/badge/Java-25-orange" alt="Java 25"></a>
  <a href="LICENSE.txt"><img src="https://img.shields.io/badge/license-LGPL--3.0--or--later-blue" alt="License: LGPL-3.0-or-later"></a>
</p>

<p align="center">
  <a href="docs/documentation/README.md"><b>Documentation</b></a> |
  <a href="docs/documentation/tutorials/first-tactical-loop/README.md"><b>First tutorial</b></a> |
  <a href="docs/api-reference/README.md">API reference</a> |
  <a href="docs/changelog/README.md">Changelog</a>
</p>

---

YAECE is an open-source Java library for FRC teams on WPILib 2027. Your code tells it what the robot and its cameras see. It remembers the field, tells you when to shoot, and picks the next target. Your code still does the driving and the shooting.

<p align="center">
  <img src="docs/.gitbook/assets/yaece-tactical-loop.svg" width="800" alt="Four boxes in a loop. One, your sensors: robot position, pieces, other robots. Two, the world model remembers the field. Three, decisions: what should we do next, can we shoot now. Four, your commands drive, collect, shoot or defend.">
</p>

## Why YAECE?

- **No ghost pieces.** When a camera looks at a spot and the piece is gone, YAECE forgets it. A piece hidden behind another robot stays.
- **Fewer missed shots.** The shot gate waits after a hit from a defender. It allows more aim error close to the goal and less far away.
- **Better targets.** It skips pieces that another robot will reach first.
- **Smarter defense.** It uses your scouting data to choose who to block, and stays out of the way of your partners.
- **Any robot, any camera.** It needs only WPILib. You can use one part without the others.
- **Testable at home.** The same inputs give the same decisions, so you can test without a robot.

## Get started

1. **Create a WPILib 2027 project** in Java, and install the WPILib library for **Commands v3**.
2. **Install the YAECE vendordep.** In VS Code, run **WPILib: Manage Vendor Libraries**, choose **Install new libraries (online)**, and paste:

   ```text
   https://holyartist31656.github.io/YAECE/vendordeps/yaece_commands3.json
   ```

3. **Build the project** with **WPILib: Build Robot Code**.
4. **Follow the first tutorial.** [Your first tactical loop](docs/documentation/tutorials/first-tactical-loop/README.md) builds a simulated robot that remembers, shoots and defends.

[Install YAECE](docs/documentation/tutorials/install-yaece.md) explains each step.

> **Pre-release:** YAECE is an alpha version for WPILib `2027.1-1.0-beta`. Names can still change. Test it in simulation and on a practice field before you use it in a match.

## What it looks like

This robot remembers a ball and asks if it may shoot. The positions are made up, so it runs in simulation:

```java
package first.robot;

import java.util.List;
import org.wpilib.framework.TimedRobot;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import org.wpilib.system.Timer;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.SeasonConfig;
import yaece.tactics.ShotReadinessGate;
import yaece.world.FieldWorldModel;
import yaece.world.FieldWorldModel.CameraFovSpec;
import yaece.world.WorldSnapshot;

public class Robot extends TimedRobot {
  private final SeasonConfig season =
      SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
  private final FieldWorldModel world = new FieldWorldModel(season, 0.45); // robot radius in meters
  private final ShotReadinessGate gate = new ShotReadinessGate();
  private final CameraFovSpec camera =
      CameraFovSpec.of(
          "FrontCam",
          new Transform3d(new Translation3d(0.3, 0.0, 0.25), new Rotation3d()),
          70.0, // horizontal field of view in degrees
          0.4, // nearest visible distance in meters
          5.0); // farthest visible distance in meters

  @Override
  public void robotPeriodic() {
    double now = Timer.getTimestamp();
    // From your odometry. Math.PI: the robot faces the Red wall.
    Pose3d robot = new Pose3d(5.0, -2.0, 0.0, new Rotation3d(0.0, 0.0, Math.PI));
    Pose3d ball = new Pose3d(3.0, -2.0, 0.12, new Rotation3d()); // from your camera

    world.updateEgoPose(robot, now);
    world.recordCameraFrame(
        camera, List.of(GamePieceObservation6DoF.field6DoF(1, ball, 0.9, now)), now);
    WorldSnapshot snapshot = world.step(now);

    var shot =
        gate.evaluateDynamic(
            robot, // where the robot is
            robot, // where it should be for this shot
            3.0, // distance to the goal in meters
            0.0, // robot speed in m/s
            true, // shooter wheels are at speed
            now,
            now, // time of the newest camera pose
            false, // not in autonomous
            0.0, // seconds the driver has waited for this shot
            false, // no manual override
            false); // the shot needs a known position

    System.out.println(snapshot.gamePieces().size() + " ball, shoot: " + shot.readyToScore());
  }
}
```

After a few loops, the console prints `1 ball, shoot: true`.

[YAECE-RebuiltSim-Example](https://github.com/HolyArtist31656/YAECE-RebuiltSim-Example) is a larger simulation of a full match with YAECE.

## If it did not work

- **`Could not find io.github.holyartist31656.yaece:yaece-commands3`**: Open `vendordeps/yaece_commands3.json`. If its `groupId` is `publishing`, delete the file and install YAECE again.
- **`package org.wpilib.command3 does not exist`**: Install the WPILib library for Commands v3.
- **The robot sees no pieces**: The class number of your camera is not in the season file, or the time is not in seconds.
- **The shot gate never opens**: Print `shot.reason()`. It names the check that failed.

More answers are in [Troubleshooting](docs/documentation/tutorials/troubleshooting.md).

## Contributing

Bug reports and pull requests are welcome. [Contributing to YAECE](CONTRIBUTING.md) explains how to build and test a change.

## License

YAECE is licensed under the [GNU Lesser General Public License v3.0 or later](LICENSE.txt).
