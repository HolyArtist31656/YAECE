---
description: Hide pieces in simulation that a real robot could not see.
icon: eye
---

# How do I limit vision to what the robot can see?

A simulator knows where every ball is. A real robot does not. If your strategy uses all balls in simulation, it looks better than it is. `HonestZoneVisionFilter` removes what your robot and your drive team could not see.

It works on its own. Call it between your simulator and `FieldWorldModel`.

{% stepper %}
{% step %}
### Filter the list

```java
import java.util.List;
import yaece.world.HonestZoneVisionFilter;
import yaece.world.HonestZoneVisionFilter.CandidatePiece;

HonestZoneVisionFilter filter = new HonestZoneVisionFilter();
var seen =
    filter.filter(
        now,
        5.3, // robot x in meters
        0.0, // robot y in meters
        List.of(
            new CandidatePiece(1, 3.3, 2.0, 0.075, 1.0), // number, x, y, z, confidence
            new CandidatePiece(2, 1.3, 0.0, 0.075, 1.0),
            new CandidatePiece(3, -5.7, 0.0, 0.075, 1.0)));
```

**Check it:** `seen.onboardDetections()` holds only piece 1. Piece 2 is behind the Hub, and piece 3 is in the zone of the other alliance.

**If it does not work:** All positions start at the center of the field, and x points toward the Blue wall. If you are Red, change the sign of every x and y first. That turns the field by 180 degrees.
{% endstep %}

{% step %}
### Use the three lists

* **`onboardDetections()`**: What the robot sees: up to 24 pieces within 6 m.
* **`driverStationDetections()`**: What your drive team sees in your own zone, up to 12 more.
* **`syntheticNeutralPriors()`**: Guesses. If nothing is visible in one half of the middle zone, it adds one made-up piece there. The robot then has a reason to look.

`allObservations()` joins them.

**Check it:** This example has two guesses, with the numbers -101 and -102 and a confidence of 0.25.

**If it does not work:** If your robot collects pieces that do not exist, it drives to guesses. Skip the numbers below 0 when you count pieces.
{% endstep %}

{% step %}
### Keep the guess up to date

The filter estimates how many pieces lie in each half of the middle zone. It starts with 180 and goes down by 1.1 per second. Tell it when your robot scores, because those balls roll back:

```java
filter.reportSelfScoredPieces(8);
```

**Check it:** `getBeliefNeutralNorth()` and `getBeliefNeutralSouth()` each go up by 4, to at most 200.

**If it does not work:** Call `filter.reset()` when a new match starts.
{% endstep %}
{% endstepper %}

## Use it for another game

The default is the 2026 field, `Config.REBUILT_2026_BLUE`. For another field, create a `Config` with your own zones. The [yaece.world page](../../api-reference/packages/yaece-world.md#honestzonevisionfilter) lists all values.
