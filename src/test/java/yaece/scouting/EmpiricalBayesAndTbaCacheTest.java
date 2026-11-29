// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class EmpiricalBayesAndTbaCacheTest {

  @Test
  void offlineTbaEventCacheResolvesMatchRosterAndStatboticsPriors() {
    String json =
        "{\n"
            + "  \"eventKey\": \"2027mndu\",\n"
            + "  \"seasonYear\": 2027,\n"
            + "  \"generatedEpochSec\": 1795900000,\n"
            + "  \"matches\": [\n"
            + "    {\"matchNumber\": 1, \"redTeams\": [2181, 254, 1678], \"blueTeams\": [6328, 2056, 1114]}\n"
            + "  ],\n"
            + "  \"statboticsPriors\": [\n"
            + "    {\"teamNumber\": 6328, \"epaTotal\": 68.5, \"epaAuto\": 18.0, \"epaTeleop\": 40.5, "
            + "\"epaEndgame\": 10.0, \"normEpa\": 2010.0, \"climbSuccessRate\": 0.92}\n"
            + "  ],\n"
            + "  \"oprs\": {\"frc6328\": 65.2, \"frc2056\": 71.0}\n"
            + "}\n";

    TbaEventCache cache = TbaEventCache.fromJson(json);
    assertEquals("2027mndu", cache.eventKey());
    assertEquals(65.2, cache.oprs().get(6328), 1e-9);

    Optional<MatchRoster> rosterOpt = cache.rosterForMatch(1, 2181);
    assertTrue(rosterOpt.isPresent());
    MatchRoster roster = rosterOpt.get();
    assertTrue(roster.isAlly(254));
    assertTrue(roster.isAlly(1678));
    assertTrue(roster.isOpponent(6328));

    TbaEventCache.StatboticsTeamPrior prior = cache.priorForTeam(6328).orElseThrow();
    assertEquals(68.5, prior.epaTotal(), 1e-9);
    assertEquals(0.92, prior.climbSuccessRate(), 1e-9);
  }

  @Test
  void normalNormalAndBetaBinomialShrinkagePreventSmallSampleExtremes() {
    double match0 = EmpiricalBayesTeamEstimator.normalNormalShrinkage(40.0, 80.0, 0, 100.0, 50.0);
    double match1 = EmpiricalBayesTeamEstimator.normalNormalShrinkage(40.0, 80.0, 1, 100.0, 50.0);
    double match8 = EmpiricalBayesTeamEstimator.normalNormalShrinkage(40.0, 80.0, 8, 100.0, 50.0);
    assertEquals(40.0, match0, 1e-9);
    assertTrue(match1 > 45.0 && match1 < 60.0);
    assertTrue(match8 > 70.0 && match8 < 80.0);

    double climb1of1 = EmpiricalBayesTeamEstimator.betaBinomialShrinkage(1, 1, 2.0, 2.0);
    assertTrue(climb1of1 > 0.5 && climb1of1 < 0.8);
  }

  @Test
  void huberMeanAndDisabledExclusionResistOutliersAndDisconnects() {
    double[] withOutlier = {20.0, 21.0, 19.5, 20.5, 20.0, 95.0};
    double robust = EmpiricalBayesTeamEstimator.huberMean(withOutlier);
    assertTrue(robust < 23.0, "Huber mean should damp single extreme outlier, got " + robust);

    EmpiricalBayesTeamEstimator.MatchSample[] samples = {
      new EmpiricalBayesTeamEstimator.MatchSample(30.0, false),
      new EmpiricalBayesTeamEstimator.MatchSample(32.0, false),
      new EmpiricalBayesTeamEstimator.MatchSample(0.0, true),
      new EmpiricalBayesTeamEstimator.MatchSample(31.0, false)
    };
    EmpiricalBayesTeamEstimator.ActiveAndReliabilityEstimate est =
        EmpiricalBayesTeamEstimator.estimateActiveAndReliability(
            samples, 28.0, 9.0, 9.0, 0.5, 9.5);
    assertEquals(3, est.activeMatchCount());
    assertTrue(est.shrunkenActiveRate() > 29.5);
    assertTrue(est.disconnectProbability() > 0.05 && est.disconnectProbability() < 0.25);
  }
}
