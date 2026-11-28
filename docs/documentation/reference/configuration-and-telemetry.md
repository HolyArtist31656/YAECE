---
icon: table
---

# Configuration, Telemetry & Troubleshooting

## `DynamicGateConfig` defaults

| Parameter | Default | Purpose |
| --- | --- | --- |
| `minHeadingToleranceDeg` | `2.0°` | Tight aim band at `farRangeMeters` |
| `maxHeadingToleranceDeg` | `10.0°` | Fast-fire aim band at `closeRangeMeters` |
| `closeRangeMeters` | `1.5 m` | Distance where max tolerance applies |
| `farRangeMeters` | `6.0 m` | Distance where min tolerance applies |
| `bumpAccelThresholdG` | `0.5 g` | Chassis acceleration spike that triggers a hold |
| `postBumpHoldSec` | `0.5 s` | Settle time after a bump before firing |
| `autoMaxHoldTimeoutSec` | `1.5 s` | Safety cap so auto never stalls waiting on a gate |

## Common troubleshooting

* **Ghost pieces aren't clearing when nothing is in front of the camera?** Make sure you call `recordEmptyCameraObservation(camSpec, nowSec)` when your vision pipeline returns an empty frame (not just when it sees ≥1 piece).
* **Shot gate stays false after a bump in unit tests?** Pass advancing `nowSec` timestamps (e.g., `bumpTime + 0.55 s`) into `evaluateDynamic(...)`.
