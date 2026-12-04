# Quadratic Pickup, Link Watchdog & Hardware Guards

Use this guide to gate asynchronous pickup trajectories, detect coprocessor packet loss or timeouts, catch SystemCore chassis swaps at boot, monitor camera disagreement, apply per-event ballistic trim, and run disabled pre-match GO/NO-GO checks.

## Before you start

This guide assumes `yaece-commands3` (or `yaece-core`) is installed and your `FieldWorldModel` is updating each loop (see [Installation & Season Configs](../tutorials/install-yaece.md) and [6-DoF World Model & FOV Negative Clearing](../tutorials/first-tactical-loop/step-2-vision-and-fov-clearing.md)).

## Wire the six competition guards

{% stepper %}
{% step %}
### Gate asynchronous pickup trajectories with `QuadraticPickupPlanner`

`QuadraticPickupPlanner` stores a zero-allocation 6-double quadratic curve (`x(t) = x0 + x1*t + x2*t^2`, `y(t) = y0 + y1*t + y2*t^2`) and accepts a new candidate only when its initial position and velocity match the current intake state within tolerance.

```java
// Fragment: fit and offer a pickup curve (package first.robot.tactics)
import org.wpilib.math.geometry.Translation2d;
import yaece.tactics.QuadraticPickupPlanner;
import yaece.tactics.QuadraticPickupPlanner.QuadraticTrajectory;

QuadraticPickupPlanner pickupPlanner = new QuadraticPickupPlanner();
QuadraticTrajectory candidate =
    QuadraticPickupPlanner.fitThroughTarget(
        1L,
        new Translation2d(1.0, 1.0),
        new Translation2d(1.0, 0.0),
        new Translation2d(3.0, 2.0),
        1.0,
        5.0);

boolean accepted =
    pickupPlanner.offer(candidate, new Translation2d(1.1, 1.0), new Translation2d(1.0, 0.0));
```

**Check it:** Confirm `accepted` is `true` when the intake is within `1.0 m` and `1.0 m/s` of the trajectory start, and `false` if you offer the same trajectory from `5.0 m` away.
{% endstep %}

{% step %}
### Monitor coprocessor health with `CoprocessorLinkWatchdog`

`CoprocessorLinkWatchdog` tracks monotonic `seqnum` frames from a vision or tactical coprocessor, rejects out-of-order duplicates, calculates packet loss ratio, and transitions cleanly between `HEALTHY`, `DEGRADED`, and `LOCAL_FAILSAFE`.

```java
// Fragment: feed incoming coprocessor sequence numbers each periodic loop
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.bridges.CoprocessorLinkWatchdog.LinkState;

CoprocessorLinkWatchdog linkWatchdog = new CoprocessorLinkWatchdog(0.25, 0.20);
linkWatchdog.recordPacket(1L, 1.00);
LinkState state = linkWatchdog.evaluate(1.02);
```

**Check it:** Evaluate at `nowSec = 1.02` (expect `HEALTHY`), skip sequence numbers `2` and `3` by recording `seqnum = 4` (expect `DEGRADED` and `getDroppedCount() == 2`), then evaluate at `nowSec = 1.50` with no new packets (expect `LOCAL_FAILSAFE`).
{% endstep %}

{% step %}
### Guard SystemCore chassis swaps and shadow camera disagreement

At robot boot, `HardwareStampedParams` checks live CANcoder magnet offsets against the stamped chassis profile (default `0.001 rot` tolerance) so moving a SystemCore between practice and competition robots fails fast instead of driving crooked. During matches, `ShadowPoseComparator` compares each camera's independent pose against your fused pose (`> 6 deg` `WARN`, `> 15 deg` `FAIL`).

```java
// Fragment: boot check + periodic camera shadow check
import java.util.Map;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import yaece.world.HardwareStampedParams;
import yaece.world.ShadowPoseComparator;
import yaece.world.ShadowPoseComparator.SourceHealth;

HardwareStampedParams chassisGuard =
    new HardwareStampedParams("comp-2027", Map.of("FL", 0.250, "FR", -0.125), 0.001);
HardwareStampedParams.ValidationResult bootCheck =
    chassisGuard.validate(Map.of("FL", 0.2502, "FR", -0.1251));

ShadowPoseComparator poseComparator = new ShadowPoseComparator();
SourceHealth camHealth =
    poseComparator.compare(
        "FrontLeftCam",
        new Pose2d(2.0, 2.0, Rotation2d.fromDegrees(8.0)),
        new Pose2d(2.0, 2.0, new Rotation2d()));
```

**Check it:** Confirm `bootCheck.valid()` is `true` for offsets within `0.001 rot` and `false` with a clear mismatch message if an offset is off by `0.01 rot`. Confirm `camHealth.level()` reports `WARN` for an 8-degree heading offset.
{% endstep %}

{% step %}
### Apply per-event scalar trim with `EventBallisticTrim`

`EventBallisticTrim` clamps an event-level exit-velocity scale factor into `[0.80, 1.20]` and scales nominal exit speed and time-of-flight consistently so you can adapt to softer or stiffer game pieces at each regional without editing your lookup table.

```java
// Fragment: adjust nominal exit speed and time of flight for event game-piece wear
import yaece.ballistics.EventBallisticTrim;

EventBallisticTrim eventTrim = new EventBallisticTrim();
eventTrim.setExitVelocityScale(0.95);
double trimmedExitSpeed = eventTrim.applyToExitSpeed(15.0);
double trimmedTof = eventTrim.applyToTimeOfFlight(0.80);
```

**Check it:** Confirm `trimmedExitSpeed` is `14.25 m/s` (`15.0 * 0.95`) and `trimmedTof` scales inversely to `0.80 / 0.95`.
{% endstep %}

{% step %}
### Run disabled pre-match GO/NO-GO checks with `PreMatchSelfTest`

`PreMatchSelfTest` combines `HardwareStampedParams`, `CoprocessorLinkWatchdog`, `ShadowPoseComparator`, battery voltage thresholds (`11.8 V` FAIL, `12.3 V` WARN), autonomous start-pose alignment (`0.5 m` / `10 deg`), FMS practice-profile lockout, and field-map hash parity into a single non-actuating disabled report.

```java
// Fragment: evaluate pre-match readiness in disabledPeriodic() (package first.robot)
import java.util.Map;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import yaece.world.PreMatchSelfTest;
import yaece.world.PreMatchSelfTest.Inputs;
import yaece.world.PreMatchSelfTest.Report;

PreMatchSelfTest selfTest =
    new PreMatchSelfTest(chassisGuard, linkWatchdog, poseComparator);
Report report =
    selfTest.evaluate(
        new Inputs(
            12.6,
            true,
            false,
            "rebuilt-2027-hash",
            "rebuilt-2027-hash",
            new Pose2d(2.0, 4.0, new Rotation2d()),
            new Pose2d(2.04, 4.01, Rotation2d.fromDegrees(1.5)),
            Map.of("FL", 0.2502, "FR", -0.1251),
            1.05));
```

**Check it:** Confirm `report.isGoForMatch()` returns `true` when all inputs are nominal, and drops to `false` (`Severity.FAIL`) if battery voltage falls below `11.8 V`, the practice profile is left active with FMS attached, or the robot is placed more than `0.5 m` from its expected auto start pose.
{% endstep %}
{% endstepper %}

## If it did not work

- **`CoprocessorLinkWatchdog` stays in `LOCAL_FAILSAFE`:** Verify your coprocessor starts `seqnum` at `>= 0` and strictly increments it on every frame; duplicate or decreasing sequence numbers are intentionally ignored.
- **`HardwareStampedParams` fails every boot after replacing a swerve module:** Update the stamped magnet offset map for the replaced module before re-enabling on the field.
- **`ShadowPoseComparator` triggers `FAIL` during rapid spins:** Make sure both `shadowPose` and `fusedPose` are sampled at matching timestamps so latency does not look like a camera mount shift.
- **`PreMatchSelfTest` flags `BatteryVoltage` on a fresh battery:** Verify SystemCore's battery voltage reading against a multimeter before relying on the `11.8 V` / `12.3 V` thresholds on alpha hardware.
