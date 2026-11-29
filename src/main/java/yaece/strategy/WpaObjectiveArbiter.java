// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

/**
 * Marginal Win-Probability Added (WPA) and Ranking Point (RP) objective arbitrator.
 *
 * <p>Computes calibrated logistic win probability from live score differential and remaining time,
 * shifting smoothly between protecting a comfortable lead (low variance), chasing RP thresholds
 * when match outcome is effectively locked, and accepting higher-variance comeback plays when
 * trailing late.
 */
public final class WpaObjectiveArbiter {

  /** Arbitrated strategic weights for downstream planners. */
  public record ObjectiveWeights(
      double winProbability,
      double rawPointWeight,
      double rpPointWeight,
      double varianceTolerance) {}

  private static final double MIN_SIGMA_POINTS = 4.0;
  private static final double BASE_POINTS_STD_PER_SQRT_SEC = 1.8;

  private WpaObjectiveArbiter() {}

  /**
   * Computes current win probability and smooth objective weights.
   *
   * @param scoreDiffPoints live alliance score minus opponent score
   * @param timeRemainingSec remaining match time in seconds (&gt;= 0)
   * @param rpUnmet true if a bonus Ranking Point threshold is still achievable and unmet
   * @return calibrated win probability and objective weights
   */
  public static ObjectiveWeights arbitrate(
      double scoreDiffPoints, double timeRemainingSec, boolean rpUnmet) {
    if (!Double.isFinite(scoreDiffPoints)
        || !Double.isFinite(timeRemainingSec)
        || timeRemainingSec < 0.0) {
      throw new IllegalArgumentException("Inputs must be finite with timeRemainingSec >= 0");
    }

    double sigma =
        Math.max(MIN_SIGMA_POINTS, BASE_POINTS_STD_PER_SQRT_SEC * Math.sqrt(timeRemainingSec));
    double z = scoreDiffPoints / sigma;
    double winProb = 1.0 / (1.0 + Math.exp(-1.7 * z));
    winProb = Math.max(1e-6, Math.min(1.0 - 1e-6, winProb));

    // Marginal WPA peaks near 50/50 and drops when match outcome is locked.
    double outcomeCertainty = Math.abs(2.0 * winProb - 1.0); // 0 at 50/50, 1 at locked
    double rpWeight = rpUnmet ? (4.0 + 16.0 * outcomeCertainty) : 0.0;
    double rawPointWeight = 1.0 + (1.0 - outcomeCertainty);

    // Risk posture: conservative when ahead, aggressive only when trailing.
    double varianceTolerance;
    if (scoreDiffPoints > 0.0) {
      varianceTolerance = Math.max(0.15, 0.50 - 0.35 * outcomeCertainty);
    } else if (scoreDiffPoints < 0.0) {
      varianceTolerance = Math.min(0.95, 0.55 + 0.40 * outcomeCertainty);
    } else {
      varianceTolerance = 0.50;
    }

    return new ObjectiveWeights(winProb, rawPointWeight, rpWeight, varianceTolerance);
  }
}
