---
description: Find weak batteries and reversed encoders before you go to the field.
icon: clipboard-check
---

# How do I test the robot before a match?

There are two tests. The **pit test** moves the robot. The **pre-match test** moves nothing, so you can run it on the field while the robot is disabled.

{% stepper %}
{% step %}
### Run the pit test

{% hint style="danger" %}
The robot moves. Put it on blocks and keep hands away.
{% endhint %}

Write a command for utility mode that moves each mechanism a little and measures it. Then pass in the numbers:

```java
import java.util.List;
import yaece.world.PitActuationSelfTest;
import yaece.world.PitActuationSelfTest.BatteryLoadPulse;
import yaece.world.PitActuationSelfTest.MechanismSample;

var pit =
    PitActuationSelfTest.evaluate(
        List.of(
            new MechanismSample(
                "Flywheel",
                0.25, // motor output, from -1 to 1
                12.0, // how far the encoder moved
                5.0, // smallest movement that is good
                18.0, // highest current in amps
                40.0), // current that is too high
            new MechanismSample("Hood", -0.15, -4.2, 2.0, 8.0, 25.0)),
        new BatteryLoadPulse(
            12.8, // volts at rest
            11.9, // volts under load
            60.0)); // amps under load
```

It computes the internal resistance of the battery. A weak battery has a high one. This example gives 0.015 ohm. Above 0.025 is a warning, and above 0.040 fails.

**Check it:** `pit.isPitReady()` is `true`. Reverse the sign of one encoder value, and it is `false`.

**If it does not work:**

* **The battery fails with `Invalid load pulse data`**: The load has to be more than 1 A.
* **It passes, but nothing moved**: The list is empty. An empty list passes.
{% endstep %}

{% step %}
### Run the pre-match test

This one uses the objects from [How do I notice lost links and wrong settings?](pickup-watchdog-and-hardware-guards.md)

```java
import yaece.world.PreMatchSelfTest;
import yaece.world.PreMatchSelfTest.Inputs;
import yaece.world.PreMatchSelfTest.Report;

PreMatchSelfTest preMatch = new PreMatchSelfTest(chassis, link, cameras);
Report report =
    preMatch.evaluate(
        new Inputs(
            batteryVolts,
            fmsAttached, // connected to the field
            usingPracticeSettings,
            "field-map-v3", // the field map you expect
            loadedFieldMap, // the field map on the coprocessor
            plannedStartPose,
            robotPose,
            offsetsReadFromEncoders,
            now));
```

It fails if:

* the battery is below 11.8 V (a warning below 12.3 V)
* the robot is more than 0.5 m or 10 degrees away from its start
* practice settings are on and the robot is connected to the field
* an encoder offset is wrong, a camera failed, or the coprocessor is gone

A different field map is only a warning.

**Check it:** Move the robot 1 m away from its start. `report.isGoForMatch()` is `false`.

**If it does not work:** Print `report.items()`. Each item has a name, a level and a detail.
{% endstep %}

{% step %}
### Show the result to the drive team

```java
for (var item : report.items()) {
  System.out.println(item.severity() + " " + item.name() + ": " + item.detail());
}
```

Better: show `report.isGoForMatch()` as a large green or red box on your dashboard.

**Check it:** Every line starts with `PASS`, `WARN` or `FAIL`.

**If it does not work:** If the coprocessor always fails, the watchdog has never received a frame.
{% endstep %}
{% endstepper %}

{% hint style="warning" %}
Check your inputs. A start pose of `NaN` passes the pre-match test.
{% endhint %}
