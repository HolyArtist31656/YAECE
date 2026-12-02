// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/**
 * Immutable Schmitt-trigger scoring cycle configuration. Scales automatically across hopper
 * capacities (from 1-piece robots to 40-piece high-capacity hoppers) and supports per-field builder
 * overrides.
 */
public record TacticalCycleConfig(
    double scoreEnterFraction,
    int scoreExitMinHeld,
    double lowWindowLeadSec,
    double lowWindowScoreFraction) {

  public static final double DEFAULT_SCORE_ENTER_FRACTION = 0.40;
  public static final int DEFAULT_SCORE_EXIT_MIN_HELD = 0;
  public static final double DEFAULT_LOW_WINDOW_LEAD_SEC = 4.5;
  public static final double DEFAULT_LOW_WINDOW_SCORE_FRACTION = 0.20;

  public TacticalCycleConfig {
    if (!Double.isFinite(scoreEnterFraction)
        || scoreEnterFraction <= 0.0
        || scoreEnterFraction > 1.0) {
      throw new IllegalArgumentException("scoreEnterFraction must be in (0, 1.0]");
    }
    if (scoreExitMinHeld < 0) {
      throw new IllegalArgumentException("scoreExitMinHeld must be >= 0");
    }
    if (!Double.isFinite(lowWindowLeadSec) || lowWindowLeadSec < 0.0) {
      throw new IllegalArgumentException("lowWindowLeadSec must be finite and >= 0");
    }
    if (!Double.isFinite(lowWindowScoreFraction)
        || lowWindowScoreFraction <= 0.0
        || lowWindowScoreFraction > 1.0) {
      throw new IllegalArgumentException("lowWindowScoreFraction must be in (0, 1.0]");
    }
  }

  public static TacticalCycleConfig defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .scoreEnterFraction(scoreEnterFraction)
        .scoreExitMinHeld(scoreExitMinHeld)
        .lowWindowLeadSec(lowWindowLeadSec)
        .lowWindowScoreFraction(lowWindowScoreFraction);
  }

  /** Computes the integer held-piece threshold to enter {@link EncounterIntent#SCORE}. */
  public int scoreEnterCount(int maxCapacity) {
    if (maxCapacity <= 1) {
      return 1;
    }
    return Math.max(1, (int) Math.round(maxCapacity * scoreEnterFraction));
  }

  /** Computes the reduced held-piece threshold to dump before a shift or match buzzer. */
  public int lowWindowScoreCount(int maxCapacity) {
    if (maxCapacity <= 1) {
      return 1;
    }
    return Math.max(1, (int) Math.round(maxCapacity * lowWindowScoreFraction));
  }

  public static final class Builder {
    private double scoreEnterFraction = DEFAULT_SCORE_ENTER_FRACTION;
    private int scoreExitMinHeld = DEFAULT_SCORE_EXIT_MIN_HELD;
    private double lowWindowLeadSec = DEFAULT_LOW_WINDOW_LEAD_SEC;
    private double lowWindowScoreFraction = DEFAULT_LOW_WINDOW_SCORE_FRACTION;

    private Builder() {}

    public Builder scoreEnterFraction(double v) {
      this.scoreEnterFraction = v;
      return this;
    }

    public Builder scoreExitMinHeld(int v) {
      this.scoreExitMinHeld = v;
      return this;
    }

    public Builder lowWindowLeadSec(double v) {
      this.lowWindowLeadSec = v;
      return this;
    }

    public Builder lowWindowScoreFraction(double v) {
      this.lowWindowScoreFraction = v;
      return this;
    }

    public TacticalCycleConfig build() {
      return new TacticalCycleConfig(
          scoreEnterFraction, scoreExitMinHeld, lowWindowLeadSec, lowWindowScoreFraction);
    }
  }
}
