# YAECE Coprocessor NT4 Wire Protocol (v1)

Any external coprocessor (Orange Pi 5 Pro, Jetson Orin Nano Super, OAK-D, RealSense, or USB 3.0 2D/3D LiDAR node) can stream 6-DoF game pieces, LiDAR bumper clusters, and multi-camera bumper bearings directly into YAECE with **zero custom Java code** by calling `engine.enableCoprocessorNtBridge()`.

## Protocol Version & Clock Domain Contract

* **Protocol Version Topic:** `yaece/perception/protocolVersion` (`int`, published by `Coprocessor6DoFNtBridge` with value `1`). Coprocessors should verify or publish `1` before streaming arrays.
* **Clock Domain (`timestampSec`):** All `timestampSec` values MUST be expressed in the **WPILib NT4 server / `Timer.getTimestamp()` monotonic clock domain (seconds)** - in `pyntcore`, compute `ntcore._now() * 1e-6` minus capture/pipeline latency (never raw Linux `time.time()` epoch time or unsynchronized coprocessor uptime).
* **Malformed, Truncated, & Non-Finite Frames:** `CoprocessorWireCodec` validates every element in each stride with `Double.isFinite(...)`. Any record containing `NaN`, `±Infinity`, negative `classId`, or negative `timestampSec` is dropped silently without throwing in `robotPeriodic()`, and any trailing elements shorter than a full stride are ignored.

## NetworkTables 4 Topics (`yaece/perception/*`)

* **`yaece/perception/protocolVersion`** - Type: `int`; Stride: 1; Layout per Element: `1` (wire protocol schema version)
* **`yaece/perception/pieces6dof`** - Type: `double[]`; Stride: 11; Layout per Element: `[classId, x, y, z, rollRad, pitchRad, yawRad, posConf, orientConf, frameFlag(0=FIELD,1=ROBOT), timestampSec]`
* **`yaece/perception/lidarClusters`** - Type: `double[]`; Stride: 5; Layout per Element: `[centerXMeters, centerYMeters, widthMeters, confidence, timestampSec]`
* **`yaece/perception/cameraBearings`** - Type: `double[]`; Stride: 5; Layout per Element: `[bearingRad, affFlag(0=UNKNOWN,1=ALLY,2=OPPONENT), confidence, estRangeMeters, timestampSec]`

## Example Python Coprocessor Publisher (`pyntcore`)

```python
import ntcore

inst = ntcore.NetworkTableInstance.getDefault()
inst.startClient4("yaece-vision-node")
inst.setServerTeam(2181)

table = inst.getTable("yaece/perception")
ver_pub = table.getIntegerTopic("protocolVersion").publish()
pieces_pub = table.getDoubleArrayTopic("pieces6dof").publish()
lidar_pub = table.getDoubleArrayTopic("lidarClusters").publish()
bearings_pub = table.getDoubleArrayTopic("cameraBearings").publish()

ver_pub.set(1)
now_sec = ntcore._now() * 1e-6

# Publish one 6-DoF game piece in robot frame (frameFlag=1)
pieces_pub.set([0, 1.85, -0.30, 0.06, 0.0, 0.0, 0.785, 0.94, 0.90, 1, now_sec])
# Publish one 2D LiDAR bumper cluster + matching opponent camera bearing
lidar_pub.set([2.40, 0.20, 0.85, 0.92, now_sec])
bearings_pub.set([0.08, 2, 0.95, 2.45, now_sec])
```

## Coprocessor Heartbeat & Clock-Skew Guard (Waypoint C)

- **Heartbeat Topic:** `yaece/perception/heartbeatSeq` (`int`, monotonically incrementing per published frame).
- **Robot-Side Guard:** Pair `Coprocessor6DoFNtBridge` with `CoprocessorHealthMonitor` (wrapping `CoprocessorLinkWatchdog`) to reject stale frames, future-skewed timestamps, and out-of-order sequence numbers while tracking packet loss ratio in 50 to 250 Hz loops.
