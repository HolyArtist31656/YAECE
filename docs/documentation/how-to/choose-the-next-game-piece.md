---
description: Decide when to collect, and which pieces to drive to.
icon: arrows-to-circle
---

# How do I choose the next game piece?

`TacticalCycleArbiter` is for robots that carry many pieces, such as balls in a hopper. It answers two questions: collect or score? And which piece next?

It works on its own. `YaeceEngine` does not use it.

{% stepper %}
{% step %}
### Choose between collecting and scoring

```java
import java.util.List;
import java.util.Optional;
import org.wpilib.math.geometry.Translation2d;
import yaece.tactics.EncounterIntent;
import yaece.tactics.TacticalCycleArbiter;

TacticalCycleArbiter cycle = new TacticalCycleArbiter();
EncounterIntent intent =
    cycle.evaluateCycleIntent(
        true, // our goal counts right now
        20.0, // seconds until that changes
        100.0, // seconds left in the match
        4, // pieces in the robot
        10); // pieces that fit
```

* **`SCORE`**: The robot is 40% full. It then keeps scoring until it is empty.
* **`GATHER`**: Collect more.
* **`SHUTTLE`**: Your goal does not count now. Shoot the pieces to your side of the field.
* **`HOLD_STAGE`**: The robot is full and waits.

**Check it:** This example returns `SCORE`. With 1 piece it still returns `SCORE`, and with 0 it returns `GATHER`.

**If it does not work:** If it switches between `SHUTTLE` and `GATHER` in every tick, your robot holds 6 pieces or fewer. Set `shuttleExitMaxHeld` in `ShuttleStrategyConfig` to 0.
{% endstep %}

{% step %}
### Find the best group of pieces

```java
Optional<Translation2d> target =
    cycle.selectOptimalClumpTarget(
        new Translation2d(5.3, 0.0), // where the robot is
        0.0, // speed in x
        0.0, // speed in y
        List.of(
            new Translation2d(3.8, 0.0), // one piece alone
            new Translation2d(1.3, 2.0), // a group of four
            new Translation2d(1.0, 1.8),
            new Translation2d(1.5, 1.7),
            new Translation2d(1.2, 2.2)),
        List.of(), // other robots
        6, // pieces that still fit
        1.0, // time in seconds
        16.54048, // field length
        8.06958, // field width
        0.0, // smallest allowed x: the center line
        8.27024); // largest allowed x
```

It compares pieces per second, and not only the distance. It also knows that balls roll.

**Check it:** This example returns `(1.3, 2.0)`, the group. Add another robot at `(1.3, 1.5)`, and it returns the single piece at `(3.8, 0.0)`.

**If it does not work:**

* **The result is empty**: All pieces are outside the allowed x range or in a corner.
* **It crashes**: The list contains `null`.
{% endstep %}

{% step %}
### Keep away from the wall

A piece at the wall is closer to the wall than your robot can get. Move the target:

```java
Translation2d drivePoint =
    cycle.offsetWallHuggingTarget(new Translation2d(3.3, 3.9), 16.54048, 8.06958);
```

**Check it:** The result is `(3.3, 3.47479)`.

**If it does not work:** The distance of 0.56 m is `wallApproachClearanceMeters` in `ClumpSelectionConfig`. Set it to half of your robot's length with bumpers, plus a little more.
{% endstep %}
{% endstepper %}

## Change the limits

Every setting has a builder. This robot starts to score when it is 60% full:

```java
import yaece.tactics.ShuttleStrategyConfig;
import yaece.tactics.TacticalCycleConfig;
import yaece.tactics.TargetLockConfig;

TacticalCycleArbiter patient =
    new TacticalCycleArbiter(
        TacticalCycleConfig.builder().scoreEnterFraction(0.60).build(),
        ShuttleStrategyConfig.defaults(),
        TargetLockConfig.defaults());
```

The [yaece.tactics page](../../api-reference/packages/yaece-tactics.md#tacticalcyclearbiter) lists all settings.
