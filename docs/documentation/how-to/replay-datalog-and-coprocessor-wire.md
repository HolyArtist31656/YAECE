---
description: Save what YAECE decided, run it again at home, and connect a second computer.
icon: clock-rotate-left
---

# How do I log, replay and connect a coprocessor?

You need a `YaeceEngine`, as in [How do I run YAECE decisions as commands?](wire-commands-v3-safely.md)

{% stepper %}
{% step %}
### Write decisions to the robot log

`YaeceDataLogSink` writes into the normal WPILib log file (`.wpilog`). It works without a dashboard.

```java
import org.wpilib.system.DataLogManager;
import yaece.replay.YaeceDataLogSink;

YaeceDataLogSink log = new YaeceDataLogSink(DataLogManager.getLog());

// In every tick, after updateAndEvaluate:
log.logTick(engine.getWorldSnapshot(), engine.getLatestRecommendation(), null, 0L);
```

* The third input is the state of your robot. `null` means that all is well.
* The last input is the time in **nanoseconds**. `0` means now.

**Check it:** Open the log file in AdvantageScope. It has 8 entries that start with `yaece/`.

**If it does not work:** If the entries are at the wrong time, you passed seconds or microseconds. Pass `0L`.
{% endstep %}

{% step %}
### Record a match and run it again

Record what goes into the engine. At home, change a setting and see if the decisions get better.

```java
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import yaece.console.PlayMode;
import yaece.ledger.OptimizationObjective;
import yaece.replay.RecordedTick;
import yaece.replay.YaeceInputRecorder;
import yaece.replay.YaeceReplayHarness;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.tactics.RobotKinematicsSpec;

YaeceInputRecorder recorder = new YaeceInputRecorder(); // keeps about 200 s

// In every tick:
recorder.record(
    new RecordedTick(
        now,
        secondsLeft,
        MatchPeriod.TELEOP,
        robotPose3d,
        piecesThisTick,
        robotsThisTick,
        Map.of("fuel_sphere", 2), // pieces in the robot
        PlayMode.OFFENSE,
        DefenseStrategyMode.HIGHEST_THREAT,
        OptimizationObjective.MATCH_POINTS,
        Map.of("hub_active", true)));

// After the match:
recorder.writeJsonLines(file);

// At home:
List<RecordedTick> ticks = YaeceInputRecorder.readJsonLines(file);
var decisions =
    YaeceReplayHarness.replay(
        season, AllianceSide.BLUE, RobotKinematicsSpec.FRC_SWERVE_DEFAULT, ticks);
```

**Check it:** Replay the same file twice. Both lists of decisions are equal.

**If it does not work:** The replay can differ from the real match. The file has no scouting data and no camera frames, and it rounds numbers to 4 decimals.

Do not replay files from YAECE versions before WPILib 2027.1. Their positions start in the Blue corner, and the file does not say so.
{% endstep %}

{% step %}
### Read detections from a coprocessor

```java
engine.enableCoprocessorNtBridge();
```

After this one line, the engine reads detections from NetworkTables in every `updateAndEvaluate`. The [wire protocol](https://github.com/HolyArtist31656/YAECE/blob/main/docs/COPROCESSOR_WIRE_PROTOCOL.md) lists the topics and has a Python example.

**Check it:** Send one piece. It appears in `engine.getWorldSnapshot().gamePieces()`.

**If it does not work:**

* **Nothing arrives**: Detections older than 0.25 s are ignored. The coprocessor has to use the clock of the robot, in seconds.
* **Only some pieces arrive**: A value that is not a number removes that piece, and not the others.
{% endstep %}

{% step %}
### Watch the link

The bridge does not notice a lost coprocessor. Read the frame number yourself:

```java
import yaece.bridges.CoprocessorHealthMonitor;
import yaece.bridges.CoprocessorLinkWatchdog;

CoprocessorHealthMonitor monitor =
    new CoprocessorHealthMonitor(
        new CoprocessorLinkWatchdog(0.25, 0.20),
        0.25, // oldest frame in seconds
        0.05); // how far a frame may be in the future, in seconds
var health = monitor.evaluateFrame(heartbeatSeq, frameTimeSec, now);
```

Subscribe to the topic `/yaece/perception/heartbeatSeq` to get `heartbeatSeq`. If no new frame arrived in a tick, call `monitor.pollWithoutFrame(now)`.

**Check it:** `health.frameAccepted()` is `true`. Send an old frame, and `health.rejectionReason()` tells you why it was refused.

**If it does not work:** If every frame is in the future, the clocks do not match. See the wire protocol.
{% endstep %}
{% endstepper %}
