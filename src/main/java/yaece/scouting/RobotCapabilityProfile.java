// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

/**
 * Immutable physical and cycle-time capability profile for our own robot, an alliance partner, or
 * an opposing robot.
 *
 * <p>Combines drivetrain kinematics, intake/indexing throughput, shoot-on-the-move capability,
 * defense resistance, and endgame climb reliability to compute end-to-end cycle times and
 * susceptibility-weighted defense value.
 *
 * @param teamNumber FRC team number (&gt; 0)
 * @param maxGamePieceCapacity hopper / carriage game-piece capacity (&gt;= 1)
 * @param scoringRatePerSecond burst scoring rate (game pieces per second, &gt; 0)
 * @param maxDriveSpeedMps attainable top drive speed in m/s (&gt; 0)
 * @param maxDriveAccelMps2 attainable drive acceleration in m/s^2 (&gt; 0)
 * @param intakeTimeSec average time to acquire one game piece in seconds (&gt;= 0)
 * @param indexingTimeSec internal transfer/indexing overhead per cycle in seconds (&gt;= 0)
 * @param alignTimeSec terminal scoring alignment time in seconds (&gt;= 0)
 * @param shootOnTheMoveCapable true if the robot can score accurately while translating
 * @param defenseResistanceFactor resistance to defensive disruption in {@code [0.0, 1.0]} (higher
 *     means harder to disrupt)
 * @param climbTimeSec expected endgame climb duration in seconds (&gt;= 0)
 * @param climbSuccessProb calibrated climb success probability in {@code [0.0, 1.0]}
 */
public record RobotCapabilityProfile(
    int teamNumber,
    int maxGamePieceCapacity,
    double scoringRatePerSecond,
    double maxDriveSpeedMps,
    double maxDriveAccelMps2,
    double intakeTimeSec,
    double indexingTimeSec,
    double alignTimeSec,
    boolean shootOnTheMoveCapable,
    double defenseResistanceFactor,
    double climbTimeSec,
    double climbSuccessProb) {

  private static final double MIN_CYCLE_TIME_SEC = 0.25;

  public RobotCapabilityProfile {
    if (teamNumber <= 0) {
      throw new IllegalArgumentException("teamNumber must be > 0");
    }
    if (maxGamePieceCapacity < 1) {
      throw new IllegalArgumentException("maxGamePieceCapacity must be >= 1");
    }
    requirePositiveFinite(scoringRatePerSecond, "scoringRatePerSecond");
    requirePositiveFinite(maxDriveSpeedMps, "maxDriveSpeedMps");
    requirePositiveFinite(maxDriveAccelMps2, "maxDriveAccelMps2");
    requireNonNegativeFinite(intakeTimeSec, "intakeTimeSec");
    requireNonNegativeFinite(indexingTimeSec, "indexingTimeSec");
    requireNonNegativeFinite(alignTimeSec, "alignTimeSec");
    requireUnitInterval(defenseResistanceFactor, "defenseResistanceFactor");
    requireNonNegativeFinite(climbTimeSec, "climbTimeSec");
    requireUnitInterval(climbSuccessProb, "climbSuccessProb");
  }

  /**
   * Estimates total round-trip cycle time combining trapezoidal transit, intake, indexing, burst
   * scoring ({@code k / BPS}), and alignment: {@code T_cycle = T_drive + k * T_intake + T_index +
   * (k / BPS) + T_align}, clamped at a strict positive floor.
   *
   * @param roundTripDistanceMeters total transit distance in meters (&gt;= 0)
   * @param piecesPerCycle game pieces carried in this cycle (clamped to {@code [1,
   *     maxGamePieceCapacity]})
   * @return estimated cycle duration in seconds (&gt;= 0.25 s)
   */
  public double estimateCycleTimeSeconds(double roundTripDistanceMeters, int piecesPerCycle) {
    requireNonNegativeFinite(roundTripDistanceMeters, "roundTripDistanceMeters");
    int k = Math.max(1, Math.min(maxGamePieceCapacity, piecesPerCycle));
    double tDrive =
        trapezoidalDriveTime(roundTripDistanceMeters, maxDriveSpeedMps, maxDriveAccelMps2);
    double effectiveAlign = shootOnTheMoveCapable ? 0.25 * alignTimeSec : alignTimeSec;
    double total =
        tDrive + k * intakeTimeSec + indexingTimeSec + (k / scoringRatePerSecond) + effectiveAlign;
    return Math.max(MIN_CYCLE_TIME_SEC, total);
  }

  /**
   * Computes expected points per second for a scoring option carrying {@code piecesPerCycle}.
   *
   * @param roundTripDistanceMeters round-trip distance in meters
   * @param piecesPerCycle pieces scored per cycle (clamped to hopper capacity)
   * @param pointsPerPiece points earned per scored piece
   * @return expected points per second
   */
  public double expectedPointsPerSecond(
      double roundTripDistanceMeters, int piecesPerCycle, double pointsPerPiece) {
    requireNonNegativeFinite(pointsPerPiece, "pointsPerPiece");
    int k = Math.max(1, Math.min(maxGamePieceCapacity, piecesPerCycle));
    double tCycle = estimateCycleTimeSeconds(roundTripDistanceMeters, k);
    return (k * pointsPerPiece) / tCycle;
  }

  /**
   * Computes defense susceptibility in {@code [0.05, 1.0]} given a defender's top speed. Fast,
   * shoot-on-the-move, high-resistance robots are less susceptible than slow, stationary scorers.
   *
   * @param defenderMaxSpeedMps defender's maximum drive speed in m/s (&gt; 0)
   * @return normalized susceptibility factor in {@code [0.05, 1.0]}
   */
  public double defenseSusceptibility(double defenderMaxSpeedMps) {
    requirePositiveFinite(defenderMaxSpeedMps, "defenderMaxSpeedMps");
    double speedRatio = Math.min(1.25, defenderMaxSpeedMps / maxDriveSpeedMps);
    double speedFactor = Math.max(0.25, Math.min(1.0, speedRatio));
    double sotmFactor = shootOnTheMoveCapable ? 0.60 : 1.0;
    double resistanceFactor = 1.0 - 0.70 * defenseResistanceFactor;
    return Math.max(0.05, Math.min(1.0, speedFactor * sotmFactor * resistanceFactor));
  }

  /**
   * Computes expected points denied per second when defending this opponent, returning {@code 0.0}
   * immediately when the robot is disabled or disconnected ({@code active == false}).
   *
   * @param expectedOpponentPps opponent's estimated active scoring rate in points/s
   * @param defenderMaxSpeedMps defender's top drive speed in m/s
   * @param active true if the opponent is active; false if disabled/disconnected
   * @return expected defense value in points/s
   */
  public double defenseValuePerSecond(
      double expectedOpponentPps, double defenderMaxSpeedMps, boolean active) {
    if (!active) {
      return 0.0;
    }
    requireNonNegativeFinite(expectedOpponentPps, "expectedOpponentPps");
    return expectedOpponentPps * defenseSusceptibility(defenderMaxSpeedMps);
  }

  private static double trapezoidalDriveTime(double dist, double vMax, double aMax) {
    if (dist <= 0.0) {
      return 0.0;
    }
    double dTri = (vMax * vMax) / aMax;
    if (dist <= dTri) {
      return 2.0 * Math.sqrt(dist / aMax);
    }
    return (dist / vMax) + (vMax / aMax);
  }

  private static void requirePositiveFinite(double val, String name) {
    if (!Double.isFinite(val) || val <= 0.0) {
      throw new IllegalArgumentException(name + " must be finite and > 0");
    }
  }

  private static void requireNonNegativeFinite(double val, String name) {
    if (!Double.isFinite(val) || val < 0.0) {
      throw new IllegalArgumentException(name + " must be finite and >= 0");
    }
  }

  private static void requireUnitInterval(double val, String name) {
    if (!Double.isFinite(val) || val < 0.0 || val > 1.0) {
      throw new IllegalArgumentException(name + " must be in [0, 1]");
    }
  }
}
