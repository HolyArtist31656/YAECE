// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

/**
 * FRC 6328 Project Idun-inspired coprocessor link watchdog tracking monotonic {@code seqnum} packet
 * loss, out-of-order frames, and comms timeout fail-safe transitions.
 */
public final class CoprocessorLinkWatchdog {
  public enum LinkState {
    HEALTHY,
    DEGRADED,
    LOCAL_FAILSAFE
  }

  private final double timeoutSeconds;
  private final double degradedLossThreshold;
  private long lastSeqnum = -1L;
  private long receivedCount = 0L;
  private long droppedCount = 0L;
  private double lastPacketTimeSec = Double.NEGATIVE_INFINITY;

  public CoprocessorLinkWatchdog(double timeoutSeconds, double degradedLossThreshold) {
    if (!Double.isFinite(timeoutSeconds) || timeoutSeconds <= 0.0) {
      throw new IllegalArgumentException("timeoutSeconds must be positive");
    }
    if (!Double.isFinite(degradedLossThreshold)
        || degradedLossThreshold <= 0.0
        || degradedLossThreshold >= 1.0) {
      throw new IllegalArgumentException("degradedLossThreshold must be in (0, 1)");
    }
    this.timeoutSeconds = timeoutSeconds;
    this.degradedLossThreshold = degradedLossThreshold;
  }

  /** Records an incoming packet; returns false if out-of-order or duplicate. */
  public boolean recordPacket(long seqnum, double nowSec) {
    if (seqnum < 0 || !Double.isFinite(nowSec)) {
      return false;
    }
    if (lastSeqnum >= 0 && seqnum <= lastSeqnum) {
      return false;
    }
    if (lastSeqnum >= 0 && seqnum > lastSeqnum + 1) {
      droppedCount += (seqnum - lastSeqnum - 1);
    }
    lastSeqnum = seqnum;
    receivedCount++;
    lastPacketTimeSec = nowSec;
    return true;
  }

  public double getPacketLossRatio() {
    long total = receivedCount + droppedCount;
    return total > 0 ? (double) droppedCount / total : 0.0;
  }

  public LinkState evaluate(double nowSec) {
    if (!Double.isFinite(nowSec)
        || lastSeqnum < 0
        || (nowSec - lastPacketTimeSec) > timeoutSeconds) {
      return LinkState.LOCAL_FAILSAFE;
    }
    return getPacketLossRatio() >= degradedLossThreshold
        ? LinkState.DEGRADED
        : LinkState.HEALTHY;
  }

  public long getDroppedCount() {
    return droppedCount;
  }
}
