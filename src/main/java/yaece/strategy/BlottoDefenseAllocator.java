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
 * Discrete Colonel Blotto multi-corridor defense allocator for FRC matches.
 *
 * <p>Allocates {@code defenderCount} (typically 1 or 2) defensive robots across contested field
 * corridors (chokepoints, loading lanes, scoring corridors) to maximize total expected points
 * denied per second with diminishing returns when stacking multiple defenders in a single corridor.
 */
public final class BlottoDefenseAllocator {

  /** Immutable contested corridor specification. */
  public record CorridorSpec(
      String corridorId,
      double activeTrafficPps,
      double susceptibility,
      double secondDefenderEfficiency) {

    public CorridorSpec {
      Objects.requireNonNull(corridorId, "corridorId must not be null");
      if (corridorId.isBlank()) {
        throw new IllegalArgumentException("corridorId must not be blank");
      }
      if (!Double.isFinite(activeTrafficPps) || activeTrafficPps < 0.0) {
        throw new IllegalArgumentException("activeTrafficPps must be finite and >= 0");
      }
      if (!Double.isFinite(susceptibility) || susceptibility < 0.0 || susceptibility > 1.0) {
        throw new IllegalArgumentException("susceptibility must be in [0, 1]");
      }
      if (!Double.isFinite(secondDefenderEfficiency)
          || secondDefenderEfficiency < 0.0
          || secondDefenderEfficiency > 1.0) {
        throw new IllegalArgumentException("secondDefenderEfficiency must be in [0, 1]");
      }
    }
  }

  private BlottoDefenseAllocator() {}

  /**
   * Computes the optimal discrete defender allocation across corridors using marginal-value
   * greedy-exact optimization under concave diminishing returns.
   *
   * @param corridors list of contested field corridors
   * @param defenderCount number of defenders to allocate (&gt;= 0)
   * @return deterministic map of {@code corridorId -> assigned defender count}
   */
  public static Map<String, Integer> allocate(List<CorridorSpec> corridors, int defenderCount) {
    Objects.requireNonNull(corridors, "corridors must not be null");
    if (defenderCount < 0) {
      throw new IllegalArgumentException("defenderCount must be >= 0");
    }
    List<CorridorSpec> sorted = new ArrayList<>(corridors);
    sorted.sort(Comparator.comparing(CorridorSpec::corridorId));

    Map<String, Integer> counts = new LinkedHashMap<>();
    for (CorridorSpec c : sorted) {
      counts.put(c.corridorId(), 0);
    }

    for (int d = 0; d < defenderCount; d++) {
      CorridorSpec best = null;
      double bestMarginal = 0.0;
      for (CorridorSpec c : sorted) {
        int current = counts.get(c.corridorId());
        double baseVal = c.activeTrafficPps() * c.susceptibility();
        double marginal =
            (current == 0)
                ? baseVal
                : baseVal * Math.pow(c.secondDefenderEfficiency(), current);
        if (marginal > bestMarginal + 1e-12) {
          bestMarginal = marginal;
          best = c;
        }
      }
      if (best == null) {
        break;
      }
      counts.put(best.corridorId(), counts.get(best.corridorId()) + 1);
    }
    return counts;
  }
}
