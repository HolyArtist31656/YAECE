// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import yaece.perception.RobotAffiliation;
import yaece.scouting.MatchRoster;
import yaece.scouting.OpponentProfile;
import yaece.scouting.PitDaemonBundle;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.scouting.YaecePitSyncClient;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.tactics.DefenseInterceptor;
import yaece.tactics.EncounterIntent;
import yaece.tactics.RobotKinematicsSpec;
import yaece.tactics.TacticalRecommendation;
import yaece.world.TrackedRobot;
import yaece.world.WorldSnapshot;

/**
 * Degraded-alliance (2v3 and 3v2) regressions, run from staged pit files through to defense
 * selection.
 *
 * <p>YAECE has no alliance throughput total of its own. A DNS team keeps its scouted rate, and
 * callers drop it with {@link MatchRoster#participatingAllies()} and {@link
 * MatchRoster#participatingOpponents()}, so the throughput tests sum over those lists.
 */
@DisplayName("DNS partner pruning in 2v3 and 3v2 matches")
final class YaeceDnsPartnerPruningTest {
  private static final double EPS = 1e-9;
  private static final double MATCH_SEC = 150.0;
  private static final double TIME_REMAINING_SEC = 100.0;

  private static final int OWN = 2181;
  private static final int ALLY_STRONG = 4607;
  private static final int ALLY_WEAK = 2846;
  private static final int OPP_STRONG = 1732;
  private static final int OPP_MID = 2502;
  private static final int OPP_WEAK = 3184;
  private static final List<Integer> OPPONENTS = List.of(OPP_STRONG, OPP_MID, OPP_WEAK);

  /** Points per match. Dividing by 2.5 gives points per minute in a 150 s match. */
  private static final Map<Integer, Double> EPA =
      Map.of(
          OWN,
          50.0,
          ALLY_STRONG,
          75.0,
          ALLY_WEAK,
          25.0,
          OPP_STRONG,
          100.0,
          OPP_MID,
          50.0,
          OPP_WEAK,
          25.0);

  private final SeasonConfig season =
      SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");

  @TempDir Path tempDir;

  @Test
  @DisplayName("2v3: a DNS partner adds zero throughput and opponents are unaffected")
  void twoVersusThreePrunesDnsPartnerThroughput() throws IOException {
    PitDaemonBundle healthy = stage(Set.of());
    MatchRoster fullRoster = healthy.rosterForMatch(1, OWN).orElseThrow();
    assertEquals(60.0, ourPointsPerMinute(fullRoster, healthy.toRegistry(MATCH_SEC)), EPS);

    PitDaemonBundle degraded = stage(Set.of(ALLY_STRONG));
    ScoutingPriorRegistry registry = degraded.toRegistry(MATCH_SEC);
    MatchRoster roster = degraded.rosterForMatch(1, OWN).orElseThrow();
    registry.setMatchRoster(roster);

    assertEquals(List.of(ALLY_WEAK), roster.participatingAllies());
    assertEquals(OPPONENTS, roster.participatingOpponents());
    assertEquals(30.0, ourPointsPerMinute(roster, registry), EPS);
    assertEquals(70.0, opponentPointsPerMinute(roster, registry), EPS);
    // The scouted rate is kept, so a sum that skips pruning would wrongly count this robot.
    assertEquals(
        30.0, roster.resolveAllyProfiles(registry).get(ALLY_STRONG).expectedPointsPerMinute(), EPS);

    assertTrue(registry.bindTrackToTeam(20, ALLY_STRONG));
    assertEquals(0.0, threatMultiplier(registry, 20), EPS);
  }

  @Test
  @DisplayName("3v2: a DNS opponent adds zero throughput and its return restores it")
  void threeVersusTwoPrunesDnsOpponentThroughputAndRestoresIt() throws IOException {
    PitDaemonBundle bundle = stage(Set.of(OPP_STRONG));
    ScoutingPriorRegistry registry = bundle.toRegistry(MATCH_SEC);
    registry.setMatchRoster(bundle.rosterForMatch(1, OWN).orElseThrow());

    MatchRoster degraded = registry.getMatchRoster().orElseThrow();
    assertEquals(List.of(OPP_MID, OPP_WEAK), degraded.participatingOpponents());
    assertEquals(60.0, ourPointsPerMinute(degraded, registry), EPS);
    assertEquals(30.0, opponentPointsPerMinute(degraded, registry), EPS);

    registry.setTeamParticipating(OPP_STRONG, true);
    MatchRoster restored = registry.getMatchRoster().orElseThrow();
    assertEquals(70.0, opponentPointsPerMinute(restored, registry), EPS);
  }

  @Test
  @DisplayName("3v2: highest-threat defense skips the DNS opponent in any track order")
  void highestThreatDefenseSkipsDnsOpponent() throws IOException {
    List<TrackedRobot> tracks = opponentTracks();

    ScoutingPriorRegistry healthy = boundRegistry(stage(Set.of()));
    assertDefends(1, defend(healthy, tracks, DefenseStrategyMode.HIGHEST_THREAT));

    ScoutingPriorRegistry degraded = boundRegistry(stage(Set.of(OPP_STRONG)));
    assertEquals(0.0, threatMultiplier(degraded, 1), EPS);
    assertDefends(2, defend(degraded, tracks, DefenseStrategyMode.HIGHEST_THREAT));
    assertDefends(2, defend(degraded, tracks.reversed(), DefenseStrategyMode.HIGHEST_THREAT));

    degraded.setTeamParticipating(OPP_STRONG, true);
    assertDefends(1, defend(degraded, tracks, DefenseStrategyMode.HIGHEST_THREAT));
  }

  @Test
  @DisplayName("2v3: a DNS partner leaves every opponent eligible for defense")
  void dnsPartnerDoesNotChangeOpponentSelection() throws IOException {
    ScoutingPriorRegistry registry = boundRegistry(stage(Set.of(ALLY_STRONG)));
    for (int trackId = 1; trackId <= OPPONENTS.size(); trackId++) {
      assertTrue(registry.isTrackParticipating(trackId));
    }
    assertDefends(1, defend(registry, opponentTracks(), DefenseStrategyMode.HIGHEST_THREAT));
  }

  @Test
  @DisplayName("3v2: zone defense ignores a DNS robot parked inside the zone")
  void zoneDefenseIgnoresDnsOpponentInsideZone() throws IOException {
    List<TrackedRobot> parkedInZone = List.of(opponent(1, -1.5, -3.0));

    TacticalRecommendation active =
        defend(boundRegistry(stage(Set.of())), parkedInZone, DefenseStrategyMode.ZONE_DEFENSE);
    assertEquals(6.0, active.utilityScore(), EPS);
    assertEquals(-3.0, active.targetPose3d().getY(), EPS);

    TacticalRecommendation dns =
        defend(
            boundRegistry(stage(Set.of(OPP_STRONG))),
            parkedInZone,
            DefenseStrategyMode.ZONE_DEFENSE);
    assertEquals(1.0, dns.utilityScore(), EPS);
    assertEquals(-1.98, dns.targetPose3d().getX(), EPS);
    assertEquals(-2.165, dns.targetPose3d().getY(), EPS);
  }

  @Test
  @DisplayName("All DNS: zero throughput and an idle recommendation at the current pose")
  void allDnsMatchIdlesCleanly() throws IOException {
    PitDaemonBundle bundle = stage(EPA.keySet());
    ScoutingPriorRegistry registry = boundRegistry(bundle);
    MatchRoster roster = registry.getMatchRoster().orElseThrow();

    assertTrue(roster.participatingTeams().isEmpty());
    assertEquals(6, roster.dnsTeams().size());
    assertEquals(0.0, ourPointsPerMinute(roster, registry), EPS);
    assertEquals(0.0, opponentPointsPerMinute(roster, registry), EPS);

    TacticalRecommendation rec =
        defend(registry, opponentTracks(), DefenseStrategyMode.HIGHEST_THREAT);
    assertEquals(EncounterIntent.IDLE, rec.intent());
    assertEquals("", rec.targetId());
    assertEquals(egoPose(), rec.targetPose3d());
  }

  @Test
  @DisplayName("Cold start: with no scouting data every team is active at the default rate")
  void emptyRegistryFallsBackToActiveDefaults() {
    ScoutingPriorRegistry registry = new ScoutingPriorRegistry();
    MatchRoster roster = MatchRoster.of(OWN, List.of(ALLY_STRONG, ALLY_WEAK), OPPONENTS);

    assertTrue(registry.isTeamParticipating(9999));
    assertTrue(registry.isTrackParticipating(1));
    assertEquals(1.0, threatMultiplier(registry, 1), EPS);
    assertEquals(
        3 * OpponentProfile.DEFAULT_EXPECTED_POINTS_PER_MINUTE,
        opponentPointsPerMinute(roster, registry),
        EPS);
    assertEquals(
        EncounterIntent.DEFEND_INTERCEPT,
        defend(registry, opponentTracks(), DefenseStrategyMode.HIGHEST_THREAT).intent());
  }

  @Test
  @DisplayName("Cold start: an unscouted DNS team is pruned once its track has a team number")
  void unscoutedDnsTeamIsPrunedWhenTrackIsIdentified() {
    int unscouted = 9999;
    ScoutingPriorRegistry registry = new ScoutingPriorRegistry();
    registry.setMatchRoster(
        MatchRoster.of(OWN, List.of(), List.of(unscouted, OPP_MID), Map.of(unscouted, false)));
    MatchRoster roster = registry.getMatchRoster().orElseThrow();
    assertEquals(
        OpponentProfile.DEFAULT_EXPECTED_POINTS_PER_MINUTE,
        opponentPointsPerMinute(roster, registry),
        EPS);

    List<TrackedRobot> tracks = List.of(opponent(1, -2.23, 1.0));
    // No profile means no binding, so the track stays anonymous and is still defended.
    assertFalse(registry.bindTrackToTeam(1, unscouted));
    assertDefends(1, defend(registry, tracks, DefenseStrategyMode.HIGHEST_THREAT));

    registry.bindTrackProfile(1, OpponentProfile.unknownDefaults(unscouted));
    assertFalse(registry.isTrackParticipating(1));
    assertEquals(
        EncounterIntent.IDLE,
        defend(registry, tracks, DefenseStrategyMode.HIGHEST_THREAT).intent());
  }

  /** Writes a pit daemon folder and stages it with the offline pit-sync path. */
  private PitDaemonBundle stage(Set<Integer> dnsTeams) throws IOException {
    List<String> teams = new ArrayList<>();
    EPA.forEach(
        (team, epa) ->
            teams.add(
                "\"%d\":{\"teamNumber\":%d,\"priorBlendedEpa\":%s%s}"
                    .formatted(
                        team,
                        team,
                        epa,
                        dnsTeams.contains(team) ? ",\"participating\":false" : "")));
    Path source = Files.createTempDirectory(tempDir, "pit");
    Files.writeString(
        source.resolve(PitDaemonBundle.EVENT_CACHE_FILE),
        """
        {"schemaVersion":"1.0.0","eventKey":"2027test","matches":[
          {"comp_level":"qm","match_number":1,"alliances":{
            "blue":{"team_keys":["frc2181","frc4607","frc2846"]},
            "red":{"team_keys":["frc1732","frc2502","frc3184"]}}}]}
        """);
    Files.writeString(
        source.resolve(PitDaemonBundle.SCOUTING_PRIORS_FILE),
        "{\"schemaVersion\":\"1.0.0\",\"eventKey\":\"2027test\",\"teams\":{"
            + String.join(",", teams)
            + "}}");
    return YaecePitSyncClient.stagePitBundle(
        source, source.resolve("deploy").resolve(PitDaemonBundle.EVENT_CACHE_FILE));
  }

  /** Builds the registry with tracks 1, 2, 3 bound to {@link #OPPONENTS} in order. */
  private static ScoutingPriorRegistry boundRegistry(PitDaemonBundle bundle) {
    ScoutingPriorRegistry registry = bundle.toRegistry(MATCH_SEC);
    registry.setMatchRoster(bundle.rosterForMatch(1, OWN).orElseThrow());
    for (int i = 0; i < OPPONENTS.size(); i++) {
      assertTrue(registry.bindTrackToTeam(i + 1, OPPONENTS.get(i)));
    }
    return registry;
  }

  private static double ourPointsPerMinute(MatchRoster roster, ScoutingPriorRegistry registry) {
    List<Integer> active = new ArrayList<>(roster.participatingAllies());
    if (roster.isParticipating(roster.ownTeamNumber())) {
      active.add(roster.ownTeamNumber());
    }
    return sumPointsPerMinute(active, registry);
  }

  private static double opponentPointsPerMinute(
      MatchRoster roster, ScoutingPriorRegistry registry) {
    return sumPointsPerMinute(roster.participatingOpponents(), registry);
  }

  private static double sumPointsPerMinute(List<Integer> teams, ScoutingPriorRegistry registry) {
    return teams.stream()
        .map(t -> registry.findTeamProfile(t).orElseGet(() -> OpponentProfile.unknownDefaults(t)))
        .mapToDouble(OpponentProfile::expectedPointsPerMinute)
        .sum();
  }

  private static double threatMultiplier(ScoutingPriorRegistry registry, int trackId) {
    return registry.threatMultiplierFor(trackId, MatchPeriod.TELEOP, TIME_REMAINING_SEC, "");
  }

  private TacticalRecommendation defend(
      ScoutingPriorRegistry registry, List<TrackedRobot> opponents, DefenseStrategyMode mode) {
    WorldSnapshot world =
        new WorldSnapshot(50.0, egoPose(), 0.0, 0.0, List.of(), opponents, Map.of());
    return new DefenseInterceptor(season, RobotKinematicsSpec.FRC_SWERVE_DEFAULT, registry)
        .evaluate(world, AllianceSide.BLUE, MatchPeriod.TELEOP, TIME_REMAINING_SEC, mode, null);
  }

  private static void assertDefends(int trackId, TacticalRecommendation rec) {
    assertEquals(EncounterIntent.DEFEND_INTERCEPT, rec.intent());
    assertEquals("opponent:" + trackId, rec.targetId());
  }

  private static Pose3d egoPose() {
    return new Pose3d(0.27, 0.035, 0.0, new Rotation3d());
  }

  private static List<TrackedRobot> opponentTracks() {
    return List.of(opponent(1, -2.23, 1.0), opponent(2, -2.23, -1.0), opponent(3, -2.23, 2.5));
  }

  private static TrackedRobot opponent(int trackId, double x, double y) {
    return new TrackedRobot(
        trackId,
        RobotAffiliation.OPPONENT,
        new Pose3d(x, y, 0.0, new Rotation3d()),
        0.0,
        0.0,
        0.45,
        0.95,
        0.05,
        1.0,
        false,
        50.0);
  }
}
