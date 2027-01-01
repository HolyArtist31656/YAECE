// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yaece.json.JsonParseException;
import yaece.season.MatchPeriod;

@DisplayName("Pre-match ACTIVE / DNS participating schema models")
class PreMatchParticipationSchemaTest {

  @Test
  @DisplayName("PitTeamPrior defaults participating=true when omitted and round-trips both states")
  void pitTeamPriorJsonRoundTripWithAndWithoutParticipating() {
    String withoutField =
        """
        {
          "teamNumber": 2181,
          "priorBlendedEpa": 35.2,
          "rawReconciledMean": 36.8,
          "maxDriveSpeedMps": 4.68,
          "stoppedSecondsMean": 0.3,
          "disconnectProbability": 0.02,
          "defenseSusceptibility": 0.3,
          "defenseResistanceFactor": 0.85,
          "climbSuccessProb": 0.9,
          "preferredSiteWeights": { "left_corridor": 0.6, "center_corridor": 0.4 }
        }
        """;

    PitTeamPrior parsedDefault = PitTeamPrior.fromJson(withoutField);
    assertTrue(parsedDefault.participating(), "omitted participating must default to true");
    assertEquals(parsedDefault, PitTeamPrior.fromJson(parsedDefault.toJson()));

    PitTeamPrior dnsPrior = parsedDefault.withParticipating(false);
    assertFalse(dnsPrior.participating());
    String dnsJson = dnsPrior.toJson();
    assertTrue(dnsJson.contains("\"participating\":false"));
    PitTeamPrior roundTrippedDns = PitTeamPrior.fromJson(dnsJson);
    assertEquals(dnsPrior, roundTrippedDns);
    assertFalse(roundTrippedDns.participating());
  }

  @Test
  @DisplayName(
      "PitDaemonBundle reads golden Schema v1 fixtures without participating and honors explicit DNS")
  void pitDaemonBundleBackwardCompatAndExplicitParticipating() throws IOException {
    String cacheJson = resource("golden_event_cache_v1.json");
    String goldenPriorsJson = resource("golden_scouting_priors_v1.json");

    PitDaemonBundle goldenBundle = PitDaemonBundle.fromJson(cacheJson, goldenPriorsJson);
    assertTrue(goldenBundle.teamPriors().get(2181).participating());
    assertTrue(goldenBundle.teamPriors().get(2846).participating());

    MatchRoster goldenRoster = goldenBundle.rosterForMatch(1, 2181).orElseThrow();
    assertTrue(goldenRoster.isParticipating(2181));
    assertTrue(goldenRoster.isParticipating(2846));
    assertTrue(goldenRoster.dnsTeams().isEmpty());

    // Inject participating=false for team 2846 and participating=true for team 2181
    String withDnsPriorsJson =
        goldenPriorsJson
            .replace(
                "\"cvConfidence\": \"HIGH\"\n    },\n    \"2846\"",
                "\"cvConfidence\": \"HIGH\",\n      \"participating\": true\n    },\n    \"2846\"")
            .replace(
                "\"center_corridor\": 0.3\n      },\n      \"cvConfidence\": \"HIGH\"",
                "\"center_corridor\": 0.3\n      },\n      \"participating\": false,\n      \"cvConfidence\": \"HIGH\"");

    PitDaemonBundle dnsBundle = PitDaemonBundle.fromJson(cacheJson, withDnsPriorsJson);
    assertTrue(dnsBundle.teamPriors().get(2181).participating());
    assertFalse(dnsBundle.teamPriors().get(2846).participating());

    MatchRoster dnsRoster = dnsBundle.rosterForMatch(1, 2181).orElseThrow();
    assertTrue(dnsRoster.isParticipating(2181));
    assertFalse(dnsRoster.isParticipating(2846));
    assertTrue(dnsRoster.isDns(2846));
    assertEquals(List.of(4607), dnsRoster.participatingAllies());
    assertEquals(List.of(2846), dnsRoster.dnsTeams());

    ScoutingPriorRegistry registry = dnsBundle.toRegistry(150.0);
    assertTrue(registry.isTeamParticipating(2181));
    assertFalse(registry.isTeamParticipating(2846));
    assertTrue(registry.bindTrackToTeam(7, 2846));
    assertFalse(registry.isTrackParticipating(7));
    assertEquals(0.0, registry.threatMultiplierFor(7, MatchPeriod.TELEOP, 80.0, ""), 1e-9);
  }

  @Test
  @DisplayName(
      "MatchRoster preserves backward compatibility without participating and round-trips DNS state")
  void matchRosterJsonRoundTripWithAndWithoutParticipating() {
    String legacyJson =
        """
        {
          "ownTeam": 2181,
          "allies": [254, 1678],
          "opponents": [6328, 2910, 3847]
        }
        """;

    MatchRoster legacy = MatchRoster.fromJson(legacyJson);
    assertEquals(MatchRoster.of(2181, List.of(254, 1678), List.of(6328, 2910, 3847)), legacy);
    for (int team : legacy.allTeams()) {
      assertTrue(legacy.isParticipating(team), "legacy team " + team + " must default active");
      assertFalse(legacy.isDns(team));
    }
    assertEquals(legacy, MatchRoster.fromJson(legacy.toJson()));

    String withDnsJson =
        """
        {
          "ownTeam": 2181,
          "allies": [254, 1678],
          "opponents": [6328, 2910, 3847],
          "participating": {
            "254": false,
            "2910": false,
            "6328": true
          }
        }
        """;
    MatchRoster withDns = MatchRoster.fromJson(withDnsJson);
    assertTrue(withDns.isParticipating(2181));
    assertFalse(withDns.isParticipating(254));
    assertTrue(withDns.isDns(254));
    assertTrue(withDns.isParticipating(1678));
    assertTrue(withDns.isParticipating(6328));
    assertFalse(withDns.isParticipating(2910));
    assertTrue(withDns.isParticipating(3847));
    assertEquals(List.of(1678), withDns.participatingAllies());
    assertEquals(List.of(6328, 3847), withDns.participatingOpponents());
    assertEquals(List.of(254, 2910), withDns.dnsTeams());

    MatchRoster roundTripped = MatchRoster.fromJson(withDns.toJson());
    assertEquals(withDns, roundTripped);

    MatchRoster toggledBack = withDns.withParticipating(254, true);
    assertTrue(toggledBack.isParticipating(254));
    assertEquals(List.of(2910), toggledBack.dnsTeams());
  }

  @Test
  @DisplayName("MatchRoster and PitTeamPrior fail closed on invalid participating fields")
  void invalidParticipatingInputsFailClosed() {
    assertThrows(
        JsonParseException.class,
        () ->
            PitTeamPrior.fromJson(
                """
                {
                  "teamNumber": 2181,
                  "priorBlendedEpa": 35.0,
                  "participating": "no"
                }
                """));

    assertThrows(
        IllegalArgumentException.class,
        () ->
            MatchRoster.fromJson(
                """
                {
                  "ownTeam": 2181,
                  "allies": [254],
                  "opponents": [6328],
                  "participating": { "9999": false }
                }
                """));

    assertThrows(
        JsonParseException.class,
        () ->
            MatchRoster.fromJson(
                """
                {
                  "ownTeam": 2181,
                  "allies": [254],
                  "opponents": [6328],
                  "participating": { "254": "dns" }
                }
                """));

    assertThrows(
        IllegalArgumentException.class,
        () -> MatchRoster.of(2181, List.of(254), List.of(6328), Map.of(9999, false)));
  }

  @Test
  @DisplayName("ScoutingPriorRegistry native JSON honors participating on teams and matchRoster")
  void nativeScoutingJsonPropagatesParticipating() {
    String json =
        """
        {
          "matchRoster": {
            "ownTeam": 2181,
            "allies": [254, 1678],
            "opponents": [6328, 2910, 3847],
            "participating": { "2910": false }
          },
          "teams": [
            {
              "teamNumber": 6328,
              "role": "PRIMARY_SCORER",
              "participating": false
            },
            {
              "teamNumber": 3847,
              "role": "SECONDARY_SCORER"
            }
          ]
        }
        """;

    ScoutingPriorRegistry registry = ScoutingPriorRegistry.fromJson(json);
    MatchRoster roster = registry.getMatchRoster().orElseThrow();
    assertFalse(registry.isTeamParticipating(2910));
    assertFalse(registry.isTeamParticipating(6328));
    assertTrue(registry.isTeamParticipating(3847));
    assertFalse(roster.isParticipating(2910));
    assertFalse(roster.isParticipating(6328));
    assertTrue(roster.isParticipating(3847));
  }

  @Test
  @DisplayName(
      "matchRoster explicit participating overrides teams[] regardless of FRC case, ownParticipating,"
          + " or object entries")
  void matchRosterExplicitParticipatingPrecedenceAndDuplicateOrOverflowRejection() {
    String json =
        """
        {
          "matchRoster": {
            "ownTeam": 2181,
            "ownParticipating": true,
            "allies": [{"teamNumber": 254, "participating": true}, 1678],
            "opponents": [6328, 2910],
            "participating": { " FRC6328 ": true }
          },
          "teams": [
            { "teamNumber": 2181, "participating": false },
            { "teamNumber": 254, "participating": false },
            { "teamNumber": 6328, "participating": false },
            { "teamNumber": 1678, "participating": false }
          ]
        }
        """;

    ScoutingPriorRegistry registry = ScoutingPriorRegistry.fromJson(json);
    MatchRoster roster = registry.getMatchRoster().orElseThrow();
    assertTrue(
        roster.isParticipating(2181), "ownParticipating=true must beat teams[].participating");
    assertTrue(roster.isParticipating(254), "object entry participating=true must beat teams[]");
    assertTrue(
        roster.isParticipating(6328), "uppercase FRC key in participating must beat teams[]");
    assertFalse(roster.isParticipating(1678), "unmentioned team inherits teams[].participating");
    assertTrue(roster.isParticipating(2910), "omitted team defaults ACTIVE");

    // Duplicate keys referring to the same team in participating must fail closed
    assertThrows(
        IllegalArgumentException.class,
        () ->
            MatchRoster.fromJson(
                """
                {
                  "ownTeam": 2181,
                  "allies": [254],
                  "opponents": [6328],
                  "participating": { "254": true, "frc254": false }
                }
                """));

    // 64-bit integer overflow in allies must fail closed rather than wrapping to a fake team
    assertThrows(
        IllegalArgumentException.class,
        () ->
            MatchRoster.fromJson(
                """
                {
                  "ownTeam": 2181,
                  "allies": [4294967297],
                  "opponents": [6328]
                }
                """));
  }

  @Test
  @DisplayName("PitTeamPrior escapes control chars in toJson and enforces null safety")
  void pitTeamPriorControlCharRoundTripAndNullSafety() {
    PitTeamPrior withSpecialSite =
        new PitTeamPrior(
            2181,
            35.0,
            35.0,
            4.5,
            0.2,
            0.02,
            0.5,
            0.8,
            0.9,
            Map.of("site\b\f\u0001\"\\", 1.0),
            false);
    PitTeamPrior roundTripped = PitTeamPrior.fromJson(withSpecialSite.toJson());
    assertEquals(withSpecialSite, roundTripped);

    Map<String, Double> nullValMap = new HashMap<>();
    nullValMap.put("hub", null);
    assertThrows(
        NullPointerException.class,
        () -> new PitTeamPrior(2181, 35.0, 35.0, 4.5, 0.0, 0.0, 0.5, 0.8, 0.9, nullValMap));

    Map<String, Double> nullKeyMap = new HashMap<>();
    nullKeyMap.put(null, 1.0);
    assertThrows(
        NullPointerException.class,
        () -> new PitTeamPrior(2181, 35.0, 35.0, 4.5, 0.0, 0.0, 0.5, 0.8, 0.9, nullKeyMap));

    assertThrows(NullPointerException.class, () -> withSpecialSite.applyTo(null));

    TbaEventCache emptyCache =
        new TbaEventCache("2027mnmi2", 2027, 0L, Map.of(), Map.of(), Map.of());
    PitDaemonBundle emptyBundle = new PitDaemonBundle(emptyCache, Map.of());
    assertThrows(IllegalArgumentException.class, () -> emptyBundle.toRegistry(0.0));
    assertThrows(IllegalArgumentException.class, () -> emptyBundle.toRegistry(Double.NaN));
    assertThrows(NullPointerException.class, () -> new PitDaemonBundle(emptyCache, null));
  }

  @Test
  @DisplayName("concurrent setTeamParticipating preserves all updates in active MatchRoster")
  void concurrentSetTeamParticipatingPreservesAllUpdates() throws Exception {
    MatchRoster roster = MatchRoster.of(2181, List.of(254, 1678), List.of(6328, 2910, 3847));
    ScoutingPriorRegistry registry = new ScoutingPriorRegistry().setMatchRoster(roster);
    List<Integer> teams = roster.allTeams();

    ExecutorService pool = Executors.newFixedThreadPool(teams.size());
    try {
      for (int round = 0; round < 20; round++) {
        boolean targetState = (round % 2) == 1;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(teams.size());
        for (int team : teams) {
          pool.submit(
              () -> {
                try {
                  start.await();
                  registry.setTeamParticipating(team, targetState);
                } catch (InterruptedException ex) {
                  Thread.currentThread().interrupt();
                } finally {
                  done.countDown();
                }
              });
        }
        start.countDown();
        assertTrue(done.await(5, TimeUnit.SECONDS));

        MatchRoster current = registry.getMatchRoster().orElseThrow();
        for (int team : teams) {
          assertEquals(
              targetState,
              registry.isTeamParticipating(team),
              "registry state mismatch for team " + team + " on round " + round);
          assertEquals(
              targetState,
              current.isParticipating(team),
              "MatchRoster lost concurrent update for team " + team + " on round " + round);
        }
      }
    } finally {
      pool.shutdownNow();
    }
  }

  private static String resource(String name) throws IOException {
    try (InputStream in = PreMatchParticipationSchemaTest.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
