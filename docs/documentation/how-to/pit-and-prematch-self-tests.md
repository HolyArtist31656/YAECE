# How do I run disabled pre-match and Test-mode pit actuation self-tests?

Use this guide to catch hardware swaps, inverted encoders, weak batteries, and misaligned autonomous starting poses before a match begins.

## Before you start

This guide assumes `yaece-commands3` (or `yaece-core`) is installed (see [Install YAECE](../tutorials/install-yaece.md)). Never actuate mechanisms during disabled `PreMatchSelfTest`; run `PitActuationSelfTest` only in pit Test/Utility mode with clear eyes on the robot.

## Wire both self-test suites

{% stepper %}
{% step %}
### Run non-actuating disabled checks with `PreMatchSelfTest`

`PreMatchSelfTest` evaluates `HardwareStampedParams` CANcoder magnet offsets (`0.001 rot`), `CoprocessorLinkWatchdog`, `ShadowPoseComparator` (`> 6 deg` WARN, `> 15 deg` FAIL), battery voltage (`< 11.8 V` FAIL, `< 12.3 V` WARN), auto start-pose alignment (`0.5 m` / `10 deg`), FMS practice-profile lockout, and field-map hash parity.

```java
// Fragment: evaluate pre-match GO/NO-GO in disabledPeriodic() (package first.robot)
import java.util.Map;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.world.HardwareStampedParams;
import yaece.world.PreMatchSelfTest;
import yaece.world.PreMatchSelfTest.Inputs;
import yaece.world.PreMatchSelfTest.Report;
import yaece.world.ShadowPoseComparator;

HardwareStampedParams hw =
    new HardwareStampedParams("comp-2027", Map.of("FL", 0.250, "FR", -0.125), 0.001);
CoprocessorLinkWatchdog wd = new CoprocessorLinkWatchdog(0.25, 0.20);
ShadowPoseComparator cmp = new ShadowPoseComparator();
PreMatchSelfTest preMatch = new PreMatchSelfTest(hw, wd, cmp);

Pose2d start = new Pose2d(2.0, 4.0, new Rotation2d());
Report report =
    preMatch.evaluate(
        new Inputs(
            12.6,
            true,
            false,
            "rebuilt-2027-hash",
            "rebuilt-2027-hash",
            start,
            start,
            Map.of("FL", 0.2501, "FR", -0.1250),
            1.02));
```

**Check it:** Confirm `report.isGoForMatch()` is `true` when nominal and drops to `false` if battery voltage dips below `11.8 V` or the practice profile is active with FMS connected.
{% endstep %}

{% step %}
### Run pit actuation and battery `R_int` checks with `PitActuationSelfTest`

In pit Test/Utility mode, pulse each mechanism briefly at low duty cycle and pass the measured encoder delta, peak current, and a battery load-pulse sample (`R_int = (V_rest - V_load) / I_load`) into `PitActuationSelfTest.evaluate(...)`.

```java
// Fragment: evaluate pit actuation and battery internal resistance
import java.util.List;
import yaece.world.PitActuationSelfTest;
import yaece.world.PitActuationSelfTest.BatteryLoadPulse;
import yaece.world.PitActuationSelfTest.MechanismSample;

var pitReport =
    PitActuationSelfTest.evaluate(
        List.of(
            new MechanismSample("ShooterFlywheel", 0.25, 12.0, 5.0, 18.0, 40.0),
            new MechanismSample("HoodPivot", -0.15, -4.2, 2.0, 8.0, 25.0)),
        new BatteryLoadPulse(12.8, 11.9, 60.0));
```

**Check it:** Confirm `pitReport.isPitReady()` is `true` and `pitReport.batteryInternalResistanceOhms()` reports `0.015` ohms (`<= 0.025` ohm healthy threshold). Invert one encoder sign in a test and confirm `pitReport.overall()` becomes `Severity.FAIL`.
{% endstep %}
{% endstepper %}

## If it did not work

- **Battery check fails on a fresh battery:** Verify SystemCore's battery voltage sensor against a calibrated multimeter before enabling `< 11.8 V` FAIL lockouts.
- **Load-pulse `R_int` reports `FAIL` with `Invalid load pulse data`:** Ensure `loadCurrentAmps` is strictly greater than `1.0 A` during the load pulse.
