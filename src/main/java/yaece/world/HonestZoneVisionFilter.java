// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Zero-omniscience two-tier game-piece observation filter and decaying Neutral Zone belief prior.
 *
 * <p>Enforces real-robot perception honesty across simulation and hardware replay:
 *
 * <ul>
 *   <li><b>Tier 1 (360-deg Onboard Ring):</b> accepts pieces within {@code onboardRangeMeters} that
 *       are not line-of-sight occluded by the central Hub circle, nearest-first up to {@code
 *       maxOnboardDetections}.
 *   <li><b>Tier 2 (Driver Station Alliance Camera):</b> accepts remaining pieces inside the own
 *       Alliance Zone ({@code x >= allianceZoneMinXMeters}), capped at {@code
 *       maxDriverStationDetections}.
 *   <li><b>Opposing Zone Exclusion:</b> strips all pieces in the opposing Alliance Zone ({@code x
 *       <= opposingZoneMaxXMeters}).
 *   <li><b>Decaying Neutral Belief Prior:</b> maintains North/South Neutral Zone inventory beliefs
 *       updated strictly by self-scored piece reports and actual onboard Neutral camera sweeps,
 *       never ground truth.
 * </ul>
 *
 * <p>Coordinates have their origin at the field center with {@code +X} toward the Blue alliance
 * wall. North is the {@code y <= fieldCenterYMeters} half, which is on the left when looking from
 * the Blue wall toward the Red wall.
 */
public final class HonestZoneVisionFilter {

  /**
   * Configuration parameters for the two-tier honest vision filter and Neutral belief prior.
   *
   * @param onboardRangeMeters Maximum 360-deg onboard detection range in meters.
   * @param maxOnboardDetections Maximum onboard detections returned per tick.
   * @param maxDriverStationDetections Maximum Driver Station Alliance-zone detections per tick.
   * @param allianceZoneMinXMeters Lower X boundary of own Alliance Zone in meters.
   * @param opposingZoneMaxXMeters Upper X boundary of opposing Alliance Zone in meters.
   * @param fieldCenterYMeters Field Y midpoint splitting Neutral North and South halves in meters.
   * @param hubCenterXMeters X center of own Hub occlusion cylinder in meters.
   * @param hubCenterYMeters Y center of own Hub occlusion cylinder in meters.
   * @param hubOcclusionRadiusMeters Radius of Hub line-of-sight occlusion cylinder in meters.
   * @param initialNeutralHalfBelief Initial belief count per Neutral half at match start.
   * @param maxNeutralHalfBelief Maximum belief count per Neutral half.
   * @param neutralDecayPerSec Passive depletion decay rate per Neutral half in pieces/sec.
   * @param sweepBlendAlpha Exponential moving average weight for onboard Neutral sweeps in (0, 1].
   * @param sweepScaleFactor Multiplier converting visible Neutral pieces into half-zone estimate.
   */
  public record Config(
      double onboardRangeMeters,
      int maxOnboardDetections,
      int maxDriverStationDetections,
      double allianceZoneMinXMeters,
      double opposingZoneMaxXMeters,
      double fieldCenterYMeters,
      double hubCenterXMeters,
      double hubCenterYMeters,
      double hubOcclusionRadiusMeters,
      double initialNeutralHalfBelief,
      double maxNeutralHalfBelief,
      double neutralDecayPerSec,
      double sweepBlendAlpha,
      double sweepScaleFactor) {

    /** 2026 REBUILT Blue-alliance default configuration (6.0 m ring, 24 onboard, 12 DS). */
    public static final Config REBUILT_2026_BLUE =
        new Config(6.0, 24, 12, 3.02, -3.02, 0.0, 3.645, 0.0, 0.75, 180.0, 200.0, 1.1, 0.15, 4.0);

    /** Compact constructor validating finite positive bounds. */
    public Config {
      if (!Double.isFinite(onboardRangeMeters) || onboardRangeMeters <= 0.0) {
        throw new IllegalArgumentException("onboardRangeMeters must be finite and > 0");
      }
      if (maxOnboardDetections < 0 || maxDriverStationDetections < 0) {
        throw new IllegalArgumentException("detection caps must be >= 0");
      }
      if (!Double.isFinite(allianceZoneMinXMeters)
          || !Double.isFinite(opposingZoneMaxXMeters)
          || allianceZoneMinXMeters <= opposingZoneMaxXMeters) {
        throw new IllegalArgumentException(
            "allianceZoneMinXMeters must be finite and > opposingZoneMaxXMeters");
      }
      if (!Double.isFinite(hubOcclusionRadiusMeters) || hubOcclusionRadiusMeters < 0.0) {
        throw new IllegalArgumentException("hubOcclusionRadiusMeters must be finite and >= 0");
      }
      if (!Double.isFinite(initialNeutralHalfBelief)
          || initialNeutralHalfBelief < 0.0
          || !Double.isFinite(maxNeutralHalfBelief)
          || maxNeutralHalfBelief < initialNeutralHalfBelief) {
        throw new IllegalArgumentException("invalid neutral belief bounds");
      }
      if (!Double.isFinite(neutralDecayPerSec) || neutralDecayPerSec < 0.0) {
        throw new IllegalArgumentException("neutralDecayPerSec must be finite and >= 0");
      }
      if (!Double.isFinite(sweepBlendAlpha) || sweepBlendAlpha <= 0.0 || sweepBlendAlpha > 1.0) {
        throw new IllegalArgumentException("sweepBlendAlpha must be in (0, 1]");
      }
      if (!Double.isFinite(sweepScaleFactor) || sweepScaleFactor <= 0.0) {
        throw new IllegalArgumentException("sweepScaleFactor must be finite and > 0");
      }
    }
  }

  /**
   * Game-agnostic candidate piece observation in center-origin field coordinates.
   *
   * @param id Stable piece identifier (negative values reserved for synthetic belief priors).
   * @param xMeters Field X coordinate in meters.
   * @param yMeters Field Y coordinate in meters.
   * @param zMeters Field Z coordinate in meters.
   * @param confidence Detection confidence in {@code [0.0, 1.0]}.
   */
  public record CandidatePiece(
      int id, double xMeters, double yMeters, double zMeters, double confidence) {}

  /**
   * Filtered two-tier detections and updated Neutral Zone North/South belief state.
   *
   * @param onboardDetections Unoccluded 360-deg onboard ring detections.
   * @param driverStationDetections Additional Alliance-side Driver Station detections.
   * @param syntheticNeutralPriors Low-confidence synthetic Neutral scout priors when belief is
   *     nonzero.
   * @param beliefNeutralNorth Updated Neutral North half belief count.
   * @param beliefNeutralSouth Updated Neutral South half belief count.
   */
  public record FilterResult(
      List<CandidatePiece> onboardDetections,
      List<CandidatePiece> driverStationDetections,
      List<CandidatePiece> syntheticNeutralPriors,
      double beliefNeutralNorth,
      double beliefNeutralSouth) {

    /** Returns combined onboard, Driver Station, and synthetic prior pieces in tier order. */
    public List<CandidatePiece> allObservations() {
      List<CandidatePiece> combined =
          new ArrayList<>(
              onboardDetections.size()
                  + driverStationDetections.size()
                  + syntheticNeutralPriors.size());
      combined.addAll(onboardDetections);
      combined.addAll(driverStationDetections);
      combined.addAll(syntheticNeutralPriors);
      return List.copyOf(combined);
    }
  }

  private static final double PRIOR_EMIT_THRESHOLD = 6.0;
  private static final double PRIOR_CONFIDENCE = 0.25;

  private final Config config;
  private double beliefNeutralNorth;
  private double beliefNeutralSouth;
  private double lastTimestampSec = Double.NaN;

  /** Creates a filter with the default 2026 REBUILT Blue configuration. */
  public HonestZoneVisionFilter() {
    this(Config.REBUILT_2026_BLUE);
  }

  /**
   * Creates a filter with explicit configuration.
   *
   * @param config Filter and belief prior configuration.
   */
  public HonestZoneVisionFilter(Config config) {
    this.config = Objects.requireNonNull(config, "config");
    reset();
  }

  /** Resets Neutral Zone North/South belief priors and timestamp state. */
  public void reset() {
    this.beliefNeutralNorth = config.initialNeutralHalfBelief();
    this.beliefNeutralSouth = config.initialNeutralHalfBelief();
    this.lastTimestampSec = Double.NaN;
  }

  /**
   * Reports pieces scored by our own robot, replenishing Neutral North/South beliefs without
   * reading ground truth.
   *
   * @param count Number of self-scored pieces (non-positive values ignored).
   */
  public void reportSelfScoredPieces(int count) {
    if (count <= 0) {
      return;
    }
    beliefNeutralNorth = Math.min(config.maxNeutralHalfBelief(), beliefNeutralNorth + 0.5 * count);
    beliefNeutralSouth = Math.min(config.maxNeutralHalfBelief(), beliefNeutralSouth + 0.5 * count);
  }

  /** Returns current Neutral North belief estimate. */
  public double getBeliefNeutralNorth() {
    return beliefNeutralNorth;
  }

  /** Returns current Neutral South belief estimate. */
  public double getBeliefNeutralSouth() {
    return beliefNeutralSouth;
  }

  /**
   * Filters raw candidate pieces into honest onboard + Driver Station detections and updates the
   * decaying Neutral belief prior from actual onboard Neutral sweeps.
   *
   * @param timestampSec Monotonic match timestamp in seconds.
   * @param robotXMeters Current robot field X in meters.
   * @param robotYMeters Current robot field Y in meters.
   * @param candidates Raw candidate pieces.
   * @return Filtered {@link FilterResult}.
   */
  public FilterResult filter(
      double timestampSec,
      double robotXMeters,
      double robotYMeters,
      List<CandidatePiece> candidates) {
    Objects.requireNonNull(candidates, "candidates");
    if (Double.isFinite(timestampSec) && Double.isFinite(lastTimestampSec)) {
      double dt = Math.max(0.0, timestampSec - lastTimestampSec);
      beliefNeutralNorth = Math.max(0.0, beliefNeutralNorth - config.neutralDecayPerSec() * dt);
      beliefNeutralSouth = Math.max(0.0, beliefNeutralSouth - config.neutralDecayPerSec() * dt);
    }
    if (Double.isFinite(timestampSec)) {
      lastTimestampSec = timestampSec;
    }

    double rangeSq = config.onboardRangeMeters() * config.onboardRangeMeters();
    List<CandidatePiece> onboardPool = new ArrayList<>();
    List<CandidatePiece> alliancePool = new ArrayList<>();

    for (CandidatePiece p : candidates) {
      if (p == null
          || !Double.isFinite(p.xMeters())
          || !Double.isFinite(p.yMeters())
          || !Double.isFinite(p.zMeters())) {
        continue;
      }
      if (p.xMeters() <= config.opposingZoneMaxXMeters()) {
        continue;
      }
      double dx = p.xMeters() - robotXMeters;
      double dy = p.yMeters() - robotYMeters;
      double distSq = dx * dx + dy * dy;
      if (distSq <= rangeSq
          && !isOccludedByCircle(
              robotXMeters,
              robotYMeters,
              p.xMeters(),
              p.yMeters(),
              config.hubCenterXMeters(),
              config.hubCenterYMeters(),
              config.hubOcclusionRadiusMeters())) {
        onboardPool.add(p);
      } else if (p.xMeters() >= config.allianceZoneMinXMeters()) {
        alliancePool.add(p);
      }
    }

    Comparator<CandidatePiece> byDist =
        Comparator.comparingDouble(
            p -> {
              double dx = p.xMeters() - robotXMeters;
              double dy = p.yMeters() - robotYMeters;
              return dx * dx + dy * dy;
            });
    onboardPool.sort(byDist);
    alliancePool.sort(byDist);

    List<CandidatePiece> onboard =
        List.copyOf(
            onboardPool.subList(0, Math.min(config.maxOnboardDetections(), onboardPool.size())));

    Set<Integer> selectedIds = new HashSet<>(onboard.size() * 2);
    int seenNeutralNorth = 0;
    int seenNeutralSouth = 0;
    for (CandidatePiece p : onboard) {
      selectedIds.add(p.id());
      if (p.xMeters() < config.allianceZoneMinXMeters()
          && p.xMeters() > config.opposingZoneMaxXMeters()) {
        if (p.yMeters() <= config.fieldCenterYMeters()) {
          seenNeutralNorth++;
        } else {
          seenNeutralSouth++;
        }
      }
    }

    List<CandidatePiece> ds = new ArrayList<>();
    for (CandidatePiece p : alliancePool) {
      if (ds.size() >= config.maxDriverStationDetections()) {
        break;
      }
      if (!selectedIds.contains(p.id())) {
        ds.add(p);
      }
    }

    double alpha = config.sweepBlendAlpha();
    if (seenNeutralNorth > 0) {
      double est =
          Math.min(config.initialNeutralHalfBelief(), seenNeutralNorth * config.sweepScaleFactor());
      beliefNeutralNorth = (1.0 - alpha) * beliefNeutralNorth + alpha * est;
    }
    if (seenNeutralSouth > 0) {
      double est =
          Math.min(config.initialNeutralHalfBelief(), seenNeutralSouth * config.sweepScaleFactor());
      beliefNeutralSouth = (1.0 - alpha) * beliefNeutralSouth + alpha * est;
    }

    double neutralMidX = 0.5 * (config.allianceZoneMinXMeters() + config.opposingZoneMaxXMeters());
    List<CandidatePiece> priors = new ArrayList<>(2);
    if (seenNeutralNorth == 0 && beliefNeutralNorth >= PRIOR_EMIT_THRESHOLD) {
      priors.add(
          new CandidatePiece(
              -101, neutralMidX, config.fieldCenterYMeters() - 1.5, 0.075, PRIOR_CONFIDENCE));
    }
    if (seenNeutralSouth == 0 && beliefNeutralSouth >= PRIOR_EMIT_THRESHOLD) {
      priors.add(
          new CandidatePiece(
              -102, neutralMidX, config.fieldCenterYMeters() + 1.5, 0.075, PRIOR_CONFIDENCE));
    }

    return new FilterResult(
        onboard, List.copyOf(ds), List.copyOf(priors), beliefNeutralNorth, beliefNeutralSouth);
  }

  /**
   * Tests whether the 2D line segment from {@code (ax, ay)} to {@code (bx, by)} intersects a circle
   * centered at {@code (cx, cy)} with radius {@code radius}.
   */
  public static boolean isOccludedByCircle(
      double ax, double ay, double bx, double by, double cx, double cy, double radius) {
    if (radius <= 0.0) {
      return false;
    }
    double abx = bx - ax;
    double aby = by - ay;
    double abLenSq = abx * abx + aby * aby;
    if (abLenSq <= 1e-12) {
      return false;
    }
    double t = ((cx - ax) * abx + (cy - ay) * aby) / abLenSq;
    if (t <= 0.0 || t >= 1.0) {
      return false;
    }
    double px = ax + t * abx;
    double py = ay + t * aby;
    double dx = cx - px;
    double dy = cy - py;
    return (dx * dx + dy * dy) < (radius * radius);
  }
}
