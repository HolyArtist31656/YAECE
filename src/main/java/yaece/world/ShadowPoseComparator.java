// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.wpilib.math.geometry.Pose2d;

/**
 * Spectrum 3847-inspired parallel shadow-track pose comparator flagging camera disagreement against
 * the primary fused pose ({@code > 6 deg} WARN, {@code > 15 deg} FAIL).
 */
public final class ShadowPoseComparator {
  public enum HealthLevel {
    OK,
    WARN,
    FAIL
  }

  public record SourceHealth(
      String sourceName,
      double translationErrorMeters,
      double headingErrorDeg,
      HealthLevel level) {}

  private final double warnHeadingDeg;
  private final double failHeadingDeg;
  private final double failTranslationMeters;
  private final Map<String, SourceHealth> latest = new LinkedHashMap<>();

  public ShadowPoseComparator() {
    this(6.0, 15.0, 1.0);
  }

  public ShadowPoseComparator(
      double warnHeadingDeg, double failHeadingDeg, double failTranslationMeters) {
    this.warnHeadingDeg = warnHeadingDeg;
    this.failHeadingDeg = failHeadingDeg;
    this.failTranslationMeters = failTranslationMeters;
  }

  /** Compares a shadow camera pose against {@code fusedPose} and updates health status. */
  public SourceHealth compare(String sourceName, Pose2d shadowPose, Pose2d fusedPose) {
    Objects.requireNonNull(sourceName, "sourceName");
    Objects.requireNonNull(shadowPose, "shadowPose");
    Objects.requireNonNull(fusedPose, "fusedPose");

    double transErr = shadowPose.getTranslation().getDistance(fusedPose.getTranslation());
    double headErrDeg =
        Math.abs(shadowPose.getRotation().minus(fusedPose.getRotation()).getDegrees());
    HealthLevel level = HealthLevel.OK;
    if (headErrDeg > failHeadingDeg || transErr > failTranslationMeters) {
      level = HealthLevel.FAIL;
    } else if (headErrDeg > warnHeadingDeg) {
      level = HealthLevel.WARN;
    }
    SourceHealth health = new SourceHealth(sourceName, transErr, headErrDeg, level);
    latest.put(sourceName, health);
    return health;
  }

  public Map<String, SourceHealth> getLatestHealth() {
    return Map.copyOf(latest);
  }
}
