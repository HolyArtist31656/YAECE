---
description: Delete remembered balls when the camera sees an empty floor.
icon: eraser
---

# Forget a ball that is gone

A camera also tells you where nothing is. If it looks at a spot and sees no ball there, the ball is gone. In this step you tell YAECE what the camera can see.

{% stepper %}
{% step %}
### Describe the camera and an opponent

Add these imports to `Robot.java`:

```java
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.RobotAffiliation;
import yaece.perception.RobotObservation;
import yaece.world.FieldWorldModel.CameraFovSpec;
```

Add an opponent below `BALL`:

```java
  private static final Pose3d OPPONENT_A = new Pose3d(-1.0, 2.0, 0.0, new Rotation3d());
```

Add the camera below `telemetry`:

```java
  private final CameraFovSpec camera =
      CameraFovSpec.of(
          "FrontCam",
          new Transform3d(new Translation3d(0.3, 0.0, 0.25), new Rotation3d()),
          70.0, // horizontal field of view in degrees
          0.4, // nearest visible distance in meters
          5.0); // farthest visible distance in meters
```

The `Transform3d` says where the camera sits on the robot: 0.3 m in front of the center and 0.25 m high.

**Check it:** The project builds.

**If it does not work:** If `CameraFovSpec` is not found, check its import. It is a class inside `FieldWorldModel`.
{% endstep %}

{% step %}
### Report every camera frame

Replace the method `updateWorld`:

```java
  private WorldSnapshot updateWorld(double now) {
    boolean ballOnField = now % 10.0 < 5.0; // 5 s there, 5 s gone
    world.updateEgoPose(ROBOT, now);
    world.addRobotObservations(
        List.of(RobotObservation.fieldRobot(OPPONENT_A, RobotAffiliation.OPPONENT, 0.9, now)));
    if (ballOnField) {
      world.recordCameraFrame(
          camera, List.of(GamePieceObservation6DoF.field6DoF(1, BALL, 0.9, now)), now);
    } else {
      world.recordEmptyCameraObservation(camera, now);
    }
    return world.step(now);
  }
```

`recordCameraFrame` replaces `addGamePieceObservations`. It reports the balls and also what the camera looked at.

**Check it:** Start the simulation again. The ball now disappears at once, not after 1.8 seconds.

**If it does not work:**

* **It still takes 1.8 seconds**: The `else` part is missing. YAECE has to hear about empty frames too.
* **The ball never appears**: The first input of `field6DoF` has to be `1`.
{% endstep %}

{% step %}
### Hide the ball behind the opponent

Move the opponent between the camera and the ball:

```java
  private static final Pose3d OPPONENT_A = new Pose3d(4.0, -2.0, 0.0, new Rotation3d());
```

**Check it:** The ball stays for 1.8 seconds again. The camera cannot look through a robot, so YAECE does not delete the ball. Then change the position back to `-1.0, 2.0`.

**If it does not work:** If the ball still disappears at once, `addRobotObservations` is missing.
{% endstep %}
{% endstepper %}

<figure><img src="../../.gitbook/assets/yaece-ghost-clearing.svg" alt="Top view of a camera. Ball 1 is in clear view but missing in 2 frames, so it is deleted. Ball 2 is behind a robot, so it is kept. Ball 3 is in the outer 4 degrees of the view, so it is kept."><figcaption><p>The three cases. YAECE needs two empty frames, so one bad picture deletes nothing.</p></figcaption></figure>

{% hint style="warning" %}
Report an empty frame only if the camera works. If the camera is unplugged, report nothing. Otherwise YAECE deletes balls that are still there.
{% endhint %}

[How do I clear ghost game pieces?](../../how-to/clear-ghost-game-pieces-fov.md) shows how to set this up for a real camera.
