// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SlotAndAmplifySchedulingTest {

  @Test
  void nextSlotOptimizerPrioritizesSupermodularThresholdCompletionAndDropsPostThresholdBonus() {
    long levelMask = 0b11111L; // 5-slot Reef level threshold
    ScoringGridState fourFilled =
        ScoringGridState.empty(12).markOccupied(0).markOccupied(1).markOccupied(2).markOccupied(3);

    NextSlotOptimizer.SlotCandidate finishLevel =
        new NextSlotOptimizer.SlotCandidate(4, 3.0, 5.0, levelMask, 5, 6.0, 1.0, 0.0);
    NextSlotOptimizer.SlotCandidate highBaseOther =
        new NextSlotOptimizer.SlotCandidate(8, 5.0, 5.0, 0L, 0, 0.0, 0.0, 0.0);

    NextSlotOptimizer.SlotSelection pick =
        NextSlotOptimizer.selectBestSlot(fourFilled, List.of(finishLevel, highBaseOther), 10.0)
            .orElseThrow();
    assertEquals(4, pick.slotIndex());

    // Once threshold is met (5 occupied), slot 5 in same level gets zero extra RP bonus
    ScoringGridState fiveFilled = fourFilled.markOccupied(4);
    NextSlotOptimizer.SlotCandidate extraSameLevel =
        new NextSlotOptimizer.SlotCandidate(5, 3.0, 5.0, levelMask | (1L << 5), 5, 6.0, 1.0, 0.0);
    NextSlotOptimizer.SlotSelection postPick =
        NextSlotOptimizer.selectBestSlot(fiveFilled, List.of(extraSameLevel, highBaseOther), 10.0)
            .orElseThrow();
    assertEquals(8, postPick.slotIndex());
  }

  @Test
  void amplifySchedulerHoldsMidMatchAndRelaxesThresholdNearEndgame() {
    AmplifyWindowScheduler scheduler = new AmplifyWindowScheduler(4, 20.0, 2.0, 5.0, 2.0);
    assertEquals(4, scheduler.batchThreshold(90.0));
    assertEquals(10.0, scheduler.netGainPoints(4), 1e-9);
    assertEquals(
        AmplifyWindowScheduler.Action.STAGE_AND_HOLD, scheduler.recommend(2, 90.0, false, true));
    assertEquals(
        AmplifyWindowScheduler.Action.TRIGGER_AMPLIFY_NOW,
        scheduler.recommend(4, 90.0, false, true));

    // Endgame relaxation prevents stranding stored charge with 4 s left
    assertTrue(scheduler.batchThreshold(4.0) <= 2);
    assertEquals(
        AmplifyWindowScheduler.Action.TRIGGER_AMPLIFY_NOW,
        scheduler.recommend(2, 4.0, false, true));
  }
}
