# `yaece.season`

Public API types in `yaece.season` (22 types).

## `AllianceSide` (`enum`)

Alliance side on an FRC playing field.

**Key constructors and methods:**

- `AllianceSide opposite()`

## `CompositeZone` (`class`)

Set-theoretic 2D field zone supporting boolean composition (`union`, `intersect`, `subtract`, `complement`) over polygon regions without external geometry libraries.

**Key constructors and methods:**

- `CompositeZone ofPolygon(List<Translation2d> polygon)`
- `CompositeZone ofRect(double minX, double minY, double maxX, double maxY)`
- `boolean contains(Translation2d point)`
- `CompositeZone union(CompositeZone other)`
- `CompositeZone intersect(CompositeZone other)`
- `CompositeZone subtract(CompositeZone other)`
- `CompositeZone complement()`

## `DefenseConfigSpec` (`record`)

Season-level defaults for defensive strategy selection and score-adaptive switching.

## `DefenseStrategyMode` (`enum`)

Defensive targeting strategy selectable by the driver or automated by YAECE.

## `DefenseZoneSpec` (`record`)

Named defensive patrol/blocking corridor (canonical Blue-origin coordinates).

**Key constructors and methods:**

- `Pose2d anchorPoseFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode mode)`

## `FieldMirrorMode` (`enum`)

Defines how canonical Blue-alliance field coordinates map onto Red-alliance coordinates.

## `FieldMirroring` (`class`)

Pure mathematical utility for mirroring canonical Blue-origin WPILib geometry to Red.

**Key constructors and methods:**

- `Translation2d mirror( Translation2d blue, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, F...`
- `Translation3d mirror( Translation3d blue, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, F...`
- `Rotation2d mirror(Rotation2d blue, AllianceSide alliance, FieldMirrorMode mode)`
- `Rotation3d mirror(Rotation3d blue, AllianceSide alliance, FieldMirrorMode mode)`
- `Pose2d mirror( Pose2d blue, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode...`
- `Pose3d mirror( Pose3d blue, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode...`
- `List<Translation2d> mirrorPolygon( List<Translation2d> blueVertices, AllianceSide alliance, double fieldLengthMeters,...`
- `boolean polygonContainsPoint(List<Translation2d> polygon, Translation2d point)`

## `FieldType` (`enum`)

Official FRC field perimeter manufacturing variant, capturing the dimensional delta between welded (chassis-perimeter) and AndyMark competition fields.

**Key constructors and methods:**

- `double nominalLengthMeters()`
- `double nominalWidthMeters()`

## `GamePieceSpec` (`record`)

Immutable physical, perception, and inventory specification for one FRC game-piece type.

**Key constructors and methods:**

- `double boundingRadiusXyMeters()`

## `GamePieceSymmetry` (`enum`)

Rotational symmetry class of an FRC game piece.

## `MatchPeriod` (`enum`)

Match period used for period-dependent scoring values and restricted-zone activation.

## `ObjectiveAggregationMode` (`enum`)

How scored pieces accumulate toward a `ScoringObjectiveSpec#targetCount()`.

## `ObjectiveRewardType` (`enum`)

Type of reward unlocked by completing a `ScoringObjectiveSpec`.

## `PinRuleSpec` (`record`)

Season-configurable FRC pinning rule parameters. Defaults match current evergreen FRC rules (G425 / G418): 3.0 s maximum pin duration, 2.2 s proactive backoff trigger, 6 ft (~1.83 m) separation threshold, and 3.2 s cooldown hold to ensure a clean referee...

## `RestrictedZoneSpec` (`record`)

Immutable restricted or protected field zone (canonical Blue-origin polygon) with optional match period and endgame time-window activation.

**Key constructors and methods:**

- `boolean isActive(MatchPeriod period, double matchTimeRemainingSec)`
- `List<Translation2d> verticesFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirro...`
- `boolean containsPoint( Translation2d point, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters,...`

## `ScoringIntervalSpec` (`record`)

Optional, game-agnostic clock-based scoring interval defined in a season JSON file (e.g., Endgame double-point windows, timed bonus periods, or fixed shift schedules). Seasons without fixed timed multipliers simply omit `scoringIntervals` from their JSON.

**Key constructors and methods:**

- `boolean isActiveAt(double elapsedMatchSec)`
- `boolean matchesSite(ScoringSiteSpec site)`

## `ScoringObjectiveSpec` (`record`)

Immutable threshold or linked scoring objective (bonus match points or Ranking Point) defined in a season JSON file.

**Key constructors and methods:**

- `boolean matches(ScoringSiteSpec site, String pieceId)`

## `ScoringSiteSpec` (`record`)

Immutable definition of a field scoring target (Blue-origin canonical frame) with separate Auto and Teleop point values and objective tags.

**Key constructors and methods:**

- `double pointsFor(MatchPeriod period)`
- `boolean acceptsPiece(String pieceId)`
- `boolean hasTag(String tag)`
- `boolean isUnlimitedCapacity()`
- `Pose3d poseFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode mode)`
- `Pose3d approachPoseFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode mode)`
- `Pose2d stagingPoseFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode mode)`

## `SeasonConfig` (`class`)

Immutable, validated root configuration for an FRC season in YAECE. Externalizes field dimensions, alliance symmetry, game-piece 3D geometry and inventory caps, Auto/Teleop scoring site point values, linked bonus/RP objectives, FRC pin rules, restricted...

**Key constructors and methods:**

- `SeasonConfig( int schemaVersion, String seasonName, double fieldLengthMeters, double fieldWidthMeters, FieldMirrorMode mirrorMode, int maxTotalHeldGamePieces, double matchDurationSeconds, List<GamePieceSpec> gamePieces, List<ScoringSiteSpec> scoringSites, List<StaticObstacleSpec> staticObstacles, PinRuleSpec pinRules, List<RestrictedZoneSpec> restrictedZones, List<ScoringObjectiveSpec> scoringObjectives, DefenseConfigSpec defenseDefaults, List<ScoringIntervalSpec> scoringIntervals)`
- `SeasonConfig fromJsonString(String json)`
- `SeasonConfig fromFile(Path path)`
- `SeasonConfig fromClasspathResource(String resourcePath)`
- `int schemaVersion()`
- `String seasonName()`
- `double fieldLengthMeters()`
- `double fieldWidthMeters()`
- `FieldMirrorMode mirrorMode()`
- `int maxTotalHeldGamePieces()`
- `double matchDurationSeconds()`
- `List<GamePieceSpec> gamePieces()`
- `List<ScoringSiteSpec> scoringSites()`
- `List<StaticObstacleSpec> staticObstacles()`
- `PinRuleSpec pinRules()`
- `List<RestrictedZoneSpec> restrictedZones()`
- `List<ScoringObjectiveSpec> scoringObjectives()`
- `DefenseConfigSpec defenseDefaults()`

## `SeasonConfigException` (`class`)

Exception thrown when a YAECE season JSON file fails to load or fails semantic validation.

**Key constructors and methods:**

- `SeasonConfigException(String message)`
- `SeasonConfigException(String message, Throwable cause)`
- `SeasonConfigException(List<String> violations)`
- `List<String> getViolations()`

## `StaticObstacleSpec` (`record`)

Immutable 2D polygonal field obstacle extruded vertically to `heightMeters`.

**Key constructors and methods:**

- `List<Translation2d> verticesFor( AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters, FieldMirro...`
- `boolean containsPoint( Translation2d point, AllianceSide alliance, double fieldLengthMeters, double fieldWidthMeters,...`

## `ZoneRuleType` (`enum`)

Enforcement semantics for a field restricted or protected zone.
