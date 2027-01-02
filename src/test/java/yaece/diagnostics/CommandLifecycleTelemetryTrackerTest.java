// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

class CommandLifecycleTelemetryTrackerTest {
  private static final long MS = 1_000_000L;
  private static final double EPS = 1e-9;

  @Test
  void rejectsInvalidConfigurationAndRegistration() {
    assertThrows(
        IllegalArgumentException.class, () -> new CommandLifecycleTelemetryTracker(0, 20 * MS));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new CommandLifecycleTelemetryTracker(
                CommandLifecycleTelemetryTracker.MAX_COMMANDS_LIMIT + 1, 20 * MS));
    assertThrows(IllegalArgumentException.class, () -> new CommandLifecycleTelemetryTracker(8, 0L));
    assertThrows(
        IllegalArgumentException.class, () -> new CommandLifecycleTelemetryTracker(8, -1L));

    CommandLifecycleTelemetryTracker tracker = CommandLifecycleTelemetryTracker.for50Hz(2);
    assertEquals(
        CommandLifecycleTelemetryTracker.LOOP_BUDGET_50HZ_NANOS, tracker.getLoopBudgetNanos());
    assertEquals(2, tracker.getCapacity());

    assertThrows(NullPointerException.class, () -> tracker.registerCommand(null));
    assertThrows(IllegalArgumentException.class, () -> tracker.registerCommand("  "));

    int score = tracker.registerCommand("ScoreFuel");
    int intake = tracker.registerCommand("IntakePiece");
    assertEquals(0, score);
    assertEquals(1, intake);
    assertEquals(2, tracker.getRegisteredCount());
    assertEquals("ScoreFuel", tracker.getCommandName(score));
    assertEquals(intake, tracker.findSlot("IntakePiece"));
    assertEquals(-1, tracker.findSlot("UnknownCommand"));
    assertEquals(-1, tracker.findSlot(null));

    assertThrows(IllegalArgumentException.class, () -> tracker.registerCommand("ScoreFuel"));
    assertThrows(IllegalStateException.class, () -> tracker.registerCommand("DefendZone"));
  }

  @Test
  void tracksLifecycleCountsAndLoopOverrunsAt50HzAnd100Hz() {
    CommandLifecycleTelemetryTracker tracker50 = CommandLifecycleTelemetryTracker.for50Hz(4);
    int drive = tracker50.registerCommand("TeleopDrive");
    int climb = tracker50.registerCommand("EndgameClimb");

    tracker50.recordScheduled(drive);
    assertTrue(tracker50.isActive(drive));
    assertEquals(1, tracker50.getActiveCommandCount());

    // Exactly 20 ms is within the 50 Hz budget; 20 ms + 1 ns is an overrun.
    assertTrue(tracker50.recordExecutionNanos(drive, 20 * MS));
    assertEquals(0L, tracker50.getLoopOverrunCount(drive));
    assertTrue(tracker50.recordExecutionNanos(drive, 20 * MS + 1L));
    assertEquals(1L, tracker50.getLoopOverrunCount(drive));

    tracker50.recordCompleted(drive);
    assertFalse(tracker50.isActive(drive));
    assertEquals(0, tracker50.getActiveCommandCount());

    // Name-based overloads match slot-based behavior.
    assertTrue(tracker50.recordScheduled("EndgameClimb"));
    assertTrue(tracker50.recordExecutionSeconds("EndgameClimb", 0.025)); // 25 ms > 20 ms budget
    assertTrue(tracker50.recordInterrupted("EndgameClimb"));
    assertTrue(tracker50.recordLoopOverrun("EndgameClimb"));

    assertEquals(1L, tracker50.getScheduledCount(drive));
    assertEquals(1L, tracker50.getCompletedCount(drive));
    assertEquals(0L, tracker50.getInterruptedCount(drive));
    assertEquals(0.0, tracker50.getInterruptionRate(drive), EPS);

    assertEquals(1L, tracker50.getScheduledCount(climb));
    assertEquals(0L, tracker50.getCompletedCount(climb));
    assertEquals(1L, tracker50.getInterruptedCount(climb));
    assertEquals(2L, tracker50.getLoopOverrunCount(climb));
    assertEquals(1.0, tracker50.getInterruptionRate(climb), EPS);

    assertEquals(2L, tracker50.getTotalScheduledCount());
    assertEquals(1L, tracker50.getTotalCompletedCount());
    assertEquals(1L, tracker50.getTotalInterruptedCount());
    assertEquals(3L, tracker50.getTotalLoopOverrunCount());

    // Verify 100 Hz (10 ms) budget threshold.
    CommandLifecycleTelemetryTracker tracker100 = CommandLifecycleTelemetryTracker.for100Hz(2);
    assertEquals(
        CommandLifecycleTelemetryTracker.LOOP_BUDGET_100HZ_NANOS, tracker100.getLoopBudgetNanos());
    int fastLoop = tracker100.registerCommand("TurretAim");
    assertTrue(tracker100.recordExecutionNanos(fastLoop, 10 * MS));
    assertEquals(0L, tracker100.getLoopOverrunCount(fastLoop));
    assertTrue(tracker100.recordExecutionNanos(fastLoop, 10 * MS + 1L));
    assertEquals(1L, tracker100.getLoopOverrunCount(fastLoop));
    assertEquals(10 * MS + 1L, tracker100.getMaxExecutionNanos(fastLoop));
    assertEquals(10 * MS + 0.5, tracker100.getMeanExecutionNanos(fastLoop), EPS);
  }

  @Test
  void handlesBeginEndTimingClockJumpsUnknownNamesAndInvalidDurationsFailClosed() {
    CommandLifecycleTelemetryTracker tracker = CommandLifecycleTelemetryTracker.for50Hz(2);
    int align = tracker.registerCommand("AlignHub");

    // Normal start/end measurement (5 ms).
    assertTrue(tracker.beginExecution(align, 1_000 * MS));
    assertTrue(tracker.endExecution(align, 1_005 * MS));
    assertEquals(1L, tracker.getExecutionCount(align));
    assertEquals(5 * MS, tracker.getLastExecutionNanos(align));
    assertEquals(0L, tracker.getLoopOverrunCount(align));

    // Backwards clock jump between begin and end fails closed without corrupting metrics.
    assertTrue(tracker.beginExecution(align, 2_000 * MS));
    assertFalse(tracker.endExecution(align, 1_990 * MS));
    assertEquals(1L, tracker.getExecutionCount(align));
    assertEquals(5 * MS, tracker.getLastExecutionNanos(align));
    assertEquals(1L, tracker.getInvalidDurationCount());

    // Calling endExecution without a matching beginExecution fails closed.
    assertFalse(tracker.endExecution(align, 2_010 * MS));
    assertEquals(2L, tracker.getInvalidDurationCount());

    // Negative start/duration and non-finite seconds fail closed.
    assertFalse(tracker.beginExecution(align, -5L));
    assertFalse(tracker.recordExecutionNanos(align, -1L));
    assertFalse(tracker.recordExecutionSeconds(align, -0.001));
    assertFalse(tracker.recordExecutionSeconds(align, Double.NaN));
    assertFalse(tracker.recordExecutionSeconds(align, Double.POSITIVE_INFINITY));
    assertFalse(tracker.recordExecutionSeconds(align, 1e12)); // overflows long nanos
    assertEquals(8L, tracker.getInvalidDurationCount());
    assertEquals(1L, tracker.getExecutionCount(align));

    // Unknown or null command names fail closed without throwing.
    assertFalse(tracker.recordScheduled("NotRegistered"));
    assertFalse(tracker.recordInterrupted("NotRegistered"));
    assertFalse(tracker.recordCompleted((String) null));
    assertFalse(tracker.recordLoopOverrun("NotRegistered"));
    assertFalse(tracker.recordExecutionNanos("NotRegistered", 5 * MS));
    assertFalse(tracker.recordExecutionSeconds("NotRegistered", 0.005));
    assertEquals(6L, tracker.getUnknownCommandEventCount());
  }

  @Test
  void resetsSingleSlotAndAllCountersWhilePreservingRegistrations() {
    CommandLifecycleTelemetryTracker tracker = CommandLifecycleTelemetryTracker.for50Hz(2);
    int a = tracker.registerCommand("CmdA");
    int b = tracker.registerCommand("CmdB");

    tracker.recordScheduled(a);
    tracker.recordExecutionNanos(a, 25 * MS);
    tracker.recordCompleted(a);

    tracker.recordScheduled(b);
    tracker.recordExecutionNanos(b, 30 * MS);
    tracker.recordInterrupted(b);

    tracker.resetSlot(a);
    assertEquals(0L, tracker.getScheduledCount(a));
    assertEquals(0L, tracker.getCompletedCount(a));
    assertEquals(0L, tracker.getLoopOverrunCount(a));
    assertEquals(0L, tracker.getExecutionCount(a));
    assertEquals(1L, tracker.getTotalScheduledCount());
    assertEquals(0L, tracker.getTotalCompletedCount());
    assertEquals(1L, tracker.getTotalInterruptedCount());
    assertEquals(1L, tracker.getTotalLoopOverrunCount());

    tracker.resetCounters();
    assertEquals(2, tracker.getRegisteredCount());
    assertEquals(a, tracker.findSlot("CmdA"));
    assertEquals(b, tracker.findSlot("CmdB"));
    assertEquals(0L, tracker.getTotalScheduledCount());
    assertEquals(0L, tracker.getTotalInterruptedCount());
    assertEquals(0L, tracker.getTotalLoopOverrunCount());
    assertEquals(0L, tracker.getExecutionCount(b));
  }

  @Test
  void steadyState50HzAnd100HzHotLoopsAllocateZeroHeapBytes() {
    assumeTrue(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean);
    ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    assumeTrue(threads.isThreadAllocatedMemorySupported());
    assumeTrue(threads.isThreadAllocatedMemoryEnabled());

    CommandLifecycleTelemetryTracker tracker50 = CommandLifecycleTelemetryTracker.for50Hz(8);
    CommandLifecycleTelemetryTracker tracker100 = CommandLifecycleTelemetryTracker.for100Hz(8);
    int drive = tracker50.registerCommand("TeleopDrive");
    int score = tracker50.registerCommand("AutoScore");
    int turret = tracker100.registerCommand("TurretTrack");

    int warmup = 25_000;
    int measured = 100_000;
    runRobotLoop(tracker50, tracker100, drive, score, turret, warmup);

    long beforeBytes = threads.getCurrentThreadAllocatedBytes();
    long sink = runRobotLoop(tracker50, tracker100, drive, score, turret, measured);
    long allocatedBytes = threads.getCurrentThreadAllocatedBytes() - beforeBytes;

    assertTrue(sink > 0L);
    // Any single per-tick object over 100,000 ticks would allocate >= 1,600,000 bytes;
    // a 4 KiB ceiling absorbs one-off JVM/JMX bookkeeping while strictly catching heap churn.
    assertTrue(
        allocatedBytes < 4_096L,
        "Expected zero per-tick allocation on 50 Hz / 100 Hz robot loop, got "
            + allocatedBytes
            + " bytes");
  }

  private static long runRobotLoop(
      CommandLifecycleTelemetryTracker tracker50,
      CommandLifecycleTelemetryTracker tracker100,
      int drive,
      int score,
      int turret,
      int ticks) {
    long sink = 0L;
    for (int i = 0; i < ticks; i++) {
      long tickStart = i * 20L * MS;
      tracker50.recordScheduled(drive);
      tracker50.beginExecution(drive, tickStart);
      tracker50.endExecution(drive, tickStart + ((i & 31) == 0 ? 22L * MS : 4L * MS));
      if ((i & 1) == 0) {
        tracker50.recordCompleted(drive);
      } else {
        tracker50.recordInterrupted(drive);
      }

      // Exercise zero-allocation name-based path as well.
      tracker50.recordScheduled("AutoScore");
      tracker50.recordExecutionSeconds("AutoScore", 0.008);
      tracker50.recordCompleted("AutoScore");

      // Exercise 100 Hz tracker.
      tracker100.recordScheduled(turret);
      tracker100.recordExecutionNanos(turret, (i & 63) == 0 ? 11L * MS : 2L * MS);
      tracker100.recordCompleted(turret);

      sink += tracker50.getLoopOverrunCount(drive) + tracker100.getLoopOverrunCount(turret);
      sink += tracker50.getActiveCommandCount() + tracker50.getTotalCompletedCount();
      sink += (long) tracker50.getMeanExecutionNanos(score);
    }
    return sink;
  }
}
