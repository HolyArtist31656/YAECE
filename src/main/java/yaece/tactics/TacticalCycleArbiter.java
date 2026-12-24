// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.wpilib.math.geometry.Translation2d;

/**
 * Stateful Schmitt-trigger cycle arbiter and rolling-target / clump-yield selector that prevents
 * single-tick oscillation between gathering, shuttling, and scoring while maximizing expected
 * game-piece collection rate (pieces/second).
 */
public final class TacticalCycleArbiter {
  private final TacticalCycleConfig cycleConfig;
  private final ShuttleStrategyConfig shuttleConfig;
  private final TargetLockConfig targetLockConfig;
  private final ClumpSelectionConfig clumpConfig;

  private EncounterIntent activeCycleIntent = EncounterIntent.GATHER;
  private Translation2d lockedTarget = null;
  private double lockExpireSec = -10.0;
  private Translation2d blacklistedCenter = null;
  private double blacklistUntilSec = -10.0;
  private List<Translation2d> prevSamplePositions = List.of();
  private double prevSampleTimeSec = -1.0;

  public TacticalCycleArbiter() {
    this(
        TacticalCycleConfig.defaults(),
        ShuttleStrategyConfig.defaults(),
        TargetLockConfig.defaults(),
        ClumpSelectionConfig.defaults());
  }

  public TacticalCycleArbiter(
      TacticalCycleConfig cycleConfig,
      ShuttleStrategyConfig shuttleConfig,
      TargetLockConfig targetLockConfig) {
    this(cycleConfig, shuttleConfig, targetLockConfig, ClumpSelectionConfig.defaults());
  }

  public TacticalCycleArbiter(
      TacticalCycleConfig cycleConfig,
      ShuttleStrategyConfig shuttleConfig,
      TargetLockConfig targetLockConfig,
      ClumpSelectionConfig clumpConfig) {
    this.cycleConfig = Objects.requireNonNull(cycleConfig, "cycleConfig must not be null");
    this.shuttleConfig = Objects.requireNonNull(shuttleConfig, "shuttleConfig must not be null");
    this.targetLockConfig =
        Objects.requireNonNull(targetLockConfig, "targetLockConfig must not be null");
    this.clumpConfig = Objects.requireNonNull(clumpConfig, "clumpConfig must not be null");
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
   * Selects or continuously tracks a rolling floor game piece using simple distance + forward-sweep
   * continuity (retained for backward compatibility).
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

  /**
   * Selects the highest expected-yield-per-second (pieces/s) game piece or clump by estimating
   * frame-to-frame rolling velocity, projecting forward under carpet rolling friction, capping
   * clump density by remaining hopper capacity, and discounting targets contested by other robots.
   *
   * <p>{@code minAllowedX} and {@code maxAllowedX} are center-origin X limits: the Blue half is
   * {@code [0, L/2]} and the Red half is {@code [-L/2, 0]}.
   */
  public Optional<Translation2d> selectOptimalClumpTarget(
      Translation2d egoPos,
      double vxMps,
      double vyMps,
      List<Translation2d> candidates,
      List<Translation2d> otherRobots,
      int remainingCapacity,
      double nowSec,
      double fieldLengthMeters,
      double fieldWidthMeters,
      double minAllowedX,
      double maxAllowedX) {
    Objects.requireNonNull(egoPos, "egoPos must not be null");
    if (candidates == null || candidates.isEmpty()) {
      lockedTarget = null;
      return Optional.empty();
    }

    double sampleDt = (prevSampleTimeSec >= 0.0) ? (nowSec - prevSampleTimeSec) : 0.0;
    boolean validDt = sampleDt > 1e-4 && sampleDt <= 0.25 && !prevSamplePositions.isEmpty();
    List<Translation2d> predicted = new ArrayList<>(candidates.size());

    for (Translation2d pt : candidates) {
      if (pt == null
          || pt.getX() < minAllowedX
          || pt.getX() > maxAllowedX
          || isInTightCorner(pt, fieldLengthMeters, fieldWidthMeters)) {
        continue;
      }
      if (blacklistedCenter != null
          && nowSec < blacklistUntilSec
          && pt.getDistance(blacklistedCenter) <= 0.90) {
        continue;
      }
      double bvx = 0.0;
      double bvy = 0.0;
      if (validDt) {
        Translation2d closestPrev = null;
        double bestPrevDist = clumpConfig.frameMatchRadiusMeters();
        for (Translation2d prevPt : prevSamplePositions) {
          double d = pt.getDistance(prevPt);
          if (d < bestPrevDist) {
            bestPrevDist = d;
            closestPrev = prevPt;
          }
        }
        if (closestPrev != null) {
          bvx = (pt.getX() - closestPrev.getX()) / sampleDt;
          bvy = (pt.getY() - closestPrev.getY()) / sampleDt;
          double spd = Math.hypot(bvx, bvy);
          if (spd > clumpConfig.maxEstimatedPieceSpeedMps()) {
            double scale = clumpConfig.maxEstimatedPieceSpeedMps() / spd;
            bvx *= scale;
            bvy *= scale;
          }
        }
      }

      double bSpeed = Math.hypot(bvx, bvy);
      double distNow = egoPos.getDistance(pt);
      double friction = Math.max(0.05, clumpConfig.rollingFrictionMps2());
      double tLead =
          bSpeed > 0.08
              ? Math.min(
                  clumpConfig.maxLeadTimeSec(),
                  Math.min(distNow / clumpConfig.nominalGatherSpeedMps(), bSpeed / friction))
              : 0.0;
      double decelFactor = bSpeed > 1e-4 ? (0.5 * friction * tLead * tLead / bSpeed) : 0.0;

      double wallLimitX = fieldLengthMeters / 2.0 - 0.20;
      double wallLimitY = fieldWidthMeters / 2.0 - 0.20;
      double minXBound = Math.max(-wallLimitX, minAllowedX);
      double maxXBound = Math.min(wallLimitX, maxAllowedX);
      double rawPredX = pt.getX() + bvx * tLead - bvx * decelFactor;
      double rawPredY = pt.getY() + bvy * tLead - bvy * decelFactor;
      double predX = Math.max(minXBound, Math.min(maxXBound, rawPredX));
      double predY = Math.max(-wallLimitY, Math.min(wallLimitY, rawPredY));
      predicted.add(new Translation2d(predX, predY));
    }

    prevSamplePositions = List.copyOf(candidates);
    prevSampleTimeSec = nowSec;
    if (predicted.isEmpty()) {
      lockedTarget = null;
      return Optional.empty();
    }

    Translation2d trackedLock = null;
    if (lockedTarget != null) {
      if (nowSec >= lockExpireSec) {
        blacklistedCenter = lockedTarget;
        blacklistUntilSec = nowSec + targetLockConfig.blacklistDurationSec();
        lockedTarget = null;
      } else {
        double bestTrackDist = targetLockConfig.trackingRadiusMeters();
        for (Translation2d p : predicted) {
          double d = p.getDistance(lockedTarget);
          if (d <= bestTrackDist) {
            bestTrackDist = d;
            trackedLock = p;
          }
        }
      }
    }

    int remCap = Math.max(1, remainingCapacity);
    double egoSpeed = Math.hypot(vxMps, vyMps);
    double dirX = egoSpeed > 0.25 ? vxMps / egoSpeed : 0.0;
    double dirY = egoSpeed > 0.25 ? vyMps / egoSpeed : 0.0;
    List<Translation2d> others = otherRobots == null ? List.of() : otherRobots;

    Translation2d bestTarget = null;
    double bestUtility = -1.0;
    double clumpR = clumpConfig.clumpRadiusMeters();

    for (int i = 0; i < predicted.size(); i++) {
      Translation2d pi = predicted.get(i);
      double rawYield = 1.0;
      for (int j = 0; j < predicted.size(); j++) {
        if (i == j) {
          continue;
        }
        double dIJ = pi.getDistance(predicted.get(j));
        if (dIJ < clumpR) {
          rawYield += (1.0 - dIJ / clumpR);
        }
      }
      double effYield = Math.min(rawYield, (double) remCap);
      double egoDist = egoPos.getDistance(pi);

      double availProb = 1.0;
      for (Translation2d other : others) {
        if (other == null) {
          continue;
        }
        double otherDist = other.getDistance(pi);
        if (otherDist < clumpConfig.contestedRobotRadiusMeters()
            && otherDist + clumpConfig.contestedLeadMarginMeters() < egoDist) {
          availProb = clumpConfig.contestedAvailabilityFactor();
          break;
        }
      }

      double turnTime = 0.0;
      if (egoSpeed > 0.25 && egoDist > 0.20) {
        double dot =
            ((pi.getX() - egoPos.getX()) * dirX + (pi.getY() - egoPos.getY()) * dirY) / egoDist;
        turnTime = 0.5 * (1.0 - dot) * clumpConfig.turnPenaltySec();
      }

      double tHat =
          (egoDist / clumpConfig.nominalGatherSpeedMps())
              + turnTime
              + (clumpConfig.sweepTimePerPieceSec() * effYield)
              + clumpConfig.approachOverheadSec();
      double utility = (availProb * effYield) / tHat;
      if (trackedLock != null && pi.getDistance(trackedLock) <= 0.35) {
        utility *= clumpConfig.lockHysteresisMultiplier();
      }
      if (utility > bestUtility) {
        bestUtility = utility;
        bestTarget = pi;
      }
    }

    if (bestTarget != null) {
      if (lockedTarget == null
          || bestTarget.getDistance(lockedTarget) > targetLockConfig.trackingRadiusMeters()) {
        lockExpireSec = nowSec + targetLockConfig.lockTimeoutSec();
      }
      lockedTarget = bestTarget;
      return Optional.of(bestTarget);
    }
    lockedTarget = null;
    return Optional.empty();
  }

  /**
   * Offsets a wall-hugging target inward by {@link
   * ClumpSelectionConfig#wallApproachClearanceMeters()} so the robot center stays clear of
   * perimeter walls while an extended front roller sweeps the wall clean.
   */
  public Translation2d offsetWallHuggingTarget(
      Translation2d target, double fieldLengthMeters, double fieldWidthMeters) {
    Objects.requireNonNull(target, "target must not be null");
    double pad = clumpConfig.wallApproachClearanceMeters();
    double maxX = fieldLengthMeters / 2.0 - pad;
    double maxY = fieldWidthMeters / 2.0 - pad;
    double ax = Math.max(-maxX, Math.min(maxX, target.getX()));
    double ay = Math.max(-maxY, Math.min(maxY, target.getY()));
    return new Translation2d(ax, ay);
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
    boolean nearX = Math.abs(pt.getX()) > fieldLen / 2.0 - c;
    boolean nearY = Math.abs(pt.getY()) > fieldWid / 2.0 - c;
    return nearX && nearY;
  }

  public void clearTargetLock() {
    lockedTarget = null;
  }

  public Optional<Translation2d> getLockedTarget() {
    return Optional.ofNullable(lockedTarget);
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
    prevSamplePositions = List.of();
    prevSampleTimeSec = -1.0;
  }
}
