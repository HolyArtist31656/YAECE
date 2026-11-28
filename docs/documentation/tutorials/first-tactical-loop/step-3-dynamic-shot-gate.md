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

## Check it

Inject a simulated `> 0.5 g` acceleration spike in a unit test and confirm `gate.readyToScore()` stays `false` during the 0.5 s post-bump hold, then returns `true` once settled.

## If it did not work

* **Gate always returns `false`:** Check that `visionFresh` is `true`, `turretReady` and `flywheelReady` are `true`, and `aimErrorDeg` is within the distance-scaled tolerance.
* **Gate never triggers a bump hold:** Pass linear acceleration delta in `g` (not `m/s^2`) to `recordChassisAccelerationG(...)`.
