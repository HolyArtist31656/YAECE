---
icon: globe
---

# Step 1: Build FieldWorldModel & SeasonConfig

**Goal:** Initialize `FieldWorldModel` with your season geometry and update your robot's 3D pose every 20 ms.

```java
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.system.Timer;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;
import yaece.world.WorldSnapshot;

// Construct once in RobotContainer (0.45 m robot bumper radius)
SeasonConfig seasonConfig =
    SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
FieldWorldModel worldModel = new FieldWorldModel(seasonConfig, 0.45);

// Inside robotPeriodic():
double nowSec = Timer.getTimestamp();
worldModel.updateEgoPose(currentRobotPose3d, nowSec);
WorldSnapshot snapshot = worldModel.step(nowSec);
```

{% hint style="tip" %}
`worldModel.step(nowSec)` returns an immutable `WorldSnapshot`, pass that exact snapshot to your tactical arbiters, command factories, and AdvantageScope logger so every subsystem sees the same consistent state!
{% endhint %}

## Check it

Run `./gradlew compileJava`. The project should compile cleanly and `snapshot.timestampSec()` should advance every 20 ms in simulation.

## If it did not work

* **Cannot resolve `Timer`:** Import `org.wpilib.system.Timer` (WPILib 2027 uses `Timer.getTimestamp()`, not the removed `getFPGATimestamp()`).
* **`SeasonConfig` resource not found:** Verify the resource path starts with `/` (for example `/yaece/seasons/sample_2027_template.json`).
