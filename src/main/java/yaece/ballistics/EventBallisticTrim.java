// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.ballistics;

/**
 * FRC 2056-inspired per-event scalar exit-velocity trim multiplier (clamped {@code [0.80, 1.20]})
 * for compensating field-to-field game-piece wear without retuning entire lookup tables.
 */
public final class EventBallisticTrim {
  public static final double MIN_SCALE = 0.80;
  public static final double MAX_SCALE = 1.20;

  private double exitVelocityScale = 1.0;

  public void setExitVelocityScale(double scale) {
    if (!Double.isFinite(scale)) {
      throw new IllegalArgumentException("scale must be finite");
    }
    this.exitVelocityScale = Math.clamp(scale, MIN_SCALE, MAX_SCALE);
  }

  public double getExitVelocityScale() {
    return exitVelocityScale;
  }

  /** Scales nominal exit speed by the event trim factor. */
  public double applyToExitSpeed(double nominalExitSpeedMps) {
    return Double.isFinite(nominalExitSpeedMps) ? nominalExitSpeedMps * exitVelocityScale : 0.0;
  }

  /** Scales nominal time-of-flight inversely with exit-velocity trim. */
  public double applyToTimeOfFlight(double nominalTofSec) {
    return Double.isFinite(nominalTofSec) && nominalTofSec > 0.0
        ? nominalTofSec / exitVelocityScale
        : 0.0;
  }
}
