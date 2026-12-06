// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.ballistics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Translation2d;
import yaece.ballistics.FunnelClearanceParabolaSolver.FunnelClearanceSolution;
import yaece.ballistics.TurretChassisAuthoritySolver.AuthoritySolution;
import yaece.ballistics.TurretChassisAuthoritySolver.HardstopAssistConfig;
import yaece.tactics.ShotReadinessGate;

class EliteBallisticsPatternsTest {

  @Test
  void hardstopAssistRemainsZeroInsideSafeTurretMargin() {
    HardstopAssistConfig config = HardstopAssistConfig.FRC_581_DEFAULT;
    assertEquals(
        0.0, TurretChassisAuthoritySolver.computeHardstopChassisAssistRadPerSec(0.0, config), 1e-9);
    assertEquals(
        0.0,
        TurretChassisAuthoritySolver.computeHardstopChassisAssistRadPerSec(
            Math.toRadians(119.0), config),
        1e-9);
    assertEquals(
        0.0,
        TurretChassisAuthoritySolver.computeHardstopChassisAssistRadPerSec(
            Math.toRadians(-119.0), config),
        1e-9);
  }

  @Test
  void hardstopAssistRotatesChassisCcwNearPositiveLimitAndCwNearNegativeLimit() {
    HardstopAssistConfig config = HardstopAssistConfig.FRC_581_DEFAULT;
    double nearMax =
        TurretChassisAuthoritySolver.computeHardstopChassisAssistRadPerSec(
            Math.toRadians(150.0), config);
    double nearMin =
        TurretChassisAuthoritySolver.computeHardstopChassisAssistRadPerSec(
            Math.toRadians(-150.0), config);
    double expectedMag = Math.toRadians(30.0) * config.assistGainPerSec();
    assertEquals(expectedMag, nearMax, 1e-6);
    assertEquals(-expectedMag, nearMin, 1e-6);
  }

  @Test
  void hardstopAssistSaturatesAndPreservesTotalAngularAuthority() {
    TurretChassisAuthoritySolver solver = new TurretChassisAuthoritySolver(1.25, 2.5, 0.5);
    AuthoritySolution base =
        solver.solve(
            new Translation2d(1.0, 1.0),
            new Translation2d(0.0, 1.5),
            new Translation2d(),
            0.0,
            new Translation2d(),
            0.0,
            new Translation2d(4.0, 1.0),
            0.6);
    HardstopAssistConfig config =
        new HardstopAssistConfig(-Math.PI, Math.PI, Math.toRadians(60.0), 5.0, 1.8);
    AuthoritySolution assisted = solver.applyHardstopAssist(base, Math.toRadians(175.0), config);

    assertTrue(
        assisted.chassisOmegaFeedforwardRadPerSec() > base.chassisOmegaFeedforwardRadPerSec());
    assertEquals(
        base.totalRequiredOmegaRadPerSec(),
        assisted.chassisOmegaFeedforwardRadPerSec() + assisted.turretOmegaFeedforwardRadPerSec(),
        1e-9);
  }

  @Test
  void geometricHeadingToleranceMatchesAtan2AndClampsAtExtremeRanges() {
    double tolMeters = 0.25;
    double at3m = ShotReadinessGate.computeGeometricHeadingToleranceDeg(tolMeters, 3.0, 1.5, 12.0);
    assertEquals(Math.toDegrees(Math.atan2(tolMeters, 3.0)), at3m, 1e-9);

    double veryClose =
        ShotReadinessGate.computeGeometricHeadingToleranceDeg(tolMeters, 0.2, 1.5, 12.0);
    double veryFar =
        ShotReadinessGate.computeGeometricHeadingToleranceDeg(tolMeters, 25.0, 1.5, 12.0);
    assertEquals(12.0, veryClose, 1e-9);
    assertEquals(1.5, veryFar, 1e-9);
  }

  @Test
  void funnelClearanceParabolaPassesThroughBothClearanceLipAndTargetCenter() {
    double dist = 3.0;
    double z0 = 0.50;
    double zTarget = 1.83;
    double lipRadius = 0.50;
    double zLip = 2.15;

    Optional<FunnelClearanceSolution> opt =
        FunnelClearanceParabolaSolver.calculateShotFromFunnelClearance(
            dist, z0, zTarget, lipRadius, zLip);
    assertTrue(opt.isPresent());
    FunnelClearanceSolution sol = opt.orElseThrow();

    double g = FunnelClearanceParabolaSolver.DEFAULT_GRAVITY_MPS2;
    double tLip = (dist - lipRadius) / sol.horizontalVelocityMps();
    double zAtLip = z0 + sol.verticalVelocityMps() * tLip - 0.5 * g * tLip * tLip;
    double tTarget = dist / sol.horizontalVelocityMps();
    double zAtTarget = z0 + sol.verticalVelocityMps() * tTarget - 0.5 * g * tTarget * tTarget;

    assertEquals(zLip, zAtLip, 1e-6);
    assertEquals(zTarget, zAtTarget, 1e-6);
    assertEquals(tTarget, sol.timeOfFlightSec(), 1e-9);
    assertTrue(sol.entryAngleRad() < 0.0, "Projectile should descend into the Hub funnel");
    assertTrue(sol.apexHeightMeters() >= zLip);
  }

  @Test
  void funnelClearanceParabolaReturnsEmptyWhenClearancePointIsBelowTargetChord() {
    Optional<FunnelClearanceSolution> opt =
        FunnelClearanceParabolaSolver.calculateShotFromFunnelClearance(3.0, 0.50, 1.83, 0.50, 1.50);
    assertTrue(opt.isEmpty());
  }
}
