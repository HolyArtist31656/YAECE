# `yaece.perception`

Public API types in `yaece.perception` (9 types).

## `CameraBumperBearing` (`record`)

Multi-camera bumper detection bearing in the ego robot's XY frame, used to stamp `RobotAffiliation#ALLY` or `RobotAffiliation#OPPONENT` onto 2D LiDAR range clusters (or provide camera-only range fallback).

## `GamePieceObservation6DoF` (`record`)

Sensor-agnostic 6-DoF (or monocular-fallback) game-piece observation fed into YAECE from any vision, RGB-D, or simulation source.

**Key constructors and methods:**

- `GamePieceObservation6DoF field6DoF( int visionClassId, Pose3d fieldPose, double confidence, double timestampSec)`
- `GamePieceObservation6DoF robot6DoF( int visionClassId, Pose3d robotRelativePose, double confidence, double timestampSec)`

## `LidarCameraRobotFuser` (`class`)

Fuses 360-degree 2D LiDAR bumper clusters with multi-camera bumper bearing detections into robot-frame `RobotObservation` records. Filters LiDAR arcs by realistic FRC bumper chord width, associates each cluster with the closest camera bearing within...

**Key constructors and methods:**

- `LidarCameraRobotFuser()`
- `LidarCameraRobotFuser( double minBumperWidthMeters, double maxBumperWidthMeters, double maxBearingDiffRad, double maxRangeMeters)`
- `List<RobotObservation> fuse( List<LidarCluster> lidarClusters, List<CameraBumperBearing> cameraBearings)`

## `LidarCluster` (`record`)

Bumper-height 2D LiDAR arc cluster expressed in the ego robot's XY frame (+X forward, +Y left).

**Key constructors and methods:**

- `double bearingRad()`
- `double rangeMeters()`

## `MonocularRaycaster` (`class`)

Tilt-compensated monocular ground-plane raycaster for teams without RGB-D or 6-DoF coprocessors. Uses the live 3D ego pose (including roll/pitch from QuestNav or IMU) and the camera's `robotToCamera` transform to intersect the camera ray with `z =...

**Key constructors and methods:**

- `Optional<GamePieceObservation6DoF> raycastToFloor( int visionClassId, double targetYawRad, double targetPitchRad, Tra...`

## `ObservationFrame` (`enum`)

Coordinate frame in which an incoming sensor observation is expressed.

## `PieceDetectionFilter` (`class`)

4-gate closed-loop vision game-piece target filter (distilled from FRC 1678's `DetectionPIDToPoseCommand`): <ol> Acquisition debounce (`40 ms` default) before accepting a new detection stream, Optional spatial inclusion polygon filter, Heading-cone gate...

**Key constructors and methods:**

- `PieceDetectionFilter()`
- `PieceDetectionFilter(double debounceSec, double maxHeadingConeRad, int windowSize)`
- `Optional<Pose2d> update( Translation2d rawPieceFieldPos, Pose2d egoPose2d, List<Translation2d> optionalInclusionZone,...`
- `void reset()`

## `RobotAffiliation` (`enum`)

Alliance affiliation of an observed non-ego robot on the field.

## `RobotObservation` (`record`)

Sensor-agnostic observation of another robot (ally, opponent, or unclassified obstacle) from multi-camera bumper detection, 2D LiDAR, or fused perception.

**Key constructors and methods:**

- `RobotObservation fieldRobot( Pose3d fieldPose, RobotAffiliation affiliation, double confidence, double timestampSec)`
