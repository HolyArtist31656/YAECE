// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;

/**
 * Regression test enforcing exact welded FRC field dimensions ({@code 16.540480 m} length x {@code
 * 8.069580 m} width; 54 ft 3.2 in x 26 ft 5.7 in) and exact Red/Blue transform symmetry across
 * {@link FieldType}, {@link FieldFrame}, {@link FieldMirroring}, and all shipped {@link
 * SeasonConfig} resources.
 */
final class WeldedFieldSymmetryRegressionTest {
  private static final double WELDED_LENGTH_METERS = 16.540480;
  private static final double WELDED_WIDTH_METERS = 8.069580;
  private static final double WELDED_HALF_LENGTH_METERS = WELDED_LENGTH_METERS / 2.0;
  private static final double WELDED_HALF_WIDTH_METERS = WELDED_WIDTH_METERS / 2.0;
  private static final double EPS = 1e-12;
  private static final double GEOMETRY_EPS = 1e-9;

  private static final List<String> SHIPPED_SEASON_RESOURCES =
      List.of(
          "/yaece/seasons/season_2026_rebuilt.json", "/yaece/seasons/sample_2027_template.json");

  @Test
  void weldedFieldTypeAndShippedSeasonsMatchExactImperialToMetricDimensions() {
    // Official welded perimeter: 54 ft 3.2 in (651.2 in) x 26 ft 5.7 in (317.7 in).
    assertEquals(651.2 * 0.0254, WELDED_LENGTH_METERS, EPS);
    assertEquals(317.7 * 0.0254, WELDED_WIDTH_METERS, EPS);

    assertEquals(WELDED_LENGTH_METERS, FieldType.WELDED.nominalLengthMeters(), EPS);
    assertEquals(WELDED_WIDTH_METERS, FieldType.WELDED.nominalWidthMeters(), EPS);

    // Guard against regression back to rounded 16.54 x 8.07 m or 2023/2024 8.21 m width.
    assertNotEquals(16.54, FieldType.WELDED.nominalLengthMeters());
    assertNotEquals(8.07, FieldType.WELDED.nominalWidthMeters());
    assertNotEquals(8.21, FieldType.WELDED.nominalWidthMeters());

    for (String resource : SHIPPED_SEASON_RESOURCES) {
      SeasonConfig season = SeasonConfig.fromClasspathResource(resource);
      assertEquals(WELDED_LENGTH_METERS, season.fieldLengthMeters(), EPS, resource);
      assertEquals(WELDED_WIDTH_METERS, season.fieldWidthMeters(), EPS, resource);
    }
  }

  @Test
  void weldedCornersCenterAndWallDistancesPreserveExactRedBlueTransformSymmetry() {
    FieldFrame legacy = FieldFrame.LEGACY_BLUE_CORNER;

    // Exact corner and midpoint mapping between LEGACY_BLUE_CORNER and CENTER frames.
    Translation2d blueCornerCenter =
        legacy.toCenter(new Translation2d(0.0, 0.0), WELDED_LENGTH_METERS, WELDED_WIDTH_METERS);
    Translation2d redCornerCenter =
        legacy.toCenter(
            new Translation2d(WELDED_LENGTH_METERS, WELDED_WIDTH_METERS),
            WELDED_LENGTH_METERS,
            WELDED_WIDTH_METERS);
    Translation2d fieldCenter =
        legacy.toCenter(
            new Translation2d(WELDED_HALF_LENGTH_METERS, WELDED_HALF_WIDTH_METERS),
            WELDED_LENGTH_METERS,
            WELDED_WIDTH_METERS);

    assertEquals(WELDED_HALF_LENGTH_METERS, blueCornerCenter.getX(), EPS);
    assertEquals(WELDED_HALF_WIDTH_METERS, blueCornerCenter.getY(), EPS);
    assertEquals(-WELDED_HALF_LENGTH_METERS, redCornerCenter.getX(), EPS);
    assertEquals(-WELDED_HALF_WIDTH_METERS, redCornerCenter.getY(), EPS);
    assertEquals(0.0, fieldCenter.getX(), EPS);
    assertEquals(0.0, fieldCenter.getY(), EPS);

    // Sample welded Blue-corner poses including exact walls, corners, center, and off-axis spots.
    double[][] sampleLegacyPoses = {
      {0.0, 0.0, 0.0},
      {WELDED_LENGTH_METERS, WELDED_WIDTH_METERS, 180.0},
      {WELDED_HALF_LENGTH_METERS, WELDED_HALF_WIDTH_METERS, 90.0},
      {4.625, 4.03479, 0.0},
      {1.14, 3.746, 35.0},
      {12.51048, 1.28, -125.0}
    };

    for (double[] sample : sampleLegacyPoses) {
      double lx = sample[0];
      double ly = sample[1];
      double headingRad = Math.toRadians(sample[2]);

      Pose2d legacyBlue = new Pose2d(lx, ly, Rotation2d.fromRadians(headingRad));
      Pose2d centerBlue = legacy.toCenter(legacyBlue, WELDED_LENGTH_METERS, WELDED_WIDTH_METERS);
      Pose3d centerBlue3d =
          legacy.toCenter(
              new Pose3d(lx, ly, 1.829, new Rotation3d(0.05, -0.1, headingRad)),
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS);

      // 1) ROTATIONAL_180: (L - x, W - y, heading + pi) in legacy frame == (-x_c, -y_c, h_c + pi).
      Pose2d expectedRotRed =
          legacy.toCenter(
              new Pose2d(
                  WELDED_LENGTH_METERS - lx,
                  WELDED_WIDTH_METERS - ly,
                  Rotation2d.fromRadians(headingRad + Math.PI)),
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS);
      Pose2d actualRotRed =
          FieldMirroring.mirror(
              centerBlue,
              AllianceSide.RED,
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS,
              FieldMirrorMode.ROTATIONAL_180);
      Pose3d actualRotRed3d =
          FieldMirroring.mirror(
              centerBlue3d,
              AllianceSide.RED,
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS,
              FieldMirrorMode.ROTATIONAL_180);

      assertPoseEquals(expectedRotRed, actualRotRed);
      assertPoseEquals(expectedRotRed, actualRotRed3d.toPose2d());
      assertEquals(1.829, actualRotRed3d.getZ(), EPS);

      // Exact midpoint symmetry around (0, 0) in CENTER frame and wall distance invariance.
      assertEquals(0.0, 0.5 * (centerBlue.getX() + actualRotRed.getX()), EPS);
      assertEquals(0.0, 0.5 * (centerBlue.getY() + actualRotRed.getY()), EPS);
      double distToBlueWall = WELDED_HALF_LENGTH_METERS - centerBlue.getX();
      double distToRedWall = actualRotRed.getX() - (-WELDED_HALF_LENGTH_METERS);
      assertEquals(distToBlueWall, distToRedWall, EPS);

      // Involutive round-trip: mirroring RED again returns exact BLUE pose.
      Pose2d rotRoundTrip =
          FieldMirroring.mirror(
              actualRotRed,
              AllianceSide.RED,
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS,
              FieldMirrorMode.ROTATIONAL_180);
      assertPoseEquals(centerBlue, rotRoundTrip);

      // 2) REFLECTION_X: (L - x, y, pi - heading) in legacy frame == (-x_c, y_c, pi - h_c).
      Pose2d expectedRefRed =
          legacy.toCenter(
              new Pose2d(
                  WELDED_LENGTH_METERS - lx, ly, Rotation2d.fromRadians(Math.PI - headingRad)),
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS);
      Pose2d actualRefRed =
          FieldMirroring.mirror(
              centerBlue,
              AllianceSide.RED,
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS,
              FieldMirrorMode.REFLECTION_X);
      assertPoseEquals(expectedRefRed, actualRefRed);
      assertEquals(0.0, 0.5 * (centerBlue.getX() + actualRefRed.getX()), EPS);
      assertEquals(centerBlue.getY(), actualRefRed.getY(), EPS);

      Pose2d refRoundTrip =
          FieldMirroring.mirror(
              actualRefRed,
              AllianceSide.RED,
              WELDED_LENGTH_METERS,
              WELDED_WIDTH_METERS,
              FieldMirrorMode.REFLECTION_X);
      assertPoseEquals(centerBlue, refRoundTrip);
    }
  }

  @Test
  void shippedSeasonsPreserveExactWeldedBoundsAndRedBlueSymmetryAcrossAllFeatures() {
    for (String resource : SHIPPED_SEASON_RESOURCES) {
      SeasonConfig season = SeasonConfig.fromClasspathResource(resource);
      assertEquals(FieldMirrorMode.ROTATIONAL_180, season.mirrorMode(), resource);

      // Exact corner bounds check for 16.540480 x 8.069580 m welded perimeter.
      for (double sx : new double[] {-1.0, 1.0}) {
        for (double sy : new double[] {-1.0, 1.0}) {
          assertTrue(
              season.isWithinFieldBounds(
                  new Translation2d(sx * WELDED_HALF_LENGTH_METERS, sy * WELDED_HALF_WIDTH_METERS),
                  0.0));
          assertFalse(
              season.isWithinFieldBounds(
                  new Translation2d(
                      sx * (WELDED_HALF_LENGTH_METERS + 1e-6), sy * WELDED_HALF_WIDTH_METERS),
                  0.0));
          assertFalse(
              season.isWithinFieldBounds(
                  new Translation2d(
                      sx * WELDED_HALF_LENGTH_METERS, sy * (WELDED_HALF_WIDTH_METERS + 1e-6)),
                  0.0));
        }
      }

      // Every scoring site, approach pose, and staging pose has exact Red/Blue symmetry.
      for (ScoringSiteSpec site : season.scoringSites()) {
        Pose3d bluePose = season.resolveSitePose(site, AllianceSide.BLUE);
        Pose3d redPose = season.resolveSitePose(site, AllianceSide.RED);
        assertRotational180Pair(bluePose.toPose2d(), redPose.toPose2d());
        assertEquals(bluePose.getZ(), redPose.getZ(), GEOMETRY_EPS);
        assertTrue(season.isWithinFieldBounds(bluePose.toPose2d().getTranslation(), 0.0));
        assertTrue(season.isWithinFieldBounds(redPose.toPose2d().getTranslation(), 0.0));

        Pose3d blueApproach = season.resolveSiteApproachPose(site, AllianceSide.BLUE);
        Pose3d redApproach = season.resolveSiteApproachPose(site, AllianceSide.RED);
        assertRotational180Pair(blueApproach.toPose2d(), redApproach.toPose2d());
        assertEquals(blueApproach.getZ(), redApproach.getZ(), GEOMETRY_EPS);

        Pose2d blueStage = season.resolveSiteStagingPose(site, AllianceSide.BLUE);
        Pose2d redStage = season.resolveSiteStagingPose(site, AllianceSide.RED);
        assertRotational180Pair(blueStage, redStage);
      }

      // Every obstacle, restricted zone, and defense zone stays inside welded perimeter and mirrors
      // symmetrically across alliances.
      for (StaticObstacleSpec obs : season.staticObstacles()) {
        assertPolygonRedBlueSymmetry(
            season,
            season.resolvedObstaclePolygon(obs, AllianceSide.BLUE),
            season.resolvedObstaclePolygon(obs, AllianceSide.RED));
      }
      for (RestrictedZoneSpec zone : season.restrictedZones()) {
        assertPolygonRedBlueSymmetry(
            season,
            season.resolvedZonePolygon(zone, AllianceSide.BLUE),
            season.resolvedZonePolygon(zone, AllianceSide.RED));
      }
      for (DefenseZoneSpec dz : season.defenseDefaults().defenseZones()) {
        assertPolygonRedBlueSymmetry(
            season,
            season.resolvedDefenseZonePolygon(dz, AllianceSide.BLUE),
            season.resolvedDefenseZonePolygon(dz, AllianceSide.RED));
        Pose2d blueAnchor =
            dz.anchorPoseFor(
                AllianceSide.BLUE, WELDED_LENGTH_METERS, WELDED_WIDTH_METERS, season.mirrorMode());
        Pose2d redAnchor =
            dz.anchorPoseFor(
                AllianceSide.RED, WELDED_LENGTH_METERS, WELDED_WIDTH_METERS, season.mirrorMode());
        assertRotational180Pair(blueAnchor, redAnchor);
      }
    }
  }

  private static void assertPolygonRedBlueSymmetry(
      SeasonConfig season, List<Translation2d> blueVertices, List<Translation2d> redVertices) {
    assertEquals(blueVertices.size(), redVertices.size());
    for (int i = 0; i < blueVertices.size(); i++) {
      Translation2d b = blueVertices.get(i);
      Translation2d r = redVertices.get(i);
      assertTrue(season.isWithinFieldBounds(b, 0.0), "Blue vertex out of welded bounds: " + b);
      assertTrue(season.isWithinFieldBounds(r, 0.0), "Red vertex out of welded bounds: " + r);
      assertEquals(-b.getX(), r.getX(), GEOMETRY_EPS);
      assertEquals(-b.getY(), r.getY(), GEOMETRY_EPS);
    }
  }

  private static void assertRotational180Pair(Pose2d blue, Pose2d red) {
    assertEquals(-blue.getX(), red.getX(), GEOMETRY_EPS);
    assertEquals(-blue.getY(), red.getY(), GEOMETRY_EPS);
    Rotation2d expectedRedHeading = blue.getRotation().plus(Rotation2d.fromRadians(Math.PI));
    assertEquals(0.0, expectedRedHeading.minus(red.getRotation()).getRadians(), 1e-6);
  }

  private static void assertPoseEquals(Pose2d expected, Pose2d actual) {
    assertEquals(expected.getX(), actual.getX(), GEOMETRY_EPS);
    assertEquals(expected.getY(), actual.getY(), GEOMETRY_EPS);
    assertEquals(0.0, expected.getRotation().minus(actual.getRotation()).getRadians(), 1e-6);
  }
}
