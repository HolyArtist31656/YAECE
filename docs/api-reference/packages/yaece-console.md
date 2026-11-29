# `yaece.console`

Public API types in `yaece.console` (3 types).

## `ConsoleControlState` (`record`)

Immutable snapshot of the live Driver Station / NT4 strategy toggles.

**Key constructors and methods:**

- `<E extends Enum<E>> E parseOrDefault(Class<E> enumClass, String raw, E fallback)`

## `PlayMode` (`enum`)

Top-level tactical mode toggleable on the fly during a match.

## `YaeceConsoleNtBridge` (`class`)

Zero-wiring NetworkTables 4 console bridge under `yaece/console/*`. Publishes interactive dashboard entries for `playMode`, `defenseStrategy`, `optimizationObjective`, `observedAllianceScore`, `teammateEstimatedPoints`, `opponentObservedScore`,...

**Key constructors and methods:**

- `YaeceConsoleNtBridge(SeasonConfig season, MatchScoreLedger ledger)`
- `YaeceConsoleNtBridge( NetworkTableInstance nt, String tablePath, SeasonConfig season, MatchScoreLedger ledger)`
- `ConsoleControlState poll(double elapsedMatchSec)`
- `void setPlayMode(PlayMode mode)`
- `void setDefenseStrategyMode(DefenseStrategyMode mode)`
- `void setOptimizationObjective(OptimizationObjective objective)`
- `ConsoleControlState getControlState()`
- `void close()`
