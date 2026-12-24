# Coprocessor wire protocol (version 1)

A **coprocessor** is a second computer on the robot, often for cameras. This page describes how it sends detections to YAECE over NetworkTables (NT4), the WPILib system for sharing values.

On the robot you need one line:

```java
engine.enableCoprocessorNtBridge();
```

## Topics

All topics start with `/yaece/perception/`. The arrays are of type `double[]`. One array can hold several detections, one after the other.

**`pieces6dof`**: Game pieces, 11 numbers each:

1. Class number, the `visionClassId` in the season file
2. x, y, z in meters (3 numbers)
3. Roll, pitch, yaw in radians (3 numbers)
4. Confidence of the position, from 0 to 1
5. Confidence of the rotation, from 0 to 1
6. Frame: `0` if the position is on the field, `1` if it is relative to the robot
7. Time in seconds

Field positions (`0`) start at the **center** of the field, as in WPILib 2027.1. X points toward the Blue wall. The message does not say which origin was used, so a coprocessor that still starts in the Blue corner gives wrong positions without an error.

**`lidarClusters`**: Things that a LiDAR sees, 5 numbers each:

1. x and y in meters, relative to the robot (2 numbers)
2. Width in meters
3. Confidence, from 0 to 1
4. Time in seconds

**`cameraBearings`**: Directions in which a camera sees a robot, 5 numbers each:

1. Direction in radians. Left is positive.
2. Who it is: `0` unknown, `1` ally, `2` opponent
3. Confidence, from 0 to 1
4. Estimated distance in meters, or `0`
5. Time in seconds

**`protocolVersion`** (`int`): The robot publishes `1`. Stop and show an error if your program expects another number.

**`heartbeatSeq`** (`int`): A number that goes up by one with each frame. The bridge does not read it. See [Watch the link](#watch-the-link).

## Time

This is the most common mistake. Every time has to be:

* on the clock of the **robot**
* in **seconds**
* the time when the picture was **taken**

NetworkTables 2027 counts in **nanoseconds**. Add the offset between the two computers, multiply by `1e-9`, and subtract the delay of your camera. Do not use `time.time()`.

`FieldWorldModel` ignores detections that are more than 0.25 s old.

## Python example

This was tested with `pyntcore 2027.0.0a8`. Older versions use other method names.

```python
import time

import ntcore

TEAM = "9999"  # your team number
CAMERA_DELAY_SEC = 0.030  # measure this for your camera

tables = ntcore.NetworkTableInstance.get_default()
tables.set_server_team(TEAM)
tables.start_client("yaece-vision")

perception = tables.get_table("yaece/perception")
pieces = perception.get_double_array_topic("pieces6dof").publish()
heartbeat = perception.get_integer_topic("heartbeatSeq").publish()

frame = 0
while True:
    offset = tables.get_server_time_offset()
    if offset is not None:  # None until the robot is connected
        taken_at = (ntcore._now() + offset) * 1e-9 - CAMERA_DELAY_SEC
        # One piece of class 1: 1.85 m in front of the robot and 0.30 m to the right.
        pieces.set([1, 1.85, -0.30, 0.12, 0.0, 0.0, 0.0, 0.94, 0.0, 1, taken_at])
        frame += 1
        heartbeat.set(frame)
        tables.flush()
    time.sleep(0.02)
```

**Check it:** Run the robot code in simulation. Use `tables.set_server("127.0.0.1")` in place of `set_server_team(TEAM)`. The piece appears in `engine.getWorldSnapshot().gamePieces()`.

**If it does not work:**

* **No piece**: The class number is not in your season file, or the piece is outside the field.
* **The piece comes and goes**: The time is wrong. Print `taken_at` and compare it with `Timer.getTimestamp()` on the robot.

## Bad data

YAECE never crashes on a bad array. It skips a detection if:

* one of its numbers is `NaN` or infinite
* its class number or time is negative
* its width is 0 or less

It ignores numbers at the end that do not fill a whole detection.

## Watch the link

The bridge reads the newest array in every tick, also if the coprocessor is gone. To notice that, subscribe to `heartbeatSeq` and pass it to a `CoprocessorHealthMonitor`. [How do I log, replay and connect a coprocessor?](documentation/how-to/replay-datalog-and-coprocessor-wire.md#watch-the-link) has the code.
