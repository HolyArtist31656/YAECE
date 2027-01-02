// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.diagnostics;

import java.util.Arrays;
import java.util.Objects;

/**
 * Multi-stream, zero-allocation coprocessor NT4 packet diagnostics monitor backed by fixed-size
 * primitive ring buffers.
 *
 * <p>For each registered coprocessor stream, this monitor tracks:
 *
 * <ul>
 *   <li>Inter-arrival delta times ({@code dt = hostSec - prevHostSec}) in a fixed primitive ring
 *       buffer,
 *   <li>Consecutive inter-arrival jitter ({@code |dt_k - dt_{k-1}|}) and exact sliding-window p95
 *       jitter computed in-place without heap allocation,
 *   <li>Host-to-coprocessor clock-offset skew ({@code (hostSec - coprocessorSec) - baselineOffset})
 *       and step clock-jump detection with baseline re-anchoring,
 *   <li>Single-packet and burst-drop counts based on monotonic sequence-number gaps, and
 *   <li>Edge-triggered stale-frame alerts for silent or lagging coprocessor streams.
 * </ul>
 *
 * <p>All storage (per-stream ring buffers and percentile scratch buffer) is allocated once in the
 * constructor. Stream registration via {@link #registerStream(String)} happens at robot
 * initialization; every hot-loop update and query method allocates zero heap bytes.
 *
 * <p><b>Timebase contract:</b> {@code coprocessorSec} and {@code hostSec} are in seconds (matching
 * {@code Timer.getTimestamp()}). Never pass raw nanosecond {@code RobotController.getTime()} or
 * millisecond latency values without converting to seconds first.
 *
 * <p>Not thread-safe. Call all methods from the robot loop thread.
 */
public final class CoprocessorPacketSkewMonitor {

  /** Maximum number of concurrent NT4 streams supported by a single monitor instance. */
  public static final int MAX_STREAMS_LIMIT = 256;

  /** Maximum per-stream primitive ring buffer capacity. */
  public static final int MAX_RING_CAPACITY = 4_096;

  private static final long NO_SEQNUM = -1L;
  private static final int INSERTION_SORT_THRESHOLD = 32;

  /** Absorbs 1-ULP IEEE-754 decimal subtraction error at exact threshold boundaries (1 ps). */
  private static final double BOUNDARY_EPSILON_SEC = 1e-12;

  /** Classification of a packet passed to {@link #recordPacket(int, long, double, double)}. */
  public enum PacketStatus {
    /** Packet accepted in sequence with continuous clock offset. */
    ACCEPTED,
    /**
     * Packet accepted in sequence, but host-to-coprocessor clock offset jumped beyond {@link
     * Config#clockJumpThresholdSec()}; baseline offset was re-anchored to the new epoch.
     */
    ACCEPTED_CLOCK_JUMP,
    /** Packet carried the same sequence number as the latest accepted packet. */
    DUPLICATE,
    /** Packet carried an older sequence number than the latest accepted packet. */
    OUT_OF_ORDER,
    /**
     * Packet was rejected fail-closed due to negative sequence number, non-finite/negative
     * timestamps, or a backwards host monotonic clock step.
     */
    INVALID
  }

  /**
   * Immutable configuration for {@link CoprocessorPacketSkewMonitor}.
   *
   * @param maxStreams pre-allocated stream slot capacity, in {@code [1, 256]}
   * @param ringCapacity primitive ring buffer length per stream for dt/jitter/skew, in {@code [2,
   *     4096]}
   * @param staleThresholdSec age or inter-arrival gap strictly above this threshold raises a
   *     stale-frame alert, positive and finite (seconds)
   * @param maxClockSkewSec maximum allowed absolute clock-offset skew before counting a skew
   *     violation, positive and finite (seconds)
   * @param clockJumpThresholdSec consecutive clock-offset delta strictly above this magnitude is
   *     classified as a clock jump and re-anchors the baseline offset, positive and finite (seconds)
   * @param burstDropMinGap minimum number of consecutive missing sequence numbers in one gap
   *     counted as a burst drop, {@code >= 2}
   */
  public record Config(
      int maxStreams,
      int ringCapacity,
      double staleThresholdSec,
      double maxClockSkewSec,
      double clockJumpThresholdSec,
      int burstDropMinGap) {

    public Config {
      if (maxStreams < 1 || maxStreams > MAX_STREAMS_LIMIT) {
        throw new IllegalArgumentException("maxStreams must be in [1, " + MAX_STREAMS_LIMIT + "]");
      }
      if (ringCapacity < 2 || ringCapacity > MAX_RING_CAPACITY) {
        throw new IllegalArgumentException(
            "ringCapacity must be in [2, " + MAX_RING_CAPACITY + "]");
      }
      requirePositiveFinite(staleThresholdSec, "staleThresholdSec");
      requirePositiveFinite(maxClockSkewSec, "maxClockSkewSec");
      requirePositiveFinite(clockJumpThresholdSec, "clockJumpThresholdSec");
      if (burstDropMinGap < 2) {
        throw new IllegalArgumentException("burstDropMinGap must be >= 2");
      }
    }

    /** Returns sensible SystemCore defaults (8 streams, 128-sample ring, 250 ms stale bound). */
    public static Config defaults() {
      return new Config(8, 128, 0.250, 0.050, 0.250, 2);
    }
  }

  private final Config config;
  private final int ringCapacity;

  private final String[] streamNames;
  private final double[][] dtRings;
  private final double[][] jitterRings;
  private final double[][] skewRings;
  private final double[] sortScratch;

  private final int[] dtHead;
  private final int[] dtCount;
  private final int[] jitterHead;
  private final int[] jitterCount;
  private final int[] skewHead;
  private final int[] skewCount;

  private final long[] highestSeqnum;
  private final long[] acceptedCount;
  private final long[] duplicateCount;
  private final long[] outOfOrderCount;
  private final long[] invalidCount;
  private final long[] hostClockBackstepCount;

  private final long[] dropEventCount;
  private final long[] totalDroppedPackets;
  private final long[] burstDropCount;
  private final long[] burstDroppedPackets;
  private final long[] lastDropGap;
  private final long[] maxDropGap;

  private final double[] lastHostSec;
  private final double[] lastDtSec;
  private final double[] minDtSec;
  private final double[] maxDtSec;
  private final double[] lastJitterSec;
  private final double[] maxJitterSec;

  private final double[] baselineOffsetSec;
  private final double[] lastRawOffsetSec;
  private final double[] lastClockSkewSec;
  private final double[] minClockSkewSec;
  private final double[] maxClockSkewSec;
  private final long[] skewViolationCount;
  private final long[] clockJumpCount;
  private final double[] lastClockJumpSec;
  private final double[] maxAbsClockJumpSec;

  private final boolean[] staleAlertActive;
  private final long[] staleAlertCount;

  private int streamCount;
  private long totalStaleAlertCount;
  private long totalBurstDropCount;
  private long totalDroppedPacketCount;
  private long totalClockJumpCount;

  /** Creates a monitor with {@link Config#defaults()}. */
  public CoprocessorPacketSkewMonitor() {
    this(Config.defaults());
  }

  /**
   * Creates a monitor with pre-allocated primitive ring buffers for up to {@code
   * config.maxStreams()} coprocessor NT4 streams.
   *
   * @param config validated monitor configuration
   */
  public CoprocessorPacketSkewMonitor(Config config) {
    this.config = Objects.requireNonNull(config, "config must not be null");
    int maxStreams = config.maxStreams();
    this.ringCapacity = config.ringCapacity();

    this.streamNames = new String[maxStreams];
    this.dtRings = new double[maxStreams][ringCapacity];
    this.jitterRings = new double[maxStreams][ringCapacity];
    this.skewRings = new double[maxStreams][ringCapacity];
    this.sortScratch = new double[ringCapacity];

    this.dtHead = new int[maxStreams];
    this.dtCount = new int[maxStreams];
    this.jitterHead = new int[maxStreams];
    this.jitterCount = new int[maxStreams];
    this.skewHead = new int[maxStreams];
    this.skewCount = new int[maxStreams];

    this.highestSeqnum = new long[maxStreams];
    this.acceptedCount = new long[maxStreams];
    this.duplicateCount = new long[maxStreams];
    this.outOfOrderCount = new long[maxStreams];
    this.invalidCount = new long[maxStreams];
    this.hostClockBackstepCount = new long[maxStreams];

    this.dropEventCount = new long[maxStreams];
    this.totalDroppedPackets = new long[maxStreams];
    this.burstDropCount = new long[maxStreams];
    this.burstDroppedPackets = new long[maxStreams];
    this.lastDropGap = new long[maxStreams];
    this.maxDropGap = new long[maxStreams];

    this.lastHostSec = new double[maxStreams];
    this.lastDtSec = new double[maxStreams];
    this.minDtSec = new double[maxStreams];
    this.maxDtSec = new double[maxStreams];
    this.lastJitterSec = new double[maxStreams];
    this.maxJitterSec = new double[maxStreams];

    this.baselineOffsetSec = new double[maxStreams];
    this.lastRawOffsetSec = new double[maxStreams];
    this.lastClockSkewSec = new double[maxStreams];
    this.minClockSkewSec = new double[maxStreams];
    this.maxClockSkewSec = new double[maxStreams];
    this.skewViolationCount = new long[maxStreams];
    this.clockJumpCount = new long[maxStreams];
    this.lastClockJumpSec = new double[maxStreams];
    this.maxAbsClockJumpSec = new double[maxStreams];

    this.staleAlertActive = new boolean[maxStreams];
    this.staleAlertCount = new long[maxStreams];

    Arrays.fill(highestSeqnum, NO_SEQNUM);
  }

  /**
   * Registers a coprocessor NT4 stream during initialization and returns its zero-based slot ID.
   *
   * @param streamName unique non-blank stream identifier (e.g., {@code
   *     "yaece/perception/front_cam"})
   * @return fixed stream ID in {@code [0, maxStreams - 1]}
   * @throws NullPointerException if {@code streamName} is null
   * @throws IllegalArgumentException if {@code streamName} is blank or already registered
   * @throws IllegalStateException if all pre-allocated stream slots are occupied
   */
  public int registerStream(String streamName) {
    Objects.requireNonNull(streamName, "streamName must not be null");
    if (streamName.isBlank()) {
      throw new IllegalArgumentException("streamName must not be blank");
    }
    for (int i = 0; i < streamCount; i++) {
      if (streamNames[i].equals(streamName)) {
        throw new IllegalArgumentException("Stream already registered: " + streamName);
      }
    }
    if (streamCount == streamNames.length) {
      throw new IllegalStateException(
          "Maximum stream capacity reached (" + streamNames.length + ")");
    }
    int id = streamCount++;
    streamNames[id] = streamName;
    clearStreamState(id);
    return id;
  }

  /**
   * Looks up a previously registered stream ID without allocating.
   *
   * @param streamName stream identifier
   * @return slot ID, or {@code -1} if null or not registered
   */
  public int findStream(String streamName) {
    if (streamName == null) {
      return -1;
    }
    for (int i = 0; i < streamCount; i++) {
      if (streamNames[i].equals(streamName)) {
        return i;
      }
    }
    return -1;
  }

  /**
   * Records one incoming coprocessor NT4 packet for the given stream slot. Zero heap allocation.
   *
   * @param streamId registered stream ID from {@link #registerStream(String)}
   * @param seqnum monotonic non-negative sequence number
   * @param coprocessorSec capture/publish timestamp on the coprocessor clock, in seconds
   * @param hostSec receive timestamp on the robot monotonic clock, in seconds
   * @return classification of how the packet was handled
   */
  public PacketStatus recordPacket(
      int streamId, long seqnum, double coprocessorSec, double hostSec) {
    Objects.checkIndex(streamId, streamCount);
    if (seqnum < 0L || !isValidTimestamp(coprocessorSec) || !isValidTimestamp(hostSec)) {
      invalidCount[streamId]++;
      return PacketStatus.INVALID;
    }

    long prevSeq = highestSeqnum[streamId];
    if (prevSeq != NO_SEQNUM) {
      if (seqnum == prevSeq) {
        duplicateCount[streamId]++;
        return PacketStatus.DUPLICATE;
      }
      if (seqnum < prevSeq) {
        outOfOrderCount[streamId]++;
        return PacketStatus.OUT_OF_ORDER;
      }
      if (hostSec < lastHostSec[streamId]) {
        hostClockBackstepCount[streamId]++;
        invalidCount[streamId]++;
        return PacketStatus.INVALID;
      }
    }

    double rawOffsetSec = hostSec - coprocessorSec;
    boolean clockJump = false;

    if (prevSeq == NO_SEQNUM) {
      baselineOffsetSec[streamId] = rawOffsetSec;
      lastRawOffsetSec[streamId] = rawOffsetSec;
      lastClockSkewSec[streamId] = 0.0;
      minClockSkewSec[streamId] = 0.0;
      maxClockSkewSec[streamId] = 0.0;
      pushRing(skewRings[streamId], skewHead, skewCount, streamId, 0.0);
    } else {
      long gap = (seqnum - prevSeq) - 1L;
      if (gap > 0L) {
        recordGap(streamId, gap);
      }

      double dtSec = hostSec - lastHostSec[streamId];
      if (dtSec > config.staleThresholdSec() + BOUNDARY_EPSILON_SEC
          && !staleAlertActive[streamId]) {
        staleAlertCount[streamId]++;
        totalStaleAlertCount++;
      }

      recordInterArrivalDt(streamId, dtSec);

      double deltaOffsetSec = rawOffsetSec - lastRawOffsetSec[streamId];
      lastRawOffsetSec[streamId] = rawOffsetSec;

      if (Math.abs(deltaOffsetSec) > config.clockJumpThresholdSec() + BOUNDARY_EPSILON_SEC) {
        clockJump = true;
        clockJumpCount[streamId]++;
        totalClockJumpCount++;
        lastClockJumpSec[streamId] = deltaOffsetSec;
        maxAbsClockJumpSec[streamId] =
            Math.max(maxAbsClockJumpSec[streamId], Math.abs(deltaOffsetSec));
        baselineOffsetSec[streamId] = rawOffsetSec;
        lastClockSkewSec[streamId] = 0.0;
        pushRing(skewRings[streamId], skewHead, skewCount, streamId, 0.0);
      } else {
        double skewSec = rawOffsetSec - baselineOffsetSec[streamId];
        lastClockSkewSec[streamId] = skewSec;
        minClockSkewSec[streamId] = Math.min(minClockSkewSec[streamId], skewSec);
        maxClockSkewSec[streamId] = Math.max(maxClockSkewSec[streamId], skewSec);
        if (Math.abs(skewSec) > config.maxClockSkewSec() + BOUNDARY_EPSILON_SEC) {
          skewViolationCount[streamId]++;
        }
        pushRing(skewRings[streamId], skewHead, skewCount, streamId, skewSec);
      }
    }

    highestSeqnum[streamId] = seqnum;
    acceptedCount[streamId]++;
    lastHostSec[streamId] = hostSec;
    staleAlertActive[streamId] = false;

    return clockJump ? PacketStatus.ACCEPTED_CLOCK_JUMP : PacketStatus.ACCEPTED;
  }

  /**
   * Evaluates staleness across all registered streams at {@code nowSec}, latching edge-triggered
   * stale-frame alerts without allocating.
   *
   * <p>A stream that has never received a packet, whose {@code nowSec} is invalid or earlier than
   * its last accepted packet, or whose age {@code nowSec - lastHostSec} strictly exceeds {@link
   * Config#staleThresholdSec()} is considered stale (fail-closed). Each fresh-to-stale transition
   * increments the stream's alert counter once until a fresh packet clears the alert.
   *
   * @param nowSec current robot monotonic clock time in seconds
   * @return number of registered streams currently stale
   */
  public int updateStaleAlerts(double nowSec) {
    int staleStreams = 0;
    for (int i = 0; i < streamCount; i++) {
      if (isStreamStaleUnchecked(i, nowSec)) {
        staleStreams++;
        if (!staleAlertActive[i]) {
          staleAlertActive[i] = true;
          staleAlertCount[i]++;
          totalStaleAlertCount++;
        }
      } else {
        staleAlertActive[i] = false;
      }
    }
    return staleStreams;
  }

  /**
   * Pure staleness query for a single stream. Returns {@code true} (fail-closed) before the first
   * accepted packet, on invalid/backwards {@code nowSec}, or when age exceeds {@link
   * Config#staleThresholdSec()}.
   */
  public boolean isStreamStale(int streamId, double nowSec) {
    Objects.checkIndex(streamId, streamCount);
    return isStreamStaleUnchecked(streamId, nowSec);
  }

  /** Returns {@code true} if any registered stream is currently stale at {@code nowSec}. */
  public boolean isAnyStreamStale(double nowSec) {
    for (int i = 0; i < streamCount; i++) {
      if (isStreamStaleUnchecked(i, nowSec)) {
        return true;
      }
    }
    return false;
  }

  /**
   * Computes the exact nearest-rank 95th percentile jitter in seconds over the stream's sliding
   * ring buffer with zero heap allocation. Returns {@code 0.0} when no jitter samples exist.
   */
  public double getP95JitterSec(int streamId) {
    return getPercentileJitterSec(streamId, 95.0);
  }

  /**
   * Computes the exact nearest-rank jitter percentile over the stream's sliding ring buffer with
   * zero heap allocation.
   *
   * @param streamId registered stream ID
   * @param percentile percentile in {@code (0.0, 100.0]}
   * @return jitter in seconds, or {@code 0.0} if no jitter samples exist yet
   */
  public double getPercentileJitterSec(int streamId, double percentile) {
    Objects.checkIndex(streamId, streamCount);
    validatePercentile(percentile);
    int count = jitterCount[streamId];
    if (count == 0) {
      return 0.0;
    }
    System.arraycopy(jitterRings[streamId], 0, sortScratch, 0, count);
    return percentileOfScratch(count, percentile);
  }

  /**
   * Computes the exact nearest-rank 95th percentile inter-arrival {@code dt} in seconds over the
   * stream's sliding ring buffer with zero heap allocation.
   */
  public double getP95InterArrivalDtSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    int count = dtCount[streamId];
    if (count == 0) {
      return 0.0;
    }
    System.arraycopy(dtRings[streamId], 0, sortScratch, 0, count);
    return percentileOfScratch(count, 95.0);
  }

  /**
   * Computes the exact nearest-rank 95th percentile absolute clock-offset skew in seconds over the
   * stream's sliding ring buffer with zero heap allocation.
   */
  public double getP95AbsClockOffsetSkewSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    int count = skewCount[streamId];
    if (count == 0) {
      return 0.0;
    }
    double[] ring = skewRings[streamId];
    for (int i = 0; i < count; i++) {
      sortScratch[i] = Math.abs(ring[i]);
    }
    return percentileOfScratch(count, 95.0);
  }

  /**
   * Returns the mean inter-arrival {@code dt} in seconds across samples currently in the stream's
   * ring buffer, or {@code 0.0} before two packets have been accepted.
   */
  public double getMeanInterArrivalDtSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    int count = dtCount[streamId];
    if (count == 0) {
      return 0.0;
    }
    double[] ring = dtRings[streamId];
    double sum = 0.0;
    for (int i = 0; i < count; i++) {
      sum += ring[i];
    }
    return sum / count;
  }

  /**
   * Resets all statistics and ring buffers for a single stream (e.g., after a coprocessor restart)
   * while keeping its registration slot intact. Zero heap allocation.
   */
  public void resetStream(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    totalStaleAlertCount -= staleAlertCount[streamId];
    totalBurstDropCount -= burstDropCount[streamId];
    totalDroppedPacketCount -= totalDroppedPackets[streamId];
    totalClockJumpCount -= clockJumpCount[streamId];
    clearStreamState(streamId);
  }

  /**
   * Resets all statistics and ring buffers across every registered stream while keeping stream
   * registrations intact. Zero heap allocation.
   */
  public void resetAll() {
    for (int i = 0; i < streamCount; i++) {
      clearStreamState(i);
    }
    totalStaleAlertCount = 0L;
    totalBurstDropCount = 0L;
    totalDroppedPacketCount = 0L;
    totalClockJumpCount = 0L;
  }

  public Config getConfig() {
    return config;
  }

  public int getMaxStreams() {
    return streamNames.length;
  }

  public int getStreamCount() {
    return streamCount;
  }

  public int getRingCapacity() {
    return ringCapacity;
  }

  public String getStreamName(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return streamNames[streamId];
  }

  public long getHighestSeqnum(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return highestSeqnum[streamId];
  }

  public long getAcceptedCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return acceptedCount[streamId];
  }

  public long getDuplicateCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return duplicateCount[streamId];
  }

  public long getOutOfOrderCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return outOfOrderCount[streamId];
  }

  public long getInvalidCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return invalidCount[streamId];
  }

  public long getHostClockBackstepCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return hostClockBackstepCount[streamId];
  }

  public int getInterArrivalSampleCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return dtCount[streamId];
  }

  public int getJitterSampleCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return jitterCount[streamId];
  }

  public int getClockSkewSampleCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return skewCount[streamId];
  }

  public double getLastInterArrivalDtSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return lastDtSec[streamId];
  }

  public double getMinInterArrivalDtSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return dtCount[streamId] == 0 ? 0.0 : minDtSec[streamId];
  }

  public double getMaxInterArrivalDtSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return maxDtSec[streamId];
  }

  public double getLastJitterSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return lastJitterSec[streamId];
  }

  public double getMaxJitterSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return maxJitterSec[streamId];
  }

  public double getBaselineOffsetSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return baselineOffsetSec[streamId];
  }

  public double getClockOffsetSkewSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return lastClockSkewSec[streamId];
  }

  public double getMinClockOffsetSkewSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return minClockSkewSec[streamId];
  }

  public double getMaxClockOffsetSkewSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return maxClockSkewSec[streamId];
  }

  public boolean isClockSkewWithinBound(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return acceptedCount[streamId] > 0L
        && Math.abs(lastClockSkewSec[streamId]) <= config.maxClockSkewSec() + BOUNDARY_EPSILON_SEC;
  }

  public long getSkewViolationCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return skewViolationCount[streamId];
  }

  public long getClockJumpCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return clockJumpCount[streamId];
  }

  public double getLastClockJumpSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return lastClockJumpSec[streamId];
  }

  public double getMaxAbsClockJumpSec(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return maxAbsClockJumpSec[streamId];
  }

  public long getDropEventCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return dropEventCount[streamId];
  }

  public long getDroppedPacketCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return totalDroppedPackets[streamId];
  }

  public long getBurstDropCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return burstDropCount[streamId];
  }

  public long getBurstDroppedPacketCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return burstDroppedPackets[streamId];
  }

  public long getLastDropGap(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return lastDropGap[streamId];
  }

  public long getMaxDropGap(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return maxDropGap[streamId];
  }

  public boolean isStaleAlertActive(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return staleAlertActive[streamId];
  }

  public long getStaleAlertCount(int streamId) {
    Objects.checkIndex(streamId, streamCount);
    return staleAlertCount[streamId];
  }

  /**
   * Returns seconds elapsed since the last accepted packet on {@code streamId}, or {@link
   * Double#POSITIVE_INFINITY} before the first packet or on invalid/backwards {@code nowSec}.
   */
  public double getSecondsSinceLastPacket(int streamId, double nowSec) {
    Objects.checkIndex(streamId, streamCount);
    if (acceptedCount[streamId] == 0L
        || !isValidTimestamp(nowSec)
        || nowSec < lastHostSec[streamId]) {
      return Double.POSITIVE_INFINITY;
    }
    return nowSec - lastHostSec[streamId];
  }

  public long getTotalStaleAlertCount() {
    return totalStaleAlertCount;
  }

  public long getTotalBurstDropCount() {
    return totalBurstDropCount;
  }

  public long getTotalDroppedPacketCount() {
    return totalDroppedPacketCount;
  }

  public long getTotalClockJumpCount() {
    return totalClockJumpCount;
  }

  private void recordGap(int streamId, long gap) {
    dropEventCount[streamId]++;
    totalDroppedPackets[streamId] += gap;
    totalDroppedPacketCount += gap;
    lastDropGap[streamId] = gap;
    maxDropGap[streamId] = Math.max(maxDropGap[streamId], gap);
    if (gap >= config.burstDropMinGap()) {
      burstDropCount[streamId]++;
      totalBurstDropCount++;
      burstDroppedPackets[streamId] += gap;
    }
  }

  private void recordInterArrivalDt(int streamId, double dtSec) {
    if (dtCount[streamId] == 0) {
      minDtSec[streamId] = dtSec;
      maxDtSec[streamId] = dtSec;
    } else {
      double jitterSec = Math.abs(dtSec - lastDtSec[streamId]);
      lastJitterSec[streamId] = jitterSec;
      maxJitterSec[streamId] = Math.max(maxJitterSec[streamId], jitterSec);
      pushRing(jitterRings[streamId], jitterHead, jitterCount, streamId, jitterSec);
      minDtSec[streamId] = Math.min(minDtSec[streamId], dtSec);
      maxDtSec[streamId] = Math.max(maxDtSec[streamId], dtSec);
    }
    lastDtSec[streamId] = dtSec;
    pushRing(dtRings[streamId], dtHead, dtCount, streamId, dtSec);
  }

  private void pushRing(double[] ring, int[] heads, int[] counts, int streamId, double value) {
    int head = heads[streamId];
    ring[head] = value;
    heads[streamId] = (head + 1 == ringCapacity) ? 0 : head + 1;
    if (counts[streamId] < ringCapacity) {
      counts[streamId]++;
    }
  }

  private boolean isStreamStaleUnchecked(int streamId, double nowSec) {
    if (acceptedCount[streamId] == 0L
        || !isValidTimestamp(nowSec)
        || nowSec < lastHostSec[streamId]) {
      return true;
    }
    return (nowSec - lastHostSec[streamId]) > config.staleThresholdSec() + BOUNDARY_EPSILON_SEC;
  }

  private void clearStreamState(int streamId) {
    Arrays.fill(dtRings[streamId], 0.0);
    Arrays.fill(jitterRings[streamId], 0.0);
    Arrays.fill(skewRings[streamId], 0.0);
    dtHead[streamId] = 0;
    dtCount[streamId] = 0;
    jitterHead[streamId] = 0;
    jitterCount[streamId] = 0;
    skewHead[streamId] = 0;
    skewCount[streamId] = 0;
    highestSeqnum[streamId] = NO_SEQNUM;
    acceptedCount[streamId] = 0L;
    duplicateCount[streamId] = 0L;
    outOfOrderCount[streamId] = 0L;
    invalidCount[streamId] = 0L;
    hostClockBackstepCount[streamId] = 0L;
    dropEventCount[streamId] = 0L;
    totalDroppedPackets[streamId] = 0L;
    burstDropCount[streamId] = 0L;
    burstDroppedPackets[streamId] = 0L;
    lastDropGap[streamId] = 0L;
    maxDropGap[streamId] = 0L;
    lastHostSec[streamId] = 0.0;
    lastDtSec[streamId] = 0.0;
    minDtSec[streamId] = 0.0;
    maxDtSec[streamId] = 0.0;
    lastJitterSec[streamId] = 0.0;
    maxJitterSec[streamId] = 0.0;
    baselineOffsetSec[streamId] = 0.0;
    lastRawOffsetSec[streamId] = 0.0;
    lastClockSkewSec[streamId] = 0.0;
    minClockSkewSec[streamId] = 0.0;
    maxClockSkewSec[streamId] = 0.0;
    skewViolationCount[streamId] = 0L;
    clockJumpCount[streamId] = 0L;
    lastClockJumpSec[streamId] = 0.0;
    maxAbsClockJumpSec[streamId] = 0.0;
    staleAlertActive[streamId] = false;
    staleAlertCount[streamId] = 0L;
  }

  private double percentileOfScratch(int count, double percentile) {
    sortInPlace(sortScratch, count);
    int rank = (int) Math.ceil((percentile / 100.0) * count);
    int index = Math.max(0, Math.min(count - 1, rank - 1));
    return sortScratch[index];
  }

  private static void sortInPlace(double[] values, int length) {
    if (length <= 1) {
      return;
    }
    if (length <= INSERTION_SORT_THRESHOLD) {
      for (int i = 1; i < length; i++) {
        double key = values[i];
        int j = i - 1;
        while (j >= 0 && values[j] > key) {
          values[j + 1] = values[j];
          j--;
        }
        values[j + 1] = key;
      }
      return;
    }
    // Deterministic in-place heapsort guarantees zero heap allocation across all JVMs.
    for (int start = (length >>> 1) - 1; start >= 0; start--) {
      siftDown(values, start, length);
    }
    for (int end = length - 1; end > 0; end--) {
      double tmp = values[0];
      values[0] = values[end];
      values[end] = tmp;
      siftDown(values, 0, end);
    }
  }

  private static void siftDown(double[] values, int root, int end) {
    while (true) {
      int left = (root << 1) + 1;
      if (left >= end) {
        return;
      }
      int largest = root;
      if (values[largest] < values[left]) {
        largest = left;
      }
      int right = left + 1;
      if (right < end && values[largest] < values[right]) {
        largest = right;
      }
      if (largest == root) {
        return;
      }
      double tmp = values[root];
      values[root] = values[largest];
      values[largest] = tmp;
      root = largest;
    }
  }

  private static boolean isValidTimestamp(double sec) {
    return Double.isFinite(sec) && sec >= 0.0;
  }

  private static void validatePercentile(double percentile) {
    if (!Double.isFinite(percentile) || percentile <= 0.0 || percentile > 100.0) {
      throw new IllegalArgumentException("percentile must be finite and in (0, 100]");
    }
  }

  private static void requirePositiveFinite(double value, String name) {
    if (!Double.isFinite(value) || value <= 0.0) {
      throw new IllegalArgumentException(name + " must be positive and finite");
    }
  }
}
