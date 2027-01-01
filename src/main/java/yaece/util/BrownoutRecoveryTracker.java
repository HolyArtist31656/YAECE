// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Arrays;
import java.util.Objects;

/**
 * Tracks brownout events and battery voltage sag from rail voltage samples, without allocating in
 * {@link #update}.
 *
 * <p>A brownout starts when the rail voltage drops below the entry threshold, and ends when it rises
 * to the exit threshold or above. The gap between the two keeps a noisy voltage from counting one
 * sag many times. This is detection from the sampled voltage only. It does not read the controller's
 * hardware brownout flag, and a dip between two samples is not seen.
 *
 * <p>Completed events are kept in a fixed-size ring of primitive arrays. When it is full, the oldest
 * event is overwritten. The event counts keep counting.
 *
 * <p>Time is an input, in seconds from one monotonic clock. This class is not thread-safe.
 */
public final class BrownoutRecoveryTracker {
  /** Default entry threshold in volts. Tune it for the robot; it is not a hardware limit. */
  public static final double DEFAULT_ENTRY_VOLTS = 6.8;

  /** Default exit threshold in volts. */
  public static final double DEFAULT_EXIT_VOLTS = 7.5;

  /** Default number of completed events kept. */
  public static final int DEFAULT_CAPACITY = 32;

  private final double entryVolts;
  private final double exitVolts;

  private final double[] entrySeconds;
  private final double[] exitSeconds;
  private final double[] minVolts;

  private int nextSlot;
  private int retainedCount;
  private long eventCount;
  private long completedEventCount;
  private long rejectedSampleCount;

  private boolean brownedOut;
  private double activeEntrySeconds;
  private double activeMinVolts;
  private double lowestVolts;
  private double lastSampleSeconds;

  /** Creates a tracker with the default thresholds and capacity. */
  public BrownoutRecoveryTracker() {
    this(DEFAULT_ENTRY_VOLTS, DEFAULT_EXIT_VOLTS, DEFAULT_CAPACITY);
  }

  /**
   * Creates a tracker.
   *
   * @param entryVolts a brownout starts below this voltage; positive and finite
   * @param exitVolts a brownout ends at or above this voltage; finite and at least entryVolts
   * @param capacity number of completed events kept; at least 1
   */
  public BrownoutRecoveryTracker(double entryVolts, double exitVolts, int capacity) {
    if (!Double.isFinite(entryVolts) || entryVolts <= 0.0) {
      throw new IllegalArgumentException("entryVolts must be positive and finite.");
    }
    if (!Double.isFinite(exitVolts) || exitVolts < entryVolts) {
      throw new IllegalArgumentException("exitVolts must be finite and at least entryVolts.");
    }
    if (capacity < 1) {
      throw new IllegalArgumentException("capacity must be at least 1.");
    }
    this.entryVolts = entryVolts;
    this.exitVolts = exitVolts;
    this.entrySeconds = new double[capacity];
    this.exitSeconds = new double[capacity];
    this.minVolts = new double[capacity];
    reset();
  }

  /**
   * Feeds one voltage sample.
   *
   * <p>A sample is rejected, and changes nothing but the rejected count, if a value is not finite,
   * the voltage is negative, or the time is older than the last accepted sample.
   *
   * @param nowSeconds sample time in seconds
   * @param railVolts rail voltage in volts
   * @return {@code true} if a brownout is active after this call
   */
  public boolean update(double nowSeconds, double railVolts) {
    if (!Double.isFinite(nowSeconds)
        || !Double.isFinite(railVolts)
        || railVolts < 0.0
        || nowSeconds < lastSampleSeconds) {
      rejectedSampleCount++;
      return brownedOut;
    }
    lastSampleSeconds = nowSeconds;
    // Negated comparison so that the initial NaN is replaced by the first sample.
    if (!(lowestVolts <= railVolts)) {
      lowestVolts = railVolts;
    }

    if (!brownedOut) {
      if (railVolts < entryVolts) {
        brownedOut = true;
        activeEntrySeconds = nowSeconds;
        activeMinVolts = railVolts;
        eventCount++;
      }
    } else {
      activeMinVolts = Math.min(activeMinVolts, railVolts);
      if (railVolts >= exitVolts) {
        completeActiveEvent(nowSeconds);
      }
    }
    return brownedOut;
  }

  private void completeActiveEvent(double nowSeconds) {
    entrySeconds[nextSlot] = activeEntrySeconds;
    exitSeconds[nextSlot] = nowSeconds;
    minVolts[nextSlot] = activeMinVolts;
    nextSlot = (nextSlot + 1) % entrySeconds.length;
    retainedCount = Math.min(retainedCount + 1, entrySeconds.length);
    completedEventCount++;
    brownedOut = false;
    activeEntrySeconds = Double.NaN;
    activeMinVolts = Double.NaN;
  }

  /** Clears all events, counts and minimums. */
  public void reset() {
    Arrays.fill(entrySeconds, Double.NaN);
    Arrays.fill(exitSeconds, Double.NaN);
    Arrays.fill(minVolts, Double.NaN);
    nextSlot = 0;
    retainedCount = 0;
    eventCount = 0;
    completedEventCount = 0;
    rejectedSampleCount = 0;
    brownedOut = false;
    activeEntrySeconds = Double.NaN;
    activeMinVolts = Double.NaN;
    lowestVolts = Double.NaN;
    lastSampleSeconds = Double.NEGATIVE_INFINITY;
  }

  public boolean isBrownedOut() {
    return brownedOut;
  }

  /** Brownouts started since the last reset, including an active one. */
  public long getEventCount() {
    return eventCount;
  }

  /** Brownouts that have ended since the last reset. */
  public long getCompletedEventCount() {
    return completedEventCount;
  }

  public long getRejectedSampleCount() {
    return rejectedSampleCount;
  }

  /** Lowest accepted voltage since the last reset, or {@code NaN} if there is no sample. */
  public double getMinRailVolts() {
    return lowestVolts;
  }

  /** Entry time of the active brownout, or {@code NaN} if none is active. */
  public double getActiveEntrySeconds() {
    return activeEntrySeconds;
  }

  /** Lowest voltage of the active brownout, or {@code NaN} if none is active. */
  public double getActiveMinVolts() {
    return activeMinVolts;
  }

  /** Number of completed events that can be read, at most the capacity. */
  public int getRetainedEventCount() {
    return retainedCount;
  }

  /**
   * Entry time of a retained event. Index 0 is the oldest retained event.
   *
   * @throws IndexOutOfBoundsException if the index is not below {@link #getRetainedEventCount}
   */
  public double getEntrySeconds(int index) {
    return entrySeconds[slotOf(index)];
  }

  /** Exit time of a retained event. Indexed like {@link #getEntrySeconds}. */
  public double getExitSeconds(int index) {
    return exitSeconds[slotOf(index)];
  }

  /** Lowest voltage of a retained event. Indexed like {@link #getEntrySeconds}. */
  public double getEventMinVolts(int index) {
    return minVolts[slotOf(index)];
  }

  /** Seconds from entry to exit of a retained event. Indexed like {@link #getEntrySeconds}. */
  public double getRecoveryDurationSeconds(int index) {
    int slot = slotOf(index);
    return exitSeconds[slot] - entrySeconds[slot];
  }

  private int slotOf(int index) {
    Objects.checkIndex(index, retainedCount);
    return Math.floorMod(nextSlot - retainedCount + index, entrySeconds.length);
  }
}
