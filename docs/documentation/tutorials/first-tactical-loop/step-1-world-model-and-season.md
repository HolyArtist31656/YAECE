---
icon: globe
---

# Step 1: Build FieldWorldModel & SeasonConfig

**Goal:** Initialize `FieldWorldModel` with your season geometry and update your robot's 3D pose every 20 ms.

```java
import org.wpilib.math.geometry.Pose3d;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;
import yaece.world.WorldSnapshot;

// Construct once in RobotContainer (0.45 m robot bumper radius)
FieldWorldModel worldModel = new FieldWorldModel(seasonConfig, 0.45);

// Inside robotPeriodic():
double nowSec = Timer.getTimestamp();
worldModel.updateEgoPose(currentRobotPose3d, nowSec);
WorldSnapshot snapshot = worldModel.step(nowSec);
```

{% hint style="tip" %}
`worldModel.step(nowSec)` returns an immutable `WorldSnapshot` — pass that exact snapshot to your tactical arbiters, command factories, and AdvantageScope logger so every subsystem sees the same consistent state!
{% endhint %}

Next: [Step 2: Feed Vision & Clear Ghost Pieces](step-2-vision-and-fov-clearing.md).
