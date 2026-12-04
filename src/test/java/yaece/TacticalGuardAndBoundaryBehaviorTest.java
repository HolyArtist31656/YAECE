// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;
import yaece.ballistics.TurretChassisAuthoritySolver;
import yaece.control.CbfSafetyFilter;
import yaece.control.CbfSafetyFilter.AgentRole;
import yaece.control.CbfSafetyFilter.BarrierObstacle;
import yaece.tactics.ShootOnTheMoveSolver;
import yaece.world.PitActuationSelfTest;

class TacticalGuardAndBoundaryBehaviorTest {

  @Test
  void turretAuthorityDoesNotSubtractNonInertialHalfATofSquared() {
    TurretChassisAuthoritySolver solver = new TurretChassisAuthoritySolver(1.25, 2.0, 0.5);
    var zeroAccel =
        solver.solve(
            new Translation2d(0.0, 0.0),
            new Translation2d(2.0, 0.0),
            new Translation2d(0.0, 0.0),
            0.0,
            new Translation2d(),
            0.0,
            new Translation2d(6.0, 0.0),
            1.2);
    var hardAccel =
        solver.solve(
            new Translation2d(0.0, 0.0),
            new Translation2d(2.0, 0.0),
            new Translation2d(5.0, 0.0),
            0.0,
            new Translation2d(),
            0.0,
            new Translation2d(6.0, 0.0),
            1.2);
    // With 0.03 s actuator delay, 5 m/s^2 shifts release v by 0.15 m/s (~0.18 m over 1.2 s),
    // NOT 0.5 * 5 * 1.44 = 3.6 m.
    double deltaX =
        Math.abs(hardAccel.virtualTargetMeters().getX() - zeroAccel.virtualTargetMeters().getX());
    assertTrue(deltaX < 0.25, "Free-flight lead must not apply 0.5*a*tof^2; got deltaX=" + deltaX);
  }

  @Test
  void cbfSafetyFilterFailsClosedOnPrePenetrationPinch() {
    CbfSafetyFilter cbf = new CbfSafetyFilter(1.0, 1.0);
    // Two opposing obstacles just outside clearance radius (h = +0.02 m) with high inward velocity
    var obs =
        List.of(
            new BarrierObstacle(
                "left",
                new Translation2d(-1.02, 0.0),
                new Translation2d(2.5, 0.0),
                1.0,
                AgentRole.OPPONENT),
            new BarrierObstacle(
                "right",
                new Translation2d(1.02, 0.0),
                new Translation2d(-2.5, 0.0),
                1.0,
                AgentRole.OPPONENT));
    var res = cbf.filter(new Translation2d(0.0, 0.0), new Translation2d(1.0, 0.0), obs);
    assertEquals(0.0, res.safeVelocityMps().getNorm(), 1e-9);
  }

  @Test
  void sotmSolverHandlesNanTofLookupWithoutPropagatingNan() {
    ShootOnTheMoveSolver solver =
        new ShootOnTheMoveSolver(ShootOnTheMoveSolver.Config.REBUILT_DEFAULT, d -> Double.NaN);
    var sol =
        solver.solve(
            new Pose2d(2.0, 2.0, new Rotation2d()),
            1.5,
            0.5,
            0.2,
            new Translation3d(6.0, 4.0, 2.0));
    assertTrue(Double.isFinite(sol.effectiveDistanceMeters()));
    assertTrue(Double.isFinite(sol.virtualTargetField().getX()));
  }

  @Test
  void pitSelfTestReportsNoMotionInsteadOfInvertedPolarityOnZeroDelta() {
    var report =
        PitActuationSelfTest.evaluate(
            List.of(
                new PitActuationSelfTest.MechanismSample("Elevator", 0.25, 0.0, 0.1, 2.0, 30.0)),
            null);
    assertEquals(PitActuationSelfTest.Severity.FAIL, report.overall());
    assertTrue(report.results().get(0).detail().contains("No encoder motion"));
  }
}
