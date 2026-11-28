---
icon: bullseye
---

# Step 3: Gate Shots Dynamically

**Goal:** Only feed a game piece into the shooter when your aim error is inside the distance-scaled band *and* the chassis has settled after any defense impact.

```java
import yaece.tactics.ShotReadinessGate;
import yaece.tactics.ShotReadinessGate.ReadinessResult;

ShotReadinessGate shotGate = new ShotReadinessGate();

// Whenever your IMU sees a sharp acceleration delta (in g):
shotGate.recordChassisAccelerationG(imuAccelDeltaG, nowSec);

// Evaluate readiness every 20 ms:
ReadinessResult gate = shotGate.evaluateDynamic(
    currentRobotPose3d,
    targetGoalPose3d,
    distanceToTargetMeters,
    chassisSpeedMps,
    visionFresh,
    visionTimestampSec,
    nowSec,
    isAutonomous,
    aimErrorDeg,
    turretAtSetpoint,
    flywheelAtSpeed
);

if (gate.readyToScore()) {
    feeder.feed();
}
```

Next: [Step 4: Add 3v3 Scouting & Defense](step-4-scouting-and-defense.md).
