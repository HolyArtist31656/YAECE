// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import yaece.ballistics.EventBallisticTrim;
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.bridges.CoprocessorLinkWatchdog.LinkState;
import yaece.tactics.QuadraticPickupPlanner;
import yaece.tactics.QuadraticPickupPlanner.QuadraticTrajectory;
import yaece.world.HardwareStampedParams;
import yaece.world.ShadowPoseComparator;
import yaece.world.ShadowPoseComparator.HealthLevel;

final class YaeceEliteFeaturesTest {

  @Test
  void quadraticPickupPlannerAcceptsFreshTrajectoriesAndRejectsStaleOnes() {
    QuadraticPickupPlanner planner = new QuadraticPickupPlanner();
    QuadraticTrajectory traj =
        QuadraticPickupPlanner.fitThroughTarget(
            1L,
            new Translation2d(1.0, 1.0),
            new Translation2d(1.0, 0.0),
            new Translation2d(3.0, 2.0),
            1.0,
            5.0);
    assertEquals(3.0, traj.samplePosition(1.0).getX(), 1e-9);
    assertEquals(2.0, traj.samplePosition(1.0).getY(), 1e-9);

    assertTrue(planner.offer(traj, new Translation2d(1.2, 1.0), new Translation2d(1.1, 0.0)));
    assertFalse(planner.offer(traj, new Translation2d(5.0, 5.0), new Translation2d(1.0, 0.0)));
  }

  @Test
  void coprocessorLinkWatchdogDetectsDropsAndTimeoutFailsafe() {
    CoprocessorLinkWatchdog wd = new CoprocessorLinkWatchdog(0.25, 0.20);
    assertEquals(LinkState.LOCAL_FAILSAFE, wd.evaluate(0.0));
    assertTrue(wd.recordPacket(1, 1.0));
    assertFalse(wd.recordPacket(1, 1.02));
    assertTrue(wd.recordPacket(4, 1.05));
    assertEquals(2L, wd.getDroppedCount());
    assertEquals(LinkState.DEGRADED, wd.evaluate(1.10));
    assertEquals(LinkState.LOCAL_FAILSAFE, wd.evaluate(1.50));
  }

  @Test
  void hardwareStampedParamsAndShadowPoseComparatorFlagMismatches() {
    HardwareStampedParams params =
        new HardwareStampedParams("comp-2027", Map.of("FL", 0.250, "FR", -0.125), 0.001);
    assertTrue(params.validate(Map.of("FL", 0.2504, "FR", -0.1252)).valid());
    assertFalse(params.validate(Map.of("FL", 0.260, "FR", -0.125)).valid());

    ShadowPoseComparator cmp = new ShadowPoseComparator();
    Pose2d fused = new Pose2d(2.0, 2.0, new Rotation2d());
    assertEquals(
        HealthLevel.WARN,
        cmp.compare("cam1", new Pose2d(2.0, 2.0, Rotation2d.fromDegrees(8.0)), fused).level());
    assertEquals(
        HealthLevel.FAIL,
        cmp.compare("cam2", new Pose2d(2.0, 2.0, Rotation2d.fromDegrees(20.0)), fused).level());
  }

  @Test
  void eventBallisticTrimClampsAndScalesConsistently() {
    EventBallisticTrim trim = new EventBallisticTrim();
    trim.setExitVelocityScale(0.90);
    assertEquals(9.0, trim.applyToExitSpeed(10.0), 1e-9);
    assertEquals(1.0 / 0.90, trim.applyToTimeOfFlight(1.0), 1e-9);
  }
}
