// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import org.wpilib.math.geometry.Translation2d;
import yaece.ledger.MatchScoreLedger;
import yaece.season.SeasonConfig;

class TacticalCycleAndShuttleArbiterTest {

  @Test
  void scoringHysteresisCommitsUntilEmptyAndLowWindowDumpsPartialLoad() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    // 40-capacity hopper: enter SCORE at 40% (16)
    assertEquals(EncounterIntent.GATHER, arbiter.evaluateCycleIntent(true, 20.0, 100.0, 12, 40));
    assertEquals(EncounterIntent.SCORE, arbiter.evaluateCycleIntent(true, 20.0, 100.0, 16, 40));
    // Must stay in SCORE even after held drops below 16 down to 1
    assertEquals(EncounterIntent.SCORE, arbiter.evaluateCycleIntent(true, 19.0, 99.0, 7, 40));
    assertEquals(EncounterIntent.SCORE, arbiter.evaluateCycleIntent(true, 18.5, 98.5, 1, 40));
    // Exits SCORE cleanly at 0
    assertEquals(EncounterIntent.GATHER, arbiter.evaluateCycleIntent(true, 18.0, 98.0, 0, 40));
    // Low window (<= 4.5 s) enters SCORE at 20% (8)
    assertEquals(EncounterIntent.SCORE, arbiter.evaluateCycleIntent(true, 4.0, 60.0, 8, 40));
  }

  @Test
  void inactiveShiftShuttlesEarlyThenPreloadsInFinalSixPointFiveSeconds() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    // Early inactive shift (15 s remaining): shuttles when >= 16 held until <= 2
    assertEquals(EncounterIntent.SHUTTLE, arbiter.evaluateCycleIntent(false, 15.0, 80.0, 16, 40));
    assertEquals(EncounterIntent.SHUTTLE, arbiter.evaluateCycleIntent(false, 14.0, 79.0, 5, 40));
    assertEquals(EncounterIntent.GATHER, arbiter.evaluateCycleIntent(false, 13.0, 78.0, 2, 40));
    // Final 6.5 s of inactive shift: stops shuttling to pre-fill hopper before activation
    assertEquals(EncounterIntent.GATHER, arbiter.evaluateCycleIntent(false, 5.0, 70.0, 20, 40));
    assertEquals(EncounterIntent.HOLD_STAGE, arbiter.evaluateCycleIntent(false, 3.0, 68.0, 40, 40));
  }

  @Test
  void targetLockTracksRollingBallBlacklistsTimedOutPocketAndSkipsTightCorner() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    Translation2d ego = new Translation2d(3.27, 0.105);
    Translation2d cornerBall = new Translation2d(8.17, 4.005);
    Translation2d ballA = new Translation2d(2.27, 0.105);
    Translation2d ballB = new Translation2d(0.27, -0.895);

    // Picks ballA (skips tight corner ball)
    Optional<Translation2d> t0 =
        arbiter.selectLockedTarget(
            ego, -2.0, 0.0, List.of(cornerBall, ballA, ballB), 0.0, 16.54, 8.21);
    assertEquals(Optional.of(ballA), t0);

    // Tracks ballA as it rolls 0.45 m away (within 0.95 m tracking radius)
    Translation2d ballARolled = new Translation2d(1.82, 0.105);
    Optional<Translation2d> t1 =
        arbiter.selectLockedTarget(ego, -2.0, 0.0, List.of(ballARolled, ballB), 1.0, 16.54, 8.21);
    assertEquals(Optional.of(ballARolled), t1);

    // After 2.4 s lock timeout, blacklists ballA's pocket for 8 s and switches to ballB
    Optional<Translation2d> t2 =
        arbiter.selectLockedTarget(ego, -2.0, 0.0, List.of(ballARolled, ballB), 3.0, 16.54, 8.21);
    assertEquals(Optional.of(ballB), t2);
  }

  @Test
  void mechanismSafetyConfigProtectsFrontRollerWithoutFalseTriggeringOnRearRobots() {
    MechanismSafetyConfig cfg = MechanismSafetyConfig.defaults();
    Pose2d ego = new Pose2d(5.0, 4.0, new Rotation2d());

    // Robot behind or far beside ego does not threaten the front intake
    assertFalse(
        cfg.isIntakeThreatened(
            ego, List.of(new Translation2d(4.1, 4.0), new Translation2d(5.0, 5.2))));
    // Robot directly in front of the extended intake roller triggers retract
    assertTrue(cfg.isIntakeThreatened(ego, List.of(new Translation2d(6.0, 4.1))));

    // Rigid internal intake override (radius 0.0) never retracts
    MechanismSafetyConfig rigid = cfg.toBuilder().intakeProtectionRadiusMeters(0.0).build();
    assertFalse(rigid.isIntakeThreatened(ego, List.of(new Translation2d(5.8, 4.0))));
  }

  @Test
  void matchScoreLedgerExposesEstimatedOpponentScoreSymmetrically() {
    SeasonConfig season =
        SeasonConfig.fromClasspathResource("/yaece/seasons/season_2026_rebuilt.json");
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    assertEquals(0.0, ledger.getEstimatedOpponentScore(), 1e-9);
    ledger.updateOpponentObservedScore(142.0, 55.0);
    assertEquals(142.0, ledger.getEstimatedOpponentScore(), 1e-9);
  }
}
