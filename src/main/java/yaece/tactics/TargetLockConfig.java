// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

/**
 * Immutable configuration for rolling game-piece target locking, unreachable-pocket timeout
 * blacklisting, forward-heading sweep continuity, and tight-corner exclusion.
 */
public record TargetLockConfig(
    double trackingRadiusMeters,
    double lockTimeoutSec,
    double blacklistDurationSec,
    double forwardSweepWeight,
    double tightCornerExclusionMeters) {

  public static final double DEFAULT_TRACKING_RADIUS_METERS = 0.95;
  public static final double DEFAULT_LOCK_TIMEOUT_SEC = 2.4;
  public static final double DEFAULT_BLACKLIST_DURATION_SEC = 8.0;
  public static final double DEFAULT_FORWARD_SWEEP_WEIGHT = 0.75;
  public static final double DEFAULT_TIGHT_CORNER_EXCLUSION_METERS = 0.18;

  public TargetLockConfig {
    if (!Double.isFinite(trackingRadiusMeters) || trackingRadiusMeters < 0.0) {
      throw new IllegalArgumentException("trackingRadiusMeters must be >= 0");
    }
    if (!Double.isFinite(lockTimeoutSec) || lockTimeoutSec <= 0.0) {
      throw new IllegalArgumentException("lockTimeoutSec must be > 0");
    }
    if (!Double.isFinite(blacklistDurationSec) || blacklistDurationSec < 0.0) {
      throw new IllegalArgumentException("blacklistDurationSec must be >= 0");
    }
    if (!Double.isFinite(forwardSweepWeight) || forwardSweepWeight < 0.0) {
      throw new IllegalArgumentException("forwardSweepWeight must be >= 0");
    }
    if (!Double.isFinite(tightCornerExclusionMeters) || tightCornerExclusionMeters < 0.0) {
      throw new IllegalArgumentException("tightCornerExclusionMeters must be >= 0");
    }
  }

  public static TargetLockConfig defaults() {
    return builder().build();
  }

  public static Builder builder() {
    return new Builder();
  }

  public Builder toBuilder() {
    return new Builder()
        .trackingRadiusMeters(trackingRadiusMeters)
        .lockTimeoutSec(lockTimeoutSec)
        .blacklistDurationSec(blacklistDurationSec)
        .forwardSweepWeight(forwardSweepWeight)
        .tightCornerExclusionMeters(tightCornerExclusionMeters);
  }

  public static final class Builder {
    private double trackingRadiusMeters = DEFAULT_TRACKING_RADIUS_METERS;
    private double lockTimeoutSec = DEFAULT_LOCK_TIMEOUT_SEC;
    private double blacklistDurationSec = DEFAULT_BLACKLIST_DURATION_SEC;
    private double forwardSweepWeight = DEFAULT_FORWARD_SWEEP_WEIGHT;
    private double tightCornerExclusionMeters = DEFAULT_TIGHT_CORNER_EXCLUSION_METERS;

    private Builder() {}

    public Builder trackingRadiusMeters(double v) {
      this.trackingRadiusMeters = v;
      return this;
    }

    public Builder lockTimeoutSec(double v) {
      this.lockTimeoutSec = v;
      return this;
    }

    public Builder blacklistDurationSec(double v) {
      this.blacklistDurationSec = v;
      return this;
    }

    public Builder forwardSweepWeight(double v) {
      this.forwardSweepWeight = v;
      return this;
    }

    public Builder tightCornerExclusionMeters(double v) {
      this.tightCornerExclusionMeters = v;
      return this;
    }

    public TargetLockConfig build() {
      return new TargetLockConfig(
          trackingRadiusMeters,
          lockTimeoutSec,
          blacklistDurationSec,
          forwardSweepWeight,
          tightCornerExclusionMeters);
    }
  }
}
