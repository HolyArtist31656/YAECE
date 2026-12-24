---
description: What to check when the build fails or the robot decides strangely.
icon: screwdriver-wrench
---

# Troubleshooting

Find what you see, then work down its list. The first check is the most likely cause.

## It does not build

**`Could not find io.github.holyartist31656.yaece:yaece-commands3`**

* Open `vendordeps/yaece_commands3.json`. If the `groupId` is `publishing`, delete the file and [install YAECE again](install-yaece.md).
* If the `groupId` is right, [build YAECE yourself](install-yaece.md#build-yaece-yourself).

**`package yaece... does not exist`**

* The vendordep is missing. See [Install YAECE](install-yaece.md).

**`package org.wpilib.command3 does not exist`**

* Install the WPILib library for Commands v3.

**`Missing call to coroutine.yield() inside loop`**

* A loop in a command has to call `coroutine.yield()`. Without it, the whole robot stops.

**`cannot find symbol: method getFPGATimestamp()`**

* That was the name before 2027. Use `Timer.getTimestamp()` from `org.wpilib.system.Timer`.

## It crashes at the start

**`Classpath season resource not found`**

* The path has to start with `/`, as in `/yaece/seasons/sample_2027_template.json`.
* For your own file, use `SeasonConfig.fromFile(...)`.

**`SeasonConfigException`**

* The season file has a mistake. The message lists the problems.

## The robot sees no game pieces

* The class number of the camera is not in the season file. YAECE ignores unknown numbers without a message.
* The detection is more than 0.25 s old, or its time is not in seconds.
* The piece is outside the field. Check if the position is relative to the robot or to the field.
* Your positions start in the Blue corner. They have to start at the center of the field, as in WPILib 2027.1.

## Ghost pieces stay

* Report frames without pieces too, with `recordEmptyCameraObservation(...)`.
* The piece is farther away than the farthest distance of the camera.
* A robot stands between the camera and the piece.
* You use `YaeceEngine`. It has no method for camera frames. Use `FieldWorldModel`.

## Real pieces disappear

* The farthest distance of the camera is too long. Use a distance at which it finds every piece.
* The camera is unplugged, but your code still reports empty frames.
* A field part hides the piece. YAECE only knows about robots.

## The shot gate never opens

Print `result.reason()` first.

* **`Outside dynamic gate`**: The robot is too fast, badly aimed, or in the wrong place. The default speed limit is 0.20 m/s. See [How do I gate shots on the move?](../how-to/gate-shots-on-the-move.md)
* **`Waiting on fresh vision`**: The newest camera pose is more than 0.10 s old.
* **`Post-bump hold active`**: The bump limit is too low, or the acceleration is in m/s^2. It has to be in g.
* The second input has to be the place of the robot, and not the goal.

## The shot gate opens with bad aim

* The robot waited too long. The gate opens after 1.0 s in teleop and 0.45 s in autonomous. Pass `0.0` as the wait time to turn this off.

## All opponents count the same

* The robots are not bound to teams. Call `bindTrackToTeam(trackId, team)`.
* That team has no profile. `bindTrackToTeam` then returns `false`.

## The robot changes its target all the time

* Each camera reports the same piece at a different place. Check where the cameras are mounted.
* Your code creates a new `YaeceEngine` in every tick. Create it once.

Still stuck? Open an issue on [GitHub](https://github.com/HolyArtist31656/YAECE/issues). Add the output of `YaeceDiagnostic.printReport(season, engine, null)`.
