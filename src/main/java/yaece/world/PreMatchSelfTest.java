// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.wpilib.math.geometry.Pose2d;
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.bridges.CoprocessorLinkWatchdog.LinkState;
import yaece.world.ShadowPoseComparator.HealthLevel;
import yaece.world.ShadowPoseComparator.SourceHealth;

/**
 * Spectrum 3847-inspired non-actuating disabled pre-match GO/NO-GO self-test suite.
 *
 * <p>Evaluates hardware-stamped CANcoder offsets, coprocessor link health, shadow camera
 * disagreement, battery voltage thresholds (11.8 V FAIL / 12.3 V WARN), autonomous start-pose
 * alignment (0.5 m / 10 deg), practice-profile FMS lockouts, and field-map hash parity.
 */
public final class PreMatchSelfTest {
  public static final double FAIL_BATTERY_VOLTS = 11.8;
  public static final double WARN_BATTERY_VOLTS = 12.3;
  public static final double MAX_AUTO_START_POS_ERR_METERS = 0.5;
  public static final double MAX_AUTO_START_HEADING_ERR_DEG = 10.0;

  public enum Severity {
    PASS,
    WARN,
    FAIL
  }

  public record CheckItem(String name, Severity severity, String detail) {}

  public record Report(Severity overall, List<CheckItem> items) {
    public boolean isGoForMatch() {
      return overall != Severity.FAIL;
    }
  }

  public record Inputs(
      double batteryVolts,
      boolean fmsAttached,
      boolean practiceProfileActive,
      String expectedFieldMapHash,
      String actualFieldMapHash,
      Pose2d expectedAutoStartPose,
      Pose2d actualRobotPose,
      Map<String, Double> liveMagnetOffsetsRot,
      double nowSec) {}

  private final HardwareStampedParams hardwareParams;
  private final CoprocessorLinkWatchdog linkWatchdog;
  private final ShadowPoseComparator shadowComparator;

  public PreMatchSelfTest(
      HardwareStampedParams hardwareParams,
      CoprocessorLinkWatchdog linkWatchdog,
      ShadowPoseComparator shadowComparator) {
    this.hardwareParams = Objects.requireNonNull(hardwareParams, "hardwareParams");
    this.linkWatchdog = Objects.requireNonNull(linkWatchdog, "linkWatchdog");
    this.shadowComparator = Objects.requireNonNull(shadowComparator, "shadowComparator");
  }

  /** Evaluates all pre-match checks without actuating any mechanisms. */
  public Report evaluate(Inputs inputs) {
    Objects.requireNonNull(inputs, "inputs");
    List<CheckItem> items = new ArrayList<>();

    // 1. Hardware-stamped CANcoder magnet offsets
    HardwareStampedParams.ValidationResult hw =
        hardwareParams.validate(inputs.liveMagnetOffsetsRot());
    if (hw.valid()) {
      items.add(new CheckItem("HardwareStampedParams", Severity.PASS, "Offsets match"));
    } else {
      items.add(new CheckItem("HardwareStampedParams", Severity.FAIL, hw.mismatchReason()));
    }

    // 2. Coprocessor link watchdog
    LinkState linkState = linkWatchdog.evaluate(inputs.nowSec());
    if (linkState == LinkState.HEALTHY) {
      items.add(new CheckItem("CoprocessorLink", Severity.PASS, "Link healthy"));
    } else if (linkState == LinkState.DEGRADED) {
      items.add(new CheckItem("CoprocessorLink", Severity.WARN, "Elevated packet loss"));
    } else {
      items.add(new CheckItem("CoprocessorLink", Severity.FAIL, "Local failsafe timeout"));
    }

    // 3. Shadow camera pose agreement
    Severity camSeverity = Severity.PASS;
    String camDetail = "All cameras agree";
    for (SourceHealth h : shadowComparator.getLatestHealth().values()) {
      if (h.level() == HealthLevel.FAIL) {
        camSeverity = Severity.FAIL;
        camDetail = "Camera FAIL: " + h.sourceName();
        break;
      }
      if (h.level() == HealthLevel.WARN && camSeverity == Severity.PASS) {
        camSeverity = Severity.WARN;
        camDetail = "Camera WARN: " + h.sourceName();
      }
    }
    items.add(new CheckItem("ShadowPoseAgreement", camSeverity, camDetail));

    // 4. Battery voltage gate
    double volts = inputs.batteryVolts();
    if (!Double.isFinite(volts) || volts < FAIL_BATTERY_VOLTS) {
      items.add(new CheckItem("BatteryVoltage", Severity.FAIL, "Voltage below 11.8 V"));
    } else if (volts < WARN_BATTERY_VOLTS) {
      items.add(new CheckItem("BatteryVoltage", Severity.WARN, "Voltage below 12.3 V"));
    } else {
      items.add(new CheckItem("BatteryVoltage", Severity.PASS, "Battery nominal"));
    }

    // 5. Autonomous start-pose alignment
    if (inputs.expectedAutoStartPose() == null || inputs.actualRobotPose() == null) {
      items.add(new CheckItem("AutoStartPose", Severity.FAIL, "Missing start pose"));
    } else {
      double posErr =
          inputs
              .expectedAutoStartPose()
              .getTranslation()
              .getDistance(inputs.actualRobotPose().getTranslation());
      double headErrDeg =
          Math.abs(
              inputs
                  .expectedAutoStartPose()
                  .getRotation()
                  .minus(inputs.actualRobotPose().getRotation())
                  .getDegrees());
      if (posErr > MAX_AUTO_START_POS_ERR_METERS || headErrDeg > MAX_AUTO_START_HEADING_ERR_DEG) {
        items.add(new CheckItem("AutoStartPose", Severity.FAIL, "Robot misaligned for auto"));
      } else {
        items.add(new CheckItem("AutoStartPose", Severity.PASS, "Auto start aligned"));
      }
    }

    // 6. Practice profile vs FMS safety lockout
    if (inputs.fmsAttached() && inputs.practiceProfileActive()) {
      items.add(new CheckItem("FmsProfileLockout", Severity.FAIL, "Practice profile on FMS"));
    } else {
      items.add(new CheckItem("FmsProfileLockout", Severity.PASS, "Profile matches mode"));
    }

    // 7. Field-map hash verification
    String expHash = inputs.expectedFieldMapHash();
    String actHash = inputs.actualFieldMapHash();
    if (expHash != null && !expHash.equals(actHash)) {
      items.add(new CheckItem("FieldMapHash", Severity.WARN, "Field map hash mismatch"));
    } else {
      items.add(new CheckItem("FieldMapHash", Severity.PASS, "Field map verified"));
    }

    Severity overall = Severity.PASS;
    for (CheckItem item : items) {
      if (item.severity() == Severity.FAIL) {
        overall = Severity.FAIL;
        break;
      }
      if (item.severity() == Severity.WARN) {
        overall = Severity.WARN;
      }
    }
    return new Report(overall, List.copyOf(items));
  }
}
