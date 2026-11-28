---
icon: video
---

# Step 2: Feed Vision & Clear Ghost Pieces

**Goal:** Describe your intake camera's field of view once so `FieldWorldModel` automatically erases ghost game pieces whenever the camera looks at empty carpet.

```java
import org.wpilib.math.geometry.Transform3d;
import yaece.world.FieldWorldModel.CameraFovSpec;

// Define once: camera name, robot-to-camera mount, 70 deg HFOV, 0.4 m min range, 5.0 m max range
CameraFovSpec intakeCam = CameraFovSpec.of(
    "YallFrontIntakeCam",
    robotToIntakeCameraTransform3d,
    70.0,
    0.4,
    5.0
);

// When your camera sees pieces:
worldModel.recordCameraFrame(intakeCam, observedPieces6DoF, nowSec);

// When your camera is healthy/connected and sees ZERO pieces:
worldModel.recordEmptyCameraObservation(intakeCam, nowSec);
```

## Check it

In simulation, feed a piece in front of the camera, then feed an empty camera frame while facing that spot. `snapshot.gamePieces()` should clear the ghost piece automatically.

## If it did not work

* **Ghost pieces never clear:** Check that `CameraFovSpec` min/max range and FOV degrees cover the piece's position in robot frame.
* **Real pieces disappear behind another robot:** Feed tracked robot poses into `worldModel` so occlusion masking protects hidden pieces.
