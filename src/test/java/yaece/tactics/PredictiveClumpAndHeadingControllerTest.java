// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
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
    Translation2d ego = new Translation2d(4.27, 0.105);
    Translation2d loneBall = new Translation2d(2.77, 0.105);
    List<Translation2d> clump =
        List.of(
            new Translation2d(0.67, 0.105),
            new Translation2d(0.47, -0.095),
            new Translation2d(0.57, 0.305),
            new Translation2d(0.37, 0.105),
            new Translation2d(0.77, 0.005));
    List<Translation2d> all = new ArrayList<>();
    all.add(loneBall);
    all.addAll(clump);

    Optional<Translation2d> chosen =
        arbiter.selectOptimalClumpTarget(
            ego, -2.0, 0.0, all, List.of(), 20, 1.0, 16.54, 8.21, -8.27, 8.27);
    assertTrue(chosen.isPresent());
    assertTrue(
        chosen.get().getX() < 1.27,
        "Expected selector to prefer 5-ball clump over closer lone ball, got " + chosen.get());
  }

  @Test
  void clumpSelectorCapsYieldByRemainingCapacityAndDiscountsContestedClump() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(4.27, 0.105);
    Translation2d loneBall = new Translation2d(3.07, 0.105);
    List<Translation2d> candidates =
        List.of(
            loneBall,
            new Translation2d(0.77, 0.105),
            new Translation2d(0.67, 0.005),
            new Translation2d(0.57, 0.205));

    Optional<Translation2d> capOne =
        arbiter.selectOptimalClumpTarget(
            ego, 0.0, 0.0, candidates, List.of(), 1, 1.0, 16.54, 8.21, -8.27, 8.27);
    assertTrue(capOne.isPresent());
    assertTrue(capOne.get().getDistance(loneBall) < 0.05);

    arbiter.reset();
    List<Translation2d> opponentAtClump = List.of(new Translation2d(0.67, 0.105));
    Optional<Translation2d> contested =
        arbiter.selectOptimalClumpTarget(
            ego, 0.0, 0.0, candidates, opponentAtClump, 20, 2.0, 16.54, 8.21, -8.27, 8.27);
    assertTrue(contested.isPresent());
    assertTrue(contested.get().getDistance(loneBall) < 0.05);
  }

  @Test
  void clumpSelectorProjectsRollingPieceForwardUnderFriction() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(6.27, 0.105);
    List<Translation2d> tick0 = List.of(new Translation2d(2.27, 0.105));
    List<Translation2d> tick1 = List.of(new Translation2d(2.23, 0.105));
    arbiter.selectOptimalClumpTarget(
        ego, 0.0, 0.0, tick0, List.of(), 10, 0.00, 16.54, 8.21, -8.27, 8.27);
    Optional<Translation2d> predicted =
        arbiter.selectOptimalClumpTarget(
            ego, 0.0, 0.0, tick1, List.of(), 10, 0.02, 16.54, 8.21, -8.27, 8.27);
    assertTrue(predicted.isPresent());
    assertTrue(
        predicted.get().getX() < 1.77,
        "Predicted intercept should lead rolling ball forward, got " + predicted.get());
  }

  @Test
  void headingControllerAlignsFrontIntakeToPostCbfTravelAndSwitchesToHubOnScore() {
    EncounterHeadingController controller = new EncounterHeadingController();
    ShootOnTheMoveSolver sotm =
        new ShootOnTheMoveSolver(ShootOnTheMoveSolver.Config.REBUILT_DEFAULT, d -> 0.14 + 0.16 * d);
    Pose2d ego = new Pose2d(3.0, 3.0, new Rotation2d());
    Translation3d hub = new Translation3d(4.62, 4.03, 1.83);

    EncounterHeadingController.HeadingCommand gatherCmd =
        controller.compute(
            ego, 0.0, 2.5, 0.0, 0.0, 2.5, EncounterIntent.GATHER, false, hub, null, sotm);
    assertEquals(Math.PI / 2.0, gatherCmd.desiredHeadingRad(), 1e-3);
    assertTrue(gatherCmd.sotmSolution().isEmpty());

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
            new Translation2d(-1.23, 0.035), AllianceSide.BLUE, 0.0, 0.45);
    Translation2d redClamped =
        ZoneConstraintEnforcer.clampToOwnHalfForAuto(
            new Translation2d(1.27, 0.035), AllianceSide.RED, 0.0, 0.45);

    assertEquals(0.45, blueClamped.getX(), 1e-6);
    assertEquals(-0.45, redClamped.getX(), 1e-6);
  }
}
