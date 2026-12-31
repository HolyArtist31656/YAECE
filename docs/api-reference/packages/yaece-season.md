---
description: "Load one season's field, game pieces, scoring and rules from a JSON file."
icon: calendar
---

# yaece.season

These types describe one FRC game: the field, the pieces, the scoring and the rules. To learn the ideas, read [Season files and field areas](../../documentation/understanding/season-config-and-composite-zones.md).

* [`SeasonConfig`](#seasonconfig): The whole season, loaded and checked.
* [`SeasonConfigException`](#seasonconfigexception): Thrown when a season is bad.
* [`GamePieceSpec`](#gamepiecespec): One kind of game piece.
* [`GamePieceSymmetry`](#gamepiecesymmetry): The shape class of a piece.
* [`ScoringSiteSpec`](#scoringsitespec): One place to score.
* [`ScoringObjectiveSpec`](#scoringobjectivespec): A bonus or Ranking Point goal.
* [`ObjectiveRewardType`](#objectiverewardtype): What a goal pays.
* [`ObjectiveAggregationMode`](#objectiveaggregationmode): How a goal counts pieces.
* [`ScoringIntervalSpec`](#scoringintervalspec): A timed scoring window.
* [`MatchPeriod`](#matchperiod): Auto or teleop.
* [`StaticObstacleSpec`](#staticobstaclespec): A fixed field structure.
* [`RestrictedZoneSpec`](#restrictedzonespec): A keep-out or protected area.
* [`ZoneRuleType`](#zoneruletype): How strict a zone is.
* [`PinRuleSpec`](#pinrulespec): Pinning rule timings.
* [`DefenseConfigSpec`](#defenseconfigspec): Defense defaults.
* [`DefenseZoneSpec`](#defensezonespec): An area to guard.
* [`DefenseStrategyMode`](#defensestrategymode): The defense styles.
* [`AllianceSide`](#allianceside): Blue or red.
* [`FieldFrame`](#fieldframe): Where x and y start in a season file.
* [`FieldMirrorMode`](#fieldmirrormode): How blue maps to red.
* [`FieldMirroring`](#fieldmirroring): The mirroring math.
* [`FieldType`](#fieldtype): Welded or AndyMark field size.
* [`CompositeZone`](#compositezone): Areas you can combine.

## SeasonConfig

A checked, read-only description of one season. Write all field coordinates for the **blue** alliance. YAECE mirrors them for red.

Positions in a loaded `SeasonConfig` start at the **center** of the field, as in WPILib 2027.1. +X points toward the Blue wall, so the blue half has x above 0.

```java
package first.robot;

import yaece.season.SeasonConfig;

public final class Season {
  public static final SeasonConfig CONFIG =
      SeasonConfig.fromClasspathResource("/yaece/seasons/season_2026_rebuilt.json");
}
```

### Load a season

* **`fromJsonString(json)`**: Reads JSON text.
* **`fromFile(path)`**: Reads a UTF-8 file.
* **`fromClasspathResource(resourcePath)`**: Reads a file packed inside a JAR. Start the path with `/`.
* **`new SeasonConfig(schemaVersion, seasonName, fieldLengthMeters, fieldWidthMeters, mirrorMode, maxTotalHeldGamePieces, matchDurationSeconds, gamePieces, scoringSites, staticObstacles, pinRules, restrictedZones, scoringObjectives, defenseDefaults, scoringIntervals)`**: Builds one in Java. A `null` list becomes empty. `null` rules become the defaults. Positions must start at the field center. Nothing is converted here.

Bad input throws `SeasonConfigException`. A missing file or resource does too. A `null` path throws `NullPointerException`.

### JSON top level

Keys are case-sensitive. Unknown keys are ignored without a warning, so check your spelling. A key set to `null` counts as missing.

**Required**

* `schemaVersion`: Must be `1`.
* `seasonName`: Text that is not blank.
* `fieldLengthMeters`, `fieldWidthMeters`: Field size, above 0.
* `mirrorMode`: `ROTATIONAL_180`, `REFLECTION_X` or `NONE`.
* `maxTotalHeldGamePieces`: Whole number, at least 1.
* `gamePieces`: At least one piece.

**Optional**

* `fieldFrame`: `CENTER` or `LEGACY_BLUE_CORNER` (default). See [`FieldFrame`](#fieldframe).
* `matchDurationSeconds`: Default `150.0`.
* `scoringSites`, `staticObstacles`, `restrictedZones`, `scoringObjectives`, `scoringIntervals`: Lists, empty by default.
* `pinRules`, `defenseDefaults`: Objects with defaults.

### JSON game piece

* Required: `id`, `visionClassId`, `restHeightMeters`, `symmetry`, `maxHeldSimultaneously`.
* Required: `dimensionsMeters` as `[length, width, height]`.
* `requireOrientationForIntake`: Default `false`.
* `maxIntakeYawErrorDeg`: Default `180.0` deg.
* `maxIntakeTiltErrorDeg`: Default `45.0` deg.

### JSON scoring site

Angles in these arrays are in **radians**.

* Required: `id`.
* Required: `pose3d` as `[x, y, z, roll, pitch, yaw]`.
* Required: `approachOffsetMeters`, also six numbers. It is measured from the site's own position and heading.
* Required: `acceptedPieces`, a list of piece ids that is not empty.
* Required: `stagingHoldPose2d` as `[x, y, heading]`. This is where to wait.
* Points: give `autoPoints` and `teleopPoints`. A `points` value fills in a missing one. Do not set either to `null`.
* `siteCapacity`: Default `-1`, which means no limit.
* `tags`: Text labels, empty by default.
* `dynamicAvailabilityKey`: Default `""`. A name your code uses to switch the site on or off.

### JSON obstacles, zones and pin rules

A `polygon2d` is a list of `[x, y]` pairs in meters. It needs at least three.

**Each obstacle**

* Required: `id`, `polygon2d`.
* `heightMeters`: Default `2.0`.
* `blocksVision`, `blocksChassis`: Default `true`.

**Each restricted zone**

* Required: `id`, `ruleType`, `polygon2d`.
* `activeInAuto`, `activeInTeleop`: Default `true`.
* `activeWhenMatchTimeRemainingSecLessOrEqual`: Default `-1.0`, which means no time limit.
* `safetyBufferMeters`: Default `0.45`.

**`pinRules`**

* `maxPinSeconds` (`3.0`), `backoffTriggerSeconds` (`2.2`).
* `separationDistanceMeters` (`1.83`), `cooldownHoldSeconds` (`3.2`).

If you lower `maxPinSeconds` to 2.2 or less, lower `backoffTriggerSeconds` too.

### JSON objectives, intervals and defense

**Each scoring objective**

* Required: `id`, `rewardType`, `rewardValue`, `aggregationMode`, `targetCount`.
* `matchingSiteIds`, `matchingSiteTags`, `matchingPieceIds`: Empty by default.

**Each scoring interval**

* Required: `id`, `startElapsedSec`, `endElapsedSec`.
* `matchingSiteIds`, `matchingSiteTags`: Empty by default.
* `active` (`true`), `pointMultiplier` (`1.0`), `flatBonusPoints` (`0.0`).

**`defenseDefaults`**

* `defaultPreferredMode`: `HIGHEST_THREAT` (default) or `ZONE_DEFENSE`.
* `zoneDefenseLeadMarginPoints`: Default `12.0`.
* `highestThreatTrailMarginPoints`: Default `6.0`.
* `defenseZones`: Each needs `id`, `polygon2d` and `anchorPose2d` as `[x, y, heading]` in radians. `priorityWeight` defaults to `1.0`.

### Checks after loading

All problems found by these checks are reported together.

* Ids must be unique for pieces, sites, obstacles, restricted zones and objectives.
* `visionClassId` values must be unique.
* No piece may allow more held than `maxTotalHeldGamePieces`.
* Sites and objectives may only name pieces that exist. Objectives may only name sites that exist.
* A site may be up to 0.5 m outside the field. Its staging spot must be inside.

Defense zone ids and interval ids are **not** checked for duplicates. Site ids and tags inside intervals are not checked either.

### Ask it questions

* **`findGamePiece(id)`**, **`findScoringSite(id)`**, **`findStaticObstacle(id)`**, **`findRestrictedZone(id)`**, **`findScoringObjective(id)`**: Return an `Optional`, empty when not found.
* **`findGamePieceByVisionClass(visionClassId)`**: Finds the piece your camera class number means.
* **`scoringSitesForPiece(pieceId)`**: All sites that accept the piece.
* **`nominalTeleopPointsForPiece(pieceId)`**: Average teleop points over those sites, or 0.
* **`isWithinFieldBounds(point, marginMeters)`**: `true` if the point is on the field, plus a margin.

### Get red or blue positions

* **`resolveSitePose(site, alliance)`**: The scoring target.
* **`resolveSiteApproachPose(site, alliance)`**: The target plus its approach offset.
* **`resolveSiteStagingPose(site, alliance)`**: The waiting spot.
* **`resolvedObstaclePolygon(obs, alliance)`**: Mirrored corners of an obstacle.
* **`resolvedZonePolygon(zone, alliance)`**: Mirrored corners of a restricted zone.
* **`resolvedDefenseZonePolygon(dz, alliance)`**: Mirrored corners of a defense zone.

The three polygon methods use saved copies, looked up by id.

**Getters:** `schemaVersion()`, `seasonName()`, `fieldLengthMeters()`, `fieldWidthMeters()`, `mirrorMode()`, `maxTotalHeldGamePieces()`, `matchDurationSeconds()`, `gamePieces()`, `scoringSites()`, `staticObstacles()`, `pinRules()`, `restrictedZones()`, `scoringObjectives()`, `defenseDefaults()`, `scoringIntervals()`.

**Constant:** `SUPPORTED_SCHEMA_VERSION` is `1`.

## SeasonConfigException

A `RuntimeException` for a season that cannot load.

* **`new SeasonConfigException(message)`**: One problem.
* **`new SeasonConfigException(message, cause)`**: One problem with the original error.
* **`new SeasonConfigException(violations)`**: A list of problems, joined into one message.
* **`getViolations()`**: The list of problems.

## GamePieceSpec

A record for one kind of piece. Bad values throw `IllegalArgumentException`.

* **`id`** (`String`): Name, not blank.
* **`visionClassId`** (`int`): The camera's class number, 0 or more.
* **`lengthMeters`**, **`widthMeters`**, **`heightMeters`** (`double`): Size, above 0.
* **`restHeightMeters`** (`double`): Resting height above the floor, 0 or more.
* **`symmetry`** (`GamePieceSymmetry`): Shape class.
* **`maxHeldSimultaneously`** (`int`): How many your robot may hold, at least 1.
* **`requireOrientationForIntake`** (`boolean`): Whether the angle matters for pickup.
* **`maxIntakeYawErrorDeg`** (`double`): Allowed turn error, 0 to 180 deg.
* **`maxIntakeTiltErrorDeg`** (`double`): Allowed tilt error, 0 to 180 deg.
* **`boundingRadiusXyMeters()`**: Half the diagonal of length by width.

## GamePieceSymmetry

* `SPHERICAL`: A ball.
* `AXIAL_CYLINDER`: A tube or cylinder.
* `PLANAR_RING`: A flat ring.
* `ASYMMETRIC_6DOF`: No symmetry, so its full 3D angle matters.

## ScoringSiteSpec

A record for one scoring target, in blue coordinates.

* **`id`** (`String`): Name.
* **`bluePose3d`** (`Pose3d`): Target position and angle.
* **`approachOffset`** (`Transform3d`): Step from the target to the approach pose.
* **`acceptedPieceIds`** (`Set<String>`): Pieces it takes, not empty.
* **`autoPoints`**, **`teleopPoints`** (`double`): Points per piece, 0 or more.
* **`siteCapacity`** (`int`): At least 1, or `-1` for no limit.
* **`stagingHoldPose2d`** (`Pose2d`): Waiting spot.
* **`tags`** (`Set<String>`): Labels.
* **`dynamicAvailabilityKey`** (`String`): Switch name, `""` if none.

### Methods

* **`pointsFor(period)`**: Auto or teleop points.
* **`acceptsPiece(pieceId)`**, **`hasTag(tag)`**: Return `false` for `null`.
* **`isUnlimitedCapacity()`**: `true` when capacity is `-1`.
* **`poseFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored target.
* **`approachPoseFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored approach pose.
* **`stagingPoseFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored waiting spot.

## ScoringObjectiveSpec

A goal such as "score 18 pieces to earn a Ranking Point".

* **`id`** (`String`): Name.
* **`rewardType`** (`ObjectiveRewardType`): Points or a Ranking Point.
* **`rewardValue`** (`double`): Size of the reward, above 0.
* **`aggregationMode`** (`ObjectiveAggregationMode`): How to count.
* **`targetCount`** (`int`): Count needed, at least 1.
* **`matchingSiteIds`**, **`matchingSiteTags`**, **`matchingPieceIds`** (`Set<String>`): Filters.
* **`matches(site, pieceId)`**: `true` if this score counts. The piece must pass its filter. The site needs a matching id **or** tag. An empty filter allows all.

## ObjectiveRewardType

* `BONUS_MATCH_POINTS`: Extra match points.
* `RANKING_POINT`: A tournament Ranking Point.

## ObjectiveAggregationMode

* `TOTAL_COUNT`: All matching pieces added up.
* `PER_SITE_MINIMUM`: The number of different sites with at least one piece.
* `SAME_SITE_STREAK`: The most matching pieces at any one site. It does not need to be in a row.

## ScoringIntervalSpec

A time window that changes scoring. Times are seconds since the match started.

* **`id`** (`String`): Name.
* **`startElapsedSec`** (`double`): Start, included, 0 or more.
* **`endElapsedSec`** (`double`): End, not included, after the start.
* **`matchingSiteIds`**, **`matchingSiteTags`** (`Set<String>`): Sites affected. Both empty means all.
* **`active`** (`boolean`): `false` closes the sites.
* **`pointMultiplier`** (`double`): Multiplies points, 0 or more.
* **`flatBonusPoints`** (`double`): Added per piece. It may be negative.
* **`isActiveAt(elapsedMatchSec)`**: `true` inside the window.
* **`matchesSite(site)`**: `true` if the window affects this site.

## MatchPeriod

* `AUTO`: Autonomous.
* `TELEOP`: Teleop, including endgame.

## StaticObstacleSpec

A fixed polygon on the floor, with a height.

* **`id`** (`String`): Name.
* **`blueVertices`** (`List<Translation2d>`): At least three corners.
* **`heightMeters`** (`double`): Height, above 0.
* **`blocksVision`**, **`blocksChassis`** (`boolean`): What it gets in the way of.
* **`verticesFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored corners.
* **`containsPoint(point, alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Point-inside test.

## RestrictedZoneSpec

A field area with a rule.

* **`id`** (`String`): Name.
* **`ruleType`** (`ZoneRuleType`): The rule.
* **`blueVertices`** (`List<Translation2d>`): At least three corners.
* **`activeInAuto`**, **`activeInTeleop`** (`boolean`): When it applies.
* **`activeWhenMatchTimeRemainingSecLessOrEqual`** (`double`): Seconds left when it turns on. 0 or less means always.
* **`safetyBufferMeters`** (`double`): Extra clearance, 0 or more.
* **`isActive(period, matchTimeRemainingSec)`**: Checks the period and the time left.
* **`verticesFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored corners.
* **`containsPoint(point, alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Point-inside test. It does **not** add the buffer.

## ZoneRuleType

* `HARD_NO_ENTRY`: Your bumpers may never enter.
* `NO_OPPONENT_CONTACT`: Do not touch an opponent who is in the zone.
* `SOFT_AVOIDANCE`: Legal to cross. The pathfinder and lane checker do not block it.

## PinRuleSpec

Timings used to stop before a pinning foul. Values must be above 0.

* **`maxPinSeconds`** (`double`, default `3.0`): Longest allowed pin.
* **`backoffTriggerSeconds`** (`double`, default `2.2`): When to back off. It must be under the maximum.
* **`separationDistanceMeters`** (`double`, default `1.83`): How far to get away.
* **`cooldownHoldSeconds`** (`double`, default `3.2`): How long to stay away.
* **`FRC_DEFAULT`**: These four defaults. Check them against this year's game manual.

## DefenseConfigSpec

* **`defaultPreferredMode`** (`DefenseStrategyMode`, default `HIGHEST_THREAT`): Fallback style. `AUTO_ADAPTIVE` throws.
* **`zoneDefenseLeadMarginPoints`** (`double`, default `12.0`): Lead that switches to zone defense.
* **`highestThreatTrailMarginPoints`** (`double`, default `6.0`): Deficit that switches to chasing the top threat.
* **`defenseZones`** (`List<DefenseZoneSpec>`, default empty): Areas to guard.
* **`DEFAULT`**: The defaults above.

Both margins must be 0 or more.

## DefenseZoneSpec

* **`id`** (`String`): Name.
* **`blueVertices`** (`List<Translation2d>`): At least three corners.
* **`blueAnchorPose2d`** (`Pose2d`): Where your defender waits.
* **`priorityWeight`** (`double`): Importance, above 0.
* **`anchorPoseFor(alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrored waiting pose.

## DefenseStrategyMode

* `HIGHEST_THREAT`: Chase the most dangerous opponent.
* `ZONE_DEFENSE`: Guard your listed areas.
* `AUTO_ADAPTIVE`: Choose from the score. See [`DefenseModeResolver`](yaece-ledger.md#defensemoderesolver).

## AllianceSide

* `BLUE`: The side your coordinates are written for. Its wall is at +X.
* `RED`: The mirrored side. Its wall is at -X.
* **`opposite()`**: The other side.

## FieldFrame

Where the positions in a season file start.

* `CENTER`: The center of the field. +X points toward the Blue wall. Positions are used as written.
* `LEGACY_BLUE_CORNER`: The corner at the Blue wall. +X points toward the Red wall. A file without `fieldFrame` uses this.
* **`toCenter(value, fieldLengthMeters, fieldWidthMeters)`**: Converts a `Translation2d`, `Pose2d`, `Pose3d` or a list of `Translation2d`. For `CENTER`, positions do not change.

`SeasonConfig` converts a legacy file once, when it loads.

## FieldMirrorMode

* `ROTATIONAL_180`: The field is turned half a circle.
* `REFLECTION_X`: The field is flipped across its middle line in X.
* `NONE`: No change.

## FieldMirroring

Static methods that move blue geometry to red. For `BLUE` or `NONE`, the input comes back unchanged.

Positions start at the field center, so mirroring only changes signs. The field length and width no longer change the result.

* **`mirror(blue, alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: For a `Translation2d`, `Translation3d`, `Pose2d` or `Pose3d`.
* **`mirror(blue, alliance, mode)`**: For a `Rotation2d` or `Rotation3d`, which need no field size.
* **`mirrorPolygon(blueVertices, alliance, fieldLengthMeters, fieldWidthMeters, mode)`**: Mirrors every corner.
* **`polygonContainsPoint(polygon, point)`**: Counts edge crossings to test if a point is inside. Do not rely on the result exactly on an edge.

## FieldType

Nominal sizes of the two field builds. `SeasonConfig` does not read this type. Copy the numbers into your JSON yourself.

* `WELDED`: 16.54048 m by 8.06958 m.
* `ANDYMARK`: 16.513 m by 8.043 m.
* **`nominalLengthMeters()`**, **`nominalWidthMeters()`**: The two sizes.

## CompositeZone

An area you can combine with other areas. You build it in Java. It is not loaded from the season JSON, and it is not mirrored for you.

* **`ofPolygon(polygon)`**: From corner points. With fewer than three points, nothing is inside.
* **`ofRect(minX, minY, maxX, maxY)`**: A rectangle. Edges count as inside, and swapped limits are fixed.
* **`contains(point)`**: `true` if inside.
* **`union(other)`**: Inside either one.
* **`intersect(other)`**: Inside both.
* **`subtract(other)`**: Inside this one but not the other.
* **`complement()`**: Everything outside, including off the field.

A `null` argument throws `NullPointerException`.
