// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

class BrownoutRecoveryTrackerTest {

  private static final double EPS = 1e-9;

  @Test
  void recordsEntryExitMinimumAndDuration() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker(6.8, 7.5, 4);
    assertFalse(tracker.update(1.00, 12.1));
    assertTrue(tracker.update(1.02, 6.5));
    assertEquals(1.02, tracker.getActiveEntrySeconds(), EPS);
    assertTrue(tracker.update(1.04, 6.1));
    assertTrue(tracker.update(1.06, 7.0));
    assertEquals(6.1, tracker.getActiveMinVolts(), EPS);
    assertFalse(tracker.update(1.10, 11.0));

    assertEquals(1, tracker.getEventCount());
    assertEquals(1, tracker.getCompletedEventCount());
    assertEquals(1, tracker.getRetainedEventCount());
    assertEquals(1.02, tracker.getEntrySeconds(0), EPS);
    assertEquals(1.10, tracker.getExitSeconds(0), EPS);
    assertEquals(6.1, tracker.getEventMinVolts(0), EPS);
    assertEquals(0.08, tracker.getRecoveryDurationSeconds(0), EPS);
    assertEquals(6.1, tracker.getMinRailVolts(), EPS);
    assertTrue(Double.isNaN(tracker.getActiveEntrySeconds()));
    assertTrue(Double.isNaN(tracker.getActiveMinVolts()));
  }

  @Test
  void thresholdsApplyHysteresis() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker(6.8, 7.5, 4);
    assertFalse(tracker.update(0.0, 6.8));
    assertTrue(tracker.update(0.1, 6.79));
    assertTrue(tracker.update(0.2, 7.0));
    assertTrue(tracker.update(0.3, 6.7));
    assertTrue(tracker.update(0.4, 7.49));
    assertFalse(tracker.update(0.5, 7.5));
    assertEquals(1, tracker.getEventCount());
  }

  @Test
  void sagAboveThresholdOnlyUpdatesMinimum() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker();
    assertTrue(Double.isNaN(tracker.getMinRailVolts()));
    tracker.update(0.0, 12.1);
    tracker.update(0.02, 8.4);
    tracker.update(0.04, 11.9);
    assertEquals(8.4, tracker.getMinRailVolts(), EPS);
    assertEquals(0, tracker.getEventCount());
  }

  @Test
  void rejectsNonFiniteNegativeAndOutOfOrderSamples() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker();
    tracker.update(1.0, 6.0);
    assertTrue(tracker.update(Double.NaN, 12.0));
    assertTrue(tracker.update(1.1, Double.NaN));
    assertTrue(tracker.update(1.1, Double.POSITIVE_INFINITY));
    assertTrue(tracker.update(1.1, -1.0));
    assertTrue(tracker.update(0.5, 12.0));
    assertEquals(5, tracker.getRejectedSampleCount());
    assertEquals(6.0, tracker.getMinRailVolts(), EPS);
    assertEquals(0, tracker.getCompletedEventCount());
    // A repeated timestamp is accepted.
    assertFalse(tracker.update(1.0, 12.0));
  }

  @Test
  void fullRingOverwritesOldestAndKeepsCounting() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker(6.8, 7.5, 3);
    for (int event = 0; event < 8; event++) {
      tracker.update(event, 6.0 + event * 0.05);
      tracker.update(event + 0.5, 12.0);
    }
    assertEquals(8, tracker.getEventCount());
    assertEquals(8, tracker.getCompletedEventCount());
    assertEquals(3, tracker.getRetainedEventCount());
    for (int i = 0; i < 3; i++) {
      assertEquals(5.0 + i, tracker.getEntrySeconds(i), EPS);
      assertEquals(5.5 + i, tracker.getExitSeconds(i), EPS);
      assertEquals(6.25 + i * 0.05, tracker.getEventMinVolts(i), EPS);
    }
    assertThrows(IndexOutOfBoundsException.class, () -> tracker.getEntrySeconds(3));
    assertThrows(IndexOutOfBoundsException.class, () -> tracker.getEntrySeconds(-1));
  }

  @Test
  void resetClearsEverythingIncludingTheClock() {
    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker();
    tracker.update(5.0, 6.0);
    tracker.update(5.1, 12.0);
    tracker.update(5.2, 6.0);
    tracker.update(0.0, 12.0);
    tracker.reset();

    assertFalse(tracker.isBrownedOut());
    assertEquals(0, tracker.getEventCount());
    assertEquals(0, tracker.getCompletedEventCount());
    assertEquals(0, tracker.getRetainedEventCount());
    assertEquals(0, tracker.getRejectedSampleCount());
    assertTrue(Double.isNaN(tracker.getMinRailVolts()));
    assertThrows(IndexOutOfBoundsException.class, () -> tracker.getExitSeconds(0));
    assertTrue(tracker.update(0.0, 6.0));
  }

  @Test
  void rejectsInvalidConfiguration() {
    assertThrows(IllegalArgumentException.class, () -> new BrownoutRecoveryTracker(0.0, 7.5, 4));
    assertThrows(
        IllegalArgumentException.class, () -> new BrownoutRecoveryTracker(Double.NaN, 7.5, 4));
    assertThrows(IllegalArgumentException.class, () -> new BrownoutRecoveryTracker(6.8, 6.7, 4));
    assertThrows(
        IllegalArgumentException.class,
        () -> new BrownoutRecoveryTracker(6.8, Double.POSITIVE_INFINITY, 4));
    assertThrows(IllegalArgumentException.class, () -> new BrownoutRecoveryTracker(6.8, 7.5, 0));
  }

  @Test
  void updateDoesNotAllocatePerTick() {
    assumeTrue(
        ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean bean
            && bean.isThreadAllocatedMemorySupported()
            && bean.isThreadAllocatedMemoryEnabled());
    com.sun.management.ThreadMXBean threads =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    BrownoutRecoveryTracker tracker = new BrownoutRecoveryTracker(6.8, 7.5, 8);
    runTicks(tracker, 0, 20_000);

    long before = threads.getCurrentThreadAllocatedBytes();
    runTicks(tracker, 20_000, 100_000);
    long allocated = threads.getCurrentThreadAllocatedBytes() - before;

    // Slack for the measurement itself; one object per tick would be over 1 MB.
    assertTrue(allocated < 10_000, "Allocated " + allocated + " bytes");
    assertEquals(1_200, tracker.getEventCount());
  }

  private static void runTicks(BrownoutRecoveryTracker tracker, int firstTick, int ticks) {
    for (int tick = firstTick; tick < firstTick + ticks; tick++) {
      tracker.update(tick * 0.02, tick % 100 < 5 ? 6.0 : 12.0);
    }
  }
}
