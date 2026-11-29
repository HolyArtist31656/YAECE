// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

import java.util.Objects;

/**
 * Combines {@link CoprocessorLinkWatchdog} sequence-number tracking with monotonic clock-skew and
 * frame-staleness validation for {@code yaece/perception/*} coprocessor streams.
 *
 * <p>Designed for 50 to 250 Hz robot loops with zero third-party dependencies and pure-Java unit
 * testability (no native JNI required).
 */
public final class CoprocessorHealthMonitor {

  /** Immutable per-frame health evaluation snapshot. */
  public record HealthSnapshot(
      CoprocessorLinkWatchdog.LinkState linkState,
      double packetLossRatio,
      long droppedCount,
      double clockSkewSec,
      boolean frameAccepted,
      String rejectionReason) {
    public HealthSnapshot {
      Objects.requireNonNull(linkState, "linkState must not be null");
      Objects.requireNonNull(rejectionReason, "rejectionReason must not be null");
      if (!Double.isFinite(packetLossRatio) || packetLossRatio < 0.0 || packetLossRatio > 1.0) {
        throw new IllegalArgumentException("packetLossRatio must be in [0, 1]");
      }
      if (droppedCount < 0) {
        throw new IllegalArgumentException("droppedCount must be >= 0");
      }
      if (!Double.isFinite(clockSkewSec)) {
        throw new IllegalArgumentException("clockSkewSec must be finite");
      }
    }
  }

  private final CoprocessorLinkWatchdog watchdog;
  private final double maxFrameAgeSec;
  private final double maxFutureSkewSec;
  private double lastClockSkewSec = 0.0;
  private long acceptedFrames = 0L;
  private long rejectedFrames = 0L;

  /**
   * Creates a health monitor wrapping {@code watchdog} with staleness and future-skew bounds.
   *
   * @param watchdog underlying sequence-number link watchdog
   * @param maxFrameAgeSec maximum allowed frame age ({@code nowSec - frameTimestampSec}) in seconds
   * @param maxFutureSkewSec maximum allowed future clock skew ({@code frameTimestampSec - nowSec})
   *     in seconds
   */
  public CoprocessorHealthMonitor(
      CoprocessorLinkWatchdog watchdog, double maxFrameAgeSec, double maxFutureSkewSec) {
    this.watchdog = Objects.requireNonNull(watchdog, "watchdog must not be null");
    if (!Double.isFinite(maxFrameAgeSec) || maxFrameAgeSec <= 0.0) {
      throw new IllegalArgumentException("maxFrameAgeSec must be positive and finite");
    }
    if (!Double.isFinite(maxFutureSkewSec) || maxFutureSkewSec < 0.0) {
      throw new IllegalArgumentException("maxFutureSkewSec must be non-negative and finite");
    }
    this.maxFrameAgeSec = maxFrameAgeSec;
    this.maxFutureSkewSec = maxFutureSkewSec;
  }

  /**
   * Validates an incoming coprocessor heartbeat sequence number and capture timestamp against the
   * local monotonic robot clock.
   *
   * @param seqnum monotonic frame sequence number ({@code yaece/perception/heartbeatSeq})
   * @param frameTimestampSec frame timestamp in NT4 / {@code Timer.getTimestamp()} seconds
   * @param nowSec current robot monotonic time in seconds
   * @return immutable {@link HealthSnapshot} indicating whether the frame should be ingested
   */
  public HealthSnapshot evaluateFrame(long seqnum, double frameTimestampSec, double nowSec) {
    if (!Double.isFinite(nowSec) || nowSec < 0.0) {
      rejectedFrames++;
      return snapshot(0.0, 0.0, false, "non-finite or negative robot clock");
    }
    if (!Double.isFinite(frameTimestampSec) || frameTimestampSec < 0.0) {
      rejectedFrames++;
      return snapshot(nowSec, 0.0, false, "non-finite or negative frame timestamp");
    }

    double ageSec = nowSec - frameTimestampSec;
    lastClockSkewSec = ageSec;

    if (ageSec > maxFrameAgeSec) {
      rejectedFrames++;
      return snapshot(nowSec, ageSec, false, "frame stale (exceeded maxFrameAgeSec)");
    }
    if (-ageSec > maxFutureSkewSec) {
      rejectedFrames++;
      return snapshot(nowSec, ageSec, false, "frame timestamp in future (exceeded maxFutureSkew)");
    }

    boolean inOrder = watchdog.recordPacket(seqnum, nowSec);
    if (!inOrder) {
      rejectedFrames++;
      return snapshot(nowSec, ageSec, false, "duplicate or out-of-order sequence number");
    }

    acceptedFrames++;
    return snapshot(nowSec, ageSec, true, "");
  }

  /** Evaluates link health when no new frame arrived during the current tick. */
  public HealthSnapshot pollWithoutFrame(double nowSec) {
    double safeNow = Double.isFinite(nowSec) && nowSec >= 0.0 ? nowSec : 0.0;
    return snapshot(safeNow, lastClockSkewSec, false, "no new frame");
  }

  public long getAcceptedFrames() {
    return acceptedFrames;
  }

  public long getRejectedFrames() {
    return rejectedFrames;
  }

  private HealthSnapshot snapshot(
      double nowSec, double clockSkewSec, boolean accepted, String reason) {
    return new HealthSnapshot(
        watchdog.evaluate(nowSec),
        watchdog.getPacketLossRatio(),
        watchdog.getDroppedCount(),
        clockSkewSec,
        accepted,
        reason);
  }
}
