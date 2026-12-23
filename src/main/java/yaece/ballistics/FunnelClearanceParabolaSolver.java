// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.ballistics;

import java.util.Optional;

/**
 * Closed-form vacuum ballistic solver modeled on FRC 5000's {@code
 * calculateShotFromFunnelClearance} pattern.
 *
 * <p>Solves the exact parabola passing through the muzzle {@code (0, z_0)}, a front-lip clearance
 * point {@code (d - r_lip, z_lip)}, and the target center {@code (d, z_target)} in O(1) time with
 * zero iterative root-finding.
 */
public final class FunnelClearanceParabolaSolver {

  /** Standard gravitational acceleration in m/s^2. */
  public static final double DEFAULT_GRAVITY_MPS2 = 9.80665;

  private static final double MIN_CURVATURE_INV_METERS = 1e-9;

  private FunnelClearanceParabolaSolver() {}

  /**
   * Closed-form parabolic shot solution satisfying both front-rim clearance and target entry.
   *
   * @param launchSpeedMps Required projectile launch speed in m/s.
   * @param launchAngleRad Required projectile elevation angle above horizontal in radians.
   * @param horizontalVelocityMps Constant horizontal velocity component in m/s.
   * @param verticalVelocityMps Initial vertical velocity component in m/s.
   * @param timeOfFlightSec Horizontal time of flight from muzzle to target center in seconds.
   * @param entryAngleRad Trajectory angle at the target center in radians (negative =
   *     descending; positive = still rising).
   * @param apexHeightMeters Peak trajectory height in meters.
   */
  public record FunnelClearanceSolution(
      double launchSpeedMps,
      double launchAngleRad,
      double horizontalVelocityMps,
      double verticalVelocityMps,
      double timeOfFlightSec,
      double entryAngleRad,
      double apexHeightMeters) {

    /** Compact constructor validating solution finiteness and physical bounds. */
    public FunnelClearanceSolution {
      if (!Double.isFinite(launchSpeedMps) || launchSpeedMps <= 0.0) {
        throw new IllegalArgumentException("launchSpeedMps must be finite and > 0");
      }
      if (!Double.isFinite(launchAngleRad)) {
        throw new IllegalArgumentException("launchAngleRad must be finite");
      }
      if (!Double.isFinite(horizontalVelocityMps) || horizontalVelocityMps <= 0.0) {
        throw new IllegalArgumentException("horizontalVelocityMps must be finite and > 0");
      }
      if (!Double.isFinite(verticalVelocityMps)) {
        throw new IllegalArgumentException("verticalVelocityMps must be finite");
      }
      if (!Double.isFinite(timeOfFlightSec) || timeOfFlightSec <= 0.0) {
        throw new IllegalArgumentException("timeOfFlightSec must be finite and > 0");
      }
      if (!Double.isFinite(entryAngleRad)) {
        throw new IllegalArgumentException("entryAngleRad must be finite");
      }
      if (!Double.isFinite(apexHeightMeters)) {
        throw new IllegalArgumentException("apexHeightMeters must be finite");
      }
    }
  }

  /**
   * Solves the closed-form funnel-clearance parabola using standard gravity ({@value
   * #DEFAULT_GRAVITY_MPS2} m/s^2).
   *
   * @param horizontalDistanceMeters Horizontal distance from muzzle to target center in meters.
   * @param muzzleHeightMeters Release height above carpet in meters.
   * @param targetHeightMeters Target center height above carpet in meters.
   * @param funnelFrontRadiusMeters Horizontal offset from target center back toward muzzle to the
   *     front funnel lip in meters.
   * @param funnelClearanceHeightMeters Required projectile height at the front funnel lip in
   *     meters.
   * @return Exact {@link FunnelClearanceSolution}, or {@link Optional#empty()} if geometry is
   *     degenerate or the clearance point is not strictly above the muzzle-to-target chord.
   */
  public static Optional<FunnelClearanceSolution> calculateShotFromFunnelClearance(
      double horizontalDistanceMeters,
      double muzzleHeightMeters,
      double targetHeightMeters,
      double funnelFrontRadiusMeters,
      double funnelClearanceHeightMeters) {
    return calculateShotFromFunnelClearance(
        horizontalDistanceMeters,
        muzzleHeightMeters,
        targetHeightMeters,
        funnelFrontRadiusMeters,
        funnelClearanceHeightMeters,
        DEFAULT_GRAVITY_MPS2);
  }

  /**
   * Solves the closed-form funnel-clearance parabola for an explicit gravitational acceleration.
   *
   * @param horizontalDistanceMeters Horizontal distance from muzzle to target center in meters.
   * @param muzzleHeightMeters Release height above carpet in meters.
   * @param targetHeightMeters Target center height above carpet in meters.
   * @param funnelFrontRadiusMeters Horizontal offset from target center back toward muzzle to the
   *     front funnel lip in meters.
   * @param funnelClearanceHeightMeters Required projectile height at the front funnel lip in
   *     meters.
   * @param gravityMps2 Positive downward gravitational acceleration in m/s^2.
   * @return Exact {@link FunnelClearanceSolution}, or {@link Optional#empty()} if no downward
   *     parabola passes through both points.
   */
  public static Optional<FunnelClearanceSolution> calculateShotFromFunnelClearance(
      double horizontalDistanceMeters,
      double muzzleHeightMeters,
      double targetHeightMeters,
      double funnelFrontRadiusMeters,
      double funnelClearanceHeightMeters,
      double gravityMps2) {
    if (!Double.isFinite(horizontalDistanceMeters)
        || !Double.isFinite(muzzleHeightMeters)
        || !Double.isFinite(targetHeightMeters)
        || !Double.isFinite(funnelFrontRadiusMeters)
        || !Double.isFinite(funnelClearanceHeightMeters)
        || !Double.isFinite(gravityMps2)
        || gravityMps2 <= 0.0
        || horizontalDistanceMeters <= 0.0
        || funnelFrontRadiusMeters <= 0.0
        || funnelFrontRadiusMeters >= horizontalDistanceMeters) {
      return Optional.empty();
    }

    double x1 = horizontalDistanceMeters - funnelFrontRadiusMeters;
    double x2 = horizontalDistanceMeters;
    double dz1 = funnelClearanceHeightMeters - muzzleHeightMeters;
    double dz2 = targetHeightMeters - muzzleHeightMeters;

    // Parabola z(x) = z0 + a*x - b*x^2 passing through (x1, z_lip) and (x2, z_target):
    // b = (dz1 / x1 - dz2 / x2) / (x2 - x1)
    double b = ((dz1 / x1) - (dz2 / x2)) / (x2 - x1);
    if (!Double.isFinite(b) || b <= MIN_CURVATURE_INV_METERS) {
      return Optional.empty();
    }

    double tanTheta = (dz2 / x2) + b * x2;
    double launchAngleRad = Math.atan(tanTheta);
    double vx = Math.sqrt(gravityMps2 / (2.0 * b));
    double vz = vx * tanTheta;
    double launchSpeedMps = Math.hypot(vx, vz);
    double timeOfFlightSec = x2 / vx;
    double entrySlope = tanTheta - 2.0 * b * x2;
    double entryAngleRad = Math.atan(entrySlope);
    double apexHeightMeters =
        vz > 0.0
            ? muzzleHeightMeters + (vz * vz) / (2.0 * gravityMps2)
            : Math.max(muzzleHeightMeters, targetHeightMeters);

    return Optional.of(
        new FunnelClearanceSolution(
            launchSpeedMps,
            launchAngleRad,
            vx,
            vz,
            timeOfFlightSec,
            entryAngleRad,
            apexHeightMeters));
  }
}
