# `yaece.bridges`

Public API types in `yaece.bridges` (9 types).

## `AdvantageScopeTelemetryBridge` (`class`)

Publishes live 3D `Pose3d` Struct arrays and tactical state under `yaece/telemetry/*` for AdvantageScope 3D Field visualization and YACSim desktop verification.

**Key constructors and methods:**

- `AdvantageScopeTelemetryBridge(TelemetryVerbosity verbosity)`
- `AdvantageScopeTelemetryBridge( NetworkTableInstance nt, String tablePath, TelemetryVerbosity verbosity)`
- `void setVerbosity(TelemetryVerbosity verbosity)`
- `void publish(WorldSnapshot world, TacticalRecommendation rec)`
- `void close()`

## `Coprocessor6DoFNtBridge` (`class`)

Subscribes to standardized coprocessor NT4 topics under `yaece/perception/*`, publishes `protocolVersion = 1`, fuses 2D LiDAR clusters with multi-camera bumper bearings, and feeds both 6-DoF game pieces and robot observations directly into `YaeceEngine`.

**Key constructors and methods:**

- `Coprocessor6DoFNtBridge()`
- `Coprocessor6DoFNtBridge( NetworkTableInstance nt, String tablePath, LidarCameraRobotFuser robotFuser)`
- `int getProtocolVersion()`
- `void pollInto(YaeceEngine engine)`
- `void close()`

## `CoprocessorLinkWatchdog` (`class`)

FRC 6328 Project Idun-inspired coprocessor link watchdog tracking monotonic `seqnum` packet loss, out-of-order frames, and comms timeout fail-safe transitions.

**Key constructors and methods:**

- `CoprocessorLinkWatchdog(double timeoutSeconds, double degradedLossThreshold)`
- `boolean recordPacket(long seqnum, double nowSec)`
- `double getPacketLossRatio()`
- `LinkState evaluate(double nowSec)`
- `long getDroppedCount()`

## `CoprocessorWireCodec` (`class`)

Pure-Java flat `double[]` wire codec (Protocol v{@value #PROTOCOL_VERSION}) for streaming 6-DoF game pieces, 2D LiDAR clusters, and multi-camera bumper bearings over NetworkTables 4. All decoded strides reject non-finite (`NaN` / `Infinity`) elements and...

**Key constructors and methods:**

- `double[] encodePieces6DoF(List<GamePieceObservation6DoF> pieces)`
- `List<GamePieceObservation6DoF> decodePieces6DoF(double[] raw)`
- `double[] encodeLidarClusters(List<LidarCluster> clusters)`
- `List<LidarCluster> decodeLidarClusters(double[] raw)`
- `double[] encodeCameraBearings(List<CameraBumperBearing> bearings)`
- `List<CameraBumperBearing> decodeCameraBearings(double[] raw)`

## `QuestNavAdapter` (`class`)

Zero-dependency QuestNav adapter converting Quest headset `Pose3d` frames into robot-center field poses via `robotToQuest.inverse()`, with automatic odometry fallback if QuestNav reports tracking loss.

**Key constructors and methods:**

- `QuestNavAdapter(Transform3d robotToQuest, Supplier<Pose3d> odometryFallback)`
- `Pose3d feedFrame( YaeceEngine engine, Pose3d questPose3d, double dataTimestampSec, boolean isTracking)`

## `TelemetryVerbosity` (`enum`)

Controls NetworkTables 4 telemetry volume published by `AdvantageScopeTelemetryBridge`.

## `YacSim3dBridge` (`class`)

Zero-dependency 3D CAD simulation bridge connecting external physics simulators (such as YACSim) to `YaeceEngine`, `PolarAutoAlignController`, `ShootOnTheMoveSolver`, and `YaeceInputRecorder` without requiring any simulator JAR on the runtime classpath.

**Key constructors and methods:**

- `YacSim3dBridge(YaeceEngine engine)`
- `YacSim3dBridge( YaeceEngine engine, PolarAutoAlignController alignController, ShootOnTheMoveSolver sotmSolver, YaeceInputRecorder recorder)`
- `YacSimTickOutput step(YacSimTickInput input)`

## `YallTargetBridge` (`class`)

Zero-dependency bridge converting vendor-neutral `YALL` (`yall.results.VisionTarget`) normalized target angles into tilt-compensated floor `GamePieceObservation6DoF` records or robot-frame `CameraBumperBearing` detections for LiDAR fusion. Follows YALL's...

**Key constructors and methods:**

- `YallTargetBridge(SeasonConfig season, Transform3d robotToCamera)`
- `Optional<GamePieceObservation6DoF> toFloorGamePiece( int detectedClassId, double targetYawRightDeg, double targetPitc...`
- `CameraBumperBearing toRobotBumperBearing( double targetYawRightDeg, RobotAffiliation affiliation, double confidence, ...`

## `YamsSwerveHooks` (`class`)

Simplified builder wiring YAMS/YAGSL `SwerveDrive.driveToPose(Pose2d)` and continuous `Supplier<Pose2d>` tracking commands into `YaeceExecutionHooks` and `YaeceCommandFactory`.

**Key constructors and methods:**

- `YaeceExecutionHooks create( Function<Pose2d, Command> driveToPose, Function<TacticalRecommendation, Command> scoreSeq...`
- `Command createContinuous( YaeceEngine engine, Function<Supplier<Pose2d>, Command> continuousDriveToPose, Supplier<Com...`
