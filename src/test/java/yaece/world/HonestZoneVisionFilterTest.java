// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import yaece.world.HonestZoneVisionFilter.CandidatePiece;
import yaece.world.HonestZoneVisionFilter.Config;
import yaece.world.HonestZoneVisionFilter.FilterResult;

class HonestZoneVisionFilterTest {

  @Test
  void excludesOpposingAllianceZoneAndCapsOnboardAndDriverStationDetections() {
    HonestZoneVisionFilter filter = new HonestZoneVisionFilter(Config.REBUILT_2026_BLUE);
    List<CandidatePiece> candidates = new ArrayList<>();
    // 30 nearby onboard pieces in Neutral Zone
    for (int i = 0; i < 30; i++) {
      candidates.add(new CandidatePiece(i, 1.27 - i * 0.05, 2.035, 0.075, 0.9));
    }
    // 18 far Alliance-zone pieces visible only to Driver Station camera
    for (int i = 0; i < 18; i++) {
      candidates.add(new CandidatePiece(100 + i, 7.27 - i * 0.1, -2.965, 0.075, 0.8));
    }
    // 5 opposing Alliance-zone pieces that must always be excluded
    for (int i = 0; i < 5; i++) {
      candidates.add(new CandidatePiece(200 + i, -3.73 - i * 0.2, 0.035, 0.075, 0.95));
    }

    FilterResult res = filter.filter(1.0, 0.77, 2.035, candidates);
    assertEquals(24, res.onboardDetections().size());
    assertEquals(12, res.driverStationDetections().size());
    assertTrue(
        res.allObservations().stream()
            .noneMatch(p -> p.xMeters() <= Config.REBUILT_2026_BLUE.opposingZoneMaxXMeters()));
  }

  @Test
  void occludesGamePiecesBehindHubCircle() {
    assertTrue(HonestZoneVisionFilter.isOccludedByCircle(6.27, 0.0, 1.27, 0.0, 3.645, 0.0, 0.75));
    assertFalse(
        HonestZoneVisionFilter.isOccludedByCircle(6.27, 2.535, 1.27, 2.535, 3.645, 0.0, 0.75));

    HonestZoneVisionFilter filter = new HonestZoneVisionFilter(Config.REBUILT_2026_BLUE);
    CandidatePiece occluded = new CandidatePiece(1, 1.77, 0.0, 0.075, 0.9);
    CandidatePiece clear = new CandidatePiece(2, 1.77, 2.535, 0.075, 0.9);
    FilterResult res = filter.filter(1.0, 5.77, 0.0, List.of(occluded, clear));
    assertEquals(1, res.onboardDetections().size());
    assertEquals(2, res.onboardDetections().get(0).id());
  }

  @Test
  void decaysNeutralBeliefPriorOverTimeAndReplenishesOnSelfScoredReport() {
    HonestZoneVisionFilter filter = new HonestZoneVisionFilter(Config.REBUILT_2026_BLUE);
    filter.filter(0.0, 6.27, 2.035, List.of());
    FilterResult after10s = filter.filter(10.0, 6.27, 2.035, List.of());
    assertEquals(169.0, after10s.beliefNeutralNorth(), 1e-6);
    assertEquals(169.0, after10s.beliefNeutralSouth(), 1e-6);
    assertEquals(2, after10s.syntheticNeutralPriors().size());

    filter.reportSelfScoredPieces(10);
    assertEquals(174.0, filter.getBeliefNeutralNorth(), 1e-6);
    assertEquals(174.0, filter.getBeliefNeutralSouth(), 1e-6);
  }

  @Test
  void updatesNeutralBeliefFromOnboardCameraSweepWithoutGroundTruth() {
    HonestZoneVisionFilter filter = new HonestZoneVisionFilter(Config.REBUILT_2026_BLUE);
    List<CandidatePiece> northSweep =
        List.of(
            new CandidatePiece(1, 0.77, -1.465, 0.075, 0.9),
            new CandidatePiece(2, 0.47, -1.965, 0.075, 0.9));
    FilterResult res = filter.filter(1.0, 1.27, -1.465, northSweep);
    // 0.85 * 180 + 0.15 * (2 * 4.0) = 153.0 + 1.2 = 154.2
    assertEquals(154.2, res.beliefNeutralNorth(), 1e-6);
    assertEquals(180.0, res.beliefNeutralSouth(), 1e-6);
    // Only South gets a synthetic prior because North has live onboard detections
    assertEquals(1, res.syntheticNeutralPriors().size());
    assertEquals(-102, res.syntheticNeutralPriors().get(0).id());
  }
}
