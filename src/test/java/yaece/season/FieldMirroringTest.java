// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;

class FieldMirroringTest {
  private static final double FIELD_L = 16.54;
  private static final double FIELD_W = 8.07;
  private static final double EPS = 1e-9;

  @Test
  void rotational180MirrorsPose3dAndIsInvolutive() {
    Pose3d blue =
        new Pose3d(
            new Translation3d(6.27, 2.535, 1.45), new Rotation3d(0.1, -0.2, Math.toRadians(-150)));
    Pose3d red =
        FieldMirroring.mirror(
            blue, AllianceSide.RED, FIELD_L, FIELD_W, FieldMirrorMode.ROTATIONAL_180);

    assertEquals(-6.27, red.getX(), EPS);
    assertEquals(-2.535, red.getY(), EPS);
    assertEquals(1.45, red.getZ(), EPS);

    Pose3d roundTrip =
        FieldMirroring.mirror(
            red, AllianceSide.RED, FIELD_L, FIELD_W, FieldMirrorMode.ROTATIONAL_180);
    assertEquals(blue.getX(), roundTrip.getX(), EPS);
    assertEquals(blue.getY(), roundTrip.getY(), EPS);
    assertEquals(blue.getZ(), roundTrip.getZ(), EPS);
    assertEquals(blue.getRotation().getX(), roundTrip.getRotation().getX(), 1e-6);
    assertEquals(blue.getRotation().getY(), roundTrip.getRotation().getY(), 1e-6);
    assertEquals(blue.getRotation().getZ(), roundTrip.getRotation().getZ(), 1e-6);
  }

  @Test
  void reflectionXMirrorsPose2dAndPreservesY() {
    Pose2d blue = new Pose2d(new Translation2d(5.27, -1.465), Rotation2d.fromDegrees(-135));
    Pose2d red =
        FieldMirroring.mirror(
            blue, AllianceSide.RED, FIELD_L, FIELD_W, FieldMirrorMode.REFLECTION_X);

    assertEquals(-5.27, red.getX(), EPS);
    assertEquals(-1.465, red.getY(), EPS);
    assertEquals(-45.0, red.getRotation().getDegrees(), 1e-6);

    Pose2d roundTrip =
        FieldMirroring.mirror(
            red, AllianceSide.RED, FIELD_L, FIELD_W, FieldMirrorMode.REFLECTION_X);
    assertEquals(blue.getX(), roundTrip.getX(), EPS);
    assertEquals(blue.getY(), roundTrip.getY(), EPS);
    assertEquals(blue.getRotation().getDegrees(), roundTrip.getRotation().getDegrees(), 1e-6);
  }

  @Test
  void blueAllianceOrNoneModeLeavesPoseUnchanged() {
    Pose3d blue = new Pose3d(new Translation3d(4.27, 2.035, 0.5), new Rotation3d(0.0, 0.0, 1.0));
    assertEquals(
        blue,
        FieldMirroring.mirror(
            blue, AllianceSide.BLUE, FIELD_L, FIELD_W, FieldMirrorMode.ROTATIONAL_180));
    assertEquals(
        blue,
        FieldMirroring.mirror(blue, AllianceSide.RED, FIELD_L, FIELD_W, FieldMirrorMode.NONE));
  }

  @Test
  void centerOriginMirrorMatchesMirrorDoneInLegacyBlueCornerFrame() {
    FieldFrame legacy = FieldFrame.LEGACY_BLUE_CORNER;
    double[][] legacyPoses = {
      {0.0, 0.0, 0.0},
      {FIELD_L, FIELD_W, 180.0},
      {1.85, 5.5, 35.0},
      {12.51, 0.4, -120.0},
      {FIELD_L / 2.0, FIELD_W / 2.0, 90.0}
    };
    for (double[] p : legacyPoses) {
      double heading = Math.toRadians(p[2]);
      Pose2d center =
          legacy.toCenter(
              new Pose2d(p[0], p[1], Rotation2d.fromRadians(heading)), FIELD_L, FIELD_W);
      Pose3d center3d =
          legacy.toCenter(
              new Pose3d(p[0], p[1], 0.7, new Rotation3d(0.0, 0.0, heading)), FIELD_L, FIELD_W);

      Pose2d rotatedLegacy =
          new Pose2d(FIELD_L - p[0], FIELD_W - p[1], Rotation2d.fromRadians(heading + Math.PI));
      assertSamePose(
          legacy.toCenter(rotatedLegacy, FIELD_L, FIELD_W),
          center,
          center3d,
          FieldMirrorMode.ROTATIONAL_180);

      Pose2d reflectedLegacy =
          new Pose2d(FIELD_L - p[0], p[1], Rotation2d.fromRadians(Math.PI - heading));
      assertSamePose(
          legacy.toCenter(reflectedLegacy, FIELD_L, FIELD_W),
          center,
          center3d,
          FieldMirrorMode.REFLECTION_X);
    }
  }

  private static void assertSamePose(
      Pose2d expectedRed, Pose2d blue, Pose3d blue3d, FieldMirrorMode mode) {
    Pose2d red = FieldMirroring.mirror(blue, AllianceSide.RED, FIELD_L, FIELD_W, mode);
    Pose2d red3d =
        FieldMirroring.mirror(blue3d, AllianceSide.RED, FIELD_L, FIELD_W, mode).toPose2d();
    for (Pose2d actual : new Pose2d[] {red, red3d}) {
      assertEquals(expectedRed.getX(), actual.getX(), EPS);
      assertEquals(expectedRed.getY(), actual.getY(), EPS);
      assertEquals(0.0, expectedRed.getRotation().minus(actual.getRotation()).getRadians(), 1e-6);
    }
  }
}
