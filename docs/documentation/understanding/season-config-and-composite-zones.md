---
description: How one file describes a game, and how to combine field areas.
icon: map
---

# Season files and field areas

FRC has a new game every year. The world model, the shot gate and the arbiter stay the same. What changes is in one JSON file, the **season file**.

## What is in a season file

* **Field**: Its size, and how the Red side mirrors the Blue side.
* **Game pieces**: Their size and the number that your camera uses for them.
* **Scoring sites**: Where the goals are, what they accept and how many points they give.
* **Obstacles**: Field parts that the robot has to drive around.
* **Restricted zones**: Areas with a rule, such as "no contact with opponents".
* **Pin rules**: How long you may hold an opponent.
* **Objectives**: Goals for several pieces, for example for a Ranking Point.
* **Intervals**: Parts of the match in which goals are closed or worth more.
* **Defense**: Places to guard, and when to guard them.

[Season file format](https://github.com/HolyArtist31656/YAECE/blob/main/docs/SEASON_SCHEMA.md) lists every value and its default.

## Where x and y start

Positions start at the center of the field, as in WPILib 2027.1. X points toward the Blue wall. The Blue half has x above 0, and the Red half has x below 0.

Older season files start in the corner at the Blue wall. The value `fieldFrame` says which one a file uses. YAECE converts old files when it loads them.

## Why only the Blue side

You write every position for the Blue alliance. For Red, YAECE computes it with the `mirrorMode`:

* **`ROTATIONAL_180`**: Turn the field by 180 degrees.
* **`REFLECTION_X`**: Mirror it at the center line.
* **`NONE`**: Use the same positions.

If you measured both sides yourself, two small mistakes would look like a real difference between them.

## Why it stops at the start

If the file has a mistake, YAECE throws a `SeasonConfigException` when it loads. That is on purpose. It is better to see an error in the pit than a robot that drives to the wrong place.

It cannot find every mistake. A misspelled name is ignored without a message. `YaeceDiagnostic.printReport(season, engine, null)` prints a summary of what was loaded.

## Combine areas with CompositeZone

Some areas are not one simple shape. An example is "our half, but not the part around the tower". `CompositeZone` builds such areas from simple ones:

* **`union`**: In one area or the other.
* **`intersect`**: In both.
* **`subtract`**: In the first, but not in the second.
* **`complement`**: Everywhere outside of it.

```java
import org.wpilib.math.geometry.Translation2d;
import yaece.season.CompositeZone;

CompositeZone ourHalf = CompositeZone.ofRect(0.0, -4.03479, 8.27024, 4.03479);
CompositeZone tower = CompositeZone.ofRect(6.27, -0.71121, 8.27024, 1.28879);
CompositeZone shootingArea = ourHalf.subtract(tower);
boolean mayShoot = shootingArea.contains(new Translation2d(4.0, 0.0)); // true
```

You create these areas in Java. They are not part of the season file.
