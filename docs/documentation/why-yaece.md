---
description: Three match problems, and what YAECE does about them.
icon: circle-question
---

# Why YAECE?

A robot can drive and shoot well and still lose points, because it does the wrong thing at the wrong time. YAECE helps with three common cases.

## The piece is already gone

Your camera saw a piece three seconds ago. An opponent took it. Your robot still drives there.

YAECE deletes a piece from memory when a camera looks at its place and does not see it. A piece behind another robot stays, because the camera cannot see that place. [More about ghosts](understanding/fov-negative-clearing-and-occlusion.md)

## The shot goes off right after a hit

A defender hits your robot while it shoots, and the shot misses. Or the aim limit is so strict that the driver waits in front of the goal.

The shot gate waits for half a second after a bump. It allows more aim error close to the goal and less far away. [More about decisions](understanding/dynamic-shot-gating-and-arbitration.md)

## The defender follows the wrong robot

Your defender blocks the closest opponent, while the best scorer of the other alliance is free.

YAECE compares all opponents that it sees. It uses your scouting data and stays out of the way of your partners. [How to set this up](how-to/configure-3v3-scouting-and-defense.md)

## What YAECE is not

* **Not a drivetrain library.** It tells you where to go. Your code drives there, for example with [YAGSL](https://github.com/Yet-Another-Software-Suite/YAGSL) or PathPlanner.
* **Not a camera library.** It takes detections from any camera.
* **Not a mechanism library.** Use [YAMS](https://yams.yassrobotics.com) for arms, elevators and shooters.
* **Not a simulator.** It works with one, and you can test it without a robot.

It needs only WPILib 2027, and you can use one part of it without the others.

## Is it ready?

It is an alpha version for WPILib `2027.1-1.0-beta`. Names can still change. Test it in simulation and on a practice field before you use it in a match.

[Install YAECE](tutorials/install-yaece.md) is the first step.
