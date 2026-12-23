---
description: Match detections to close pieces, and remember which slots are full.
icon: table-cells
---

# How do I track close pieces and full slots?

`FieldWorldModel` handles normal tracking. This page has two extra tools for your own code: one for pieces that lie close together, and one for scoring slots.

{% stepper %}
{% step %}
### Remember which slots are full

A camera makes mistakes. `SlotOccupancyGrid` collects evidence, so one wrong frame does not erase what you know:

```java
import yaece.world.SlotOccupancyGrid;

SlotOccupancyGrid slots = new SlotOccupancyGrid();

// In every tick, for each slot that the camera sees:
if (pieceInSlot) {
  slots.recordHit("left_top", now);
} else {
  slots.recordMiss("left_top", now);
}
boolean full = slots.isOccupied("left_top");
boolean empty = slots.isFree("left_top");
```

* A new slot is neither full nor empty.
* One hit makes a new slot full.
* A slot that was full for a long time needs 8 misses until it is not full, and 11 until it is empty.

**Check it:** Cover the camera's view of a full slot for a moment. `isOccupied` stays `true`.

**If it does not work:** If slots empty themselves, you record misses while something blocks the view. Record nothing then.
{% endstep %}

{% step %}
### Match detections that are close together

Two pieces lie side by side, and the camera reports two points. Which point belongs to which piece? `JpdaTrackAssociator` gives you a share for each pair instead of one guess. JPDA stands for **joint probabilistic data association**.

```java
import java.util.List;
import org.wpilib.math.geometry.Translation2d;
import yaece.world.JpdaTrackAssociator;
import yaece.world.JpdaTrackAssociator.AssociationWeights;

JpdaTrackAssociator matcher =
    new JpdaTrackAssociator(
        0.25, // usual camera error in meters
        3.0, // ignore points farther away than 3 times that error
        0.05); // larger means more false detections
AssociationWeights weights =
    matcher.associate(
        List.of(new Translation2d(2.0, 2.0), new Translation2d(4.0, 2.0)), // known pieces
        List.of(new Translation2d(2.02, 2.0), new Translation2d(4.08, 2.0))); // detections
double share = weights.trackToDetection()[0][0]; // piece 0, detection 0
double nothingSeen = weights.missProbability()[0];
```

Move each piece toward the detections, by their shares.

**Check it:** `share` is 0.95 here, and all shares of one piece plus `nothingSeen` add up to 1. If the pieces are only 0.1 m apart, the shares are close to 0.5.

**If it does not work:** If all shares are 0, the camera error is larger than your first number. Measure it.
{% endstep %}
{% endstepper %}

## Feed the world model from another thread

Camera libraries often run in their own thread. You may call these methods of `FieldWorldModel` from there:

* `addGamePieceObservations(...)`
* `addRobotObservations(...)`
* `recordCameraFrame(...)`

They only put data in a queue. Call `step(now)` from your robot loop and nowhere else.
