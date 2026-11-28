---
icon: stopwatch
---

# How do I gate shots on the move after a bump?

**Goal:** Fire quickly at close range, demand tight aim from across the field, and pause automatically for `0.5 s` whenever a defender or cable protector jolts your robot.

<figure><img src="../.gitbook/assets/yaece-dynamic-shot-gate.png" alt="Distance-scaled aim tolerance curve and post-bump hold timeline"><figcaption><p>Left: Close shots allow up to 10° error while long shots tighten smoothly to 2°. Right: A 2.4 g impact immediately triggers a 0.5 s hold and clears cleanly once settled.</p></figcaption></figure>

{% code title="CustomDynamicGateConfig.java" %}
```java
import yaece.tactics.ShotReadinessGate.DynamicGateConfig;

DynamicGateConfig dynamicCfg = new DynamicGateConfig(
    2.0,   // minHeadingToleranceDeg (at far range)
    10.0,  // maxHeadingToleranceDeg (at close range)
    1.5,   // closeRangeMeters
    6.0,   // farRangeMeters
    0.5,   // bumpAccelThresholdG (triggers post-bump hold)
    0.5,   // postBumpHoldSec
    1.5    // autoMaxHoldTimeoutSec (never stall auto forever)
);
```
{% endcode %}

{% hint style="warning" %}
**AdvantageKit Replayability:** Notice that `recordChassisAccelerationG(accelG, nowSec)` and `evaluateDynamic(...)` take `nowSec` explicitly instead of calling `Timer.getTimestamp()` internally — so offline log replay produces bit-exact identical `readyToScore()` decisions!
{% endhint %}
