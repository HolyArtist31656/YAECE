# How do I track dense crossing targets with JPDA and clamped log-odds slot occupancy?

Use this guide to prevent track ID swaps when multiple game pieces or defenders cross closely, and to track scored field slots without ghost persistence.

## Before you start

This guide assumes you have `FieldWorldModel` updating each loop (see [Step 1: Build FieldWorldModel & SeasonConfig](../tutorials/first-tactical-loop/step-1-world-model-and-season.md)).

## Add JPDA association and log-odds occupancy

{% stepper %}
{% step %}
### Compute joint probabilistic association weights with `JpdaTrackAssociator`

When two game pieces or defenders pass within sensor noise of each other, greedy nearest-neighbor matching can swap their IDs. `JpdaTrackAssociator` applies Mahalanobis distance gating and mutual-exclusivity competition so marginal weights sum to `1.0` per track (including miss probability).

```java
// Fragment: associate crossing tracks against noisy detections (package first.robot.world)
import java.util.List;
import org.wpilib.math.geometry.Translation2d;
import yaece.world.JpdaTrackAssociator;
import yaece.world.JpdaTrackAssociator.AssociationWeights;

JpdaTrackAssociator jpda = new JpdaTrackAssociator(0.25, 3.0, 0.05);
AssociationWeights weights =
    jpda.associate(
        List.of(new Translation2d(2.0, 2.0), new Translation2d(2.1, 2.0)),
        List.of(new Translation2d(2.02, 2.0), new Translation2d(2.08, 2.0)));
```

**Check it:** Confirm for each track `t`, `weights.missProbability()[t] + sum(weights.trackToDetection()[t])` equals `1.0`, and detections outside `gateSigma * sigmaMeters` receive `0.0` weight.
{% endstep %}

{% step %}
### Track scored slots with OctoMap clamped log-odds (`SlotOccupancyGrid`)

`SlotOccupancyGrid` clamps occupancy probabilities into `[0.12, 0.97]` (`p_hit = 0.7`, `p_miss = 0.4`) so a saturated occupied slot flips cleanly back to free after roughly 9 empty observations instead of sticking forever.

```java
// Fragment: update slot occupancy from vision hits and empty-ray misses
import yaece.world.SlotOccupancyGrid;

SlotOccupancyGrid slots = new SlotOccupancyGrid();
slots.recordObservation("reef_slot_a", true);
boolean occupied = slots.isOccupied("reef_slot_a");
```

**Check it:** Record 10 consecutive `false` observations on `"reef_slot_a"` and confirm `isOccupied("reef_slot_a")` flips cleanly back to `false`.
{% endstep %}
{% endstepper %}

## If it did not work

- **Every detection gets `0.0` weight in `JpdaTrackAssociator`:** Increase `sigmaMeters` or `gateSigma` to match your actual vision/LiDAR position standard deviation.
- **Vision thread throws errors into `FieldWorldModel`:** Pass observations via `addGamePieceObservations(...)` and `addRobotObservations(...)` (backed by lock-free queues) and call `step(nowSec)` strictly on the 50 Hz main thread.
