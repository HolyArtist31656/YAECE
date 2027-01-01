---
description: "A timer that checks how long robot startup takes."
icon: stopwatch
---

# yaece.util

Small helper tools.

* [`InitWallTimeWatchdog`](#initwalltimewatchdog): Times your startup code.
* [`SubsystemWatchdogEscalator`](#subsystemwatchdogescalator): Rates how stale a heartbeat is.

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

## SubsystemWatchdogEscalator

Turns the age of a heartbeat into a level: `HEALTHY`, `WARN`, `DEGRADED`, then `SAFE_DISABLE`. It only reports the level. Your code must act on it. `update` does not allocate.

* **`new SubsystemWatchdogEscalator(warn, degraded, safeDisable, recoveryHold)`**: All in **seconds**. The three timeouts must be positive, finite and strictly increasing. The hold must be finite and zero or more.
* **`update(nowSeconds, heartbeatSeconds)`**: Returns the level. Both times come from the same monotonic clock. Pass the last heartbeat time again if nothing new arrived.
* **`getLevel()`**: Level from the last update.
* **`wasLastUpdateAccepted()`** and **`getRejectedUpdateCount()`**: Report bad input.

The level rises as soon as a timeout is reached. It drops one level at a time, after the heartbeat has stayed younger than `warn` for the whole hold.

A NaN, infinite or backwards `now` changes nothing, so a broken clock freezes the level. Check `wasLastUpdateAccepted()`. A NaN, infinite, backwards or future heartbeat is ignored, and the last good one keeps ageing. Before the first good heartbeat, age counts from the first update.
