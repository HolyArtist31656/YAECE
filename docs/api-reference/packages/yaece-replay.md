---
description: "Records what YAECE saw, logs what it decided, and replays it later."
icon: clock-rotate-left
---

# yaece.replay

**Replay** means running recorded inputs through the code again on a laptop.

Guide: [How do I log, replay and connect a coprocessor?](../../documentation/how-to/replay-datalog-and-coprocessor-wire.md)

* [`YaeceDataLogSink`](#yaecedatalogsink): Writes decisions to a `.wpilog` file.
* [`YaeceInputRecorder`](#yaeceinputrecorder): Saves inputs as text lines.
* [`RecordedTick`](#recordedtick): The inputs of one loop.
* [`YaeceReplayHarness`](#yaecereplayharness): Runs ticks again.

## YaeceDataLogSink

Writes to a WPILib `DataLog` without using NetworkTables.

* **`new YaeceDataLogSink(log)`**: Names start with `yaece`.
* **`new YaeceDataLogSink(log, prefix)`**: Your own prefix. Null or blank means `yaece`. A null `log` throws.
* **`logTick(world, rec, health, timestampNs)`**: Writes one set of values. Null `world` or `rec` throws. Null `health` means nominal.

**Entries** (shown with the default prefix)

* **`yaece/egoPose`** (`struct:Pose3d`)
* **`yaece/recommendedTarget`** (`struct:Pose3d`)
* **`yaece/activeIntent`** (`string`)
* **`yaece/activeTargetId`** (`string`)
* **`yaece/utilityScore`** (`double`)
* **`yaece/odometryConfidence`** (`double`)
* **`yaece/maxSpeedThrottleFactor`** (`double`)
* **`yaece/pinBackoffRequired`** (`boolean`)

{% hint style="warning" %}
**Pass nanoseconds, or 0 for "now".** The number goes straight to `DataLog`, which expects nanoseconds in WPILib 2027 alpha 8. Microseconds would place data at the wrong time.
{% endhint %}

## YaeceInputRecorder

Keeps recent ticks in memory and saves them as **JSONL**: one JSON object per line.

* **`new YaeceInputRecorder()`**: Keeps 10,000 ticks, about 200 s at 50 loops per second.
* **`new YaeceInputRecorder(maxTicks)`**: Less than 1 throws.
* **`record(tick)`**: Adds a tick. When full, the oldest is dropped. Null throws.
* **`getTicks()`**: A copy of the ticks.
* **`clear()`**: Removes them.
* **`toJsonLines()`**: All ticks as text.
* **`writeJsonLines(outputFile)`**: Saves a UTF-8 file.
* **`readJsonLines(inputFile)`**: Loads a file.
* **`parseJsonLines(jsonl)`**: Reads text. Null or blank gives an empty list. A broken line throws.

Numbers are saved with 4 decimals, so times are rounded to 0.0001 s. A `NaN` value makes a line that cannot be read back.

Positions start at the field center. The file does not store which origin it uses. Files recorded with a Blue corner origin load without an error, but their positions are wrong.

## RecordedTick

* **`fpgaTimestampSec`** (`double`): Loop time in seconds.
* **`matchTimeRemainingSec`** (`double`): Seconds left.
* **`period`** (`MatchPeriod`): Match phase.
* **`egoPose3d`** (`Pose3d`): Your pose.
* **`gamePieces`** (`List<GamePieceObservation6DoF>`): Piece detections. Their times are in seconds.
* **`robots`** (`List<RobotObservation>`): Robot detections. Their times are in seconds.
* **`heldCountsByPieceId`** (`Map<String, Integer>`): Pieces you hold.
* **`playMode`** (`PlayMode`): Offense or defense.
* **`defenseStrategyMode`** (`DefenseStrategyMode`): Defense style.
* **`optimizationObjective`** (`OptimizationObjective`): Scoring goal.
* **`dynamicKeyActiveStates`** (`Map<String, Boolean>`): Season on/off flags.

Null lists and maps become empty. All are copied.

## YaeceReplayHarness

* **`replay(season, alliance, kinematics, ticks)`**: Builds a new engine, runs each tick in order and returns one recommendation per tick. Null arguments throw.

Replay assumes your mechanism is always ready to score and to intake. It does not restore everything.

* Score records and console counts
* Scouting data
* Dynamic multipliers, bonus points and timers
* Camera frames used for clearing ghost pieces

So results can differ from the real match when those mattered.
