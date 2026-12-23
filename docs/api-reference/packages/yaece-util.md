---
description: "A timer that checks how long robot startup takes."
icon: stopwatch
---

# yaece.util

Small helper tools.

* [`InitWallTimeWatchdog`](#initwalltimewatchdog): Times your startup code.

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
