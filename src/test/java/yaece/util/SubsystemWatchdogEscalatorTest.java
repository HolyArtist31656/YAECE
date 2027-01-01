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
import org.junit.jupiter.api.Test;
import yaece.util.SubsystemWatchdogEscalator.Level;

class SubsystemWatchdogEscalatorTest {
  // Timeouts and timestamps are exact binary fractions so threshold comparisons are exact.
  private static SubsystemWatchdogEscalator newEscalator() {
    return new SubsystemWatchdogEscalator(0.25, 0.5, 1.0, 0.5);
  }

  private static SubsystemWatchdogEscalator newDisabledEscalator() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    escalator.update(0.0, 0.0);
    assertEquals(Level.SAFE_DISABLE, escalator.update(2.0, 0.0));
    return escalator;
  }

  @Test
  void escalatesAtEachTimeoutInclusive() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    assertEquals(Level.HEALTHY, escalator.getLevel());
    assertEquals(Level.HEALTHY, escalator.update(0.0, 0.0));
    assertEquals(Level.HEALTHY, escalator.update(0.125, 0.0));
    assertEquals(Level.WARN, escalator.update(0.25, 0.0));
    assertEquals(Level.DEGRADED, escalator.update(0.5, 0.0));
    assertEquals(Level.DEGRADED, escalator.update(0.875, 0.0));
    assertEquals(Level.SAFE_DISABLE, escalator.update(1.0, 0.0));
    assertEquals(Level.SAFE_DISABLE, escalator.update(5.0, 0.0));
    assertEquals(Level.SAFE_DISABLE, escalator.getLevel());
    assertEquals(0L, escalator.getRejectedUpdateCount());
  }

  @Test
  void longStallSkipsStraightToSafeDisable() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    escalator.update(0.0, 0.0);
    assertEquals(Level.SAFE_DISABLE, escalator.update(2.0, 0.0));
  }

  @Test
  void missingFirstHeartbeatEscalatesFromFirstUpdate() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    assertEquals(Level.HEALTHY, escalator.update(10.0, Double.NaN));
    assertEquals(Level.WARN, escalator.update(10.25, Double.NaN));
    assertEquals(Level.SAFE_DISABLE, escalator.update(11.0, Double.NaN));
    assertEquals(3L, escalator.getRejectedUpdateCount());
  }

  @Test
  void recoversOneLevelPerHold() {
    SubsystemWatchdogEscalator escalator = newDisabledEscalator();
    for (int i = 0; i <= 12; i++) {
      double now = 2.0 + 0.125 * i;
      Level expected =
          i < 4 ? Level.SAFE_DISABLE : i < 8 ? Level.DEGRADED : i < 12 ? Level.WARN : Level.HEALTHY;
      assertEquals(expected, escalator.update(now, now), "step " + i);
    }
  }

  @Test
  void staleSampleRestartsRecoveryHold() {
    SubsystemWatchdogEscalator escalator = newDisabledEscalator();
    for (int i = 0; i < 4; i++) {
      double now = 2.0 + 0.125 * i;
      escalator.update(now, now);
    }
    assertEquals(Level.SAFE_DISABLE, escalator.update(2.625, 2.375));
    for (int i = 0; i < 4; i++) {
      double now = 2.75 + 0.125 * i;
      assertEquals(Level.SAFE_DISABLE, escalator.update(now, now));
    }
    assertEquals(Level.DEGRADED, escalator.update(3.25, 3.25));
  }

  @Test
  void unobservedHeartbeatGapRestartsRecoveryHold() {
    SubsystemWatchdogEscalator escalator = newDisabledEscalator();
    escalator.update(2.0, 2.0);
    assertEquals(Level.SAFE_DISABLE, escalator.update(10.0, 10.0));
  }

  @Test
  void reEscalatesImmediatelyDuringRecovery() {
    SubsystemWatchdogEscalator escalator = newDisabledEscalator();
    for (int i = 0; i <= 8; i++) {
      double now = 2.0 + 0.125 * i;
      escalator.update(now, now);
    }
    assertEquals(Level.WARN, escalator.getLevel());
    assertEquals(Level.DEGRADED, escalator.update(3.5, 3.0));
  }

  @Test
  void rejectsNonMonotonicAndNonFiniteNow() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    escalator.update(1.0, 1.0);
    double[] badTimes = {0.5, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
    for (double badTime : badTimes) {
      assertEquals(Level.HEALTHY, escalator.update(badTime, 100.0));
      assertFalse(escalator.wasLastUpdateAccepted());
    }
    assertEquals(4L, escalator.getRejectedUpdateCount());
    assertEquals(Level.WARN, escalator.update(1.25, 1.0));
    assertTrue(escalator.wasLastUpdateAccepted());
  }

  @Test
  void badHeartbeatCannotRefreshStaleness() {
    SubsystemWatchdogEscalator escalator = newEscalator();
    escalator.update(1.0, 1.0);
    assertEquals(Level.WARN, escalator.update(1.25, 0.5)); // backwards
    assertFalse(escalator.wasLastUpdateAccepted());
    assertEquals(Level.DEGRADED, escalator.update(1.5, 9.0)); // future
    assertEquals(Level.DEGRADED, escalator.update(1.75, Double.NaN));
    assertEquals(Level.SAFE_DISABLE, escalator.update(2.0, Double.POSITIVE_INFINITY));
    assertEquals(4L, escalator.getRejectedUpdateCount());
  }

  @Test
  void rejectedHeartbeatRestartsRecoveryHold() {
    SubsystemWatchdogEscalator escalator = newDisabledEscalator();
    for (int i = 0; i < 4; i++) {
      double now = 2.0 + 0.125 * i;
      escalator.update(now, now);
    }
    assertEquals(Level.SAFE_DISABLE, escalator.update(2.5, Double.NaN));
  }

  @Test
  void zeroHoldStillStepsOneLevelPerUpdate() {
    SubsystemWatchdogEscalator escalator = new SubsystemWatchdogEscalator(0.25, 0.5, 1.0, 0.0);
    escalator.update(0.0, 0.0);
    escalator.update(2.0, 0.0);
    assertEquals(Level.DEGRADED, escalator.update(2.0, 2.0));
    assertEquals(Level.WARN, escalator.update(2.0, 2.0));
    assertEquals(Level.HEALTHY, escalator.update(2.0, 2.0));
  }

  @Test
  void rejectsInvalidTimeouts() {
    double[] invalid = {Double.NaN, -1.0, 0.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
    for (double bad : invalid) {
      assertThrows(
          IllegalArgumentException.class, () -> new SubsystemWatchdogEscalator(bad, 0.5, 1.0, 0.5));
      assertThrows(
          IllegalArgumentException.class,
          () -> new SubsystemWatchdogEscalator(0.25, bad, 1.0, 0.5));
      assertThrows(
          IllegalArgumentException.class,
          () -> new SubsystemWatchdogEscalator(0.25, 0.5, bad, 0.5));
    }
    double[] invalidHold = {Double.NaN, -1.0, Double.POSITIVE_INFINITY};
    for (double bad : invalidHold) {
      assertThrows(
          IllegalArgumentException.class,
          () -> new SubsystemWatchdogEscalator(0.25, 0.5, 1.0, bad));
    }
  }

  @Test
  void rejectsTimeoutsThatAreNotStrictlyIncreasing() {
    assertThrows(
        IllegalArgumentException.class, () -> new SubsystemWatchdogEscalator(0.5, 0.5, 1.0, 0.0));
    assertThrows(
        IllegalArgumentException.class, () -> new SubsystemWatchdogEscalator(0.25, 1.0, 1.0, 0.0));
    assertThrows(
        IllegalArgumentException.class, () -> new SubsystemWatchdogEscalator(1.0, 0.5, 0.25, 0.0));
  }

  @Test
  void updateDoesNotAllocate() {
    java.lang.management.ThreadMXBean platformBean = ManagementFactory.getThreadMXBean();
    assumeTrue(platformBean instanceof ThreadMXBean);
    ThreadMXBean bean = (ThreadMXBean) platformBean;
    assumeTrue(bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled());

    SubsystemWatchdogEscalator escalator = newEscalator();
    double start = exercise(escalator, 0.0, 20_000);
    long before = bean.getCurrentThreadAllocatedBytes();
    exercise(escalator, start, 100_000);
    long allocated = bean.getCurrentThreadAllocatedBytes() - before;

    // Slack for JVM noise; one object per update would exceed 1 MB.
    assertTrue(allocated < 64 * 1024, "allocated bytes: " + allocated);
  }

  /** Cycles through escalation, rejection and recovery, returning the next timestamp. */
  private static double exercise(SubsystemWatchdogEscalator escalator, double start, int updates) {
    double now = start;
    double heartbeat = start;
    for (int i = 0; i < updates; i++) {
      now += 0.125;
      int phase = i % 40;
      if (phase >= 10) {
        heartbeat = now;
      }
      escalator.update(now, phase == 5 ? Double.NaN : heartbeat);
    }
    return now;
  }
}
