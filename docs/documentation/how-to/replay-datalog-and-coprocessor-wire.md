# How do I record .wpilog telemetry, replay logs, and bridge coprocessors over NT4?

Use this guide to log competition telemetry directly to WPILib `.wpilog` files when NT4 is turned off, validate replays in CI, and decode versioned coprocessor perception frames.

## Before you start

This guide assumes you have `YaeceEngine` running (see [Your First Tactical Loop](../tutorials/first-tactical-loop/README.md)). See `docs/COPROCESSOR_WIRE_PROTOCOL.md` for the full NT4 byte/double array schema.

## Wire DataLog recording and coprocessor decoding

{% stepper %}
{% step %}
### Log 50 Hz tactical snapshots directly to `.wpilog` with `YaeceDataLogSink`

`YaeceDataLogSink` writes `egoPose`, `recommendedTarget`, `activeIntent`, `utilityScore`, and `RobotHealthState` directly to WPILib `DataLog` with explicit microsecond timestamps so competition logs keep recording even with high-rate NT4 publishing disabled.

```java
// Fragment: attach YaeceDataLogSink in Robot.java (package first.robot)
import org.wpilib.system.DataLogManager;
import yaece.replay.YaeceDataLogSink;

YaeceDataLogSink logSink = new YaeceDataLogSink(DataLogManager.getLog(), "yaece");
// Each 50 Hz tick: logSink.logTick(snapshot, recommendation, healthState, timestampUs);
```

**Check it:** Confirm `YaeceDataLogSink` accepts explicit `long timestampUs` (microseconds, never raw HAL nanoseconds) and writes all 8 telemetry keys.
{% endstep %}

{% step %}
### Decode versioned NT4 coprocessor frames with `CoprocessorWireCodec`

`CoprocessorWireCodec` enforces `protocolVersion = 1`, checks stride alignment and `Double.isFinite(...)` on every element, and rejects truncated or malformed packets before they reach `FieldWorldModel`.

```java
// Fragment: guard incoming coprocessor frames with CoprocessorWireCodec
import yaece.bridges.CoprocessorWireCodec;

// Validate protocolVersion == 1 and decode double[] pose/piece payloads before ingestion.
```

**Check it:** Feed a truncated array or `Double.NaN` coordinate in a unit test and confirm `CoprocessorWireCodec` drops the corrupt frame cleanly instead of throwing an uncaught exception.
{% endstep %}
{% endstepper %}

## If it did not work

- **NT4 observations appear stale by seconds:** Check your clock domain in `docs/COPROCESSOR_WIRE_PROTOCOL.md`; WPILib 2027 NT4 timestamps are nanoseconds while `Timer.getTimestamp()` is seconds.
- **No camera detections arrive from YALL:** Bridge YALL targets through `YallTargetBridge` (YALL uses yaw positive-right, pitch positive-up).
