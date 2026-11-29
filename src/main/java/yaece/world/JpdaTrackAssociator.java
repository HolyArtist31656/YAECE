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
  public AssociationWeights associate(
      List<Translation2d> tracks, List<Translation2d> detections) {
    Objects.requireNonNull(tracks, "tracks");
    Objects.requireNonNull(detections, "detections");
    int numTracks = tracks.size();
    int numDet = detections.size();
    double[][] weights = new double[numTracks][numDet];
    double[] miss = new double[numTracks];

    double invTwoSigmaSq = 1.0 / (2.0 * sigmaMeters * sigmaMeters);
    double maxDist = gateSigma * sigmaMeters;
    double maxDistSq = maxDist * maxDist;

    // Step 1: gated Gaussian likelihood matrix
    double[][] likelihood = new double[numTracks][numDet];
    double[] detSum = new double[numDet];
    for (int t = 0; t < numTracks; t++) {
      Translation2d tr = tracks.get(t);
      if (tr == null) {
        continue;
      }
      for (int d = 0; d < numDet; d++) {
        Translation2d det = detections.get(d);
        if (det == null) {
          continue;
        }
        double dx = tr.getX() - det.getX();
        double dy = tr.getY() - det.getY();
        double distSq = dx * dx + dy * dy;
        if (Double.isFinite(distSq) && distSq <= maxDistSq) {
          double l = Math.exp(-distSq * invTwoSigmaSq);
          likelihood[t][d] = l;
          detSum[d] += l;
        }
      }
    }

    // Step 2: mutual-exclusivity dampening across shared detections + per-track normalization
    for (int t = 0; t < numTracks; t++) {
      double rowSum = clutterDensity;
      for (int d = 0; d < numDet; d++) {
        double l = likelihood[t][d];
        if (l > 0.0) {
          double competition = detSum[d] > l ? (l / detSum[d]) : 1.0;
          double w = l * competition;
          weights[t][d] = w;
          rowSum += w;
        }
      }
      for (int d = 0; d < numDet; d++) {
        weights[t][d] /= rowSum;
      }
      miss[t] = clutterDensity / rowSum;
    }
    return new AssociationWeights(weights, miss);
  }
}
