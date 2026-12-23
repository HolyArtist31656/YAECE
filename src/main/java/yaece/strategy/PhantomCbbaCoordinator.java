// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Zero-radio deterministic alliance task coordinator, inspired by the Consensus-Based Bundle
 * Algorithm (CBBA). It makes one greedy pass over the bids, highest score first, and gives each robot
 * at most one task.
 *
 * <p>Because FRC prohibits robot-to-robot radio communication during matches, each allied robot
 * executes this identical deterministic solver on shared observations (FMS match state, tracked
 * positions, and slot occupancy) with canonical tie-breaking by {@code teamNumber} and {@code
 * taskId} so teammates implicitly converge on conflict-free task partitions.
 */
public final class PhantomCbbaCoordinator {

  /** Immutable alliance agent bid entry for a candidate task. */
  public record AgentTaskBid(int teamNumber, String taskId, double bidScore, boolean agentActive) {
    public AgentTaskBid {
      if (teamNumber <= 0) {
        throw new IllegalArgumentException("teamNumber must be > 0");
      }
      Objects.requireNonNull(taskId, "taskId must not be null");
      if (taskId.isBlank()) {
        throw new IllegalArgumentException("taskId must not be blank");
      }
      if (!Double.isFinite(bidScore)) {
        throw new IllegalArgumentException("bidScore must be finite");
      }
    }
  }

  private PhantomCbbaCoordinator() {}

  /**
   * Computes a conflict-free 1-to-1 task assignment mapping each active {@code teamNumber} to at
   * most one {@code taskId}, strictly pruning inactive/disabled agents and breaking exact bid ties
   * deterministically by lowest {@code teamNumber} then lexicographical {@code taskId}.
   *
   * @param bids all agent-task bids computed from shared observations
   * @return deterministic map of {@code teamNumber -> assigned taskId}
   */
  public static Map<Integer, String> assignTasks(List<AgentTaskBid> bids) {
    Objects.requireNonNull(bids, "bids must not be null");
    List<AgentTaskBid> eligible = new ArrayList<>(bids.size());
    for (int i = 0; i < bids.size(); i++) {
      AgentTaskBid b = bids.get(i);
      if (b.agentActive() && b.bidScore() > 0.0) {
        eligible.add(b);
      }
    }

    eligible.sort(
        Comparator.comparingDouble(AgentTaskBid::bidScore)
            .reversed()
            .thenComparingInt(AgentTaskBid::teamNumber)
            .thenComparing(AgentTaskBid::taskId));

    Map<Integer, String> assignment = new LinkedHashMap<>();
    Map<String, Integer> claimedTasks = new LinkedHashMap<>();

    for (int i = 0; i < eligible.size(); i++) {
      AgentTaskBid bid = eligible.get(i);
      if (!assignment.containsKey(bid.teamNumber()) && !claimedTasks.containsKey(bid.taskId())) {
        assignment.put(bid.teamNumber(), bid.taskId());
        claimedTasks.put(bid.taskId(), bid.teamNumber());
      }
    }
    return assignment;
  }
}
