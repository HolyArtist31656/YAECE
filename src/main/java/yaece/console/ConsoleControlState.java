// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.console;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import yaece.ledger.OptimizationObjective;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;

/**
 * Immutable snapshot of the live Driver Station / NT4 strategy toggles, including per-slot
 * pre-match ACTIVE / DNS robot flags ({@code true} = DNS, {@code false} = ACTIVE).
 *
 * @param playMode Current tactical play mode (offense or defense).
 * @param defenseStrategyMode Defense targeting strategy mode.
 * @param optimizationObjective Match points vs. ranking points objective.
 * @param dnsBySlot Unmodifiable map from each {@link AllianceSlot} to its DNS boolean ({@code true}
 *     when marked DNS, {@code false} when ACTIVE).
 */
public record ConsoleControlState(
    PlayMode playMode,
    DefenseStrategyMode defenseStrategyMode,
    OptimizationObjective optimizationObjective,
    Map<AllianceSlot, Boolean> dnsBySlot) {

  public static final ConsoleControlState DEFAULT =
      new ConsoleControlState(
          PlayMode.OFFENSE, DefenseStrategyMode.AUTO_ADAPTIVE, OptimizationObjective.MATCH_POINTS);

  public ConsoleControlState {
    Objects.requireNonNull(playMode, "playMode must not be null");
    Objects.requireNonNull(defenseStrategyMode, "defenseStrategyMode must not be null");
    Objects.requireNonNull(optimizationObjective, "optimizationObjective must not be null");
    EnumMap<AllianceSlot, Boolean> normalized = new EnumMap<>(AllianceSlot.class);
    for (AllianceSlot slot : AllianceSlot.VALUES) {
      normalized.put(slot, Boolean.FALSE);
    }
    if (dnsBySlot != null) {
      for (Map.Entry<AllianceSlot, Boolean> entry : dnsBySlot.entrySet()) {
        AllianceSlot slot =
            Objects.requireNonNull(entry.getKey(), "dnsBySlot key must not be null");
        Boolean dns = Objects.requireNonNull(entry.getValue(), "dnsBySlot value must not be null");
        normalized.put(slot, dns);
      }
    }
    dnsBySlot = Collections.unmodifiableMap(normalized);
  }

  /**
   * Backward-compatible 3-argument constructor defaulting all 6 alliance slots to ACTIVE ({@code
   * dns == false}).
   */
  public ConsoleControlState(
      PlayMode playMode,
      DefenseStrategyMode defenseStrategyMode,
      OptimizationObjective optimizationObjective) {
    this(playMode, defenseStrategyMode, optimizationObjective, Map.of());
  }

  /** Returns true if {@code slot} is currently marked DNS ({@code participating == false}). */
  public boolean isSlotDns(AllianceSlot slot) {
    Objects.requireNonNull(slot, "slot must not be null");
    return Boolean.TRUE.equals(dnsBySlot.get(slot));
  }

  /** Returns true if {@code slot} is currently ACTIVE ({@code dns == false}). */
  public boolean isSlotParticipating(AllianceSlot slot) {
    return !isSlotDns(slot);
  }

  /** Returns an unmodifiable set of all alliance slots currently marked DNS. */
  public Set<AllianceSlot> dnsSlots() {
    EnumSet<AllianceSlot> set = EnumSet.noneOf(AllianceSlot.class);
    for (AllianceSlot slot : AllianceSlot.VALUES) {
      if (isSlotDns(slot)) {
        set.add(slot);
      }
    }
    return Collections.unmodifiableSet(set);
  }

  /** Returns the number of ACTIVE (non-DNS) robots on {@code alliance} (0..3). */
  public int activeRobotCount(AllianceSide alliance) {
    Objects.requireNonNull(alliance, "alliance must not be null");
    int count = 0;
    for (AllianceSlot slot : AllianceSlot.forAlliance(alliance)) {
      if (isSlotParticipating(slot)) {
        count++;
      }
    }
    return count;
  }

  /** Returns true if any alliance slot is currently marked DNS. */
  public boolean hasAnyDns() {
    for (Boolean dns : dnsBySlot.values()) {
      if (Boolean.TRUE.equals(dns)) {
        return true;
      }
    }
    return false;
  }

  /** Returns a copy of this state with {@code slot}'s DNS toggle updated. */
  public ConsoleControlState withSlotDns(AllianceSlot slot, boolean dns) {
    Objects.requireNonNull(slot, "slot must not be null");
    if (isSlotDns(slot) == dns) {
      return this;
    }
    EnumMap<AllianceSlot, Boolean> updated = new EnumMap<>(dnsBySlot);
    updated.put(slot, dns);
    return new ConsoleControlState(playMode, defenseStrategyMode, optimizationObjective, updated);
  }

  /** Safely parses an enum string from NetworkTables, returning {@code fallback} if invalid. */
  public static <E extends Enum<E>> E parseOrDefault(Class<E> enumClass, String raw, E fallback) {
    Objects.requireNonNull(enumClass, "enumClass must not be null");
    if (fallback != null && fallback.name().equals(raw)) {
      return fallback;
    }
    if (raw == null || raw.isBlank()) {
      return fallback;
    }
    try {
      return Enum.valueOf(enumClass, raw.trim().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException ex) {
      return fallback;
    }
  }
}
