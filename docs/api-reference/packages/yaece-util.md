---
description: "A timer that checks how long robot startup takes."
icon: stopwatch
---

# yaece.util

Small helper tools.

* [`InitWallTimeWatchdog`](#initwalltimewatchdog): Times your startup code.
* [`LoopOverrunHistogram`](#loopoverrunhistogram): Counts how long your robot loops take.

## InitWallTimeWatchdog

**Wall time** is real elapsed time. This class reads Java's `System.nanoTime()`, not the WPILib `Timer`. It only measures. It never stops your code.

* **`new InitWallTimeWatchdog(budgetMillis)`**: Starts timing. The budget is in **milliseconds** and must be positive and finite.
* **`markPhase(phaseName)`**: Saves and returns the milliseconds since the last mark, or since the start. A repeated name replaces the old value. Null throws.
* **`getTotalElapsedMillis()`**: Milliseconds since the start.
* **`isOverBudget()`**: `true` once more than the budget has passed.
* **`getPhaseMillis()`**: Read-only map of phase names to milliseconds.

```java
package first.robot;

import yaece.util.InitWallTimeWatchdog;

public final class Startup {
  public static boolean run() {
    InitWallTimeWatchdog watchdog = new InitWallTimeWatchdog(500.0);
    watchdog.markPhase("load season");
    return watchdog.isOverBudget();
  }
}
```

## LoopOverrunHistogram

Sorts loop durations into 1 ms buckets. It does not create new objects after construction. Use it from one thread.

* **`record(loopNanos)`**: Adds one loop duration in **nanoseconds**. A negative value is counted as rejected, ignored, and returns `false`.
* **`getOverrunCount()`**: Loops that took more than 20 ms. Exactly 20 ms is on time.
* **`getMaxNanos()`**: The longest loop.
* **`getMaxJitterNanos()`**: The largest change between two loops in a row.
* **`getP95LowerBoundNanos()`**, **`getP95UpperBoundNanos()`**: Edges of the bucket that holds the 95th percentile. `P99` works the same way. Above 40 ms, the upper edge is the longest loop.
* **`getSampleCount()`**, **`getRejectedCount()`**, **`getBucketSampleCount(index)`**: Raw counts.
* **`reset()`**: Clears everything.

```java
long start = RobotController.getTime();
runLoop();
histogram.record(RobotController.getTime() - start);
```
