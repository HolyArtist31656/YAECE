// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

/**
 * Operational liveness status for any tracked robot (ally or opponent) during an FRC match, used
 * for alliance score zeroing, defense pruning, and static-obstacle promotion.
 */
public enum TrackedRobotHealthStatus {
  /** Robot is moving normally or operating in a valid stationary scoring/climb zone. */
  ACTIVE,
  /** Robot has been immobile long enough to warn, but below full disconnect confirmation. */
  SUSPECTED_DEAD,
  /** Operator manually marked the robot disabled pre-match or live via dashboard. */
  DISABLED_MANUAL,
  /** Exogenous FDD confirmed sustained immobility outside exclusion zones. */
  DISCONNECTED_AUTO;

  /**
   * Returns true if this robot should be treated as inactive for scoring projection, defense
   * pruning, and static-obstacle promotion.
   *
   * @return true for {@link #DISABLED_MANUAL} or {@link #DISCONNECTED_AUTO}
   */
  public boolean isConfirmedInactive() {
    return this == DISABLED_MANUAL || this == DISCONNECTED_AUTO;
  }
}
