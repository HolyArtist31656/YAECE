---
description: "Standalone math tools for slot choice, timing, endgame, defense and teamwork."
icon: chess
---

# yaece.strategy

Each class answers one match-strategy question. YAECE's engine does not call them, so your code must. You supply the numbers and act on the answer. For a walkthrough, read [How do I plan scoring and the endgame?](../../documentation/how-to/plan-scoring-and-endgame.md)

* [`ScoringGridState`](#scoringgridstate): Which scoring slots are full.
* [`NextSlotOptimizer`](#nextslotoptimizer): Which slot to fill next.
* [`AmplifyWindowScheduler`](#amplifywindowscheduler): When to start a bonus window.
* [`EndgameStoppingSolver`](#endgamestoppingsolver): Climb now or score again.
* [`WpaObjectiveArbiter`](#wpaobjectivearbiter): How much to value points and Ranking Points.
* [`OnlineCapabilityTracker`](#onlinecapabilitytracker): Updates a cycle-time estimate.
* [`PhantomCbbaCoordinator`](#phantomcbbacoordinator): Splits tasks among partners.
* [`BlottoDefenseAllocator`](#blottodefenseallocator): Places defenders in lanes.

## ScoringGridState

A record of up to 64 slots, such as spots on a scoring grid. It uses a **bitmask**: one bit per slot, where 1 means full. It never changes. Each edit returns a new copy.

* **`slotCount`** (`int`): 1 to 64.
* **`occupiedMask`** (`long`): The full slots. Bits past `slotCount` are dropped.
* **`empty(slotCount)`**: A grid with nothing in it.
* **`isOccupied(slotIndex)`**: `true` if full.
* **`markOccupied(slotIndex)`**: A copy with the slot full.
* **`markEmpty(slotIndex)`**: A copy with the slot empty.
* **`occupiedCount()`**: Total full slots.
* **`occupiedInMask(subsetMask)`**: Full slots within a group, such as one row.

Slots count from 0. A bad index throws `IndexOutOfBoundsException`.

## NextSlotOptimizer

Picks the open slot worth the most points per second.

* **`evaluateUtility(grid, slot, rpWeightPoints)`**: The slot's value per second, or `-1.0` if it is full.
* **`selectBestSlot(grid, candidates, rpWeightPoints)`**: The best open slot. Ties go to the lowest index.

`rpWeightPoints` says how many points a Ranking Point is worth to you. It must be 0 or more.

The value is base points, plus group bonus, plus unlock bonus. That sum is divided by cycle time, using at least 0.25 s.

A **group** is a set of slots with a goal, such as "3 in a row":

* If this piece is the last one needed, you get the full bonus plus the Ranking Point value.
* If more are needed, you get half of that, divided by the number still needed.
* If the goal is already met, you get no group bonus.

The code does not check that the slot is inside its own `groupMask`. Slots with a value below 0 are never selected. The result is empty when no slot qualifies.

### SlotCandidate

* **`slotIndex`** (`int`): 0 to 63. It must also fit the grid.
* **`basePoints`** (`double`): Points for the piece, 0 or more.
* **`predictedCycleSec`** (`double`): Time to do it, above 0.
* **`groupMask`** (`long`): Bits of the group, 0 for none.
* **`groupThresholdCount`** (`int`): Full slots needed, 0 or more.
* **`groupCompletionBonusPoints`** (`double`): Bonus points for the group.
* **`groupRpContribution`** (`double`): Share of a Ranking Point.
* **`unlockBonusPoints`** (`double`): Any other bonus.

### SlotSelection

* **`slotIndex`** (`int`): The chosen slot.
* **`marginalValuePerSecond`** (`double`): Its value per second.

## AmplifyWindowScheduler

Some games give extra points during a short window that you start. This class says whether to save up pieces first.

* **`new AmplifyWindowScheduler(midMatchBatchThreshold, endgameRelaxStartSec, unamplifiedPointsPerPiece, amplifiedPointsPerPiece, setupOpportunityCostPoints)`**: Sets your numbers.

The constructor takes:

* `midMatchBatchThreshold`: Pieces to save up, at least 1.
* `endgameRelaxStartSec`: Time left when the target starts dropping, above 0.
* The two points values: Per piece, outside and inside the window.
* `setupOpportunityCostPoints`: Points you give up to get the window, 0 or more.

### Methods

* **`batchThreshold(timeRemainingSec)`**: Pieces to wait for. It drops toward 1 as time runs out. Bad or non-positive times give 1.
* **`netGainPoints(burstPieceCount)`**: Extra points from the window, minus the setup cost.
* **`recommend(queuedPieces, timeRemainingSec, windowActive, chargeReady)`**: The next action. A **charge** is the unlocked ability to start the window.

### Action

The first matching rule wins:

1. `BURST_SCORE_ACTIVE`: The window is open. Score now.
2. `CYCLE_UNAMPLIFIED`: No charge yet. Score normally.
3. `TRIGGER_AMPLIFY_NOW`: Enough pieces and a gain. Start the window.
4. `STAGE_AND_HOLD`: Too few pieces, but a full batch would gain. Save up.

If there is no gain, the answer is `CYCLE_UNAMPLIFIED`.

## EndgameStoppingSolver

Decides if you should leave for the climb or score once more. It uses **backward induction**: it works out the best choice for late times first, then earlier ones.

* **`solve(timeRemainingSec, cycleTimeSec, expectedCyclePoints, transitToClimbSec, climbDurationSec, climbPoints, climbSuccessProb)`**: Returns a `StoppingDecision`.

Times are seconds. Cycle time and climb time must be above 0. Other values must be 0 or more, and the chance must be 0 to 1. Bad values throw.

It plans in 0.5 s steps. It uses the same drive-to-climb time for every future choice.

```java
package first.robot;

import yaece.strategy.EndgameStoppingSolver;

public final class Endgame {
  public static boolean shouldClimb(double timeLeftSec) {
    return EndgameStoppingSolver.solve(timeLeftSec, 7.0, 5.0, 3.0, 5.0, 10.0, 0.9)
        .departToClimbNow();
  }
}
```

### StoppingDecision

* **`departToClimbNow`** (`boolean`): Leave now.
* **`expectedValueIfClimbNow`** (`double`): Climb points times success chance, or 0 if too late.
* **`expectedValueIfScoreCycle`** (`double`): One more cycle plus the best you can do after it. It is 0 if a cycle no longer fits.

`departToClimbNow` is also `false` when it is too late to climb. Check the climb value before reading `false` as "keep scoring".

## WpaObjectiveArbiter

**WPA** means win probability added. This class estimates your chance to win and turns it into weights.

* **`arbitrate(scoreDiffPoints, timeRemainingSec, rpUnmet)`**: `scoreDiffPoints` is your score minus theirs. `rpUnmet` means a Ranking Point is still possible.

The win chance comes from a fixed S-shaped curve. A lead counts for more as time runs out. Non-finite values or negative time throw.

### ObjectiveWeights

**Certainty** is 0 at an even game and near 1 when the result is nearly decided.

* **`winProbability`** (`double`): Estimated chance to win.
* **`rawPointWeight`** (`double`): 2.0 in an even game, near 1.0 when decided.
* **`rpPointWeight`** (`double`): 4 to 20, higher when decided. It is 0 if `rpUnmet` is `false`.
* **`varianceTolerance`** (`double`): How much risk to take. Ahead: 0.15 to 0.50. Tied: 0.50. Behind: 0.55 to 0.95.

## OnlineCapabilityTracker

Keeps a live estimate of one number, such as cycle time. It uses **recursive least squares** (RLS), which updates the estimate one reading at a time.

* **`new OnlineCapabilityTracker(initialEstimate, minEstimate, maxEstimate, forgettingFactor, initialCovariance)`**: Sets the start and limits.

The **forgetting factor** must be 0.95 to 0.99. Lower values follow change faster. **Covariance** is how unsure the estimate is. Higher values make early readings count more. The start must be inside the limits.

* **`update(observedValue)`**: Adds a reading and returns the estimate. Readings are limited to your bounds. Non-finite ones are ignored.
* **`currentEstimate()`**: The estimate now.
* **`currentCovariance()`**: Uncertainty, kept between 0.0001 and 10.
* **`degradationRatio()`**: Estimate divided by the start. For cycle time, above 1 means slower.
* **`observationCount()`**: Readings used.

## PhantomCbbaCoordinator

Splits tasks among alliance robots without radio. Every robot runs the same rules on the same bids. They agree only if their inputs match.

A **bid** is a score for how good one robot is at one task.

* **`assignTasks(bids)`**: Returns a map of team number to task id.

It takes bids from highest score down. Each robot gets at most one task, and each task at most one robot. Ties go to the lower team number, then the task id. Inactive robots and scores of 0 or less are skipped.

This is a simple greedy pick. It does not exchange messages or build task lists.

### AgentTaskBid

* **`teamNumber`** (`int`): Above 0.
* **`taskId`** (`String`): Not blank.
* **`bidScore`** (`double`): Finite. Higher is better.
* **`agentActive`** (`boolean`): The robot is working.

## BlottoDefenseAllocator

Places defenders in **corridors**, which are lanes opponents drive through.

* **`allocate(corridors, defenderCount)`**: Returns a map of corridor id to defender count.

Each defender goes where it denies the most. A first defender is worth traffic times susceptibility. Each extra one in the same lane is multiplied by the efficiency again.

Ties go to the first id in sorted order. A defender with nothing to gain is not placed. A negative count throws. Give every corridor a different id, because repeats share one count.

### CorridorSpec

* **`corridorId`** (`String`): Not blank.
* **`activeTrafficPps`** (`double`): Opponent points per second through the lane.
* **`susceptibility`** (`double`): 0 to 1, how much one defender can block.
* **`secondDefenderEfficiency`** (`double`): 0 to 1, value kept by each extra defender.
