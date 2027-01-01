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

class LoopOverrunHistogramTest {
  private static final long MS = 1_000_000L;

  private final LoopOverrunHistogram histogram = new LoopOverrunHistogram();

  private void record(int times, long nanos) {
    for (int i = 0; i < times; i++) {
      histogram.record(nanos);
    }
  }

  @Test
  void emptyHistogramReportsZeros() {
    assertEmpty();
  }

  @Test
  void onlySamplesStrictlyOverBudgetAreOverruns() {
    histogram.record(20 * MS - 1);
    histogram.record(20 * MS);
    assertEquals(0, histogram.getOverrunCount());

    histogram.record(20 * MS + 1);
    assertEquals(1, histogram.getOverrunCount());
    assertEquals(3, histogram.getSampleCount());
  }

  @Test
  void bucketsIncludeTheirUpperEdge() {
    histogram.record(0);
    histogram.record(MS);
    histogram.record(MS + 1);
    histogram.record(20 * MS);
    histogram.record(20 * MS + 1);
    histogram.record(40 * MS);
    histogram.record(40 * MS + 1);
    histogram.record(Long.MAX_VALUE);

    assertEquals(2, histogram.getBucketSampleCount(0));
    assertEquals(1, histogram.getBucketSampleCount(1));
    assertEquals(1, histogram.getBucketSampleCount(19));
    assertEquals(1, histogram.getBucketSampleCount(20));
    assertEquals(1, histogram.getBucketSampleCount(39));
    assertEquals(2, histogram.getBucketSampleCount(LoopOverrunHistogram.BUCKET_COUNT - 1));
  }

  @Test
  void jitterIsTheLargestChangeBetweenConsecutiveSamples() {
    histogram.record(5 * MS);
    assertEquals(0, histogram.getMaxJitterNanos());

    histogram.record(8 * MS);
    histogram.record(2 * MS);
    histogram.record(3 * MS);

    assertEquals(6 * MS, histogram.getMaxJitterNanos());
    assertEquals(8 * MS, histogram.getMaxNanos());
  }

  @Test
  void percentilesUseNearestRankBucketBounds() {
    record(94, 3 * MS);
    record(4, 12 * MS);
    record(2, 25 * MS);

    assertEquals(11 * MS, histogram.getP95LowerBoundNanos());
    assertEquals(12 * MS, histogram.getP95UpperBoundNanos());
    assertEquals(24 * MS, histogram.getP99LowerBoundNanos());
    assertEquals(25 * MS, histogram.getP99UpperBoundNanos());
  }

  @Test
  void percentileRankOnBucketEdgeStaysInLowerBucket() {
    record(95, 3 * MS);
    record(5, 12 * MS);

    assertEquals(3 * MS, histogram.getP95UpperBoundNanos());
    assertEquals(12 * MS, histogram.getP99UpperBoundNanos());
  }

  @Test
  void singleSampleDefinesBothPercentiles() {
    histogram.record(7 * MS);

    assertEquals(7 * MS, histogram.getP95UpperBoundNanos());
    assertEquals(7 * MS, histogram.getP99UpperBoundNanos());
  }

  @Test
  void overflowPercentileIsBoundedByTheLargestSample() {
    histogram.record(55 * MS);
    histogram.record(90 * MS);

    assertEquals(40 * MS, histogram.getP99LowerBoundNanos());
    assertEquals(90 * MS, histogram.getP99UpperBoundNanos());
  }

  @Test
  void negativeSamplesAreRejectedWithoutAffectingStatistics() {
    assertTrue(histogram.record(4 * MS));
    assertFalse(histogram.record(-1));
    assertFalse(histogram.record(Long.MIN_VALUE));
    assertTrue(histogram.record(6 * MS));

    assertEquals(2, histogram.getRejectedCount());
    assertEquals(2, histogram.getSampleCount());
    assertEquals(2 * MS, histogram.getMaxJitterNanos());
  }

  @Test
  void resetClearsEverythingIncludingJitterHistory() {
    histogram.record(50 * MS);
    histogram.record(MS);
    histogram.record(-1);

    histogram.reset();
    assertEmpty();

    histogram.record(30 * MS);
    assertEquals(0, histogram.getMaxJitterNanos());
  }

  @Test
  void bucketIndexOutOfRangeThrows() {
    assertThrows(IndexOutOfBoundsException.class, () -> histogram.getBucketSampleCount(-1));
    assertThrows(
        IndexOutOfBoundsException.class,
        () -> histogram.getBucketSampleCount(LoopOverrunHistogram.BUCKET_COUNT));
  }

  @Test
  void recordingAndReadingDoNotAllocatePerCall() {
    java.lang.management.ThreadMXBean platformBean = ManagementFactory.getThreadMXBean();
    assumeTrue(platformBean instanceof ThreadMXBean);
    ThreadMXBean bean = (ThreadMXBean) platformBean;
    assumeTrue(bean.isThreadAllocatedMemorySupported() && bean.isThreadAllocatedMemoryEnabled());

    exercise(10_000);
    long before = bean.getCurrentThreadAllocatedBytes();
    long checksum = exercise(100_000);
    long allocated = bean.getCurrentThreadAllocatedBytes() - before;

    assertTrue(checksum > 0);
    // One object per iteration would exceed 1 MB; the margin absorbs JVM bookkeeping.
    assertTrue(allocated < 64 * 1024, "allocated bytes: " + allocated);
  }

  private long exercise(int iterations) {
    long checksum = 0;
    for (int i = 0; i < iterations; i++) {
      histogram.record((i % 50) * MS);
      checksum += histogram.getP95UpperBoundNanos() + histogram.getP99LowerBoundNanos();
    }
    histogram.reset();
    return checksum;
  }

  private void assertEmpty() {
    assertEquals(0, histogram.getSampleCount());
    assertEquals(0, histogram.getOverrunCount());
    assertEquals(0, histogram.getRejectedCount());
    assertEquals(0, histogram.getMaxNanos());
    assertEquals(0, histogram.getMaxJitterNanos());
    assertEquals(0, histogram.getP95LowerBoundNanos());
    assertEquals(0, histogram.getP95UpperBoundNanos());
    assertEquals(0, histogram.getP99LowerBoundNanos());
    assertEquals(0, histogram.getP99UpperBoundNanos());
    for (int i = 0; i < LoopOverrunHistogram.BUCKET_COUNT; i++) {
      assertEquals(0, histogram.getBucketSampleCount(i));
    }
  }
}
