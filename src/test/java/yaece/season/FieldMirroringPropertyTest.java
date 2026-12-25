// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;

/**
 * Checks {@link FieldMirroring} on fields of random size against rotation matrices.
 *
 * <p>All positions are compared as offsets from the middle of the field. That is the origin of the
 * WPILib 2027 Center/Red frame, so a missing or halved field length shows up in every trial.
 */
class FieldMirroringPropertyTest {
  private static final long SEED = 0x59414543_2027L;
  private static final int TRIALS = 1000;
  private static final double EPS = 1e-9;

  private record Trial(double length, double width, Pose3d blue, String label) {
    Pose3d red(FieldMirrorMode mode) {
      return FieldMirroring.mirror(blue, AllianceSide.RED, length, width, mode);
    }

    double fromMiddleX(double x) {
      return x - 0.5 * length;
    }

    double fromMiddleY(double y) {
      return y - 0.5 * width;
    }
  }

  private interface Check {
    void run(Trial trial, SplittableRandom random);
  }

  private static void forAll(Check check) {
    SplittableRandom random = new SplittableRandom(SEED);
    for (int i = 0; i < TRIALS; i++) {
      double length = random.nextDouble(10.0, 20.0);
      double width = random.nextDouble(5.0, 9.5);
      Pose3d blue =
          new Pose3d(
              new Translation3d(
                  random.nextDouble(0.0, length),
                  random.nextDouble(0.0, width),
                  random.nextDouble(0.0, 2.5)),
              new Rotation3d(
                  random.nextDouble(-3.0, 3.0),
                  random.nextDouble(-1.4, 1.4),
                  random.nextDouble(-3.1, 3.1)));
      check.run(new Trial(length, width, blue, "trial " + i + ": " + blue), random);
    }
  }

  private static double[] axis(Rotation3d rotation, int axis) {
    Translation3d unit =
        new Translation3d(axis == 0 ? 1.0 : 0.0, axis == 1 ? 1.0 : 0.0, axis == 2 ? 1.0 : 0.0);
    Translation3d out = unit.rotateBy(rotation);
    return new double[] {out.getX(), out.getY(), out.getZ()};
  }

  @Test
  void rotationTurnsPositionAndAllAxesAroundTheMiddle() {
    forAll(
        (trial, random) -> {
          Pose3d blue = trial.blue();
          Pose3d red = trial.red(FieldMirrorMode.ROTATIONAL_180);
          assertEquals(
              -trial.fromMiddleX(blue.getX()), trial.fromMiddleX(red.getX()), EPS, trial.label());
          assertEquals(
              -trial.fromMiddleY(blue.getY()), trial.fromMiddleY(red.getY()), EPS, trial.label());
          assertEquals(blue.getZ(), red.getZ(), EPS, trial.label());
          for (int i = 0; i < 3; i++) {
            double[] from = axis(blue.getRotation(), i);
            assertArrayEquals(
                new double[] {-from[0], -from[1], from[2]},
                axis(red.getRotation(), i),
                EPS,
                trial.label() + ", axis " + i);
          }
        });
  }

  /** The front and the top are reflected. The left side becomes the right side. */
  @Test
  void reflectionKeepsYAndSwapsTheSidesOfTheRobot() {
    forAll(
        (trial, random) -> {
          Pose3d blue = trial.blue();
          Pose3d red = trial.red(FieldMirrorMode.REFLECTION_X);
          assertEquals(
              -trial.fromMiddleX(blue.getX()), trial.fromMiddleX(red.getX()), EPS, trial.label());
          assertEquals(blue.getY(), red.getY(), EPS, trial.label());
          assertEquals(blue.getZ(), red.getZ(), EPS, trial.label());
          for (int i = 0; i < 3; i++) {
            double[] from = axis(blue.getRotation(), i);
            double side = i == 1 ? -1.0 : 1.0;
            assertArrayEquals(
                new double[] {-side * from[0], side * from[1], side * from[2]},
                axis(red.getRotation(), i),
                EPS,
                trial.label() + ", axis " + i);
          }
        });
  }

  @Test
  void flatPosesAgreeWithSpatialPoses() {
    forAll(
        (trial, random) -> {
          double yaw = random.nextDouble(-Math.PI, Math.PI);
          Translation2d position = trial.blue().getTranslation().toTranslation2d();
          Pose2d flat = new Pose2d(position, Rotation2d.fromRadians(yaw));
          Pose3d spatial = new Pose3d(flat);
          for (FieldMirrorMode mode : FieldMirrorMode.values()) {
            for (AllianceSide side : AllianceSide.values()) {
              Pose2d a = FieldMirroring.mirror(flat, side, trial.length(), trial.width(), mode);
              Pose3d b = FieldMirroring.mirror(spatial, side, trial.length(), trial.width(), mode);
              String label = trial.label() + " " + mode + " " + side;
              assertEquals(b.getX(), a.getX(), EPS, label);
              assertEquals(b.getY(), a.getY(), EPS, label);
              double[] front = axis(b.getRotation(), 0);
              assertEquals(front[0], a.getRotation().getCos(), EPS, label);
              assertEquals(front[1], a.getRotation().getSin(), EPS, label);
            }
          }
        });
  }

  @Test
  void aPointStaysInItsZoneWhenBothAreMirrored() {
    forAll(
        (trial, random) -> {
          double x0 = random.nextDouble(0.0, 0.6 * trial.length());
          double y0 = random.nextDouble(0.0, 0.6 * trial.width());
          double x1 = x0 + random.nextDouble(1.0, 0.4 * trial.length());
          double y1 = y0 + random.nextDouble(1.0, 0.4 * trial.width());
          List<Translation2d> zone =
              List.of(
                  new Translation2d(x0, y0),
                  new Translation2d(x1, y0),
                  new Translation2d(x1, y1),
                  new Translation2d(x0, y1));
          Translation2d point = trial.blue().getTranslation().toTranslation2d();
          boolean inside =
              point.getX() > x0 && point.getX() < x1 && point.getY() > y0 && point.getY() < y1;
          for (FieldMirrorMode mode : FieldMirrorMode.values()) {
            List<Translation2d> mirroredZone =
                FieldMirroring.mirrorPolygon(
                    zone, AllianceSide.RED, trial.length(), trial.width(), mode);
            Translation2d mirroredPoint =
                FieldMirroring.mirror(point, AllianceSide.RED, trial.length(), trial.width(), mode);
            assertEquals(
                inside,
                FieldMirroring.polygonContainsPoint(mirroredZone, mirroredPoint),
                trial.label() + " " + mode);
          }
        });
  }
}
