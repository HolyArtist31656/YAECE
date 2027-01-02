// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import yaece.util.CanBusUtilizationEstimator.Bus;
import yaece.util.CanBusUtilizationEstimator.BusConfig;
import yaece.util.CanBusUtilizationEstimator.BusMode;

class CanBusUtilizationEstimatorTest {
  private static final double EPS = 1e-12;
  private static final BusConfig CLASSIC = BusConfig.classic();
  private static final BusConfig FD = BusConfig.canFd(1_000_000, 5_000_000);

  private final CanBusUtilizationEstimator estimator = new CanBusUtilizationEstimator();

  @Test
  void defaultsToFiveEmptyClassicBuses() {
    assertEquals(CanBusUtilizationEstimator.BUS_COUNT, Bus.values().length);
    for (Bus bus : Bus.values()) {
      assertEquals(CLASSIC, estimator.getBusConfig(bus));
      assertEquals(0, estimator.getFrameCount(bus));
      assertEquals(0.0, estimator.getUtilizationPercent(bus));
      assertFalse(estimator.isSaturationRisk(bus));
    }
    assertEquals(0.0, estimator.getPeakUtilizationPercent());
    assertFalse(estimator.hasSaturationRisk());
  }

  @Test
  void classicFrameTimeIncludesWorstCaseStuffing() {
    // 54 stuffable + 13 stuff + 13 unstuffed.
    assertEquals(80e-6, CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(CLASSIC, 0), EPS);
    // 118 stuffable + 29 stuff + 13 unstuffed.
    assertEquals(160e-6, CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(CLASSIC, 8), EPS);
  }

  @Test
  void canFdFrameTimeSplitsArbitrationAndDataPhases() {
    assertFdBits(0, 57, 34);
    assertFdBits(8, 57, 114);
    // Last size with CRC-17, then first with CRC-21.
    assertFdBits(16, 57, 194);
    assertFdBits(20, 57, 239);
    assertFdBits(64, 57, 679);
  }

  @Test
  void utilizationSumsFramesPerBus() {
    estimator.addPeriodicFrame(Bus.CAN_S0, 8, 1000.0);
    estimator.addPeriodicFrame(Bus.CAN_S0, 0, 500.0);
    estimator.addPeriodicFrame(Bus.CAN_S4, 8, 100.0);

    assertEquals(20.0, estimator.getUtilizationPercent(Bus.CAN_S0), EPS);
    assertEquals(1.6, estimator.getUtilizationPercent(Bus.CAN_S4), EPS);
    assertEquals(0.0, estimator.getUtilizationPercent(Bus.CAN_S2));
    assertEquals(2, estimator.getFrameCount(Bus.CAN_S0));
    assertEquals(1, estimator.getFrameCount(Bus.CAN_S4));
    assertEquals(20.0, estimator.getPeakUtilizationPercent(), EPS);
  }

  @Test
  void busesCanUseDifferentModes() {
    CanBusUtilizationEstimator mixed = new CanBusUtilizationEstimator(Map.of(Bus.CAN_S2, FD));
    mixed.addPeriodicFrame(Bus.CAN_S1, 8, 1000.0);
    mixed.addPeriodicFrame(Bus.CAN_S2, 8, 1000.0);

    assertEquals(BusMode.CAN_FD, mixed.getBusConfig(Bus.CAN_S2).mode());
    assertEquals(16.0, mixed.getUtilizationPercent(Bus.CAN_S1), EPS);
    assertEquals(7.98, mixed.getUtilizationPercent(Bus.CAN_S2), EPS);
  }

  @Test
  void riskStartsStrictlyAboveSeventyPercent() {
    // 35 frames at 125 Hz * 160 bits = 700,000 bits per second.
    for (int i = 0; i < 35; i++) {
      estimator.addPeriodicFrame(Bus.CAN_S3, 8, 125.0);
    }
    assertEquals(70.0, estimator.getUtilizationPercent(Bus.CAN_S3), 1e-9);
    assertFalse(estimator.isSaturationRisk(Bus.CAN_S3));
    assertFalse(estimator.hasSaturationRisk());

    estimator.addPeriodicFrame(Bus.CAN_S3, 8, 1.0);
    assertTrue(estimator.isSaturationRisk(Bus.CAN_S3));
    assertTrue(estimator.hasSaturationRisk());
    assertFalse(estimator.isSaturationRisk(Bus.CAN_S0));
  }

  @Test
  void oversubscriptionIsNotClamped() {
    estimator.addPeriodicFrame(Bus.CAN_S0, 8, 12_500.0);
    assertEquals(200.0, estimator.getUtilizationPercent(Bus.CAN_S0), 1e-9);
  }

  @Test
  void zeroFrequencyFrameAddsNoLoad() {
    estimator.addPeriodicFrame(Bus.CAN_S0, 8, 0.0);
    assertEquals(1, estimator.getFrameCount(Bus.CAN_S0));
    assertEquals(0.0, estimator.getUtilizationPercent(Bus.CAN_S0));
  }

  @Test
  void resetClearsFramesAndKeepsConfigs() {
    CanBusUtilizationEstimator fd = new CanBusUtilizationEstimator(Map.of(Bus.CAN_S2, FD));
    fd.addPeriodicFrame(Bus.CAN_S2, 64, 20_000.0);
    fd.reset();

    assertEquals(0, fd.getFrameCount(Bus.CAN_S2));
    assertEquals(0.0, fd.getPeakUtilizationPercent());
    assertFalse(fd.hasSaturationRisk());
    assertEquals(FD, fd.getBusConfig(Bus.CAN_S2));
  }

  @Test
  void rejectedFramesLeaveTheEstimateUnchanged() {
    estimator.addPeriodicFrame(Bus.CAN_S0, 8, 100.0);
    double before = estimator.getUtilizationPercent(Bus.CAN_S0);

    double[] badFrequencies = {
      -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.MAX_VALUE
    };
    for (double hz : badFrequencies) {
      // A slow bus makes Double.MAX_VALUE overflow.
      CanBusUtilizationEstimator slow =
          new CanBusUtilizationEstimator(Map.of(Bus.CAN_S0, new BusConfig(BusMode.CAN_2_0B, 1, 1)));
      assertThrows(IllegalArgumentException.class, () -> slow.addPeriodicFrame(Bus.CAN_S0, 8, hz));
      assertEquals(0, slow.getFrameCount(Bus.CAN_S0));
    }
    assertThrows(
        IllegalArgumentException.class, () -> estimator.addPeriodicFrame(Bus.CAN_S0, 9, 100.0));
    assertThrows(NullPointerException.class, () -> estimator.addPeriodicFrame(null, 8, 100.0));

    assertEquals(before, estimator.getUtilizationPercent(Bus.CAN_S0));
    assertEquals(1, estimator.getFrameCount(Bus.CAN_S0));
  }

  @Test
  void payloadSizesFollowTheProtocol() {
    for (int bytes : new int[] {-1, 9, 12, 64}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(CLASSIC, bytes));
    }
    for (int bytes : new int[] {-1, 9, 63, 65}) {
      assertThrows(
          IllegalArgumentException.class,
          () -> CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(FD, bytes));
    }
    for (int bytes : new int[] {0, 8, 12, 16, 20, 24, 32, 48, 64}) {
      assertTrue(CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(FD, bytes) > 0.0);
    }
  }

  @Test
  void invalidConfigurationsAreRejected() {
    assertThrows(NullPointerException.class, () -> new BusConfig(null, 1_000_000, 1_000_000));
    assertThrows(IllegalArgumentException.class, () -> BusConfig.canFd(0, 5_000_000));
    assertThrows(IllegalArgumentException.class, () -> BusConfig.canFd(1_000_001, 5_000_000));
    assertThrows(IllegalArgumentException.class, () -> BusConfig.canFd(1_000_000, 999_999));
    assertThrows(IllegalArgumentException.class, () -> BusConfig.canFd(1_000_000, 8_000_001));
    assertThrows(
        IllegalArgumentException.class,
        () -> new BusConfig(BusMode.CAN_2_0B, 1_000_000, 2_000_000));
    assertThrows(NullPointerException.class, () -> new CanBusUtilizationEstimator(null));
    Map<Bus, BusConfig> nullConfig = new HashMap<>();
    nullConfig.put(Bus.CAN_S1, null);
    assertThrows(NullPointerException.class, () -> new CanBusUtilizationEstimator(nullConfig));
  }

  @Test
  void queriesDoNotAllocatePerCall() {
    java.lang.management.ThreadMXBean platformBean = ManagementFactory.getThreadMXBean();
    assumeTrue(platformBean instanceof ThreadMXBean);
    ThreadMXBean bean = (ThreadMXBean) platformBean;
    assumeTrue(bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled());

    estimator.addPeriodicFrame(Bus.CAN_S0, 8, 100.0);
    exercise(10_000);
    long before = bean.getCurrentThreadAllocatedBytes();
    double checksum = exercise(100_000);
    long allocated = bean.getCurrentThreadAllocatedBytes() - before;

    assertTrue(checksum > 0.0);
    // One object per iteration would exceed 1 MB; the margin absorbs JVM bookkeeping.
    assertTrue(allocated < 64 * 1024, "allocated bytes: " + allocated);
  }

  private double exercise(int iterations) {
    double checksum = 0.0;
    for (int i = 0; i < iterations; i++) {
      checksum +=
          estimator.getUtilizationPercent(Bus.CAN_S0)
              + estimator.getPeakUtilizationPercent()
              + estimator.getFrameCount(Bus.CAN_S0)
              + estimator.getBusConfig(Bus.CAN_S0).nominalBitsPerSecond()
              + CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(FD, 64);
      if (estimator.isSaturationRisk(Bus.CAN_S0) || estimator.hasSaturationRisk()) {
        checksum += 1.0;
      }
    }
    return checksum;
  }

  private static void assertFdBits(int payloadBytes, int nominalBits, int dataBits) {
    assertEquals(
        nominalBits / 1e6 + dataBits / 5e6,
        CanBusUtilizationEstimator.worstCaseFrameTimeSeconds(FD, payloadBytes),
        EPS);
  }
}
