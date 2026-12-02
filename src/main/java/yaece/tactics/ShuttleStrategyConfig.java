// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/**
 * Immutable configuration for Neutral-to-Alliance shuttling during inactive scoring shifts and
 * pre-filling the hopper before the scoring window activates.
 */
public record ShuttleStrategyConfig(
    boolean enableInactiveShuttling,
    double inactivePreloadLeadSec,
    double shuttleEnterFraction,
    int shuttleExitMaxHeld) {

  public static final boolean DEFAULT_ENABLE_INACTIVE_SHUTTLING = true;
  public static final double DEFAULT_INACTIVE_PRELOAD_LEAD_SEC = 6.5;
  public static final double DEFAULT_SHUTTLE_ENTER_FRACTION = 0.40;
  public static final int DEFAULT_SHUTTLE_EXIT_MAX_HELD = 2;

  public ShuttleStrategyConfig {
    if (!Double.isFinite(inactivePreloadLeadSec) || inactivePreloadLeadSec < 0.0) {
      throw new IllegalArgumentException("inactivePreloadLeadSec must be finite and >= 0");
    }
    if (!Double.isFinite(shuttleEnterFraction)
        || shuttleEnterFraction <= 0.0
        || shuttleEnterFraction > 1.0) {
      throw new IllegalArgumentException("shuttleEnterFraction must be in (0, 1.0]");
    }
    if (shuttleExitMaxHeld < 0) {
      throw new IllegalArgumentException("shuttleExitMaxHeld must be >= 0");
    }
  }

  public static ShuttleStrategyConfig defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .enableInactiveShuttling(enableInactiveShuttling)
        .inactivePreloadLeadSec(inactivePreloadLeadSec)
        .shuttleEnterFraction(shuttleEnterFraction)
        .shuttleExitMaxHeld(shuttleExitMaxHeld);
  }

  /**
   * Returns true if shuttling is permitted right now (site inactive and more than {@link
   * #inactivePreloadLeadSec()} remains before activation).
   */
  public boolean isShuttlingAllowed(boolean siteActive, double secondsRemainingInWindow) {
    return enableInactiveShuttling
        && !siteActive
        && secondsRemainingInWindow > inactivePreloadLeadSec;
  }

  public int shuttleEnterCount(int maxCapacity) {
    if (maxCapacity <= 1) {
      return 1;
    }
    return Math.max(1, (int) Math.round(maxCapacity * shuttleEnterFraction));
  }

  public static final class Builder {
    private boolean enableInactiveShuttling = DEFAULT_ENABLE_INACTIVE_SHUTTLING;
    private double inactivePreloadLeadSec = DEFAULT_INACTIVE_PRELOAD_LEAD_SEC;
    private double shuttleEnterFraction = DEFAULT_SHUTTLE_ENTER_FRACTION;
    private int shuttleExitMaxHeld = DEFAULT_SHUTTLE_EXIT_MAX_HELD;

    private Builder() {}

    public Builder enableInactiveShuttling(boolean v) {
      this.enableInactiveShuttling = v;
      return this;
    }

    public Builder inactivePreloadLeadSec(double v) {
      this.inactivePreloadLeadSec = v;
      return this;
    }

    public Builder shuttleEnterFraction(double v) {
      this.shuttleEnterFraction = v;
      return this;
    }

    public Builder shuttleExitMaxHeld(int v) {
      this.shuttleExitMaxHeld = v;
      return this;
    }

    public ShuttleStrategyConfig build() {
      return new ShuttleStrategyConfig(
          enableInactiveShuttling,
          inactivePreloadLeadSec,
          shuttleEnterFraction,
          shuttleExitMaxHeld);
    }
  }
}
