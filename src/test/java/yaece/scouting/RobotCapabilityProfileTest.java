// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RobotCapabilityProfileTest {

  @Test
  void multiPieceBatchingOutperformsSinglePieceOnLongTransit() {
    RobotCapabilityProfile hopperBot =
        new RobotCapabilityProfile(
            4414, 4, 4.0, 4.8, 6.0, 0.4, 0.3, 0.5, true, 0.6, 5.0, 0.85);
    double pps1 = hopperBot.expectedPointsPerSecond(16.0, 1, 2.0);
    double pps4 = hopperBot.expectedPointsPerSecond(16.0, 4, 2.0);
    assertTrue(pps4 > pps1 * 2.0);
  }

  @Test
  void defenseTargetingPrefersStationaryScorerOverFastSotmAndZeroesDisabled() {
    RobotCapabilityProfile fastSotm =
        new RobotCapabilityProfile(
            6328, 2, 3.0, 5.2, 7.0, 0.3, 0.2, 0.4, true, 0.7, 4.0, 0.9);
    RobotCapabilityProfile slowStationary =
        new RobotCapabilityProfile(
            9999, 1, 2.0, 3.6, 4.5, 0.5, 0.3, 0.8, false, 0.2, 6.0, 0.6);

    double valSotm = fastSotm.defenseValuePerSecond(2.0, 4.6, true);
    double valSlow = slowStationary.defenseValuePerSecond(2.0, 4.6, true);
    assertTrue(valSlow > valSotm * 2.0);
    assertEquals(0.0, slowStationary.defenseValuePerSecond(2.0, 4.6, false), 1e-12);
  }
}
