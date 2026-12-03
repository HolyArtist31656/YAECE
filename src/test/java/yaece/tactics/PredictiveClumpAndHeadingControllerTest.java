// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;
import yaece.season.AllianceSide;

class PredictiveClumpAndHeadingControllerTest {

  @Test
  void clumpSelectorPrefersDenseNearbyClumpOverCloserLonePiece() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(4.0, 4.0);
    Translation2d loneBall = new Translation2d(5.5, 4.0);
    List<Translation2d> clump =
        List.of(
            new Translation2d(7.6, 4.0),
            new Translation2d(7.8, 4.2),
            new Translation2d(7.7, 3.8),
            new Translation2d(7.9, 4.0),
            new Translation2d(7.5, 4.1));
    List<Translation2d> all = new java.util.ArrayList<>();
    all.add(loneBall);
    all.addAll(clump);

    Optional<Translation2d> chosen =
        arbiter.selectOptimalClumpTarget(
            ego, 2.0, 0.0, all, List.of(), 20, 1.0, 16.54, 8.21, 0.0, 16.54);
    assertTrue(chosen.isPresent());
    assertTrue(
        chosen.get().getX() > 7.0,
        "Expected selector to prefer 5-ball clump over closer lone ball, got " + chosen.get());
  }

  @Test
  void clumpSelectorCapsYieldByRemainingCapacityAndDiscountsContestedClump() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(4.0, 4.0);
    Translation2d loneBall = new Translation2d(5.2, 4.0);
    Translation2d clumpA = new Translation2d(7.5, 4.0);
    Translation2d clumpB = new Translation2d(7.6, 4.1);
    Translation2d clumpC = new Translation2d(7.7, 3.9);

    // With remainingCapacity=1, clump yield is capped at 1 so closer lone ball wins
    Optional<Translation2d> capOne =
        arbiter.selectOptimalClumpTarget(
            ego,
            0.0,
            0.0,
            List.of(loneBall, clumpA, clumpB, clumpC),
            List.of(),
            1,
            1.0,
            16.54,
            8.21,
            0.0,
            16.54);
    assertTrue(capOne.isPresent());
    assertTrue(capOne.get().getDistance(loneBall) < 0.05);

    // When an opponent is right on top of the clump, uncontested lone ball wins
    arbiter.reset();
    Optional<Translation2d> contested =
        arbiter.selectOptimalClumpTarget(
            ego,
            0.0,
            0.0,
            List.of(loneBall, clumpA, clumpB, clumpC),
            List.of(new Translation2d(7.6, 4.0)),
            20,
            2.0,
            16.54,
            8.21,
            0.0,
            16.54);
    assertTrue(contested.isPresent());
    assertTrue(contested.get().getDistance(loneBall) < 0.05);
  }

  @Test
  void clumpSelectorProjectsRollingPieceForwardUnderFriction() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(2.0, 4.0);
    // Tick 0: ball at x=6.0
    arbiter.selectOptimalClumpTarget(
        ego, 0.0, 0.0, List.of(new Translation2d(6.0, 4.0)), List.of(), 10, 0.00, 16.54, 8.21, 0.0, 16.54);
    // Tick 1 (dt=0.02s): ball rolled +0.04m -> vx = +2.0 m/s
    Optional<Translation2d> predicted =
        arbiter.selectOptimalClumpTarget(
            ego, 0.0, 0.0, List.of(new Translation2d(6.04, 4.0)), List.of(), 10, 0.02, 16.54, 8.21, 0.0, 16.54);
    assertTrue(predicted.isPresent());
    assertTrue(
        predicted.get().getX() > 6.5,
        "Predicted intercept should lead rolling ball forward, got " + predicted.get());
  }

  @Test
  void headingControllerAlignsFrontIntakeToPostCbfTravelAndSwitchesToHubOnScore() {
    EncounterHeadingController controller = new EncounterHeadingController();
    ShootOnTheMoveSolver sotm =
        new ShootOnTheMoveSolver(ShootOnTheMoveSolver.Config.REBUILT_DEFAULT, d -> 0.14 + 0.16 * d);
    Pose2d ego = new Pose2d(3.0, 3.0, new Rotation2d());
    Translation3d hub = new Translation3d(4.62, 4.03, 1.83);

    // During GATHER moving +Y (90 deg), front intake aligns toward +PI/2
    EncounterHeadingController.HeadingCommand gatherCmd =
        controller.compute(
            ego, 0.0, 2.5, 0.0, 0.0, 2.5, EncounterIntent.GATHER, false, hub, null, sotm);
    assertEquals(Math.PI / 2.0, gatherCmd.desiredHeadingRad(), 1e-3);
    assertTrue(gatherCmd.sotmSolution().isEmpty());

    // During SCORE inside shoot zone, controller aims at Hub with SOTM feedforward
    EncounterHeadingController.HeadingCommand scoreCmd =
        controller.compute(
            ego, 0.0, 2.5, 0.0, 0.0, 2.5, EncounterIntent.SCORE, true, hub, null, sotm);
    double expectedHubYaw = Math.atan2(4.03 - 3.0, 4.62 - 3.0);
    assertEquals(expectedHubYaw, scoreCmd.desiredHeadingRad(), 1e-3);
    assertTrue(scoreCmd.sotmSolution().isPresent());
  }

  @Test
  void zoneConstraintEnforcerKeepsBothAlliancesOnOwnSideOfAutoMidline() {
    Translation2d blueClamped =
        ZoneConstraintEnforcer.clampToOwnHalfForAuto(
            new Translation2d(9.5, 4.0), AllianceSide.BLUE, 8.27, 0.45);
    Translation2d redClamped =
        ZoneConstraintEnforcer.clampToOwnHalfForAuto(
            new Translation2d(7.0, 4.0), AllianceSide.RED, 8.27, 0.45);

    assertEquals(7.82, blueClamped.getX(), 1e-6);
    assertEquals(8.72, redClamped.getX(), 1e-6);
  }
}
