// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Arrays;
import java.util.Objects;

/**
 * Pure-Java, zero-GC-friendly CAN bus health aggregator for 50 to 250 Hz robot loops.
 *
 * <p>Tracks rolling CAN bus utilization percentage, monotonic bus-off and TX-full error counter
 * deltas (handling controller counter resets safely), sample-gap dropouts, and brownout-correlated
 * dropouts using fixed-size primitive ring buffers allocated once at construction time.
 *
 * <p>All hot-path methods ({@link #recordSample}, primitive getters, {@link #getHealthStatus}, and
 * {@link #copyMetricsTo}) perform zero heap allocations and require no native HAL/JNI libraries.
 */
public final class CanBusHealthAggregator {

  private static final byte FLAG_BROWNOUT = 1 << 0;
  private static final byte FLAG_DROPOUT = 1 << 1;
  private static final byte FLAG_BROWNOUT_CORRELATED_DROPOUT = 1 << 2;
  private static final byte FLAG_GAP_DROPOUT = 1 << 3;

  /** High-level CAN bus health classification derived from rolling window metrics. */
  public enum HealthStatus {
    /** No valid CAN status samples have been recorded yet. */
    NO_DATA,
    /** Bus utilization, error deltas, and voltage are within nominal operating bounds. */
    HEALTHY,
    /** Elevated bus utilization, transient errors/dropouts, or recent brownout detected. */
    DEGRADED,
    /** Sustained high utilization, bus-off error, repeated dropouts, or stale telemetry gap. */
    CRITICAL
  }

  /**
   * Immutable configuration controlling ring-buffer sizing, brownout correlation, and health
   * thresholds.
   *
   * @param windowSize fixed ring-buffer capacity in samples (must be {@code >= 2})
   * @param brownoutVoltageThresholdVolts battery rail threshold in volts at or below which a tick
   *     is treated as browned out (must be finite and {@code > 0})
   * @param brownoutCorrelationWindowSec lookback window in seconds within which a dropout following
   *     a brownout is classified as brownout-correlated (must be finite and {@code >= 0})
   * @param dropoutGapThresholdSec inter-sample gap in seconds above which a silent telemetry
   *     dropout is recorded (must be finite and {@code > 0})
   * @param warningUtilizationPercent rolling mean utilization percentage in {@code (0, 100]} that
   *     triggers {@link HealthStatus#DEGRADED}
   * @param criticalUtilizationPercent rolling mean utilization percentage in {@code
   *     [warningUtilizationPercent, 100]} that triggers {@link HealthStatus#CRITICAL}
   * @param criticalTxFullDelta rolling TX-full delta count ({@code >= 1}) that triggers {@link
   *     HealthStatus#CRITICAL}
   * @param criticalDropoutCount rolling dropout event count ({@code >= 1}) that triggers {@link
   *     HealthStatus#CRITICAL}
   */
  public record Config(
      int windowSize,
      double brownoutVoltageThresholdVolts,
      double brownoutCorrelationWindowSec,
      double dropoutGapThresholdSec,
      double warningUtilizationPercent,
      double criticalUtilizationPercent,
      int criticalTxFullDelta,
      int criticalDropoutCount) {

    public static final int DEFAULT_WINDOW_SIZE = 50;
    public static final double DEFAULT_BROWNOUT_VOLTAGE_VOLTS = 6.8;
    public static final double DEFAULT_BROWNOUT_CORRELATION_WINDOW_SEC = 0.50;
    public static final double DEFAULT_DROPOUT_GAP_THRESHOLD_SEC = 0.10;
    public static final double DEFAULT_WARNING_UTILIZATION_PERCENT = 70.0;
    public static final double DEFAULT_CRITICAL_UTILIZATION_PERCENT = 85.0;
    public static final int DEFAULT_CRITICAL_TX_FULL_DELTA = 5;
    public static final int DEFAULT_CRITICAL_DROPOUT_COUNT = 3;

    public Config {
      if (windowSize < 2) {
        throw new IllegalArgumentException("windowSize must be >= 2");
      }
      if (!Double.isFinite(brownoutVoltageThresholdVolts) || brownoutVoltageThresholdVolts <= 0.0) {
        throw new IllegalArgumentException(
            "brownoutVoltageThresholdVolts must be positive and finite");
      }
      if (!Double.isFinite(brownoutCorrelationWindowSec) || brownoutCorrelationWindowSec < 0.0) {
        throw new IllegalArgumentException(
            "brownoutCorrelationWindowSec must be non-negative and finite");
      }
      if (!Double.isFinite(dropoutGapThresholdSec) || dropoutGapThresholdSec <= 0.0) {
        throw new IllegalArgumentException("dropoutGapThresholdSec must be positive and finite");
      }
      if (!Double.isFinite(warningUtilizationPercent)
          || warningUtilizationPercent <= 0.0
          || warningUtilizationPercent > 100.0) {
        throw new IllegalArgumentException(
            "warningUtilizationPercent must be finite and in (0, 100]");
      }
      if (!Double.isFinite(criticalUtilizationPercent)
          || criticalUtilizationPercent < warningUtilizationPercent
          || criticalUtilizationPercent > 100.0) {
        throw new IllegalArgumentException(
            "criticalUtilizationPercent must be finite and in [warningUtilizationPercent, 100]");
      }
      if (criticalTxFullDelta < 1) {
        throw new IllegalArgumentException("criticalTxFullDelta must be >= 1");
      }
      if (criticalDropoutCount < 1) {
        throw new IllegalArgumentException("criticalDropoutCount must be >= 1");
      }
    }

    /** Returns default 50-sample (1.0 s at 50 Hz) FRC CAN health thresholds. */
    public static Config defaults() {
      return new Config(
          DEFAULT_WINDOW_SIZE,
          DEFAULT_BROWNOUT_VOLTAGE_VOLTS,
          DEFAULT_BROWNOUT_CORRELATION_WINDOW_SEC,
          DEFAULT_DROPOUT_GAP_THRESHOLD_SEC,
          DEFAULT_WARNING_UTILIZATION_PERCENT,
          DEFAULT_CRITICAL_UTILIZATION_PERCENT,
          DEFAULT_CRITICAL_TX_FULL_DELTA,
          DEFAULT_CRITICAL_DROPOUT_COUNT);
    }

    /** Returns default thresholds with a custom rolling {@code windowSize}. */
    public static Config withWindowSize(int windowSize) {
      return new Config(
          windowSize,
          DEFAULT_BROWNOUT_VOLTAGE_VOLTS,
          DEFAULT_BROWNOUT_CORRELATION_WINDOW_SEC,
          DEFAULT_DROPOUT_GAP_THRESHOLD_SEC,
          DEFAULT_WARNING_UTILIZATION_PERCENT,
          DEFAULT_CRITICAL_UTILIZATION_PERCENT,
          DEFAULT_CRITICAL_TX_FULL_DELTA,
          DEFAULT_CRITICAL_DROPOUT_COUNT);
    }
  }

  /**
   * Reusable mutable metrics container for zero-allocation atomic snapshots via {@link
   * #copyMetricsTo(HealthMetrics)}.
   */
  public static final class HealthMetrics {
    private HealthStatus status = HealthStatus.NO_DATA;
    private int windowSampleCount = 0;
    private long totalSampleCount = 0L;
    private long rejectedSampleCount = 0L;
    private double latestUtilizationPercent = 0.0;
    private double rollingMeanUtilizationPercent = 0.0;
    private double rollingPeakUtilizationPercent = 0.0;
    private long rollingBusOffDelta = 0L;
    private long rollingTxFullDelta = 0L;
    private long totalBusOffDelta = 0L;
    private long totalTxFullDelta = 0L;
    private int rollingDropoutCount = 0;
    private int rollingBrownoutCorrelatedDropoutCount = 0;
    private int rollingUnexplainedDropoutCount = 0;
    private long totalDropoutCount = 0L;
    private long totalBrownoutCorrelatedDropoutCount = 0L;
    private int rollingBrownoutTickCount = 0;
    private double rollingMinBatteryVoltageVolts = Double.NaN;
    private double rollingBrownoutCorrelationRatio = 0.0;
    private double windowSpanSec = 0.0;

    /** Creates an empty reusable metrics container. */
    public HealthMetrics() {}

    public HealthStatus getStatus() {
      return status;
    }

    public int getWindowSampleCount() {
      return windowSampleCount;
    }

    public long getTotalSampleCount() {
      return totalSampleCount;
    }

    public long getRejectedSampleCount() {
      return rejectedSampleCount;
    }

    public double getLatestUtilizationPercent() {
      return latestUtilizationPercent;
    }

    public double getRollingMeanUtilizationPercent() {
      return rollingMeanUtilizationPercent;
    }

    public double getRollingPeakUtilizationPercent() {
      return rollingPeakUtilizationPercent;
    }

    public long getRollingBusOffDelta() {
      return rollingBusOffDelta;
    }

    public long getRollingTxFullDelta() {
      return rollingTxFullDelta;
    }

    public long getTotalBusOffDelta() {
      return totalBusOffDelta;
    }

    public long getTotalTxFullDelta() {
      return totalTxFullDelta;
    }

    public int getRollingDropoutCount() {
      return rollingDropoutCount;
    }

    public int getRollingBrownoutCorrelatedDropoutCount() {
      return rollingBrownoutCorrelatedDropoutCount;
    }

    public int getRollingUnexplainedDropoutCount() {
      return rollingUnexplainedDropoutCount;
    }

    public long getTotalDropoutCount() {
      return totalDropoutCount;
    }

    public long getTotalBrownoutCorrelatedDropoutCount() {
      return totalBrownoutCorrelatedDropoutCount;
    }

    public int getRollingBrownoutTickCount() {
      return rollingBrownoutTickCount;
    }

    public double getRollingMinBatteryVoltageVolts() {
      return rollingMinBatteryVoltageVolts;
    }

    public double getRollingBrownoutCorrelationRatio() {
      return rollingBrownoutCorrelationRatio;
    }

    public double getWindowSpanSec() {
      return windowSpanSec;
    }
  }

  private final Config config;
  private final int capacity;

  // Fixed-size primitive ring buffers allocated once in constructor (zero per-tick allocations).
  private final double[] timestampsSec;
  private final double[] utilizationsPercent;
  private final int[] busOffDeltas;
  private final int[] txFullDeltas;
  private final double[] batteryVoltagesVolts;
  private final byte[] flags;

  private int head = 0;
  private int windowCount = 0;

  private double rollingUtilizationSum = 0.0;
  private long rollingBusOffDeltaSum = 0L;
  private long rollingTxFullDeltaSum = 0L;
  private int rollingDropoutCount = 0;
  private int rollingBrownoutCorrelatedDropoutCount = 0;
  private int rollingBrownoutTickCount = 0;

  private boolean hasBaseline = false;
  private double lastTimestampSec = Double.NaN;
  private int lastBusOffCount = 0;
  private int lastTxFullCount = 0;
  private double lastBrownoutTimestampSec = Double.NaN;
  private double lastSampleGapSec = 0.0;

  private long totalSampleCount = 0L;
  private long rejectedSampleCount = 0L;
  private long totalBusOffDelta = 0L;
  private long totalTxFullDelta = 0L;
  private long totalDropoutCount = 0L;
  private long totalBrownoutCorrelatedDropoutCount = 0L;
  private long totalBrownoutTickCount = 0L;
  private long counterResetCount = 0L;

  /** Creates a CAN bus health aggregator with {@link Config#defaults()}. */
  public CanBusHealthAggregator() {
    this(Config.defaults());
  }

  /** Creates a CAN bus health aggregator with default thresholds and custom {@code windowSize}. */
  public CanBusHealthAggregator(int windowSize) {
    this(Config.withWindowSize(windowSize));
  }

  /** Creates a CAN bus health aggregator with explicit {@link Config}. */
  public CanBusHealthAggregator(Config config) {
    this.config = Objects.requireNonNull(config, "config must not be null");
    this.capacity = config.windowSize();
    this.timestampsSec = new double[capacity];
    this.utilizationsPercent = new double[capacity];
    this.busOffDeltas = new int[capacity];
    this.txFullDeltas = new int[capacity];
    this.batteryVoltagesVolts = new double[capacity];
    this.flags = new byte[capacity];
  }

  /**
   * Converts a fractional CAN utilization ratio in {@code [0.0, 1.0]} (such as WPILib's {@code
   * CANStatus.percentBusUtilization}) into a percentage in {@code [0.0, 100.0]}.
   *
   * @param utilizationRatio bus utilization ratio in {@code [0.0, 1.0]}
   * @return bus utilization percentage in {@code [0.0, 100.0]}
   */
  public static double utilizationRatioToPercent(double utilizationRatio) {
    if (!Double.isFinite(utilizationRatio) || utilizationRatio < 0.0 || utilizationRatio > 1.0) {
      throw new IllegalArgumentException("utilizationRatio must be finite and in [0.0, 1.0]");
    }
    return utilizationRatio * 100.0;
  }

  /**
   * Records a strictly monotonic CAN bus health sample without allocating heap memory.
   *
   * <p>The first accepted sample establishes the baseline for cumulative {@code busOffCount} and
   * {@code txFullCount} counters (with initial deltas of {@code 0}). If either counter decreases
   * relative to the previous sample (for example, after a CAN controller reset), the reset is
   * tracked via {@link #getCounterResetCount()} and the current counter value is recorded as the
   * non-negative delta since reset.
   *
   * <p>Samples with non-finite values, out-of-range utilization or voltage, negative counters, or
   * non-increasing timestamps are rejected safely without mutating the rolling window.
   *
   * @param timestampSec monotonic robot timestamp in seconds (must be finite and {@code >= 0})
   * @param utilizationPercent bus utilization percentage in {@code [0.0, 100.0]}
   * @param busOffCount cumulative CAN bus-off counter ({@code >= 0})
   * @param txFullCount cumulative CAN TX-full counter ({@code >= 0})
   * @param batteryVoltageVolts battery rail voltage in volts (must be finite and {@code >= 0})
   * @param brownoutActive {@code true} if the controller reports an active brownout state
   * @return {@code true} if the sample was accepted; {@code false} if rejected
   */
  public synchronized boolean recordSample(
      double timestampSec,
      double utilizationPercent,
      int busOffCount,
      int txFullCount,
      double batteryVoltageVolts,
      boolean brownoutActive) {
    if (!Double.isFinite(timestampSec)
        || timestampSec < 0.0
        || !Double.isFinite(utilizationPercent)
        || utilizationPercent < 0.0
        || utilizationPercent > 100.0
        || busOffCount < 0
        || txFullCount < 0
        || !Double.isFinite(batteryVoltageVolts)
        || batteryVoltageVolts < 0.0) {
      rejectedSampleCount++;
      return false;
    }

    if (hasBaseline && timestampSec <= lastTimestampSec) {
      rejectedSampleCount++;
      return false;
    }

    int busOffDelta = 0;
    int txFullDelta = 0;
    double gapSec = 0.0;
    boolean gapDropout = false;

    if (hasBaseline) {
      gapSec = timestampSec - lastTimestampSec;
      gapDropout = gapSec > config.dropoutGapThresholdSec();

      boolean resetDetected = false;
      if (busOffCount >= lastBusOffCount) {
        busOffDelta = busOffCount - lastBusOffCount;
      } else {
        busOffDelta = busOffCount;
        resetDetected = true;
      }

      if (txFullCount >= lastTxFullCount) {
        txFullDelta = txFullCount - lastTxFullCount;
      } else {
        txFullDelta = txFullCount;
        resetDetected = true;
      }

      if (resetDetected) {
        counterResetCount++;
      }
    }

    boolean isBrownout =
        brownoutActive || batteryVoltageVolts <= config.brownoutVoltageThresholdVolts();
    boolean isDropout = busOffDelta > 0 || txFullDelta > 0 || gapDropout;

    boolean brownoutCorrelated = false;
    if (isDropout) {
      if (isBrownout) {
        brownoutCorrelated = true;
      } else if (Double.isFinite(lastBrownoutTimestampSec)) {
        double sinceBrownout = timestampSec - lastBrownoutTimestampSec;
        if (sinceBrownout >= 0.0 && sinceBrownout <= config.brownoutCorrelationWindowSec()) {
          brownoutCorrelated = true;
        } else if (gapDropout && hasBaseline) {
          double sinceBrownoutAtGapStart = lastTimestampSec - lastBrownoutTimestampSec;
          if (sinceBrownoutAtGapStart >= 0.0
              && sinceBrownoutAtGapStart <= config.brownoutCorrelationWindowSec()) {
            brownoutCorrelated = true;
          }
        }
      }
    }

    if (isBrownout) {
      lastBrownoutTimestampSec = timestampSec;
    }

    if (windowCount == capacity) {
      rollingUtilizationSum -= utilizationsPercent[head];
      rollingBusOffDeltaSum -= busOffDeltas[head];
      rollingTxFullDeltaSum -= txFullDeltas[head];
      byte evictedFlags = flags[head];
      if ((evictedFlags & FLAG_BROWNOUT) != 0) {
        rollingBrownoutTickCount--;
      }
      if ((evictedFlags & FLAG_DROPOUT) != 0) {
        rollingDropoutCount--;
      }
      if ((evictedFlags & FLAG_BROWNOUT_CORRELATED_DROPOUT) != 0) {
        rollingBrownoutCorrelatedDropoutCount--;
      }
    } else {
      windowCount++;
    }

    byte sampleFlags = 0;
    if (isBrownout) {
      sampleFlags |= FLAG_BROWNOUT;
      rollingBrownoutTickCount++;
      totalBrownoutTickCount++;
    }
    if (isDropout) {
      sampleFlags |= FLAG_DROPOUT;
      rollingDropoutCount++;
      totalDropoutCount++;
    }
    if (brownoutCorrelated) {
      sampleFlags |= FLAG_BROWNOUT_CORRELATED_DROPOUT;
      rollingBrownoutCorrelatedDropoutCount++;
      totalBrownoutCorrelatedDropoutCount++;
    }
    if (gapDropout) {
      sampleFlags |= FLAG_GAP_DROPOUT;
    }

    timestampsSec[head] = timestampSec;
    utilizationsPercent[head] = utilizationPercent;
    busOffDeltas[head] = busOffDelta;
    txFullDeltas[head] = txFullDelta;
    batteryVoltagesVolts[head] = batteryVoltageVolts;
    flags[head] = sampleFlags;

    rollingUtilizationSum += utilizationPercent;
    rollingBusOffDeltaSum += busOffDelta;
    rollingTxFullDeltaSum += txFullDelta;

    head = (head + 1) % capacity;

    // Re-sum on every full wrap to prevent long-match floating-point drift.
    if (head == 0 && windowCount == capacity) {
      double exactSum = 0.0;
      for (int i = 0; i < capacity; i++) {
        exactSum += utilizationsPercent[i];
      }
      rollingUtilizationSum = exactSum;
    }

    hasBaseline = true;
    lastTimestampSec = timestampSec;
    lastBusOffCount = busOffCount;
    lastTxFullCount = txFullCount;
    lastSampleGapSec = gapSec;

    totalSampleCount++;
    totalBusOffDelta += busOffDelta;
    totalTxFullDelta += txFullDelta;

    return true;
  }

  /** Resets all rolling buffers, baselines, and counters without allocating new arrays. */
  public synchronized void reset() {
    Arrays.fill(timestampsSec, 0.0);
    Arrays.fill(utilizationsPercent, 0.0);
    Arrays.fill(busOffDeltas, 0);
    Arrays.fill(txFullDeltas, 0);
    Arrays.fill(batteryVoltagesVolts, 0.0);
    Arrays.fill(flags, (byte) 0);

    head = 0;
    windowCount = 0;

    rollingUtilizationSum = 0.0;
    rollingBusOffDeltaSum = 0L;
    rollingTxFullDeltaSum = 0L;
    rollingDropoutCount = 0;
    rollingBrownoutCorrelatedDropoutCount = 0;
    rollingBrownoutTickCount = 0;

    hasBaseline = false;
    lastTimestampSec = Double.NaN;
    lastBusOffCount = 0;
    lastTxFullCount = 0;
    lastBrownoutTimestampSec = Double.NaN;
    lastSampleGapSec = 0.0;

    totalSampleCount = 0L;
    rejectedSampleCount = 0L;
    totalBusOffDelta = 0L;
    totalTxFullDelta = 0L;
    totalDropoutCount = 0L;
    totalBrownoutCorrelatedDropoutCount = 0L;
    totalBrownoutTickCount = 0L;
    counterResetCount = 0L;
  }

  public Config getConfig() {
    return config;
  }

  public int getWindowCapacity() {
    return capacity;
  }

  public synchronized boolean hasSamples() {
    return windowCount > 0;
  }

  public synchronized int getWindowSampleCount() {
    return windowCount;
  }

  public synchronized long getTotalSampleCount() {
    return totalSampleCount;
  }

  public synchronized long getRejectedSampleCount() {
    return rejectedSampleCount;
  }

  public synchronized long getCounterResetCount() {
    return counterResetCount;
  }

  /** Returns the timestamp of the most recent accepted sample, or {@code Double.NaN} if empty. */
  public synchronized double getLastTimestampSec() {
    return lastTimestampSec;
  }

  /** Returns the timestamp of the oldest sample currently in the rolling window, or {@code NaN}. */
  public synchronized double getOldestTimestampSec() {
    if (windowCount == 0) {
      return Double.NaN;
    }
    return timestampsSec[oldestIndex()];
  }

  /** Returns the elapsed time span in seconds across the current rolling window. */
  public synchronized double getWindowSpanSec() {
    if (windowCount < 2) {
      return 0.0;
    }
    return timestampsSec[latestIndex()] - timestampsSec[oldestIndex()];
  }

  /** Returns the inter-sample time delta in seconds of the most recent accepted sample. */
  public synchronized double getLastSampleGapSec() {
    return lastSampleGapSec;
  }

  /** Returns the most recent CAN utilization percentage, or {@code 0.0} if empty. */
  public synchronized double getLatestUtilizationPercent() {
    if (windowCount == 0) {
      return 0.0;
    }
    return utilizationsPercent[latestIndex()];
  }

  /** Returns the rolling mean CAN utilization percentage in {@code [0.0, 100.0]}. */
  public synchronized double getRollingMeanUtilizationPercent() {
    if (windowCount == 0) {
      return 0.0;
    }
    double mean = rollingUtilizationSum / windowCount;
    if (mean < 0.0) {
      return 0.0;
    }
    return Math.min(100.0, mean);
  }

  /** Returns the rolling peak CAN utilization percentage in {@code [0.0, 100.0]}. */
  public synchronized double getRollingPeakUtilizationPercent() {
    if (windowCount == 0) {
      return 0.0;
    }
    double peak = 0.0;
    for (int i = 0; i < windowCount; i++) {
      double value = utilizationsPercent[i];
      if (value > peak) {
        peak = value;
      }
    }
    return peak;
  }

  /** Returns the minimum battery voltage in the rolling window, or {@code Double.NaN} if empty. */
  public synchronized double getRollingMinBatteryVoltageVolts() {
    if (windowCount == 0) {
      return Double.NaN;
    }
    double minVoltage = Double.POSITIVE_INFINITY;
    for (int i = 0; i < windowCount; i++) {
      double value = batteryVoltagesVolts[i];
      if (value < minVoltage) {
        minVoltage = value;
      }
    }
    return minVoltage;
  }

  /** Returns the bus-off error delta recorded on the latest accepted sample. */
  public synchronized int getLastBusOffDelta() {
    return windowCount == 0 ? 0 : busOffDeltas[latestIndex()];
  }

  /** Returns the TX-full error delta recorded on the latest accepted sample. */
  public synchronized int getLastTxFullDelta() {
    return windowCount == 0 ? 0 : txFullDeltas[latestIndex()];
  }

  /** Returns the sum of bus-off deltas across the current rolling window. */
  public synchronized long getRollingBusOffDelta() {
    return rollingBusOffDeltaSum;
  }

  /** Returns the sum of TX-full deltas across the current rolling window. */
  public synchronized long getRollingTxFullDelta() {
    return rollingTxFullDeltaSum;
  }

  /** Returns the cumulative sum of bus-off deltas across all accepted samples. */
  public synchronized long getTotalBusOffDelta() {
    return totalBusOffDelta;
  }

  /** Returns the cumulative sum of TX-full deltas across all accepted samples. */
  public synchronized long getTotalTxFullDelta() {
    return totalTxFullDelta;
  }

  /** Returns the number of dropout ticks in the current rolling window. */
  public synchronized int getRollingDropoutCount() {
    return rollingDropoutCount;
  }

  /** Returns the number of brownout-correlated dropout ticks in the current rolling window. */
  public synchronized int getRollingBrownoutCorrelatedDropoutCount() {
    return rollingBrownoutCorrelatedDropoutCount;
  }

  /** Returns the number of non-brownout (unexplained) dropout ticks in the current window. */
  public synchronized int getRollingUnexplainedDropoutCount() {
    return rollingDropoutCount - rollingBrownoutCorrelatedDropoutCount;
  }

  /** Returns the total number of dropout ticks across all accepted samples. */
  public synchronized long getTotalDropoutCount() {
    return totalDropoutCount;
  }

  /** Returns the total number of brownout-correlated dropout ticks across all accepted samples. */
  public synchronized long getTotalBrownoutCorrelatedDropoutCount() {
    return totalBrownoutCorrelatedDropoutCount;
  }

  /** Returns the total number of non-brownout dropout ticks across all accepted samples. */
  public synchronized long getTotalUnexplainedDropoutCount() {
    return totalDropoutCount - totalBrownoutCorrelatedDropoutCount;
  }

  /**
   * Returns the fraction of rolling dropouts correlated with a brownout in {@code [0.0, 1.0]}, or
   * {@code 0.0} when no rolling dropouts occurred.
   */
  public synchronized double getRollingBrownoutCorrelationRatio() {
    return rollingDropoutCount > 0
        ? (double) rollingBrownoutCorrelatedDropoutCount / rollingDropoutCount
        : 0.0;
  }

  /**
   * Returns the fraction of lifetime dropouts correlated with a brownout in {@code [0.0, 1.0]}, or
   * {@code 0.0} when no dropouts occurred.
   */
  public synchronized double getTotalBrownoutCorrelationRatio() {
    return totalDropoutCount > 0L
        ? (double) totalBrownoutCorrelatedDropoutCount / totalDropoutCount
        : 0.0;
  }

  /** Returns the number of brownout ticks in the current rolling window. */
  public synchronized int getRollingBrownoutTickCount() {
    return rollingBrownoutTickCount;
  }

  /** Returns the total number of brownout ticks across all accepted samples. */
  public synchronized long getTotalBrownoutTickCount() {
    return totalBrownoutTickCount;
  }

  /** Returns {@code true} if the most recent accepted sample was classified as a dropout. */
  public synchronized boolean isLastSampleDropout() {
    return windowCount > 0 && (flags[latestIndex()] & FLAG_DROPOUT) != 0;
  }

  /**
   * Returns {@code true} if the most recent accepted sample was classified as a brownout-correlated
   * dropout.
   */
  public synchronized boolean isLastSampleBrownoutCorrelatedDropout() {
    return windowCount > 0 && (flags[latestIndex()] & FLAG_BROWNOUT_CORRELATED_DROPOUT) != 0;
  }

  /** Returns {@code true} if the most recent accepted sample had an inter-sample gap dropout. */
  public synchronized boolean isLastSampleGapDropout() {
    return windowCount > 0 && (flags[latestIndex()] & FLAG_GAP_DROPOUT) != 0;
  }

  /** Evaluates health status strictly from the rolling window metrics. */
  public synchronized HealthStatus getHealthStatus() {
    if (windowCount == 0) {
      return HealthStatus.NO_DATA;
    }
    double meanUtil = getRollingMeanUtilizationPercent();
    double peakUtil = getRollingPeakUtilizationPercent();
    if (rollingBusOffDeltaSum > 0L
        || meanUtil >= config.criticalUtilizationPercent()
        || rollingTxFullDeltaSum >= config.criticalTxFullDelta()
        || rollingDropoutCount >= config.criticalDropoutCount()) {
      return HealthStatus.CRITICAL;
    }
    if (meanUtil >= config.warningUtilizationPercent()
        || peakUtil >= config.criticalUtilizationPercent()
        || rollingTxFullDeltaSum > 0L
        || rollingDropoutCount > 0
        || rollingBrownoutTickCount > 0) {
      return HealthStatus.DEGRADED;
    }
    return HealthStatus.HEALTHY;
  }

  /**
   * Evaluates health status including a live staleness check against {@code nowSec}. Fails closed
   * to {@link HealthStatus#CRITICAL} if {@code nowSec} is invalid or if no sample has arrived
   * within {@link Config#dropoutGapThresholdSec()}.
   */
  public synchronized HealthStatus evaluateHealthStatus(double nowSec) {
    if (!Double.isFinite(nowSec) || nowSec < 0.0) {
      return HealthStatus.CRITICAL;
    }
    if (windowCount == 0) {
      return HealthStatus.NO_DATA;
    }
    if ((nowSec - lastTimestampSec) > config.dropoutGapThresholdSec()) {
      return HealthStatus.CRITICAL;
    }
    return getHealthStatus();
  }

  /**
   * Copies an atomic, zero-allocation snapshot of current rolling and lifetime metrics into {@code
   * target}.
   */
  public synchronized void copyMetricsTo(HealthMetrics target) {
    Objects.requireNonNull(target, "target must not be null");
    populateMetrics(target, getHealthStatus());
  }

  /**
   * Copies an atomic, zero-allocation snapshot of current rolling and lifetime metrics into {@code
   * target}, evaluating live telemetry staleness against {@code nowSec}.
   */
  public synchronized void copyMetricsTo(HealthMetrics target, double nowSec) {
    Objects.requireNonNull(target, "target must not be null");
    populateMetrics(target, evaluateHealthStatus(nowSec));
  }

  private void populateMetrics(HealthMetrics target, HealthStatus status) {
    target.status = status;
    target.windowSampleCount = windowCount;
    target.totalSampleCount = totalSampleCount;
    target.rejectedSampleCount = rejectedSampleCount;
    target.latestUtilizationPercent = getLatestUtilizationPercent();
    target.rollingMeanUtilizationPercent = getRollingMeanUtilizationPercent();
    target.rollingPeakUtilizationPercent = getRollingPeakUtilizationPercent();
    target.rollingBusOffDelta = rollingBusOffDeltaSum;
    target.rollingTxFullDelta = rollingTxFullDeltaSum;
    target.totalBusOffDelta = totalBusOffDelta;
    target.totalTxFullDelta = totalTxFullDelta;
    target.rollingDropoutCount = rollingDropoutCount;
    target.rollingBrownoutCorrelatedDropoutCount = rollingBrownoutCorrelatedDropoutCount;
    target.rollingUnexplainedDropoutCount = getRollingUnexplainedDropoutCount();
    target.totalDropoutCount = totalDropoutCount;
    target.totalBrownoutCorrelatedDropoutCount = totalBrownoutCorrelatedDropoutCount;
    target.rollingBrownoutTickCount = rollingBrownoutTickCount;
    target.rollingMinBatteryVoltageVolts = getRollingMinBatteryVoltageVolts();
    target.rollingBrownoutCorrelationRatio = getRollingBrownoutCorrelationRatio();
    target.windowSpanSec = getWindowSpanSec();
  }

  private int latestIndex() {
    return (head - 1 + capacity) % capacity;
  }

  private int oldestIndex() {
    return (head - windowCount + capacity) % capacity;
  }
}
