// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/**
 * Immutable configuration for predictive rolling-friction + clump-yield game-piece selection
 * (maximizing expected pieces collected per second) with sensible defaults and builder overrides.
 */
public record ClumpSelectionConfig(
    double clumpRadiusMeters,
    double nominalGatherSpeedMps,
    double rollingFrictionMps2,
    double maxLeadTimeSec,
    double maxEstimatedPieceSpeedMps,
    double frameMatchRadiusMeters,
    double turnPenaltySec,
    double sweepTimePerPieceSec,
    double approachOverheadSec,
    double lockHysteresisMultiplier,
    double contestedRobotRadiusMeters,
    double contestedLeadMarginMeters,
    double contestedAvailabilityFactor,
    double wallApproachClearanceMeters) {

  public static final double DEFAULT_CLUMP_RADIUS_METERS = 1.35;
  public static final double DEFAULT_NOMINAL_GATHER_SPEED_MPS = 3.8;
  public static final double DEFAULT_ROLLING_FRICTION_MPS2 = 0.95;
  public static final double DEFAULT_MAX_LEAD_TIME_SEC = 1.25;
  public static final double DEFAULT_MAX_ESTIMATED_PIECE_SPEED_MPS = 4.5;
  public static final double DEFAULT_FRAME_MATCH_RADIUS_METERS = 0.40;
  public static final double DEFAULT_TURN_PENALTY_SEC = 0.55;
  public static final double DEFAULT_SWEEP_TIME_PER_PIECE_SEC = 0.22;
  public static final double DEFAULT_APPROACH_OVERHEAD_SEC = 0.35;
  public static final double DEFAULT_LOCK_HYSTERESIS_MULTIPLIER = 1.15;
  public static final double DEFAULT_CONTESTED_ROBOT_RADIUS_METERS = 2.2;
  public static final double DEFAULT_CONTESTED_LEAD_MARGIN_METERS = 0.90;
  public static final double DEFAULT_CONTESTED_AVAILABILITY_FACTOR = 0.35;
  public static final double DEFAULT_WALL_APPROACH_CLEARANCE_METERS = 0.56;

  public ClumpSelectionConfig {
    if (clumpRadiusMeters <= 0.0) {
      throw new IllegalArgumentException("clumpRadiusMeters must be > 0");
    }
    if (nominalGatherSpeedMps <= 0.0) {
      throw new IllegalArgumentException("nominalGatherSpeedMps must be > 0");
    }
    if (approachOverheadSec <= 0.0) {
      throw new IllegalArgumentException("approachOverheadSec must be > 0");
    }
    if (lockHysteresisMultiplier < 1.0) {
      throw new IllegalArgumentException("lockHysteresisMultiplier must be >= 1.0");
    }
  }

  public static ClumpSelectionConfig defaults() {
    return new ClumpSelectionConfig(
        DEFAULT_CLUMP_RADIUS_METERS,
        DEFAULT_NOMINAL_GATHER_SPEED_MPS,
        DEFAULT_ROLLING_FRICTION_MPS2,
        DEFAULT_MAX_LEAD_TIME_SEC,
        DEFAULT_MAX_ESTIMATED_PIECE_SPEED_MPS,
        DEFAULT_FRAME_MATCH_RADIUS_METERS,
        DEFAULT_TURN_PENALTY_SEC,
        DEFAULT_SWEEP_TIME_PER_PIECE_SEC,
        DEFAULT_APPROACH_OVERHEAD_SEC,
        DEFAULT_LOCK_HYSTERESIS_MULTIPLIER,
        DEFAULT_CONTESTED_ROBOT_RADIUS_METERS,
        DEFAULT_CONTESTED_LEAD_MARGIN_METERS,
        DEFAULT_CONTESTED_AVAILABILITY_FACTOR,
        DEFAULT_WALL_APPROACH_CLEARANCE_METERS);
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .clumpRadiusMeters(clumpRadiusMeters)
        .nominalGatherSpeedMps(nominalGatherSpeedMps)
        .rollingFrictionMps2(rollingFrictionMps2)
        .maxLeadTimeSec(maxLeadTimeSec)
        .maxEstimatedPieceSpeedMps(maxEstimatedPieceSpeedMps)
        .frameMatchRadiusMeters(frameMatchRadiusMeters)
        .turnPenaltySec(turnPenaltySec)
        .sweepTimePerPieceSec(sweepTimePerPieceSec)
        .approachOverheadSec(approachOverheadSec)
        .lockHysteresisMultiplier(lockHysteresisMultiplier)
        .contestedRobotRadiusMeters(contestedRobotRadiusMeters)
        .contestedLeadMarginMeters(contestedLeadMarginMeters)
        .contestedAvailabilityFactor(contestedAvailabilityFactor)
        .wallApproachClearanceMeters(wallApproachClearanceMeters);
  }

  public static final class Builder {
    private double clumpRadiusMeters = DEFAULT_CLUMP_RADIUS_METERS;
    private double nominalGatherSpeedMps = DEFAULT_NOMINAL_GATHER_SPEED_MPS;
    private double rollingFrictionMps2 = DEFAULT_ROLLING_FRICTION_MPS2;
    private double maxLeadTimeSec = DEFAULT_MAX_LEAD_TIME_SEC;
    private double maxEstimatedPieceSpeedMps = DEFAULT_MAX_ESTIMATED_PIECE_SPEED_MPS;
    private double frameMatchRadiusMeters = DEFAULT_FRAME_MATCH_RADIUS_METERS;
    private double turnPenaltySec = DEFAULT_TURN_PENALTY_SEC;
    private double sweepTimePerPieceSec = DEFAULT_SWEEP_TIME_PER_PIECE_SEC;
    private double approachOverheadSec = DEFAULT_APPROACH_OVERHEAD_SEC;
    private double lockHysteresisMultiplier = DEFAULT_LOCK_HYSTERESIS_MULTIPLIER;
    private double contestedRobotRadiusMeters = DEFAULT_CONTESTED_ROBOT_RADIUS_METERS;
    private double contestedLeadMarginMeters = DEFAULT_CONTESTED_LEAD_MARGIN_METERS;
    private double contestedAvailabilityFactor = DEFAULT_CONTESTED_AVAILABILITY_FACTOR;
    private double wallApproachClearanceMeters = DEFAULT_WALL_APPROACH_CLEARANCE_METERS;

    private Builder() {}

    public Builder clumpRadiusMeters(double v) {
      this.clumpRadiusMeters = v;
      return this;
    }

    public Builder nominalGatherSpeedMps(double v) {
      this.nominalGatherSpeedMps = v;
      return this;
    }

    public Builder rollingFrictionMps2(double v) {
      this.rollingFrictionMps2 = v;
      return this;
    }

    public Builder maxLeadTimeSec(double v) {
      this.maxLeadTimeSec = v;
      return this;
    }

    public Builder maxEstimatedPieceSpeedMps(double v) {
      this.maxEstimatedPieceSpeedMps = v;
      return this;
    }

    public Builder frameMatchRadiusMeters(double v) {
      this.frameMatchRadiusMeters = v;
      return this;
    }

    public Builder turnPenaltySec(double v) {
      this.turnPenaltySec = v;
      return this;
    }

    public Builder sweepTimePerPieceSec(double v) {
      this.sweepTimePerPieceSec = v;
      return this;
    }

    public Builder approachOverheadSec(double v) {
      this.approachOverheadSec = v;
      return this;
    }

    public Builder lockHysteresisMultiplier(double v) {
      this.lockHysteresisMultiplier = v;
      return this;
    }

    public Builder contestedRobotRadiusMeters(double v) {
      this.contestedRobotRadiusMeters = v;
      return this;
    }

    public Builder contestedLeadMarginMeters(double v) {
      this.contestedLeadMarginMeters = v;
      return this;
    }

    public Builder contestedAvailabilityFactor(double v) {
      this.contestedAvailabilityFactor = v;
      return this;
    }

    public Builder wallApproachClearanceMeters(double v) {
      this.wallApproachClearanceMeters = v;
      return this;
    }

    public ClumpSelectionConfig build() {
      return new ClumpSelectionConfig(
          clumpRadiusMeters,
          nominalGatherSpeedMps,
          rollingFrictionMps2,
          maxLeadTimeSec,
          maxEstimatedPieceSpeedMps,
          frameMatchRadiusMeters,
          turnPenaltySec,
          sweepTimePerPieceSec,
          approachOverheadSec,
          lockHysteresisMultiplier,
          contestedRobotRadiusMeters,
          contestedLeadMarginMeters,
          contestedAvailabilityFactor,
          wallApproachClearanceMeters);
    }
  }
}
