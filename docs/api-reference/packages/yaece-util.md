# `yaece.util`

Public API types in `yaece.util` (1 types).

## `InitWallTimeWatchdog` (`class`)

Wall-clock startup watchdog backed strictly by `System#nanoTime()` rather than WPILib's `Timer` (which remains frozen during robot construction / initialization on SystemCore).

**Key constructors and methods:**

- `InitWallTimeWatchdog(double budgetMillis)`
- `double markPhase(String phaseName)`
- `double getTotalElapsedMillis()`
- `boolean isOverBudget()`
- `Map<String, Double> getPhaseMillis()`
