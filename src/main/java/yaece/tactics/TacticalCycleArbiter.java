// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.wpilib.math.geometry.Translation2d;

/**
 * Stateful Schmitt-trigger cycle arbiter and rolling-target locker that prevents single-tick
 * oscillation between gathering, shuttling, and scoring while automatically pre-loading the hopper
 * ahead of inactive-to-active shift transitions.
 */
public final class TacticalCycleArbiter {
  private final TacticalCycleConfig cycleConfig;
  private final ShuttleStrategyConfig shuttleConfig;
  private final TargetLockConfig targetLockConfig;

  private EncounterIntent activeCycleIntent = EncounterIntent.GATHER;
  private Translation2d lockedTarget = null;
  private double lockExpireSec = -10.0;
  private Translation2d blacklistedCenter = null;
  private double blacklistUntilSec = -10.0;

  public TacticalCycleArbiter() {
    this(
        TacticalCycleConfig.defaults(),
        ShuttleStrategyConfig.defaults(),
        TargetLockConfig.defaults());
  }

  public TacticalCycleArbiter(
      TacticalCycleConfig cycleConfig,
      ShuttleStrategyConfig shuttleConfig,
      TargetLockConfig targetLockConfig) {
    this.cycleConfig = Objects.requireNonNull(cycleConfig, "cycleConfig must not be null");
    this.shuttleConfig = Objects.requireNonNull(shuttleConfig, "shuttleConfig must not be null");
    this.targetLockConfig =
        Objects.requireNonNull(targetLockConfig, "targetLockConfig must not be null");
  }

  /**
   * Evaluates the next decisive offensive cycle intent ({@link EncounterIntent#GATHER}, {@link
   * EncounterIntent#SCORE}, or {@link EncounterIntent#SHUTTLE}) using Schmitt-trigger hysteresis.
   */
  public EncounterIntent evaluateCycleIntent(
      boolean siteActive,
      double secondsRemainingInWindow,
      double matchTimeRemainingSec,
      int heldCount,
      int maxCapacity) {
    int cap = Math.max(1, maxCapacity);
    boolean lowWindow =
        secondsRemainingInWindow <= cycleConfig.lowWindowLeadSec()
            || matchTimeRemainingSec <= cycleConfig.lowWindowLeadSec();

    if (siteActive) {
      if (activeCycleIntent == EncounterIntent.SCORE) {
        if (heldCount <= cycleConfig.scoreExitMinHeld()) {
          activeCycleIntent = EncounterIntent.GATHER;
        }
      } else {
        int enterThreshold =
            lowWindow ? cycleConfig.lowWindowScoreCount(cap) : cycleConfig.scoreEnterCount(cap);
        if (heldCount >= enterThreshold) {
          activeCycleIntent = EncounterIntent.SCORE;
          clearTargetLock();
        } else {
          activeCycleIntent = EncounterIntent.GATHER;
        }
      }
      return activeCycleIntent;
    }

    // Site inactive: shuttle early/mid shift, then pre-load hopper in final inactivePreloadLeadSec
    boolean shuttleAllowed = shuttleConfig.isShuttlingAllowed(false, secondsRemainingInWindow);
    if (!shuttleAllowed) {
      activeCycleIntent = heldCount >= cap ? EncounterIntent.HOLD_STAGE : EncounterIntent.GATHER;
      return activeCycleIntent;
    }

    if (activeCycleIntent == EncounterIntent.SHUTTLE) {
      if (heldCount <= shuttleConfig.shuttleExitMaxHeld()) {
        activeCycleIntent = EncounterIntent.GATHER;
      }
    } else if (heldCount >= shuttleConfig.shuttleEnterCount(cap)) {
      activeCycleIntent = EncounterIntent.SHUTTLE;
      clearTargetLock();
    } else {
      activeCycleIntent = EncounterIntent.GATHER;
    }
    return activeCycleIntent;
  }

  /**
   * Selects or continuously tracks a rolling floor game piece with timeout blacklisting, corner
   * exclusion, and forward-heading sweep continuity.
   */
  public Optional<Translation2d> selectLockedTarget(
      Translation2d egoPos,
      double vxMps,
      double vyMps,
      List<Translation2d> candidates,
      double nowSec,
      double fieldLengthMeters,
      double fieldWidthMeters) {
    Objects.requireNonNull(egoPos, "egoPos must not be null");
    if (candidates == null || candidates.isEmpty()) {
      lockedTarget = null;
      return Optional.empty();
    }

    if (lockedTarget != null) {
      if (nowSec >= lockExpireSec) {
        blacklistedCenter = lockedTarget;
        blacklistUntilSec = nowSec + targetLockConfig.blacklistDurationSec();
        lockedTarget = null;
      } else {
        Translation2d tracked =
            findClosestWithin(
                lockedTarget,
                candidates,
                targetLockConfig.trackingRadiusMeters(),
                fieldLengthMeters,
                fieldWidthMeters);
        if (tracked != null) {
          lockedTarget = tracked;
          return Optional.of(tracked);
        }
        lockedTarget = null;
      }
    }

    double speed = Math.hypot(vxMps, vyMps);
    double dirX = speed > 0.25 ? vxMps / speed : 0.0;
    double dirY = speed > 0.25 ? vyMps / speed : 0.0;
    Translation2d best = null;
    double bestScore = Double.POSITIVE_INFINITY;

    for (Translation2d pt : candidates) {
      if (pt == null || isInTightCorner(pt, fieldLengthMeters, fieldWidthMeters)) {
        continue;
      }
      if (blacklistedCenter != null
          && nowSec < blacklistUntilSec
          && pt.getDistance(blacklistedCenter) <= 0.90) {
        continue;
      }
      double dx = pt.getX() - egoPos.getX();
      double dy = pt.getY() - egoPos.getY();
      double dist = Math.hypot(dx, dy);
      double headingPenalty = 0.0;
      if (speed > 0.25 && dist > 0.2) {
        double dot = (dx * dirX + dy * dirY) / dist;
        headingPenalty = (1.0 - dot) * targetLockConfig.forwardSweepWeight();
      }
      double score = dist + headingPenalty;
      if (score < bestScore) {
        bestScore = score;
        best = pt;
      }
    }

    lockedTarget = best;
    lockExpireSec = nowSec + targetLockConfig.lockTimeoutSec();
    return Optional.ofNullable(best);
  }

  private Translation2d findClosestWithin(
      Translation2d ref,
      List<Translation2d> candidates,
      double maxRadius,
      double fieldLen,
      double fieldWid) {
    Translation2d best = null;
    double bestDist = maxRadius;
    for (Translation2d pt : candidates) {
      if (pt == null || isInTightCorner(pt, fieldLen, fieldWid)) {
        continue;
      }
      double d = pt.getDistance(ref);
      if (d <= bestDist) {
        bestDist = d;
        best = pt;
      }
    }
    return best;
  }

  private boolean isInTightCorner(Translation2d pt, double fieldLen, double fieldWid) {
    double c = targetLockConfig.tightCornerExclusionMeters();
    if (c <= 0.0) {
      return false;
    }
    boolean nearX = pt.getX() < c || pt.getX() > fieldLen - c;
    boolean nearY = pt.getY() < c || pt.getY() > fieldWid - c;
    return nearX && nearY;
  }

  public void clearTargetLock() {
    lockedTarget = null;
  }

  public EncounterIntent getActiveCycleIntent() {
    return activeCycleIntent;
  }

  public void reset() {
    activeCycleIntent = EncounterIntent.GATHER;
    lockedTarget = null;
    lockExpireSec = -10.0;
    blacklistedCenter = null;
    blacklistUntilSec = -10.0;
  }
}
