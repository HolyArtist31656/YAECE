// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.console;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import yaece.season.AllianceSide;

/**
 * Standard 6-robot FRC alliance station slots for pre-match ACTIVE / DNS console toggles published
 * under {@code yaece/console/dns/*}.
 */
public enum AllianceSlot {
  /** Red alliance driver station 1 ({@code yaece/console/dns/red1}). */
  RED_1(AllianceSide.RED, 1, "red1"),
  /** Red alliance driver station 2 ({@code yaece/console/dns/red2}). */
  RED_2(AllianceSide.RED, 2, "red2"),
  /** Red alliance driver station 3 ({@code yaece/console/dns/red3}). */
  RED_3(AllianceSide.RED, 3, "red3"),
  /** Blue alliance driver station 1 ({@code yaece/console/dns/blue1}). */
  BLUE_1(AllianceSide.BLUE, 1, "blue1"),
  /** Blue alliance driver station 2 ({@code yaece/console/dns/blue2}). */
  BLUE_2(AllianceSide.BLUE, 2, "blue2"),
  /** Blue alliance driver station 3 ({@code yaece/console/dns/blue3}). */
  BLUE_3(AllianceSide.BLUE, 3, "blue3");

  static final AllianceSlot[] VALUES = values();
  private static final List<AllianceSlot> RED_SLOTS = List.of(RED_1, RED_2, RED_3);
  private static final List<AllianceSlot> BLUE_SLOTS = List.of(BLUE_1, BLUE_2, BLUE_3);

  private final AllianceSide alliance;
  private final int station;
  private final String ntKey;

  AllianceSlot(AllianceSide alliance, int station, String ntKey) {
    this.alliance = alliance;
    this.station = station;
    this.ntKey = ntKey;
  }

  /** Returns the alliance color for this station slot. */
  public AllianceSide alliance() {
    return alliance;
  }

  /** Returns the 1-based driver station number (1, 2, or 3). */
  public int station() {
    return station;
  }

  /** Returns the NetworkTables topic leaf key under {@code yaece/console/dns/} (e.g. {@code red1}). */
  public String ntKey() {
    return ntKey;
  }

  /**
   * Returns the three ordered station slots (1, 2, 3) for {@code alliance}.
   *
   * @param alliance Red or Blue alliance.
   * @return Unmodifiable list of 3 slots.
   */
  public static List<AllianceSlot> forAlliance(AllianceSide alliance) {
    Objects.requireNonNull(alliance, "alliance must not be null");
    return alliance == AllianceSide.RED ? RED_SLOTS : BLUE_SLOTS;
  }

  /**
   * Resolves a slot from alliance color and 1-based station number (1..3).
   *
   * @param alliance Red or Blue alliance.
   * @param station Station index in {@code [1, 3]}.
   * @return Matching {@link AllianceSlot}.
   */
  public static AllianceSlot of(AllianceSide alliance, int station) {
    Objects.requireNonNull(alliance, "alliance must not be null");
    if (station < 1 || station > 3) {
      throw new IllegalArgumentException("station must be in [1, 3], got " + station);
    }
    return forAlliance(alliance).get(station - 1);
  }

  /**
   * Parses an NT4 key or enum name (e.g. {@code "red1"} or {@code "RED_1"}) into an {@link
   * AllianceSlot}.
   *
   * @param raw Raw slot identifier.
   * @return Matching slot, or empty if unrecognized.
   */
  public static Optional<AllianceSlot> fromNtKey(String raw) {
    if (raw == null || raw.isBlank()) {
      return Optional.empty();
    }
    String normalized = raw.trim().toLowerCase(Locale.ROOT).replace("_", "");
    for (AllianceSlot slot : VALUES) {
      if (slot.ntKey.equals(normalized)) {
        return Optional.of(slot);
      }
    }
    return Optional.empty();
  }
}
