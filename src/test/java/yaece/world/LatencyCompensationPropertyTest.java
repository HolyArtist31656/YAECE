// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.SeasonConfig;

/**
 * Checks latency compensation with a robot that drives and turns at a constant, random speed.
 *
 * <p>The position is then an exact function of time, so mixed-up seconds, milliseconds or
 * nanoseconds and flipped signs all give a wrong place.
 */
class LatencyCompensationPropertyTest {
  private static final long SEED = 0x45474F_2027L;
  private static final int TRIALS = 200;
  private static final double PERIOD_SEC = 0.01;

  /** {@link QuaternionSlerp} takes a shortcut for small angles, which costs up to 1e-6 rad. */
  private static final double YAW_EPS = 1e-6;

  /** The same error, two meters away from the robot. */
  private static final double PIECE_EPS = 5e-6;

  private record Motion(
      double startSec, double x, double y, double yaw, double vx, double vy, double omega) {
    static Motion random(SplittableRandom random) {
      return new Motion(
          random.nextDouble(0.0, 150.0),
          random.nextDouble(-1.5, 1.5),
          random.nextDouble(-0.5, 0.5),
          random.nextDouble(-1.5, 1.5),
          random.nextDouble(-4.0, 4.0),
          random.nextDouble(-4.0, 4.0),
          random.nextDouble(-6.0, 6.0));
    }

    double yawAt(double timeSec) {
      return yaw + omega * (timeSec - startSec);
    }

    Pose3d at(double timeSec) {
      double t = timeSec - startSec;
      return new Pose3d(
          new Translation3d(x + vx * t, y + vy * t, 0.0), new Rotation3d(0.0, 0.0, yawAt(timeSec)));
    }
  }

  private static double wrap(double radians) {
    return Math.atan2(Math.sin(radians), Math.cos(radians));
  }

  @Test
  void theBufferReturnsThePoseAtTheRequestedTime() {
    SplittableRandom random = new SplittableRandom(SEED);
    for (int trial = 0; trial < TRIALS; trial++) {
      Motion motion = Motion.random(random);
      EgoPoseBuffer buffer = new EgoPoseBuffer(50);
      double now = motion.startSec();
      for (int i = 0; i < 70; i++) {
        now = motion.startSec() + i * PERIOD_SEC;
        buffer.addSample(motion.at(now), now);
      }
      for (int query = 0; query < 20; query++) {
        double ago = random.nextDouble(0.0, 0.45);
        Pose3d expected = motion.at(now - ago);
        Pose3d actual = buffer.sampleAt(now - ago).orElseThrow();
        String label = "trial " + trial + ": " + motion + ", " + ago + " s ago";
        assertEquals(
            0.0, expected.getTranslation().getDistance(actual.getTranslation()), 1e-9, label);
        assertEquals(
            0.0, wrap(motion.yawAt(now - ago) - actual.getRotation().getZ()), YAW_EPS, label);
      }

      String label = "trial " + trial + ": " + motion;
      double[] velocity = buffer.estimatePlanarVelocity();
      assertEquals(motion.vx(), velocity[0], 1e-6, label);
      assertEquals(motion.vy(), velocity[1], 1e-6, label);
      assertEquals(
          Math.abs(motion.omega()), buffer.maxAbsYawRateInWindow(now - 0.3, now), 1e-6, label);
    }
  }

  /** A piece seen by a camera on the robot belongs where the robot was when the picture was taken. */
  @Test
  void aPieceSeenFromTheRobotIsPlacedWhereTheRobotWasAtCapture() {
    SeasonConfig season =
        SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
    SplittableRandom random = new SplittableRandom(SEED + 1);
    for (int trial = 0; trial < TRIALS; trial++) {
      Motion motion = Motion.random(random);
      FieldWorldModel world = new FieldWorldModel(season, 0.45);
      double now = motion.startSec();
      for (int i = 0; i < 30; i++) {
        now = motion.startSec() + i * PERIOD_SEC;
        world.updateEgoPose(motion.at(now), now);
      }
      double captured = now - random.nextDouble(0.01, 0.12);
      double forward = random.nextDouble(-1.5, 1.5);
      double left = random.nextDouble(-1.5, 1.5);
      double turned = random.nextDouble(-1.0, 1.0);
      world.addGamePieceObservations(
          List.of(
              GamePieceObservation6DoF.robot6DoF(
                  0,
                  new Pose3d(
                      new Translation3d(forward, left, 0.1), new Rotation3d(0.0, 0.0, turned)),
                  0.9,
                  captured)));
      WorldSnapshot snapshot = world.step(now);

      String label = "trial " + trial + ": " + motion + ", " + (now - captured) + " s ago";
      Pose3d robot = motion.at(captured);
      double yaw = motion.yawAt(captured);
      assertEquals(1, snapshot.gamePieces().size(), label);
      TrackedGamePiece piece = snapshot.gamePieces().getFirst();
      assertEquals(
          robot.getX() + forward * Math.cos(yaw) - left * Math.sin(yaw),
          piece.pose3d().getX(),
          PIECE_EPS,
          label);
      assertEquals(
          robot.getY() + forward * Math.sin(yaw) + left * Math.cos(yaw),
          piece.pose3d().getY(),
          PIECE_EPS,
          label);
      assertEquals(0.1, piece.pose3d().getZ(), 1e-9, label);
      assertEquals(0.0, wrap(yaw + turned - piece.pose3d().getRotation().getZ()), YAW_EPS, label);
      assertEquals(captured, piece.lastSeenTimestampSec(), 1e-12, label);
      assertEquals(motion.vx(), snapshot.egoVxMps(), 1e-6, label);
      assertEquals(motion.vy(), snapshot.egoVyMps(), 1e-6, label);
    }
  }
}
