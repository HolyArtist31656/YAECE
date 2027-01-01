// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.management.ManagementFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import yaece.util.CanBusHealthAggregator.Config;
import yaece.util.CanBusHealthAggregator.HealthMetrics;
import yaece.util.CanBusHealthAggregator.HealthStatus;

class CanBusHealthAggregatorTest {

  @Test
  void emptyStateReportsNoDataAndSafeDefaults() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator();

    assertFalse(aggregator.hasSamples());
    assertEquals(Config.DEFAULT_WINDOW_SIZE, aggregator.getWindowCapacity());
    assertEquals(0, aggregator.getWindowSampleCount());
    assertEquals(0L, aggregator.getTotalSampleCount());
    assertEquals(0L, aggregator.getRejectedSampleCount());
    assertTrue(Double.isNaN(aggregator.getLastTimestampSec()));
    assertTrue(Double.isNaN(aggregator.getOldestTimestampSec()));
    assertEquals(0.0, aggregator.getWindowSpanSec(), 1e-12);
    assertEquals(0.0, aggregator.getLatestUtilizationPercent(), 1e-12);
    assertEquals(0.0, aggregator.getRollingMeanUtilizationPercent(), 1e-12);
    assertEquals(0.0, aggregator.getRollingPeakUtilizationPercent(), 1e-12);
    assertTrue(Double.isNaN(aggregator.getRollingMinBatteryVoltageVolts()));
    assertEquals(0, aggregator.getLastBusOffDelta());
    assertEquals(0, aggregator.getLastTxFullDelta());
    assertEquals(0L, aggregator.getRollingBusOffDelta());
    assertEquals(0L, aggregator.getRollingTxFullDelta());
    assertEquals(0, aggregator.getRollingDropoutCount());
    assertEquals(0.0, aggregator.getRollingBrownoutCorrelationRatio(), 1e-12);
    assertEquals(0.0, aggregator.getTotalBrownoutCorrelationRatio(), 1e-12);
    assertEquals(HealthStatus.NO_DATA, aggregator.getHealthStatus());
    assertEquals(HealthStatus.NO_DATA, aggregator.evaluateHealthStatus(1.0));
    assertEquals(HealthStatus.CRITICAL, aggregator.evaluateHealthStatus(Double.NaN));
  }

  @Test
  void configAndConstructorRejectInvalidBounds() {
    assertThrows(NullPointerException.class, () -> new CanBusHealthAggregator((Config) null));
    assertThrows(IllegalArgumentException.class, () -> new CanBusHealthAggregator(1));
    assertThrows(IllegalArgumentException.class, () -> new CanBusHealthAggregator(0));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 0.0, 0.5, 0.1, 70.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Config(10, Double.NaN, 0.5, 0.1, 70.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, -0.01, 0.1, 70.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.0, 70.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.1, 0.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.1, 90.0, 85.0, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.1, 70.0, 100.5, 5, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.1, 70.0, 85.0, 0, 3));
    assertThrows(
        IllegalArgumentException.class, () -> new Config(10, 6.8, 0.5, 0.1, 70.0, 85.0, 5, 0));

    assertEquals(0.0, CanBusHealthAggregator.utilizationRatioToPercent(0.0), 1e-12);
    assertEquals(62.5, CanBusHealthAggregator.utilizationRatioToPercent(0.625), 1e-12);
    assertEquals(100.0, CanBusHealthAggregator.utilizationRatioToPercent(1.0), 1e-12);
    assertThrows(
        IllegalArgumentException.class,
        () -> CanBusHealthAggregator.utilizationRatioToPercent(-0.01));
    assertThrows(
        IllegalArgumentException.class,
        () -> CanBusHealthAggregator.utilizationRatioToPercent(1.01));
    assertThrows(
        IllegalArgumentException.class,
        () -> CanBusHealthAggregator.utilizationRatioToPercent(Double.NaN));
  }

  @Test
  void tracksRollingUtilizationMeanPeakAndWindowEviction() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(4);

    assertTrue(aggregator.recordSample(0.02, 20.0, 0, 0, 12.4, false));
    assertTrue(aggregator.recordSample(0.04, 40.0, 0, 0, 12.3, false));
    assertTrue(aggregator.recordSample(0.06, 60.0, 0, 0, 12.2, false));
    assertTrue(aggregator.recordSample(0.08, 80.0, 0, 0, 12.1, false));

    assertEquals(4, aggregator.getWindowSampleCount());
    assertEquals(50.0, aggregator.getRollingMeanUtilizationPercent(), 1e-9);
    assertEquals(80.0, aggregator.getRollingPeakUtilizationPercent(), 1e-9);
    assertEquals(80.0, aggregator.getLatestUtilizationPercent(), 1e-9);
    assertEquals(0.02, aggregator.getOldestTimestampSec(), 1e-12);
    assertEquals(0.08, aggregator.getLastTimestampSec(), 1e-12);
    assertEquals(0.06, aggregator.getWindowSpanSec(), 1e-12);
    assertEquals(12.1, aggregator.getRollingMinBatteryVoltageVolts(), 1e-9);

    // Push 2 more samples to evict 20.0 and 40.0, keeping [60, 80, 30, 30] -> mean 50, peak 80
    assertTrue(aggregator.recordSample(0.10, 30.0, 0, 0, 12.5, false));
    assertTrue(aggregator.recordSample(0.12, 30.0, 0, 0, 12.5, false));
    assertEquals(4, aggregator.getWindowSampleCount());
    assertEquals(6L, aggregator.getTotalSampleCount());
    assertEquals(50.0, aggregator.getRollingMeanUtilizationPercent(), 1e-9);
    assertEquals(80.0, aggregator.getRollingPeakUtilizationPercent(), 1e-9);
    assertEquals(0.06, aggregator.getOldestTimestampSec(), 1e-12);
    assertEquals(0.06, aggregator.getWindowSpanSec(), 1e-12);

    // Push 2 more samples to evict 60.0 and 80.0, keeping [30, 30, 25, 35] -> mean 30, peak 35
    assertTrue(aggregator.recordSample(0.14, 25.0, 0, 0, 12.6, false));
    assertTrue(aggregator.recordSample(0.16, 35.0, 0, 0, 12.5, false));
    assertEquals(30.0, aggregator.getRollingMeanUtilizationPercent(), 1e-9);
    assertEquals(35.0, aggregator.getRollingPeakUtilizationPercent(), 1e-9);
    assertEquals(12.5, aggregator.getRollingMinBatteryVoltageVolts(), 1e-9);
  }

  @Test
  void tracksBusOffAndTxFullDeltasAcrossBaselineResetsEvictionAndLargeValues() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(3);

    // Non-zero initial baseline produces 0 initial delta.
    assertTrue(aggregator.recordSample(1.00, 35.0, 10, 25, 12.2, false));
    assertEquals(0, aggregator.getLastBusOffDelta());
    assertEquals(0, aggregator.getLastTxFullDelta());
    assertEquals(0L, aggregator.getRollingBusOffDelta());
    assertEquals(0L, aggregator.getRollingTxFullDelta());
    assertEquals(0L, aggregator.getTotalBusOffDelta());
    assertEquals(0L, aggregator.getTotalTxFullDelta());

    // Monotonic increases: +2 bus-off, +3 TX-full.
    assertTrue(aggregator.recordSample(1.02, 40.0, 12, 28, 12.1, false));
    assertEquals(2, aggregator.getLastBusOffDelta());
    assertEquals(3, aggregator.getLastTxFullDelta());
    assertEquals(2L, aggregator.getRollingBusOffDelta());
    assertEquals(3L, aggregator.getRollingTxFullDelta());
    assertEquals(0L, aggregator.getCounterResetCount());

    // Controller counter reset: busOff drops 12 -> 0 (delta 0), txFull drops 28 -> 4 (delta 4).
    assertTrue(aggregator.recordSample(1.04, 42.0, 0, 4, 12.2, false));
    assertEquals(0, aggregator.getLastBusOffDelta());
    assertEquals(4, aggregator.getLastTxFullDelta());
    assertEquals(1L, aggregator.getCounterResetCount());
    assertEquals(2L, aggregator.getRollingBusOffDelta());
    assertEquals(7L, aggregator.getRollingTxFullDelta());
    assertEquals(2L, aggregator.getTotalBusOffDelta());
    assertEquals(7L, aggregator.getTotalTxFullDelta());

    // Two clean samples evict baseline and +2/+3 sample; only reset +4 remains in 3-slot window.
    assertTrue(aggregator.recordSample(1.06, 30.0, 0, 4, 12.3, false));
    assertTrue(aggregator.recordSample(1.08, 30.0, 0, 4, 12.3, false));
    assertEquals(0L, aggregator.getRollingBusOffDelta());
    assertEquals(4L, aggregator.getRollingTxFullDelta());
    assertEquals(2L, aggregator.getTotalBusOffDelta());
    assertEquals(7L, aggregator.getTotalTxFullDelta());

    // Large deltas must not overflow long accumulators.
    assertTrue(aggregator.recordSample(1.10, 30.0, Integer.MAX_VALUE, 4, 12.3, false));
    assertTrue(aggregator.recordSample(1.12, 30.0, 0, 4, 12.3, false));
    assertTrue(aggregator.recordSample(1.14, 30.0, Integer.MAX_VALUE, 4, 12.3, false));
    assertEquals(2L * Integer.MAX_VALUE, aggregator.getRollingBusOffDelta());
    assertEquals(2L + 2L * Integer.MAX_VALUE, aggregator.getTotalBusOffDelta());
  }

  @Test
  void correlatesDropoutsWithBrownoutFlagVoltageSagAndGapStart() {
    Config cfg = new Config(10, 6.8, 0.40, 0.10, 70.0, 85.0, 5, 3);
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(cfg);

    // Tick 0: healthy baseline
    assertTrue(aggregator.recordSample(1.00, 30.0, 0, 0, 12.4, false));

    // Tick 1: brownout triggered by low voltage (6.6 V <= 6.8 V) even though flag is false, plus
    // TX-full burst -> brownout-correlated dropout.
    assertTrue(aggregator.recordSample(1.02, 45.0, 0, 2, 6.6, false));
    assertTrue(aggregator.isLastSampleDropout());
    assertTrue(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(1, aggregator.getRollingDropoutCount());
    assertEquals(1, aggregator.getRollingBrownoutCorrelatedDropoutCount());
    assertEquals(0, aggregator.getRollingUnexplainedDropoutCount());
    assertEquals(1.0, aggregator.getRollingBrownoutCorrelationRatio(), 1e-12);

    // Tick 2: voltage recovered (11.9 V), within 0.40 s correlation window (dt = 0.20 s), bus-off
    // occurs -> still brownout-correlated.
    assertTrue(aggregator.recordSample(1.22, 40.0, 1, 2, 11.9, false));
    assertTrue(aggregator.isLastSampleDropout());
    assertTrue(aggregator.isLastSampleGapDropout());
    assertTrue(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(2, aggregator.getRollingBrownoutCorrelatedDropoutCount());

    // Tick 3: well past 0.40 s correlation window (t = 2.00 -> 0.98 s after brownout at 1.02),
    // healthy gap? Wait: 2.00 - 1.22 = 0.78 s > 0.10 s gap, and gap started at 1.22 (0.20 s after
    // brownout at 1.02 <= 0.40 s) -> correlated because gap started inside the brownout window!
    assertTrue(aggregator.recordSample(2.00, 35.0, 1, 2, 12.2, false));
    assertTrue(aggregator.isLastSampleGapDropout());
    assertTrue(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(3, aggregator.getRollingBrownoutCorrelatedDropoutCount());

    // Tick 4 & 5: healthy ticks far past brownout, then an unexplained TX-full dropout at t = 2.06.
    assertTrue(aggregator.recordSample(2.02, 35.0, 1, 2, 12.3, false));
    assertTrue(aggregator.recordSample(2.04, 35.0, 1, 2, 12.3, false));
    assertTrue(aggregator.recordSample(2.06, 35.0, 1, 4, 12.3, false));
    assertTrue(aggregator.isLastSampleDropout());
    assertFalse(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(4, aggregator.getRollingDropoutCount());
    assertEquals(3, aggregator.getRollingBrownoutCorrelatedDropoutCount());
    assertEquals(1, aggregator.getRollingUnexplainedDropoutCount());
    assertEquals(0.75, aggregator.getRollingBrownoutCorrelationRatio(), 1e-12);

    // Tick 6: unexplained gap dropout starting from healthy t = 2.06 to healthy t = 2.50.
    assertTrue(aggregator.recordSample(2.50, 35.0, 1, 4, 12.3, false));
    assertTrue(aggregator.isLastSampleGapDropout());
    assertFalse(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(5, aggregator.getRollingDropoutCount());
    assertEquals(3, aggregator.getRollingBrownoutCorrelatedDropoutCount());
    assertEquals(2, aggregator.getRollingUnexplainedDropoutCount());
    assertEquals(0.60, aggregator.getRollingBrownoutCorrelationRatio(), 1e-12);
    assertEquals(0.60, aggregator.getTotalBrownoutCorrelationRatio(), 1e-12);

    // Tick 7: explicit brownoutActive=true even with normal voltage correlates dropout.
    assertTrue(aggregator.recordSample(2.52, 35.0, 2, 4, 11.5, true));
    assertTrue(aggregator.isLastSampleBrownoutCorrelatedDropout());
    assertEquals(4, aggregator.getRollingBrownoutCorrelatedDropoutCount());
    assertEquals(2, aggregator.getRollingBrownoutTickCount());
  }

  @Test
  void healthStatusTransitionsAndRecoversAsWindowEvictsFaults() {
    Config cfg = new Config(4, 6.8, 0.50, 0.10, 70.0, 85.0, 5, 3);
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(cfg);

    // Healthy baseline
    assertTrue(aggregator.recordSample(0.02, 40.0, 0, 0, 12.4, false));
    assertTrue(aggregator.recordSample(0.04, 40.0, 0, 0, 12.4, false));
    assertEquals(HealthStatus.HEALTHY, aggregator.getHealthStatus());
    assertEquals(HealthStatus.HEALTHY, aggregator.evaluateHealthStatus(0.10));

    // Stale telemetry past dropoutGapThresholdSec (0.10 s) fails closed to CRITICAL.
    assertEquals(HealthStatus.CRITICAL, aggregator.evaluateHealthStatus(0.15));

    // Single utilization spike >= criticalUtilizationPercent (85%) degrades status while mean < 70.
    assertTrue(aggregator.recordSample(0.06, 90.0, 0, 0, 12.4, false));
    assertEquals(HealthStatus.DEGRADED, aggregator.getHealthStatus());

    // Bus-off immediately escalates to CRITICAL.
    assertTrue(aggregator.recordSample(0.08, 40.0, 1, 0, 12.4, false));
    assertEquals(HealthStatus.CRITICAL, aggregator.getHealthStatus());

    // Four clean samples evict both the 90% spike and the bus-off -> recovers cleanly to HEALTHY.
    assertTrue(aggregator.recordSample(0.10, 35.0, 1, 0, 12.4, false));
    assertTrue(aggregator.recordSample(0.12, 35.0, 1, 0, 12.4, false));
    assertTrue(aggregator.recordSample(0.14, 35.0, 1, 0, 12.4, false));
    assertTrue(aggregator.recordSample(0.16, 35.0, 1, 0, 12.4, false));
    assertEquals(HealthStatus.HEALTHY, aggregator.getHealthStatus());
    assertEquals(0L, aggregator.getRollingBusOffDelta());
    assertEquals(1L, aggregator.getTotalBusOffDelta());
  }

  @Test
  void rejectsInvalidNonFiniteOutOfRangeAndOutOfOrderSamplesWithoutCorruptingState() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(5);

    assertTrue(aggregator.recordSample(1.00, 30.0, 0, 0, 12.2, false));
    assertTrue(aggregator.recordSample(1.02, 50.0, 0, 1, 12.0, false));

    assertFalse(aggregator.recordSample(Double.NaN, 40.0, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(Double.POSITIVE_INFINITY, 40.0, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(-0.01, 40.0, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(1.02, 40.0, 0, 1, 12.0, false)); // duplicate timestamp
    assertFalse(aggregator.recordSample(1.01, 40.0, 0, 1, 12.0, false)); // backward timestamp
    assertFalse(aggregator.recordSample(1.04, -0.1, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(1.04, 100.1, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(1.04, Double.NaN, 0, 1, 12.0, false));
    assertFalse(aggregator.recordSample(1.04, 40.0, -1, 1, 12.0, false));
    assertFalse(aggregator.recordSample(1.04, 40.0, 0, -1, 12.0, false));
    assertFalse(aggregator.recordSample(1.04, 40.0, 0, 1, -1.0, false));
    assertFalse(aggregator.recordSample(1.04, 40.0, 0, 1, Double.NaN, false));

    assertEquals(2, aggregator.getWindowSampleCount());
    assertEquals(2L, aggregator.getTotalSampleCount());
    assertEquals(12L, aggregator.getRejectedSampleCount());
    assertEquals(40.0, aggregator.getRollingMeanUtilizationPercent(), 1e-9);
    assertEquals(1.02, aggregator.getLastTimestampSec(), 1e-12);
    assertEquals(1L, aggregator.getRollingTxFullDelta());
  }

  @Test
  void resetClearsStateAndAllowsReuse() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(5);
    assertTrue(aggregator.recordSample(5.00, 80.0, 2, 5, 6.5, true));
    assertTrue(aggregator.recordSample(5.02, 90.0, 3, 8, 6.4, true));
    assertEquals(HealthStatus.CRITICAL, aggregator.getHealthStatus());

    aggregator.reset();
    assertFalse(aggregator.hasSamples());
    assertEquals(0, aggregator.getWindowSampleCount());
    assertEquals(0L, aggregator.getTotalSampleCount());
    assertEquals(0L, aggregator.getTotalBusOffDelta());
    assertEquals(0L, aggregator.getTotalDropoutCount());
    assertEquals(HealthStatus.NO_DATA, aggregator.getHealthStatus());

    // After reset, timestamps starting near 0 and non-zero counters re-baseline cleanly.
    assertTrue(aggregator.recordSample(0.02, 25.0, 10, 10, 12.5, false));
    assertEquals(HealthStatus.HEALTHY, aggregator.getHealthStatus());
    assertEquals(0L, aggregator.getRollingBusOffDelta());
    assertEquals(25.0, aggregator.getRollingMeanUtilizationPercent(), 1e-9);
  }

  @Test
  void copyMetricsToPopulatesReusableSnapshotWithoutAllocations() {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(4);
    HealthMetrics metrics = new HealthMetrics();

    assertThrows(NullPointerException.class, () -> aggregator.copyMetricsTo(null));
    assertThrows(NullPointerException.class, () -> aggregator.copyMetricsTo(null, 1.0));

    aggregator.recordSample(1.00, 30.0, 0, 0, 12.3, false);
    aggregator.recordSample(1.02, 50.0, 0, 2, 6.5, true);
    aggregator.copyMetricsTo(metrics, 1.04);

    assertEquals(HealthStatus.DEGRADED, metrics.getStatus());
    assertEquals(2, metrics.getWindowSampleCount());
    assertEquals(2L, metrics.getTotalSampleCount());
    assertEquals(50.0, metrics.getLatestUtilizationPercent(), 1e-9);
    assertEquals(40.0, metrics.getRollingMeanUtilizationPercent(), 1e-9);
    assertEquals(50.0, metrics.getRollingPeakUtilizationPercent(), 1e-9);
    assertEquals(2L, metrics.getRollingTxFullDelta());
    assertEquals(1, metrics.getRollingDropoutCount());
    assertEquals(1, metrics.getRollingBrownoutCorrelatedDropoutCount());
    assertEquals(0, metrics.getRollingUnexplainedDropoutCount());
    assertEquals(6.5, metrics.getRollingMinBatteryVoltageVolts(), 1e-9);
    assertEquals(0.02, metrics.getWindowSpanSec(), 1e-12);

    // Passing stale nowSec marks snapshot CRITICAL.
    aggregator.copyMetricsTo(metrics, 1.50);
    assertEquals(HealthStatus.CRITICAL, metrics.getStatus());
  }

  @Test
  void fullMatchSoakMaintainsZeroFloatingPointDriftAndZeroPerTickAllocations() {
    int windowSize = 50;
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(windowSize);
    HealthMetrics metrics = new HealthMetrics();

    // Warm up JIT across all hot-path methods and branches before measuring allocations.
    int busOff = 0;
    int txFull = 0;
    for (int i = 0; i < 2_000; i++) {
      double t = (i + 1) * 0.02;
      double util = 20.0 + (i % 60);
      boolean brownout = (i % 250) == 100;
      if (brownout) {
        txFull++;
      } else if ((i % 500) == 300) {
        busOff++;
      }
      aggregator.recordSample(t, util, busOff, txFull, brownout ? 6.5 : 12.2, brownout);
      aggregator.copyMetricsTo(metrics, t);
      aggregator.getRollingMeanUtilizationPercent();
      aggregator.getRollingPeakUtilizationPercent();
      aggregator.getRollingMinBatteryVoltageVolts();
      aggregator.getHealthStatus();
    }

    aggregator.reset();
    busOff = 0;
    txFull = 0;

    com.sun.management.ThreadMXBean threadMxBean = getAllocTrackingThreadMxBean();
    double[] lastWindow = new double[windowSize];
    int totalTicks = 8_000; // 160 s @ 50 Hz
    boolean allAccepted = true;
    double sink = 0.0;
    HealthStatus lastStatus = HealthStatus.NO_DATA;

    long allocatedBefore =
        threadMxBean != null ? threadMxBean.getCurrentThreadAllocatedBytes() : -1L;
    for (int i = 0; i < totalTicks; i++) {
      double t = (i + 1) * 0.02;
      double util = 15.3 + ((i * 7) % 63) * 0.91;
      boolean brownout = (i % 500) == 250;
      if (brownout) {
        txFull += 2;
      } else if ((i % 1_000) == 700) {
        busOff += 1;
      }
      allAccepted &=
          aggregator.recordSample(t, util, busOff, txFull, brownout ? 6.4 : 12.3, brownout);
      lastWindow[i % windowSize] = util;
      aggregator.copyMetricsTo(metrics, t);
      sink += aggregator.getRollingMeanUtilizationPercent();
      sink += aggregator.getRollingPeakUtilizationPercent();
      sink += aggregator.getRollingMinBatteryVoltageVolts();
      lastStatus = aggregator.getHealthStatus();
    }
    long allocatedAfter =
        threadMxBean != null ? threadMxBean.getCurrentThreadAllocatedBytes() : -1L;

    assertTrue(allAccepted);
    assertTrue(Double.isFinite(sink) && sink > 0.0);
    assertTrue(lastStatus != HealthStatus.NO_DATA);

    double expectedSum = 0.0;
    for (double v : lastWindow) {
      expectedSum += v;
    }
    double expectedMean = expectedSum / windowSize;
    assertEquals(expectedMean, aggregator.getRollingMeanUtilizationPercent(), 1e-12);
    assertEquals(totalTicks, aggregator.getTotalSampleCount());
    assertEquals(16L, aggregator.getTotalBrownoutCorrelatedDropoutCount());
    assertEquals(8L, aggregator.getTotalUnexplainedDropoutCount());
    assertEquals(24L, aggregator.getTotalDropoutCount());

    if (allocatedBefore >= 0L && allocatedAfter >= 0L) {
      assertEquals(
          0L,
          allocatedAfter - allocatedBefore,
          "Hot loop allocated bytes: " + (allocatedAfter - allocatedBefore));
    }
  }

  @Test
  void concurrentProducerAndConsumerObserveConsistentSnapshots() throws InterruptedException {
    CanBusHealthAggregator aggregator = new CanBusHealthAggregator(50);
    AtomicBoolean running = new AtomicBoolean(true);
    AtomicReference<Throwable> failure = new AtomicReference<>();

    Thread reader =
        new Thread(
            () -> {
              HealthMetrics metrics = new HealthMetrics();
              try {
                while (running.get()) {
                  aggregator.copyMetricsTo(metrics);
                  assertTrue(metrics.getWindowSampleCount() <= aggregator.getWindowCapacity());
                  assertTrue(
                      metrics.getRollingBrownoutCorrelatedDropoutCount()
                          <= metrics.getRollingDropoutCount());
                  assertEquals(
                      metrics.getRollingDropoutCount(),
                      metrics.getRollingBrownoutCorrelatedDropoutCount()
                          + metrics.getRollingUnexplainedDropoutCount());
                  assertTrue(
                      metrics.getRollingMeanUtilizationPercent()
                          <= metrics.getRollingPeakUtilizationPercent() + 1e-9);
                }
              } catch (Throwable t) {
                failure.set(t);
              }
            });

    reader.start();
    int txFull = 0;
    for (int i = 1; i <= 5_000; i++) {
      boolean brownout = (i % 40) == 0;
      if (brownout || (i % 97) == 0) {
        txFull++;
      }
      aggregator.recordSample(
          i * 0.004, 25.0 + (i % 55), 0, txFull, brownout ? 6.5 : 12.2, brownout);
    }
    running.set(false);
    reader.join(2_000L);

    assertFalse(reader.isAlive(), "Reader thread did not terminate promptly");
    if (failure.get() != null) {
      throw new AssertionError("Concurrent snapshot inconsistency detected", failure.get());
    }
  }

  private static com.sun.management.ThreadMXBean getAllocTrackingThreadMxBean() {
    var bean = ManagementFactory.getThreadMXBean();
    if (bean instanceof com.sun.management.ThreadMXBean sunBean
        && sunBean.isThreadAllocatedMemorySupported()
        && sunBean.isThreadAllocatedMemoryEnabled()) {
      return sunBean;
    }
    return null;
  }
}
