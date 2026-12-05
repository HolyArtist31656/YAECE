// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.control;

import java.util.List;
import org.wpilib.math.geometry.Translation2d;
import yaece.control.CbfSafetyFilter.BarrierObstacle;
import yaece.control.CbfSafetyFilter.FilterResult;

/**
 * Functional velocity safety filter interface allowing YAECE tactical layers to delegate obstacle
 * avoidance directly to {@code yapl.core.safety.AttcCbfSafetyFilter} (when YAPL is present) or
 * fall back to {@link CbfSafetyFilter} without duplicating CBF math across repositories.
 */
@FunctionalInterface
public interface VelocitySafetyFilter {

  /**
   * Filters a desired field-frame chassis linear velocity against nearby static and dynamic
   * barrier obstacles.
   *
   * @param egoPositionMeters current robot X/Y center in meters
   * @param desiredVelocityMps unconstrained desired field-frame velocity in m/s
   * @param obstacles static and dynamic barrier obstacles
   * @return safe filtered velocity and active constraint metadata
   */
  FilterResult filter(
      Translation2d egoPositionMeters,
      Translation2d desiredVelocityMps,
      List<BarrierObstacle> obstacles);
}
