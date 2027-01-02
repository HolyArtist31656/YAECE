// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import yaece.util.CanBusUtilizationEstimator.Bus;

/**
 * Pure-Java hardware configuration invariant checker for WPILib 2027 SystemCore deployments.
 *
 * <p>Validates two recurring SystemCore bring-up and competition failure modes without loading
 * native HAL/JNI libraries or third-party vendor SDKs:
 *
 * <ol>
 *   <li><b>Explicit CTRE CAN bus targeting ({@code can_s0}..{@code can_s4}):</b> On SystemCore,
 *       legacy roboRIO defaults such as an empty string {@code ""} or {@code "rio"} are invalid and
 *       fail closed. All devices must target an explicit SystemCore CAN bus name ({@code can_s0}
 *       through {@code can_s4}). Because {@code can_s2} uses a dedicated SPI controller while
 *       {@code can_s0}/{@code can_s1} and {@code can_s3}/{@code can_s4} share SPI pairs, swerve
 *       drivetrain motors and Pigeon 2/3 IMUs are recommended to be co-located on {@code can_s2}.
 *   <li><b>SmartIO 3.3 V / 1.8 kOhm pull-up switch polarity &amp; voltage readout caveat:</b>
 *       Production SystemCore SmartIO ports share a 3.3 V / 1 A rail and include an onboard 1.8
 *       kOhm pull-up resistor (~1.83 mA sink current when pulled low). Dry-contact normally-open
 *       switches wired to ground must be configured {@link SwitchPolarity#ACTIVE_LOW}; dry-contact
 *       normally-closed break-wire failsafe switches wired to ground must be configured {@link
 *       SwitchPolarity#ACTIVE_HIGH}; switches wired to 3.3 V fail closed because the 1.8 kOhm
 *       pull-up holds the line HIGH in both states; and 5 V logic sensors exceed the 3.3 V rail
 *       limit.
 * </ol>
 *
 * <p><b>Early-Image SystemCore Voltage-Readout Calibration Caveat:</b> Early SystemCore OS/HAL
 * images exhibit a voltage-readout calibration offset where a healthy 3.3 V SmartIO rail or pull-up
 * line can report approximately {@code 1.5 V} in software telemetry despite measuring nominal 3.3 V
 * at the header. Use {@link #validateSmartIoVoltageReadout(double, boolean)} to warn (rather than
 * misdiagnose as a rail short) when running on an affected early image, and confirm actual header
 * voltage with a multimeter before relying on raw SmartIO voltage thresholds.
 */
public final class SystemCoreHardwareInvariants {

  /** Ordered list of valid onboard SystemCore CAN bus names. */
  public static final List<String> VALID_CAN_BUS_NAMES =
      List.of("can_s0", "can_s1", "can_s2", "can_s3", "can_s4");

  /** Dedicated-SPI SystemCore CAN bus recommended for swerve drive/steer motors and Pigeon 2/3. */
  public static final String RECOMMENDED_SWERVE_IMU_CAN_BUS = "can_s2";

  /** First shared-SPI SystemCore CAN bus pair ({@code can_s0} and {@code can_s1}). */
  public static final Set<String> SHARED_SPI_PAIR_A_BUSES = Set.of("can_s0", "can_s1");

  /** Second shared-SPI SystemCore CAN bus pair ({@code can_s3} and {@code can_s4}). */
  public static final Set<String> SHARED_SPI_PAIR_B_BUSES = Set.of("can_s3", "can_s4");

  /** Number of onboard SmartIO ports on SystemCore ({@code 0..5}). */
  public static final int SMARTIO_PORT_COUNT = 6;

  /** Nominal SmartIO logic and rail voltage in volts (3.3 V, not roboRIO 5 V). */
  public static final double SMARTIO_NOMINAL_RAIL_VOLTS = 3.3;

  /** Maximum shared current budget for the SystemCore 3.3 V SmartIO rail in amperes. */
  public static final double SMARTIO_RAIL_MAX_CURRENT_AMPS = 1.0;

  /** Production SystemCore SmartIO onboard pull-up resistance to 3.3 V in ohms. */
  public static final double SMARTIO_PULLUP_RESISTANCE_OHMS = 1800.0;

  /** Current a switch or push-pull driver must sink to pull a SmartIO input to 0 V (mA). */
  public static final double SMARTIO_PULLUP_SINK_CURRENT_MILLIAMPS =
      (SMARTIO_NOMINAL_RAIL_VOLTS / SMARTIO_PULLUP_RESISTANCE_OHMS) * 1000.0;

  /** Lower bound of nominal 3.3 V SmartIO rail tolerance (-10%). */
  public static final double SMARTIO_MIN_NOMINAL_RAIL_VOLTS = 2.97;

  /** Upper safe logic/rail bound (+10% of 3.3 V); rejects 5 V roboRIO-era sensors. */
  public static final double SMARTIO_MAX_SAFE_LOGIC_VOLTS = 3.63;

  /**
   * Approximate software voltage readout reported on early SystemCore OS/HAL images for a nominal
   * 3.3 V SmartIO rail due to ADC/telemetry calibration offset.
   */
  public static final double SMARTIO_EARLY_IMAGE_CALIBRATION_NOMINAL_VOLTS = 1.5;

  /** Lower bound of the early-image SystemCore ~1.5 V voltage-readout calibration caveat band. */
  public static final double SMARTIO_EARLY_IMAGE_CALIBRATION_MIN_VOLTS = 1.2;

  /** Upper bound of the early-image SystemCore ~1.5 V voltage-readout calibration caveat band. */
  public static final double SMARTIO_EARLY_IMAGE_CALIBRATION_MAX_VOLTS = 1.8;

  private SystemCoreHardwareInvariants() {}

  /** Severity level for a hardware configuration invariant check. */
  public enum Severity {
    PASS,
    WARN,
    FAIL
  }

  /** Functional workload class for a device assigned to a SystemCore CAN bus. */
  public enum CanBusRole {
    /** High-rate swerve drive or steer motor controller (recommended on dedicated {@code can_s2}). */
    SWERVE_DRIVE_OR_STEER,
    /** Pigeon 2 or Pigeon 3 IMU (recommended co-located with swerve on dedicated {@code can_s2}). */
    PIGEON_IMU,
    /** General mechanism motor controller, sensor, or power module on any {@code can_s0..can_s4}. */
    GENERAL_MECHANISM
  }

  /** Physical wiring topology of a switch or digital sensor connected to a SmartIO port. */
  public enum SwitchWiring {
    /**
     * Normally-open (NO) dry-contact switch or open-drain/NPN sensor wired between SmartIO signal
     * and ground. Idles HIGH (3.3 V via 1.8 kOhm pull-up) and pulls LOW when actuated; requires
     * {@link SwitchPolarity#ACTIVE_LOW}.
     */
    DRY_CONTACT_NO_TO_GROUND,
    /**
     * Normally-closed (NC) break-wire failsafe switch wired between SmartIO signal and ground.
     * Idles LOW through the closed contact and pulls HIGH (3.3 V via 1.8 kOhm pull-up) when
     * actuated or unplugged; requires {@link SwitchPolarity#ACTIVE_HIGH}.
     */
    DRY_CONTACT_NC_TO_GROUND,
    /**
     * Dry-contact switch wired between SmartIO signal and the 3.3 V rail. Invalid on SystemCore
     * SmartIO because the fixed 1.8 kOhm pull-up holds the pin HIGH whether open or closed.
     */
    DRY_CONTACT_TO_3V3,
    /**
     * Active 3.3 V push-pull sensor driving both LOW and HIGH states. Compatible with either {@link
     * SwitchPolarity#ACTIVE_LOW} or {@link SwitchPolarity#ACTIVE_HIGH} when rated to sink at least
     * {@link #SMARTIO_PULLUP_SINK_CURRENT_MILLIAMPS} mA against the 1.8 kOhm pull-up.
     */
    PUSH_PULL_3V3
  }

  /** Software polarity convention applied to raw SmartIO digital readings. */
  public enum SwitchPolarity {
    /** Triggered when the SmartIO input reads logic LOW (0 V). */
    ACTIVE_LOW,
    /** Triggered when the SmartIO input reads logic HIGH (3.3 V). */
    ACTIVE_HIGH
  }

  /**
   * Result of a single hardware invariant check.
   *
   * @param checkName identifier of the check
   * @param severity outcome severity
   * @param detail human-readable explanation or remediation guidance
   */
  public record CheckResult(String checkName, Severity severity, String detail) {
    public CheckResult {
      Objects.requireNonNull(checkName, "checkName must not be null");
      Objects.requireNonNull(severity, "severity must not be null");
      Objects.requireNonNull(detail, "detail must not be null");
    }

    /** Returns {@code true} when this check passed without warnings or failures. */
    public boolean isPass() {
      return severity == Severity.PASS;
    }

    /** Returns {@code true} when this check produced a non-blocking warning. */
    public boolean isWarn() {
      return severity == Severity.WARN;
    }

    /** Returns {@code true} when this check failed and should block deployment or match start. */
    public boolean isFail() {
      return severity == Severity.FAIL;
    }
  }

  /**
   * Aggregate report from running multiple hardware invariant checks.
   *
   * @param overall worst severity across all items
   * @param results immutable ordered list of individual check results
   */
  public record AuditReport(Severity overall, List<CheckResult> results) {
    public AuditReport {
      Objects.requireNonNull(overall, "overall must not be null");
      results = List.copyOf(Objects.requireNonNull(results, "results must not be null"));
    }

    /** Returns {@code true} when no check in this report failed. */
    public boolean isValid() {
      return overall != Severity.FAIL;
    }

    /** Returns {@code true} if at least one check emitted a warning. */
    public boolean hasWarnings() {
      for (CheckResult result : results) {
        if (result.severity() == Severity.WARN) {
          return true;
        }
      }
      return false;
    }

    /** Returns all failing check items in evaluation order. */
    public List<CheckResult> failures() {
      List<CheckResult> out = new ArrayList<>();
      for (CheckResult result : results) {
        if (result.severity() == Severity.FAIL) {
          out.add(result);
        }
      }
      return List.copyOf(out);
    }

    /** Returns all warning check items in evaluation order. */
    public List<CheckResult> warnings() {
      List<CheckResult> out = new ArrayList<>();
      for (CheckResult result : results) {
        if (result.severity() == Severity.WARN) {
          out.add(result);
        }
      }
      return List.copyOf(out);
    }
  }

  /**
   * Assignment of a CAN device or subsystem to a SystemCore CAN bus.
   *
   * <p>Fields are intentionally not rejected at construction time so callers can pass raw config
   * values directly into {@link #validateCanBusLayout(List)} and receive structured fail-closed
   * audit diagnostics.
   *
   * @param deviceName human-readable device or subsystem name
   * @param busName configured CTRE/SocketCAN bus name
   * @param role workload classification for bus placement rules
   */
  public record CanBusAssignment(String deviceName, String busName, CanBusRole role) {}

  /**
   * Configuration of a single SmartIO digital switch or sensor channel.
   *
   * <p>Fields are intentionally validated by {@link #validateSmartIoSwitch(SmartIoSwitchConfig)} so
   * invalid configurations produce structured fail-closed audit reports rather than partial crashes.
   *
   * @param channel SmartIO port index in {@code [0, 5]}
   * @param name human-readable switch or sensor name
   * @param wiring physical wiring topology
   * @param configuredPolarity software assertion polarity
   * @param sensorLogicVolts nominal sensor logic or pull-up voltage in volts (must be 3.3 V safe)
   */
  public record SmartIoSwitchConfig(
      int channel,
      String name,
      SwitchWiring wiring,
      SwitchPolarity configuredPolarity,
      double sensorLogicVolts) {

    /** Creates a nominal 3.3 V normally-open dry-contact switch wired to ground (active-low). */
    public static SmartIoSwitchConfig dryContactNoActiveLow(int channel, String name) {
      return new SmartIoSwitchConfig(
          channel,
          name,
          SwitchWiring.DRY_CONTACT_NO_TO_GROUND,
          SwitchPolarity.ACTIVE_LOW,
          SMARTIO_NOMINAL_RAIL_VOLTS);
    }

    /** Creates a nominal 3.3 V normally-closed failsafe switch wired to ground (active-high). */
    public static SmartIoSwitchConfig dryContactNcActiveHigh(int channel, String name) {
      return new SmartIoSwitchConfig(
          channel,
          name,
          SwitchWiring.DRY_CONTACT_NC_TO_GROUND,
          SwitchPolarity.ACTIVE_HIGH,
          SMARTIO_NOMINAL_RAIL_VOLTS);
    }

    /** Creates a nominal 3.3 V push-pull sensor configuration with explicit polarity. */
    public static SmartIoSwitchConfig pushPull3v3(
        int channel, String name, SwitchPolarity polarity) {
      return new SmartIoSwitchConfig(
          channel, name, SwitchWiring.PUSH_PULL_3V3, polarity, SMARTIO_NOMINAL_RAIL_VOLTS);
    }
  }

  /**
   * Returns {@code true} if and only if {@code busName} is an exact onboard SystemCore CAN bus name
   * ({@code can_s0} through {@code can_s4}).
   */
  public static boolean isValidSystemCoreCanBus(String busName) {
    return parseCanBus(busName).isPresent();
  }

  /**
   * Returns {@code true} if {@code busName} is the dedicated-SPI SystemCore CAN bus ({@code
   * can_s2}).
   */
  public static boolean isDedicatedSpiCanBus(String busName) {
    return RECOMMENDED_SWERVE_IMU_CAN_BUS.equals(busName);
  }

  /**
   * Parses an exact SystemCore CAN bus name ({@code can_s0}..{@code can_s4}) into its {@link Bus}
   * enum value, returning {@link Optional#empty()} for {@code null}, empty {@code ""}, legacy
   * {@code "rio"}, mixed-case, or unknown names.
   */
  public static Optional<Bus> parseCanBus(String busName) {
    if (busName == null) {
      return Optional.empty();
    }
    return switch (busName) {
      case "can_s0" -> Optional.of(Bus.CAN_S0);
      case "can_s1" -> Optional.of(Bus.CAN_S1);
      case "can_s2" -> Optional.of(Bus.CAN_S2);
      case "can_s3" -> Optional.of(Bus.CAN_S3);
      case "can_s4" -> Optional.of(Bus.CAN_S4);
      default -> Optional.empty();
    };
  }

  /** Returns the canonical lowercase SystemCore bus name for {@code bus} ({@code can_s0}..{@code can_s4}). */
  public static String canBusName(Bus bus) {
    Objects.requireNonNull(bus, "bus must not be null");
    return switch (bus) {
      case CAN_S0 -> "can_s0";
      case CAN_S1 -> "can_s1";
      case CAN_S2 -> "can_s2";
      case CAN_S3 -> "can_s3";
      case CAN_S4 -> "can_s4";
    };
  }

  /**
   * Validates a CTRE CAN bus name for a SystemCore device without an explicit device label.
   *
   * @param busName configured CAN bus name
   * @param role device workload classification
   * @return fail-closed invariant result
   */
  public static CheckResult validateCtreCanBus(String busName, CanBusRole role) {
    return validateCtreCanBus("CANDevice", busName, role);
  }

  /**
   * Validates a single CTRE CAN bus assignment on SystemCore.
   *
   * <p>Fails closed on {@code null}, empty {@code ""}, blank whitespace, legacy {@code "rio"}, or
   * any bus name outside {@code can_s0}..{@code can_s4}. Emits {@link Severity#WARN} when a swerve
   * motor or Pigeon 2/3 IMU is placed on a shared-SPI bus ({@code can_s0}/{@code can_s1} or {@code
   * can_s3}/{@code can_s4}) instead of the dedicated {@code can_s2} bus.
   *
   * @param deviceName human-readable device label
   * @param busName configured CAN bus name
   * @param role device workload classification
   * @return fail-closed invariant result
   */
  public static CheckResult validateCtreCanBus(String deviceName, String busName, CanBusRole role) {
    String label =
        (deviceName == null || deviceName.isBlank()) ? "<unnamed-can-device>" : deviceName.trim();
    String checkName = "CanBus:" + label;

    if (role == null) {
      return new CheckResult(
          checkName, Severity.FAIL, "CAN bus role is null for " + label + "; failing closed.");
    }
    if (busName == null) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "CTRE CAN bus name is null on SystemCore; explicitly specify can_s0..can_s4 "
              + "(recommended: dedicated can_s2 for swerve + Pigeon 2/3).");
    }
    if (busName.isEmpty() || busName.isBlank()) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "Empty CTRE CAN bus name \"\" is invalid on SystemCore; explicitly target "
              + "can_s0..can_s4 (recommended: dedicated can_s2 for swerve + Pigeon 2/3).");
    }
    if ("rio".equalsIgnoreCase(busName.trim())) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "Legacy roboRIO CAN bus name \""
              + busName
              + "\" is invalid on SystemCore; explicitly target can_s0..can_s4 "
              + "(recommended: dedicated can_s2 for swerve + Pigeon 2/3).");
    }
    if (!isValidSystemCoreCanBus(busName)) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "Unrecognized SystemCore CAN bus name \""
              + busName
              + "\"; must be one of can_s0, can_s1, can_s2, can_s3, can_s4 "
              + "(recommended: dedicated can_s2 for swerve + Pigeon 2/3).");
    }

    if ((role == CanBusRole.SWERVE_DRIVE_OR_STEER || role == CanBusRole.PIGEON_IMU)
        && !isDedicatedSpiCanBus(busName)) {
      String peerBus = sharedSpiPeer(busName);
      return new CheckResult(
          checkName,
          Severity.WARN,
          "High-rate "
              + role
              + " device is on shared-SPI bus "
              + busName
              + " (shares SPI with "
              + peerBus
              + "); recommend moving swerve + Pigeon 2/3 to dedicated "
              + RECOMMENDED_SWERVE_IMU_CAN_BUS
              + ".");
    }

    return new CheckResult(
        checkName,
        Severity.PASS,
        "Explicit SystemCore CAN bus "
            + busName
            + (isDedicatedSpiCanBus(busName) ? " (dedicated SPI)" : " (shared SPI)")
            + " valid for "
            + role
            + ".");
  }

  /**
   * Validates an entire SystemCore CAN bus layout, checking every individual assignment plus
   * swerve/Pigeon 2/3 bus co-location for time-synchronized odometry.
   *
   * @param assignments device-to-bus assignments (must be non-null and non-empty)
   * @return aggregate audit report
   */
  public static AuditReport validateCanBusLayout(List<CanBusAssignment> assignments) {
    List<CheckResult> results = new ArrayList<>();
    if (assignments == null || assignments.isEmpty()) {
      results.add(
          new CheckResult(
              "CanBusLayout",
              Severity.FAIL,
              "CAN bus assignments list is null or empty; cannot verify SystemCore bus layout."));
      return buildReport(results);
    }

    Set<String> swerveBuses = new LinkedHashSet<>();
    Set<String> pigeonBuses = new LinkedHashSet<>();

    for (int i = 0; i < assignments.size(); i++) {
      CanBusAssignment assignment = assignments.get(i);
      if (assignment == null) {
        results.add(
            new CheckResult(
                "CanBus:index-" + i,
                Severity.FAIL,
                "CAN bus assignment entry at index " + i + " is null; failing closed."));
        continue;
      }
      CheckResult item =
          validateCtreCanBus(assignment.deviceName(), assignment.busName(), assignment.role());
      results.add(item);

      if (!item.isFail()) {
        if (assignment.role() == CanBusRole.SWERVE_DRIVE_OR_STEER) {
          swerveBuses.add(assignment.busName());
        } else if (assignment.role() == CanBusRole.PIGEON_IMU) {
          pigeonBuses.add(assignment.busName());
        }
      }
    }

    if (!swerveBuses.isEmpty() && !pigeonBuses.isEmpty()) {
      Set<String> combined = new LinkedHashSet<>(swerveBuses);
      combined.addAll(pigeonBuses);
      if (combined.size() > 1) {
        results.add(
            new CheckResult(
                "CanBus:SwerveImuColocation",
                Severity.WARN,
                "Swerve drivetrain buses "
                    + swerveBuses
                    + " and Pigeon 2/3 IMU buses "
                    + pigeonBuses
                    + " are split across multiple CAN buses; co-locate swerve + Pigeon 2/3 on "
                    + "dedicated "
                    + RECOMMENDED_SWERVE_IMU_CAN_BUS
                    + " for time-synchronized odometry."));
      } else {
        String sharedBus = combined.iterator().next();
        results.add(
            new CheckResult(
                "CanBus:SwerveImuColocation",
                Severity.PASS,
                "Swerve drivetrain and Pigeon 2/3 IMU are co-located on " + sharedBus + "."));
      }
    }

    return buildReport(results);
  }

  /**
   * Returns the required software {@link SwitchPolarity} for dry-contact ground-referenced SmartIO
   * switch wiring topologies, or {@link Optional#empty()} when either polarity is valid ({@link
   * SwitchWiring#PUSH_PULL_3V3}) or when the wiring is invalid ({@link
   * SwitchWiring#DRY_CONTACT_TO_3V3}).
   */
  public static Optional<SwitchPolarity> expectedPolarityFor(SwitchWiring wiring) {
    Objects.requireNonNull(wiring, "wiring must not be null");
    return switch (wiring) {
      case DRY_CONTACT_NO_TO_GROUND -> Optional.of(SwitchPolarity.ACTIVE_LOW);
      case DRY_CONTACT_NC_TO_GROUND -> Optional.of(SwitchPolarity.ACTIVE_HIGH);
      case DRY_CONTACT_TO_3V3, PUSH_PULL_3V3 -> Optional.empty();
    };
  }

  /**
   * Converts a raw SmartIO digital input level ({@code true} = 3.3 V HIGH, {@code false} = 0 V LOW)
   * into logical switch assertion state according to {@code polarity}.
   */
  public static boolean isSwitchAsserted(boolean rawDigitalHigh, SwitchPolarity polarity) {
    Objects.requireNonNull(polarity, "polarity must not be null");
    return polarity == SwitchPolarity.ACTIVE_LOW ? !rawDigitalHigh : rawDigitalHigh;
  }

  /**
   * Validates a SmartIO switch/sensor configuration against SystemCore's 3.3 V logic rail and fixed
   * 1.8 kOhm onboard pull-up resistor.
   *
   * <p>Fails closed on null inputs, out-of-range channels, non-finite or over-voltage (> 3.63 V)
   * sensor logic levels, dry-contact switches wired to 3.3 V, and polarity mismatches between
   * physical wiring and software active-low / active-high configuration.
   *
   * @param config SmartIO switch configuration to validate
   * @return fail-closed invariant result
   */
  public static CheckResult validateSmartIoSwitch(SmartIoSwitchConfig config) {
    if (config == null) {
      return new CheckResult(
          "SmartIO:<null>", Severity.FAIL, "SmartIoSwitchConfig is null; failing closed.");
    }

    String label =
        (config.name() == null || config.name().isBlank())
            ? "port-" + config.channel()
            : config.name().trim();
    String checkName = "SmartIO:" + label;

    if (config.channel() < 0 || config.channel() >= SMARTIO_PORT_COUNT) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "SmartIO channel "
              + config.channel()
              + " is out of range [0, "
              + (SMARTIO_PORT_COUNT - 1)
              + "].");
    }
    if (config.wiring() == null) {
      return new CheckResult(
          checkName, Severity.FAIL, "SmartIO switch wiring is null; failing closed.");
    }
    if (config.configuredPolarity() == null) {
      return new CheckResult(
          checkName, Severity.FAIL, "SmartIO switch polarity is null; failing closed.");
    }
    double logicVolts = config.sensorLogicVolts();
    if (!Double.isFinite(logicVolts) || logicVolts <= 0.0) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "SmartIO sensorLogicVolts must be finite and positive; got " + logicVolts + " V.");
    }
    if (logicVolts > SMARTIO_MAX_SAFE_LOGIC_VOLTS) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "SmartIO sensor logic voltage "
              + logicVolts
              + " V exceeds 3.3 V rail limit (max "
              + SMARTIO_MAX_SAFE_LOGIC_VOLTS
              + " V); do not connect 5 V roboRIO-era sensors directly to SystemCore SmartIO.");
    }

    return switch (config.wiring()) {
      case DRY_CONTACT_TO_3V3 ->
          new CheckResult(
              checkName,
              Severity.FAIL,
              "Dry-contact switch wired to 3.3 V is incompatible with SystemCore SmartIO's "
                  + "fixed 1.8 kOhm pull-up to 3.3 V (pin stays stuck HIGH open or closed). "
                  + "Wire the switch to GND and configure ACTIVE_LOW.");
      case DRY_CONTACT_NO_TO_GROUND -> {
        if (config.configuredPolarity() != SwitchPolarity.ACTIVE_LOW) {
          yield new CheckResult(
              checkName,
              Severity.FAIL,
              "Normally-open switch to GND on SmartIO (3.3 V / 1.8 kOhm pull-up) idles HIGH "
                  + "and pulls LOW when actuated; configured "
                  + config.configuredPolarity()
                  + " inverts logic. Set SwitchPolarity.ACTIVE_LOW.");
        }
        yield new CheckResult(
            checkName,
            Severity.PASS,
            "SmartIO port "
                + config.channel()
                + " NO-to-GND switch correctly configured ACTIVE_LOW for 3.3 V / 1.8 kOhm pull-up.");
      }
      case DRY_CONTACT_NC_TO_GROUND -> {
        if (config.configuredPolarity() != SwitchPolarity.ACTIVE_HIGH) {
          yield new CheckResult(
              checkName,
              Severity.FAIL,
              "Normally-closed failsafe switch to GND on SmartIO (3.3 V / 1.8 kOhm pull-up) "
                  + "idles LOW and pulls HIGH when actuated or unplugged; configured "
                  + config.configuredPolarity()
                  + " inverts logic. Set SwitchPolarity.ACTIVE_HIGH.");
        }
        yield new CheckResult(
            checkName,
            Severity.PASS,
            "SmartIO port "
                + config.channel()
                + " NC-to-GND failsafe switch correctly configured ACTIVE_HIGH for 3.3 V / 1.8 kOhm "
                + "pull-up.");
      }
      case PUSH_PULL_3V3 ->
          new CheckResult(
              checkName,
              Severity.PASS,
              "SmartIO port "
                  + config.channel()
                  + " 3.3 V push-pull sensor valid with "
                  + config.configuredPolarity()
                  + " (driver must sink >= 1.83 mA into 1.8 kOhm pull-up).");
    };
  }

  /**
   * Validates a list of SmartIO switch configurations, checking each channel's wiring/polarity
   * invariants and failing closed on duplicate SmartIO port assignments.
   *
   * @param configs SmartIO switch configurations (must be non-null and non-empty)
   * @return aggregate audit report
   */
  public static AuditReport validateSmartIoSwitches(List<SmartIoSwitchConfig> configs) {
    List<CheckResult> results = new ArrayList<>();
    if (configs == null || configs.isEmpty()) {
      results.add(
          new CheckResult(
              "SmartIOLayout",
              Severity.FAIL,
              "SmartIO switch list is null or empty; failing closed."));
      return buildReport(results);
    }

    Map<Integer, String> claimedChannels = new LinkedHashMap<>();
    for (int i = 0; i < configs.size(); i++) {
      SmartIoSwitchConfig cfg = configs.get(i);
      CheckResult item = validateSmartIoSwitch(cfg);
      results.add(item);

      if (cfg != null && cfg.channel() >= 0 && cfg.channel() < SMARTIO_PORT_COUNT) {
        String label =
            (cfg.name() == null || cfg.name().isBlank()) ? "port-" + cfg.channel() : cfg.name();
        String existing = claimedChannels.putIfAbsent(cfg.channel(), label);
        if (existing != null) {
          results.add(
              new CheckResult(
                  "SmartIO:DuplicateChannel-" + cfg.channel(),
                  Severity.FAIL,
                  "Duplicate SmartIO port "
                      + cfg.channel()
                      + " claimed by both \""
                      + existing
                      + "\" and \""
                      + label
                      + "\"."));
        }
      }
    }

    return buildReport(results);
  }

  /**
   * Validates a measured SmartIO voltage readout with the early-image SystemCore ~1.5 V calibration
   * caveat enabled (producing {@link Severity#WARN} in {@code [1.2, 1.8] V}).
   *
   * @param measuredVolts software-reported SmartIO voltage in volts
   * @return invariant result
   */
  public static CheckResult validateSmartIoVoltageReadout(double measuredVolts) {
    return validateSmartIoVoltageReadout(measuredVolts, true);
  }

  /**
   * Validates a software-reported SmartIO rail or pull-up voltage readout against the nominal 3.3 V
   * specification while accounting for the early-image SystemCore ~1.5 V voltage-readout
   * calibration caveat.
   *
   * <p>Behavior by voltage band:
   *
   * <ul>
   *   <li>Non-finite or {@code < 0 V}: {@link Severity#FAIL} (fail closed).
   *   <li>{@code > 3.63 V}: {@link Severity#FAIL} (over-voltage / 5 V backfeed risk on 3.3 V rail).
   *   <li>{@code [2.97 V, 3.63 V]}: {@link Severity#PASS} (nominal 3.3 V +/- 10%).
   *   <li>{@code [1.20 V, 1.80 V]}: {@link Severity#WARN} when {@code
   *       allowEarlyImageCalibrationCaveat} is {@code true} (known early-image SystemCore ~1.5 V
   *       calibration offset; verify 3.3 V physically with a DMM), or {@link Severity#FAIL} when
   *       strict calibrated-image enforcement is requested.
   *   <li>All other low voltages ({@code < 1.20 V} or {@code (1.80 V, 2.97 V)}): {@link
   *       Severity#FAIL} (rail brownout, short to GND, or pull-down fighting the 1.8 kOhm pull-up).
   * </ul>
   *
   * @param measuredVolts software-reported SmartIO voltage in volts
   * @param allowEarlyImageCalibrationCaveat {@code true} to warn instead of failing inside the
   *     early-image {@code [1.2, 1.8] V} calibration offset band
   * @return fail-closed invariant result
   */
  public static CheckResult validateSmartIoVoltageReadout(
      double measuredVolts, boolean allowEarlyImageCalibrationCaveat) {
    String checkName = "SmartIO:VoltageReadout";
    if (!Double.isFinite(measuredVolts) || measuredVolts < 0.0) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "SmartIO voltage readout is invalid (" + measuredVolts + " V); failing closed.");
    }
    if (measuredVolts > SMARTIO_MAX_SAFE_LOGIC_VOLTS) {
      return new CheckResult(
          checkName,
          Severity.FAIL,
          "SmartIO voltage readout "
              + measuredVolts
              + " V exceeds 3.3 V rail limit ("
              + SMARTIO_MAX_SAFE_LOGIC_VOLTS
              + " V max); check for 5 V backfeed.");
    }
    if (measuredVolts >= SMARTIO_MIN_NOMINAL_RAIL_VOLTS) {
      return new CheckResult(
          checkName,
          Severity.PASS,
          "SmartIO voltage readout " + measuredVolts + " V is within nominal 3.3 V rail bounds.");
    }
    if (measuredVolts >= SMARTIO_EARLY_IMAGE_CALIBRATION_MIN_VOLTS
        && measuredVolts <= SMARTIO_EARLY_IMAGE_CALIBRATION_MAX_VOLTS) {
      Severity severity = allowEarlyImageCalibrationCaveat ? Severity.WARN : Severity.FAIL;
      return new CheckResult(
          checkName,
          severity,
          "SmartIO voltage readout "
              + measuredVolts
              + " V falls in the early-image SystemCore ~1.5 V voltage-readout calibration caveat "
              + "band [1.2, 1.8] V; verify actual 3.3 V header voltage with a multimeter and check "
              + "SystemCore OS/HAL image calibration before assuming a rail fault.");
    }
    return new CheckResult(
        checkName,
        Severity.FAIL,
        "SmartIO voltage readout "
            + measuredVolts
            + " V is below nominal 3.3 V range (2.97..3.63 V); inspect the shared 3.3 V / 1 A rail "
            + "for shorts, overload, or an external pull-down fighting the 1.8 kOhm pull-up.");
  }

  /**
   * Runs a combined SystemCore hardware configuration audit covering CAN bus assignments, SmartIO
   * switch polarity configurations, and the SmartIO rail voltage readout.
   *
   * <p>Fails closed if either list is {@code null} or if {@code canAssignments} is empty. An empty
   * {@code smartIoSwitches} list is allowed for robots with no SmartIO switches configured.
   *
   * @param canAssignments device-to-CAN-bus assignments (non-null, non-empty)
   * @param smartIoSwitches SmartIO switch configurations (non-null; may be empty)
   * @param measuredSmartIoRailVolts software-reported SmartIO rail voltage in volts
   * @param allowEarlyImageVoltageCaveat whether the early-image ~1.5 V caveat band yields WARN
   * @return combined fail-closed audit report
   */
  public static AuditReport auditSystemCoreConfig(
      List<CanBusAssignment> canAssignments,
      List<SmartIoSwitchConfig> smartIoSwitches,
      double measuredSmartIoRailVolts,
      boolean allowEarlyImageVoltageCaveat) {
    List<CheckResult> all = new ArrayList<>();
    all.addAll(validateCanBusLayout(canAssignments).results());

    if (smartIoSwitches == null) {
      all.add(
          new CheckResult(
              "SmartIOLayout",
              Severity.FAIL,
              "SmartIO switch list is null; pass List.of() if no SmartIO switches are wired."));
    } else if (!smartIoSwitches.isEmpty()) {
      all.addAll(validateSmartIoSwitches(smartIoSwitches).results());
    }

    all.add(validateSmartIoVoltageReadout(measuredSmartIoRailVolts, allowEarlyImageVoltageCaveat));
    return buildReport(all);
  }

  private static String sharedSpiPeer(String busName) {
    return switch (busName) {
      case "can_s0" -> "can_s1";
      case "can_s1" -> "can_s0";
      case "can_s3" -> "can_s4";
      case "can_s4" -> "can_s3";
      default -> "none";
    };
  }

  private static AuditReport buildReport(List<CheckResult> results) {
    Severity overall = Severity.PASS;
    for (CheckResult item : results) {
      if (item.severity() == Severity.FAIL) {
        overall = Severity.FAIL;
        break;
      }
      if (item.severity() == Severity.WARN) {
        overall = Severity.WARN;
      }
    }
    return new AuditReport(overall, results);
  }
}
