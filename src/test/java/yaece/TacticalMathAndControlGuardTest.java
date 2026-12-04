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
import yaece.ballistics.TurretChassisAuthoritySolver.AuthoritySolution;
import yaece.control.CbfSafetyFilter;
import yaece.control.CbfSafetyFilter.AgentRole;
import yaece.control.CbfSafetyFilter.BarrierObstacle;
import yaece.control.CbfSafetyFilter.FilterResult;
import yaece.navigation.TRatioWaypointHandoff;
import yaece.tactics.ShootOnTheMoveSolver;
import yaece.tactics.ShootOnTheMoveSolver.SotmSolution;

final class TacticalMathAndControlGuardTest {

  @Test
  void offCenterTurretPivotDoesNotInjectPhantomTurretSpinVelocity() {
    TurretChassisAuthoritySolver solver = new TurretChassisAuthoritySolver(1.0, 2.0, 0.5);
    // Robot stationary (omega_robot = 0), turret pivot offset (+0.3, 0), muzzle at pivot (0, 0).
    // Spinning turret at 4 rad/s with zero pivot-to-muzzle arm must produce zero muzzle velocity.
    AuthoritySolution sol =
        solver.solve(
            new Translation2d(0.0, 0.0),
            new Translation2d(0.0, 0.0),
            new Translation2d(0.0, 0.0),
            0.0,
            new Translation2d(0.3, 0.0),
            new Translation2d(0.0, 0.0),
            4.0,
            new Translation2d(4.0, 0.0),
            0.5);
    assertEquals(0.0, sol.radialVelocityMps(), 1e-9);
    assertEquals(0.0, sol.tangentialVelocityMps(), 1e-9);
    assertEquals(0.0, sol.totalRequiredOmegaRadPerSec(), 1e-9);
  }

  @Test
  void cbfSafetyFilterFailsClosedOnInfeasibleTwoObstaclePinchAndNaNInput() {
    CbfSafetyFilter filter = new CbfSafetyFilter(1.0, 4.0);
    // Two opposing static obstacles overlapping ego from left and right (infeasible pinch).
    List<BarrierObstacle> pinch =
        List.of(
            new BarrierObstacle(
                "left",
                new Translation2d(0.0, 0.4),
                new Translation2d(),
                0.8,
                AgentRole.STATIC_OBSTACLE),
            new BarrierObstacle(
                "right",
                new Translation2d(0.0, -0.4),
                new Translation2d(),
                0.8,
                AgentRole.STATIC_OBSTACLE));
    FilterResult res =
        filter.filter(new Translation2d(0.0, 0.0), new Translation2d(2.0, 0.0), pinch);
    assertTrue(res.filterActive());
    assertEquals(0.0, res.safeVelocityMps().getNorm(), 1e-9);

    FilterResult nanRes =
        filter.filter(new Translation2d(0.0, 0.0), new Translation2d(Double.NaN, 1.0), List.of());
    assertTrue(nanRes.filterActive());
    assertEquals(0.0, nanRes.safeVelocityMps().getNorm(), 1e-9);
  }

  @Test
  void tRatioHandoffSupportsExplicitSegmentStartOnIndexZero() {
    TRatioWaypointHandoff handoff = new TRatioWaypointHandoff(0.4);
    List<Translation2d> waypoints =
        List.of(new Translation2d(2.0, 0.0), new Translation2d(4.0, 0.0));
    // Robot laterally bumped to (1.7, 1.0) past threshold 1 - 0.4/2.0 = 0.8 along (0,0)->(2,0).
    TRatioWaypointHandoff.HandoffState state =
        handoff.evaluate(waypoints, 0, new Translation2d(1.7, 1.0), new Translation2d(0.0, 0.0));
    assertTrue(state.advanced());
    assertEquals(1, state.activeIndex());
  }

  @Test
  void shootOnTheMoveSolverSanitizesNonFiniteVelocities() {
    ShootOnTheMoveSolver solver =
        new ShootOnTheMoveSolver(ShootOnTheMoveSolver.Config.REBUILT_DEFAULT, d -> 0.5);
    SotmSolution sol =
        solver.solve(
            new Pose2d(1.0, 1.0, new Rotation2d()),
            Double.NaN,
            Double.POSITIVE_INFINITY,
            Double.NaN,
            new Translation3d(4.0, 1.0, 2.0));
    assertTrue(Double.isFinite(sol.effectiveDistanceMeters()));
    assertTrue(Double.isFinite(sol.aimOmegaFfRadPerSec()));
    assertEquals(3.0, sol.effectiveDistanceMeters(), 1e-6);
  }
}
