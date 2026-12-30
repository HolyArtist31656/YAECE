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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import yaece.season.MatchPeriod;

@DisplayName("gears-scouting-2027 Schema v1 files")
class PitDaemonSchemaBridgeTest {

  private static final double EPS = 1e-9;

  private String cacheJson;
  private String priorsJson;

  @BeforeEach
  void readGoldenFiles() throws IOException {
    cacheJson = resource("golden_event_cache_v1.json");
    priorsJson = resource("golden_scouting_priors_v1.json");
  }

  @Test
  @DisplayName("golden event cache: every value YAECE uses is read exactly")
  void goldenEventCacheParsesExactly() {
    TbaEventCache cache = TbaEventCache.fromJson(cacheJson);

    assertEquals("2027mnmi2", cache.eventKey());
    assertEquals(2027, cache.seasonYear());
    assertEquals(Instant.parse("2027-03-05T15:00:00Z").getEpochSecond(), cache.generatedEpochSec());
    assertEquals(
        Map.of(
            1,
            new TbaEventCache.MatchScheduleEntry(
                1, List.of(2181, 2846, 4607), List.of(1732, 2502, 3184))),
        cache.matches());
    assertEquals(Set.of(1732, 2181, 2502, 2846, 3184, 4607), cache.statboticsPriors().keySet());
    double[][] epas = {
      {1732, 33.5}, {2181, 35.2}, {2502, 29.1}, {2846, 31.8}, {3184, 26.4}, {4607, 24.0}
    };
    for (double[] epa : epas) {
      assertEquals(epa[1], cache.priorForTeam((int) epa[0]).orElseThrow().epaTotal(), EPS);
    }
    assertEquals(
        List.of(2846, 4607), cache.rosterForMatch(1, 2181).orElseThrow().allyTeamNumbers());
  }

  @Test
  @DisplayName("golden scouting priors: every value is kept in Schema v1 units")
  void goldenScoutingPriorsParseExactly() {
    Map<Integer, PitTeamPrior> priors =
        PitDaemonBundle.fromJson(cacheJson, priorsJson).teamPriors();

    assertEquals(
        Map.of(
            2181,
            new PitTeamPrior(
                2181,
                35.2,
                36.8,
                4.68,
                0.3,
                0.02,
                0.3,
                0.85,
                0.9,
                Map.of("left_corridor", 0.6, "center_corridor", 0.4)),
            2846,
            new PitTeamPrior(
                2846,
                31.8,
                32.4,
                4.45,
                0.8,
                0.04,
                0.42,
                0.78,
                0.82,
                Map.of("right_corridor", 0.7, "center_corridor", 0.3))),
        priors);
  }

  @Test
  @DisplayName("profiles convert points per match, 0 to 1 susceptibility, and site shares")
  void profilesUseYaeceUnits() {
    OpponentProfile profile =
        ScoutingPriorRegistry.fromJson(priorsJson).findTeamProfile(2181).orElseThrow();

    assertEquals(35.2 / 2.5, profile.expectedPointsPerMinute(), EPS);
    assertEquals(0.8, profile.defenseSusceptibility(), EPS);
    assertEquals(4.68, profile.maxSpeedMps(), EPS);
    assertEquals(1.2, profile.sitePreferenceMultiplier("left_corridor"), EPS);
    assertEquals(0.8, profile.sitePreferenceMultiplier("center_corridor"), EPS);
    double favorite = profile.effectiveThreatWeight(MatchPeriod.TELEOP, 60.0, "left_corridor");
    double unlisted = profile.effectiveThreatWeight(MatchPeriod.TELEOP, 60.0, "elsewhere");
    assertTrue(favorite > unlisted, "a favorite site must be the bigger threat");
  }

  @Test
  @DisplayName("a normal team gets the neutral susceptibility, and zeros stay valid")
  void neutralAndZeroValuesConvert() {
    PitTeamPrior normal =
        new PitTeamPrior(1, -3.0, 0.0, 4.5, 0.0, 0.0, 0.5, 0.0, 0.0, Map.of("a", 1.0, "b", 0.0));
    OpponentProfile profile = normal.toOpponentProfile(160.0);

    assertEquals(OpponentProfile.DEFAULT_DEFENSE_SUSCEPTIBILITY, profile.defenseSusceptibility());
    assertEquals(0.0, profile.expectedPointsPerMinute());
    assertEquals(2.0, profile.sitePreferenceMultiplier("a"), EPS);
    assertEquals(0.2, profile.sitePreferenceMultiplier("b"), EPS);
  }

  @Test
  @DisplayName("a capability profile takes speed, resistance and climb chance from the file")
  void capabilityProfileTakesScoutedValues() {
    RobotCapabilityProfile base =
        new RobotCapabilityProfile(9999, 8, 4.0, 4.0, 8.0, 0.5, 0.3, 0.4, true, 0.1, 5.0, 0.2);
    RobotCapabilityProfile merged =
        PitDaemonBundle.fromJson(cacheJson, priorsJson).teamPriors().get(2181).applyTo(base);

    assertEquals(
        new RobotCapabilityProfile(2181, 8, 4.0, 4.68, 8.0, 0.5, 0.3, 0.4, true, 0.85, 5.0, 0.9),
        merged);
  }

  @Test
  @DisplayName("keys that only the pits use may be missing, new, or change type")
  void pitOnlyKeysAreIgnored() {
    String cache =
        cacheJson
            .replace("\"LOCAL_CAUSAL_FAILOVER\"", "{\"name\": \"new\", \"rmse\": [1, null]}")
            .replace("\"epaSource\"", "\"futureKey\": [[{}]], \"epaSource\"");
    String priors =
        priorsJson
            .replaceAll("\"rawReconciledHistory\": \\[[^]]*]", "\"rawReconciledHistory\": [null]")
            .replace("\"cvConfidence\": \"HIGH\"", "\"cvConfidence\": 0.93, \"cvModel\": {}");
    assertTrue(priors.contains("[null]") && priors.contains("cvModel"), "the edits must apply");

    assertEquals(
        PitDaemonBundle.fromJson(cacheJson, priorsJson), PitDaemonBundle.fromJson(cache, priors));
  }

  @Test
  @DisplayName("a full TBA /matches reply loads, and playoff matches do not replace quals")
  void fullTbaMatchesReply() {
    String match =
        """
        {"key": "2027mnmi2_%1$s", "comp_level": "%2$s", "set_number": 1, "match_number": 1,
         "event_key": "2027mnmi2", "time": 1804260000, "actual_time": null, "winning_alliance": "",
         "score_breakdown": %3$s,
         "videos": [{"type": "youtube", "key": "abc"}],
         "alliances": {
           "red": {"score": -1, "team_keys": ["frc%4$d", "frc12", "frc13"],
                   "surrogate_team_keys": [], "dq_team_keys": ["frc12"]},
           "blue": {"score": -1, "team_keys": ["frc21", "frc22", "frc23"]}}}""";
    String breakdown = "{\"red\": {\"autoPoints\": 3, \"rp\": [true, null]}, \"blue\": null}";
    String unscheduled = "{\"comp_level\": \"qm\", \"match_number\": 2, \"alliances\": null}";
    TbaEventCache cache =
        TbaEventCache.fromJson(
            "{\"schemaVersion\": \"1.1.0\", \"eventKey\": \"2027mnmi2\", \"matches\": ["
                + String.join(
                    ",",
                    match.formatted("qm1", "qm", breakdown, 11),
                    match.formatted("sf1m1", "sf", "null", 91),
                    match.formatted("f1m1", "f", "null", 92),
                    unscheduled)
                + "]}");

    assertEquals(Set.of(1), cache.matches().keySet());
    assertEquals(List.of(11, 12, 13), cache.matches().get(1).redTeams());
  }

  @Test
  @DisplayName("bad files are refused")
  void badFilesAreRefused() {
    assertRefused(cacheJson.replace("\"1.0.0\"", "\"2.0.0\""), priorsJson);
    assertRefused(cacheJson, priorsJson.replace("\"1.0.0\"", "\"10.0.0\""));
    assertRefused(cacheJson, priorsJson.replace("2027mnmi2", "2027mndu"));
    assertRefused(cacheJson, priorsJson.replace("\"teamNumber\": 2181", "\"teamNumber\": 2182"));
    assertRefused(cacheJson, priorsJson.replace("0.02", "1.02"));
    assertRefused(cacheJson, priorsJson.replace("35.2", "NaN"));
    assertRefused(cacheJson.replace("2027-03-05T15:00:00Z", "yesterday"), priorsJson);
  }

  @Test
  @DisplayName("YAECE's own file formats still need their required keys")
  void nativeFormatsAreUnchanged() {
    assertThrows(
        RuntimeException.class, () -> TbaEventCache.fromJson("{\"eventKey\": \"2027mnmi2\"}"));
    assertThrows(RuntimeException.class, () -> ScoutingPriorRegistry.fromJson("{\"teams\": {}}"));
  }

  @Test
  @DisplayName("--pit-bundle-dir copies a checked bundle that the robot can load")
  void commandLineStagesBundle(@TempDir Path temp) throws Exception {
    Path source = Files.createDirectory(temp.resolve("pit"));
    Files.writeString(source.resolve("event_cache.json"), cacheJson);
    Files.writeString(source.resolve("scouting_priors.json"), priorsJson);
    Path out = temp.resolve("robot/deploy/yaece/event_cache.json");

    YaecePitSyncClient.main(
        new String[] {"--pit-bundle-dir", source.toString(), "--out", out.toString()});

    assertEquals(cacheJson, Files.readString(out));
    PitDaemonBundle staged = PitDaemonBundle.fromPitBundleDirectory(out.getParent());
    assertEquals(PitDaemonBundle.fromPitBundleDirectory(source), staged);
    assertEquals(2, staged.toRegistry(160.0).registeredTeamCount());
    try (var files = Files.list(out.getParent())) {
      assertEquals(2, files.count(), "no temporary files are left");
    }
  }

  @Test
  @DisplayName("a bad bundle does not replace the files already in the robot project")
  void badBundleIsNotStaged(@TempDir Path temp) throws IOException {
    Files.writeString(temp.resolve("event_cache.json"), cacheJson);
    Files.writeString(temp.resolve("scouting_priors.json"), "{");
    Path out = temp.resolve("deploy/event_cache.json");

    assertThrows(RuntimeException.class, () -> YaecePitSyncClient.stagePitBundle(temp, out));
    assertFalse(Files.exists(out));
  }

  private static void assertRefused(String cache, String priors) {
    assertThrows(RuntimeException.class, () -> PitDaemonBundle.fromJson(cache, priors));
  }

  private static String resource(String name) throws IOException {
    try (InputStream in = PitDaemonSchemaBridgeTest.class.getResourceAsStream(name)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
