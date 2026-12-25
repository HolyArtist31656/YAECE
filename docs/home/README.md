---
description: Help your robot decide what to do next in a match.
icon: house
---

# YAECE

**Yet Another Encounter Control Engine.** Help your robot decide what to do next in a match.

YAECE is an open-source Java library for FRC teams on WPILib 2027. Your code tells it what the robot and its cameras see. It remembers the field, tells you when to shoot, and picks the next target. Your code still does the driving and the shooting.

<figure><img src=".gitbook/assets/yaece-tactical-loop.svg" alt="Four boxes in a loop. One, your sensors: robot position, pieces, other robots. Two, the world model remembers the field. Three, decisions: what should we do next, can we shoot now. Four, your commands drive, collect, shoot or defend."><figcaption><p>What happens in every robot loop.</p></figcaption></figure>

## Why YAECE?

* **No ghost pieces**: When a camera looks at a spot and the piece is gone, YAECE forgets it.
* **Fewer missed shots**: The shot gate waits after a hit and checks the aim.
* **Better targets**: It skips pieces that another robot will reach first.
* **Smarter defense**: It uses your scouting data to choose who to block.
* **Any robot, any camera**: It needs only WPILib.
* **Testable at home**: The same inputs give the same decisions.

## Start here

* [Install YAECE](../documentation/tutorials/install-yaece.md): Add it to a robot project.
* [Your first tactical loop](../documentation/tutorials/first-tactical-loop/README.md): Build a simulated robot that remembers, shoots and defends.
* [Documentation](../documentation/README.md): Tutorials, how-to guides and explanations.
* [API reference](../api-reference/README.md): Every class and method.
* [Changelog](../changelog/README.md): What is new.

{% hint style="warning" %}
YAECE is an alpha version for WPILib `2027.1-1.0-beta`. Names can still change. Test it in simulation and on a practice field before you use it in a match.
{% endhint %}

## Get help or take part

Ask questions and report bugs on [GitHub](https://github.com/HolyArtist31656/YAECE/issues). To change YAECE itself, read [Contributing to YAECE](https://github.com/HolyArtist31656/YAECE/blob/main/CONTRIBUTING.md).

YAECE belongs to [Yet Another Software Suite](https://github.com/Yet-Another-Software-Suite), like the mechanism library YAMS. Its license is LGPL-3.0-or-later.
