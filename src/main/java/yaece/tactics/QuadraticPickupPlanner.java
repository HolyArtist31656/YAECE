// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import org.wpilib.math.geometry.Translation2d;

/**
 * FRC 6328 {@code SalesmanSolver}-inspired zero-allocation 6-double quadratic pickup trajectory
 * manager ({@code x(t) = x0 + x1*t + x2*t^2}, {@code y(t) = y0 + y1*t + y2*t^2}) with position and
 * velocity freshness gating before swapping to a new asynchronous solution.
 */
public final class QuadraticPickupPlanner {
  public static final double DEFAULT_POS_TOLERANCE_METERS = 1.0;
  public static final double DEFAULT_VEL_TOLERANCE_MPS = 1.0;
  public static final double DEFAULT_LOOKAHEAD_MAX_SEC = 3.0;

  public record QuadraticTrajectory(
      long seqnum,
      double x0,
      double x1,
      double x2,
      double y0,
      double y1,
      double y2,
      double reward) {
    public Translation2d samplePosition(double tSec) {
      double t = Math.max(0.0, tSec);
      return new Translation2d(x0 + x1 * t + x2 * t * t, y0 + y1 * t + y2 * t * t);
    }

    public Translation2d sampleVelocity(double tSec) {
      double t = Math.max(0.0, tSec);
      return new Translation2d(x1 + 2.0 * x2 * t, y1 + 2.0 * y2 * t);
    }
  }

  private final double posToleranceMeters;
  private final double velToleranceMps;
  private QuadraticTrajectory active;

  public QuadraticPickupPlanner() {
    this(DEFAULT_POS_TOLERANCE_METERS, DEFAULT_VEL_TOLERANCE_MPS);
  }

  public QuadraticPickupPlanner(double posToleranceMeters, double velToleranceMps) {
    if (!Double.isFinite(posToleranceMeters) || posToleranceMeters <= 0.0) {
      throw new IllegalArgumentException("posToleranceMeters must be positive");
    }
    if (!Double.isFinite(velToleranceMps) || velToleranceMps <= 0.0) {
      throw new IllegalArgumentException("velToleranceMps must be positive");
    }
    this.posToleranceMeters = posToleranceMeters;
    this.velToleranceMps = velToleranceMps;
  }

  /** Accepts {@code candidate} if its initial state matches current intake state within tol. */
  public boolean offer(
      QuadraticTrajectory candidate, Translation2d intakePos, Translation2d intakeVel) {
    if (candidate == null || intakePos == null || intakeVel == null || candidate.seqnum() < 0) {
      return false;
    }
    double posDiff = new Translation2d(candidate.x0(), candidate.y0()).getDistance(intakePos);
    double velDiff = new Translation2d(candidate.x1(), candidate.y1()).getDistance(intakeVel);
    if (posDiff <= posToleranceMeters && velDiff <= velToleranceMps) {
      active = candidate;
      return true;
    }
    return false;
  }

  /** Fits a smooth quadratic pickup curve from current intake state through a target piece. */
  public static QuadraticTrajectory fitThroughTarget(
      long seqnum,
      Translation2d startPos,
      Translation2d startVel,
      Translation2d targetPos,
      double durationSec,
      double reward) {
    double t = Math.max(0.1, durationSec);
    double x2 = (targetPos.getX() - startPos.getX() - startVel.getX() * t) / (t * t);
    double y2 = (targetPos.getY() - startPos.getY() - startVel.getY() * t) / (t * t);
    return new QuadraticTrajectory(
        seqnum, startPos.getX(), startVel.getX(), x2, startPos.getY(), startVel.getY(), y2, reward);
  }

  public QuadraticTrajectory getActive() {
    return active;
  }

  public void clear() {
    active = null;
  }
}
