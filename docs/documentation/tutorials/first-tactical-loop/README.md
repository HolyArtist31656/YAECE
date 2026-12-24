---
description: Simulate a robot that remembers the field and decides what to do.
icon: brain
---

# Your first tactical loop

In this tutorial you write one file, `Robot.java`. At the end, a simulated robot does four things:

* It remembers where a ball is, and forgets it when the ball is gone.
* It pauses the feeder after a bump.
* It decides which opponent to block.
* It shows all of this in AdvantageScope.

You need no real robot. The robot, the ball and the opponents are made up.

<figure><img src="../../.gitbook/assets/yaece-tactical-loop.svg" alt="Four boxes in a loop. One, your sensors: robot position, pieces, other robots. Two, the world model remembers the field. Three, decisions: what should we do next, can we shoot now. Four, your commands drive, collect, shoot or defend."><figcaption><p>What happens in every tick. You build boxes 2 and 3, and a small part of 4.</p></figcaption></figure>

## Words you will see

* **Tick**: One pass through your robot code. WPILib runs one every 20 ms.
* **Pose**: A position together with a direction. A `Pose3d` has x, y and z in meters, and a rotation.
* **World model**: The part of YAECE that remembers where things are.
* **Snapshot**: What the world model knows in one tick. It never changes, so all of your code sees the same field.

X and y start at the center of the field. X points toward the Blue wall. If you stand at the Blue wall and look at the field, y points to the right.

## The steps

1. [Remember a ball](step-1-world-model-and-season.md)
2. [Forget a ball that is gone](step-2-vision-and-fov-clearing.md)
3. [Shoot only when it is safe](step-3-dynamic-shot-gate.md)
4. [Choose who to block](step-4-scouting-and-defense.md)

## Before you start

* [Install YAECE](../install-yaece.md) in a new Timed Robot project.
* You should know basic Java: classes, methods and `if`.
