// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;

/** Tests for {@link FieldFrame} conversion and for how {@link SeasonConfig} loads each frame. */
class FieldFrameTest {
  private static final double FIELD_L = 16.54;
  private static final double FIELD_W = 8.07;
  private static final double EPS = 1e-9;
  private static final String REBUILT = "/yaece/seasons/season_2026_rebuilt.json";
  private static final String LEGACY_MARKER = "  \"fieldFrame\": \"LEGACY_BLUE_CORNER\",\n";

  /** The same field twice: once in Blue-corner numbers and once in center-origin numbers. */
  private static final String SEASON_FORMAT =
      """
      {
        "schemaVersion": 1,
        "seasonName": "FRAME_TEST",
        "fieldLengthMeters": 16.54,
        "fieldWidthMeters": 8.07,
        %s
        "mirrorMode": "%s",
        "maxTotalHeldGamePieces": 1,
        "gamePieces": [
          {
            "id": "ball",
            "visionClassId": 0,
            "dimensionsMeters": [0.2, 0.2, 0.2],
            "restHeightMeters": 0.1,
            "symmetry": "SPHERICAL",
            "maxHeldSimultaneously": 1
          }
        ],
        "scoringSites": [
          {
            "id": "goal",
            "pose3d": %s,
            "approachOffsetMeters": [0.75, 0.2, -1.45, 0.0, 0.0, 0.5],
            "acceptedPieces": ["ball"],
            "points": 4.0,
            "stagingHoldPose2d": %s
          }
        ],
        "staticObstacles": [{"id": "post", "polygon2d": %s}],
        "restrictedZones": [
          {"id": "zone", "ruleType": "HARD_NO_ENTRY", "polygon2d": %s}
        ],
        "defenseDefaults": {
          "defenseZones": [{"id": "choke", "polygon2d": %s, "anchorPose2d": %s}]
        }
      }
      """;

  private static String legacySeason(String frameLine, FieldMirrorMode mode) {
    return SEASON_FORMAT.formatted(
        frameLine,
        mode,
        "[1.85, 5.50, 1.45, 0.0, 0.3, 0.25]",
        "[3.35, 5.50, 2.0]",
        "[[4.5, 3.7], [5.1, 3.7], [5.1, 4.37], [4.5, 4.37]]",
        "[[14.2, 2.5], [16.54, 2.5], [16.54, 8.07]]",
        "[[9.0, 4.8], [11.5, 4.8], [11.5, 7.6], [9.0, 7.6]]",
        "[10.25, 6.2, 1.5707963267948966]");
  }

  private static String centeredSeason(FieldMirrorMode mode) {
    return SEASON_FORMAT.formatted(
        "\"fieldFrame\": \"CENTER\",",
        mode,
        "[6.42, -1.465, 1.45, 0.0, 0.3, -2.891592653589793]",
        "[4.92, -1.465, -1.1415926535897931]",
        "[[3.77, 0.335], [3.17, 0.335], [3.17, -0.335], [3.77, -0.335]]",
        "[[-5.93, 1.535], [-8.27, 1.535], [-8.27, -4.035]]",
        "[[-0.73, -0.765], [-3.23, -0.765], [-3.23, -3.565], [-0.73, -3.565]]",
        "[-1.98, -2.165, -1.5707963267948966]");
  }

  @Test
  void legacyFileAndCenteredEquivalentLoadToTheSameConfig() {
    for (FieldMirrorMode mode : FieldMirrorMode.values()) {
      SeasonConfig centered = SeasonConfig.fromJsonString(centeredSeason(mode));
      assertSameGeometry(centered, SeasonConfig.fromJsonString(legacySeason("", mode)));
      assertSameGeometry(
          centered,
          SeasonConfig.fromJsonString(
              legacySeason("\"fieldFrame\": \"LEGACY_BLUE_CORNER\",", mode)));
    }
  }

  @Test
  void centeredFileIsTakenAsWritten() {
    SeasonConfig centered =
        SeasonConfig.fromJsonString(centeredSeason(FieldMirrorMode.ROTATIONAL_180));
    Pose3d goal = centered.findScoringSite("goal").orElseThrow().bluePose3d();
    assertEquals(6.42, goal.getX());
    assertEquals(-1.465, goal.getY());
    assertEquals(
        List.of(
            new Translation2d(-5.93, 1.535),
            new Translation2d(-8.27, 1.535),
            new Translation2d(-8.27, -4.035)),
        centered.findRestrictedZone("zone").orElseThrow().blueVertices());
  }

  @Test
  void shippedRebuiltSeasonLoadsTheSameWithAndWithoutItsLegacyMarker() throws IOException {
    String marked;
    try (InputStream in = FieldFrameTest.class.getResourceAsStream(REBUILT)) {
      marked = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }
    assertTrue(marked.contains(LEGACY_MARKER));
    SeasonConfig season = SeasonConfig.fromClasspathResource(REBUILT);
    assertSameGeometry(season, SeasonConfig.fromJsonString(marked.replace(LEGACY_MARKER, "")));

    ScoringSiteSpec hub = season.findScoringSite("alliance_hub_close").orElseThrow();
    assertPose(3.64524, 0.0, Math.PI, hub.bluePose3d().toPose2d());
    // The robot scores between the Hub and the Blue wall, facing the Red wall.
    assertPose(
        5.49524, 0.0, Math.PI, season.resolveSiteApproachPose(hub, AllianceSide.BLUE).toPose2d());
    assertPose(
        -5.49524, 0.0, 0.0, season.resolveSiteApproachPose(hub, AllianceSide.RED).toPose2d());
    assertPose(5.87024, 0.0, Math.PI, season.resolveSiteStagingPose(hub, AllianceSide.BLUE));
  }

  @Test
  void convertedRectanglesKeepOrderedExtentsOnTheirPhysicalSide() {
    SeasonConfig season = SeasonConfig.fromClasspathResource(REBUILT);
    assertExtents(
        season.findRestrictedZone("auto_opponent_side_g403").orElseThrow().blueVertices(),
        new double[] {-8.27024, 0.0, -4.03479, 4.03479});
    assertExtents(
        season.findStaticObstacle("blue_tower_structure").orElseThrow().blueVertices(),
        new double[] {7.13024, 8.27024, -0.33621, 0.91379});
    assertExtents(
        season.findStaticObstacle("red_trench_pillar_north").orElseThrow().blueVertices(),
        new double[] {-4.24024, -3.05024, -2.75479, -2.45479});
    for (StaticObstacleSpec obs : season.staticObstacles()) {
      double side = obs.id().startsWith("blue") ? 1.0 : -1.0;
      for (Translation2d v : obs.blueVertices()) {
        assertTrue(side * v.getX() > 0.0, obs.id() + " is on the wrong side: " + v);
      }
    }
  }

  @Test
  void shippedSeasonsHaveTheExactWeldedFieldSize() {
    // 54 ft 3.2 in by 26 ft 5.7 in.
    assertEquals(651.2 * 0.0254, FieldType.WELDED.nominalLengthMeters(), EPS);
    assertEquals(317.7 * 0.0254, FieldType.WELDED.nominalWidthMeters(), EPS);
    for (String file : List.of(REBUILT, "/yaece/seasons/sample_2027_template.json")) {
      SeasonConfig season = SeasonConfig.fromClasspathResource(file);
      assertEquals(FieldType.WELDED.nominalLengthMeters(), season.fieldLengthMeters());
      assertEquals(FieldType.WELDED.nominalWidthMeters(), season.fieldWidthMeters());
    }
  }

  @Test
  void rebuiltRedSideIsTheExactMirrorOfTheBlueSide() {
    SeasonConfig season = SeasonConfig.fromClasspathResource(REBUILT);
    Map<String, List<Translation2d>> shapes = new HashMap<>();
    season.staticObstacles().forEach(o -> shapes.put(o.id(), o.blueVertices()));
    season.restrictedZones().forEach(z -> shapes.put(z.id(), z.blueVertices()));
    int pairs = 0;
    for (Map.Entry<String, List<Translation2d>> shape : shapes.entrySet()) {
      if (!shape.getKey().startsWith("blue_")) {
        continue;
      }
      double[] blue = extents(shape.getValue());
      String sameSide = shape.getKey().replace("blue_", "red_");
      String otherSide =
          sameSide.contains("north")
              ? sameSide.replace("north", "south")
              : sameSide.replace("south", "north");
      // The field looks the same after a half turn. Without the Towers, which stand off the middle
      // of their walls, it also looks the same after a reflection.
      if (!shape.getKey().equals("blue_tower_structure")) {
        assertExtents(shapes.get(sameSide), new double[] {-blue[1], -blue[0], blue[2], blue[3]});
      }
      assertExtents(shapes.get(otherSide), new double[] {-blue[1], -blue[0], -blue[3], -blue[2]});
      pairs++;
    }
    assertEquals(8, pairs);
  }

  @Test
  void rebuiltTowersStandAtTheirAprilTags() {
    SeasonConfig season = SeasonConfig.fromClasspathResource(REBUILT);
    double[] blue =
        extents(season.findStaticObstacle("blue_tower_structure").orElseThrow().blueVertices());
    double[] red =
        extents(season.findStaticObstacle("red_tower_structure").orElseThrow().blueVertices());
    double blueY = 0.5 * (blue[2] + blue[3]);
    double redY = 0.5 * (red[2] + red[3]);
    // Blue-corner y = 3.746 m and 8.06958 - 3.746 = 4.32358 m.
    assertEquals(0.5 * season.fieldWidthMeters() - 3.746, blueY, EPS);
    assertEquals(0.5 * season.fieldWidthMeters() - 4.32358, redY, EPS);
    assertEquals(-blueY, redY, EPS);
    // Y of tags 31 (Blue) and 15 (Red) in FIRST's 2026 welded table, in inches from the center. The
    // two offsets differ by 0.28 mm, so a symmetric field cannot match both exactly.
    assertEquals(11.369582677165 * 0.0254, blueY, 3e-4);
    assertEquals(-11.380417322835 * 0.0254, redY, 3e-4);

    // The endgame zone is around the Red Tower: 0.46 m on both sides and 0.5 m in front.
    assertExtents(
        season.findRestrictedZone("opponent_tower_endgame_g420").orElseThrow().blueVertices(),
        new double[] {red[0], red[1] + 0.5, red[2] - 0.46, red[3] + 0.46});
  }

  @Test
  void legacyConversionIsItsOwnInverseAndNormalizesHeadings() {
    FieldFrame legacy = FieldFrame.LEGACY_BLUE_CORNER;
    for (int deg = -720; deg <= 720; deg += 45) {
      double heading = Math.toRadians(deg);
      Pose2d pose = new Pose2d(1.2, 7.3, Rotation2d.fromRadians(heading));
      Pose2d converted = legacy.toCenter(pose, FIELD_L, FIELD_W);
      assertPose(7.07, -3.265, heading + Math.PI, converted);
      assertTrue(Math.abs(converted.getRotation().getRadians()) <= Math.PI);
      assertPose(1.2, 7.3, heading, legacy.toCenter(converted, FIELD_L, FIELD_W));

      Pose3d pose3d = new Pose3d(1.2, 7.3, 0.4, new Rotation3d(0.1, -0.2, heading));
      Pose3d converted3d = legacy.toCenter(pose3d, FIELD_L, FIELD_W);
      assertPose(7.07, -3.265, heading + Math.PI, converted3d.toPose2d());
      assertEquals(0.4, converted3d.getZ());
      assertEquals(0.1, converted3d.getRotation().getX(), EPS);
      assertEquals(-0.2, converted3d.getRotation().getY(), EPS);
      assertTrue(Math.abs(converted3d.getRotation().getZ()) <= Math.PI);
    }
    Pose2d centered = new Pose2d(-3.0, -2.0, Rotation2d.fromDegrees(20.0));
    assertSame(centered, FieldFrame.CENTER.toCenter(centered, FIELD_L, FIELD_W));
  }

  @Test
  void boundsAcceptAllCornersAndRejectPointsJustOutside() {
    SeasonConfig season = SeasonConfig.fromClasspathResource(REBUILT);
    double halfL = season.fieldLengthMeters() / 2.0;
    double halfW = season.fieldWidthMeters() / 2.0;
    for (double sx : new double[] {-1.0, 1.0}) {
      for (double sy : new double[] {-1.0, 1.0}) {
        assertTrue(season.isWithinFieldBounds(new Translation2d(sx * halfL, sy * halfW), 0.0));
        assertFalse(
            season.isWithinFieldBounds(new Translation2d(sx * (halfL + 1e-6), sy * halfW), 0.0));
        assertFalse(
            season.isWithinFieldBounds(new Translation2d(sx * halfL, sy * (halfW + 1e-6)), 0.0));
        assertTrue(
            season.isWithinFieldBounds(
                new Translation2d(sx * (halfL + 0.29), sy * (halfW + 0.29)), 0.3));
        assertFalse(
            season.isWithinFieldBounds(new Translation2d(sx * (halfL + 0.31), sy * halfW), 0.3));
      }
    }
    assertFalse(season.isWithinFieldBounds(new Translation2d(Double.NaN, 0.0), 0.3));
  }

  @Test
  void canonicalNameMapsTheNamesOfTheOtherYassLibraries() {
    assertEquals("CENTER", FieldFrame.canonicalName("CENTER"));
    assertEquals("CENTER", FieldFrame.canonicalName("CENTER_RED"));
    assertEquals("LEGACY_BLUE_CORNER", FieldFrame.canonicalName("LEGACY_BLUE_CORNER"));
    assertEquals("LEGACY_BLUE_CORNER", FieldFrame.canonicalName("BLUE"));
    assertEquals("LEGACY_BLUE_CORNER", FieldFrame.canonicalName("BLUE_WALL"));
    // Unknown names and other spellings stay as written, so the loader still rejects them.
    assertEquals("RED_CORNER", FieldFrame.canonicalName("RED_CORNER"));
    assertEquals("center_red", FieldFrame.canonicalName("center_red"));
    assertThrows(NullPointerException.class, () -> FieldFrame.canonicalName(null));
  }

  @Test
  void seasonFilesLoadWithTheFrameNamesOfTheOtherYassLibraries() {
    for (FieldMirrorMode mode : FieldMirrorMode.values()) {
      SeasonConfig centered = SeasonConfig.fromJsonString(centeredSeason(mode));
      assertSameGeometry(
          centered,
          SeasonConfig.fromJsonString(
              centeredSeason(mode)
                  .replace("\"fieldFrame\": \"CENTER\",", "\"fieldFrame\": \"CENTER_RED\",")));
      for (String blueName : List.of("BLUE", "BLUE_WALL")) {
        assertSameGeometry(
            centered,
            SeasonConfig.fromJsonString(
                legacySeason("\"fieldFrame\": \"" + blueName + "\",", mode)));
      }
    }
    SeasonConfigException lowerCase =
        assertThrows(
            SeasonConfigException.class,
            () ->
                SeasonConfig.fromJsonString(
                    legacySeason("\"fieldFrame\": \"center_red\",", FieldMirrorMode.NONE)));
    assertTrue(lowerCase.getMessage().contains("root.fieldFrame"));
  }

  @Test
  void rejectsUnknownFrameAndBlueCornerNumbersMarkedAsCentered() {
    SeasonConfigException unknown =
        assertThrows(
            SeasonConfigException.class,
            () ->
                SeasonConfig.fromJsonString(
                    legacySeason("\"fieldFrame\": \"RED_CORNER\",", FieldMirrorMode.NONE)));
    assertTrue(unknown.getMessage().contains("root.fieldFrame"));

    // y = 5.50 is on a field that starts in the corner, but outside one centered on (0, 0).
    SeasonConfigException wrongFrame =
        assertThrows(
            SeasonConfigException.class,
            () ->
                SeasonConfig.fromJsonString(
                    legacySeason("\"fieldFrame\": \"CENTER\",", FieldMirrorMode.NONE)));
    assertTrue(wrongFrame.getMessage().contains("outside bounds"));
  }

  private static void assertSameGeometry(SeasonConfig expected, SeasonConfig actual) {
    assertEquals(expected.fieldLengthMeters(), actual.fieldLengthMeters());
    assertEquals(expected.fieldWidthMeters(), actual.fieldWidthMeters());
    assertEquals(expected.mirrorMode(), actual.mirrorMode());
    assertEquals(expected.gamePieces(), actual.gamePieces());
    assertEquals(expected.scoringSites().size(), actual.scoringSites().size());
    assertEquals(expected.staticObstacles().size(), actual.staticObstacles().size());
    assertEquals(expected.restrictedZones().size(), actual.restrictedZones().size());
    List<DefenseZoneSpec> defense = expected.defenseDefaults().defenseZones();
    assertEquals(defense.size(), actual.defenseDefaults().defenseZones().size());

    for (AllianceSide side : AllianceSide.values()) {
      for (int i = 0; i < expected.scoringSites().size(); i++) {
        ScoringSiteSpec want = expected.scoringSites().get(i);
        ScoringSiteSpec got = actual.scoringSites().get(i);
        assertPose3d(expected.resolveSitePose(want, side), actual.resolveSitePose(got, side));
        assertPose3d(
            expected.resolveSiteApproachPose(want, side),
            actual.resolveSiteApproachPose(got, side));
        assertPose(
            expected.resolveSiteStagingPose(want, side), actual.resolveSiteStagingPose(got, side));
      }
      for (int i = 0; i < expected.staticObstacles().size(); i++) {
        assertVertices(
            expected.resolvedObstaclePolygon(expected.staticObstacles().get(i), side),
            actual.resolvedObstaclePolygon(actual.staticObstacles().get(i), side));
      }
      for (int i = 0; i < expected.restrictedZones().size(); i++) {
        assertVertices(
            expected.resolvedZonePolygon(expected.restrictedZones().get(i), side),
            actual.resolvedZonePolygon(actual.restrictedZones().get(i), side));
      }
      for (int i = 0; i < defense.size(); i++) {
        DefenseZoneSpec got = actual.defenseDefaults().defenseZones().get(i);
        assertVertices(
            expected.resolvedDefenseZonePolygon(defense.get(i), side),
            actual.resolvedDefenseZonePolygon(got, side));
        assertPose(
            defense.get(i).anchorPoseFor(side, FIELD_L, FIELD_W, expected.mirrorMode()),
            got.anchorPoseFor(side, FIELD_L, FIELD_W, actual.mirrorMode()));
      }
    }
  }

  private static void assertVertices(List<Translation2d> expected, List<Translation2d> actual) {
    assertEquals(expected.size(), actual.size());
    for (int i = 0; i < expected.size(); i++) {
      assertEquals(expected.get(i).getX(), actual.get(i).getX(), EPS);
      assertEquals(expected.get(i).getY(), actual.get(i).getY(), EPS);
    }
  }

  private static double[] extents(List<Translation2d> vertices) {
    return new double[] {
      vertices.stream().mapToDouble(Translation2d::getX).min().orElseThrow(),
      vertices.stream().mapToDouble(Translation2d::getX).max().orElseThrow(),
      vertices.stream().mapToDouble(Translation2d::getY).min().orElseThrow(),
      vertices.stream().mapToDouble(Translation2d::getY).max().orElseThrow()
    };
  }

  private static void assertExtents(List<Translation2d> vertices, double[] minMaxXThenY) {
    assertEquals(
        minMaxXThenY[0],
        vertices.stream().mapToDouble(Translation2d::getX).min().orElseThrow(),
        EPS);
    assertEquals(
        minMaxXThenY[1],
        vertices.stream().mapToDouble(Translation2d::getX).max().orElseThrow(),
        EPS);
    assertEquals(
        minMaxXThenY[2],
        vertices.stream().mapToDouble(Translation2d::getY).min().orElseThrow(),
        EPS);
    assertEquals(
        minMaxXThenY[3],
        vertices.stream().mapToDouble(Translation2d::getY).max().orElseThrow(),
        EPS);
  }

  private static void assertPose3d(Pose3d expected, Pose3d actual) {
    assertPose(expected.toPose2d(), actual.toPose2d());
    assertEquals(expected.getZ(), actual.getZ(), EPS);
    assertEquals(expected.getRotation().getX(), actual.getRotation().getX(), EPS);
    assertEquals(expected.getRotation().getY(), actual.getRotation().getY(), EPS);
  }

  private static void assertPose(Pose2d expected, Pose2d actual) {
    assertPose(expected.getX(), expected.getY(), expected.getRotation().getRadians(), actual);
  }

  private static void assertPose(double x, double y, double headingRad, Pose2d actual) {
    assertEquals(x, actual.getX(), EPS);
    assertEquals(y, actual.getY(), EPS);
    assertEquals(
        0.0, actual.getRotation().minus(Rotation2d.fromRadians(headingRad)).getRadians(), 1e-6);
  }
}
