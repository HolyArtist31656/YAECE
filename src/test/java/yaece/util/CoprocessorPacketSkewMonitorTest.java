// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.util.HashSet;
import java.util.Set;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import yaece.util.CoprocessorPacketSkewMonitor.PacketResult;

class CoprocessorPacketSkewMonitorTest {
  private static final double EPS = 1e-9;

  private static PacketResult send(CoprocessorPacketSkewMonitor monitor, long seqnum) {
    return monitor.recordPacket(seqnum, 1.0, 1.0);
  }

  @Test
  void rejectsBadConfiguration() {
    assertThrows(IllegalArgumentException.class, () -> new CoprocessorPacketSkewMonitor(0, 0.1));
    assertThrows(
        IllegalArgumentException.class, () -> new CoprocessorPacketSkewMonitor(65_537, 0.1));
    assertThrows(IllegalArgumentException.class, () -> new CoprocessorPacketSkewMonitor(8, 0.0));
    assertThrows(
        IllegalArgumentException.class, () -> new CoprocessorPacketSkewMonitor(8, Double.NaN));
  }

  @Test
  void startsEmpty() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(8, 0.1);
    assertEquals(-1L, monitor.getHighestSeqnum());
    assertEquals(0.0, monitor.getWindowLossPercent(), EPS);
    assertFalse(monitor.isDriftWithinBound());
    assertEquals(Double.POSITIVE_INFINITY, monitor.getSecondsSinceLastAccepted(5.0));
  }

  @Test
  void tracksGapsAndDoesNotCountTheFirstSeqnumAsLoss() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(100, 0.1);
    send(monitor, 1000);
    assertEquals(0.0, monitor.getWindowLossPercent(), EPS);
    send(monitor, 1004);
    send(monitor, 1005);
    send(monitor, 1007);
    assertEquals(2L, monitor.getGapCount());
    assertEquals(4L, monitor.getMissingCount());
    assertEquals(1L, monitor.getLastGapSize());
    assertEquals(3L, monitor.getMaxGapSize());
    assertEquals(50.0, monitor.getWindowLossPercent(), EPS);
  }

  @Test
  void dropsLateAndDuplicatePackets() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(4, 0.1);
    send(monitor, 0);
    send(monitor, 1);
    send(monitor, 3);
    assertEquals(PacketResult.OUT_OF_ORDER, send(monitor, 2));
    assertEquals(PacketResult.DUPLICATE, send(monitor, 3));
    assertEquals(PacketResult.DUPLICATE, send(monitor, 1));
    assertEquals(1L, monitor.getOutOfOrderCount());
    assertEquals(2L, monitor.getDuplicateCount());
    assertEquals(3L, monitor.getAcceptedCount());
    assertEquals(3L, monitor.getHighestSeqnum());
    assertEquals(25.0, monitor.getWindowLossPercent(), EPS);
  }

  @Test
  void lossSlidesOutOfTheWindow() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(4, 0.1);
    send(monitor, 0);
    send(monitor, 1);
    send(monitor, 3);
    send(monitor, 4);
    send(monitor, 5);
    assertEquals(25.0, monitor.getWindowLossPercent(), EPS);
    send(monitor, 6);
    assertEquals(0.0, monitor.getWindowLossPercent(), EPS);
    send(monitor, Long.MAX_VALUE);
    assertEquals(75.0, monitor.getWindowLossPercent(), EPS);
  }

  @Test
  void lossMatchesAReferenceModel() {
    int window = 16;
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(window, 0.1);
    SplittableRandom random = new SplittableRandom(0x534B4557L);
    Set<Long> accepted = new HashSet<>();
    long first = 5L;
    long highest = first;
    send(monitor, first);
    accepted.add(first);
    for (int trial = 0; trial < 5_000; trial++) {
      long seqnum = Math.max(0L, highest + random.nextLong(-20L, 24L));
      PacketResult expected;
      if (seqnum > highest) {
        expected = PacketResult.ACCEPTED;
        highest = seqnum;
        accepted.add(seqnum);
      } else if (accepted.contains(seqnum) && highest - seqnum < window) {
        expected = PacketResult.DUPLICATE;
      } else {
        expected = PacketResult.OUT_OF_ORDER;
      }
      assertEquals(expected, send(monitor, seqnum));

      long start = Math.max(first, highest - window + 1);
      int missing = 0;
      for (long s = start; s <= highest; s++) {
        if (!accepted.contains(s)) {
          missing++;
        }
      }
      assertEquals(100.0 * missing / (highest - start + 1), monitor.getWindowLossPercent(), EPS);
    }
  }

  @Test
  void boundsClockDriftRelativeToTheFirstPacket() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(8, 0.5);
    monitor.recordPacket(0, 1.0, 101.0);
    assertEquals(0.0, monitor.getDriftSec(), EPS);
    assertTrue(monitor.isDriftWithinBound());

    monitor.recordPacket(1, 2.0, 102.25);
    assertEquals(0.25, monitor.getDriftSec(), EPS);
    assertTrue(monitor.isDriftWithinBound());

    assertEquals(PacketResult.ACCEPTED, monitor.recordPacket(2, 3.0, 103.75));
    assertFalse(monitor.isDriftWithinBound());

    monitor.recordPacket(3, 4.0, 103.5);
    assertTrue(monitor.isDriftWithinBound(), "the bound itself is allowed");
    assertEquals(-0.5, monitor.getMinDriftSec(), EPS);
    assertEquals(0.75, monitor.getMaxDriftSec(), EPS);
    assertEquals(1L, monitor.getDriftViolationCount());

    monitor.recordPacket(3, 5.0, 200.0);
    assertEquals(-0.5, monitor.getDriftSec(), EPS, "rejected packets do not move drift");
  }

  @Test
  void rejectsInvalidInputWithoutChangingState() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(8, 0.1);
    assertEquals(PacketResult.INVALID, monitor.recordPacket(-1, 1.0, 1.0));
    assertEquals(PacketResult.INVALID, monitor.recordPacket(0, Double.NaN, 1.0));
    assertEquals(PacketResult.INVALID, monitor.recordPacket(0, 1.0, Double.POSITIVE_INFINITY));
    assertEquals(PacketResult.INVALID, monitor.recordPacket(0, -1.0, 1.0));
    assertEquals(PacketResult.INVALID, monitor.recordPacket(0, 1.0, -1.0));
    assertEquals(5L, monitor.getInvalidCount());
    assertEquals(0L, monitor.getAcceptedCount());
    assertEquals(-1L, monitor.getHighestSeqnum());
  }

  @Test
  void reportsSilence() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(8, 0.1);
    monitor.recordPacket(0, 1.0, 10.0);
    assertEquals(0.5, monitor.getSecondsSinceLastAccepted(10.5), EPS);
    assertEquals(Double.POSITIVE_INFINITY, monitor.getSecondsSinceLastAccepted(9.0));
    assertEquals(Double.POSITIVE_INFINITY, monitor.getSecondsSinceLastAccepted(Double.NaN));
  }

  @Test
  void resetAcceptsARestartedCoprocessor() {
    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(8, 0.1);
    send(monitor, 500);
    send(monitor, 510);
    assertEquals(PacketResult.OUT_OF_ORDER, send(monitor, 0));
    monitor.reset();
    assertEquals(0L, monitor.getMissingCount());
    assertEquals(0L, monitor.getOutOfOrderCount());
    assertEquals(PacketResult.ACCEPTED, send(monitor, 0));
    assertEquals(0.0, monitor.getWindowLossPercent(), EPS);
  }

  @Test
  void hotLoopDoesNotAllocate() {
    assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean);
    com.sun.management.ThreadMXBean threads =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    assumeTrue(threads.isThreadAllocatedMemorySupported());
    assumeTrue(threads.isThreadAllocatedMemoryEnabled());

    CoprocessorPacketSkewMonitor monitor = new CoprocessorPacketSkewMonitor(64, 0.1);
    int iterations = 100_000;
    runLoop(monitor, 0, iterations);

    long before = threads.getCurrentThreadAllocatedBytes();
    runLoop(monitor, iterations, iterations);
    long allocated = threads.getCurrentThreadAllocatedBytes() - before;

    // Less than one byte per call: any per-call object would be at least 16 bytes.
    assertTrue(allocated < iterations, "allocated " + allocated + " bytes");
  }

  private static void runLoop(CoprocessorPacketSkewMonitor monitor, int start, int count) {
    for (int i = start; i < start + count; i++) {
      double sec = i * 0.02;
      monitor.recordPacket(i * 2L, sec, sec);
      monitor.recordPacket(i * 2L, sec, sec);
      monitor.recordPacket(i * 2L - 1L, sec, sec);
      monitor.getWindowLossPercent();
      monitor.getSecondsSinceLastAccepted(sec);
      monitor.isDriftWithinBound();
    }
  }
}
