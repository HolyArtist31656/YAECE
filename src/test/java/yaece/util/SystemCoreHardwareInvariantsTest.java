// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import yaece.util.CanBusUtilizationEstimator.Bus;
import yaece.util.SystemCoreHardwareInvariants.AuditReport;
import yaece.util.SystemCoreHardwareInvariants.CanBusAssignment;
import yaece.util.SystemCoreHardwareInvariants.CanBusRole;
import yaece.util.SystemCoreHardwareInvariants.CheckResult;
import yaece.util.SystemCoreHardwareInvariants.Severity;
import yaece.util.SystemCoreHardwareInvariants.SmartIoSwitchConfig;
import yaece.util.SystemCoreHardwareInvariants.SwitchPolarity;
import yaece.util.SystemCoreHardwareInvariants.SwitchWiring;

final class SystemCoreHardwareInvariantsTest {

  @Test
  void emptyAndLegacyRioCanBusNamesFailClosed() {
    for (String badBus : Arrays.asList(null, "", "   ", "rio", "RIO", "CAN_S2", "can_s5", "can0")) {
      assertFalse(
          SystemCoreHardwareInvariants.isValidSystemCoreCanBus(badBus),
          "Expected invalid bus name: " + badBus);
      assertEquals(Optional.empty(), SystemCoreHardwareInvariants.parseCanBus(badBus));

      CheckResult result =
          SystemCoreHardwareInvariants.validateCtreCanBus(
              "DriveFL", badBus, CanBusRole.SWERVE_DRIVE_OR_STEER);
      assertEquals(Severity.FAIL, result.severity(), "Expected FAIL for bus: " + badBus);
      assertTrue(result.isFail());
      assertTrue(
          result.detail().contains("can_s0") && result.detail().contains("can_s2"),
          "Diagnostic should mention can_s0..can_s4 and recommended can_s2: " + result.detail());
    }
  }

  @Test
  void emptyStringCanBusExplicitlyFlagsSystemCoreRule() {
    CheckResult emptySwerve =
        SystemCoreHardwareInvariants.validateCtreCanBus("", CanBusRole.SWERVE_DRIVE_OR_STEER);
    assertEquals(Severity.FAIL, emptySwerve.severity());
    assertTrue(emptySwerve.detail().contains("\"\""));
    assertTrue(emptySwerve.detail().contains("can_s2"));

    CheckResult emptyMech =
        SystemCoreHardwareInvariants.validateCtreCanBus("Intake", "", CanBusRole.GENERAL_MECHANISM);
    assertEquals(Severity.FAIL, emptyMech.severity());
  }

  @ParameterizedTest
  @ValueSource(strings = {"can_s0", "can_s1", "can_s2", "can_s3", "can_s4"})
  void validSystemCoreCanBusesPassForGeneralMechanisms(String busName) {
    assertTrue(SystemCoreHardwareInvariants.isValidSystemCoreCanBus(busName));
    CheckResult result =
        SystemCoreHardwareInvariants.validateCtreCanBus(
            "ElevatorMotor", busName, CanBusRole.GENERAL_MECHANISM);
    assertEquals(Severity.PASS, result.severity());
    assertTrue(result.isPass());
  }

  @Test
  void swerveAndPigeonPassOnDedicatedCanS2AndWarnOnSharedSpiBuses() {
    assertTrue(SystemCoreHardwareInvariants.isDedicatedSpiCanBus("can_s2"));
    assertFalse(SystemCoreHardwareInvariants.isDedicatedSpiCanBus("can_s0"));

    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateCtreCanBus(
                "SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER)
            .severity());
    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateCtreCanBus("Pigeon2", "can_s2", CanBusRole.PIGEON_IMU)
            .severity());

    for (String sharedBus : List.of("can_s0", "can_s1", "can_s3", "can_s4")) {
      CheckResult swerveWarn =
          SystemCoreHardwareInvariants.validateCtreCanBus(
              "SwerveFR", sharedBus, CanBusRole.SWERVE_DRIVE_OR_STEER);
      assertEquals(Severity.WARN, swerveWarn.severity());
      assertTrue(swerveWarn.isWarn());
      assertTrue(swerveWarn.detail().contains("can_s2"));

      CheckResult imuWarn =
          SystemCoreHardwareInvariants.validateCtreCanBus(
              "Pigeon3", sharedBus, CanBusRole.PIGEON_IMU);
      assertEquals(Severity.WARN, imuWarn.severity());
      assertTrue(imuWarn.detail().contains("can_s2"));
    }
  }

  @Test
  void busEnumRoundTripsWithCanBusUtilizationEstimator() {
    assertEquals(Bus.values().length, SystemCoreHardwareInvariants.VALID_CAN_BUS_NAMES.size());
    for (Bus bus : Bus.values()) {
      String name = SystemCoreHardwareInvariants.canBusName(bus);
      assertTrue(SystemCoreHardwareInvariants.isValidSystemCoreCanBus(name));
      assertEquals(Optional.of(bus), SystemCoreHardwareInvariants.parseCanBus(name));
    }
    assertThrows(NullPointerException.class, () -> SystemCoreHardwareInvariants.canBusName(null));
  }

  @Test
  void canBusLayoutValidatesColocationAndFailsClosedOnBadInputs() {
    AuditReport nominal =
        SystemCoreHardwareInvariants.validateCanBusLayout(
            List.of(
                new CanBusAssignment("SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
                new CanBusAssignment("SwerveFR", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
                new CanBusAssignment("Pigeon2", "can_s2", CanBusRole.PIGEON_IMU),
                new CanBusAssignment("Shooter", "can_s0", CanBusRole.GENERAL_MECHANISM)));
    assertEquals(Severity.PASS, nominal.overall());
    assertTrue(nominal.isValid());
    assertFalse(nominal.hasWarnings());

    AuditReport splitImu =
        SystemCoreHardwareInvariants.validateCanBusLayout(
            List.of(
                new CanBusAssignment("SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
                new CanBusAssignment("Pigeon2", "can_s0", CanBusRole.PIGEON_IMU)));
    assertEquals(Severity.WARN, splitImu.overall());
    assertTrue(splitImu.isValid());
    assertTrue(splitImu.hasWarnings());
    assertTrue(
        splitImu.warnings().stream()
            .anyMatch(item -> item.checkName().equals("CanBus:SwerveImuColocation")));

    AuditReport emptyBusInLayout =
        SystemCoreHardwareInvariants.validateCanBusLayout(
            List.of(
                new CanBusAssignment("SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
                new CanBusAssignment("Intake", "", CanBusRole.GENERAL_MECHANISM)));
    assertEquals(Severity.FAIL, emptyBusInLayout.overall());
    assertFalse(emptyBusInLayout.isValid());
    assertEquals(1, emptyBusInLayout.failures().size());

    assertEquals(Severity.FAIL, SystemCoreHardwareInvariants.validateCanBusLayout(null).overall());
    assertEquals(
        Severity.FAIL, SystemCoreHardwareInvariants.validateCanBusLayout(List.of()).overall());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateCanBusLayout(
                Arrays.asList(
                    new CanBusAssignment("SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
                    null))
            .overall());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateCtreCanBus("NullRole", "can_s2", null).severity());
  }

  @Test
  void smartIoPullUpConstantsAndPolarityTruthTableAreExact() {
    assertEquals(3.3, SystemCoreHardwareInvariants.SMARTIO_NOMINAL_RAIL_VOLTS, 1e-12);
    assertEquals(1800.0, SystemCoreHardwareInvariants.SMARTIO_PULLUP_RESISTANCE_OHMS, 1e-12);
    assertEquals(
        3.3 / 1.8, SystemCoreHardwareInvariants.SMARTIO_PULLUP_SINK_CURRENT_MILLIAMPS, 1e-9);
    assertEquals(
        1.5, SystemCoreHardwareInvariants.SMARTIO_EARLY_IMAGE_CALIBRATION_NOMINAL_VOLTS, 1e-12);

    assertEquals(
        Optional.of(SwitchPolarity.ACTIVE_LOW),
        SystemCoreHardwareInvariants.expectedPolarityFor(SwitchWiring.DRY_CONTACT_NO_TO_GROUND));
    assertEquals(
        Optional.of(SwitchPolarity.ACTIVE_HIGH),
        SystemCoreHardwareInvariants.expectedPolarityFor(SwitchWiring.DRY_CONTACT_NC_TO_GROUND));
    assertEquals(
        Optional.empty(),
        SystemCoreHardwareInvariants.expectedPolarityFor(SwitchWiring.DRY_CONTACT_TO_3V3));
    assertEquals(
        Optional.empty(),
        SystemCoreHardwareInvariants.expectedPolarityFor(SwitchWiring.PUSH_PULL_3V3));

    // Active-low (NO switch to GND with 1.8 kOhm pull-up): raw HIGH = open/untriggered, LOW = hit.
    assertFalse(SystemCoreHardwareInvariants.isSwitchAsserted(true, SwitchPolarity.ACTIVE_LOW));
    assertTrue(SystemCoreHardwareInvariants.isSwitchAsserted(false, SwitchPolarity.ACTIVE_LOW));

    // Active-high (NC break-wire switch to GND or push-pull): raw HIGH = triggered/broken wire.
    assertTrue(SystemCoreHardwareInvariants.isSwitchAsserted(true, SwitchPolarity.ACTIVE_HIGH));
    assertFalse(SystemCoreHardwareInvariants.isSwitchAsserted(false, SwitchPolarity.ACTIVE_HIGH));
  }

  @Test
  void smartIoSwitchPolarityValidationRejectsMismatchesAnd5VSensors() {
    // Valid configurations.
    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.dryContactNoActiveLow(0, "ElevatorBottomLimit"))
            .severity());
    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.dryContactNcActiveHigh(1, "ArmHardStopFailsafe"))
            .severity());
    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.pushPull3v3(2, "IntakeBeamBreak", SwitchPolarity.ACTIVE_LOW))
            .severity());
    assertEquals(
        Severity.PASS,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.pushPull3v3(3, "HallSensor", SwitchPolarity.ACTIVE_HIGH))
            .severity());

    // Mismatched NO-to-GND configured ACTIVE_HIGH -> FAIL.
    CheckResult invertedNo =
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
            new SmartIoSwitchConfig(
                0,
                "InvertedNoSwitch",
                SwitchWiring.DRY_CONTACT_NO_TO_GROUND,
                SwitchPolarity.ACTIVE_HIGH,
                3.3));
    assertEquals(Severity.FAIL, invertedNo.severity());
    assertTrue(invertedNo.detail().contains("ACTIVE_LOW"));

    // Mismatched NC-to-GND configured ACTIVE_LOW -> FAIL.
    CheckResult invertedNc =
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
            new SmartIoSwitchConfig(
                1,
                "InvertedNcSwitch",
                SwitchWiring.DRY_CONTACT_NC_TO_GROUND,
                SwitchPolarity.ACTIVE_LOW,
                3.3));
    assertEquals(Severity.FAIL, invertedNc.severity());
    assertTrue(invertedNc.detail().contains("ACTIVE_HIGH"));

    // Dry-contact wired to 3.3 V -> always FAIL regardless of configured polarity.
    for (SwitchPolarity polarity : SwitchPolarity.values()) {
      CheckResult stuckHigh =
          SystemCoreHardwareInvariants.validateSmartIoSwitch(
              new SmartIoSwitchConfig(
                  2, "WiredTo3V3", SwitchWiring.DRY_CONTACT_TO_3V3, polarity, 3.3));
      assertEquals(Severity.FAIL, stuckHigh.severity());
      assertTrue(stuckHigh.detail().contains("1.8 kOhm"));
    }

    // 5 V roboRIO-era sensor -> FAIL.
    CheckResult fiveVoltSensor =
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
            new SmartIoSwitchConfig(
                4,
                "Legacy5VBeamBreak",
                SwitchWiring.PUSH_PULL_3V3,
                SwitchPolarity.ACTIVE_LOW,
                5.0));
    assertEquals(Severity.FAIL, fiveVoltSensor.severity());
    assertTrue(fiveVoltSensor.detail().contains("3.3 V"));

    // Fail closed on null, invalid channel, null fields, and non-finite/non-positive voltage.
    assertEquals(
        Severity.FAIL, SystemCoreHardwareInvariants.validateSmartIoSwitch(null).severity());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.dryContactNoActiveLow(-1, "NegChan"))
            .severity());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                SmartIoSwitchConfig.dryContactNoActiveLow(6, "OutOfRangeChan"))
            .severity());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                new SmartIoSwitchConfig(0, "NullWiring", null, SwitchPolarity.ACTIVE_LOW, 3.3))
            .severity());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                new SmartIoSwitchConfig(
                    0, "NullPolarity", SwitchWiring.DRY_CONTACT_NO_TO_GROUND, null, 3.3))
            .severity());
    assertEquals(
        Severity.FAIL,
        SystemCoreHardwareInvariants.validateSmartIoSwitch(
                new SmartIoSwitchConfig(
                    0,
                    "NaNVolts",
                    SwitchWiring.DRY_CONTACT_NO_TO_GROUND,
                    SwitchPolarity.ACTIVE_LOW,
                    Double.NaN))
            .severity());
  }

  @Test
  void smartIoLayoutDetectsDuplicateChannelsAndFailsClosed() {
    AuditReport duplicate =
        SystemCoreHardwareInvariants.validateSmartIoSwitches(
            List.of(
                SmartIoSwitchConfig.dryContactNoActiveLow(2, "SwitchA"),
                SmartIoSwitchConfig.dryContactNcActiveHigh(2, "SwitchB")));
    assertEquals(Severity.FAIL, duplicate.overall());
    assertTrue(
        duplicate.failures().stream()
            .anyMatch(item -> item.checkName().equals("SmartIO:DuplicateChannel-2")));

    assertEquals(
        Severity.FAIL, SystemCoreHardwareInvariants.validateSmartIoSwitches(null).overall());
    assertEquals(
        Severity.FAIL, SystemCoreHardwareInvariants.validateSmartIoSwitches(List.of()).overall());
  }

  @Test
  void smartIoVoltageReadoutHandlesNominalEarlyImageCaveatAndFaults() {
    // Nominal 3.3 V band [2.97, 3.63] passes.
    assertEquals(
        Severity.PASS, SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(3.30).severity());
    assertEquals(
        Severity.PASS, SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(2.97).severity());
    assertEquals(
        Severity.PASS, SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(3.63).severity());

    // Early-image SystemCore ~1.5 V calibration caveat band [1.20, 1.80] warns when enabled.
    for (double caveatVolts : new double[] {1.20, 1.50, 1.80}) {
      CheckResult warnResult =
          SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(caveatVolts, true);
      assertEquals(Severity.WARN, warnResult.severity());
      assertTrue(warnResult.detail().contains("1.5 V"));
      assertTrue(warnResult.detail().contains("calibration"));

      // Default overload enables the early-image caveat warning.
      assertEquals(
          Severity.WARN,
          SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(caveatVolts).severity());

      // Strict calibrated-image mode rejects the ~1.5 V band as FAIL.
      CheckResult strictFail =
          SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(caveatVolts, false);
      assertEquals(Severity.FAIL, strictFail.severity());
      assertTrue(strictFail.detail().contains("1.5 V"));
    }

    // Hard faults: shorted, sagging, over-voltage, negative, NaN, infinite -> FAIL.
    for (double badVolts :
        new double[] {
          Double.NaN,
          Double.NEGATIVE_INFINITY,
          Double.POSITIVE_INFINITY,
          -0.1,
          0.0,
          0.9,
          1.19,
          1.81,
          2.50,
          2.96,
          3.64,
          5.0
        }) {
      assertEquals(
          Severity.FAIL,
          SystemCoreHardwareInvariants.validateSmartIoVoltageReadout(badVolts, true).severity(),
          "Expected FAIL for voltage: " + badVolts);
    }
  }

  @Test
  void combinedSystemCoreAuditAggregatesCanSmartIoAndVoltageChecks() {
    List<CanBusAssignment> nominalCan =
        List.of(
            new CanBusAssignment("SwerveFL", "can_s2", CanBusRole.SWERVE_DRIVE_OR_STEER),
            new CanBusAssignment("Pigeon2", "can_s2", CanBusRole.PIGEON_IMU),
            new CanBusAssignment("Intake", "can_s0", CanBusRole.GENERAL_MECHANISM));
    List<SmartIoSwitchConfig> nominalSwitches =
        List.of(
            SmartIoSwitchConfig.dryContactNoActiveLow(0, "HomeSwitch"),
            SmartIoSwitchConfig.dryContactNcActiveHigh(1, "EStopLoop"));

    AuditReport clean =
        SystemCoreHardwareInvariants.auditSystemCoreConfig(nominalCan, nominalSwitches, 3.30, true);
    assertEquals(Severity.PASS, clean.overall());
    assertTrue(clean.isValid());
    assertFalse(clean.hasWarnings());

    // Early-image ~1.5 V readout produces WARN overall while keeping isValid() == true.
    AuditReport earlyImageWarn =
        SystemCoreHardwareInvariants.auditSystemCoreConfig(nominalCan, List.of(), 1.50, true);
    assertEquals(Severity.WARN, earlyImageWarn.overall());
    assertTrue(earlyImageWarn.isValid());
    assertEquals(1, earlyImageWarn.warnings().size());

    // Null switch list fails closed.
    AuditReport nullSwitches =
        SystemCoreHardwareInvariants.auditSystemCoreConfig(nominalCan, null, 3.30, true);
    assertEquals(Severity.FAIL, nullSwitches.overall());
    assertFalse(nullSwitches.isValid());
  }
}
