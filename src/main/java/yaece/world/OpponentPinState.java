// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

/** Immutable per-opponent pin guard status exposed in {@link WorldSnapshot}. */
public record OpponentPinState(
    int trackId,
    PinStatus status,
    double activePinSeconds,
    double cooldownElapsedSeconds,
    boolean backoffRequired,
    double separationMeters) {}
