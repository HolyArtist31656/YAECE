// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

/**
 * Escalates a subsystem from {@link Level#HEALTHY} to {@link Level#SAFE_DISABLE} as its heartbeat
 * goes stale, and steps it back down only after the heartbeat has stayed fresh.
 *
 * <p>All times are in <b>seconds</b> and must come from one monotonic clock. The class never reads a
 * clock itself, so the same inputs always give the same outputs. It only reports a level; the caller
 * must act on it.
 *
 * <ul>
 *   <li>Staleness is {@code now - lastAcceptedHeartbeat}. Before the first accepted heartbeat it is
 *       measured from the first accepted update.
 *   <li>Escalation is immediate, inclusive of each timeout, and may skip levels.
 *   <li>Recovery drops one level each time the heartbeat has stayed younger than the warn timeout
 *       for the recovery hold.
 *   <li>A NaN, infinite or backwards {@code now} is rejected and changes nothing. A NaN, infinite,
 *       backwards or future heartbeat is ignored, so staleness keeps growing.
 * </ul>
 *
 * <p>{@link #update} does not allocate and does not throw. This class is not thread-safe.
 */
public final class SubsystemWatchdogEscalator {
  /** Escalation levels, ordered from least to most severe. */
  public enum Level {
    HEALTHY,
    WARN,
    DEGRADED,
    SAFE_DISABLE
  }

  private static final Level[] LEVELS = Level.values();

  private final double warnTimeoutSeconds;
  private final double degradedTimeoutSeconds;
  private final double safeDisableTimeoutSeconds;
  private final double recoveryHoldSeconds;

  // NaN means "not set yet" for each of these timestamps.
  private double firstUpdateSeconds = Double.NaN;
  private double lastUpdateSeconds = Double.NaN;
  private double lastHeartbeatSeconds = Double.NaN;
  private double freshSinceSeconds = Double.NaN;

  private Level level = Level.HEALTHY;
  private boolean lastUpdateAccepted = true;
  private long rejectedUpdateCount;

  /**
   * Creates an escalator in {@link Level#HEALTHY}.
   *
   * @param warnTimeoutSeconds staleness at which the level becomes WARN
   * @param degradedTimeoutSeconds staleness at which the level becomes DEGRADED
   * @param safeDisableTimeoutSeconds staleness at which the level becomes SAFE_DISABLE
   * @param recoveryHoldSeconds continuous fresh time needed to drop one level; zero is allowed
   * @throws IllegalArgumentException if a timeout is not finite and positive, the timeouts are not
   *     strictly increasing, or the recovery hold is not finite and non-negative
   */
  public SubsystemWatchdogEscalator(
      double warnTimeoutSeconds,
      double degradedTimeoutSeconds,
      double safeDisableTimeoutSeconds,
      double recoveryHoldSeconds) {
    requirePositiveFinite(warnTimeoutSeconds, "warnTimeoutSeconds");
    requirePositiveFinite(degradedTimeoutSeconds, "degradedTimeoutSeconds");
    requirePositiveFinite(safeDisableTimeoutSeconds, "safeDisableTimeoutSeconds");
    if (warnTimeoutSeconds >= degradedTimeoutSeconds
        || degradedTimeoutSeconds >= safeDisableTimeoutSeconds) {
      throw new IllegalArgumentException("Timeouts must be strictly increasing.");
    }
    if (!Double.isFinite(recoveryHoldSeconds) || recoveryHoldSeconds < 0.0) {
      throw new IllegalArgumentException("recoveryHoldSeconds must be non-negative and finite.");
    }
    this.warnTimeoutSeconds = warnTimeoutSeconds;
    this.degradedTimeoutSeconds = degradedTimeoutSeconds;
    this.safeDisableTimeoutSeconds = safeDisableTimeoutSeconds;
    this.recoveryHoldSeconds = recoveryHoldSeconds;
  }

  private static void requirePositiveFinite(double value, String name) {
    if (!Double.isFinite(value) || value <= 0.0) {
      throw new IllegalArgumentException(name + " must be positive and finite.");
    }
  }

  /**
   * Advances the watchdog by one loop.
   *
   * @param nowSeconds current time; may repeat but must not go backwards
   * @param heartbeatSeconds timestamp of the newest heartbeat; pass the same value again if no new
   *     one has arrived
   * @return the level after this update
   */
  public Level update(double nowSeconds, double heartbeatSeconds) {
    // Comparisons with NaN are false, so the unset sentinels accept any finite first value.
    if (!Double.isFinite(nowSeconds) || nowSeconds < lastUpdateSeconds) {
      reject();
      return level;
    }
    lastUpdateSeconds = nowSeconds;
    if (Double.isNaN(firstUpdateSeconds)) {
      firstUpdateSeconds = nowSeconds;
    }

    if (!Double.isFinite(heartbeatSeconds)
        || heartbeatSeconds > nowSeconds
        || heartbeatSeconds < lastHeartbeatSeconds) {
      reject();
      freshSinceSeconds = Double.NaN;
    } else {
      lastUpdateAccepted = true;
      // A long gap between heartbeats breaks continuity, even if no update observed it.
      if (heartbeatSeconds - lastHeartbeatSeconds >= warnTimeoutSeconds) {
        freshSinceSeconds = Double.NaN;
      }
      lastHeartbeatSeconds = heartbeatSeconds;
    }

    double stalenessSeconds =
        nowSeconds
            - (Double.isNaN(lastHeartbeatSeconds) ? firstUpdateSeconds : lastHeartbeatSeconds);
    Level staleLevel = levelFor(stalenessSeconds);
    if (staleLevel.ordinal() > level.ordinal()) {
      level = staleLevel;
    }

    if (level == Level.HEALTHY || staleLevel != Level.HEALTHY || !lastUpdateAccepted) {
      freshSinceSeconds = Double.NaN;
    } else {
      if (Double.isNaN(freshSinceSeconds)) {
        freshSinceSeconds = nowSeconds;
      }
      if (nowSeconds - freshSinceSeconds >= recoveryHoldSeconds) {
        level = LEVELS[level.ordinal() - 1];
        freshSinceSeconds = nowSeconds;
      }
    }
    return level;
  }

  private void reject() {
    lastUpdateAccepted = false;
    rejectedUpdateCount++;
  }

  private Level levelFor(double stalenessSeconds) {
    if (stalenessSeconds >= safeDisableTimeoutSeconds) {
      return Level.SAFE_DISABLE;
    }
    if (stalenessSeconds >= degradedTimeoutSeconds) {
      return Level.DEGRADED;
    }
    if (stalenessSeconds >= warnTimeoutSeconds) {
      return Level.WARN;
    }
    return Level.HEALTHY;
  }

  /** Returns the level from the most recent update. */
  public Level getLevel() {
    return level;
  }

  /** Returns false if the most recent update had a rejected time or heartbeat. */
  public boolean wasLastUpdateAccepted() {
    return lastUpdateAccepted;
  }

  /** Returns how many updates had a rejected time or heartbeat. */
  public long getRejectedUpdateCount() {
    return rejectedUpdateCount;
  }
}
