---
description: Notice a lost coprocessor, swapped hardware and a shifted camera.
icon: heart-pulse
---

# How do I notice lost links and wrong settings?

These small classes catch problems that are easy to miss at an event. Use the ones you need. To run them all before a match, see [How do I test the robot before a match?](pit-and-prematch-self-tests.md)

{% stepper %}
{% step %}
### Notice when the coprocessor is gone

A **coprocessor** is a second computer, often for cameras. Let it send a number that goes up by one with each frame:

```java
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.bridges.CoprocessorLinkWatchdog.LinkState;

CoprocessorLinkWatchdog link =
    new CoprocessorLinkWatchdog(
        0.25, // seconds without a frame until the link counts as lost
        0.20); // share of lost frames that is too much

link.recordPacket(frameNumber, now); // for each new frame
LinkState state = link.evaluate(now); // in every tick
```

* **`HEALTHY`**: All good.
* **`DEGRADED`**: 20% of the frames or more were lost.
* **`LOCAL_FAILSAFE`**: No new frame for 0.25 s. Use only sensors on the robot.

**Check it:** Pull the network cable. The state changes to `LOCAL_FAILSAFE`.

**If it does not work:** If it stays there after the coprocessor restarts, the numbers started at 0 again. Old numbers are refused. Create a new watchdog.
{% endstep %}

{% step %}
### Notice settings from another robot

Encoder offsets belong to one chassis. If you move SystemCore to the practice robot, its offsets are wrong and the robot drives crooked.

```java
import java.util.Map;
import yaece.world.HardwareStampedParams;

HardwareStampedParams chassis =
    new HardwareStampedParams(
        "competition robot",
        Map.of("FrontLeft", 0.250, "FrontRight", -0.125), // offsets in rotations
        0.001); // allowed difference
var check = chassis.validate(offsetsReadFromEncoders);
```

You read the offsets from your encoders yourself. YAECE only compares them.

**Check it:** Change one number by 0.01. `check.valid()` is `false`, and `check.mismatchReason()` names the encoder.

**If it does not work:** After you replace a swerve module, save its new offset here.
{% endstep %}

{% step %}
### Notice a camera that moved

A camera that was hit reports a wrong pose. Compare each camera with the pose you trust:

```java
import yaece.world.ShadowPoseComparator;
import yaece.world.ShadowPoseComparator.SourceHealth;

ShadowPoseComparator cameras = new ShadowPoseComparator();
SourceHealth health = cameras.compare("FrontCam", poseFromThisCamera, trustedPose);
```

`health.level()` is `WARN` above 6 degrees, and `FAIL` above 15 degrees or 1.0 m.

**Check it:** Turn the camera by 8 degrees on its mount. The level is `WARN`.

**If it does not work:** If it fails only while the robot spins, the two poses are from different times.
{% endstep %}

{% step %}
### Accept a pickup path only if it fits

A coprocessor may compute the path to a piece. When the answer arrives, the robot has already moved. `QuadraticPickupPlanner` takes a path only if it starts close to the robot:

```java
import org.wpilib.math.geometry.Translation2d;
import yaece.tactics.QuadraticPickupPlanner;
import yaece.tactics.QuadraticPickupPlanner.QuadraticTrajectory;

QuadraticPickupPlanner pickup = new QuadraticPickupPlanner();
QuadraticTrajectory path =
    QuadraticPickupPlanner.fitThroughTarget(
        1L, // number of this path
        new Translation2d(1.0, 1.0), // start
        new Translation2d(1.0, 0.0), // velocity at the start
        new Translation2d(3.0, 2.0), // piece
        1.0, // seconds to get there
        5.0); // how good this path is
boolean accepted = pickup.offer(path, intakePosition, intakeVelocity);
```

By default the start may be 1.0 m and 1.0 m/s off.

**Check it:** With the intake at `(1.1, 1.0)` it is accepted. At `(5.0, 1.0)` it is refused.

**If it does not work:** Pass the position of the intake, and not of the robot center.
{% endstep %}

{% step %}
### Correct the shot speed for one event

New game pieces fly differently from worn ones. Change one number, and not your whole table:

```java
import yaece.ballistics.EventBallisticTrim;

EventBallisticTrim trim = new EventBallisticTrim();
trim.setExitVelocityScale(0.95);
double speed = trim.applyToExitSpeed(15.0);
double flightTime = trim.applyToTimeOfFlight(0.80);
```

**Check it:** `speed` is 14.25 and `flightTime` is 0.84.

**If it does not work:** The scale always stays between 0.80 and 1.20. If you need more, measure your table again.
{% endstep %}
{% endstepper %}
