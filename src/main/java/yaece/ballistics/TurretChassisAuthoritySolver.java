// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.ballistics;

import java.util.Objects;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;

/**
 * High-precision Shoot-on-the-Move (SOTM) turret &amp; chassis angular authority solver addressing
 * three verified field failure modes:
 *
 * <ul>
 *   <li><b>Horizontal floor distance {@code d}:</b> uses 2D floor distance rather than 3D slant
 *       range (which under-leads by ~15% at 4 m).
 *   <li><b>Exact {@code rotateBy(-phi)} frame transform:</b> transforms field-frame robot velocity
 *       into the target-line frame using {@code -phi} so tangential velocity {@code v_perp} has the
 *       exact sign off-axis.
 *   <li><b>{@code 1/d^2} close-range amplification mitigation:</b> splits angular tracking
 *       authority with the swerve chassis via {@code omega_chassis = clamp(-share * v_perp /
 *       max(d, d_min), -omega_max, +omega_max)}, adds turret muzzle tangential velocity {@code omega_turret x
 *       r_muzzle}, and includes translational-acceleration feedforward.
 * </ul>
 */
public final class TurretChassisAuthoritySolver {

  /**
   * Computed SOTM turret/chassis aiming solution.
   *
   * @param horizontalDistanceMeters 2D horizontal floor distance from muzzle to target in meters.
   * @param radialVelocityMps Velocity component closing toward (+) or away from (-) the target in
   *     m/s.
   * @param tangentialVelocityMps Velocity component perpendicular to the target line (+left) in
   *     m/s.
   * @param fieldAimYawRad Required field-frame aim yaw in radians (velocity- and accel-lead
   *     compensated).
   * @param totalRequiredOmegaRadPerSec Total angular velocity required to track the target in
   *     rad/s.
   * @param chassisOmegaFeedforwardRadPerSec Clamped chassis angular velocity share in rad/s.
   * @param turretOmegaFeedforwardRadPerSec Residual turret angular velocity feedforward in rad/s.
   * @param virtualTargetMeters Velocity- and acceleration-compensated 2D virtual target point in
   *     meters.
   */
  public record AuthoritySolution(
      double horizontalDistanceMeters,
      double radialVelocityMps,
      double tangentialVelocityMps,
      double fieldAimYawRad,
      double totalRequiredOmegaRadPerSec,
      double chassisOmegaFeedforwardRadPerSec,
      double turretOmegaFeedforwardRadPerSec,
      Translation2d virtualTargetMeters) {}

  private final double minEffectiveDistanceMeters;
  private final double maxChassisOmegaRadPerSec;
  private final double chassisShareFraction;

  /**
   * Creates a turret-chassis authority solver.
   *
   * @param minEffectiveDistanceMeters Distance floor {@code d_min} in meters preventing {@code 1/d}
   *     blow-up at close range (typically {@code 1.25 m}).
   * @param maxChassisOmegaRadPerSec Symmetric clamp on chassis angular velocity feedforward in
   *     rad/s (typically {@code 2.0 rad/s}).
   * @param chassisShareFraction Fraction of required angular velocity assigned to the chassis in
   *     {@code [0.0, 1.0]} (for example {@code 0.5} for 50/50 turret/chassis sharing, {@code 1.0}
   *     for turretless swerve).
   */
  public TurretChassisAuthoritySolver(
      double minEffectiveDistanceMeters,
      double maxChassisOmegaRadPerSec,
      double chassisShareFraction) {
    if (minEffectiveDistanceMeters <= 0.0 || !Double.isFinite(minEffectiveDistanceMeters)) {
      throw new IllegalArgumentException("minEffectiveDistanceMeters must be positive.");
    }
    if (maxChassisOmegaRadPerSec < 0.0 || !Double.isFinite(maxChassisOmegaRadPerSec)) {
      throw new IllegalArgumentException("maxChassisOmegaRadPerSec must be non-negative.");
    }
    if (chassisShareFraction < 0.0 || chassisShareFraction > 1.0) {
      throw new IllegalArgumentException("chassisShareFraction must be in [0.0, 1.0].");
    }
    this.minEffectiveDistanceMeters = minEffectiveDistanceMeters;
    this.maxChassisOmegaRadPerSec = maxChassisOmegaRadPerSec;
    this.chassisShareFraction = chassisShareFraction;
  }

  /**
   * Solves velocity- and acceleration-compensated SOTM aim yaw and turret/chassis angular velocity
   * feedforward.
   *
   * @param robotPosMeters Field-frame robot center X/Y in meters.
   * @param robotVelMps Field-frame robot linear velocity in m/s.
   * @param robotAccelMps2 Field-frame robot linear acceleration in m/s^2 (pass zero if
   *     unavailable).
   * @param robotOmegaRadPerSec Current chassis yaw rate in rad/s.
   * @param muzzleOffsetFieldMeters Field-frame vector from robot center to turret muzzle in meters.
   * @param turretOmegaRadPerSec Current turret angular velocity relative to chassis in rad/s.
   * @param targetPosMeters Field-frame 2D target center in meters.
   * @param timeOfFlightSeconds Predicted horizontal time of flight in seconds.
   * @return Computed {@link AuthoritySolution}.
   */
  public AuthoritySolution solve(
      Translation2d robotPosMeters,
      Translation2d robotVelMps,
      Translation2d robotAccelMps2,
      double robotOmegaRadPerSec,
      Translation2d muzzleOffsetFieldMeters,
      double turretOmegaRadPerSec,
      Translation2d targetPosMeters,
      double timeOfFlightSeconds) {
    return solve(
        robotPosMeters,
        robotVelMps,
        robotAccelMps2,
        robotOmegaRadPerSec,
        new Translation2d(),
        muzzleOffsetFieldMeters,
        turretOmegaRadPerSec,
        targetPosMeters,
        timeOfFlightSeconds);
  }

  /**
   * Solves velocity- and acceleration-compensated SOTM aim yaw with separate robot-to-pivot and
   * pivot-to-muzzle offsets so off-center turret pivots do not inject phantom {@code omega_turret x
   * r_pivot} velocity.
   */
  public AuthoritySolution solve(
      Translation2d robotPosMeters,
      Translation2d robotVelMps,
      Translation2d robotAccelMps2,
      double robotOmegaRadPerSec,
      Translation2d turretPivotOffsetFieldMeters,
      Translation2d pivotToMuzzleOffsetFieldMeters,
      double turretOmegaRadPerSec,
      Translation2d targetPosMeters,
      double timeOfFlightSeconds) {
    Objects.requireNonNull(robotPosMeters, "robotPosMeters");
    Objects.requireNonNull(robotVelMps, "robotVelMps");
    Objects.requireNonNull(robotAccelMps2, "robotAccelMps2");
    Objects.requireNonNull(turretPivotOffsetFieldMeters, "turretPivotOffsetFieldMeters");
    Objects.requireNonNull(pivotToMuzzleOffsetFieldMeters, "pivotToMuzzleOffsetFieldMeters");
    Objects.requireNonNull(targetPosMeters, "targetPosMeters");
    double tof = Double.isFinite(timeOfFlightSeconds) ? Math.max(0.0, timeOfFlightSeconds) : 0.0;
    double rOmega = Double.isFinite(robotOmegaRadPerSec) ? robotOmegaRadPerSec : 0.0;
    double tOmega = Double.isFinite(turretOmegaRadPerSec) ? turretOmegaRadPerSec : 0.0;

    // Exact rigid-body muzzle velocity:
    // v_muzzle = v_robot + omega_robot x r_pivot + (omega_robot + omega_turret) x r_muzzle
    Translation2d muzzlePos =
        robotPosMeters.plus(turretPivotOffsetFieldMeters).plus(pivotToMuzzleOffsetFieldMeters);
    double totalSpin = rOmega + tOmega;
    double muzzleTanVx =
        -rOmega * turretPivotOffsetFieldMeters.getY()
            - totalSpin * pivotToMuzzleOffsetFieldMeters.getY();
    double muzzleTanVy =
        rOmega * turretPivotOffsetFieldMeters.getX()
            + totalSpin * pivotToMuzzleOffsetFieldMeters.getX();

    double effVx = robotVelMps.getX() + muzzleTanVx;
    double effVy = robotVelMps.getY() + muzzleTanVy;

    // 2D horizontal vector from muzzle to target (never 3D slant range)
    Translation2d toTarget = targetPosMeters.minus(muzzlePos);
    double d = toTarget.getNorm();
    double phi = Math.atan2(toTarget.getY(), toTarget.getX());

    // Exact rotateBy(-phi) transforms field velocity into target-line frame (+X radial, +Y left)
    Translation2d velInTargetFrame = new Translation2d(effVx, effVy).rotateBy(new Rotation2d(-phi));
    double vRadial = velInTargetFrame.getX();
    double vPerp = velInTargetFrame.getY();

    // Robot acceleration only shifts release pose and velocity over pre-launch actuator latency
    // (0.03 s nominal); once launched, free-flight motion carries only release velocity over tof.
    double actuatorDelaySec = 0.03;
    double ax = Double.isFinite(robotAccelMps2.getX()) ? robotAccelMps2.getX() : 0.0;
    double ay = Double.isFinite(robotAccelMps2.getY()) ? robotAccelMps2.getY() : 0.0;
    double releaseVx = effVx + ax * actuatorDelaySec;
    double releaseVy = effVy + ay * actuatorDelaySec;
    double releaseShiftX =
        effVx * actuatorDelaySec + 0.5 * ax * actuatorDelaySec * actuatorDelaySec;
    double releaseShiftY =
        effVy * actuatorDelaySec + 0.5 * ay * actuatorDelaySec * actuatorDelaySec;
    double virtualX = targetPosMeters.getX() - releaseShiftX - releaseVx * tof;
    double virtualY = targetPosMeters.getY() - releaseShiftY - releaseVy * tof;
    Translation2d virtualTarget = new Translation2d(virtualX, virtualY);
    double aimYaw = Math.atan2(virtualY - muzzlePos.getY(), virtualX - muzzlePos.getX());

    // Analytic angular velocity FF: omega = -v_perp / max(d, d_min)
    double safeD = Math.max(d, minEffectiveDistanceMeters);
    double totalRequiredOmega = -vPerp / safeD;
    double chassisOmega =
        clamp(
            totalRequiredOmega * chassisShareFraction,
            -maxChassisOmegaRadPerSec,
            maxChassisOmegaRadPerSec);
    double turretOmega = totalRequiredOmega - chassisOmega;

    return new AuthoritySolution(
        d, vRadial, vPerp, aimYaw, totalRequiredOmega, chassisOmega, turretOmega, virtualTarget);
  }

  /**
   * Turret hardstop proximity assist configuration modeled on FRC 581's chassis rotation assist.
   *
   * <p>When the turret enters within {@code hardstopMarginRad} of either travel limit, proportional
   * chassis yaw rate is commanded in the direction that unwinds the turret back toward center.
   *
   * @param minTurretAngleRad Minimum turret mechanical travel limit in radians.
   * @param maxTurretAngleRad Maximum turret mechanical travel limit in radians.
   * @param hardstopMarginRad Proximity margin from each hardstop where assist activates (default 60
   *     deg).
   * @param assistGainPerSec Proportional yaw-rate gain in rad/s per radian of margin penetration.
   * @param maxAssistOmegaRadPerSec Symmetric cap on hardstop assist chassis angular velocity in
   *     rad/s.
   */
  public record HardstopAssistConfig(
      double minTurretAngleRad,
      double maxTurretAngleRad,
      double hardstopMarginRad,
      double assistGainPerSec,
      double maxAssistOmegaRadPerSec) {

    /** Default 60-degree hardstop margin assist for a +/-180-degree turret. */
    public static final HardstopAssistConfig FRC_581_DEFAULT =
        new HardstopAssistConfig(-Math.PI, Math.PI, Math.toRadians(60.0), 2.0, 2.0);

    /** Compact constructor validating turret travel and assist bounds. */
    public HardstopAssistConfig {
      if (!Double.isFinite(minTurretAngleRad)
          || !Double.isFinite(maxTurretAngleRad)
          || minTurretAngleRad >= maxTurretAngleRad) {
        throw new IllegalArgumentException(
            "minTurretAngleRad must be finite and < maxTurretAngleRad");
      }
      if (!Double.isFinite(hardstopMarginRad) || hardstopMarginRad <= 0.0) {
        throw new IllegalArgumentException("hardstopMarginRad must be finite and > 0");
      }
      if (!Double.isFinite(assistGainPerSec) || assistGainPerSec < 0.0) {
        throw new IllegalArgumentException("assistGainPerSec must be finite and >= 0");
      }
      if (!Double.isFinite(maxAssistOmegaRadPerSec) || maxAssistOmegaRadPerSec < 0.0) {
        throw new IllegalArgumentException("maxAssistOmegaRadPerSec must be finite and >= 0");
      }
    }

    /** Creates an FRC 581 60-degree margin assist config for custom turret travel limits. */
    public static HardstopAssistConfig withLimits(
        double minTurretAngleRad, double maxTurretAngleRad) {
      return new HardstopAssistConfig(
          minTurretAngleRad, maxTurretAngleRad, Math.toRadians(60.0), 2.0, 2.0);
    }
  }

  /**
   * Computes chassis angular velocity assist in rad/s when the turret approaches a travel hardstop.
   *
   * <p>Because {@code theta_turret = aim_yaw - theta_chassis}, approaching {@code
   * maxTurretAngleRad} (+) commands positive CCW chassis rotation to unwind the turret, while
   * approaching {@code minTurretAngleRad} (-) commands negative CW chassis rotation.
   *
   * @param turretAngleRad Current turret angle relative to chassis in radians.
   * @param config Hardstop proximity assist configuration.
   * @return Clamped chassis angular velocity assist in rad/s.
   */
  public static double computeHardstopChassisAssistRadPerSec(
      double turretAngleRad, HardstopAssistConfig config) {
    Objects.requireNonNull(config, "config");
    if (!Double.isFinite(turretAngleRad)) {
      return 0.0;
    }
    double distToMax = config.maxTurretAngleRad() - turretAngleRad;
    double distToMin = turretAngleRad - config.minTurretAngleRad();
    double penetrationMax = Math.max(0.0, config.hardstopMarginRad() - distToMax);
    double penetrationMin = Math.max(0.0, config.hardstopMarginRad() - distToMin);
    double rawAssist = (penetrationMax - penetrationMin) * config.assistGainPerSec();
    return clamp(rawAssist, -config.maxAssistOmegaRadPerSec(), config.maxAssistOmegaRadPerSec());
  }

  /**
   * Blends FRC 581 hardstop proximity assist into an existing {@link AuthoritySolution} while
   * preserving total required angular velocity ({@code totalRequiredOmega = chassis + turret}).
   *
   * @param baseSolution Base SOTM authority solution.
   * @param turretAngleRad Current turret angle relative to chassis in radians.
   * @param config Hardstop proximity assist configuration.
   * @return Updated {@link AuthoritySolution} with hardstop-assisted chassis and turret rates.
   */
  public AuthoritySolution applyHardstopAssist(
      AuthoritySolution baseSolution, double turretAngleRad, HardstopAssistConfig config) {
    Objects.requireNonNull(baseSolution, "baseSolution");
    double assistOmega = computeHardstopChassisAssistRadPerSec(turretAngleRad, config);
    double chassisOmega =
        clamp(
            baseSolution.chassisOmegaFeedforwardRadPerSec() + assistOmega,
            -maxChassisOmegaRadPerSec,
            maxChassisOmegaRadPerSec);
    double turretOmega = baseSolution.totalRequiredOmegaRadPerSec() - chassisOmega;
    return new AuthoritySolution(
        baseSolution.horizontalDistanceMeters(),
        baseSolution.radialVelocityMps(),
        baseSolution.tangentialVelocityMps(),
        baseSolution.fieldAimYawRad(),
        baseSolution.totalRequiredOmegaRadPerSec(),
        chassisOmega,
        turretOmega,
        baseSolution.virtualTargetMeters());
  }

  private static double clamp(double v, double lo, double hi) {
    return Math.max(lo, Math.min(hi, v));
  }
}
