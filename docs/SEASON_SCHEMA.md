# YAECE Season Import JSON Schema (v1)

YAECE is completely game-agnostic. Each FRC season is described by one UTF-8 JSON file loaded via `SeasonConfig.fromFile(Path)` or `SeasonConfig.fromClasspathResource(String)`. All tactical blocks (`pinRules`, `restrictedZones`, `scoringObjectives`, `defenseDefaults`, `fieldType`, `compositeZones`, `ballisticTables`) are optional and default to modern FRC standards.

## Top-Level Fields

* **`schemaVersion`** - Type: `int`; Required: Yes; Description: Must be `1`.
* **`seasonName`** - Type: `string`; Required: Yes; Description: Season identifier (e.g., `"FRC_2027"`).
* **`fieldType`** - Type: `string`; Required: No; Description: Optional (`v2027.5.0-alpha1`): `"WELDED"` or `"ANDYMARK"` perimeter variant (`yaece.season.FieldType`).
* **`fieldLengthMeters` / `fieldWidthMeters`** - Type: `double`; Required: Yes; Description: Full field dimensions in meters (`> 0`).
* **`mirrorMode`** - Type: `string`; Required: Yes; Description: `"ROTATIONAL_180"`, `"REFLECTION_X"`, or `"NONE"`.
* **`maxTotalHeldGamePieces`** - Type: `int`; Required: Yes; Description: Max total game pieces held simultaneously (`>= 1`).
* **`matchDurationSeconds`** - Type: `double`; Required: No; Description: Total match duration in seconds (default `150.0`; `160.0` for 2026 REBUILT).
* **`gamePieces`** - Type: `array`; Required: Yes; Description: Non-empty game-piece 3D specs & per-piece capacity limits.
* **`scoringSites`** - Type: `array`; Required: No; Description: Standard Blue scoring sites with `autoPoints`/`teleopPoints` (or legacy `points`), `tags`, `stagingHoldPose2d`, and optional SOTM fields (`shootOnTheMoveCapable`, `maxScoringRangeMeters`).
* **`staticObstacles`** - Type: `array`; Required: No; Description: 2D polygonal field structures (`blocksVision`, `blocksChassis`) consumed by `FieldPathfinder`.
* **`pinRules`** - Type: `object`; Required: No; Description: FRC pinning thresholds (`maxPinSeconds: 3.0`, `backoffTriggerSeconds: 2.2`, `separationDistanceMeters: 1.83`, `cooldownHoldSeconds: 3.2`).
* **`restrictedZones`** - Type: `array`; Required: No; Description: `HARD_NO_ENTRY`, `NO_OPPONENT_CONTACT`, or `SOFT_AVOIDANCE` polygons with optional `activeInAuto`, `activeInTeleop`, and `activeWhenMatchTimeRemainingSecLessOrEqual`.
* **`compositeZones`** - Type: `array`; Required: No; Description: Optional (`v2027.5.0-alpha1`): Set-theoretic `CompositeZone` definitions (`UNION`, `INTERSECTION`, `DIFFERENCE`, `COMPLEMENT`).
* **`ballisticTables`** - Type: `object`; Required: No; Description: Optional (`v2027.5.0-alpha1`): Distance-indexed `BallisticTable` (`BallisticShotParams`: flywheel RPS, hood angle, TOF, heading tolerance) per scoring site.
* **`scoringObjectives`** - Type: `array`; Required: No; Description: Linked `BONUS_MATCH_POINTS` or `RANKING_POINT` thresholds (`TOTAL_COUNT`, `PER_SITE_MINIMUM`, or `SAME_SITE_STREAK`).
* **`defenseDefaults`** - Type: `object`; Required: No; Description: `defaultPreferredMode` (`HIGHEST_THREAT` or `ZONE_DEFENSE`), lead/trail score margins for `AUTO_ADAPTIVE`, and named `defenseZones`.
