---
description: Start here to teach your robot what to do next.
icon: hand-wave
---

# Welcome

YAECE helps your robot decide what to do next in a match. It remembers the field, tells you when to shoot, and picks a target. It is for teams that program in Java with WPILib 2027.

## Start here

Do these in order. You need no robot for any of them.

1. [Install YAECE](tutorials/install-yaece.md): Add it to a robot project.
2. [Your first tactical loop](tutorials/first-tactical-loop/README.md): Build a simulated robot that remembers, shoots and defends.

Something went wrong? See [Troubleshooting](tutorials/troubleshooting.md). Not sure if you need this? Read [Why YAECE?](why-yaece.md)

## Solve one task

**On the field**

* [Clear ghost game pieces](how-to/clear-ghost-game-pieces-fov.md)
* [Gate shots on the move](how-to/gate-shots-on-the-move.md)
* [Choose the next game piece](how-to/choose-the-next-game-piece.md)
* [Use scouting data for defense](how-to/configure-3v3-scouting-and-defense.md)
* [Avoid robots and aim a turret while driving](how-to/cbf-safety-and-turret-authority.md)
* [Plan scoring and the endgame](how-to/plan-scoring-and-endgame.md)
* [Track close pieces and full slots](how-to/dense-tracking-jpda-and-slot-occupancy.md)

**In your code**

* [Run YAECE decisions as commands](how-to/wire-commands-v3-safely.md)
* [Log, replay and connect a coprocessor](how-to/replay-datalog-and-coprocessor-wire.md)
* [Limit vision to what the robot can see](how-to/filter-honest-vision-zones.md)

**In the pit**

* [Test the robot before a match](how-to/pit-and-prematch-self-tests.md)
* [Notice lost links and wrong settings](how-to/pickup-watchdog-and-hardware-guards.md)

## Understand the ideas

* [Ghosts and hidden pieces](understanding/fov-negative-clearing-and-occlusion.md)
* [How YAECE decides](understanding/dynamic-shot-gating-and-arbitration.md)
* [Season files and field areas](understanding/season-config-and-composite-zones.md)

## Look something up

* [Defaults and topics](reference/configuration-and-telemetry.md)
* [API reference](../api-reference/README.md): every class and method
