// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.perception;

/** Coordinate frame in which an incoming sensor observation is expressed. */
public enum ObservationFrame {
  /**
   * Pose is already expressed in WPILib field coordinates in meters: origin at the field center,
   * {@code +X} toward the Blue alliance wall.
   */
  FIELD,
  /**
   * Pose is expressed relative to the ego robot's center frame; YAECE transforms it into field
   * space using the latency-matched ego {@code Pose3d} from {@link yaece.world.EgoPoseBuffer}.
   */
  ROBOT
}
