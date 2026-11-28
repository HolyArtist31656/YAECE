// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.Map;
import java.util.Objects;

/**
 * Spectrum 3847-inspired hardware-stamped chassis configuration guard.
 *
 * <p>Verifies that measured CANcoder magnet offsets match the stamped chassis parameter file within
 * {@code 0.001 rot} so swapping a SystemCore across robots fails fast instead of driving crooked.
 */
public final class HardwareStampedParams {
  public static final double DEFAULT_MAGNET_TOLERANCE_ROT = 0.001;

  public record ValidationResult(boolean valid, String mismatchReason) {}

  private final String chassisId;
  private final Map<String, Double> expectedMagnetOffsetsRot;
  private final double toleranceRot;

  public HardwareStampedParams(
      String chassisId, Map<String, Double> expectedMagnetOffsetsRot, double toleranceRot) {
    this.chassisId = Objects.requireNonNull(chassisId, "chassisId");
    this.expectedMagnetOffsetsRot =
        Map.copyOf(Objects.requireNonNull(expectedMagnetOffsetsRot, "expectedMagnetOffsetsRot"));
    if (!Double.isFinite(toleranceRot) || toleranceRot <= 0.0) {
      throw new IllegalArgumentException("toleranceRot must be positive");
    }
    this.toleranceRot = toleranceRot;
  }

  public String getChassisId() {
    return chassisId;
  }

  /** Validates live hardware magnet offsets against stamped expectations. */
  public ValidationResult validate(Map<String, Double> liveMagnetOffsetsRot) {
    if (liveMagnetOffsetsRot == null) {
      return new ValidationResult(false, "Live magnet offsets map is null");
    }
    for (Map.Entry<String, Double> e : expectedMagnetOffsetsRot.entrySet()) {
      Double live = liveMagnetOffsetsRot.get(e.getKey());
      if (live == null || !Double.isFinite(live)) {
        return new ValidationResult(false, "Missing or non-finite offset for " + e.getKey());
      }
      double diff = Math.abs(live - e.getValue());
      if (diff > toleranceRot) {
        return new ValidationResult(
            false,
            "Offset mismatch on " + e.getKey() + ": delta=" + diff + " rot > " + toleranceRot);
      }
    }
    return new ValidationResult(true, "OK");
  }
}
