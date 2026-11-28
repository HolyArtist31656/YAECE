// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

import java.util.ArrayList;
import java.util.List;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.CameraBumperBearing;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.LidarCluster;
import yaece.perception.ObservationFrame;
import yaece.perception.RobotAffiliation;

/**
 * Pure-Java flat {@code double[]} wire codec (Protocol v{@value #PROTOCOL_VERSION}) for streaming
 * 6-DoF game pieces, 2D LiDAR clusters, and multi-camera bumper bearings over NetworkTables 4.
 *
 * <p>All decoded strides reject non-finite ({@code NaN} / {@code Infinity}) elements and ignore
 * trailing truncated elements so malformed coprocessor frames never crash {@code robotPeriodic()}.
 */
public final class CoprocessorWireCodec {
  public static final int PROTOCOL_VERSION = 1;
  public static final int PIECE_STRIDE = 11;
  public static final int LIDAR_STRIDE = 5;
  public static final int BEARING_STRIDE = 5;

  private CoprocessorWireCodec() {}

  public static double[] encodePieces6DoF(List<GamePieceObservation6DoF> pieces) {
    if (pieces == null || pieces.isEmpty()) {
      return new double[0];
    }
    double[] out = new double[pieces.size() * PIECE_STRIDE];
    for (int i = 0; i < pieces.size(); i++) {
      GamePieceObservation6DoF p = pieces.get(i);
      int b = i * PIECE_STRIDE;
      out[b] = p.visionClassId();
      out[b + 1] = p.pose3d().getX();
      out[b + 2] = p.pose3d().getY();
      out[b + 3] = p.pose3d().getZ();
      out[b + 4] = p.pose3d().getRotation().getX();
      out[b + 5] = p.pose3d().getRotation().getY();
      out[b + 6] = p.pose3d().getRotation().getZ();
      out[b + 7] = p.positionConfidence();
      out[b + 8] = p.orientationConfidence();
      out[b + 9] = p.frame() == ObservationFrame.ROBOT ? 1.0 : 0.0;
      out[b + 10] = p.timestampSec();
    }
    return out;
  }

  public static List<GamePieceObservation6DoF> decodePieces6DoF(double[] raw) {
    if (raw == null || raw.length < PIECE_STRIDE) {
      return List.of();
    }
    int count = raw.length / PIECE_STRIDE;
    List<GamePieceObservation6DoF> out = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      int b = i * PIECE_STRIDE;
      if (!allFinite(raw, b, PIECE_STRIDE)) {
        continue;
      }
      int classId = (int) Math.round(raw[b]);
      if (classId < 0 || raw[b + 10] < 0.0) {
        continue;
      }
      Pose3d pose =
          new Pose3d(
              new Translation3d(raw[b + 1], raw[b + 2], raw[b + 3]),
              new Rotation3d(raw[b + 4], raw[b + 5], raw[b + 6]));
      ObservationFrame frame =
          Math.round(raw[b + 9]) == 1L ? ObservationFrame.ROBOT : ObservationFrame.FIELD;
      double posConf = Math.clamp(raw[b + 7], 0.0, 1.0);
      double orientConf = Math.clamp(raw[b + 8], 0.0, 1.0);
      out.add(
          new GamePieceObservation6DoF(
              classId, pose, frame, posConf, orientConf, orientConf > 0.05, raw[b + 10]));
    }
    return out;
  }

  public static double[] encodeLidarClusters(List<LidarCluster> clusters) {
    if (clusters == null || clusters.isEmpty()) {
      return new double[0];
    }
    double[] out = new double[clusters.size() * LIDAR_STRIDE];
    for (int i = 0; i < clusters.size(); i++) {
      LidarCluster c = clusters.get(i);
      int b = i * LIDAR_STRIDE;
      out[b] = c.centerXMeters();
      out[b + 1] = c.centerYMeters();
      out[b + 2] = c.clusterWidthMeters();
      out[b + 3] = c.confidence();
      out[b + 4] = c.timestampSec();
    }
    return out;
  }

  public static List<LidarCluster> decodeLidarClusters(double[] raw) {
    if (raw == null || raw.length < LIDAR_STRIDE) {
      return List.of();
    }
    int count = raw.length / LIDAR_STRIDE;
    List<LidarCluster> out = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      int b = i * LIDAR_STRIDE;
      if (!allFinite(raw, b, LIDAR_STRIDE) || raw[b + 2] <= 0.0 || raw[b + 4] < 0.0) {
        continue;
      }
      out.add(
          new LidarCluster(
              raw[b], raw[b + 1], raw[b + 2], Math.clamp(raw[b + 3], 0.0, 1.0), raw[b + 4]));
    }
    return out;
  }

  public static double[] encodeCameraBearings(List<CameraBumperBearing> bearings) {
    if (bearings == null || bearings.isEmpty()) {
      return new double[0];
    }
    double[] out = new double[bearings.size() * BEARING_STRIDE];
    for (int i = 0; i < bearings.size(); i++) {
      CameraBumperBearing c = bearings.get(i);
      int b = i * BEARING_STRIDE;
      out[b] = c.bearingRad();
      out[b + 1] =
          switch (c.affiliation()) {
            case UNKNOWN -> 0.0;
            case ALLY -> 1.0;
            case OPPONENT -> 2.0;
          };
      out[b + 2] = c.confidence();
      out[b + 3] = c.estimatedRangeMeters();
      out[b + 4] = c.timestampSec();
    }
    return out;
  }

  public static List<CameraBumperBearing> decodeCameraBearings(double[] raw) {
    if (raw == null || raw.length < BEARING_STRIDE) {
      return List.of();
    }
    int count = raw.length / BEARING_STRIDE;
    List<CameraBumperBearing> out = new ArrayList<>(count);
    for (int i = 0; i < count; i++) {
      int b = i * BEARING_STRIDE;
      if (!allFinite(raw, b, BEARING_STRIDE) || raw[b + 4] < 0.0) {
        continue;
      }
      long affCode = Math.round(raw[b + 1]);
      RobotAffiliation aff =
          affCode == 1L
              ? RobotAffiliation.ALLY
              : (affCode == 2L ? RobotAffiliation.OPPONENT : RobotAffiliation.UNKNOWN);
      out.add(
          new CameraBumperBearing(
              raw[b],
              aff,
              Math.clamp(raw[b + 2], 0.0, 1.0),
              Math.max(0.0, raw[b + 3]),
              raw[b + 4]));
    }
    return out;
  }

  private static boolean allFinite(double[] arr, int offset, int len) {
    for (int i = 0; i < len; i++) {
      if (!Double.isFinite(arr[offset + i])) {
        return false;
      }
    }
    return true;
  }
}
