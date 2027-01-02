// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Map;
import java.util.Objects;

/**
 * Design-time estimate of periodic CAN traffic on the five SystemCore buses ({@code can_s0} to
 * {@code can_s4}).
 *
 * <p>Register each periodic status or control frame with its payload size and rate, then query the
 * utilization of each bus. This is a calculation from the frames you register, not a measurement;
 * use {@link CanBusHealthAggregator} for live bus readings. Error frames, retransmissions and
 * unregistered traffic are not included.
 *
 * <p>All frames are data frames with 29-bit extended identifiers, as used by FRC CAN devices, and
 * include the 3-bit interframe space. Every frame is assumed to carry the most stuff bits possible:
 *
 * <ul>
 *   <li>CAN 2.0B: {@code 54 + 8n} stuffable bits, {@code floor((54 + 8n - 1) / 4)} stuff bits and 13
 *       unstuffed trailing bits, where {@code n} is the payload in bytes. Eight bytes take 160 bits.
 *   <li>CAN-FD (ISO 11898-1, bit rate switching on): the arbitration phase (start of frame to BRS,
 *       plus CRC delimiter to interframe space) runs at the nominal bit rate. ESI, DLC, payload,
 *       stuff count and CRC-17 or CRC-21, with their fixed stuff bits, run at the data bit rate. The
 *       CRC delimiter is counted at the slower nominal rate.
 * </ul>
 *
 * <p>Queries do not allocate. Not thread-safe: register and query from the same thread.
 */
public final class CanBusUtilizationEstimator {

  /** Utilization strictly above this percentage is a saturation risk. */
  public static final double SATURATION_RISK_PERCENT = 70.0;

  /** Number of SystemCore CAN buses. */
  public static final int BUS_COUNT = 5;

  /** Highest arbitration-phase bit rate. */
  public static final int MAX_NOMINAL_BITS_PER_SECOND = 1_000_000;

  /** Highest CAN-FD data-phase bit rate accepted. */
  public static final int MAX_DATA_BITS_PER_SECOND = 8_000_000;

  /** Absorbs floating-point summation error so that a load of exactly 70% is not flagged. */
  private static final double ROUNDING_TOLERANCE_PERCENT = 1e-9;

  // CAN 2.0B extended data frame.
  private static final int CLASSIC_STUFFABLE_OVERHEAD_BITS = 54;
  private static final int CLASSIC_UNSTUFFED_BITS = 13;

  // CAN-FD extended data frame.
  private static final int FD_ARBITRATION_STUFFABLE_BITS = 36;
  private static final int FD_TRAILING_NOMINAL_BITS = 13;
  private static final int FD_CONTROL_DATA_PHASE_BITS = 5;
  private static final int FD_STUFF_COUNT_BITS = 4;

  /** The five SystemCore CAN buses. */
  public enum Bus {
    CAN_S0,
    CAN_S1,
    CAN_S2,
    CAN_S3,
    CAN_S4
  }

  /** Protocol used on a bus. */
  public enum BusMode {
    CAN_2_0B,
    CAN_FD
  }

  /**
   * Bit timing of one bus.
   *
   * @param mode protocol
   * @param nominalBitsPerSecond arbitration bit rate, in {@code [1, 1_000_000]}
   * @param dataBitsPerSecond CAN-FD data-phase bit rate, from the nominal rate to 8_000_000; for CAN
   *     2.0B it must equal the nominal rate
   */
  public record BusConfig(BusMode mode, int nominalBitsPerSecond, int dataBitsPerSecond) {

    public BusConfig {
      Objects.requireNonNull(mode, "mode must not be null");
      if (nominalBitsPerSecond < 1 || nominalBitsPerSecond > MAX_NOMINAL_BITS_PER_SECOND) {
        throw new IllegalArgumentException("nominalBitsPerSecond must be in [1, 1000000]");
      }
      if (dataBitsPerSecond < nominalBitsPerSecond
          || dataBitsPerSecond > MAX_DATA_BITS_PER_SECOND) {
        throw new IllegalArgumentException(
            "dataBitsPerSecond must be in [nominalBitsPerSecond, 8000000]");
      }
      if (mode == BusMode.CAN_2_0B && dataBitsPerSecond != nominalBitsPerSecond) {
        throw new IllegalArgumentException("CAN 2.0B has a single bit rate");
      }
    }

    /** Returns CAN 2.0B at 1 Mbps. */
    public static BusConfig classic() {
      return new BusConfig(
          BusMode.CAN_2_0B, MAX_NOMINAL_BITS_PER_SECOND, MAX_NOMINAL_BITS_PER_SECOND);
    }

    /** Returns CAN-FD with the given arbitration and data-phase bit rates. */
    public static BusConfig canFd(int nominalBitsPerSecond, int dataBitsPerSecond) {
      return new BusConfig(BusMode.CAN_FD, nominalBitsPerSecond, dataBitsPerSecond);
    }
  }

  private final BusConfig[] configs = new BusConfig[BUS_COUNT];
  private final double[] utilizationPercent = new double[BUS_COUNT];
  private final int[] frameCounts = new int[BUS_COUNT];

  /** Creates an estimator with all five buses set to CAN 2.0B at 1 Mbps. */
  public CanBusUtilizationEstimator() {
    this(Map.of());
  }

  /**
   * Creates an estimator with per-bus bit timing.
   *
   * @param busConfigs configuration of each bus that is not CAN 2.0B at 1 Mbps
   */
  public CanBusUtilizationEstimator(Map<Bus, BusConfig> busConfigs) {
    Objects.requireNonNull(busConfigs, "busConfigs must not be null");
    for (Bus bus : Bus.values()) {
      BusConfig config = busConfigs.containsKey(bus) ? busConfigs.get(bus) : BusConfig.classic();
      configs[bus.ordinal()] = Objects.requireNonNull(config, "bus config must not be null");
    }
  }

  /**
   * Returns the worst-case time one frame occupies the bus, in seconds.
   *
   * @param config bit timing of the bus
   * @param payloadBytes 0 to 8 for CAN 2.0B; CAN-FD also allows 12, 16, 20, 24, 32, 48 and 64
   * @throws IllegalArgumentException if the payload size is not valid for the protocol
   */
  public static double worstCaseFrameTimeSeconds(BusConfig config, int payloadBytes) {
    Objects.requireNonNull(config, "config must not be null");
    validatePayload(config.mode(), payloadBytes);
    int payloadBits = 8 * payloadBytes;
    if (config.mode() == BusMode.CAN_2_0B) {
      int stuffable = CLASSIC_STUFFABLE_OVERHEAD_BITS + payloadBits;
      int bits = stuffable + maxStuffBits(stuffable) + CLASSIC_UNSTUFFED_BITS;
      return (double) bits / config.nominalBitsPerSecond();
    }

    int arbitrationStuffBits = maxStuffBits(FD_ARBITRATION_STUFFABLE_BITS);
    int nominalBits =
        FD_ARBITRATION_STUFFABLE_BITS + arbitrationStuffBits + FD_TRAILING_NOMINAL_BITS;

    // Dynamic stuffing runs continuously from start of frame to the end of the payload.
    int stuffable = FD_ARBITRATION_STUFFABLE_BITS + FD_CONTROL_DATA_PHASE_BITS + payloadBits;
    int dataStuffBits = maxStuffBits(stuffable) - arbitrationStuffBits;
    int crcBits = payloadBytes <= 16 ? 17 : 21;
    // One fixed stuff bit before the stuff count, then one after every fourth bit.
    int fixedStuffBits = 1 + (FD_STUFF_COUNT_BITS + crcBits) / 4;
    int dataBits =
        FD_CONTROL_DATA_PHASE_BITS
            + payloadBits
            + dataStuffBits
            + FD_STUFF_COUNT_BITS
            + crcBits
            + fixedStuffBits;

    return (double) nominalBits / config.nominalBitsPerSecond()
        + (double) dataBits / config.dataBitsPerSecond();
  }

  /**
   * Adds one periodic status or control frame to a bus. Call once for each frame of each device.
   *
   * @param bus bus that carries the frame
   * @param payloadBytes payload size, as for {@link #worstCaseFrameTimeSeconds}
   * @param frequencyHz frames per second; finite and not negative, where 0 means disabled
   * @throws IllegalArgumentException if an argument is invalid; the estimate is then unchanged
   */
  public void addPeriodicFrame(Bus bus, int payloadBytes, double frequencyHz) {
    int index = indexOf(bus);
    if (!Double.isFinite(frequencyHz) || frequencyHz < 0.0) {
      throw new IllegalArgumentException("frequencyHz must be non-negative and finite");
    }
    double frameSeconds = worstCaseFrameTimeSeconds(configs[index], payloadBytes);
    double updated = utilizationPercent[index] + 100.0 * frequencyHz * frameSeconds;
    if (!Double.isFinite(updated)) {
      throw new IllegalArgumentException("frequencyHz is too large");
    }
    utilizationPercent[index] = updated;
    frameCounts[index]++;
  }

  /** Removes all registered frames. Bus configurations are kept. */
  public void reset() {
    for (int i = 0; i < BUS_COUNT; i++) {
      utilizationPercent[i] = 0.0;
      frameCounts[i] = 0;
    }
  }

  /** Returns the bit timing of a bus. */
  public BusConfig getBusConfig(Bus bus) {
    return configs[indexOf(bus)];
  }

  /** Returns the number of frames registered on a bus. */
  public int getFrameCount(Bus bus) {
    return frameCounts[indexOf(bus)];
  }

  /** Returns the estimated utilization of a bus in percent. Above 100 means oversubscribed. */
  public double getUtilizationPercent(Bus bus) {
    return utilizationPercent[indexOf(bus)];
  }

  /** Returns the utilization of the busiest bus in percent. */
  public double getPeakUtilizationPercent() {
    double peak = 0.0;
    for (int i = 0; i < BUS_COUNT; i++) {
      peak = Math.max(peak, utilizationPercent[i]);
    }
    return peak;
  }

  /** Returns true if a bus is loaded above {@link #SATURATION_RISK_PERCENT}. */
  public boolean isSaturationRisk(Bus bus) {
    return isAboveRiskThreshold(utilizationPercent[indexOf(bus)]);
  }

  /** Returns true if any bus is loaded above {@link #SATURATION_RISK_PERCENT}. */
  public boolean hasSaturationRisk() {
    return isAboveRiskThreshold(getPeakUtilizationPercent());
  }

  private static boolean isAboveRiskThreshold(double percent) {
    return percent > SATURATION_RISK_PERCENT + ROUNDING_TOLERANCE_PERCENT;
  }

  private static int indexOf(Bus bus) {
    return Objects.requireNonNull(bus, "bus must not be null").ordinal();
  }

  /** After the first five equal bits, each stuff bit can start the next run of five. */
  private static int maxStuffBits(int stuffableBits) {
    return (stuffableBits - 1) / 4;
  }

  private static void validatePayload(BusMode mode, int payloadBytes) {
    boolean valid = payloadBytes >= 0 && payloadBytes <= 8;
    if (mode == BusMode.CAN_FD) {
      valid =
          valid
              || switch (payloadBytes) {
                case 12, 16, 20, 24, 32, 48, 64 -> true;
                default -> false;
              };
    }
    if (!valid) {
      throw new IllegalArgumentException(
          "invalid payload size for " + mode + ": " + payloadBytes + " bytes");
    }
  }
}
