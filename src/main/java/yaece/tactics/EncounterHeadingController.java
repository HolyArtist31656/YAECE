// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.Objects;
import java.util.Optional;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;

/**
 * Computes desired robot yaw and clamped angular velocity ({@code omegaRadPerSec}) after
 * translational safety filtering so the intake leads the direction of travel during gathering and
 * transit, and hands off to {@link ShootOnTheMoveSolver} when scoring inside the shoot zone.
 */
public final class EncounterHeadingController {
  public record HeadingCommand(
      double desiredHeadingRad,
      double omegaRadPerSec,
      Optional<ShootOnTheMoveSolver.SotmSolution> sotmSolution) {}

  private final EncounterHeadingConfig config;

  public EncounterHeadingController() {
    this(EncounterHeadingConfig.defaults());
  }

  public EncounterHeadingController(EncounterHeadingConfig config) {
    this.config = Objects.requireNonNull(config, "config must not be null");
  }

  public HeadingCommand compute(
      Pose2d egoPose,
      double actualVxMps,
      double actualVyMps,
      double actualOmegaRadPerSec,
      double commandedSafeVxMps,
      double commandedSafeVyMps,
      EncounterIntent activeCycleIntent,
      boolean aimForScoring,
      Translation3d scoringTarget3d,
      Translation2d lockedGatherTarget,
      ShootOnTheMoveSolver sotmSolver) {
    Objects.requireNonNull(egoPose, "egoPose must not be null");
    Translation2d egoPos = egoPose.getTranslation();
    double currentHeadingRad = egoPose.getRotation().getRadians();

    if (aimForScoring && scoringTarget3d != null && sotmSolver != null) {
      ShootOnTheMoveSolver.SotmSolution sol =
          sotmSolver.solve(
              egoPose, actualVxMps, actualVyMps, actualOmegaRadPerSec, scoringTarget3d);
      double desiredHeadingRad =
          Math.atan2(
              scoringTarget3d.getY() - egoPos.getY(), scoringTarget3d.getX() - egoPos.getX());
      double err = wrapRadians(desiredHeadingRad - currentHeadingRad);
      double omega =
          clamp(
              err * config.aimHeadingKp() + sol.aimOmegaFfRadPerSec(),
              -config.maxOmegaRadPerSec(),
              config.maxOmegaRadPerSec());
      return new HeadingCommand(desiredHeadingRad, omega, Optional.of(sol));
    }

    double desiredHeadingRad = currentHeadingRad;
    double travelSpeed = Math.hypot(commandedSafeVxMps, commandedSafeVyMps);
    if (travelSpeed >= config.minTravelSpeedMps()) {
      desiredHeadingRad =
          wrapRadians(
              Math.atan2(commandedSafeVyMps, commandedSafeVxMps) - config.intakeHeadingOffsetRad());
      if (activeCycleIntent == EncounterIntent.GATHER && lockedGatherTarget != null) {
        double distToTarget = egoPos.getDistance(lockedGatherTarget);
        if (distToTarget >= config.terminalBlendMinDistMeters()
            && distToTarget <= config.terminalBlendMaxDistMeters()) {
          double targetBearing =
              wrapRadians(
                  Math.atan2(
                          lockedGatherTarget.getY() - egoPos.getY(),
                          lockedGatherTarget.getX() - egoPos.getX())
                      - config.intakeHeadingOffsetRad());
          double deltaAngle = wrapRadians(targetBearing - desiredHeadingRad);
          if (Math.abs(deltaAngle) <= config.terminalBlendMaxAngleRad()) {
            double span =
                Math.max(
                    1e-4,
                    config.terminalBlendMaxDistMeters() - config.terminalBlendMinDistMeters());
            double blend =
                config.terminalBlendMaxWeight()
                    * (config.terminalBlendMaxDistMeters() - distToTarget)
                    / span;
            desiredHeadingRad = wrapRadians(desiredHeadingRad + blend * deltaAngle);
          }
        }
      }
    } else if (activeCycleIntent == EncounterIntent.GATHER
        && lockedGatherTarget != null
        && egoPos.getDistance(lockedGatherTarget) >= config.terminalBlendMinDistMeters()
        && egoPos.getDistance(lockedGatherTarget) <= config.terminalBlendMaxDistMeters() + 0.25) {
      desiredHeadingRad =
          wrapRadians(
              Math.atan2(
                      lockedGatherTarget.getY() - egoPos.getY(),
                      lockedGatherTarget.getX() - egoPos.getX())
                  - config.intakeHeadingOffsetRad());
    }

    double err = wrapRadians(desiredHeadingRad - currentHeadingRad);
    double omega =
        clamp(
            err * config.travelHeadingKp(),
            -config.maxOmegaRadPerSec(),
            config.maxOmegaRadPerSec());
    return new HeadingCommand(desiredHeadingRad, omega, Optional.empty());
  }

  private static double wrapRadians(double rad) {
    double r = (rad + Math.PI) % (2.0 * Math.PI);
    if (r < 0.0) {
      r += 2.0 * Math.PI;
    }
    return r - Math.PI;
  }

  private static double clamp(double value, double min, double max) {
    return Math.max(min, Math.min(max, value));
  }
}
