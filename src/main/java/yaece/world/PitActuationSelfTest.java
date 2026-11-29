// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * FRC 135-inspired Test-mode pit actuation self-test and battery internal-resistance load-pulse
 * checker.
 *
 * <p>Validates motor polarity vs. encoder delta sign, minimum mechanism travel, peak current draw,
 * and battery internal resistance {@code R_int = (V_rest - V_load) / I_load}.
 */
public final class PitActuationSelfTest {
  public static final double WARN_BATTERY_RINT_OHMS = 0.025;
  public static final double FAIL_BATTERY_RINT_OHMS = 0.040;
  public static final double FAIL_LOAD_VOLTAGE_VOLTS = 10.5;

  public enum Severity {
    PASS,
    WARN,
    FAIL
  }

  public record MechanismSample(
      String name,
      double commandedDutyCycle,
      double measuredDeltaUnits,
      double minExpectedAbsDeltaUnits,
      double peakCurrentAmps,
      double maxAllowedCurrentAmps) {}

  public record BatteryLoadPulse(
      double restVoltageVolts, double loadVoltageVolts, double loadCurrentAmps) {}

  public record CheckResult(String name, Severity severity, String detail) {}

  public record Report(
      Severity overall, double batteryInternalResistanceOhms, List<CheckResult> results) {
    public boolean isPitReady() {
      return overall != Severity.FAIL;
    }
  }

  private PitActuationSelfTest() {}

  /** Evaluates mechanism pit-actuation samples and an optional battery load pulse. */
  public static Report evaluate(
      List<MechanismSample> mechanismSamples, BatteryLoadPulse batteryPulse) {
    Objects.requireNonNull(mechanismSamples, "mechanismSamples");
    List<CheckResult> results = new ArrayList<>();

    for (MechanismSample m : mechanismSamples) {
      if (m == null || m.name() == null) {
        results.add(new CheckResult("UnknownMechanism", Severity.FAIL, "Null sample"));
        continue;
      }
      boolean finite =
          Double.isFinite(m.commandedDutyCycle())
              && Double.isFinite(m.measuredDeltaUnits())
              && Double.isFinite(m.minExpectedAbsDeltaUnits())
              && Double.isFinite(m.peakCurrentAmps())
              && Double.isFinite(m.maxAllowedCurrentAmps());
      if (!finite) {
        results.add(new CheckResult(m.name(), Severity.FAIL, "Non-finite pit telemetry"));
        continue;
      }
      boolean polarityOk =
          Math.signum(m.commandedDutyCycle()) == Math.signum(m.measuredDeltaUnits());
      if (Math.abs(m.measuredDeltaUnits()) < 1e-6 && Math.abs(m.commandedDutyCycle()) > 1e-3) {
        results.add(new CheckResult(m.name(), Severity.FAIL, "No encoder motion detected"));
      } else if (!polarityOk && Math.abs(m.commandedDutyCycle()) > 1e-3) {
        results.add(new CheckResult(m.name(), Severity.FAIL, "Inverted motor or encoder polarity"));
      } else if (Math.abs(m.measuredDeltaUnits()) < Math.abs(m.minExpectedAbsDeltaUnits())) {
        results.add(new CheckResult(m.name(), Severity.FAIL, "Insufficient encoder travel"));
      } else if (m.peakCurrentAmps() > m.maxAllowedCurrentAmps()) {
        results.add(new CheckResult(m.name(), Severity.WARN, "Peak current exceeded limit"));
      } else {
        results.add(new CheckResult(m.name(), Severity.PASS, "Polarity and travel verified"));
      }
    }

    double rIntOhms = Double.NaN;
    if (batteryPulse != null) {
      double vRest = batteryPulse.restVoltageVolts();
      double vLoad = batteryPulse.loadVoltageVolts();
      double iLoad = batteryPulse.loadCurrentAmps();
      if (!Double.isFinite(vRest)
          || !Double.isFinite(vLoad)
          || !Double.isFinite(iLoad)
          || iLoad <= 1.0) {
        results.add(new CheckResult("BatteryLoadPulse", Severity.FAIL, "Invalid load pulse data"));
      } else {
        rIntOhms = Math.max(0.0, (vRest - vLoad) / iLoad);
        if (vLoad < FAIL_LOAD_VOLTAGE_VOLTS || rIntOhms > FAIL_BATTERY_RINT_OHMS) {
          results.add(
              new CheckResult("BatteryLoadPulse", Severity.FAIL, "High R_int or deep voltage sag"));
        } else if (rIntOhms > WARN_BATTERY_RINT_OHMS) {
          results.add(
              new CheckResult("BatteryLoadPulse", Severity.WARN, "Elevated battery resistance"));
        } else {
          results.add(new CheckResult("BatteryLoadPulse", Severity.PASS, "Battery load healthy"));
        }
      }
    }

    Severity overall = Severity.PASS;
    for (CheckResult r : results) {
      if (r.severity() == Severity.FAIL) {
        overall = Severity.FAIL;
        break;
      }
      if (r.severity() == Severity.WARN) {
        overall = Severity.WARN;
      }
    }
    return new Report(overall, rIntOhms, List.copyOf(results));
  }
}
