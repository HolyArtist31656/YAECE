// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

/**
 * Immutable 64-slot bitmask state tracker for pick-and-place FRC scoring grids (such as 2025
 * REEFSCAPE Reef branches or 2023 CHARGED UP 27-node grids).
 *
 * <p>Supports deterministic updates from own-robot confirmations, operator overrides, and vision
 * checks with zero heap allocation on queries.
 *
 * @param slotCount total slots tracked in {@code [1, 64]}
 * @param occupiedMask bitmask where bit {@code i} is 1 when slot {@code i} is occupied
 */
public record ScoringGridState(int slotCount, long occupiedMask) {

  public ScoringGridState {
    if (slotCount < 1 || slotCount > 64) {
      throw new IllegalArgumentException("slotCount must be in [1, 64]");
    }
    long validMask = (slotCount == 64) ? -1L : ((1L << slotCount) - 1L);
    occupiedMask &= validMask;
  }

  /**
   * Creates an empty grid with {@code slotCount} slots.
   *
   * @param slotCount total number of slots in {@code [1, 64]}
   * @return empty grid state
   */
  public static ScoringGridState empty(int slotCount) {
    return new ScoringGridState(slotCount, 0L);
  }

  /**
   * Returns true if {@code slotIndex} is currently occupied.
   *
   * @param slotIndex zero-based slot index
   * @return true if occupied
   */
  public boolean isOccupied(int slotIndex) {
    checkIndex(slotIndex);
    return (occupiedMask & (1L << slotIndex)) != 0L;
  }

  /**
   * Returns a new state with {@code slotIndex} marked occupied.
   *
   * @param slotIndex zero-based slot index
   * @return updated immutable state
   */
  public ScoringGridState markOccupied(int slotIndex) {
    checkIndex(slotIndex);
    return new ScoringGridState(slotCount, occupiedMask | (1L << slotIndex));
  }

  /**
   * Returns a new state with {@code slotIndex} cleared (operator override or vision correction).
   *
   * @param slotIndex zero-based slot index
   * @return updated immutable state
   */
  public ScoringGridState markEmpty(int slotIndex) {
    checkIndex(slotIndex);
    return new ScoringGridState(slotCount, occupiedMask & ~(1L << slotIndex));
  }

  /**
   * Returns the total number of occupied slots across the grid.
   *
   * @return occupied slot count
   */
  public int occupiedCount() {
    return Long.bitCount(occupiedMask);
  }

  /**
   * Returns the number of occupied slots within a specific subset mask (such as one Reef level or
   * one 3-node Link).
   *
   * @param subsetMask bitmask defining the level or link group
   * @return occupied count inside {@code subsetMask}
   */
  public int occupiedInMask(long subsetMask) {
    return Long.bitCount(occupiedMask & subsetMask);
  }

  private void checkIndex(int slotIndex) {
    if (slotIndex < 0 || slotIndex >= slotCount) {
      throw new IndexOutOfBoundsException(
          "slotIndex " + slotIndex + " out of [0, " + slotCount + ")");
    }
  }
}
