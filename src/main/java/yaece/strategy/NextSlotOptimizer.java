// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Real-time next-slot marginal utility optimizer for pick-and-place FRC games.
 *
 * <p>Evaluates {@code U(s) = (basePoints + deltaGroupBonus + rpWeight * deltaRp + unlockBonus) /
 * max(T_min, predictedCycleSec)}, explicitly capturing the regime shift from supermodular
 * pre-threshold completion (finishing a Link or an RP level requirement) to submodular
 * post-threshold diminishing returns.
 */
public final class NextSlotOptimizer {

  /** Immutable candidate slot specification. */
  public record SlotCandidate(
      int slotIndex,
      double basePoints,
      double predictedCycleSec,
      long groupMask,
      int groupThresholdCount,
      double groupCompletionBonusPoints,
      double groupRpContribution,
      double unlockBonusPoints) {

    public SlotCandidate {
      if (slotIndex < 0 || slotIndex >= 64) {
        throw new IllegalArgumentException("slotIndex must be in [0, 63]");
      }
      if (!Double.isFinite(basePoints) || basePoints < 0.0) {
        throw new IllegalArgumentException("basePoints must be finite and >= 0");
      }
      if (!Double.isFinite(predictedCycleSec) || predictedCycleSec <= 0.0) {
        throw new IllegalArgumentException("predictedCycleSec must be finite and > 0");
      }
      if (groupThresholdCount < 0) {
        throw new IllegalArgumentException("groupThresholdCount must be >= 0");
      }
      if (!Double.isFinite(groupCompletionBonusPoints)
          || !Double.isFinite(groupRpContribution)
          || !Double.isFinite(unlockBonusPoints)) {
        throw new IllegalArgumentException("Bonus values must be finite");
      }
    }
  }

  /** Selected slot and its computed marginal utility in effective points per second. */
  public record SlotSelection(int slotIndex, double marginalValuePerSecond) {}

  private static final double MIN_CYCLE_TIME_SEC = 0.25;

  private NextSlotOptimizer() {}

  /**
   * Computes marginal value per second for placing into {@code slot} given current {@code grid}
   * state and RP priority weight {@code rpWeightPoints}.
   *
   * @param grid current immutable slot occupancy state
   * @param slot candidate slot specification
   * @param rpWeightPoints effective point value assigned to completing an RP threshold
   * @return marginal value per second (or {@code -1.0} if the slot is already occupied)
   */
  public static double evaluateUtility(
      ScoringGridState grid, SlotCandidate slot, double rpWeightPoints) {
    Objects.requireNonNull(grid, "grid must not be null");
    Objects.requireNonNull(slot, "slot must not be null");
    if (!Double.isFinite(rpWeightPoints) || rpWeightPoints < 0.0) {
      throw new IllegalArgumentException("rpWeightPoints must be finite and >= 0");
    }
    if (grid.isOccupied(slot.slotIndex())) {
      return -1.0;
    }

    double bonus = 0.0;
    if (slot.groupMask() != 0L && slot.groupThresholdCount() > 0) {
      int currentInGroup = grid.occupiedInMask(slot.groupMask());
      int remainingBeforeThreshold = slot.groupThresholdCount() - currentInGroup;
      if (remainingBeforeThreshold == 1) {
        // Supermodular completion jump: this exact placement finishes the Link or RP level.
        bonus = slot.groupCompletionBonusPoints() + rpWeightPoints * slot.groupRpContribution();
      } else if (remainingBeforeThreshold > 1) {
        // Fractional progress credit toward threshold, strictly smaller than completion jump.
        double progressShare = 1.0 / remainingBeforeThreshold;
        bonus =
            0.5
                * progressShare
                * (slot.groupCompletionBonusPoints() + rpWeightPoints * slot.groupRpContribution());
      }
      // If remainingBeforeThreshold <= 0, threshold is already met -> 0 extra RP/group bonus.
    }

    double denom = Math.max(MIN_CYCLE_TIME_SEC, slot.predictedCycleSec());
    return (slot.basePoints() + bonus + slot.unlockBonusPoints()) / denom;
  }

  /**
   * Selects the highest marginal value-per-second open slot from {@code candidates}. Ties break
   * deterministically by lowest {@code slotIndex}.
   *
   * @param grid current immutable slot occupancy state
   * @param candidates candidate slot definitions
   * @param rpWeightPoints effective point weight for RP thresholds
   * @return best open slot selection, or empty if all candidates are occupied
   */
  public static Optional<SlotSelection> selectBestSlot(
      ScoringGridState grid, List<SlotCandidate> candidates, double rpWeightPoints) {
    Objects.requireNonNull(grid, "grid must not be null");
    Objects.requireNonNull(candidates, "candidates must not be null");
    int bestSlot = -1;
    double bestUtility = -1.0;
    for (int i = 0; i < candidates.size(); i++) {
      SlotCandidate c = candidates.get(i);
      double u = evaluateUtility(grid, c, rpWeightPoints);
      boolean better = u > bestUtility + 1e-12;
      boolean tieBreak =
          Math.abs(u - bestUtility) <= 1e-12 && (bestSlot < 0 || c.slotIndex() < bestSlot);
      if (u >= 0.0 && (better || tieBreak)) {
        bestUtility = u;
        bestSlot = c.slotIndex();
      }
    }
    return bestSlot < 0 ? Optional.empty() : Optional.of(new SlotSelection(bestSlot, bestUtility));
  }
}
