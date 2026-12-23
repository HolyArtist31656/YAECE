---
description: Why the aim limit depends on distance, and how YAECE picks a target.
icon: sliders
---

# How YAECE decides

YAECE answers two questions in every tick. Can we shoot now? And what should we do next? This page explains the ideas behind both.

## Why the aim limit depends on distance

The same angle is a small miss close up and a big miss far away. Suppose the robot is 2 degrees off:

* At 6.0 m, the shot lands 21 cm to the side.
* At 1.5 m, it lands 5 cm to the side.

A fixed limit is wrong somewhere. If it is strict, the driver waits for no reason at close range. If it is loose, far shots miss. So the shot gate uses 10 degrees up to 1.5 m, 2 degrees from 6 m, and a straight line in between.

<figure><img src="../.gitbook/assets/yaece-shot-gate.svg" alt="Line chart. Up to 1.5 m from the goal the robot may be off by 10 degrees. The limit falls in a straight line to 2 degrees at 6 m and stays there."><figcaption><p>Below the line the gate opens. Above it, the robot waits.</p></figcaption></figure>

## Why it waits after a bump

A bump shakes the shooter, and for a moment the position estimate is wrong too. After a bump of more than 0.5 g, the gate stays closed for 0.5 s.

## Why it does not wait forever

A shot that might miss is often better than no shot. So the gate opens after a time limit, even with bad aim: after 1.0 s in teleop and after 0.45 s in autonomous. The code that calls the gate measures the time, so you decide if this rule is used.

## How it picks a target

`EncounterArbiter` compares everything the robot could do. For each option it estimates the points and the time, and takes the option with the most points per second. Then three rules make the choice more sensible:

* **Do not lose a race.** If an opponent reaches a piece more than 0.65 s before you, the piece is not worth it. For a partner the limit is 0.25 s, because two partners should not chase the same piece.
* **Do not change your mind all the time.** A new target has to be 15% better than the current one. In the first 0.35 s it has to be even better.
* **Be early.** If a closed goal opens in 3.5 s or less, the robot already drives there.

{% hint style="info" %}
The arbiter never returns `SHUTTLE`. Only `TacticalCycleArbiter` does. See [How do I choose the next game piece?](../how-to/choose-the-next-game-piece.md)
{% endhint %}

## Who gives way

Two robots drive toward each other. Who moves? `CbfSafetyFilter` uses a simple rule:

* **Partner**: Each robot does half of the work.
* **Opponent**: Your robot does all of it. An opponent will not make room for you.
* **Field part**: Your robot does all of it.

This rule is only in the velocity filter. The arbiter does not use it.

To use the gate, read [How do I gate shots on the move?](../how-to/gate-shots-on-the-move.md)
