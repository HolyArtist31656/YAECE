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
import yaece.diagnostics.CoprocessorPacketSkewMonitor.Config;
import yaece.diagnostics.CoprocessorPacketSkewMonitor.PacketStatus;

class CoprocessorPacketSkewMonitorTest {
  private static final double EPS = 1e-9;

  @Test
  void rejectsInvalidConfigurationAndStreamRegistration() {
    assertThrows(NullPointerException.class, () -> new CoprocessorPacketSkewMonitor(null));
    assertThrows(IllegalArgumentException.class, () -> new Config(0, 16, 0.2, 0.05, 0.25, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(257, 16, 0.2, 0.05, 0.25, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(4, 1, 0.2, 0.05, 0.25, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(4, 4097, 0.2, 0.05, 0.25, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(4, 16, 0.0, 0.05, 0.25, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(4, 16, 0.2, Double.NaN, 0.25, 2));
    assertThrows(
        IllegalArgumentException.class,
        () -> new Config(4, 16, 0.2, 0.05, Double.POSITIVE_INFINITY, 2));
    assertThrows(IllegalArgumentException.class, () -> new Config(4, 16, 0.2, 0.05, 0.25, 1));

    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(2, 16, 0.2, 0.05, 0.25, 2));
    assertThrows(NullPointerException.class, () -> monitor.registerStream(null));
    assertThrows(IllegalArgumentException.class, () -> monitor.registerStream("   "));

    int front = monitor.registerStream("yaece/perception/front");
    int rear = monitor.registerStream("yaece/perception/rear");
    assertEquals(0, front);
    assertEquals(1, rear);
    assertEquals(front, monitor.findStream("yaece/perception/front"));
    assertEquals(rear, monitor.findStream("yaece/perception/rear"));
    assertEquals(-1, monitor.findStream("yaece/perception/missing"));
    assertEquals(-1, monitor.findStream(null));

    assertThrows(
        IllegalArgumentException.class, () -> monitor.registerStream("yaece/perception/front"));
    assertThrows(
        IllegalStateException.class, () -> monitor.registerStream("yaece/perception/side"));
  }

  @Test
  void computesExactInterArrivalDtAndP95JitterAcrossRingWrapAround() {
    // Ring capacity 20 exercises insertion sort; we test >32 (heapsort) separately below.
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(2, 20, 0.5, 0.05, 0.25, 2));
    int cam = monitor.registerStream("yaece/perception/cam0");

    assertEquals(0.0, monitor.getP95JitterSec(cam), EPS);
    assertEquals(0.0, monitor.getP95InterArrivalDtSec(cam), EPS);
    assertEquals(0.0, monitor.getMeanInterArrivalDtSec(cam), EPS);
    assertEquals(-1L, monitor.getHighestSeqnum(cam));

    // Seed first two packets with dt = 0.020 s.
    double host = 10.0;
    double coproc = 100.0;
    long seq = 0L;
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, seq++, coproc, host));
    host += 0.020;
    coproc += 0.020;
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, seq++, coproc, host));
    assertEquals(1, monitor.getInterArrivalSampleCount(cam));
    assertEquals(0, monitor.getJitterSampleCount(cam));
    assertEquals(0.020, monitor.getLastInterArrivalDtSec(cam), EPS);

    // Push 20 jitter samples: 18 samples of 0.001 s, one 0.015 s, one 0.030 s.
    // Alternating dt around 0.020 s creates deterministic consecutive |dt_k - dt_{k-1}| values.
    double prevDt = 0.020;
    double[] targetJitters = new double[20];
    for (int i = 0; i < 18; i++) {
      targetJitters[i] = 0.001;
    }
    targetJitters[18] = 0.015;
    targetJitters[19] = 0.030;

    for (int i = 0; i < targetJitters.length; i++) {
      double nextDt = (i % 2 == 0) ? prevDt + targetJitters[i] : prevDt - targetJitters[i];
      if (nextDt < 0.001) {
        nextDt = prevDt + targetJitters[i];
      }
      host += nextDt;
      coproc += nextDt;
      assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, seq++, coproc, host));
      prevDt = nextDt;
    }

    assertEquals(20, monitor.getJitterSampleCount(cam));
    // Nearest-rank p95 of 20 samples is index ceil(0.95 * 20) - 1 = 18 -> 0.015 s.
    assertEquals(0.015, monitor.getP95JitterSec(cam), EPS);
    // p100 is max jitter = 0.030 s.
    assertEquals(0.030, monitor.getPercentileJitterSec(cam, 100.0), EPS);
    assertEquals(0.030, monitor.getMaxJitterSec(cam), EPS);

    // Now push 20 steady packets at constant dt = 0.020 s so old spikes wrap out of the ring.
    // First steady packet transitions from prevDt to 0.020 s, then 20 more give 20 zero jitters.
    for (int i = 0; i < 21; i++) {
      host += 0.020;
      coproc += 0.020;
      assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, seq++, coproc, host));
    }
    assertEquals(0.0, monitor.getP95JitterSec(cam), EPS);
    assertEquals(0.020, monitor.getMeanInterArrivalDtSec(cam), EPS);
    assertEquals(0.020, monitor.getP95InterArrivalDtSec(cam), EPS);
  }

  @Test
  void computesExactP95JitterOnLargeRingBufferUsingHeapsortPath() {
    // Ring capacity 100 exercises the in-place heapsort path (> 32 elements).
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(1, 100, 1.0, 0.1, 1.0, 2));
    int stream = monitor.registerStream("yaece/perception/lidar");

    double host = 1.0;
    double coproc = 1.0;
    monitor.recordPacket(stream, 0L, coproc, host);
    host += 0.020;
    coproc += 0.020;
    monitor.recordPacket(stream, 1L, coproc, host);

    // Create 100 jitter values: 1..100 ms in descending order to stress heapsort thoroughly.
    double prevDt = 0.020;
    long seq = 2L;
    for (int ms = 100; ms >= 1; ms--) {
      double jitter = ms * 0.001;
      double dt = (ms % 2 == 0) ? prevDt + jitter : Math.max(0.001, prevDt - jitter);
      if (Math.abs(Math.abs(dt - prevDt) - jitter) > 1e-12) {
        dt = prevDt + jitter;
      }
      host += dt;
      coproc += dt;
      monitor.recordPacket(stream, seq++, coproc, host);
      prevDt = dt;
    }

    assertEquals(100, monitor.getJitterSampleCount(stream));
    // Sorted values are 0.001..0.100; 95th element (index 94) is 0.095 s.
    assertEquals(0.095, monitor.getP95JitterSec(stream), EPS);
    assertEquals(0.050, monitor.getPercentileJitterSec(stream, 50.0), EPS);
    assertEquals(0.099, monitor.getPercentileJitterSec(stream, 99.0), EPS);
  }

  @Test
  void handlesForwardAndBackwardClockJumpsAndGradualSkewDrift() {
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(2, 64, 0.25, 0.05, 0.25, 2));
    int cam = monitor.registerStream("yaece/perception/front");

    // Initial baseline offset = host(10.0) - coproc(1000.0) = -990.0 s.
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 1L, 1000.0, 10.0));
    assertEquals(-990.0, monitor.getBaselineOffsetSec(cam), EPS);
    assertEquals(0.0, monitor.getClockOffsetSkewSec(cam), EPS);
    assertTrue(monitor.isClockSkewWithinBound(cam));

    // Gradual drift (+30 ms, within 50 ms bound).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 2L, 1000.020, 10.050));
    assertEquals(0.030, monitor.getClockOffsetSkewSec(cam), EPS);
    assertTrue(monitor.isClockSkewWithinBound(cam));
    assertEquals(0L, monitor.getSkewViolationCount(cam));

    // Further drift (+70 ms total, exceeds 50 ms bound, but step is +40 ms <= 250 ms jump bound).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 3L, 1000.040, 10.110));
    assertEquals(0.070, monitor.getClockOffsetSkewSec(cam), EPS);
    assertFalse(monitor.isClockSkewWithinBound(cam));
    assertEquals(1L, monitor.getSkewViolationCount(cam));
    assertEquals(0L, monitor.getClockJumpCount(cam));

    // Forward coprocessor NTP clock jump (+10.0 s on coprocessor clock -> offset jumps by -10.0 s).
    assertEquals(PacketStatus.ACCEPTED_CLOCK_JUMP, monitor.recordPacket(cam, 4L, 1010.060, 10.130));
    assertEquals(1L, monitor.getClockJumpCount(cam));
    assertEquals(1L, monitor.getTotalClockJumpCount());
    assertEquals(-10.0, monitor.getLastClockJumpSec(cam), EPS);
    assertEquals(10.0, monitor.getMaxAbsClockJumpSec(cam), EPS);
    // Baseline re-anchored to new epoch; steady-state skew resets cleanly to 0.0.
    assertEquals(0.0, monitor.getClockOffsetSkewSec(cam), EPS);
    assertTrue(monitor.isClockSkewWithinBound(cam));
    // Inter-arrival dt on monotonic host clock was unaffected (20 ms).
    assertEquals(0.020, monitor.getLastInterArrivalDtSec(cam), EPS);

    // Subsequent normal packet after jump stays within skew bound.
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 5L, 1010.080, 10.150));
    assertEquals(0.0, monitor.getClockOffsetSkewSec(cam), EPS);

    // Backward coprocessor clock jump (-3.5 s on coprocessor -> offset jumps by +3.5 s).
    assertEquals(PacketStatus.ACCEPTED_CLOCK_JUMP, monitor.recordPacket(cam, 6L, 1006.600, 10.170));
    assertEquals(2L, monitor.getClockJumpCount(cam));
    assertEquals(3.5, monitor.getLastClockJumpSec(cam), EPS);
    assertEquals(10.0, monitor.getMaxAbsClockJumpSec(cam), EPS);
    assertEquals(0.020, monitor.getLastInterArrivalDtSec(cam), EPS);

    // Backwards host monotonic clock step fails closed as INVALID and does not corrupt state.
    assertEquals(PacketStatus.INVALID, monitor.recordPacket(cam, 7L, 1006.620, 10.100));
    assertEquals(1L, monitor.getHostClockBackstepCount(cam));
    assertEquals(1L, monitor.getInvalidCount(cam));
    assertEquals(6L, monitor.getHighestSeqnum(cam));
    assertEquals(0.020, monitor.getLastInterArrivalDtSec(cam), EPS);
  }

  @Test
  void tracksPacketBurstsSingleDropsBurstDropsDuplicatesAndOutOfOrder() {
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(2, 32, 0.25, 0.05, 0.25, 3));
    int cam = monitor.registerStream("yaece/perception/front");

    // Normal arrival + burst arrival (dt = 0.001 s) + delayed packet (dt = 0.080 s).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 10L, 1.000, 1.000));
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 11L, 1.020, 1.020));
    // Burst packet arriving 1 ms after previous packet.
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 12L, 1.021, 1.021));
    // Single drop (seq 13 missing -> gap = 1 < burstDropMinGap=3).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 14L, 1.101, 1.101));
    assertEquals(1L, monitor.getDropEventCount(cam));
    assertEquals(1L, monitor.getDroppedPacketCount(cam));
    assertEquals(0L, monitor.getBurstDropCount(cam));
    assertEquals(0L, monitor.getBurstDroppedPacketCount(cam));

    // Gap of 2 (seq 15, 16 missing -> still below burstDropMinGap=3).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 17L, 1.121, 1.121));
    assertEquals(2L, monitor.getDropEventCount(cam));
    assertEquals(3L, monitor.getDroppedPacketCount(cam));
    assertEquals(0L, monitor.getBurstDropCount(cam));

    // Burst drop of 5 packets (seq 18..22 missing -> gap = 5 >= 3).
    assertEquals(PacketStatus.ACCEPTED, monitor.recordPacket(cam, 23L, 1.141, 1.141));
    assertEquals(3L, monitor.getDropEventCount(cam));
    assertEquals(8L, monitor.getDroppedPacketCount(cam));
    assertEquals(1L, monitor.getBurstDropCount(cam));
    assertEquals(5L, monitor.getBurstDroppedPacketCount(cam));
    assertEquals(5L, monitor.getLastDropGap(cam));
    assertEquals(5L, monitor.getMaxDropGap(cam));
    assertEquals(1L, monitor.getTotalBurstDropCount());
    assertEquals(8L, monitor.getTotalDroppedPacketCount());

    // Duplicate and out-of-order packets do not change stats.
    assertEquals(PacketStatus.DUPLICATE, monitor.recordPacket(cam, 23L, 1.141, 1.145));
    assertEquals(PacketStatus.OUT_OF_ORDER, monitor.recordPacket(cam, 19L, 1.130, 1.150));
    assertEquals(PacketStatus.INVALID, monitor.recordPacket(cam, -1L, 1.150, 1.150));
    assertEquals(PacketStatus.INVALID, monitor.recordPacket(cam, 24L, Double.NaN, 1.160));
    assertEquals(PacketStatus.INVALID, monitor.recordPacket(cam, 24L, 1.160, -0.1));
    assertEquals(1L, monitor.getDuplicateCount(cam));
    assertEquals(1L, monitor.getOutOfOrderCount(cam));
    assertEquals(3L, monitor.getInvalidCount(cam));
    assertEquals(23L, monitor.getHighestSeqnum(cam));

    // Burst arrival (1 ms) followed by 80 ms produced a 79 ms jitter spike.
    assertEquals(0.079, monitor.getMaxJitterSec(cam), EPS);
  }

  @Test
  void raisesEdgeTriggeredStaleFrameAlertsAcrossMultipleStreams() {
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(3, 16, 0.100, 0.05, 0.25, 2));
    int front = monitor.registerStream("yaece/perception/front");
    int rear = monitor.registerStream("yaece/perception/rear");

    // Before any packet, streams fail closed as stale.
    assertTrue(monitor.isStreamStale(front, 1.0));
    assertTrue(monitor.isAnyStreamStale(1.0));
    assertEquals(Double.POSITIVE_INFINITY, monitor.getSecondsSinceLastPacket(front, 1.0));

    // Both streams receive fresh packets at t = 1.000.
    monitor.recordPacket(front, 0L, 1.000, 1.000);
    monitor.recordPacket(rear, 0L, 1.000, 1.000);
    assertEquals(0, monitor.updateStaleAlerts(1.050));
    assertFalse(monitor.isAnyStreamStale(1.100)); // Boundary exact 0.100 s is not stale.

    // Front keeps arriving; rear goes silent past 100 ms threshold.
    monitor.recordPacket(front, 1L, 1.080, 1.080);
    assertEquals(1, monitor.updateStaleAlerts(1.120));
    assertFalse(monitor.isStaleAlertActive(front));
    assertTrue(monitor.isStaleAlertActive(rear));
    assertEquals(0L, monitor.getStaleAlertCount(front));
    assertEquals(1L, monitor.getStaleAlertCount(rear));

    // Polling again while rear remains stale does NOT double-count the same outage.
    assertEquals(1, monitor.updateStaleAlerts(1.160));
    assertEquals(1L, monitor.getStaleAlertCount(rear));

    // Rear recovers with a fresh packet; alert clears without incrementing again.
    monitor.recordPacket(rear, 1L, 1.180, 1.180);
    assertFalse(monitor.isStaleAlertActive(rear));
    assertEquals(1L, monitor.getStaleAlertCount(rear));

    // Unpolled stale gap on front (dt = 0.220 s > 0.100 s) still increments stale alert once.
    monitor.recordPacket(front, 2L, 1.300, 1.300);
    assertEquals(1L, monitor.getStaleAlertCount(front));
    assertFalse(monitor.isStaleAlertActive(front));
    assertEquals(2L, monitor.getTotalStaleAlertCount());

    // Invalid or backwards poll timestamps fail closed as stale.
    assertTrue(monitor.isStreamStale(front, Double.NaN));
    assertTrue(monitor.isStreamStale(front, 1.000));

    // Resetting one stream adjusts aggregate totals cleanly without touching the other.
    monitor.resetStream(front);
    assertEquals(0L, monitor.getStaleAlertCount(front));
    assertEquals(1L, monitor.getTotalStaleAlertCount());
    assertEquals(1L, monitor.getStaleAlertCount(rear));

    monitor.resetAll();
    assertEquals(0L, monitor.getTotalStaleAlertCount());
    assertEquals(-1L, monitor.getHighestSeqnum(rear));
  }

  @Test
  void steadyStateHotLoopAllocatesZeroHeapBytes() {
    assumeTrue(ManagementFactory.getThreadMXBean() instanceof ThreadMXBean);
    ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    assumeTrue(threads.isThreadAllocatedMemorySupported());
    assumeTrue(threads.isThreadAllocatedMemoryEnabled());

    // Ring capacity 64 forces the heapsort path inside percentile queries.
    CoprocessorPacketSkewMonitor monitor =
        new CoprocessorPacketSkewMonitor(new Config(4, 64, 0.250, 0.050, 0.250, 2));
    int s0 = monitor.registerStream("yaece/perception/front");
    int s1 = monitor.registerStream("yaece/perception/rear");

    int warmup = 20_000;
    int measured = 50_000;
    runHotLoop(monitor, s0, s1, 0, warmup);

    long beforeBytes = threads.getCurrentThreadAllocatedBytes();
    double sink = runHotLoop(monitor, s0, s1, warmup, measured);
    long allocatedBytes = threads.getCurrentThreadAllocatedBytes() - beforeBytes;

    assertTrue(Double.isFinite(sink) && sink > 0.0);
    // Any single per-packet object over 50,000 iterations would allocate >= 800,000 bytes;
    // a 4 KiB ceiling absorbs one-off JVM/JMX bookkeeping while strictly catching heap churn.
    assertTrue(
        allocatedBytes < 4_096L,
        "Expected zero per-packet allocation in steady-state hot loop, got "
            + allocatedBytes
            + " bytes");
  }

  private static double runHotLoop(
      CoprocessorPacketSkewMonitor monitor, int s0, int s1, int start, int count) {
    double sink = 0.0;
    for (int i = start; i < start + count; i++) {
      double hostSec = i * 0.020 + ((i & 3) == 0 ? 0.002 : 0.0);
      double coprocSec = hostSec + 5.0 + ((i & 7) == 0 ? 0.001 : -0.001);
      long seq = i * 2L;
      monitor.recordPacket(s0, seq, coprocSec, hostSec);
      monitor.recordPacket(s0, seq, coprocSec, hostSec); // duplicate
      monitor.recordPacket(s1, i, coprocSec, hostSec);
      monitor.updateStaleAlerts(hostSec + 0.005);
      if ((i & 15) == 0) {
        sink += monitor.getP95JitterSec(s0);
        sink += monitor.getP95InterArrivalDtSec(s0);
        sink += monitor.getP95AbsClockOffsetSkewSec(s1);
        sink += monitor.getMeanInterArrivalDtSec(s1);
      }
      monitor.findStream("yaece/perception/front");
    }
    return sink;
  }
}
