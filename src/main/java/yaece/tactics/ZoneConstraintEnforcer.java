// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.Objects;
import org.wpilib.math.geometry.Translation2d;
import yaece.season.AllianceSide;

/**
 * Pure utility for enforcing match-rule spatial boundaries such as Autonomous midline separation
 * and Endgame opponent protected-zone limits.
 *
 * <p>X is measured from the field center and grows toward the Blue alliance wall, so Blue owns the
 * high-X side.
 */
public final class ZoneConstraintEnforcer {
  private ZoneConstraintEnforcer() {}

  /**
   * Clamps {@code pos} so the robot bumper stays strictly on {@code alliance}'s side of {@code
   * midlineXMeters} (0 at the field center) during Autonomous.
   */
  public static Translation2d clampToOwnHalfForAuto(
      Translation2d pos, AllianceSide alliance, double midlineXMeters, double robotRadiusMeters) {
    Objects.requireNonNull(pos, "pos must not be null");
    Objects.requireNonNull(alliance, "alliance must not be null");
    double pad = Math.max(0.0, robotRadiusMeters);
    double clampedX =
        alliance == AllianceSide.BLUE
            ? Math.max(midlineXMeters + pad, pos.getX())
            : Math.min(midlineXMeters - pad, pos.getX());
    return new Translation2d(clampedX, pos.getY());
  }

  /**
   * Clamps the robot's center outside the opponent's protected Endgame zone along the X axis (e.g.,
   * G420). A Blue robot stays at or above {@code blueMinXMeters}; a Red robot stays at or below
   * {@code redMaxXMeters}. An X that is not a number becomes the limit.
   *
   * <p>The bumpers reach past these limits by the robot's radius. If the limits are the edge of the
   * zone itself, use {@link #clampOutsideOpponentEndgameZone(Translation2d, AllianceSide, double,
   * double, double)}.
   */
  public static Translation2d clampOutsideOpponentEndgameZone(
      Translation2d pos, AllianceSide alliance, double blueMinXMeters, double redMaxXMeters) {
    Objects.requireNonNull(pos, "pos must not be null");
    Objects.requireNonNull(alliance, "alliance must not be null");
    return clampOutsideOpponentEndgameZone(pos, alliance, blueMinXMeters, redMaxXMeters, 0.0);
  }

  /**
   * Clamps {@code pos} so the robot bumper stays outside the opponent's protected Endgame zone along
   * the X axis. A Blue robot's bumper stays at or above {@code blueMinXMeters}; a Red robot's stays
   * at or below {@code redMaxXMeters}. An X that is not a number becomes the limit.
   */
  public static Translation2d clampOutsideOpponentEndgameZone(
      Translation2d pos,
      AllianceSide alliance,
      double blueMinXMeters,
      double redMaxXMeters,
      double robotRadiusMeters) {
    Objects.requireNonNull(pos, "pos must not be null");
    Objects.requireNonNull(alliance, "alliance must not be null");
    double pad = Math.max(0.0, robotRadiusMeters);
    double limit = alliance == AllianceSide.BLUE ? blueMinXMeters + pad : redMaxXMeters - pad;
    // Math.max and Math.min return NaN for NaN, which would send the robot anywhere.
    boolean outside = alliance == AllianceSide.BLUE ? pos.getX() > limit : pos.getX() < limit;
    return new Translation2d(outside ? pos.getX() : limit, pos.getY());
  }
}
