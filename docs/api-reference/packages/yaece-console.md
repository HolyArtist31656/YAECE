---
description: "Dashboard controls that let your drive team change strategy and report scores."
icon: sliders
---

# yaece.console

Lets people change YAECE from a dashboard during a match, using NetworkTables (**NT4**).

Guide: [How do I use scouting data for defense?](../../documentation/how-to/configure-3v3-scouting-and-defense.md)

* [`YaeceConsoleNtBridge`](#yaececonsolentbridge): The dashboard connection.
* [`ConsoleControlState`](#consolecontrolstate): The current choices.
* [`AllianceSlot`](#allianceslot): The six station slots (`red1` through `blue3`).
* [`PlayMode`](#playmode): Offense or defense.

## YaeceConsoleNtBridge

`engine.enableNetworkTablesConsole()` creates one. The engine then polls it in every `updateAndEvaluate`.

* **`new YaeceConsoleNtBridge(season, ledger)`**: Default NT instance, table `yaece/console`.
* **`new YaeceConsoleNtBridge(nt, tablePath, season, ledger)`**: Your own table. Null `nt`, `season` or `ledger` throws.
* **`poll(elapsedMatchSec)`**: Reads the entries, sends new numbers to the `MatchScoreLedger` and publishes scores. Time is in **seconds** since match start.
* **`setPlayMode(mode)`**, **`setDefenseStrategyMode(mode)`**, **`setOptimizationObjective(objective)`**: Change a choice from code. Null throws.
* **`setSlotDns(slot, dns)`**, **`setSlotParticipating(slot, participating)`**, **`setTeamParticipating(teamNumber, participating)`**: Change a station slot or bound team's DNS state from code and push it to NT4.
* **`bindScoutingRegistry(registry)`**, **`bindMatchSchedule(match, registry)`**, **`bindMatchRoster(ourAlliance, roster, registry)`**, **`bindSlotTeams(slotTeams)`**: Map alliance slots to team numbers and seed `yaece/console/dns/*` from pre-match participation flags.
* **`bindDisabledRobotDetector(detector)`**, **`setDnsChangeListener(listener)`**: Forward live DNS toggle changes to fault detection or a callback.
* **`getControlState()`**: The latest choices and per-slot DNS toggles.
* **`close()`**, **`isClosed()`**: Closes the topics once and checks whether the bridge is closed.

{% hint style="warning" %}
Creating the bridge resets the choices to their defaults. Enable the console **first**, then call `engine.setPlayMode`. Otherwise the next loop overwrites your mode.
{% endhint %}

### Choices you can edit

Names are under `yaece/console/`.

* **`playMode`** (`string`): Starts as `OFFENSE`.
* **`defenseStrategy`** (`string`): Starts as `AUTO_ADAPTIVE`. Others are `HIGHEST_THREAT` and `ZONE_DEFENSE`.
* **`optimizationObjective`** (`string`): Starts as `MATCH_POINTS`. The other is `RANKING_POINTS`.
* **`dns/red1`**, **`dns/red2`**, **`dns/red3`**, **`dns/blue1`**, **`dns/blue2`**, **`dns/blue3`** (`boolean`): Pre-match ACTIVE / DNS toggles per alliance station. Starts as `false` (ACTIVE). Set to `true` when a robot is DNS.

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
* **`dnsBySlot`** (`Map<AllianceSlot, Boolean>`): Per-slot DNS flags. Missing slots default to `false` (ACTIVE).

`DEFAULT` is offense, `AUTO_ADAPTIVE`, `MATCH_POINTS`, and all six slots active.

* **`isSlotDns(slot)`**, **`isSlotParticipating(slot)`**: Check one station slot.
* **`dnsSlots()`**, **`activeRobotCount(alliance)`**, **`hasAnyDns()`**, **`withSlotDns(slot, dns)`**: Inspect or update slot DNS flags.
* **`parseOrDefault(enumClass, raw, fallback)`**: Turns text into an enum value. Blank or unknown text gives `fallback`.

## AllianceSlot

The six FMS station slots: `RED_1` (`red1`), `RED_2` (`red2`), `RED_3` (`red3`), `BLUE_1` (`blue1`), `BLUE_2` (`blue2`), and `BLUE_3` (`blue3`).

* **`alliance()`**, **`station()`**, **`ntKey()`**: Alliance side, station index (1 to 3), and NT4 key.
* **`forAlliance(alliance)`**, **`of(alliance, station)`**, **`fromNtKey(raw)`**: Look up slots.

## PlayMode

* **`OFFENSE`**: Gather and score.
* **`DEFENSE`**: Block opponents while following pin rules.
