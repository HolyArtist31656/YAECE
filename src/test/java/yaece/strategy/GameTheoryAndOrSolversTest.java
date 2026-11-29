// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GameTheoryAndOrSolversTest {

  @Test
  void endgameStoppingSolverSqueezesExtraCycleWhenTimeAllowsAndDepartsAtThreshold() {
    EndgameStoppingSolver.StoppingDecision early =
        EndgameStoppingSolver.solve(22.0, 6.0, 5.0, 3.0, 5.0, 12.0, 0.9);
    assertFalse(early.departToClimbNow());

    EndgameStoppingSolver.StoppingDecision tight =
        EndgameStoppingSolver.solve(9.0, 6.0, 5.0, 3.0, 5.0, 12.0, 0.9);
    assertTrue(tight.departToClimbNow());
    assertEquals(10.8, tight.expectedValueIfClimbNow(), 1e-9);
  }

  @Test
  void wpaArbiterShiftsFromLeadProtectionToRpChaseAndLateComebackVariance() {
    WpaObjectiveArbiter.ObjectiveWeights tied = WpaObjectiveArbiter.arbitrate(0.0, 60.0, true);
    WpaObjectiveArbiter.ObjectiveWeights bigLead = WpaObjectiveArbiter.arbitrate(45.0, 20.0, true);
    WpaObjectiveArbiter.ObjectiveWeights trailing =
        WpaObjectiveArbiter.arbitrate(-25.0, 20.0, true);

    assertEquals(0.5, tied.winProbability(), 1e-6);
    assertTrue(bigLead.rpPointWeight() > tied.rpPointWeight());
    assertTrue(bigLead.varianceTolerance() < tied.varianceTolerance());
    assertTrue(trailing.varianceTolerance() > tied.varianceTolerance());
  }

  @Test
  void rlsTrackerTracksDegradationWithBoundedCovariance() {
    OnlineCapabilityTracker rls = new OnlineCapabilityTracker(5.0, 2.0, 20.0, 0.96, 1.0);
    for (int i = 0; i < 25; i++) {
      rls.update(7.5);
    }
    assertTrue(rls.currentEstimate() > 7.0);
    assertTrue(rls.degradationRatio() > 1.4);
    assertTrue(rls.currentCovariance() >= 1e-4 && rls.currentCovariance() <= 10.0);
  }

  @Test
  void phantomCbbaAndBlottoAllocatorProduceDeterministicPartitions() {
    List<PhantomCbbaCoordinator.AgentTaskBid> bids =
        List.of(
            new PhantomCbbaCoordinator.AgentTaskBid(254, "L4_LEFT", 10.0, true),
            new PhantomCbbaCoordinator.AgentTaskBid(1678, "L4_LEFT", 10.0, true),
            new PhantomCbbaCoordinator.AgentTaskBid(1678, "L4_RIGHT", 9.0, true),
            new PhantomCbbaCoordinator.AgentTaskBid(2181, "L4_RIGHT", 12.0, false));
    Map<Integer, String> assigned = PhantomCbbaCoordinator.assignTasks(bids);
    assertEquals("L4_LEFT", assigned.get(254));
    assertEquals("L4_RIGHT", assigned.get(1678));
    assertFalse(assigned.containsKey(2181));

    Map<String, Integer> blotto =
        BlottoDefenseAllocator.allocate(
            List.of(
                new BlottoDefenseAllocator.CorridorSpec("CENTER", 3.0, 0.8, 0.2),
                new BlottoDefenseAllocator.CorridorSpec("SOURCE", 2.5, 0.7, 0.2)),
            2);
    assertEquals(1, blotto.get("CENTER"));
    assertEquals(1, blotto.get("SOURCE"));
  }
}
