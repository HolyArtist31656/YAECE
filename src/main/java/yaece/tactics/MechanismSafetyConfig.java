// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.List;
import java.util.Objects;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Translation2d;

/**
 * Immutable configuration for protecting extended slapdown or over-the-bumper intakes from robot
 * collisions. Set {@code intakeProtectionRadiusMeters} to {@code 0.0} for rigid internal intakes.
 */
public record MechanismSafetyConfig(
    double intakeProtectionRadiusMeters,
    double rollerForwardOffsetMeters,
    double minFrontLocalXMeters,
    double maxFrontAbsYMeters) {

  public static final double DEFAULT_INTAKE_PROTECTION_RADIUS_METERS = 0.88;
  public static final double DEFAULT_ROLLER_FORWARD_OFFSET_METERS = 0.58;
  public static final double DEFAULT_MIN_FRONT_LOCAL_X_METERS = 0.20;
  public static final double DEFAULT_MAX_FRONT_ABS_Y_METERS = 0.85;

  public MechanismSafetyConfig {
    if (!Double.isFinite(intakeProtectionRadiusMeters) || intakeProtectionRadiusMeters < 0.0) {
      throw new IllegalArgumentException("intakeProtectionRadiusMeters must be >= 0");
    }
    if (!Double.isFinite(rollerForwardOffsetMeters) || rollerForwardOffsetMeters < 0.0) {
      throw new IllegalArgumentException("rollerForwardOffsetMeters must be >= 0");
    }
    if (!Double.isFinite(minFrontLocalXMeters)) {
      throw new IllegalArgumentException("minFrontLocalXMeters must be finite");
    }
    if (!Double.isFinite(maxFrontAbsYMeters) || maxFrontAbsYMeters <= 0.0) {
      throw new IllegalArgumentException("maxFrontAbsYMeters must be > 0");
    }
  }

  public static MechanismSafetyConfig defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .intakeProtectionRadiusMeters(intakeProtectionRadiusMeters)
        .rollerForwardOffsetMeters(rollerForwardOffsetMeters)
        .minFrontLocalXMeters(minFrontLocalXMeters)
        .maxFrontAbsYMeters(maxFrontAbsYMeters);
  }

  /**
   * Returns true if any other robot is within {@link #intakeProtectionRadiusMeters()} of the
   * extended front intake roller itself (ignoring robots beside or behind the chassis).
   */
  public boolean isIntakeThreatened(Pose2d egoPose, List<Translation2d> otherRobotPositions) {
    Objects.requireNonNull(egoPose, "egoPose must not be null");
    if (intakeProtectionRadiusMeters <= 0.0
        || otherRobotPositions == null
        || otherRobotPositions.isEmpty()) {
      return false;
    }
    double heading = egoPose.getRotation().getRadians();
    double cos = Math.cos(heading);
    double sin = Math.sin(heading);
    double rollerX = egoPose.getX() + rollerForwardOffsetMeters * cos;
    double rollerY = egoPose.getY() + rollerForwardOffsetMeters * sin;

    for (Translation2d other : otherRobotPositions) {
      if (other == null) {
        continue;
      }
      double distToRoller = Math.hypot(other.getX() - rollerX, other.getY() - rollerY);
      if (distToRoller < intakeProtectionRadiusMeters) {
        double dx = other.getX() - egoPose.getX();
        double dy = other.getY() - egoPose.getY();
        double lx = dx * cos + dy * sin;
        double ly = -dx * sin + dy * cos;
        if (lx > minFrontLocalXMeters && Math.abs(ly) < maxFrontAbsYMeters) {
          return true;
        }
      }
    }
    return false;
  }

  public static final class Builder {
    private double intakeProtectionRadiusMeters = DEFAULT_INTAKE_PROTECTION_RADIUS_METERS;
    private double rollerForwardOffsetMeters = DEFAULT_ROLLER_FORWARD_OFFSET_METERS;
    private double minFrontLocalXMeters = DEFAULT_MIN_FRONT_LOCAL_X_METERS;
    private double maxFrontAbsYMeters = DEFAULT_MAX_FRONT_ABS_Y_METERS;

    private Builder() {}

    public Builder intakeProtectionRadiusMeters(double v) {
      this.intakeProtectionRadiusMeters = v;
      return this;
    }

    public Builder rollerForwardOffsetMeters(double v) {
      this.rollerForwardOffsetMeters = v;
      return this;
    }

    public Builder minFrontLocalXMeters(double v) {
      this.minFrontLocalXMeters = v;
      return this;
    }

    public Builder maxFrontAbsYMeters(double v) {
      this.maxFrontAbsYMeters = v;
      return this;
    }

    public MechanismSafetyConfig build() {
      return new MechanismSafetyConfig(
          intakeProtectionRadiusMeters,
          rollerForwardOffsetMeters,
          minFrontLocalXMeters,
          maxFrontAbsYMeters);
    }
  }
}
