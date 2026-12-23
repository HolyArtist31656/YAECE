// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

/** Controls NetworkTables 4 telemetry volume published by {@link AdvantageScopeTelemetryBridge}. */
public enum TelemetryVerbosity {
  /** Publishes nothing (zero NT4 overhead). */
  OFF,
  /** Publishes the recommendation (intent, target, pose, reason, score) and the pin-backoff alert. */
  COMPETITION_MINIMAL,
  /** Publishes full 3D {@code Pose3d[]} Struct arrays for AdvantageScope / YACSim visualization. */
  FULL_ADVANTAGESCOPE
}
