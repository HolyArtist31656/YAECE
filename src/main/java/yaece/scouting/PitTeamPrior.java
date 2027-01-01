// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import yaece.json.MinimalJson;

/**
 * One team of a {@code gears-scouting-2027} Schema v1 {@code scouting_priors.json} file, with the
 * values and units of that file.
 *
 * <p>Schema v1 and {@link OpponentProfile} use different units for three values. {@link
 * #toOpponentProfile(double)} converts them. Keys that only the pit tools need, such as {@code
 * rawReconciledHistory} and {@code cvConfidence}, are not read, so they can change freely.
 *
 * @param teamNumber FRC team number (&gt; 0)
 * @param priorBlendedEpa expected points per match, blended with the prior
 * @param rawReconciledMean mean points per match from scouting alone
 * @param maxDriveSpeedMps top drive speed in m/s (&gt; 0)
 * @param stoppedSecondsMean mean seconds per match without moving (&gt;= 0)
 * @param disconnectProbability chance to disconnect in a match, in {@code [0, 1]}
 * @param defenseSusceptibility how much defense hurts this robot, in {@code [0, 1]} (0.5 is normal)
 * @param defenseResistanceFactor resistance to defense, in {@code [0, 1]}
 * @param climbSuccessProb climb success probability, in {@code [0, 1]}
 * @param preferredSiteWeights share of its scoring at each site (&gt;= 0)
 * @param participating true when the robot is active for the match; false when pre-match DNS
 */
public record PitTeamPrior(
    int teamNumber,
    double priorBlendedEpa,
    double rawReconciledMean,
    double maxDriveSpeedMps,
    double stoppedSecondsMean,
    double disconnectProbability,
    double defenseSusceptibility,
    double defenseResistanceFactor,
    double climbSuccessProb,
    Map<String, Double> preferredSiteWeights,
    boolean participating) {

  /** Match length used for points per minute when the season is not known, in seconds. */
  public static final double DEFAULT_MATCH_DURATION_SECONDS = 150.0;

  /** Default participation state when {@code participating} is omitted in JSON. */
  public static final boolean DEFAULT_PARTICIPATING = true;

  private static final double MIN_SITE_MULTIPLIER = 0.2;

  /** Compact constructor validating every value. */
  public PitTeamPrior {
    if (teamNumber <= 0) {
      throw new IllegalArgumentException("teamNumber must be > 0");
    }
    requireAtLeast(priorBlendedEpa, Double.NEGATIVE_INFINITY, "priorBlendedEpa");
    requireAtLeast(rawReconciledMean, Double.NEGATIVE_INFINITY, "rawReconciledMean");
    requireAtLeast(maxDriveSpeedMps, Double.MIN_VALUE, "maxDriveSpeedMps");
    requireAtLeast(stoppedSecondsMean, 0.0, "stoppedSecondsMean");
    requireUnitInterval(disconnectProbability, "disconnectProbability");
    requireUnitInterval(defenseSusceptibility, "defenseSusceptibility");
    requireUnitInterval(defenseResistanceFactor, "defenseResistanceFactor");
    requireUnitInterval(climbSuccessProb, "climbSuccessProb");
    Objects.requireNonNull(preferredSiteWeights, "preferredSiteWeights must not be null");
    Map<String, Double> copy = new LinkedHashMap<>(preferredSiteWeights.size());
    for (Map.Entry<String, Double> entry : preferredSiteWeights.entrySet()) {
      String site =
          Objects.requireNonNull(entry.getKey(), "preferredSiteWeights key must not be null");
      Double weight =
          Objects.requireNonNull(
              entry.getValue(), "preferredSiteWeights." + site + " must not be null");
      requireAtLeast(weight, 0.0, "preferredSiteWeights." + site);
      copy.put(site, weight);
    }
    preferredSiteWeights = Collections.unmodifiableMap(copy);
  }

  /**
   * Backward-compatible 10-argument constructor defaulting {@code participating} to {@value
   * #DEFAULT_PARTICIPATING}.
   */
  public PitTeamPrior(
      int teamNumber,
      double priorBlendedEpa,
      double rawReconciledMean,
      double maxDriveSpeedMps,
      double stoppedSecondsMean,
      double disconnectProbability,
      double defenseSusceptibility,
      double defenseResistanceFactor,
      double climbSuccessProb,
      Map<String, Double> preferredSiteWeights) {
    this(
        teamNumber,
        priorBlendedEpa,
        rawReconciledMean,
        maxDriveSpeedMps,
        stoppedSecondsMean,
        disconnectProbability,
        defenseSusceptibility,
        defenseResistanceFactor,
        climbSuccessProb,
        preferredSiteWeights,
        DEFAULT_PARTICIPATING);
  }

  /**
   * Returns a copy of this prior with the updated {@code participating} flag.
   *
   * @param participating true for ACTIVE, false for DNS
   * @return updated immutable {@link PitTeamPrior}
   */
  public PitTeamPrior withParticipating(boolean participating) {
    if (this.participating == participating) {
      return this;
    }
    return new PitTeamPrior(
        teamNumber,
        priorBlendedEpa,
        rawReconciledMean,
        maxDriveSpeedMps,
        stoppedSecondsMean,
        disconnectProbability,
        defenseSusceptibility,
        defenseResistanceFactor,
        climbSuccessProb,
        preferredSiteWeights,
        participating);
  }

  /**
   * Parses a single {@link PitTeamPrior} JSON object. Missing {@code participating} defaults to
   * {@value #DEFAULT_PARTICIPATING}.
   *
   * @param json JSON object text for one team prior
   * @return parsed {@link PitTeamPrior}
   */
  public static PitTeamPrior fromJson(String json) {
    Objects.requireNonNull(json, "json must not be null");
    return fromJsonMap(MinimalJson.parseObject(json), "pitTeamPrior");
  }

  /**
   * Serializes this team prior as a Schema v1 compatible JSON object, including {@code
   * participating}.
   *
   * @return canonical JSON representation
   */
  public String toJson() {
    StringBuilder sb = new StringBuilder(256);
    sb.append('{');
    sb.append("\"teamNumber\":").append(teamNumber);
    sb.append(",\"priorBlendedEpa\":").append(formatDouble(priorBlendedEpa));
    sb.append(",\"rawReconciledMean\":").append(formatDouble(rawReconciledMean));
    sb.append(",\"maxDriveSpeedMps\":").append(formatDouble(maxDriveSpeedMps));
    sb.append(",\"stoppedSecondsMean\":").append(formatDouble(stoppedSecondsMean));
    sb.append(",\"disconnectProbability\":").append(formatDouble(disconnectProbability));
    sb.append(",\"defenseSusceptibility\":").append(formatDouble(defenseSusceptibility));
    sb.append(",\"defenseResistanceFactor\":").append(formatDouble(defenseResistanceFactor));
    sb.append(",\"climbSuccessProb\":").append(formatDouble(climbSuccessProb));
    sb.append(",\"preferredSiteWeights\":{");
    int idx = 0;
    for (Map.Entry<String, Double> e : preferredSiteWeights.entrySet()) {
      if (idx++ > 0) {
        sb.append(',');
      }
      sb.append('"')
          .append(escapeJson(e.getKey()))
          .append("\":")
          .append(formatDouble(e.getValue()));
    }
    sb.append("},\"participating\":").append(participating);
    sb.append('}');
    return sb.toString();
  }

  /**
   * Converts to the profile that the defense logic uses.
   *
   * <ul>
   *   <li>Points per match become points per minute. A negative rating becomes 0.
   *   <li>Susceptibility 0 to 1 becomes a multiplier of 0.5 to 1.5, so a normal 0.5 becomes 1.0.
   *   <li>Site shares are divided by their average, so a site with an average share becomes 1.0. The
   *       result is at least 0.2.
   * </ul>
   *
   * @param matchDurationSeconds match length in seconds (&gt; 0)
   * @return profile with role {@link RobotRolePrior#UNKNOWN} and default bumpers
   */
  public OpponentProfile toOpponentProfile(double matchDurationSeconds) {
    requireAtLeast(matchDurationSeconds, Double.MIN_VALUE, "matchDurationSeconds");
    double meanShare =
        preferredSiteWeights.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
    Map<String, Double> multipliers = new LinkedHashMap<>();
    if (meanShare > 0.0) {
      preferredSiteWeights.forEach(
          (site, share) -> multipliers.put(site, Math.max(MIN_SITE_MULTIPLIER, share / meanShare)));
    }
    return new OpponentProfile(
        teamNumber,
        RobotRolePrior.UNKNOWN,
        Math.max(0.0, priorBlendedEpa) * 60.0 / matchDurationSeconds,
        OpponentProfile.DEFAULT_SITE_THREAT_MULTIPLIER,
        maxDriveSpeedMps,
        0.5 + defenseSusceptibility,
        List.of(),
        OpponentProfile.DEFAULT_BUMPER_LENGTH_METERS,
        OpponentProfile.DEFAULT_BUMPER_WIDTH_METERS,
        multipliers);
  }

  /**
   * Returns {@code base} with this team's number, top speed, defense resistance and climb chance.
   * Schema v1 has no values for the other fields.
   *
   * @param base profile that supplies the other fields
   * @return updated profile
   */
  public RobotCapabilityProfile applyTo(RobotCapabilityProfile base) {
    Objects.requireNonNull(base, "base must not be null");
    return new RobotCapabilityProfile(
        teamNumber,
        base.maxGamePieceCapacity(),
        base.scoringRatePerSecond(),
        maxDriveSpeedMps,
        base.maxDriveAccelMps2(),
        base.intakeTimeSec(),
        base.indexingTimeSec(),
        base.alignTimeSec(),
        base.shootOnTheMoveCapable(),
        defenseResistanceFactor,
        base.climbTimeSec(),
        climbSuccessProb);
  }

  /** Reads the {@code teams} object of a Schema v1 file. Missing optional values get defaults. */
  static Map<Integer, PitTeamPrior> parseTeams(Map<String, Object> teams, String context) {
    Map<Integer, PitTeamPrior> out = new LinkedHashMap<>();
    for (Map.Entry<String, Object> team : teams.entrySet()) {
      String ctx = context + "." + team.getKey();
      Map<String, Object> entry = MinimalJson.asObject(team.getValue(), ctx);
      PitTeamPrior prior = fromJsonMap(entry, ctx);
      if (!team.getKey().equals(Integer.toString(prior.teamNumber()))) {
        throw new IllegalArgumentException(ctx + ".teamNumber is " + prior.teamNumber());
      }
      out.put(prior.teamNumber(), prior);
    }
    return out;
  }

  /** Parses one team prior object map. Missing optional values get Schema v1 defaults. */
  static PitTeamPrior fromJsonMap(Map<String, Object> entry, String ctx) {
    int number = MinimalJson.requireInt(entry, "teamNumber", ctx);
    double epa = MinimalJson.requireDouble(entry, "priorBlendedEpa", ctx);
    Map<String, Double> weights = new LinkedHashMap<>();
    Map<String, Object> rawWeights = MinimalJson.optionalObject(entry, "preferredSiteWeights", ctx);
    if (rawWeights != null) {
      rawWeights.forEach(
          (site, share) ->
              weights.put(
                  site, MinimalJson.asFiniteDouble(share, ctx + ".preferredSiteWeights." + site)));
    }
    boolean participating =
        MinimalJson.optionalBoolean(entry, "participating", DEFAULT_PARTICIPATING, ctx);
    return new PitTeamPrior(
        number,
        epa,
        MinimalJson.optionalDouble(entry, "rawReconciledMean", epa, ctx),
        MinimalJson.optionalDouble(
            entry, "maxDriveSpeedMps", OpponentProfile.DEFAULT_MAX_SPEED_MPS, ctx),
        MinimalJson.optionalDouble(entry, "stoppedSecondsMean", 0.0, ctx),
        MinimalJson.optionalDouble(entry, "disconnectProbability", 0.02, ctx),
        MinimalJson.optionalDouble(entry, "defenseSusceptibility", 0.5, ctx),
        MinimalJson.optionalDouble(entry, "defenseResistanceFactor", 0.8, ctx),
        MinimalJson.optionalDouble(entry, "climbSuccessProb", 0.5, ctx),
        weights,
        participating);
  }

  private static String formatDouble(double value) {
    return Double.toString(value);
  }

  private static String escapeJson(String s) {
    StringBuilder out = new StringBuilder(s.length() + 4);
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\b' -> out.append("\\b");
        case '\f' -> out.append("\\f");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> {
          if (c < 0x20) {
            out.append(String.format("\\u%04x", (int) c));
          } else {
            out.append(c);
          }
        }
      }
    }
    return out.toString();
  }

  private static void requireAtLeast(double val, double min, String name) {
    if (!Double.isFinite(val) || val < min) {
      throw new IllegalArgumentException(name + " is out of range: " + val);
    }
  }

  private static void requireUnitInterval(double val, String name) {
    if (!Double.isFinite(val) || val < 0.0 || val > 1.0) {
      throw new IllegalArgumentException(name + " must be in [0, 1], got " + val);
    }
  }
}
