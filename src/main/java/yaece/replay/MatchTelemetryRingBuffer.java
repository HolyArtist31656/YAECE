// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.replay;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Thread-safe, fixed-capacity circular buffer of match telemetry snapshots designed for zero heap
 * allocation during steady-state {@link #record} calls on 50 to 250 Hz robot loops.
 *
 * <p>Internally stores primitive arrays (structure-of-arrays) sized once at construction so hot
 * control loops never allocate temporary frame objects. Snapshots and bounded drains materialize
 * immutable {@link Frame} records in oldest-to-newest FIFO order without mutating remaining unread
 * entries.
 */
public final class MatchTelemetryRingBuffer {

  /** Default capacity covering over 3 minutes of 50 Hz match telemetry (10,000 frames). */
  public static final int DEFAULT_CAPACITY = 10_000;

  /**
   * Immutable telemetry snapshot for a single match control tick.
   *
   * @param timestampSec monotonic robot or NT4 timestamp in seconds (finite, {@code >= 0})
   * @param matchTimeSec match clock in seconds (finite; may be negative outside timed FMS play)
   * @param allianceRed {@code true} for Red alliance, {@code false} for Blue alliance
   * @param participationActive {@code true} when tactical participation is active
   * @param poseX field-frame ego X position in meters (finite)
   * @param poseY field-frame ego Y position in meters (finite)
   * @param poseRad field-frame ego heading in radians (finite)
   * @param healthBitmask 32-bit subsystem and coprocessor health status bitmask
   */
  public record Frame(
      double timestampSec,
      double matchTimeSec,
      boolean allianceRed,
      boolean participationActive,
      double poseX,
      double poseY,
      double poseRad,
      int healthBitmask) {

    public Frame {
      validateFields(timestampSec, matchTimeSec, poseX, poseY, poseRad);
      timestampSec = normalizeZero(timestampSec);
      matchTimeSec = normalizeZero(matchTimeSec);
      poseX = normalizeZero(poseX);
      poseY = normalizeZero(poseY);
      poseRad = normalizeZero(poseRad);
    }
  }

  /**
   * Atomic result of a bounded drain operation, capturing the drained frames together with the
   * buffer state immediately after draining.
   *
   * @param frames immutable list of drained frames in oldest-to-newest order
   * @param remainingUnread number of unread entries still retained in the ring buffer
   * @param totalRecorded cumulative frames recorded since construction or last {@link #clear()}
   * @param totalOverwritten cumulative unread frames overwritten due to wrap-around
   */
  public record DrainSnapshot(
      List<Frame> frames, int remainingUnread, long totalRecorded, long totalOverwritten) {

    public DrainSnapshot {
      frames = frames == null ? List.of() : List.copyOf(frames);
      if (remainingUnread < 0) {
        throw new IllegalArgumentException("remainingUnread must be >= 0");
      }
      if (totalRecorded < 0) {
        throw new IllegalArgumentException("totalRecorded must be >= 0");
      }
      if (totalOverwritten < 0) {
        throw new IllegalArgumentException("totalOverwritten must be >= 0");
      }
    }
  }

  private final int capacity;
  private final double[] timestampSec;
  private final double[] matchTimeSec;
  private final boolean[] allianceRed;
  private final boolean[] participationActive;
  private final double[] poseX;
  private final double[] poseY;
  private final double[] poseRad;
  private final int[] healthBitmask;

  private int head = 0;
  private int tail = 0;
  private int size = 0;
  private long totalRecordedCount = 0L;
  private long overwrittenCount = 0L;

  /** Creates a ring buffer with {@link #DEFAULT_CAPACITY}. */
  public MatchTelemetryRingBuffer() {
    this(DEFAULT_CAPACITY);
  }

  /**
   * Creates a fixed-capacity ring buffer pre-allocating all backing primitive storage.
   *
   * @param capacity maximum number of retained frames ({@code >= 1})
   * @throws IllegalArgumentException if {@code capacity < 1}
   */
  public MatchTelemetryRingBuffer(int capacity) {
    if (capacity < 1) {
      throw new IllegalArgumentException("capacity must be >= 1, got " + capacity);
    }
    this.capacity = capacity;
    this.timestampSec = new double[capacity];
    this.matchTimeSec = new double[capacity];
    this.allianceRed = new boolean[capacity];
    this.participationActive = new boolean[capacity];
    this.poseX = new double[capacity];
    this.poseY = new double[capacity];
    this.poseRad = new double[capacity];
    this.healthBitmask = new int[capacity];
  }

  /**
   * Records a match telemetry sample into the ring buffer with zero heap allocation.
   *
   * <p>When the buffer is full, the oldest unread entry is overwritten in circular order and {@link
   * #overwrittenCount()} is incremented.
   *
   * @param timestampSec monotonic robot or NT4 timestamp in seconds (finite, {@code >= 0})
   * @param matchTimeSec match clock in seconds (finite; may be negative outside timed FMS play)
   * @param allianceRed {@code true} for Red alliance, {@code false} for Blue alliance
   * @param participationActive {@code true} when tactical participation is active
   * @param poseX field-frame ego X position in meters (finite)
   * @param poseY field-frame ego Y position in meters (finite)
   * @param poseRad field-frame ego heading in radians (finite)
   * @param healthBitmask 32-bit subsystem and coprocessor health status bitmask
   * @throws IllegalArgumentException if any floating-point input is non-finite or {@code
   *     timestampSec < 0}
   */
  public synchronized void record(
      double timestampSec,
      double matchTimeSec,
      boolean allianceRed,
      boolean participationActive,
      double poseX,
      double poseY,
      double poseRad,
      int healthBitmask) {
    validateFields(timestampSec, matchTimeSec, poseX, poseY, poseRad);

    this.timestampSec[tail] = normalizeZero(timestampSec);
    this.matchTimeSec[tail] = normalizeZero(matchTimeSec);
    this.allianceRed[tail] = allianceRed;
    this.participationActive[tail] = participationActive;
    this.poseX[tail] = normalizeZero(poseX);
    this.poseY[tail] = normalizeZero(poseY);
    this.poseRad[tail] = normalizeZero(poseRad);
    this.healthBitmask[tail] = healthBitmask;

    tail++;
    if (tail == capacity) {
      tail = 0;
    }
    if (size == capacity) {
      head = tail;
      overwrittenCount++;
    } else {
      size++;
    }
    totalRecordedCount++;
  }

  /**
   * Records an existing immutable {@link Frame} into the ring buffer with zero additional heap
   * allocation.
   *
   * @param frame telemetry frame to record (must not be null)
   */
  public void record(Frame frame) {
    Objects.requireNonNull(frame, "frame must not be null");
    record(
        frame.timestampSec(),
        frame.matchTimeSec(),
        frame.allianceRed(),
        frame.participationActive(),
        frame.poseX(),
        frame.poseY(),
        frame.poseRad(),
        frame.healthBitmask());
  }

  /** Returns the fixed maximum number of frames this buffer can hold. */
  public int capacity() {
    return capacity;
  }

  /** Returns the current number of unread frames retained in the buffer. */
  public synchronized int size() {
    return size;
  }

  /** Returns {@code true} if no unread frames are currently buffered. */
  public synchronized boolean isEmpty() {
    return size == 0;
  }

  /** Returns {@code true} if the buffer currently holds {@link #capacity()} unread frames. */
  public synchronized boolean isFull() {
    return size == capacity;
  }

  /** Returns the total number of frames recorded since construction or the last {@link #clear()}. */
  public synchronized long totalRecordedCount() {
    return totalRecordedCount;
  }

  /**
   * Returns the total number of unread frames overwritten by wrap-around since construction or the
   * last {@link #clear()}.
   */
  public synchronized long overwrittenCount() {
    return overwrittenCount;
  }

  /**
   * Returns the most recently recorded unread frame without mutating the buffer, or empty if the
   * buffer is empty.
   */
  public synchronized Optional<Frame> latest() {
    if (size == 0) {
      return Optional.empty();
    }
    int latestIdx = (tail == 0) ? (capacity - 1) : (tail - 1);
    return Optional.of(readSlot(latestIdx));
  }

  /**
   * Returns an immutable snapshot of all currently buffered unread frames in oldest-to-newest order
   * without mutating the buffer.
   */
  public synchronized List<Frame> snapshot() {
    return copyOldest(size);
  }

  /**
   * Returns an immutable snapshot of up to {@code maxFrames} oldest unread frames without mutating
   * the buffer.
   *
   * @param maxFrames maximum number of frames to include ({@code >= 0})
   * @return immutable list of at most {@code maxFrames} frames in oldest-to-newest order
   * @throws IllegalArgumentException if {@code maxFrames < 0}
   */
  public synchronized List<Frame> snapshot(int maxFrames) {
    if (maxFrames < 0) {
      throw new IllegalArgumentException("maxFrames must be >= 0, got " + maxFrames);
    }
    int count = Math.min(maxFrames, size);
    return copyOldest(count);
  }

  /**
   * Drains all currently buffered unread frames in oldest-to-newest order.
   *
   * @return immutable list of all drained frames
   */
  public synchronized List<Frame> drain() {
    return drainSnapshot(size).frames();
  }

  /**
   * Drains up to {@code maxFrames} oldest unread frames in oldest-to-newest order without mutating
   * any unread entries that remain in the buffer.
   *
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @return immutable list of drained frames
   * @throws IllegalArgumentException if {@code maxFrames < 0}
   */
  public synchronized List<Frame> drain(int maxFrames) {
    return drainSnapshot(maxFrames).frames();
  }

  /**
   * Atomically drains up to {@code maxFrames} oldest unread frames and returns the drained frames
   * together with post-drain buffer counters, leaving all remaining unread entries untouched.
   *
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @return immutable {@link DrainSnapshot} containing drained frames and buffer state
   * @throws IllegalArgumentException if {@code maxFrames < 0}
   */
  public synchronized DrainSnapshot drainSnapshot(int maxFrames) {
    if (maxFrames < 0) {
      throw new IllegalArgumentException("maxFrames must be >= 0, got " + maxFrames);
    }
    int count = Math.min(maxFrames, size);
    if (count == 0) {
      return new DrainSnapshot(List.of(), size, totalRecordedCount, overwrittenCount);
    }
    List<Frame> drained = copyOldest(count);
    int remainingToWrap = capacity - head;
    head = (count < remainingToWrap) ? (head + count) : (count - remainingToWrap);
    size -= count;
    return new DrainSnapshot(drained, size, totalRecordedCount, overwrittenCount);
  }

  /** Resets buffer cursors and counters without reallocating the backing primitive arrays. */
  public synchronized void clear() {
    head = 0;
    tail = 0;
    size = 0;
    totalRecordedCount = 0L;
    overwrittenCount = 0L;
  }

  private List<Frame> copyOldest(int count) {
    if (count == 0) {
      return List.of();
    }
    Frame[] out = new Frame[count];
    int remainingToWrap = capacity - head;
    for (int i = 0; i < count; i++) {
      int idx = (i < remainingToWrap) ? (head + i) : (i - remainingToWrap);
      out[i] = readSlot(idx);
    }
    return List.of(out);
  }

  private Frame readSlot(int idx) {
    return new Frame(
        timestampSec[idx],
        matchTimeSec[idx],
        allianceRed[idx],
        participationActive[idx],
        poseX[idx],
        poseY[idx],
        poseRad[idx],
        healthBitmask[idx]);
  }

  private static void validateFields(
      double timestampSec, double matchTimeSec, double poseX, double poseY, double poseRad) {
    if (!Double.isFinite(timestampSec) || timestampSec < 0.0) {
      throw new IllegalArgumentException("timestampSec must be finite and >= 0");
    }
    if (!Double.isFinite(matchTimeSec)) {
      throw new IllegalArgumentException("matchTimeSec must be finite");
    }
    if (!Double.isFinite(poseX) || !Double.isFinite(poseY) || !Double.isFinite(poseRad)) {
      throw new IllegalArgumentException("pose coordinates must be finite");
    }
  }

  private static double normalizeZero(double value) {
    return value == 0.0 ? 0.0 : value;
  }
}
