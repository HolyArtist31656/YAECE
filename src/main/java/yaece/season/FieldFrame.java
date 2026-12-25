// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

import java.util.List;
import java.util.Objects;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation2d;
import org.wpilib.math.geometry.Translation3d;

/**
 * Field coordinate frame in which season coordinates are written.
 *
 * <p>YAECE computes in {@link #CENTER}, the WPILib 2027.1 field frame. The {@code toCenter} methods
 * convert coordinates from this frame into {@link #CENTER}: {@code x' = L/2 - x}, {@code y' = W/2 -
 * y} and {@code heading' = heading + 180 deg} for {@link #LEGACY_BLUE_CORNER}, and no change for
 * {@link #CENTER}.
 */
public enum FieldFrame {
  /** Origin at the field center, {@code +X} toward the Blue alliance wall. */
  CENTER,
  /** Origin at the Blue corner, {@code +X} toward the Red alliance wall (WPILib 2026 and older). */
  LEGACY_BLUE_CORNER;

  private static final Rotation2d HALF_TURN_2D = Rotation2d.fromRadians(Math.PI);
  private static final Rotation3d HALF_TURN_3D = new Rotation3d(0.0, 0.0, Math.PI);

  /**
   * Returns the name of the constant that a frame name from a season file stands for.
   *
   * <p>Other YASS libraries have their own names for the same two frames. YAPS, YAPL and YACS call
   * {@link #CENTER} {@code CENTER_RED}. They call {@link #LEGACY_BLUE_CORNER} {@code BLUE} or {@code
   * BLUE_WALL}. Any other name is returned unchanged, so the caller reports it as it was written.
   *
   * @param name frame name as written in the file
   * @return {@code "CENTER"} or {@code "LEGACY_BLUE_CORNER"} for a known name, otherwise {@code
   *     name}
   */
  public static String canonicalName(String name) {
    Objects.requireNonNull(name, "name must not be null");
    return switch (name) {
      case "CENTER_RED" -> CENTER.name();
      case "BLUE", "BLUE_WALL" -> LEGACY_BLUE_CORNER.name();
      default -> name;
    };
  }

  /** Converts a point written in this frame into {@link #CENTER}. */
  public Translation2d toCenter(
      Translation2d point, double fieldLengthMeters, double fieldWidthMeters) {
    Objects.requireNonNull(point, "point must not be null");
    return this == CENTER
        ? point
        : new Translation2d(
            fieldLengthMeters / 2.0 - point.getX(), fieldWidthMeters / 2.0 - point.getY());
  }

  /** Converts a 2D pose written in this frame into {@link #CENTER}. */
  public Pose2d toCenter(Pose2d pose, double fieldLengthMeters, double fieldWidthMeters) {
    Objects.requireNonNull(pose, "pose must not be null");
    return this == CENTER
        ? pose
        : new Pose2d(
            toCenter(pose.getTranslation(), fieldLengthMeters, fieldWidthMeters),
            pose.getRotation().plus(HALF_TURN_2D));
  }

  /** Converts a 3D pose written in this frame into {@link #CENTER}. Height is unchanged. */
  public Pose3d toCenter(Pose3d pose, double fieldLengthMeters, double fieldWidthMeters) {
    Objects.requireNonNull(pose, "pose must not be null");
    return this == CENTER
        ? pose
        : new Pose3d(
            new Translation3d(
                fieldLengthMeters / 2.0 - pose.getX(),
                fieldWidthMeters / 2.0 - pose.getY(),
                pose.getZ()),
            pose.getRotation().rotateBy(HALF_TURN_3D));
  }

  /** Converts polygon vertices written in this frame into {@link #CENTER}, keeping their order. */
  public List<Translation2d> toCenter(
      List<Translation2d> vertices, double fieldLengthMeters, double fieldWidthMeters) {
    Objects.requireNonNull(vertices, "vertices must not be null");
    return vertices.stream().map(v -> toCenter(v, fieldLengthMeters, fieldWidthMeters)).toList();
  }
}
