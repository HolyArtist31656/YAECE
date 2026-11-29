# `yaece.tactics`

Public API types in `yaece.tactics` (17 types).

## `CollisionDetector` (`class`)

Autonomous trajectory-stall and midfield collision-recovery detector (inspired by FRC 1678's `cmdWithCollisonAvoidance` and FRC 1690's collision recovery). This class monitors tactical path progress (`actualSpeed / expectedSpeed`) to trigger autonomous...

**Key constructors and methods:**

- `CollisionDetector()`
- `CollisionDetector( double speedRatioThreshold, double debounceSec, double minGoalDistanceMeters, double minExpectedSpeedMps)`
- `boolean update( double timestampSec, double actualSpeedMps, double expectedSpeedMps, double distanceToGoalMeters)`
- `void reset()`

## `DefenseInterceptor` (`class`)

Computes optimal legal defensive blocking and pin-retreat poses from opponent velocities, mirrored opponent scoring sites, restricted zones, and live score margins.

**Key constructors and methods:**

- `DefenseInterceptor(SeasonConfig season, RobotKinematicsSpec kinematics)`
- `DefenseInterceptor( SeasonConfig season, RobotKinematicsSpec kinematics, ScoutingPriorRegistry scoutingPriors)`
- `TacticalRecommendation evaluate( WorldSnapshot world, AllianceSide ourAlliance, MatchPeriod period, double matchTimeR...`

## `DynamicScoringState` (`class`)

Game-agnostic runtime manager for dynamic scoring availability, timed shift windows, and variable score multipliers / flat bonuses (e.g., 2026 REBUILT Active/Inactive HUB shifts, 2024 CRESCENDO Amplified Speaker bonuses, or Endgame multipliers). Completely...

**Key constructors and methods:**

- `void setKeyActive(String key, boolean active)`
- `void setKeyMultiplier(String key, double multiplier)`
- `void setKeyBonusPoints(String key, double flatBonusPoints)`
- `void setKeyTimeRemainingSec(String key, double secondsRemaining)`
- `EffectiveSiteScoring evaluateSite( SeasonConfig season, ScoringSiteSpec site, MatchPeriod period, double elapsedMatch...`
- `void reset()`

## `EncounterArbiter` (`class`)

20-50 Hz receding-horizon tactical arbiter deciding between `EncounterIntent#SCORE`, `EncounterIntent#GATHER`, `EncounterIntent#HOLD_STAGE`, and on-the-fly `PlayMode#DEFENSE`. Optimizes marginal Points-Per-Second (PPS) with linked bonus/RP...

**Key constructors and methods:**

- `EncounterArbiter(SeasonConfig season, RobotKinematicsSpec kinematics)`
- `EncounterArbiter( SeasonConfig season, RobotKinematicsSpec kinematics, ScoutingPriorRegistry scoutingPriors)`
- `TacticalRecommendation evaluate( WorldSnapshot world, MatchScoreLedger ledger, RobotInventoryState inventory, Allianc...`
- `TacticalRecommendation evaluate( WorldSnapshot world, MatchScoreLedger ledger, RobotInventoryState inventory, Allianc...`
- `void reset()`

## `EncounterIntent` (`enum`)

High-level tactical action recommended or executed by YAECE.

## `FieldPathfinder` (`class`)

Lightweight, zero-dependency 2D visibility-graph A* pathfinder over `StaticObstacleSpec` and active `ZoneRuleType#HARD_NO_ENTRY` polygons. Incorporates three elite FRC pathfinding safeguards: Multi-profile clearance padding...

**Key constructors and methods:**

- `FieldPathfinder(SeasonConfig season, double egoBumperRadiusMeters)`
- `long bumpObstacleEpoch()`
- `long getObstacleEpoch()`
- `int getCacheSize()`
- `PathResult findPath( Translation2d start, Translation2d goal, AllianceSide alliance, MatchPeriod period, double match...`
- `PathResult findPath( Translation2d start, Translation2d goal, AllianceSide alliance, MatchPeriod period, double match...`

## `HazardAutoTuck` (`class`)

Proactive velocity-dot hazard stow evaluator (inspired by FRC 1678's `updateIsNearingTrench` and FRC 2056's polygon zone hood protection). Returns `true` whenever the robot is within `stowDistanceMeters` of an active `ZoneRuleType#SOFT_AVOIDANCE` hazard...

**Key constructors and methods:**

- `boolean shouldAutoStow( Translation2d egoPosition, double egoVxMps, double egoVyMps, SeasonConfig season, AllianceSid...`

## `LaneClearanceChecker` (`class`)

Geometric clearance, restricted-zone clamping, and dynamic lane-congestion checker for both offensive scoring lanes and defensive blocking poses.

**Key constructors and methods:**

- `boolean isPointRestricted( Translation2d point, SeasonConfig season, AllianceSide alliance, MatchPeriod period, doubl...`
- `Translation2d clampOutsideRestrictedZones( Translation2d desired, Translation2d fallbackOutside, SeasonConfig season,...`
- `double evaluateLaneCongestionPenaltySec( Translation2d start, Translation2d goal, double arrivalTimeSec, WorldSnapsho...`

## `PolarAutoAlignController` (`class`)

Polar-coordinate close-in auto-alignment controller (distilled from FRC 6328's 2025/2026 `DriveToPose`, FRC 254's `AutoAlignToPoseCommand`, and FRC 4146's convergence timer). Drives scalar radial distance toward zero along the straight robot-to-goal vector...

**Key constructors and methods:**

- `PolarAutoAlignController()`
- `PolarAutoAlignController(Config config)`
- `void reset()`
- `ChassisVelocityCommand calculate( Pose2d currentPose, Pose2d targetPose, double timestampSec, double mechanismExtensi...`

## `QuadraticPickupPlanner` (`class`)

FRC 6328 `SalesmanSolver`-inspired zero-allocation 6-double quadratic pickup trajectory manager (`x(t) = x0 + x1*t + x2*t^2`, `y(t) = y0 + y1*t + y2*t^2`) with position and velocity freshness gating before swapping to a new asynchronous solution.

**Key constructors and methods:**

- `QuadraticPickupPlanner()`
- `QuadraticPickupPlanner(double posToleranceMeters, double velToleranceMps)`
- `boolean offer( QuadraticTrajectory candidate, Translation2d intakePos, Translation2d intakeVel)`
- `QuadraticTrajectory fitThroughTarget( long seqnum, Translation2d startPos, Translation2d startVel, Translation2d targ...`
- `QuadraticTrajectory getActive()`
- `void clear()`

## `RobotInventoryState` (`record`)

Immutable snapshot of game pieces currently held by our robot and mechanism readiness.

**Key constructors and methods:**

- `RobotInventoryState empty()`
- `RobotInventoryState holding(String pieceId)`
- `RobotInventoryState holding(String pieceId, int count)`
- `int totalHeld()`
- `int countOf(String pieceId)`
- `boolean hasAnyHeld()`
- `boolean canHoldAnother(SeasonConfig season, GamePieceSpec spec)`

## `RobotKinematicsSpec` (`record`)

Simplified chassis kinematics and mechanism cycle-time parameters used for travel-time races and points-per-second (PPS) calculations.

**Key constructors and methods:**

- `double estimateTravelTimeSec(double distanceMeters)`

## `ShootOnTheMoveSolver` (`class`)

Game-agnostic Shoot-on-the-Move (SOTM) iterative solver combining SE(2) phase-delay lookahead, rigid-body launcher-offset velocity kinematics, exponential aerodynamic drag compensation, analytical aiming angular-velocity feedforward, and geometric...

**Key constructors and methods:**

- `ShootOnTheMoveSolver(Config config, DoubleUnaryOperator tofLookupByDistanceMeters)`
- `ShootOnTheMoveSolver( Config config, DoubleUnaryOperator tofLookupByDistanceMeters, List<List<Translation2d>> exclusionZonesField)`
- `SotmSolution solve( Pose2d egoPoseField, double vxFieldMps, double vyFieldMps, double omegaRadPerSec, Translation3d t...`

## `ShotReadinessGate` (`class`)

Dual-gated shot and scoring readiness evaluator combining FRC 1678's `ShotVerifier`, FRC 2910's `isReadyToScore`, and FRC 3847's hysteresis volley gate (tighter entry tolerances, relaxed keep-feeding tolerances, settle hold timer, hard timeout, operator...

**Key constructors and methods:**

- `ShotReadinessGate()`
- `ShotReadinessGate(Config config)`
- `ShotReadinessGate(Config config, VolleyConfig volleyConfig)`
- `ShotReadinessGate( Config config, VolleyConfig volleyConfig, DynamicGateConfig dynamicConfig)`
- `void reset()`
- `void recordChassisAccelerationG(double accelDeltaG, double nowSec)`
- `boolean isInPostBumpHold(double nowSec)`
- `double distanceScaledHeadingToleranceDeg( double targetDistanceMeters, DynamicGateConfig cfg)`
- `ReadinessResult evaluate( Pose3d egoPose3d, Pose3d targetPose3d, double chassisSpeedMps, boolean mechanismReady, doub...`
- `ReadinessResult evaluateVolley( Pose3d egoPose3d, Pose3d targetPose3d, double chassisSpeedMps, boolean mechanismReady...`
- `ReadinessResult evaluateDynamic( Pose3d egoPose3d, Pose3d targetPose3d, double targetDistanceMeters, double chassisSp...`

## `TacticalRecommendation` (`record`)

Immutable decision emitted by `EncounterArbiter` on every evaluation cycle, usable both for driver advisory HUDs and automated Commands v3 execution.

**Key constructors and methods:**

- `TacticalRecommendation idle(Pose3d currentPose, String reason)`

## `YaeceDiagnostic` (`class`)

Startup validation and diagnostic report utility (mirroring `YacSimDiagnostic`) so teams catch misnamed `SeasonConfig` keys, unreferenced scoring intervals, or missing hooks at robot boot rather than during a match.

**Key constructors and methods:**

- `DiagnosticReport generateReport(SeasonConfig season, YaeceEngine engine)`
- `DiagnosticReport generateReport( SeasonConfig season, YaeceEngine engine, YaeceExecutionHooks hooks)`
- `DiagnosticReport printReport( SeasonConfig season, YaeceEngine engine, YaeceExecutionHooks hooks)`

## `YaeceEngine` (`class`)

Simplified, strictly sensor-agnostic top-level facade for Yet Another Encounter Control Engine. No specific cameras, LiDAR, or vision libraries are required - feed standardized `Pose3d` observations from any source, toggle Offense/Defense and Match...

**Key constructors and methods:**

- `Builder builder(SeasonConfig season)`
- `YaeceConsoleNtBridge enableNetworkTablesConsole()`
- `AdvantageScopeTelemetryBridge enableAdvantageScopeTelemetry(TelemetryVerbosity verbosity)`
- `Coprocessor6DoFNtBridge enableCoprocessorNtBridge()`
- `void setAlliance(AllianceSide alliance)`
- `void setPlayMode(PlayMode mode)`
- `void togglePlayMode()`
- `void setDefenseStrategyMode(DefenseStrategyMode mode)`
- `void setOptimizationObjective(OptimizationObjective objective)`
- `void toggleOptimizationObjective()`
- `void setDynamicKeyActive(String key, boolean active)`
- `void setDynamicKeyMultiplier(String key, double multiplier)`
- `void setDynamicKeyBonusPoints(String key, double flatBonusPoints)`
- `void setDynamicKeyTimeRemaining(String key, double secondsRemaining)`
- `DynamicScoringState getDynamicScoringState()`
- `void updateEgoPose(Pose3d egoPose3d, double timestampSec)`
- `void feedGamePieces(List<GamePieceObservation6DoF> observations)`
- `void feedRobots(List<RobotObservation> observations)`
