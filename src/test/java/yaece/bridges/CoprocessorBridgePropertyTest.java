// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Transform3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.bridges.CoprocessorLinkWatchdog.LinkState;
import yaece.perception.CameraBumperBearing;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.LidarCluster;
import yaece.perception.ObservationFrame;
import yaece.perception.RobotAffiliation;
import yaece.season.SeasonConfig;
import yaece.tactics.YaeceEngine;

/**
 * Checks the coprocessor messages value by value.
 *
 * <p>Encoding and decoding can hide the same mistake from each other. So each direction is compared
 * with the array layout in {@code docs/COPROCESSOR_WIRE_PROTOCOL.md}, never with the other one.
 */
class CoprocessorBridgePropertyTest {
  private static final long SEED = 0x57495245_2027L;
  private static final int TRIALS = 500;
  private static final double EPS = 1e-9;

  @Test
  void gamePiecesUseMetersRadiansAndSeconds() {
    SplittableRandom random = new SplittableRandom(SEED);
    for (int trial = 0; trial < TRIALS; trial++) {
      boolean robotFrame = random.nextBoolean();
      double[] wire = {
        random.nextInt(0, 6),
        random.nextDouble(-16.0, 16.0),
        random.nextDouble(-8.0, 8.0),
        random.nextDouble(0.0, 2.0),
        random.nextDouble(-3.0, 3.0),
        random.nextDouble(-1.4, 1.4),
        random.nextDouble(-3.0, 3.0),
        random.nextDouble(0.1, 1.0),
        random.nextDouble(0.1, 1.0),
        robotFrame ? 1.0 : 0.0,
        random.nextDouble(0.001, 1000.0)
      };
      String label = "trial " + trial;
      GamePieceObservation6DoF piece =
          new GamePieceObservation6DoF(
              (int) wire[0],
              new Pose3d(
                  new Translation3d(wire[1], wire[2], wire[3]),
                  new Rotation3d(wire[4], wire[5], wire[6])),
              robotFrame ? ObservationFrame.ROBOT : ObservationFrame.FIELD,
              wire[7],
              wire[8],
              true,
              wire[10]);
      assertArrayEquals(
          wire, CoprocessorWireCodec.encodePieces6DoF(List.of(piece)), EPS, label + " encoded");

      GamePieceObservation6DoF decoded = CoprocessorWireCodec.decodePieces6DoF(wire).getFirst();
      assertEquals((int) wire[0], decoded.visionClassId(), label);
      assertEquals(piece.frame(), decoded.frame(), label);
      assertArrayEquals(
          new double[] {wire[1], wire[2], wire[3], wire[4], wire[5], wire[6]},
          new double[] {
            decoded.pose3d().getX(),
            decoded.pose3d().getY(),
            decoded.pose3d().getZ(),
            decoded.pose3d().getRotation().getX(),
            decoded.pose3d().getRotation().getY(),
            decoded.pose3d().getRotation().getZ()
          },
          EPS,
          label + " decoded");
      assertEquals(wire[7], decoded.positionConfidence(), EPS, label);
      assertEquals(wire[8], decoded.orientationConfidence(), EPS, label);
      assertEquals(wire[10], decoded.timestampSec(), EPS, label);
    }
  }

  @Test
  void lidarClustersAndBearingsUseMetersRadiansAndSeconds() {
    SplittableRandom random = new SplittableRandom(SEED + 1);
    RobotAffiliation[] byCode = {
      RobotAffiliation.UNKNOWN, RobotAffiliation.ALLY, RobotAffiliation.OPPONENT
    };
    for (int trial = 0; trial < TRIALS; trial++) {
      String label = "trial " + trial;
      double[] cluster = {
        random.nextDouble(-10.0, 10.0),
        random.nextDouble(-10.0, 10.0),
        random.nextDouble(0.1, 1.2),
        random.nextDouble(0.0, 1.0),
        random.nextDouble(0.001, 1000.0)
      };
      LidarCluster decodedCluster = CoprocessorWireCodec.decodeLidarClusters(cluster).getFirst();
      LidarCluster expectedCluster =
          new LidarCluster(cluster[0], cluster[1], cluster[2], cluster[3], cluster[4]);
      assertEquals(expectedCluster, decodedCluster, label);
      assertArrayEquals(
          cluster, CoprocessorWireCodec.encodeLidarClusters(List.of(expectedCluster)), label);

      int code = random.nextInt(0, 3);
      double[] bearing = {
        random.nextDouble(-Math.PI, Math.PI),
        code,
        random.nextDouble(0.0, 1.0),
        random.nextDouble(0.3, 12.0),
        random.nextDouble(0.001, 1000.0)
      };
      CameraBumperBearing decodedBearing =
          CoprocessorWireCodec.decodeCameraBearings(bearing).getFirst();
      CameraBumperBearing expectedBearing =
          new CameraBumperBearing(bearing[0], byCode[code], bearing[2], bearing[3], bearing[4]);
      assertEquals(expectedBearing, decodedBearing, label);
      assertArrayEquals(
          bearing, CoprocessorWireCodec.encodeCameraBearings(List.of(expectedBearing)), label);
    }
  }

  @Test
  void theHeadsetMountIsRemovedFromTheHeadsetPose() {
    SeasonConfig season =
        SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
    SplittableRandom random = new SplittableRandom(SEED + 2);
    for (int trial = 0; trial < 100; trial++) {
      YaeceEngine engine = YaeceEngine.builder(season).build();
      double yaw = random.nextDouble(-Math.PI, Math.PI);
      double mountX = random.nextDouble(-0.4, 0.4);
      double mountY = random.nextDouble(-0.4, 0.4);
      double mountZ = random.nextDouble(0.1, 0.9);
      double mountYaw = random.nextDouble(-Math.PI, Math.PI);
      double robotX = random.nextDouble(1.0, 15.0);
      double robotY = random.nextDouble(1.0, 7.0);
      QuestNavAdapter adapter =
          new QuestNavAdapter(
              new Transform3d(
                  new Translation3d(mountX, mountY, mountZ), new Rotation3d(0.0, 0.0, mountYaw)),
              Pose3d::new);
      Pose3d headset =
          new Pose3d(
              new Translation3d(
                  robotX + mountX * Math.cos(yaw) - mountY * Math.sin(yaw),
                  robotY + mountX * Math.sin(yaw) + mountY * Math.cos(yaw),
                  mountZ),
              new Rotation3d(0.0, 0.0, yaw + mountYaw));
      Pose3d robot = adapter.feedFrame(engine, headset, 1.0 + trial, true);
      String label = "trial " + trial;
      assertEquals(robotX, robot.getX(), EPS, label);
      assertEquals(robotY, robot.getY(), EPS, label);
      assertEquals(0.0, robot.getZ(), EPS, label);
      assertEquals(1.0, Math.cos(robot.getRotation().getZ() - yaw), EPS, label);
    }
  }

  @Test
  void theLinkFailsAfterItsTimeoutInSecondsAndCountsLostPackets() {
    SplittableRandom random = new SplittableRandom(SEED + 3);
    for (int trial = 0; trial < TRIALS; trial++) {
      double timeout = random.nextDouble(0.05, 1.0);
      double now = random.nextDouble(0.0, 150.0);
      CoprocessorLinkWatchdog watchdog = new CoprocessorLinkWatchdog(timeout, 0.5);
      long sequence = random.nextLong(0, 1000);
      long lost = 0;
      int received = random.nextInt(1, 30);
      assertTrue(watchdog.recordPacket(sequence, now));
      for (int i = 1; i < received; i++) {
        int skipped = random.nextInt(0, 3);
        lost += skipped;
        sequence += skipped + 1;
        now += 0.02;
        assertTrue(watchdog.recordPacket(sequence, now));
      }
      String label = "trial " + trial + ": timeout " + timeout + ", lost " + lost;
      double ratio = (double) lost / (lost + received);
      assertEquals(lost, watchdog.getDroppedCount(), label);
      assertEquals(ratio, watchdog.getPacketLossRatio(), EPS, label);
      LinkState alive = ratio >= 0.5 ? LinkState.DEGRADED : LinkState.HEALTHY;
      assertEquals(alive, watchdog.evaluate(now + 0.99 * timeout), label);
      assertEquals(LinkState.LOCAL_FAILSAFE, watchdog.evaluate(now + 1.01 * timeout), label);
    }
  }
}
