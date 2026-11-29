// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.strategy;

/**
 * Backward-induction dynamic programming solver for FRC endgame optimal stopping (deciding whether
 * to run one more scoring cycle or depart immediately for the climb zone).
 *
 * <p>Replaces fixed endgame timers by comparing expected remaining value of climbing now ({@code
 * p_climb * V_climb}) against running a cycle and continuing optimally from the post-cycle time.
 */
public final class EndgameStoppingSolver {

  /** Endgame stopping decision with expected remaining point values. */
  public record StoppingDecision(
      boolean departToClimbNow,
      double expectedValueIfClimbNow,
      double expectedValueIfScoreCycle) {}

  private EndgameStoppingSolver() {}

  /**
   * Solves the 1D backward-induction optimal stopping problem at {@code timeRemainingSec}.
   *
   * @param timeRemainingSec remaining match time in seconds
   * @param cycleTimeSec expected duration of one additional scoring cycle in seconds (&gt; 0)
   * @param expectedCyclePoints expected points earned from one scoring cycle (&gt;= 0)
   * @param transitToClimbSec drive time from current/post-cycle pose to climb zone in seconds
   *     (&gt;= 0)
   * @param climbDurationSec mechanism climb duration in seconds (&gt; 0)
   * @param climbPoints points awarded for a successful climb (&gt;= 0)
   * @param climbSuccessProb calibrated climb success probability in {@code [0, 1]}
   * @return optimal stopping decision comparing climb-now vs score-another-cycle
   */
  public static StoppingDecision solve(
      double timeRemainingSec,
      double cycleTimeSec,
      double expectedCyclePoints,
      double transitToClimbSec,
      double climbDurationSec,
      double climbPoints,
      double climbSuccessProb) {
    validate(
        timeRemainingSec,
        cycleTimeSec,
        expectedCyclePoints,
        transitToClimbSec,
        climbDurationSec,
        climbPoints,
        climbSuccessProb);

    double totalClimbTime = transitToClimbSec + climbDurationSec;
    double evClimbNow = (timeRemainingSec >= totalClimbTime) ? climbSuccessProb * climbPoints : 0.0;

    if (timeRemainingSec < cycleTimeSec) {
      return new StoppingDecision(evClimbNow > 0.0, evClimbNow, 0.0);
    }

    // Discretize remaining time in 0.5 s bins and run backward induction.
    double stepSec = 0.5;
    int maxSteps = (int) Math.ceil(timeRemainingSec / stepSec);
    double[] dp = new double[maxSteps + 1];

    for (int s = 0; s <= maxSteps; s++) {
      double t = s * stepSec;
      double vClimb = (t >= totalClimbTime) ? climbSuccessProb * climbPoints : 0.0;
      double vCycle = 0.0;
      if (t >= cycleTimeSec) {
        int nextIdx = Math.max(0, (int) Math.floor((t - cycleTimeSec) / stepSec));
        vCycle = expectedCyclePoints + dp[nextIdx];
      }
      dp[s] = Math.max(vClimb, vCycle);
    }

    int afterOneCycleIdx =
        Math.max(0, (int) Math.floor((timeRemainingSec - cycleTimeSec) / stepSec));
    double evScoreCycle = expectedCyclePoints + dp[afterOneCycleIdx];
    boolean departNow = evClimbNow >= evScoreCycle && evClimbNow > 0.0;
    return new StoppingDecision(departNow, evClimbNow, evScoreCycle);
  }

  private static void validate(
      double timeRemainingSec,
      double cycleTimeSec,
      double expectedCyclePoints,
      double transitToClimbSec,
      double climbDurationSec,
      double climbPoints,
      double climbSuccessProb) {
    if (!Double.isFinite(timeRemainingSec) || timeRemainingSec < 0.0) {
      throw new IllegalArgumentException("timeRemainingSec must be finite and >= 0");
    }
    if (!Double.isFinite(cycleTimeSec) || cycleTimeSec <= 0.0) {
      throw new IllegalArgumentException("cycleTimeSec must be finite and > 0");
    }
    if (!Double.isFinite(expectedCyclePoints) || expectedCyclePoints < 0.0) {
      throw new IllegalArgumentException("expectedCyclePoints must be finite and >= 0");
    }
    if (!Double.isFinite(transitToClimbSec) || transitToClimbSec < 0.0) {
      throw new IllegalArgumentException("transitToClimbSec must be finite and >= 0");
    }
    if (!Double.isFinite(climbDurationSec) || climbDurationSec <= 0.0) {
      throw new IllegalArgumentException("climbDurationSec must be finite and > 0");
    }
    if (!Double.isFinite(climbPoints) || climbPoints < 0.0) {
      throw new IllegalArgumentException("climbPoints must be finite and >= 0");
    }
    if (!Double.isFinite(climbSuccessProb) || climbSuccessProb < 0.0 || climbSuccessProb > 1.0) {
      throw new IllegalArgumentException("climbSuccessProb must be in [0, 1]");
    }
  }
}
