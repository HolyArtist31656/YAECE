# SeasonConfig Schema, Field Variants & CompositeZone Set Algebra

Every FRC game changes field dimensions, scoring sites, restricted zones, and pin rules. YAECE isolates all season-specific rules inside `yaece.season.*` so the tactical engine (`EncounterArbiter`, `FieldWorldModel`, `MatchScoreLedger`) stays reusable year after year.

## Key `yaece.season` building blocks

- **`SeasonConfig` & `SeasonConfigException`:** Top-level JSON-loadable season definition validated at boot by `YaeceDiagnostic` (throws `SeasonConfigException` on missing keys or invalid bounds).
- **`FieldType` & `FieldMirrorMode`:** Explicitly distinguishes `WELDED` vs. `ANDYMARK` field tolerances and `ROTATIONAL_180` vs. `MIRROR_X` alliance symmetry.
- **`ScoringSiteSpec`, `ScoringObjectiveSpec`, `ObjectiveRewardType`, `ObjectiveAggregationMode`, `MatchPeriod`:** Define point values, dynamic shift multipliers, and optional `shootOnTheMoveCapable` / `maxScoringRangeMeters` bounds per scoring site.
- **`GamePieceSpec` & `GamePieceSymmetry`:** Describe game-piece geometry, intake height, and symmetry so `FieldWorldModel` and `PieceDetectionFilter` track multiple piece types cleanly.
- **`RestrictedZoneSpec`, `ZoneRuleType`, `DefenseZoneSpec`, `DefenseConfigSpec`, `PinRuleSpec`:** Model `HARD_NO_ENTRY` keep-outs, overhead trench auto-tuck hazards, defender choke zones, and the 3-second anti-pinning rule (`OpponentPinState`, `PinStatus`, `LaneClearanceChecker`).
- **`CompositeZone`:** Combines polygons using 4-operator set algebra (`UNION`, `INTERSECTION`, `DIFFERENCE`, `COMPLEMENT`) so complex scoring or hood-stow regions stay declarative instead of nested `if/else` coordinate checks.
- **`ObservationFrame` & `RobotAffiliation`:** Standardize field-relative vs. robot-relative perception frames (`yaece.perception`) and `ALLY` vs. `OPPONENT` roles.

See `docs/SEASON_SCHEMA.md` and the [`yaece.season` API Reference](../../api-reference/packages/yaece-season.md) for the exact JSON fields and Java record signatures.
