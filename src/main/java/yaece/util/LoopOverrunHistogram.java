// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Arrays;

/**
 * Fixed-bucket histogram of periodic loop latency against the 20 ms FRC loop budget. All storage is
 * allocated at construction, so no method allocates afterwards.
 *
 * <p>A sample is how long one loop iteration took, in nanoseconds (the unit of {@code
 * RobotController.getTime()}):
 *
 * <pre>{@code
 * long start = RobotController.getTime();
 * runLoop();
 * histogram.record(RobotController.getTime() - start);
 * }</pre>
 *
 * <p>Buckets are 1 ms wide and include their upper edge: bucket 0 is [0, 1] ms, bucket {@code i} is
 * (i, i + 1] ms for i from 1 to 39, and the last bucket holds everything above 40 ms. A loop of
 * exactly 20 ms is therefore on time and shares no bucket with an overrun.
 *
 * <p>Jitter is the absolute difference between two consecutive accepted samples.
 *
 * <p>Not thread-safe: record and read from the same thread.
 */
public final class LoopOverrunHistogram {
  /** Loop budget. A sample strictly longer than this is an overrun. */
  public static final long LOOP_BUDGET_NANOS = 20_000_000L;

  /** Width of every bounded bucket. */
  public static final long BUCKET_WIDTH_NANOS = 1_000_000L;

  /** Number of buckets, including the final overflow bucket. */
  public static final int BUCKET_COUNT = 41;

  private static final int OVERFLOW_BUCKET = BUCKET_COUNT - 1;
  private static final long NO_SAMPLE = -1L;

  private final long[] buckets = new long[BUCKET_COUNT];
  private long sampleCount;
  private long overrunCount;
  private long rejectedCount;
  private long maxNanos;
  private long maxJitterNanos;
  private long previousNanos = NO_SAMPLE;

  /**
   * Records one loop duration. A negative duration means the caller's clock arithmetic is wrong; it
   * is counted as rejected and otherwise ignored, so that diagnostics never stop the robot loop.
   *
   * @param loopNanos loop duration in nanoseconds
   * @return true if the sample was accepted
   */
  public boolean record(long loopNanos) {
    if (loopNanos < 0L) {
      rejectedCount++;
      return false;
    }
    buckets[bucketIndex(loopNanos)]++;
    sampleCount++;
    if (loopNanos > LOOP_BUDGET_NANOS) {
      overrunCount++;
    }
    maxNanos = Math.max(maxNanos, loopNanos);
    if (previousNanos != NO_SAMPLE) {
      maxJitterNanos = Math.max(maxJitterNanos, Math.abs(loopNanos - previousNanos));
    }
    previousNanos = loopNanos;
    return true;
  }

  /** Clears all samples and statistics. */
  public void reset() {
    Arrays.fill(buckets, 0L);
    sampleCount = 0L;
    overrunCount = 0L;
    rejectedCount = 0L;
    maxNanos = 0L;
    maxJitterNanos = 0L;
    previousNanos = NO_SAMPLE;
  }

  public long getSampleCount() {
    return sampleCount;
  }

  public long getOverrunCount() {
    return overrunCount;
  }

  public long getRejectedCount() {
    return rejectedCount;
  }

  public long getMaxNanos() {
    return maxNanos;
  }

  public long getMaxJitterNanos() {
    return maxJitterNanos;
  }

  /**
   * Returns the number of samples in one bucket.
   *
   * @param index bucket index from 0 to {@code BUCKET_COUNT - 1}
   */
  public long getBucketSampleCount(int index) {
    return buckets[index];
  }

  /** Lower edge of the bucket holding the 95th percentile, or 0 with no samples. */
  public long getP95LowerBoundNanos() {
    return percentileLowerBoundNanos(95);
  }

  /** Upper edge of the bucket holding the 95th percentile, or 0 with no samples. */
  public long getP95UpperBoundNanos() {
    return percentileUpperBoundNanos(95);
  }

  /** Lower edge of the bucket holding the 99th percentile, or 0 with no samples. */
  public long getP99LowerBoundNanos() {
    return percentileLowerBoundNanos(99);
  }

  /** Upper edge of the bucket holding the 99th percentile, or 0 with no samples. */
  public long getP99UpperBoundNanos() {
    return percentileUpperBoundNanos(99);
  }

  private long percentileLowerBoundNanos(int percentile) {
    if (sampleCount == 0L) {
      return 0L;
    }
    return percentileBucket(percentile) * BUCKET_WIDTH_NANOS;
  }

  private long percentileUpperBoundNanos(int percentile) {
    if (sampleCount == 0L) {
      return 0L;
    }
    int index = percentileBucket(percentile);
    // The overflow bucket has no fixed edge, so the largest sample seen bounds it.
    return index == OVERFLOW_BUCKET ? maxNanos : (index + 1) * BUCKET_WIDTH_NANOS;
  }

  /** Nearest-rank percentile in integer arithmetic. Requires at least one sample. */
  private int percentileBucket(int percentile) {
    long rank = (sampleCount * percentile + 99L) / 100L;
    long seen = 0L;
    for (int i = 0; i < OVERFLOW_BUCKET; i++) {
      seen += buckets[i];
      if (seen >= rank) {
        return i;
      }
    }
    return OVERFLOW_BUCKET;
  }

  private static int bucketIndex(long loopNanos) {
    if (loopNanos == 0L) {
      return 0;
    }
    return (int) Math.min((loopNanos - 1L) / BUCKET_WIDTH_NANOS, OVERFLOW_BUCKET);
  }
}
