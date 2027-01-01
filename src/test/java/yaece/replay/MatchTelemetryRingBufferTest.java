// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.replay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import yaece.replay.MatchTelemetryRingBuffer.Frame;
import yaece.replay.Nt4MatchReplayExporter.DrainResult;

final class MatchTelemetryRingBufferTest {

  private static Frame sampleFrame(int index) {
    return new Frame(
        index * 0.02,
        150.0 - index * 0.02,
        (index % 2) == 0,
        (index % 3) != 0,
        1.0 + index * 0.5,
        2.0 - index * 0.25,
        -Math.PI / 4.0 + index * 0.1,
        index * 3);
  }

  private static void recordSample(MatchTelemetryRingBuffer buffer, int index) {
    buffer.record(
        index * 0.02,
        150.0 - index * 0.02,
        (index % 2) == 0,
        (index % 3) != 0,
        1.0 + index * 0.5,
        2.0 - index * 0.25,
        -Math.PI / 4.0 + index * 0.1,
        index * 3);
  }

  @Test
  void rejectsInvalidCapacitiesAndAcceptsMinimumCapacityOfOne() {
    assertThrows(IllegalArgumentException.class, () -> new MatchTelemetryRingBuffer(0));
    assertThrows(IllegalArgumentException.class, () -> new MatchTelemetryRingBuffer(-1));
    assertThrows(
        IllegalArgumentException.class, () -> new MatchTelemetryRingBuffer(Integer.MIN_VALUE));

    MatchTelemetryRingBuffer singleSlot = new MatchTelemetryRingBuffer(1);
    assertEquals(1, singleSlot.capacity());
    assertTrue(singleSlot.isEmpty());

    recordSample(singleSlot, 0);
    assertEquals(1, singleSlot.size());
    assertTrue(singleSlot.isFull());
    assertEquals(0L, singleSlot.overwrittenCount());

    recordSample(singleSlot, 1);
    assertEquals(1, singleSlot.size());
    assertEquals(2L, singleSlot.totalRecordedCount());
    assertEquals(1L, singleSlot.overwrittenCount());
    assertEquals(List.of(sampleFrame(1)), singleSlot.snapshot());
    assertEquals(sampleFrame(1), singleSlot.latest().orElseThrow());
  }

  @Test
  void rejectsNonFiniteOrNegativeTimestampInputsWithoutMutatingBuffer() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(4);
    recordSample(buffer, 0);

    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(-0.001, 120.0, true, true, 1.0, 2.0, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(Double.NaN, 120.0, true, true, 1.0, 2.0, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(Double.POSITIVE_INFINITY, 120.0, true, true, 1.0, 2.0, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(1.0, Double.NEGATIVE_INFINITY, true, true, 1.0, 2.0, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(1.0, 100.0, true, true, Double.NaN, 2.0, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(1.0, 100.0, true, true, 1.0, Double.POSITIVE_INFINITY, 0.0, 0));
    assertThrows(
        IllegalArgumentException.class,
        () -> buffer.record(1.0, 100.0, true, true, 1.0, 2.0, Double.NaN, 0));
    assertThrows(NullPointerException.class, () -> buffer.record(null));

    assertEquals(1, buffer.size());
    assertEquals(List.of(sampleFrame(0)), buffer.snapshot());

    // Negative matchTimeSec (e.g., -1.0 when FMS match timer is inactive) is valid.
    buffer.record(0.5, -1.0, false, false, 0.0, 0.0, 0.0, 0);
    assertEquals(2, buffer.size());
    assertEquals(-1.0, buffer.latest().orElseThrow().matchTimeSec(), 1e-12);
  }

  @Test
  void overwritesOldestFramesInCircularOrderWhenCapacityExceeded() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(4);

    for (int i = 0; i < 7; i++) {
      recordSample(buffer, i);
    }

    assertEquals(4, buffer.size());
    assertTrue(buffer.isFull());
    assertEquals(7L, buffer.totalRecordedCount());
    assertEquals(3L, buffer.overwrittenCount());
    assertEquals(
        List.of(sampleFrame(3), sampleFrame(4), sampleFrame(5), sampleFrame(6)), buffer.snapshot());
    assertEquals(sampleFrame(6), buffer.latest().orElseThrow());
  }

  @Test
  void preservesWrapAroundOrderAcrossInterleavedDrainsAndOverwrites() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(3);

    for (int i = 0; i < 5; i++) {
      recordSample(buffer, i);
    }
    assertEquals(List.of(sampleFrame(2), sampleFrame(3), sampleFrame(4)), buffer.snapshot());
    assertEquals(2L, buffer.overwrittenCount());

    List<Frame> firstDrain = buffer.drain(2);
    assertEquals(List.of(sampleFrame(2), sampleFrame(3)), firstDrain);
    assertEquals(1, buffer.size());
    assertEquals(List.of(sampleFrame(4)), buffer.snapshot());

    // Recording 2 more fills slots without overwriting unread frame 4.
    recordSample(buffer, 5);
    recordSample(buffer, 6);
    assertEquals(3, buffer.size());
    assertEquals(2L, buffer.overwrittenCount());
    assertEquals(List.of(sampleFrame(4), sampleFrame(5), sampleFrame(6)), buffer.snapshot());

    // Recording frame 7 now overwrites unread frame 4.
    recordSample(buffer, 7);
    assertEquals(3, buffer.size());
    assertEquals(3L, buffer.overwrittenCount());
    assertEquals(List.of(sampleFrame(5), sampleFrame(6), sampleFrame(7)), buffer.snapshot());

    // Previously drained frames remain immutable and unaffected by subsequent slot reuse.
    assertEquals(List.of(sampleFrame(2), sampleFrame(3)), firstDrain);
  }

  @Test
  void boundedDrainExportsOldestBatchWithoutMutatingUnreadEntries() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(6);
    for (int i = 0; i < 5; i++) {
      recordSample(buffer, i);
    }

    DrainResult firstBatch = Nt4MatchReplayExporter.drainToJsonLines(buffer, 2);
    assertEquals(2, firstBatch.drainedCount());
    assertFalse(firstBatch.isEmpty());
    assertEquals(3, firstBatch.remainingUnread());
    assertEquals(0L, firstBatch.totalOverwritten());
    assertEquals(List.of(sampleFrame(0), sampleFrame(1)), firstBatch.frames());
    assertEquals(
        Nt4MatchReplayExporter.toJsonLines(List.of(sampleFrame(0), sampleFrame(1))),
        firstBatch.jsonLines());

    // Remaining unread entries are still intact and ordered in the buffer.
    assertEquals(3, buffer.size());
    assertEquals(List.of(sampleFrame(2), sampleFrame(3), sampleFrame(4)), buffer.snapshot());

    // Zero-frame bounded drain leaves unread entries completely untouched.
    DrainResult zeroBatch = Nt4MatchReplayExporter.drainToJsonLines(buffer, 0);
    assertTrue(zeroBatch.isEmpty());
    assertEquals("", zeroBatch.jsonLines());
    assertEquals(3, zeroBatch.remainingUnread());
    assertEquals(List.of(sampleFrame(2), sampleFrame(3), sampleFrame(4)), buffer.snapshot());

    // Draining more than available drains exactly the remaining 3 entries.
    DrainResult finalBatch = Nt4MatchReplayExporter.drainToJsonLines(buffer, 10);
    assertEquals(3, finalBatch.drainedCount());
    assertEquals(0, finalBatch.remainingUnread());
    assertEquals(List.of(sampleFrame(2), sampleFrame(3), sampleFrame(4)), finalBatch.frames());
    assertTrue(buffer.isEmpty());

    assertThrows(
        IllegalArgumentException.class, () -> Nt4MatchReplayExporter.drainToJsonLines(buffer, -1));
    assertThrows(
        IllegalArgumentException.class,
        () -> Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer, -1));
  }

  @Test
  void nonDestructiveSnapshotExportLeavesBufferedEntriesUntouched(@TempDir Path tempDir)
      throws IOException {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(4);
    recordSample(buffer, 10);
    recordSample(buffer, 11);
    recordSample(buffer, 12);

    String boundedSnapshot = Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer, 2);
    String fullSnapshot = Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer);

    assertEquals(3, buffer.size());
    assertEquals(
        Nt4MatchReplayExporter.toJsonLines(List.of(sampleFrame(10), sampleFrame(11))),
        boundedSnapshot);
    assertEquals(
        Nt4MatchReplayExporter.toJsonLines(
            List.of(sampleFrame(10), sampleFrame(11), sampleFrame(12))),
        fullSnapshot);

    Path outFile = tempDir.resolve("match_replay.jsonl");
    Nt4MatchReplayExporter.writeSnapshotJsonLines(buffer, outFile);
    assertEquals(fullSnapshot, Files.readString(outFile));
    assertEquals(3, buffer.size());
  }

  @Test
  void formatsDeterministicJsonlAcrossLocalesWithCanonicalZeroAndRoundTrips() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(4);
    buffer.record(1.25, 134.5, true, false, 4.125, -2.5, 0.785398, 0x05);
    buffer.record(-0.0, -1e-9, false, true, -0.0, -0.0000001, -1.570796, Integer.MIN_VALUE);

    String expected =
        "{\"timestampSec\":1.250000,\"matchTimeSec\":134.500000,\"allianceRed\":true,"
            + "\"participationActive\":false,\"poseX\":4.125000,\"poseY\":-2.500000,"
            + "\"poseRad\":0.785398,\"healthBitmask\":5}\n"
            + "{\"timestampSec\":0.000000,\"matchTimeSec\":0.000000,\"allianceRed\":false,"
            + "\"participationActive\":true,\"poseX\":0.000000,\"poseY\":0.000000,"
            + "\"poseRad\":-1.570796,\"healthBitmask\":-2147483648}\n";

    Locale previous = Locale.getDefault();
    try {
      Locale.setDefault(Locale.GERMANY);
      String germanyJsonl = Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer);
      assertEquals(expected, germanyJsonl);

      Locale.setDefault(Locale.US);
      String usJsonl = Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer);
      assertEquals(germanyJsonl, usJsonl);
    } finally {
      Locale.setDefault(previous);
    }

    List<Frame> parsed = Nt4MatchReplayExporter.parseJsonLines(expected);
    assertEquals(2, parsed.size());
    assertEquals(1.25, parsed.get(0).timestampSec(), 1e-6);
    assertEquals(134.5, parsed.get(0).matchTimeSec(), 1e-6);
    assertTrue(parsed.get(0).allianceRed());
    assertFalse(parsed.get(0).participationActive());
    assertEquals(4.125, parsed.get(0).poseX(), 1e-6);
    assertEquals(-2.5, parsed.get(0).poseY(), 1e-6);
    assertEquals(0.785398, parsed.get(0).poseRad(), 1e-6);
    assertEquals(5, parsed.get(0).healthBitmask());

    assertEquals(0.0, parsed.get(1).timestampSec(), 1e-6);
    assertEquals(0.0, parsed.get(1).matchTimeSec(), 1e-6);
    assertFalse(parsed.get(1).allianceRed());
    assertTrue(parsed.get(1).participationActive());
    assertEquals(0.0, parsed.get(1).poseX(), 1e-6);
    assertEquals(0.0, parsed.get(1).poseY(), 1e-6);
    assertEquals(-1.570796, parsed.get(1).poseRad(), 1e-6);
    assertEquals(Integer.MIN_VALUE, parsed.get(1).healthBitmask());
  }

  @Test
  void handlesEmptyBufferEdgeCasesAndClearResetCleanly() throws IOException {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(8);

    assertTrue(buffer.isEmpty());
    assertFalse(buffer.isFull());
    assertEquals(0, buffer.size());
    assertEquals(0L, buffer.totalRecordedCount());
    assertEquals(0L, buffer.overwrittenCount());
    assertTrue(buffer.latest().isEmpty());
    assertTrue(buffer.snapshot().isEmpty());
    assertTrue(buffer.snapshot(5).isEmpty());
    assertTrue(buffer.drain().isEmpty());
    assertTrue(buffer.drain(5).isEmpty());

    assertEquals("", Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer));
    assertEquals("", Nt4MatchReplayExporter.exportSnapshotJsonLines(buffer, 4));
    assertEquals("", Nt4MatchReplayExporter.drainJsonLines(buffer, 4));
    assertTrue(Nt4MatchReplayExporter.parseJsonLines("").isEmpty());
    assertTrue(Nt4MatchReplayExporter.parseJsonLines("   \n\n").isEmpty());
    assertTrue(Nt4MatchReplayExporter.parseJsonLines(null).isEmpty());

    AtomicInteger publishCalls = new AtomicInteger(0);
    DrainResult emptyPublish =
        Nt4MatchReplayExporter.publishDrainedBatch(
            buffer, 4, payload -> publishCalls.incrementAndGet());
    assertTrue(emptyPublish.isEmpty());
    assertEquals(0, publishCalls.get());

    StringBuilder appendable = new StringBuilder();
    assertEquals(0, Nt4MatchReplayExporter.drainToAppendable(buffer, 4, appendable));
    assertEquals("", appendable.toString());

    // Populate, clear, and verify full reset and reuse.
    recordSample(buffer, 1);
    recordSample(buffer, 2);
    buffer.clear();
    assertTrue(buffer.isEmpty());
    assertEquals(0, buffer.size());
    assertEquals(0L, buffer.totalRecordedCount());
    assertEquals(0L, buffer.overwrittenCount());
    assertTrue(buffer.latest().isEmpty());

    recordSample(buffer, 3);
    DrainResult published =
        Nt4MatchReplayExporter.publishDrainedBatch(
            buffer, 4, payload -> publishCalls.incrementAndGet());
    assertEquals(1, published.drainedCount());
    assertEquals(1, publishCalls.get());
    assertTrue(buffer.isEmpty());
  }

  @Test
  void steadyStateRecordPerformsZeroHeapAllocations() {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(64);
    for (int i = 0; i < 10_000; i++) {
      buffer.record(i * 0.02, 135.0, true, true, 3.0, 4.0, 0.5, i);
    }

    ThreadMXBean mxBean = ManagementFactory.getThreadMXBean();
    if (mxBean instanceof com.sun.management.ThreadMXBean sunBean
        && sunBean.isThreadAllocatedMemorySupported()) {
      if (!sunBean.isThreadAllocatedMemoryEnabled()) {
        sunBean.setThreadAllocatedMemoryEnabled(true);
      }
      long beforeBytes = sunBean.getCurrentThreadAllocatedBytes();
      for (int i = 0; i < 20_000; i++) {
        buffer.record(200.0 + i * 0.004, 100.0, false, true, 5.25, -1.75, 1.2, i & 0xFF);
      }
      long afterBytes = sunBean.getCurrentThreadAllocatedBytes();
      assertEquals(
          0L, afterBytes - beforeBytes, "Steady-state record(...) must allocate zero bytes");
    }

    assertEquals(64, buffer.size());
    assertEquals(30_000L, buffer.totalRecordedCount());
    assertEquals(29_936L, buffer.overwrittenCount());
  }

  @Test
  void concurrentProducerAndBoundedExporterPreserveOrderingWithoutCorruption()
      throws InterruptedException {
    MatchTelemetryRingBuffer buffer = new MatchTelemetryRingBuffer(128);
    AtomicBoolean producerDone = new AtomicBoolean(false);
    AtomicReference<Throwable> failure = new AtomicReference<>();
    CountDownLatch latch = new CountDownLatch(2);
    List<Frame> drainedAll = new ArrayList<>();

    Thread producer =
        new Thread(
            () -> {
              try {
                for (int i = 0; i < 5_000; i++) {
                  buffer.record(i * 0.004, 150.0 - i * 0.004, true, true, i * 0.01, 1.0, 0.0, i);
                }
              } catch (Throwable ex) {
                failure.compareAndSet(null, ex);
              } finally {
                producerDone.set(true);
                latch.countDown();
              }
            });

    Thread exporter =
        new Thread(
            () -> {
              try {
                while (!producerDone.get() || !buffer.isEmpty()) {
                  DrainResult batch = Nt4MatchReplayExporter.drainToJsonLines(buffer, 16);
                  if (!batch.isEmpty()) {
                    List<Frame> parsed = Nt4MatchReplayExporter.parseJsonLines(batch.jsonLines());
                    assertEquals(batch.drainedCount(), parsed.size());
                    drainedAll.addAll(parsed);
                  }
                }
              } catch (Throwable ex) {
                failure.compareAndSet(null, ex);
              } finally {
                latch.countDown();
              }
            });

    producer.start();
    exporter.start();
    latch.await();

    assertNull(failure.get(), () -> "Unexpected concurrency failure: " + failure.get());
    assertFalse(drainedAll.isEmpty());
    for (int i = 1; i < drainedAll.size(); i++) {
      assertTrue(
          drainedAll.get(i).timestampSec() > drainedAll.get(i - 1).timestampSec(),
          "Drained frames must stay strictly ordered");
    }
  }
}
