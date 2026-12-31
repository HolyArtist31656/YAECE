# Season file format

A season file describes one FRC game: the field, the game pieces, the goals and the rules. YAECE reads it at the start, so a new game needs a new file and no new Java code.

Two finished files come with YAECE. Copy one of them as a start:

* [`sample_2027_template.json`](../src/main/resources/yaece/seasons/sample_2027_template.json): A made-up game that uses most settings.
* [`season_2026_rebuilt.json`](../src/main/resources/yaece/seasons/season_2026_rebuilt.json): The 2026 game.

## A small file

```json
{
  "schemaVersion": 1,
  "seasonName": "MY_GAME",
  "fieldFrame": "CENTER",
  "fieldLengthMeters": 16.54048,
  "fieldWidthMeters": 8.06958,
  "mirrorMode": "ROTATIONAL_180",
  "maxTotalHeldGamePieces": 1,
  "gamePieces": [
    {
      "id": "ball",
      "visionClassId": 0,
      "dimensionsMeters": [0.24, 0.24, 0.24],
      "restHeightMeters": 0.12,
      "symmetry": "SPHERICAL",
      "maxHeldSimultaneously": 1
    }
  ],
  "scoringSites": [
    {
      "id": "goal",
      "pose3d": [7.77, 0.0, 2.0, 0.0, 0.0, 3.14159],
      "approachOffsetMeters": [2.0, 0.0, -2.0, 0.0, 0.0, 3.14159],
      "acceptedPieces": ["ball"],
      "autoPoints": 4.0,
      "teleopPoints": 2.0,
      "stagingHoldPose2d": [4.27, 0.0, 0.0]
    }
  ]
}
```

Load it from the deploy folder of your robot project:

```java
SeasonConfig season =
    SeasonConfig.fromFile(
        Filesystem.getDeployDirectory().toPath().resolve("yaece/my_game.json"));
```

If something is wrong, `fromFile` throws a `SeasonConfigException`. Its message lists the problems.

## Rules for all values

* Lengths are in meters, times in seconds. Angles are in **radians**, except names that end with `Deg`.
* Positions are for the **Blue** alliance. YAECE computes the Red positions.
* With `"fieldFrame": "CENTER"`, x and y start at the **center** of the field, as in WPILib 2027.1. X points toward the Blue wall, so the Blue half has x above 0. Seen from the Blue wall, y points to the right.
* A pose has six numbers: x, y, z, roll, pitch, yaw. A 2D pose has three: x, y, heading.
* A `polygon2d` is a list of at least three `[x, y]` corners.
* YAECE **ignores** names that it does not know. Check your spelling.

## Top level

Required:

* **`schemaVersion`**: Always `1`.
* **`seasonName`**: Any name.
* **`fieldLengthMeters`**, **`fieldWidthMeters`**: Size of the field.
* **`mirrorMode`**: How the Red side is made. `ROTATIONAL_180` turns the field, `REFLECTION_X` mirrors it, `NONE` changes nothing.
* **`maxTotalHeldGamePieces`**: How many pieces the robot may hold.
* **`gamePieces`**: At least one piece.

Optional:

* **`fieldFrame`**: Where x and y start in this file. See below. Default `LEGACY_BLUE_CORNER`.
* **`matchDurationSeconds`**: Default `150.0`.
* **`scoringSites`**, **`staticObstacles`**, **`restrictedZones`**, **`scoringObjectives`**, **`scoringIntervals`**: Lists. Default: empty.
* **`pinRules`**, **`defenseDefaults`**: Default: the values below.

### `fieldFrame`

* **`CENTER`**: X and y start at the center of the field. Use this for new files.
* **`LEGACY_BLUE_CORNER`**: X and y start in the corner at the Blue wall, and x points away from that wall. Files from before WPILib 2027.1 use this.

YAECE also reads the names that YAPS, YAPL and YACS use for the same two places. `CENTER_RED` means `CENTER`. `BLUE` and `BLUE_WALL` mean `LEGACY_BLUE_CORNER`.

YAECE converts a `LEGACY_BLUE_CORNER` file once, when it loads. After that, every position in `SeasonConfig` starts at the center.

A file without `fieldFrame` counts as `LEGACY_BLUE_CORNER`, so old files still work. If a new file has the name misspelled, YAECE reads its positions from the wrong place. Numbers that end up outside the field stop the load, but not every mistake is found.

To convert a file by hand, use half of the field length and width:

* New x = half length - old x
* New y = half width - old y
* New heading = old heading + 3.14159

Do not change `approachOffsetMeters`. It is relative to the goal.

## `gamePieces`

Required:

* **`id`**: Name of the piece.
* **`visionClassId`**: The number that your camera uses for it. Each piece needs its own.
* **`dimensionsMeters`**: Length, width and height.
* **`restHeightMeters`**: Height of its center when it lies on the floor.
* **`symmetry`**: `SPHERICAL`, `AXIAL_CYLINDER`, `PLANAR_RING` or `ASYMMETRIC_6DOF`.
* **`maxHeldSimultaneously`**: How many the robot may hold.

Optional:

* **`requireOrientationForIntake`**: Default `false`.
* **`maxIntakeYawErrorDeg`**: Default `180.0`.
* **`maxIntakeTiltErrorDeg`**: Default `45.0`.

## `scoringSites`

Required:

* **`id`**: Name of the goal.
* **`pose3d`**: Where the goal is.
* **`approachOffsetMeters`**: From the goal to the place where the robot scores. Six numbers, as in a pose.
* **`acceptedPieces`**: List of piece names.
* **`autoPoints`** and **`teleopPoints`**, or **`points`** for both.
* **`stagingHoldPose2d`**: Where the robot waits if the goal is closed.

Optional:

* **`siteCapacity`**: How many pieces fit. Default `-1`, which means no limit.
* **`tags`**: Names for groups of goals.
* **`dynamicAvailabilityKey`**: A name for a goal that opens and closes. Your code calls `engine.setDynamicKeyActive(name, open)`.

## `staticObstacles`

* **`id`** and **`polygon2d`**: Required.
* **`heightMeters`**: Default `2.0`.
* **`blocksChassis`**: Default `true`. The path planner drives around it.
* **`blocksVision`**: Default `true`. YAECE stores it, but does not use it yet.

## `restrictedZones`

* **`id`** and **`polygon2d`**: Required.
* **`ruleType`**: Required. `HARD_NO_ENTRY` makes the path planner try to route around the zone. It does not guarantee that the robot stays out. If the planner finds no way around, it returns a straight line to the goal, and that line can cross the zone. `NO_OPPONENT_CONTACT` means that you may not touch opponents there. `SOFT_AVOIDANCE` is only a note for your own code.
* **`activeInAuto`**, **`activeInTeleop`**: Default `true`.
* **`activeWhenMatchTimeRemainingSecLessOrEqual`**: Seconds left when the zone starts. Default `-1.0`, which means always.
* **`safetyBufferMeters`**: Extra distance. Default `0.45`.

## `pinRules`

* **`maxPinSeconds`**: Default `3.0`.
* **`backoffTriggerSeconds`**: Default `2.2`. It has to be smaller than `maxPinSeconds`.
* **`separationDistanceMeters`**: Default `1.83`.
* **`cooldownHoldSeconds`**: Default `3.2`.

Compare them with the game manual every year.

## `scoringObjectives`

Goals that need several pieces, for example for a Ranking Point.

* **`id`**: Required.
* **`rewardType`**: Required. `BONUS_MATCH_POINTS` or `RANKING_POINT`.
* **`rewardValue`**: Required. How many points.
* **`aggregationMode`**: Required. `TOTAL_COUNT` counts all pieces, `PER_SITE_MINIMUM` counts goals with at least one piece, and `SAME_SITE_STREAK` counts the most pieces in one goal.
* **`targetCount`**: Required. The count to reach.
* **`matchingSiteIds`**, **`matchingSiteTags`**, **`matchingPieceIds`**: What counts. Default: everything.

## `scoringIntervals`

Parts of the match in which goals are closed or worth more. Times count from the start of the match.

* **`id`**, **`startElapsedSec`**, **`endElapsedSec`**: Required.
* **`matchingSiteIds`**, **`matchingSiteTags`**: Default: all goals.
* **`active`**: Default `true`. `false` closes the goals.
* **`pointMultiplier`**: Default `1.0`.
* **`flatBonusPoints`**: Extra points per piece. Default `0.0`.

## `defenseDefaults`

* **`defaultPreferredMode`**: `HIGHEST_THREAT` (default) or `ZONE_DEFENSE`.
* **`zoneDefenseLeadMarginPoints`**: Default `12.0`.
* **`highestThreatTrailMarginPoints`**: Default `6.0`.
* **`defenseZones`**: Places to guard. Each needs `id`, `polygon2d` and `anchorPose2d`, the place to wait. `priorityWeight` has the default `1.0`.

## Not part of the file

These names were in older versions of this page, but YAECE has never read them: `fieldType`, `compositeZones`, `ballisticTables`, `shootOnTheMoveCapable` and `maxScoringRangeMeters`. The classes `CompositeZone` and `BallisticTable` exist. You create them in Java.
