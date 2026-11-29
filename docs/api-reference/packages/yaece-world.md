# `yaece.world`

Public API types in `yaece.world` (17 types).

## `EgoPoseBuffer` (`class`)

Thread-safe, fixed-capacity ring buffer of timestamped ego `Pose3d` samples supporting latency-compensated pose lookup, windowed peak angular-rate queries (FRC 254), and pitch/roll bump-traversal odometry attenuation (FRC 6328 2026).

**Key constructors and methods:**

- `EgoPoseBuffer(int capacity)`
- `void addSample(Pose3d pose3d, double timestampSec)`
- `Optional<Pose3d> latestPose()`
- `Optional<Pose3d> sampleAt(double queryTimestampSec)`
- `double[] estimatePlanarVelocity()`
- `double maxAbsYawRateInWindow(double startSec, double endSec)`
- `void clear()`

## `FieldWorldModel` (`class`)

Sensor-agnostic 3D FRC field world model simultaneously tracking: Ego robot `Pose3d` (via 100 Hz-ready `EgoPoseBuffer`), Full 6-DoF game pieces (Hungarian GNN association + alpha-beta position/velocity filter + quaternion SLERP), Up to 5 other robots...

**Key constructors and methods:**

- `FieldWorldModel(SeasonConfig season, double egoBumperRadiusMeters)`
- `void updateEgoPose(Pose3d egoPose3d, double timestampSec)`
- `void addGamePieceObservations(List<GamePieceObservation6DoF> observations)`
- `void addRobotObservations(List<RobotObservation> observations)`
- `void recordCameraFrame( CameraFovSpec camera, List<GamePieceObservation6DoF> observations, double timestampSec)`
- `void recordEmptyCameraObservation(CameraFovSpec camera, double timestampSec)`
- `WorldSnapshot step(double nowSec)`
- `WorldSnapshot getSnapshot()`
- `void reset()`

## `HardwareStampedParams` (`class`)

Spectrum 3847-inspired hardware-stamped chassis configuration guard. Verifies that measured CANcoder magnet offsets match the stamped chassis parameter file within `0.001 rot` so swapping a SystemCore across robots fails fast instead of driving crooked.

**Key constructors and methods:**

- `HardwareStampedParams( String chassisId, Map<String, Double> expectedMagnetOffsetsRot, double toleranceRot)`
- `String getChassisId()`
- `ValidationResult validate(Map<String, Double> liveMagnetOffsetsRot)`

## `HungarianMatcher` (`class`)

Exact O(n^3) Kuhn-Munkres (Hungarian) linear assignment solver for zero-swap multi-target data association between existing tracks and incoming sensor observations.

**Key constructors and methods:**

- `int[] solve(double[][] cost, double maxAllowedCost)`

## `JpdaTrackAssociator` (`class`)

Lightweight zero-dependency Joint Probabilistic Data Association (JPDA) weight calculator for dense crossing game-piece piles and defending robots. Computes Mahalanobis-gated Gaussian likelihoods and normalized marginal association weights...

**Key constructors and methods:**

- `JpdaTrackAssociator(double sigmaMeters, double gateSigma, double clutterDensity)`
- `AssociationWeights associate(List<Translation2d> tracks, List<Translation2d> detections)`

## `OpponentPinState` (`record`)

Immutable per-opponent pin guard status exposed in `WorldSnapshot`.

## `PinGuardTracker` (`class`)

Enforces FRC evergreen pinning rules (3.0 s max pin, 2.2 s proactive backoff trigger, 1.83 m / 6 ft separation pause, and 3.2 s cooldown hold reset) per tracked opponent. If ego re-enters inside 1.83 m before the cooldown completes, the pin count resumes...

**Key constructors and methods:**

- `PinGuardTracker(PinRuleSpec rules, double egoBumperRadiusMeters)`
- `Map<Integer, OpponentPinState> update( Translation2d egoPosition, List<TrackedRobot> trackedRobots, double dtSec)`
- `void reset()`

## `PinStatus` (`enum`)

Per-opponent FRC pinning state tracked by `PinGuardTracker`.

## `PitActuationSelfTest` (`class`)

FRC 135-inspired Test-mode pit actuation self-test and battery internal-resistance load-pulse checker. Validates motor polarity vs. encoder delta sign, minimum mechanism travel, peak current draw, and battery internal resistance `R_int = (V_rest - V_load)...

**Key constructors and methods:**

- `Report evaluate( List<MechanismSample> mechanismSamples, BatteryLoadPulse batteryPulse)`

## `PreMatchSelfTest` (`class`)

Spectrum 3847-inspired non-actuating disabled pre-match GO/NO-GO self-test suite. Evaluates hardware-stamped CANcoder offsets, coprocessor link health, shadow camera disagreement, battery voltage thresholds (11.8 V FAIL / 12.3 V WARN), autonomous...

**Key constructors and methods:**

- `PreMatchSelfTest( HardwareStampedParams hardwareParams, CoprocessorLinkWatchdog linkWatchdog, ShadowPoseComparator shadowComparator)`
- `Report evaluate(Inputs inputs)`

## `QuaternionSlerp` (`class`)

Pure-Java shortest-path quaternion SLERP utility for 6-DoF orientation smoothing.

**Key constructors and methods:**

- `Rotation3d slerp(Rotation3d a, Rotation3d b, double alpha)`
- `double angularDistanceRad(Rotation3d a, Rotation3d b)`

## `RobotHealthState` (`record`)

Optional real-time chassis and power health inputs fed into `FieldWorldModel` and `yaece.tactics.YaeceEngine` from drivetrain odometry, IMU skid/tilt detectors, or battery brownout monitors.

## `ShadowPoseComparator` (`class`)

Spectrum 3847-inspired parallel shadow-track pose comparator flagging camera disagreement against the primary fused pose (`> 6 deg` WARN, `> 15 deg` FAIL).

**Key constructors and methods:**

- `ShadowPoseComparator()`
- `ShadowPoseComparator( double warnHeadingDeg, double failHeadingDeg, double failTranslationMeters)`
- `SourceHealth compare(String sourceName, Pose2d shadowPose, Pose2d fusedPose)`
- `Map<String, SourceHealth> getLatestHealth()`

## `SlotOccupancyGrid` (`class`)

OctoMap-inspired clamped log-odds occupancy table for live scored-element slot tracking. With default parameters (`p_hit = 0.70` → `+0.847`, `p_miss = 0.40` → `-0.405`, clamped to probabilities `[0.12, 0.97]`), a saturated occupied slot flips back to free...

**Key constructors and methods:**

- `SlotOccupancyGrid()`
- `SlotOccupancyGrid( double pHit, double pMiss, double pMin, double pMax, double occupiedThreshold, double freeThreshold)`
- `double recordHit(String slotId, double timestampSec)`
- `double recordMiss(String slotId, double timestampSec)`
- `double getProbability(String slotId)`
- `boolean isOccupied(String slotId)`
- `boolean isFree(String slotId)`
- `double getLastUpdateSec(String slotId)`
- `Set<String> getOccupiedSlotIds()`
- `void clear()`
- `double probToLogOdds(double p)`
- `double logOddsToProb(double l)`

## `TrackedGamePiece` (`record`)

Immutable snapshot of a tracked 6-DoF game piece on the field.

**Key constructors and methods:**

- `Translation3d predictPositionAt(double dtSec)`

## `TrackedRobot` (`record`)

Immutable snapshot of a tracked non-ego robot (ally, opponent, or unclassified obstacle) with 2-mode IMM motion estimates and occlusion-aware uncertainty.

**Key constructors and methods:**

- `double speedMps()`
- `Translation2d predictPositionAt(double dtSec)`
- `double predictUncertaintyRadiusAt(double dtSec)`

## `WorldSnapshot` (`record`)

Immutable, thread-safe snapshot of the entire 3D FRC field world model at a single timestamp.

**Key constructors and methods:**

- `List<TrackedRobot> opponents()`
- `List<TrackedRobot> allies()`
- `boolean anyPinBackoffRequired()`
