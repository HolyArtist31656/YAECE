---
icon: shield
---

# Step 4: Add 3v3 Scouting & Defense

**Goal:** Load your match's 3v3 roster and opponent scouting priors so `DefenseInterceptor` targets the biggest threat without crowding your teammates.

```java
import java.util.List;
import yaece.scouting.MatchRoster;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;

ScoutingPriorRegistry registry = new ScoutingPriorRegistry();

// 1. Set the 3v3 match roster (own team, 2 allies, 3 opponents)
registry.setMatchRoster(MatchRoster.of(
    2181,
    List.of(254, 1323),
    List.of(1678, 2910, 6328)
));

// 2. Register scouting priors for known opponents
registry.registerTeamProfile(OpponentProfile.of(1678, RobotRolePrior.PRIMARY_SCORER));
registry.registerTeamProfile(OpponentProfile.of(2910, RobotRolePrior.CYCLE_SPECIALIST));

// 3. Evaluate DefenseInterceptor with the latest WorldSnapshot
var decision = defenseInterceptor.evaluate(
    snapshot, ourAlliance, matchPeriod, timeRemainingSec, requestedMode, scoreProjection
);
```

## Check it

Run `./gradlew test` and verify `MatchRoster` loads your 3v3 teams and `EncounterArbiter` produces a non-null `TacticalRecommendation` every tick.

## If it did not work

* **All opponents treated identically:** Confirm you registered `OpponentProfile` entries in `ScoutingPriorRegistry` before constructing the roster.
* **Duplicate command triggers after disable/re-enable:** Wrap trigger bindings with `CommandBindingGuard` so bindings are never registered twice.

## The complete file

{% code title="first/robot/TacticalLoopExample.java" %}
```java
package first.robot;

import java.util.List;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import org.wpilib.system.Timer;
import yaece.season.SeasonConfig;
import yaece.tactics.ShotReadinessGate;
import yaece.world.FieldWorldModel;
import yaece.world.FieldWorldModel.CameraFovSpec;
import yaece.world.WorldSnapshot;

public final class TacticalLoopExample {
  private final FieldWorldModel worldModel;
  private final CameraFovSpec intakeCam;
  private final ShotReadinessGate shotGate;

  public TacticalLoopExample() {
    SeasonConfig season =
        SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
    this.worldModel = new FieldWorldModel(season, 0.45);
    this.intakeCam =
        CameraFovSpec.of(
            "FrontIntakeCam",
            new Transform3d(new Translation3d(0.30, 0.0, 0.25), new Rotation3d()),
            70.0,
            0.4,
            5.0);
    this.shotGate = new ShotReadinessGate();
  }

  public WorldSnapshot periodic(Pose3d robotPose3d, double imuAccelDeltaG) {
    double nowSec = Timer.getTimestamp();
    worldModel.updateEgoPose(robotPose3d, nowSec);
    worldModel.recordCameraFrame(intakeCam, List.of(), nowSec);
    shotGate.recordChassisAccelerationG(imuAccelDeltaG, nowSec);
    return worldModel.step(nowSec);
  }
}
```
{% endcode %}
