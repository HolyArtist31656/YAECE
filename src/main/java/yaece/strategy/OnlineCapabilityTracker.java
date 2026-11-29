// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

/**
 * Forgetting-factor Recursive Least Squares (RLS) online cycle-time and degradation tracker.
 *
 * <p>Tracks live match cycle-time drift (e.g. battery sag, bent intake, or heavy defense drag)
 * using forgetting factor {@code lambda in [0.95, 0.99]} with strict covariance windup clamping so
 * idle periods never destabilize the estimator, and clamps updated estimates to physical bounds.
 */
public final class OnlineCapabilityTracker {

  private static final double MIN_LAMBDA = 0.95;
  private static final double MAX_LAMBDA = 0.99;
  private static final double MIN_COVARIANCE = 1e-4;
  private static final double MAX_COVARIANCE = 10.0;

  private final double lambda;
  private final double minEstimate;
  private final double maxEstimate;
  private final double baselineEstimate;

  private double estimate;
  private double covariance;
  private int observationCount = 0;

  /**
   * Creates a bounded forgetting-factor RLS tracker for a scalar capability metric (such as mean
   * cycle time in seconds).
   *
   * @param initialEstimate pre-match prior estimate
   * @param minEstimate physical lower bound
   * @param maxEstimate physical upper bound
   * @param forgettingFactor RLS forgetting factor strictly in {@code [0.95, 0.99]}
   * @param initialCovariance initial scalar covariance {@code P_0 > 0}
   */
  public OnlineCapabilityTracker(
      double initialEstimate,
      double minEstimate,
      double maxEstimate,
      double forgettingFactor,
      double initialCovariance) {
    if (!Double.isFinite(initialEstimate)
        || !Double.isFinite(minEstimate)
        || !Double.isFinite(maxEstimate)
        || minEstimate >= maxEstimate
        || initialEstimate < minEstimate
        || initialEstimate > maxEstimate) {
      throw new IllegalArgumentException("Invalid estimate bounds");
    }
    if (!Double.isFinite(forgettingFactor)
        || forgettingFactor < MIN_LAMBDA
        || forgettingFactor > MAX_LAMBDA) {
      throw new IllegalArgumentException("forgettingFactor must be in [0.95, 0.99]");
    }
    if (!Double.isFinite(initialCovariance) || initialCovariance <= 0.0) {
      throw new IllegalArgumentException("initialCovariance must be finite and > 0");
    }
    this.baselineEstimate = initialEstimate;
    this.estimate = initialEstimate;
    this.minEstimate = minEstimate;
    this.maxEstimate = maxEstimate;
    this.lambda = forgettingFactor;
    this.covariance = Math.max(MIN_COVARIANCE, Math.min(MAX_COVARIANCE, initialCovariance));
  }

  /**
   * Updates the estimate with a new valid observation. Non-finite observations are ignored.
   *
   * @param observedValue measured cycle time or metric
   * @return updated clamped estimate
   */
  public double update(double observedValue) {
    if (!Double.isFinite(observedValue)) {
      return estimate;
    }
    double clampedObs = Math.max(minEstimate, Math.min(maxEstimate, observedValue));
    double kGain = covariance / (lambda + covariance);
    estimate = estimate + kGain * (clampedObs - estimate);
    estimate = Math.max(minEstimate, Math.min(maxEstimate, estimate));
    covariance = (1.0 - kGain) * covariance / lambda;
    covariance = Math.max(MIN_COVARIANCE, Math.min(MAX_COVARIANCE, covariance));
    observationCount++;
    return estimate;
  }

  /**
   * Returns current RLS estimate.
   *
   * @return current estimate
   */
  public double currentEstimate() {
    return estimate;
  }

  /**
   * Returns current bounded scalar covariance {@code P}.
   *
   * @return covariance in {@code [1e-4, 10.0]}
   */
  public double currentCovariance() {
    return covariance;
  }

  /**
   * Returns degradation ratio {@code currentEstimate / baselineEstimate} (&gt; 1.0 indicates slower
   * cycle times than pre-match baseline).
   *
   * @return degradation ratio
   */
  public double degradationRatio() {
    return estimate / Math.max(1e-6, baselineEstimate);
  }

  /**
   * Returns total valid updates processed.
   *
   * @return observation count
   */
  public int observationCount() {
    return observationCount;
  }
}
