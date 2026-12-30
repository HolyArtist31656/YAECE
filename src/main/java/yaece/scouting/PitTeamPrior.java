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
    Map<String, Double> preferredSiteWeights) {

  /** Match length used for points per minute when the season is not known, in seconds. */
  public static final double DEFAULT_MATCH_DURATION_SECONDS = 150.0;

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
    preferredSiteWeights =
        Collections.unmodifiableMap(
            new LinkedHashMap<>(Objects.requireNonNull(preferredSiteWeights)));
    preferredSiteWeights.forEach(
        (site, weight) -> requireAtLeast(weight, 0.0, "preferredSiteWeights." + site));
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
      int number = MinimalJson.requireInt(entry, "teamNumber", ctx);
      if (!team.getKey().equals(Integer.toString(number))) {
        throw new IllegalArgumentException(ctx + ".teamNumber is " + number);
      }
      double epa = MinimalJson.requireDouble(entry, "priorBlendedEpa", ctx);
      Map<String, Double> weights = new LinkedHashMap<>();
      Map<String, Object> rawWeights =
          MinimalJson.optionalObject(entry, "preferredSiteWeights", ctx);
      if (rawWeights != null) {
        rawWeights.forEach(
            (site, share) ->
                weights.put(
                    site,
                    MinimalJson.asFiniteDouble(share, ctx + ".preferredSiteWeights." + site)));
      }
      out.put(
          number,
          new PitTeamPrior(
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
              weights));
    }
    return out;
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
