---
description: "Dashboard controls that let your drive team change strategy and report scores."
icon: sliders
---

# yaece.console

Lets people change YAECE from a dashboard during a match, using NetworkTables (**NT4**).

Guide: [How do I use scouting data for defense?](../../documentation/how-to/configure-3v3-scouting-and-defense.md)

* [`YaeceConsoleNtBridge`](#yaececonsolentbridge): The dashboard connection.
* [`ConsoleControlState`](#consolecontrolstate): The current choices.
* [`PlayMode`](#playmode): Offense or defense.

## YaeceConsoleNtBridge

`engine.enableNetworkTablesConsole()` creates one. The engine then polls it in every `updateAndEvaluate`.

* **`new YaeceConsoleNtBridge(season, ledger)`**: Default NT instance, table `yaece/console`.
* **`new YaeceConsoleNtBridge(nt, tablePath, season, ledger)`**: Your own table. Null `nt`, `season` or `ledger` throws.
* **`poll(elapsedMatchSec)`**: Reads the entries, sends new numbers to the `MatchScoreLedger` and publishes scores. Time is in **seconds** since match start.
* **`setPlayMode(mode)`**, **`setDefenseStrategyMode(mode)`**, **`setOptimizationObjective(objective)`**: Change a choice from code. Null throws.
* **`getControlState()`**: The latest choices.
* **`close()`**: Closes the topics.

{% hint style="warning" %}
Creating the bridge resets the choices to their defaults. Enable the console **first**, then call `engine.setPlayMode`. Otherwise the next loop overwrites your mode.
{% endhint %}

### Choices you can edit

Names are under `yaece/console/`.

* **`playMode`** (`string`): Starts as `OFFENSE`.
* **`defenseStrategy`** (`string`): Starts as `AUTO_ADAPTIVE`. Others are `HIGHEST_THREAT` and `ZONE_DEFENSE`.
* **`optimizationObjective`** (`string`): Starts as `MATCH_POINTS`. The other is `RANKING_POINTS`.

Upper or lower case both work. A misspelled value keeps the last good choice.

### Numbers you can report

All start at -1, which means "not set". Negative values are ignored.

* **`observedAllianceScore`** (`double`): Your alliance's scoreboard score.
* **`teammateEstimatedPoints`** (`double`): Points your partners scored.
* **`opponentObservedScore`** (`double`): The other alliance's score.
* **`objectiveCount/<objective id>`** (`int`): Alliance piece count for one objective.
* **`opponentPieceCount/<piece id>`** (`int`): Opponent piece count for one piece type.

The IDs come from your season file.

A number is sent on only when it changes. After a match reset, the dashboard still shows old values. Typing the same number again does nothing.

A negative or `NaN` match time can make the ledger throw.

### Scores it publishes

Names are under `yaece/console/telemetry/`. All are `double`.

* **`reconciledAllianceScore`**: Best estimate of your score.
* **`estimatedOpponentScore`**: Estimate of their score.
* **`projectedFinalMargin`**: Expected final lead.
* **`opponentScoringRatePps`**: Their points per second.

## ConsoleControlState

* **`playMode`** (`PlayMode`): Required.
* **`defenseStrategyMode`** (`DefenseStrategyMode`): Required.
* **`optimizationObjective`** (`OptimizationObjective`): Required.

`DEFAULT` is offense, `AUTO_ADAPTIVE` and `MATCH_POINTS`.

* **`parseOrDefault(enumClass, raw, fallback)`**: Turns text into an enum value. Blank or unknown text gives `fallback`.

## PlayMode

* **`OFFENSE`**: Gather and score.
* **`DEFENSE`**: Block opponents while following pin rules.
