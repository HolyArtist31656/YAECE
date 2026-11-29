// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.List;
import java.util.Objects;
import org.wpilib.math.geometry.Translation2d;

/**
 * Lightweight zero-dependency Joint Probabilistic Data Association (JPDA) weight calculator for
 * dense crossing game-piece piles and defending robots.
 *
 * <p>Computes Mahalanobis-gated Gaussian likelihoods and normalized marginal association weights
 * {@code beta[track][detection]} plus miss probability {@code betaMiss[track]} so crossing tracks
 * blend smoothly instead of snapping to swapped IDs.
 */
public final class JpdaTrackAssociator {
  public record AssociationWeights(double[][] trackToDetection, double[] missProbability) {}

  private final double sigmaMeters;
  private final double gateSigma;
  private final double clutterDensity;

  public JpdaTrackAssociator(double sigmaMeters, double gateSigma, double clutterDensity) {
    if (!Double.isFinite(sigmaMeters) || sigmaMeters <= 0.0) {
      throw new IllegalArgumentException("sigmaMeters must be positive");
    }
    if (!Double.isFinite(gateSigma) || gateSigma <= 0.0) {
      throw new IllegalArgumentException("gateSigma must be positive");
    }
    if (!Double.isFinite(clutterDensity) || clutterDensity <= 0.0) {
      throw new IllegalArgumentException("clutterDensity must be positive");
    }
    this.sigmaMeters = sigmaMeters;
    this.gateSigma = gateSigma;
    this.clutterDensity = clutterDensity;
  }

  /** Computes normalized marginal JPDA weights for {@code tracks} against {@code detections}. */
  public AssociationWeights associate(List<Translation2d> tracks, List<Translation2d> detections) {
    Objects.requireNonNull(tracks, "tracks");
    Objects.requireNonNull(detections, "detections");
    int numTracks = tracks.size();
    int numDet = detections.size();
    double[][] weights = new double[numTracks][numDet];
    double[] miss = new double[numTracks];

    double invTwoSigmaSq = 1.0 / (2.0 * sigmaMeters * sigmaMeters);
    double maxDist = gateSigma * sigmaMeters;
    double maxDistSq = maxDist * maxDist;

    // Step 1: gated log-domain Gaussian likelihood matrix (prevents underflow)
    double[][] score = new double[numTracks][numDet];
    double logClutter = Math.log(clutterDensity);
    for (int t = 0; t < numTracks; t++) {
      Translation2d tr = tracks.get(t);
      if (tr == null || !Double.isFinite(tr.getX()) || !Double.isFinite(tr.getY())) {
        miss[t] = 1.0;
        continue;
      }
      double maxLog = logClutter;
      double[] logL = new double[numDet];
      for (int d = 0; d < numDet; d++) {
        Translation2d det = detections.get(d);
        if (det == null || !Double.isFinite(det.getX()) || !Double.isFinite(det.getY())) {
          logL[d] = Double.NEGATIVE_INFINITY;
          continue;
        }
        double dx = tr.getX() - det.getX();
        double dy = tr.getY() - det.getY();
        double distSq = dx * dx + dy * dy;
        if (Double.isFinite(distSq) && distSq <= maxDistSq) {
          double ll = -distSq * invTwoSigmaSq;
          logL[d] = ll;
          if (ll > maxLog) {
            maxLog = ll;
          }
        } else {
          logL[d] = Double.NEGATIVE_INFINITY;
        }
      }
      miss[t] = Math.exp(logClutter - maxLog);
      for (int d = 0; d < numDet; d++) {
        if (Double.isFinite(logL[d])) {
          score[t][d] = Math.exp(logL[d] - maxLog);
        }
      }
    }

    // Step 2: bounded Sinkhorn alternating row/column scaling for mutual exclusivity
    for (int iter = 0; iter < 6; iter++) {
      for (int t = 0; t < numTracks; t++) {
        double rowSum = miss[t];
        for (int d = 0; d < numDet; d++) {
          rowSum += score[t][d];
        }
        if (rowSum > 0.0) {
          miss[t] /= rowSum;
          for (int d = 0; d < numDet; d++) {
            score[t][d] /= rowSum;
          }
        }
      }
      for (int d = 0; d < numDet; d++) {
        double colSum = 0.0;
        for (int t = 0; t < numTracks; t++) {
          colSum += score[t][d];
        }
        if (colSum > 1.0) {
          for (int t = 0; t < numTracks; t++) {
            score[t][d] /= colSum;
          }
        }
      }
    }

    for (int t = 0; t < numTracks; t++) {
      double rowSum = miss[t];
      for (int d = 0; d < numDet; d++) {
        rowSum += score[t][d];
      }
      if (rowSum > 0.0) {
        miss[t] /= rowSum;
        for (int d = 0; d < numDet; d++) {
          weights[t][d] = score[t][d] / rowSum;
        }
      } else {
        miss[t] = 1.0;
      }
    }
    return new AssociationWeights(weights, miss);
  }
}
