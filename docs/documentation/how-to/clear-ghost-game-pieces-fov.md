---
description: Stop driving to game pieces that are already gone.
icon: eraser
---

# How do I clear ghost game pieces?

A **ghost** is a piece that YAECE remembers although another robot took it. Tell YAECE what your camera can see, and it deletes ghosts by itself.

You need a `FieldWorldModel`, as in [Forget a ball that is gone](../tutorials/first-tactical-loop/step-2-vision-and-fov-clearing.md).

{% stepper %}
{% step %}
### Measure the camera

```java
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.world.FieldWorldModel.CameraFovSpec;

CameraFovSpec camera =
    new CameraFovSpec(
        "FrontCam",
        new Transform3d(new Translation3d(0.3, 0.0, 0.25), new Rotation3d()),
        70.0, // horizontal field of view in degrees
        0.4, // nearest visible distance in meters
        4.0, // farthest distance at which it finds every piece
        8.0); // strip at each edge to ignore, in degrees
```

`CameraFovSpec.of(...)` takes the same values without the last one and uses 4 degrees.

**Check it:** Put a piece at the farthest distance. The camera has to find it in every frame.

**If it does not work:** Make the distance shorter. If it is too long, YAECE deletes real pieces that the camera missed.
{% endstep %}

{% step %}
### Report each frame once

```java
if (cameraIsConnected && newFrameArrived) {
  world.recordCameraFrame(camera, piecesInThisFrame, frameTimeSec);
}
```

* Report frames without pieces too. The list is then empty.
* Give the frame and its pieces the same time. That is when the picture was taken, in seconds.
* Do not call `addGamePieceObservations` for the same pieces.

**Check it:** Take a piece away while the camera looks at it. It leaves `snapshot.gamePieces()` after two frames.

**If it does not work:**

* **Ghosts stay**: Empty frames are not reported, or they are more than 0.25 s old.
* **Real pieces disappear**: The time of the frame is later than the time of its pieces.
{% endstep %}

{% step %}
### Report other robots

A piece behind a robot is hidden, not gone. YAECE needs to know where the other robots are:

```java
world.addRobotObservations(robotsSeenByCameras);
```

The order does not matter. `step(now)` handles robots first.

**Check it:** Stand a robot between the camera and a piece. The piece stays for up to 1.8 s.

**If it does not work:** The robot has to be in `snapshot.robots()`. YAECE forgets robots after 1.5 s without a new observation.
{% endstep %}
{% endstepper %}

## What it does not know

* **Field parts**: A wall or a tower also hides pieces, but YAECE checks only robots. Choose a short farthest distance if your field has many of them.
* **Height**: YAECE checks the view from above. It does not know if the camera looks over a piece.
* **`YaeceEngine`**: The engine has no method for camera frames. Use `FieldWorldModel` directly.

[Ghosts and hidden pieces](../understanding/fov-negative-clearing-and-occlusion.md) explains the idea.
