---
description: Compare slots, bonus windows and a last cycle with numbers.
icon: chess
---

# How do I plan scoring and the endgame?

The package `yaece.strategy` has small calculators for match decisions. You give them numbers, and they give you an answer. `YaeceEngine` does not use them, so you decide where they fit.

{% stepper %}
{% step %}
### Climb now, or score once more?

```java
import yaece.strategy.EndgameStoppingSolver;

var decision =
    EndgameStoppingSolver.solve(
        secondsLeft,
        7.0, // seconds for one cycle
        5.0, // points for one cycle
        3.0, // seconds to drive to the climb
        5.0, // seconds to climb
        10.0, // points for the climb
        0.9); // chance that the climb works
boolean climb = decision.departToClimbNow();
```

With these numbers:

* **15 s left**: Score once more, then climb. That is worth 14 points on average.
* **13 s left**: Climb now. A cycle would leave too little time.
* **7 s left**: It is too late to climb. `climb` is `false`, so keep scoring.

**Check it:** Try 15, 13 and 7 seconds in a unit test.

**If it does not work:** Use numbers from your own practice matches. Most teams climb slower in a match.
{% endstep %}

{% step %}
### Which slot next?

Some games give a bonus for a full row. `NextSlotOptimizer` compares points per second and includes such bonuses:

```java
import java.util.List;
import yaece.strategy.NextSlotOptimizer;
import yaece.strategy.NextSlotOptimizer.SlotCandidate;
import yaece.strategy.ScoringGridState;

ScoringGridState grid = ScoringGridState.empty(9).markOccupied(0).markOccupied(1);
var best =
    NextSlotOptimizer.selectBestSlot(
        grid,
        List.of(
            new SlotCandidate(
                2, // slot number, counted from 0
                3.0, // points for the piece
                6.0, // seconds to get there and score
                0b111, // the row: slots 0, 1 and 2
                3, // full slots needed for the bonus
                5.0, // bonus points
                0.0, // share of a Ranking Point
                0.0), // any other bonus
            new SlotCandidate(3, 5.0, 6.0, 0L, 0, 0.0, 0.0, 0.0)),
        10.0); // what a Ranking Point is worth to you, in points
```

**Check it:** Slot 2 wins, because it completes the row. With an empty grid, slot 3 wins.

**If it does not work:** `0b111` is a binary number. The digit on the right is slot 0.
{% endstep %}

{% step %}
### Save pieces for a bonus window?

Some games let you start a short window in which pieces count more:

```java
import yaece.strategy.AmplifyWindowScheduler;

AmplifyWindowScheduler window =
    new AmplifyWindowScheduler(
        4, // pieces to save first
        20.0, // wait for fewer pieces from this many seconds left
        2.0, // points per piece outside the window
        5.0, // points per piece inside the window
        2.0); // points you lose by preparing it
var action = window.recommend(piecesReady, secondsLeft, windowIsOpen, canStartWindow);
```

**Check it:** With 2 pieces the answer is `STAGE_AND_HOLD`. With 4 pieces it is `TRIGGER_AMPLIFY_NOW`.

**If it does not work:** If it always says `CYCLE_UNAMPLIFIED`, `canStartWindow` is `false`, or the window never gains points.
{% endstep %}

{% step %}
### Split the work in the alliance

Every robot rates each task. `PhantomCbbaCoordinator` gives each robot one task:

```java
import yaece.strategy.PhantomCbbaCoordinator;
import yaece.strategy.PhantomCbbaCoordinator.AgentTaskBid;

var tasks =
    PhantomCbbaCoordinator.assignTasks(
        List.of(
            new AgentTaskBid(9991, "left", 5.0, true),
            new AgentTaskBid(9991, "right", 8.0, true),
            new AgentTaskBid(9992, "left", 4.0, true),
            new AgentTaskBid(9992, "right", 7.0, true)));
```

**Check it:** Team 9991 gets `right` and team 9992 gets `left`.

**If it does not work:** Robots do not talk to each other here. Two robots agree only if they use the same ratings.
{% endstep %}
{% endstepper %}

## More calculators

* **`WpaObjectiveArbiter`**: How much are Ranking Points worth now, and how much risk is right?
* **`OnlineCapabilityTracker`**: Learns your real cycle time during a match.
* **`BlottoDefenseAllocator`**: Spreads defenders over lanes.

The [yaece.strategy page](../../api-reference/packages/yaece-strategy.md) describes all of them.
