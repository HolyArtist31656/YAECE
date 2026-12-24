---
description: "Camera and LiDAR detections, and tools that turn them into field positions."
icon: eye
---

# yaece.perception

These types describe what your sensors saw. Feed them to [`FieldWorldModel`](yaece-world.md#fieldworldmodel) or `YaeceEngine`. All timestamps here are in **seconds**.

Guides: [How do I clear ghost game pieces?](../../documentation/how-to/clear-ghost-game-pieces-fov.md), [How do I log, replay and connect a coprocessor?](../../documentation/how-to/replay-datalog-and-coprocessor-wire.md)

* [`GamePieceObservation6DoF`](#gamepieceobservation6dof): One seen game piece.
* [`RobotObservation`](#robotobservation): One seen robot.
* [`ObservationFrame`](#observationframe): Which coordinates a pose uses.
* [`RobotAffiliation`](#robotaffiliation): Friend, foe or unknown.
* [`LidarCluster`](#lidarcluster): One blob from a LiDAR scan.
* [`CameraBumperBearing`](#camerabumperbearing): The direction to a bumper.
* [`LidarCameraRobotFuser`](#lidarcamerarobotfuser): Combines LiDAR and camera data.
* [`MonocularRaycaster`](#monocularraycaster): Finds a floor position with one camera.
* [`PieceDetectionFilter`](#piecedetectionfilter): Smooths a piece target.

## GamePieceObservation6DoF

**6DoF** means six degrees of freedom: position (x, y, z) and rotation (roll, pitch, yaw).

* **`visionClassId`** (`int`): Class number from your camera. Negative throws.
* **`pose3d`** (`Pose3d`): Position and rotation in meters. Null throws.
* **`frame`** (`ObservationFrame`): Field or robot coordinates. Null throws.
* **`positionConfidence`** (`double`): Trust in the position, 0 to 1.
* **`orientationConfidence`** (`double`): Trust in the rotation, 0 to 1.
* **`hasFull6DoFOrientation`** (`boolean`): `true` if the rotation was measured.
* **`timestampSec`** (`double`): Capture time in seconds. Negative or non-finite throws.

Confidence values are limited to 0 to 1. Non-finite ones become 0.

**Shortcuts**

* **`field6DoF(visionClassId, fieldPose, confidence, timestampSec)`**: A field pose with full rotation.
* **`robot6DoF(visionClassId, robotRelativePose, confidence, timestampSec)`**: A robot-relative pose with full rotation.

## RobotObservation

* **`pose3d`** (`Pose3d`): Position. Null throws.
* **`frame`** (`ObservationFrame`): Field or robot. Null throws.
* **`affiliation`** (`RobotAffiliation`): Who it is. Null throws.
* **`confidence`** (`double`): Limited to 0 to 1.
* **`estimatedRadiusMeters`** (`double`): Size as a circle. Must be positive.
* **`timestampSec`** (`double`): Seconds. Negative or non-finite throws.

`DEFAULT_ROBOT_RADIUS_METERS` is 0.45.

* **`fieldRobot(fieldPose, affiliation, confidence, timestampSec)`**: A field-frame observation with the default radius.

## ObservationFrame

* **`FIELD`**: Field coordinates. (0, 0) is the field center and +X points toward the Blue wall.
* **`ROBOT`**: Measured from your robot's center. +X is forward and +Y is left.

## RobotAffiliation

* **`ALLY`**: Your alliance.
* **`OPPONENT`**: The other alliance.
* **`UNKNOWN`**: Not identified.

## LidarCluster

**LiDAR** measures distance with a laser. A cluster is a group of points that form one object. Positions are robot-relative.

* **`centerXMeters`**, **`centerYMeters`** (`double`): Center of the cluster. Must be finite.
* **`clusterWidthMeters`** (`double`): Width. Must be positive.
* **`confidence`** (`double`): Limited to 0 to 1.
* **`timestampSec`** (`double`): Scan time in seconds. Negative or non-finite throws.

**Methods**

* **`bearingRad()`**: Angle to the center. Left is positive.
* **`rangeMeters()`**: Distance to the center.

## CameraBumperBearing

A **bearing** is a direction, as an angle from the robot's front.

* **`bearingRad`** (`double`): Radians. Left is positive. Must be finite.
* **`affiliation`** (`RobotAffiliation`): Bumper team. Null throws.
* **`confidence`** (`double`): Limited to 0 to 1.
* **`estimatedRangeMeters`** (`double`): Distance guess. Use 0 or less if unknown. Must be finite.
* **`timestampSec`** (`double`): Seconds. Negative or non-finite throws.

## LidarCameraRobotFuser

LiDAR knows where an object is. The camera knows whose bumper it is. This class joins the two.

* **`new LidarCameraRobotFuser()`**: Widths 0.40 to 1.25 m, angle limit 15 deg, range 8.0 m.
* **`new LidarCameraRobotFuser(minBumperWidthMeters, maxBumperWidthMeters, maxBearingDiffRad, maxRangeMeters)`**: Your own limits. They are not checked.
* **`fuse(lidarClusters, cameraBearings)`**: Returns robot-frame observations. A null list counts as empty.

**Rules**

* Clusters that are too narrow, too wide or too far are skipped.
* Each cluster takes the closest unused bearing inside the angle limit, in list order.
* A match uses 60% LiDAR and 40% camera confidence.
* An unmatched cluster becomes `UNKNOWN`.
* The radius is half the width, limited to 0.35 to 0.55 m.
* An unmatched bearing is used only with a range above 0.2 m and within the limit. Its confidence is multiplied by 0.75.

Timestamps are not compared. Pass in data from about the same moment.

## MonocularRaycaster

**Monocular** means one camera. A raycast follows the line from the camera until it reaches the piece height.

* **`raycastToFloor(visionClassId, targetYawRad, targetPitchRad, robotToCamera, egoPose3d, restHeightMeters, detectionConfidence, timestampSec)`**: Returns a field observation, or empty.

Yaw is positive to the left. Pitch is positive up. Both are in radians. `restHeightMeters` is the height of the piece's center.

It returns empty if the ray does not point down. It also returns empty if the hit is over 7.5 m away along the ray. Confidence shrinks with distance. The rotation is marked as not measured.

A negative class ID or bad timestamp throws.

## PieceDetectionFilter

Steadies one target position before you drive at it.

* **`new PieceDetectionFilter()`**: Wait 0.04 s, cone of 60 deg each side, average of 15 samples.
* **`new PieceDetectionFilter(debounceSec, maxHeadingConeRad, windowSize)`**: Your own values. `windowSize` below 1 throws. The wait is at least 0 and the cone at least 0.05 rad.
* **`update(rawPieceFieldPos, egoPose2d, optionalInclusionZone, timestampSec)`**: Returns the smoothed target, or empty.
* **`reset()`**: Forgets all samples and restarts the wait.

**The four gates**

1. If you give a zone (a list of corner points), the piece must be inside it.
2. The piece must be inside the cone in front of the robot.
3. Enough time must pass since the first accepted sample. This is called **debounce**.
4. The result is the average of recent samples. Its rotation points from the robot to the piece.

A null piece or robot pose resets the filter. A sample that fails gate 1 or 2 is skipped but does **not** reset it. Call `reset()` when you switch to a new piece.
