---
description: Every public class and method, sorted by package.
icon: terminal
---

# API reference

Look up a class or a method here. To learn YAECE from the start, read [Install YAECE](../documentation/tutorials/install-yaece.md).

These pages describe the newest code. The [changelog](../changelog/README.md) lists what is not in a release yet.

## Start here

* [`yaece.world`](packages/yaece-world.md): Remember your robot, game pieces and other robots. Also self-tests.
* [`yaece.tactics`](packages/yaece-tactics.md): Choose the next action, plan the drive and decide when to shoot.
* [`yaece.season`](packages/yaece-season.md): Load the field, pieces, scoring and rules from a JSON file.
* [`yaece.commands3`](packages/yaece-commands3.md): Run recommendations as WPILib commands.

## Connect your robot

* [`yaece.perception`](packages/yaece-perception.md): Turn detections into field positions.
* [`yaece.bridges`](packages/yaece-bridges.md): Connect coprocessors, cameras, swerve drives, simulators and dashboards.
* [`yaece.console`](packages/yaece-console.md): Dashboard controls for your drive team.
* [`yaece.replay`](packages/yaece-replay.md): Log decisions and replay them later.

## Strategy and scouting

* [`yaece.scouting`](packages/yaece-scouting.md): Describe other robots and sync event data in the pit.
* [`yaece.ledger`](packages/yaece-ledger.md): Estimate both scores and pick a defense style.
* [`yaece.strategy`](packages/yaece-strategy.md): Slot choice, timing, endgame and teamwork.

## Aiming and driving

* [`yaece.ballistics`](packages/yaece-ballistics.md): Shooter tables, arc math and turret aiming.
* [`yaece.control`](packages/yaece-control.md): Limit the speed near obstacles and pick a side to pass on.
* [`yaece.navigation`](packages/yaece-navigation.md): Decide when to move on to the next waypoint.

## Helpers

* [`yaece.json`](packages/yaece-json.md): The JSON reader inside YAECE.
* [`yaece.util`](packages/yaece-util.md): Check how long the robot takes to start, and record brownouts.

## How to read a page

* A line like **`step(nowSec)`** is a method. The words in brackets are the names of its inputs.
* A name without brackets, like **`trackId`**, is a value of a Java `record`. Read it with `robot.trackId()`.
* Names show the unit: `Meters`, `Rad` for radians, `Mps` for meters per second, `Sec` for seconds.
* Times are in seconds, from `Timer.getTimestamp()`, unless the page says otherwise.

The generated [Javadoc](https://holyartist31656.github.io/YAECE/javadoc/) shows the exact Java types.
