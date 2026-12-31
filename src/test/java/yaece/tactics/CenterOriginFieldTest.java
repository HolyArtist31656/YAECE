// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.RobotAffiliation;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;
import yaece.world.HonestZoneVisionFilter;
import yaece.world.HonestZoneVisionFilter.CandidatePiece;
import yaece.world.OpponentPinState;
import yaece.world.PinStatus;
import yaece.world.TrackedRobot;
import yaece.world.WorldSnapshot;

/** Tests on the Red half and in the negative corners of the center-origin field. */
class CenterOriginFieldTest {
  private static final double FIELD_L = 16.54048;
  private static final double FIELD_W = 8.06958;
  private static final double RADIUS = 0.43;
  private static final double[] SIGNS = {-1.0, 1.0};
  private static final SeasonConfig TEMPLATE =
      SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
  private static final SeasonConfig REBUILT =
      SeasonConfig.fromClasspathResource("/yaece/seasons/season_2026_rebuilt.json");

  @Test
  void pathfinderRoutesAcrossTheCenterLineAroundTheCenterTruss() {
    FieldPathfinder pathfinder = new FieldPathfinder(TEMPLATE, RADIUS);
    Translation2d start = new Translation2d(2.4, 0.1);
    Translation2d goal = new Translation2d(-2.4, -0.1);
    FieldPathfinder.PathResult path =
        pathfinder.findPath(start, goal, AllianceSide.BLUE, MatchPeriod.TELEOP, 100.0);

    assertTrue(path.detourRequired());
    assertEquals(goal, path.waypoints().get(path.waypoints().size() - 1));
    assertTrue(path.totalDistanceMeters() < 6.0, "Detour is too long: " + path);
    // center_truss is [-0.47..0.47] x [-0.485..0.485]
    assertPathStaysClear(start, path.waypoints(), 0.47, 0.485);
  }

  @Test
  void pathfinderPassesTheRedTowerOnTheFieldSide() {
    FieldPathfinder pathfinder = new FieldPathfinder(REBUILT, RADIUS);
    // red_tower_structure is [-8.27024..-7.13024] x [-0.91379..0.33621] and touches the Red wall.
    FieldPathfinder.PathResult path =
        pathfinder.findPath(
            new Translation2d(-7.6, -2.0),
            new Translation2d(-7.6, 2.0),
            AllianceSide.BLUE,
            MatchPeriod.TELEOP,
            100.0);

    assertTrue(path.detourRequired());
    assertEquals(3, path.waypoints().size());
    Translation2d first = path.waypoints().get(0);
    Translation2d second = path.waypoints().get(1);
    assertEquals(-7.13024 + RADIUS + 0.08, first.getX(), 1e-9);
    assertEquals(-0.91379 - RADIUS - 0.08, first.getY(), 1e-9);
    assertEquals(-7.13024 + RADIUS + 0.08, second.getX(), 1e-9);
    assertEquals(0.33621 + RADIUS + 0.08, second.getY(), 1e-9);
  }

  @Test
  void laneClearanceClampsToEveryCornerOfTheField() {
    for (double sx : SIGNS) {
      for (double sy : SIGNS) {
        Translation2d outside = new Translation2d(sx * 9.0, sy * 5.0);
        Translation2d clamped =
            LaneClearanceChecker.clampOutsideRestrictedZones(
                outside, outside, TEMPLATE, AllianceSide.BLUE, MatchPeriod.TELEOP, 100.0, RADIUS);
        assertEquals(sx * (FIELD_L / 2.0 - RADIUS), clamped.getX(), 1e-9);
        assertEquals(sy * (FIELD_W / 2.0 - RADIUS), clamped.getY(), 1e-9);
      }
    }
  }

  @Test
  void pinRetreatFromCoincidentRobotsGoesTowardTheBlueWall() {
    DefenseInterceptor interceptor =
        new DefenseInterceptor(TEMPLATE, RobotKinematicsSpec.FRC_SWERVE_DEFAULT);
    Translation2d shared = new Translation2d(-3.0, -2.5);
    TacticalRecommendation rec =
        interceptor.evaluate(
            world(
                shared,
                List.of(robot(4, RobotAffiliation.OPPONENT, shared, 0.0, 0.0)),
                Map.of(4, new OpponentPinState(4, PinStatus.PINNING_ACTIVE, 2.5, 0.0, true, 0.0))),
            AllianceSide.BLUE,
            MatchPeriod.TELEOP,
            100.0,
            DefenseStrategyMode.HIGHEST_THREAT,
            null);
    assertEquals(EncounterIntent.DEFEND_PIN_RETREAT, rec.intent());
    assertTrue(rec.targetPose3d().getX() > shared.getX() + 2.0);
    assertEquals(shared.getY(), rec.targetPose3d().getY(), 1e-9);
  }

  @Test
  void redDefenseIsTheHalfTurnOfBlueDefense() {
    DefenseInterceptor interceptor =
        new DefenseInterceptor(TEMPLATE, RobotKinematicsSpec.FRC_SWERVE_DEFAULT);
    double limitX = FIELD_L / 2.0 - RobotKinematicsSpec.FRC_SWERVE_DEFAULT.bumperRadiusMeters();
    double limitY = FIELD_W / 2.0 - RobotKinematicsSpec.FRC_SWERVE_DEFAULT.bumperRadiusMeters();
    SplittableRandom rng = new SplittableRandom(9590L);
    for (int i = 0; i < 200; i++) {
      Translation2d ego = randomPoint(rng);
      List<TrackedRobot> robots = new ArrayList<>();
      List<TrackedRobot> turned = new ArrayList<>();
      for (int id = 1; id <= 3; id++) {
        RobotAffiliation side = id < 3 ? RobotAffiliation.OPPONENT : RobotAffiliation.ALLY;
        Translation2d at = randomPoint(rng);
        double vx = rng.nextDouble(-3.0, 3.0);
        double vy = rng.nextDouble(-3.0, 3.0);
        robots.add(robot(id, side, at, vx, vy));
        turned.add(robot(id, side, at.unaryMinus(), -vx, -vy));
      }
      DefenseStrategyMode mode =
          i % 2 == 0 ? DefenseStrategyMode.HIGHEST_THREAT : DefenseStrategyMode.ZONE_DEFENSE;
      double remainingSec = i % 3 == 0 ? 20.0 : 90.0;
      Pose3d blue =
          interceptor
              .evaluate(
                  world(ego, robots, Map.of()),
                  AllianceSide.BLUE,
                  MatchPeriod.TELEOP,
                  remainingSec,
                  mode,
                  null)
              .targetPose3d();
      Pose3d red =
          interceptor
              .evaluate(
                  world(ego.unaryMinus(), turned, Map.of()),
                  AllianceSide.RED,
                  MatchPeriod.TELEOP,
                  remainingSec,
                  mode,
                  null)
              .targetPose3d();
      assertEquals(-blue.getX(), red.getX(), 1e-6, "trial " + i);
      assertEquals(-blue.getY(), red.getY(), 1e-6, "trial " + i);
      assertTrue(Math.abs(blue.getX()) <= limitX + 1e-9 && Math.abs(blue.getY()) <= limitY + 1e-9);
    }
  }

  @Test
  void cycleArbiterSkipsPiecesInEveryTightCorner() {
    Translation2d open = new Translation2d(-6.0, -3.0);
    for (double sx : SIGNS) {
      for (double sy : SIGNS) {
        Translation2d corner = new Translation2d(sx * 8.17, sy * 3.935);
        Translation2d ego = new Translation2d(sx * 7.5, sy * 3.3);
        assertEquals(
            Optional.of(open),
            new TacticalCycleArbiter()
                .selectLockedTarget(ego, 0.0, 0.0, List.of(corner, open), 0.0, FIELD_L, FIELD_W));
        assertEquals(
            Optional.empty(),
            new TacticalCycleArbiter()
                .selectOptimalClumpTarget(
                    ego,
                    0.0,
                    0.0,
                    List.of(corner),
                    List.of(),
                    5,
                    0.0,
                    FIELD_L,
                    FIELD_W,
                    -8.27024,
                    8.27024));
      }
    }
  }

  @Test
  void cycleArbiterKeepsTargetsOffTheRedWallAndTheNegativeSideWall() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    double pad = ClumpSelectionConfig.DEFAULT_WALL_APPROACH_CLEARANCE_METERS;
    Translation2d offset =
        arbiter.offsetWallHuggingTarget(new Translation2d(-8.2, -4.0), FIELD_L, FIELD_W);
    assertEquals(-FIELD_L / 2.0 + pad, offset.getX(), 1e-9);
    assertEquals(-FIELD_W / 2.0 + pad, offset.getY(), 1e-9);
    Translation2d inside = new Translation2d(-5.0, -2.0);
    assertEquals(inside, arbiter.offsetWallHuggingTarget(inside, FIELD_L, FIELD_W));

    // A piece rolling at 2 m/s toward the Red wall is predicted to stop 0.20 m before it.
    Translation2d ego = new Translation2d(-3.0, -1.0);
    arbiter.selectOptimalClumpTarget(
        ego,
        0.0,
        0.0,
        List.of(new Translation2d(-7.96, -1.0)),
        List.of(),
        5,
        0.00,
        FIELD_L,
        FIELD_W,
        -8.27024,
        0.0);
    Translation2d predicted =
        arbiter
            .selectOptimalClumpTarget(
                ego,
                0.0,
                0.0,
                List.of(new Translation2d(-8.0, -1.0)),
                List.of(),
                5,
                0.02,
                FIELD_L,
                FIELD_W,
                -8.27024,
                0.0)
            .orElseThrow();
    assertEquals(-FIELD_L / 2.0 + 0.20, predicted.getX(), 1e-9);
  }

  @Test
  void zoneConstraintsKeepBlueOnThePositiveSideAndRedOnTheNegativeSide() {
    Translation2d blueHalf = new Translation2d(3.0, -1.0);
    Translation2d redHalf = new Translation2d(-3.0, -1.0);
    assertEquals(
        blueHalf,
        ZoneConstraintEnforcer.clampToOwnHalfForAuto(blueHalf, AllianceSide.BLUE, 0.0, 0.45));
    assertEquals(
        redHalf,
        ZoneConstraintEnforcer.clampToOwnHalfForAuto(redHalf, AllianceSide.RED, 0.0, 0.45));
    assertEquals(
        new Translation2d(-5.7, -1.0),
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            new Translation2d(-7.0, -1.0), AllianceSide.BLUE, -5.7, 5.7));
    assertEquals(
        new Translation2d(5.7, -1.0),
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            new Translation2d(7.0, -1.0), AllianceSide.RED, -5.7, 5.7));
    assertEquals(
        redHalf,
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            redHalf, AllianceSide.BLUE, -5.7, 5.7));
  }

  @Test
  void endgameClampKeepsTheBumpersOutsideTheZone() {
    double radius = 0.44;
    Translation2d blue =
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            new Translation2d(-7.23, 1.0), AllianceSide.BLUE, -5.73, 5.77, radius);
    assertEquals(-5.73, blue.getX() - radius, 1e-12);
    Translation2d red =
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            new Translation2d(7.23, 1.0), AllianceSide.RED, -5.73, 5.77, radius);
    assertEquals(5.77, red.getX() + radius, 1e-12);
  }

  @Test
  void endgameClampTurnsATargetThatIsNotANumberIntoTheLimit() {
    Translation2d notANumber = new Translation2d(Double.NaN, 1.0);
    assertEquals(
        new Translation2d(-5.7, 1.0),
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            notANumber, AllianceSide.BLUE, -5.7, 5.7));
    assertEquals(
        new Translation2d(5.7, 1.0),
        ZoneConstraintEnforcer.clampOutsideOpponentEndgameZone(
            notANumber, AllianceSide.RED, -5.7, 5.7));
  }

  @Test
  void visionFilterUsesNegativeXAsOpposingZoneAndNegativeYAsNorth() {
    HonestZoneVisionFilter filter = new HonestZoneVisionFilter();
    HonestZoneVisionFilter.FilterResult seen =
        filter.filter(
            0.0,
            0.5,
            -1.5,
            List.of(
                new CandidatePiece(1, -1.0, -2.0, 0.075, 1.0),
                new CandidatePiece(2, -3.02, -2.0, 0.075, 1.0),
                new CandidatePiece(3, 7.5, -3.5, 0.075, 1.0)));
    assertEquals(List.of(1), seen.onboardDetections().stream().map(CandidatePiece::id).toList());
    assertEquals(
        List.of(3), seen.driverStationDetections().stream().map(CandidatePiece::id).toList());
    assertTrue(seen.beliefNeutralNorth() < 180.0);
    assertEquals(180.0, seen.beliefNeutralSouth(), 1e-9);
    assertEquals(
        List.of(new CandidatePiece(-102, 0.0, 1.5, 0.075, 0.25)), seen.syntheticNeutralPriors());

    CandidatePiece northPrior =
        new HonestZoneVisionFilter()
            .filter(0.0, 5.0, 0.0, List.of())
            .syntheticNeutralPriors()
            .get(0);
    assertEquals(new CandidatePiece(-101, 0.0, -1.5, 0.075, 0.25), northPrior);

    // Zone limits in Blue-corner numbers are in the wrong order for this frame.
    assertThrows(
        IllegalArgumentException.class,
        () ->
            new HonestZoneVisionFilter.Config(
                6.0, 24, 12, 5.25, 11.29, 4.035, 4.625, 4.035, 0.75, 180.0, 200.0, 1.1, 0.15, 4.0));
  }

  @Test
  void worldModelTracksPiecesInNegativeCornerAndDropsThemOutsideTheField() {
    FieldWorldModel world = new FieldWorldModel(REBUILT, RADIUS);
    world.updateEgoPose(new Pose3d(-6.0, -3.0, 0.0, new Rotation3d()), 1.0);
    world.addGamePieceObservations(
        List.of(
            GamePieceObservation6DoF.field6DoF(
                0, new Pose3d(-8.1, -3.9, 0.075, new Rotation3d()), 0.95, 1.0),
            GamePieceObservation6DoF.field6DoF(
                0, new Pose3d(-8.7, -3.0, 0.075, new Rotation3d()), 0.95, 1.0),
            GamePieceObservation6DoF.field6DoF(
                0, new Pose3d(-7.0, 4.5, 0.075, new Rotation3d()), 0.95, 1.0)));
    WorldSnapshot snapshot = world.step(1.0);
    assertEquals(1, snapshot.gamePieces().size());
    assertEquals(-8.1, snapshot.gamePieces().get(0).pose3d().getX(), 1e-9);
    assertEquals(-3.9, snapshot.gamePieces().get(0).pose3d().getY(), 1e-9);
  }

  private static void assertPathStaysClear(
      Translation2d start, List<Translation2d> waypoints, double halfX, double halfY) {
    Translation2d from = start;
    for (Translation2d to : waypoints) {
      for (int step = 0; step <= 100; step++) {
        Translation2d p = from.interpolate(to, step / 100.0);
        assertFalse(
            Math.abs(p.getX()) < halfX + RADIUS && Math.abs(p.getY()) < halfY + RADIUS,
            "Path is too close to the obstacle at " + p);
      }
      from = to;
    }
  }

  private static Translation2d randomPoint(SplittableRandom rng) {
    return new Translation2d(rng.nextDouble(-7.8, 7.8), rng.nextDouble(-3.6, 3.6));
  }

  private static WorldSnapshot world(
      Translation2d ego, List<TrackedRobot> robots, Map<Integer, OpponentPinState> pins) {
    return new WorldSnapshot(
        10.0,
        new Pose3d(ego.getX(), ego.getY(), 0.0, new Rotation3d()),
        0.0,
        0.0,
        List.of(),
        robots,
        pins);
  }

  private static TrackedRobot robot(
      int id, RobotAffiliation affiliation, Translation2d at, double vxMps, double vyMps) {
    return new TrackedRobot(
        id,
        affiliation,
        new Pose3d(at.getX(), at.getY(), 0.0, new Rotation3d()),
        vxMps,
        vyMps,
        0.45,
        0.1,
        0.08,
        1.0,
        false,
        10.0);
  }
}
