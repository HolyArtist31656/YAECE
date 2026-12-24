// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

/** Defines how canonical Blue-alliance field coordinates map onto Red-alliance coordinates. */
public enum FieldMirrorMode {
  /** 180-degree rotational symmetry about the field center {@code (0, 0)}. */
  ROTATIONAL_180,
  /** Reflection across the field mid-line {@code x = 0}. */
  REFLECTION_X,
  /** No mirroring; coordinates are returned unchanged for both alliances. */
  NONE
}
