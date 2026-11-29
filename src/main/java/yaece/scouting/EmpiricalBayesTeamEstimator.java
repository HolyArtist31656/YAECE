// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.util.Arrays;

/**
 * Hierarchical Empirical Bayes shrinkage estimator for blending cold-start TBA/Statbotics priors
 * with live FRC match scouting observations.
 *
 * <p>Provides Normal-Normal shrinkage for continuous scoring/cycle metrics, Beta-Binomial shrinkage
 * for binary reliability rates (preventing 0% or 100% certainty from small samples), Huber
 * outlier-resistant location estimation, and active-match filtering that excludes disabled matches
 * from capability rate estimates while tracking disconnect probability separately.
 */
public final class EmpiricalBayesTeamEstimator {

  private static final double VARIANCE_FLOOR = 1e-6;
  private static final double HUBER_DELTA_MULTIPLIER = 1.345;
  private static final int HUBER_MAX_ITERATIONS = 16;

  private EmpiricalBayesTeamEstimator() {}

  /**
   * Single match observation for a team, distinguishing disabled/disconnected matches from active
   * performance.
   *
   * @param metricValue observed continuous value (e.g. points or cycle rate)
   * @param disabledOrDisconnected true if the robot was disabled or disconnected during this match
   */
  public record MatchSample(double metricValue, boolean disabledOrDisconnected) {
    public MatchSample {
      if (!Double.isFinite(metricValue)) {
        throw new IllegalArgumentException("metricValue must be finite");
      }
    }
  }

  /**
   * Combined active-capability estimate and separate disconnect probability estimate.
   *
   * @param shrunkenActiveRate Empirical Bayes active-match rate estimate
   * @param activeMatchCount number of non-disabled matches included in the active rate
   * @param disconnectProbability Beta-Binomial shrunken disconnect probability in {@code [0, 1]}
   */
  public record ActiveAndReliabilityEstimate(
      double shrunkenActiveRate, int activeMatchCount, double disconnectProbability) {}

  /**
   * Computes Normal-Normal Empirical Bayes shrinkage: {@code (n * sampleMean + lambda * priorMean)
   * / (n + lambda)} where {@code lambda = withinTeamVariance / betweenTeamVariance}.
   *
   * @param priorMean cold-start prior mean {@code mu_0} (in the same units as {@code sampleMean})
   * @param sampleMean observed sample mean {@code y_bar_i}
   * @param sampleCount number of observed matches {@code n_i >= 0}
   * @param withinTeamVariance match-to-match observation variance {@code sigma^2}
   * @param betweenTeamVariance population prior variance {@code tau^2}
   * @return precision-weighted posterior mean estimate
   */
  public static double normalNormalShrinkage(
      double priorMean,
      double sampleMean,
      int sampleCount,
      double withinTeamVariance,
      double betweenTeamVariance) {
    requireFinite(priorMean, "priorMean");
    requireFinite(sampleMean, "sampleMean");
    if (sampleCount < 0) {
      throw new IllegalArgumentException("sampleCount must be >= 0");
    }
    if (sampleCount == 0) {
      return priorMean;
    }
    double sigma2 =
        Math.max(VARIANCE_FLOOR, requireNonNegativeFinite(withinTeamVariance, "sigma2"));
    double tau2 =
        Math.max(VARIANCE_FLOOR, requireNonNegativeFinite(betweenTeamVariance, "tau2"));
    double lambda = sigma2 / tau2;
    return (sampleCount * sampleMean + lambda * priorMean) / (sampleCount + lambda);
  }

  /**
   * Computes Beta-Binomial Empirical Bayes shrinkage for binary rates (such as climb success or
   * auto completion): {@code (successes + alpha0) / (trials + alpha0 + beta0)}.
   *
   * @param successes observed successes {@code 0 <= k <= n}
   * @param trials observed trials {@code n >= 0}
   * @param alpha0 prior pseudo-successes ({@code > 0})
   * @param beta0 prior pseudo-failures ({@code > 0})
   * @return calibrated probability strictly in {@code (0, 1)}
   */
  public static double betaBinomialShrinkage(
      int successes, int trials, double alpha0, double beta0) {
    if (trials < 0 || successes < 0 || successes > trials) {
      throw new IllegalArgumentException("Require 0 <= successes <= trials");
    }
    if (!Double.isFinite(alpha0) || alpha0 <= 0.0 || !Double.isFinite(beta0) || beta0 <= 0.0) {
      throw new IllegalArgumentException("alpha0 and beta0 must be finite and > 0");
    }
    double p = (successes + alpha0) / (trials + alpha0 + beta0);
    return Math.max(0.0, Math.min(1.0, p));
  }

  /**
   * Computes an outlier-resistant Huber M-estimator mean so single-match anomalies (broken
   * mechanisms or mis-scouted rows) do not poison a team's average.
   *
   * @param values observed match values (non-empty, finite)
   * @return Huber-weighted robust mean
   */
  public static double huberMean(double[] values) {
    if (values == null || values.length == 0) {
      throw new IllegalArgumentException("values must not be empty");
    }
    double[] sorted = values.clone();
    for (double v : sorted) {
      requireFinite(v, "values element");
    }
    Arrays.sort(sorted);
    int n = sorted.length;
    double median = (n % 2 == 1) ? sorted[n / 2] : 0.5 * (sorted[n / 2 - 1] + sorted[n / 2]);
    if (n <= 2) {
      return median;
    }

    double[] absDevs = new double[n];
    for (int i = 0; i < n; i++) {
      absDevs[i] = Math.abs(sorted[i] - median);
    }
    Arrays.sort(absDevs);
    double mad = (n % 2 == 1) ? absDevs[n / 2] : 0.5 * (absDevs[n / 2 - 1] + absDevs[n / 2]);
    double scale = Math.max(1e-4, 1.4826 * mad);
    double delta = HUBER_DELTA_MULTIPLIER * scale;

    double mu = median;
    for (int iter = 0; iter < HUBER_MAX_ITERATIONS; iter++) {
      double num = 0.0;
      double den = 0.0;
      for (double v : values) {
        double r = Math.abs(v - mu);
        double w = (r <= delta) ? 1.0 : (delta / r);
        num += w * v;
        den += w;
      }
      double next = num / den;
      if (Math.abs(next - mu) <= 1e-9) {
        return next;
      }
      mu = next;
    }
    return mu;
  }

  /**
   * Estimates active-match capability using Huber-filtered Normal-Normal shrinkage while excluding
   * confirmed disabled/disconnected matches and tracking disconnect probability separately via
   * Beta-Binomial shrinkage.
   *
   * @param samples chronological match samples
   * @param priorActiveRate cold-start active capability prior
   * @param withinTeamVariance observation variance {@code sigma^2}
   * @param betweenTeamVariance prior variance {@code tau^2}
   * @param disconnectAlpha0 Beta prior alpha for disconnect rate (e.g. 0.5)
   * @param disconnectBeta0 Beta prior beta for disconnect rate (e.g. 9.5)
   * @return combined active rate and disconnect probability estimate
   */
  public static ActiveAndReliabilityEstimate estimateActiveAndReliability(
      MatchSample[] samples,
      double priorActiveRate,
      double withinTeamVariance,
      double betweenTeamVariance,
      double disconnectAlpha0,
      double disconnectBeta0) {
    requireFinite(priorActiveRate, "priorActiveRate");
    if (samples == null || samples.length == 0) {
      double pDisc = betaBinomialShrinkage(0, 0, disconnectAlpha0, disconnectBeta0);
      return new ActiveAndReliabilityEstimate(priorActiveRate, 0, pDisc);
    }
    int activeCount = 0;
    int disabledCount = 0;
    for (MatchSample s : samples) {
      if (s.disabledOrDisconnected()) {
        disabledCount++;
      } else {
        activeCount++;
      }
    }
    double activeEstimate;
    if (activeCount == 0) {
      activeEstimate = priorActiveRate;
    } else {
      double[] activeVals = new double[activeCount];
      int idx = 0;
      for (MatchSample s : samples) {
        if (!s.disabledOrDisconnected()) {
          activeVals[idx++] = s.metricValue();
        }
      }
      double robustMean = huberMean(activeVals);
      activeEstimate =
          normalNormalShrinkage(
              priorActiveRate, robustMean, activeCount, withinTeamVariance, betweenTeamVariance);
    }
    double pDisc =
        betaBinomialShrinkage(disabledCount, samples.length, disconnectAlpha0, disconnectBeta0);
    return new ActiveAndReliabilityEstimate(activeEstimate, activeCount, pDisc);
  }

  private static void requireFinite(double val, String name) {
    if (!Double.isFinite(val)) {
      throw new IllegalArgumentException(name + " must be finite, got " + val);
    }
  }

  private static double requireNonNegativeFinite(double val, String name) {
    if (!Double.isFinite(val) || val < 0.0) {
      throw new IllegalArgumentException(name + " must be finite and >= 0, got " + val);
    }
    return val;
  }
}
