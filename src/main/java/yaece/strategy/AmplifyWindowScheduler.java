// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

/**
 * Deb and Serfozo (1973) time-varying batch-service threshold controller for FRC timed
 * amplification and hub-shift hoarding windows (such as 2024 CRESCENDO Amp/Speaker or 2026 REBUILT
 * shifted hubs).
 *
 * <p>Holds or stages pieces until queued count {@code q >= M*(t)} before triggering amplification,
 * monotonically relaxing {@code M*(t)} near endgame so stored charge is never stranded at {@code t
 * = 0}, and verifies net positive gain over unamplified cycling after subtracting setup cost.
 */
public final class AmplifyWindowScheduler {

  /** Recommended scheduler action for the current tick. */
  public enum Action {
    /** Continue unamplified cycling because setup cost outweighs burst gain. */
    CYCLE_UNAMPLIFIED,
    /** Stage/hoard pieces until queue reaches the time-varying threshold M*(t). */
    STAGE_AND_HOLD,
    /** Trigger the amplification window now and begin burst scoring. */
    TRIGGER_AMPLIFY_NOW,
    /** Window is active: burst-score all queued pieces immediately. */
    BURST_SCORE_ACTIVE
  }

  private final int midMatchBatchThreshold;
  private final double endgameRelaxStartSec;
  private final double unamplifiedPointsPerPiece;
  private final double amplifiedPointsPerPiece;
  private final double setupOpportunityCostPoints;

  /**
   * Creates an amplification scheduler.
   *
   * @param midMatchBatchThreshold ideal burst batch size mid-match (e.g. 4 pieces)
   * @param endgameRelaxStartSec remaining time when M*(t) begins relaxing toward 1 (e.g. 20.0 s)
   * @param unamplifiedPointsPerPiece baseline points per piece outside bonus window (e.g. 2.0)
   * @param amplifiedPointsPerPiece bonus points per piece inside window (e.g. 5.0)
   * @param setupOpportunityCostPoints opportunity cost to unlock window (e.g. 2.0 pts for 2 Amp
   *     notes)
   */
  public AmplifyWindowScheduler(
      int midMatchBatchThreshold,
      double endgameRelaxStartSec,
      double unamplifiedPointsPerPiece,
      double amplifiedPointsPerPiece,
      double setupOpportunityCostPoints) {
    if (midMatchBatchThreshold < 1) {
      throw new IllegalArgumentException("midMatchBatchThreshold must be >= 1");
    }
    if (!Double.isFinite(endgameRelaxStartSec) || endgameRelaxStartSec <= 0.0) {
      throw new IllegalArgumentException("endgameRelaxStartSec must be finite and > 0");
    }
    if (!Double.isFinite(unamplifiedPointsPerPiece)
        || !Double.isFinite(amplifiedPointsPerPiece)
        || !Double.isFinite(setupOpportunityCostPoints)
        || setupOpportunityCostPoints < 0.0) {
      throw new IllegalArgumentException("Point parameters must be finite");
    }
    this.midMatchBatchThreshold = midMatchBatchThreshold;
    this.endgameRelaxStartSec = endgameRelaxStartSec;
    this.unamplifiedPointsPerPiece = unamplifiedPointsPerPiece;
    this.amplifiedPointsPerPiece = amplifiedPointsPerPiece;
    this.setupOpportunityCostPoints = setupOpportunityCostPoints;
  }

  /**
   * Computes the monotonically relaxing batch threshold {@code M*(t)} in {@code [1,
   * midMatchBatchThreshold]} as remaining match time approaches zero.
   *
   * @param timeRemainingSec remaining match time in seconds (&gt;= 0)
   * @return integer batch threshold {@code M*(t)}
   */
  public int batchThreshold(double timeRemainingSec) {
    if (!Double.isFinite(timeRemainingSec) || timeRemainingSec <= 0.0) {
      return 1;
    }
    if (timeRemainingSec >= endgameRelaxStartSec) {
      return midMatchBatchThreshold;
    }
    double frac = timeRemainingSec / endgameRelaxStartSec;
    int scaled = (int) Math.ceil(1.0 + frac * (midMatchBatchThreshold - 1));
    return Math.max(1, Math.min(midMatchBatchThreshold, scaled));
  }

  /**
   * Computes net point gain {@code (v_amp - v_unamp) * k - setupCost} for bursting {@code k}
   * pieces inside an amplified window.
   *
   * @param burstPieceCount number of pieces scored during the window
   * @return net point gain over unamplified cycling
   */
  public double netGainPoints(int burstPieceCount) {
    int k = Math.max(0, burstPieceCount);
    return (amplifiedPointsPerPiece - unamplifiedPointsPerPiece) * k - setupOpportunityCostPoints;
  }

  /**
   * Recommends the optimal action given current queue depth, remaining time, and window state.
   *
   * @param queuedPieces pieces currently staged/ready to score (&gt;= 0)
   * @param timeRemainingSec remaining match time in seconds
   * @param windowActive true if the amplified window is currently active
   * @param chargeReady true if amplification charge is unlocked and ready to trigger
   * @return recommended {@link Action}
   */
  public Action recommend(
      int queuedPieces, double timeRemainingSec, boolean windowActive, boolean chargeReady) {
    if (windowActive) {
      return Action.BURST_SCORE_ACTIVE;
    }
    if (!chargeReady) {
      return Action.CYCLE_UNAMPLIFIED;
    }
    int threshold = batchThreshold(timeRemainingSec);
    if (queuedPieces >= threshold) {
      return netGainPoints(queuedPieces) > 0.0
          ? Action.TRIGGER_AMPLIFY_NOW
          : Action.CYCLE_UNAMPLIFIED;
    }
    return netGainPoints(threshold) > 0.0 ? Action.STAGE_AND_HOLD : Action.CYCLE_UNAMPLIFIED;
  }
}
