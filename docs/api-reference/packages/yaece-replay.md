# `yaece.replay`

Public API types in `yaece.replay` (4 types).

## `RecordedTick` (`record`)

Immutable per-tick snapshot of all inputs fed into `yaece.tactics.YaeceEngine` for zero-dependency deterministic offline replay (inspired by AdvantageKit's input-log discipline).

## `YaeceDataLogSink` (`class`)

Zero-dependency WPILib `DataLog` (`.wpilog`) telemetry sink for competition matches where high-rate NetworkTables 4 publishing is disabled to conserve SystemCore bandwidth.

**Key constructors and methods:**

- `YaeceDataLogSink(DataLog log)`
- `YaeceDataLogSink(DataLog log, String prefix)`
- `void logTick( WorldSnapshot world, TacticalRecommendation rec, RobotHealthState health, long timestampUs)`

## `YaeceInputRecorder` (`class`)

Zero-dependency, pure-Java deterministic input recorder exporting and importing compact JSONL match logs via `MinimalJson`.

**Key constructors and methods:**

- `YaeceInputRecorder()`
- `YaeceInputRecorder(int maxTicks)`
- `void record(RecordedTick tick)`
- `List<RecordedTick> getTicks()`
- `void clear()`
- `String toJsonLines()`
- `void writeJsonLines(Path outputFile)`
- `List<RecordedTick> readJsonLines(Path inputFile)`
- `List<RecordedTick> parseJsonLines(String jsonl)`

## `YaeceReplayHarness` (`class`)

Deterministic offline replay harness that feeds a recorded sequence of `RecordedTick`s through a clean `YaeceEngine` instance for bit-identical JUnit regression verification.

**Key constructors and methods:**

- `List<TacticalRecommendation> replay( SeasonConfig season, AllianceSide alliance, RobotKinematicsSpec kinematics, List...`
