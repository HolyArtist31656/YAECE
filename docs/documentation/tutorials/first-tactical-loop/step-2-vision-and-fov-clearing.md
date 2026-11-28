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

Next: [Step 3: Gate Shots Dynamically](step-3-dynamic-shot-gate.md).
