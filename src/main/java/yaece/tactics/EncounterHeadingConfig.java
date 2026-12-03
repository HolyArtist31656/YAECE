// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/**
 * Immutable configuration for {@link EncounterHeadingController} governing travel-aligned intake
 * heading, terminal pickup blending, and shoot-on-the-move Hub aiming.
 */
public record EncounterHeadingConfig(
    double intakeHeadingOffsetRad,
    double minTravelSpeedMps,
    double terminalBlendMinDistMeters,
    double terminalBlendMaxDistMeters,
    double terminalBlendMaxAngleRad,
    double terminalBlendMaxWeight,
    double travelHeadingKp,
    double aimHeadingKp,
    double maxOmegaRadPerSec) {

  public static final double DEFAULT_INTAKE_HEADING_OFFSET_RAD = 0.0;
  public static final double DEFAULT_MIN_TRAVEL_SPEED_MPS = 0.30;
  public static final double DEFAULT_TERMINAL_BLEND_MIN_DIST_METERS = 0.35;
  public static final double DEFAULT_TERMINAL_BLEND_MAX_DIST_METERS = 1.25;
  public static final double DEFAULT_TERMINAL_BLEND_MAX_ANGLE_RAD = Math.toRadians(50.0);
  public static final double DEFAULT_TERMINAL_BLEND_MAX_WEIGHT = 0.65;
  public static final double DEFAULT_TRAVEL_HEADING_KP = 8.5;
  public static final double DEFAULT_AIM_HEADING_KP = 5.0;
  public static final double DEFAULT_MAX_OMEGA_RAD_PER_SEC = 10.0;

  public EncounterHeadingConfig {
    if (minTravelSpeedMps < 0.0) {
      throw new IllegalArgumentException("minTravelSpeedMps must be >= 0");
    }
    if (terminalBlendMaxDistMeters < terminalBlendMinDistMeters) {
      throw new IllegalArgumentException(
          "terminalBlendMaxDistMeters must be >= terminalBlendMinDistMeters");
    }
    if (maxOmegaRadPerSec <= 0.0) {
      throw new IllegalArgumentException("maxOmegaRadPerSec must be > 0");
    }
  }

  public static EncounterHeadingConfig defaults() {
    return new EncounterHeadingConfig(
        DEFAULT_INTAKE_HEADING_OFFSET_RAD,
        DEFAULT_MIN_TRAVEL_SPEED_MPS,
        DEFAULT_TERMINAL_BLEND_MIN_DIST_METERS,
        DEFAULT_TERMINAL_BLEND_MAX_DIST_METERS,
        DEFAULT_TERMINAL_BLEND_MAX_ANGLE_RAD,
        DEFAULT_TERMINAL_BLEND_MAX_WEIGHT,
        DEFAULT_TRAVEL_HEADING_KP,
        DEFAULT_AIM_HEADING_KP,
        DEFAULT_MAX_OMEGA_RAD_PER_SEC);
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .intakeHeadingOffsetRad(intakeHeadingOffsetRad)
        .minTravelSpeedMps(minTravelSpeedMps)
        .terminalBlendMinDistMeters(terminalBlendMinDistMeters)
        .terminalBlendMaxDistMeters(terminalBlendMaxDistMeters)
        .terminalBlendMaxAngleRad(terminalBlendMaxAngleRad)
        .terminalBlendMaxWeight(terminalBlendMaxWeight)
        .travelHeadingKp(travelHeadingKp)
        .aimHeadingKp(aimHeadingKp)
        .maxOmegaRadPerSec(maxOmegaRadPerSec);
  }

  public static final class Builder {
    private double intakeHeadingOffsetRad = DEFAULT_INTAKE_HEADING_OFFSET_RAD;
    private double minTravelSpeedMps = DEFAULT_MIN_TRAVEL_SPEED_MPS;
    private double terminalBlendMinDistMeters = DEFAULT_TERMINAL_BLEND_MIN_DIST_METERS;
    private double terminalBlendMaxDistMeters = DEFAULT_TERMINAL_BLEND_MAX_DIST_METERS;
    private double terminalBlendMaxAngleRad = DEFAULT_TERMINAL_BLEND_MAX_ANGLE_RAD;
    private double terminalBlendMaxWeight = DEFAULT_TERMINAL_BLEND_MAX_WEIGHT;
    private double travelHeadingKp = DEFAULT_TRAVEL_HEADING_KP;
    private double aimHeadingKp = DEFAULT_AIM_HEADING_KP;
    private double maxOmegaRadPerSec = DEFAULT_MAX_OMEGA_RAD_PER_SEC;

    private Builder() {}

    public Builder intakeHeadingOffsetRad(double v) {
      this.intakeHeadingOffsetRad = v;
      return this;
    }

    public Builder minTravelSpeedMps(double v) {
      this.minTravelSpeedMps = v;
      return this;
    }

    public Builder terminalBlendMinDistMeters(double v) {
      this.terminalBlendMinDistMeters = v;
      return this;
    }

    public Builder terminalBlendMaxDistMeters(double v) {
      this.terminalBlendMaxDistMeters = v;
      return this;
    }

    public Builder terminalBlendMaxAngleRad(double v) {
      this.terminalBlendMaxAngleRad = v;
      return this;
    }

    public Builder terminalBlendMaxWeight(double v) {
      this.terminalBlendMaxWeight = v;
      return this;
    }

    public Builder travelHeadingKp(double v) {
      this.travelHeadingKp = v;
      return this;
    }

    public Builder aimHeadingKp(double v) {
      this.aimHeadingKp = v;
      return this;
    }

    public Builder maxOmegaRadPerSec(double v) {
      this.maxOmegaRadPerSec = v;
      return this;
    }

    public EncounterHeadingConfig build() {
      return new EncounterHeadingConfig(
          intakeHeadingOffsetRad,
          minTravelSpeedMps,
          terminalBlendMinDistMeters,
          terminalBlendMaxDistMeters,
          terminalBlendMaxAngleRad,
          terminalBlendMaxWeight,
          travelHeadingKp,
          aimHeadingKp,
          maxOmegaRadPerSec);
    }
  }
}
