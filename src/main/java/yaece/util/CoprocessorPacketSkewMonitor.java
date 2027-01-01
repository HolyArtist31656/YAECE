// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Arrays;

/**
 * Tracks coprocessor heartbeat {@code seqnum} gaps, rejected (late or duplicate) packets,
 * host-to-coprocessor clock drift and sliding-window packet loss.
 *
 * <p>All storage is allocated in the constructor. No other method allocates, so the monitor is safe
 * to call from the 20 ms robot loop. It is not thread-safe.
 *
 * <p><b>Loss window.</b> The window covers the newest {@code windowSize} sequence numbers, starting
 * no earlier than the first accepted one. It advances only when a newer packet arrives, so a silent
 * link does not raise the loss percentage. Use {@link #getSecondsSinceLastAccepted(double)} to
 * detect silence. A packet that arrives late is rejected and stays counted as lost.
 *
 * <p><b>Clock drift.</b> The two clocks may have different epochs. The first accepted packet sets
 * the baseline offset {@code hostSec - coprocessorSec}, and drift is the change from that baseline.
 * Drift therefore includes changes in transport latency.
 *
 * <p><b>Coprocessor restart.</b> A restarted coprocessor that counts from zero again is rejected
 * until the caller calls {@link #reset()}.
 */
public final class CoprocessorPacketSkewMonitor {

  /** Outcome of {@link CoprocessorPacketSkewMonitor#recordPacket}. */
  public enum PacketResult {
    /** Newer than every earlier packet. */
    ACCEPTED,
    /** Already received and still inside the loss window. */
    DUPLICATE,
    /** Older than the newest packet and not known to be a duplicate. */
    OUT_OF_ORDER,
    /** Negative sequence number, or a negative or non-finite time. */
    INVALID
  }

  private static final int MAX_WINDOW_SIZE = 65_536;
  private static final long NO_SEQNUM = -1L;

  private final boolean[] received;
  private final double maxDriftSec;

  private long firstSeqnum;
  private long highestSeqnum;
  private int receivedInWindow;

  private long acceptedCount;
  private long duplicateCount;
  private long outOfOrderCount;
  private long invalidCount;
  private long gapCount;
  private long missingCount;
  private long lastGapSize;
  private long maxGapSize;

  private double lastAcceptedHostSec;
  private double baselineOffsetSec;
  private double driftSec;
  private double minDriftSec;
  private double maxObservedDriftSec;
  private long driftViolationCount;

  /**
   * Creates a monitor.
   *
   * @param windowSize number of sequence numbers in the loss window, from 1 to 65536
   * @param maxDriftSec largest allowed absolute clock drift in seconds, positive and finite
   */
  public CoprocessorPacketSkewMonitor(int windowSize, double maxDriftSec) {
    if (windowSize < 1 || windowSize > MAX_WINDOW_SIZE) {
      throw new IllegalArgumentException("windowSize must be in [1, " + MAX_WINDOW_SIZE + "]");
    }
    if (!Double.isFinite(maxDriftSec) || maxDriftSec <= 0.0) {
      throw new IllegalArgumentException("maxDriftSec must be positive and finite");
    }
    this.received = new boolean[windowSize];
    this.maxDriftSec = maxDriftSec;
    reset();
  }

  /**
   * Records one heartbeat packet. Only {@link PacketResult#ACCEPTED} packets update the loss window
   * and clock drift. Call once per received packet, not once per loop.
   *
   * @param seqnum heartbeat sequence number, zero or greater
   * @param coprocessorSec send time on the coprocessor clock, in seconds
   * @param hostSec receive time on the robot monotonic clock, in seconds
   * @return what happened to the packet
   */
  public PacketResult recordPacket(long seqnum, double coprocessorSec, double hostSec) {
    if (seqnum < 0 || !isValidTime(coprocessorSec) || !isValidTime(hostSec)) {
      invalidCount++;
      return PacketResult.INVALID;
    }
    double offsetSec = hostSec - coprocessorSec;
    if (highestSeqnum == NO_SEQNUM) {
      firstSeqnum = seqnum;
      baselineOffsetSec = offsetSec;
    } else if (seqnum <= highestSeqnum) {
      return reject(seqnum);
    } else {
      recordGap(seqnum - highestSeqnum - 1);
      advanceWindow(seqnum);
    }

    highestSeqnum = seqnum;
    received[slot(seqnum)] = true;
    receivedInWindow++;
    acceptedCount++;
    lastAcceptedHostSec = hostSec;
    recordDrift(offsetSec - baselineOffsetSec);
    return PacketResult.ACCEPTED;
  }

  /** Clears all history and counters, for example after a coprocessor restart. */
  public void reset() {
    Arrays.fill(received, false);
    firstSeqnum = NO_SEQNUM;
    highestSeqnum = NO_SEQNUM;
    receivedInWindow = 0;
    acceptedCount = 0L;
    duplicateCount = 0L;
    outOfOrderCount = 0L;
    invalidCount = 0L;
    gapCount = 0L;
    missingCount = 0L;
    lastGapSize = 0L;
    maxGapSize = 0L;
    lastAcceptedHostSec = 0.0;
    baselineOffsetSec = 0.0;
    driftSec = 0.0;
    minDriftSec = 0.0;
    maxObservedDriftSec = 0.0;
    driftViolationCount = 0L;
  }

  /** Returns the loss in the window from 0 to 100, or 0 before the first accepted packet. */
  public double getWindowLossPercent() {
    if (highestSeqnum == NO_SEQNUM) {
      return 0.0;
    }
    long span = highestSeqnum - firstSeqnum;
    int expected = span >= received.length - 1 ? received.length : (int) span + 1;
    return 100.0 * (expected - receivedInWindow) / expected;
  }

  /**
   * Returns the seconds since the last accepted packet. Returns positive infinity before the first
   * accepted packet, or if {@code nowSec} is invalid or earlier than that packet.
   */
  public double getSecondsSinceLastAccepted(double nowSec) {
    if (highestSeqnum == NO_SEQNUM || !isValidTime(nowSec) || nowSec < lastAcceptedHostSec) {
      return Double.POSITIVE_INFINITY;
    }
    return nowSec - lastAcceptedHostSec;
  }

  /**
   * Returns true if at least one packet was accepted and the newest drift is within the bound.
   * Returns false before the first packet.
   */
  public boolean isDriftWithinBound() {
    return highestSeqnum != NO_SEQNUM && Math.abs(driftSec) <= maxDriftSec;
  }

  /** Newest clock drift in seconds. Positive means the host clock gained on the coprocessor. */
  public double getDriftSec() {
    return driftSec;
  }

  /** Lowest drift seen, in seconds. Zero or less. */
  public double getMinDriftSec() {
    return minDriftSec;
  }

  /** Highest drift seen, in seconds. Zero or more. */
  public double getMaxDriftSec() {
    return maxObservedDriftSec;
  }

  /** Number of accepted packets whose drift was outside the bound. */
  public long getDriftViolationCount() {
    return driftViolationCount;
  }

  /** Newest accepted sequence number, or -1 before the first one. */
  public long getHighestSeqnum() {
    return highestSeqnum;
  }

  public long getAcceptedCount() {
    return acceptedCount;
  }

  public long getDuplicateCount() {
    return duplicateCount;
  }

  public long getOutOfOrderCount() {
    return outOfOrderCount;
  }

  public long getInvalidCount() {
    return invalidCount;
  }

  /** Number of times the sequence number skipped forward. */
  public long getGapCount() {
    return gapCount;
  }

  /** Total sequence numbers skipped over. Late arrivals do not lower this. */
  public long getMissingCount() {
    return missingCount;
  }

  /** Size of the newest gap. It is kept while later packets arrive in sequence. */
  public long getLastGapSize() {
    return lastGapSize;
  }

  public long getMaxGapSize() {
    return maxGapSize;
  }

  private static boolean isValidTime(double sec) {
    return Double.isFinite(sec) && sec >= 0.0;
  }

  private int slot(long seqnum) {
    return (int) (seqnum % received.length);
  }

  private PacketResult reject(long seqnum) {
    boolean inWindow = seqnum >= firstSeqnum && highestSeqnum - seqnum < received.length;
    if (inWindow && received[slot(seqnum)]) {
      duplicateCount++;
      return PacketResult.DUPLICATE;
    }
    outOfOrderCount++;
    return PacketResult.OUT_OF_ORDER;
  }

  private void recordGap(long gap) {
    if (gap == 0) {
      return;
    }
    gapCount++;
    missingCount += gap;
    lastGapSize = gap;
    maxGapSize = Math.max(maxGapSize, gap);
  }

  /** Frees the slots for every sequence number after the newest one, up to {@code seqnum}. */
  private void advanceWindow(long seqnum) {
    long step = seqnum - highestSeqnum;
    if (step >= received.length) {
      Arrays.fill(received, false);
      receivedInWindow = 0;
      return;
    }
    for (long i = 1; i <= step; i++) {
      int index = slot(highestSeqnum + i);
      if (received[index]) {
        received[index] = false;
        receivedInWindow--;
      }
    }
  }

  private void recordDrift(double newDriftSec) {
    driftSec = newDriftSec;
    minDriftSec = Math.min(minDriftSec, newDriftSec);
    maxObservedDriftSec = Math.max(maxObservedDriftSec, newDriftSec);
    if (Math.abs(newDriftSec) > maxDriftSec) {
      driftViolationCount++;
    }
  }
}
