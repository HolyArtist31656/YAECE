// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/** High-level tactical action recommended or executed by YAECE. */
public enum EncounterIntent {
  /** Drive to a scoring site and score an already-held game piece. */
  SCORE,
  /** Drive to and acquire an uncontested 6-DoF game piece on the field. */
  GATHER,
  /** Shuttle game pieces from the Neutral Zone back to the Alliance Zone while scoring is inactive. */
  SHUTTLE,
  /** Move to a staging/waiting pose while scoring lanes clear or dynamic sites activate. */
  HOLD_STAGE,
  /** Intercept and block an opposing robot along its predicted scoring path or defense corridor. */
  DEFEND_INTERCEPT,
  /** Proactively retreat by the season file's pin distance to clear an active FRC 3-second pin count. */
  DEFEND_PIN_RETREAT,
  /** No viable offensive or defensive target currently exists. */
  IDLE
}
