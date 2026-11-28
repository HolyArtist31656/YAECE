// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.season;

/** Type of reward unlocked by completing a {@link ScoringObjectiveSpec}. */
public enum ObjectiveRewardType {
  /** Awards bonus match points directly upon threshold completion. */
  BONUS_MATCH_POINTS,
  /** Awards a tournament Ranking Point (RP) upon threshold completion. */
  RANKING_POINT
}
