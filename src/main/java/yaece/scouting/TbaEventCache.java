// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import yaece.json.MinimalJson;

/**
 * Immutable offline event cache loaded at robot boot from {@code deploy/yaece/event_cache.json}
 * (staged in the pits; zero outbound HTTP calls on the FMS field VLAN).
 *
 * <p>Combines The Blue Alliance (TBA) match schedules and OPR/DPR/CCWM metrics with Statbotics
 * cold-start EPA priors so Match 1 roster resolution and Empirical Bayes shrinkage work offline.
 *
 * @param eventKey TBA event key (e.g. {@code 2027mndu})
 * @param seasonYear FRC competition year
 * @param generatedEpochSec UNIX timestamp when pit sync wrote this bundle
 * @param matches schedule entries keyed by qualification match number
 * @param statboticsPriors cold-start Statbotics EPA priors keyed by FRC team number
 * @param oprs event OPR map keyed by FRC team number
 */
public record TbaEventCache(
    String eventKey,
    int seasonYear,
    long generatedEpochSec,
    Map<Integer, MatchScheduleEntry> matches,
    Map<Integer, StatboticsTeamPrior> statboticsPriors,
    Map<Integer, Double> oprs) {

  /** Immutable match schedule entry listing Red and Blue 3-team alliances. */
  public record MatchScheduleEntry(
      int matchNumber, List<Integer> redTeams, List<Integer> blueTeams) {
    public MatchScheduleEntry {
      if (matchNumber <= 0) {
        throw new IllegalArgumentException("matchNumber must be > 0");
      }
      redTeams = List.copyOf(Objects.requireNonNull(redTeams, "redTeams"));
      blueTeams = List.copyOf(Objects.requireNonNull(blueTeams, "blueTeams"));
    }
  }

  /** Immutable Statbotics cold-start prior for a single FRC team. */
  public record StatboticsTeamPrior(
      int teamNumber,
      double epaTotal,
      double epaAuto,
      double epaTeleop,
      double epaEndgame,
      double normEpa,
      double climbSuccessRate) {
    public StatboticsTeamPrior {
      if (teamNumber <= 0) {
        throw new IllegalArgumentException("teamNumber must be > 0");
      }
      requireFinite(epaTotal, "epaTotal");
      requireFinite(epaAuto, "epaAuto");
      requireFinite(epaTeleop, "epaTeleop");
      requireFinite(epaEndgame, "epaEndgame");
      requireFinite(normEpa, "normEpa");
      if (!Double.isFinite(climbSuccessRate) || climbSuccessRate < 0.0 || climbSuccessRate > 1.0) {
        throw new IllegalArgumentException("climbSuccessRate must be in [0, 1]");
      }
    }
  }

  public TbaEventCache {
    Objects.requireNonNull(eventKey, "eventKey must not be null");
    if (eventKey.isBlank()) {
      throw new IllegalArgumentException("eventKey must not be blank");
    }
    if (seasonYear < 2000) {
      throw new IllegalArgumentException("seasonYear must be >= 2000");
    }
    matches = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(matches)));
    statboticsPriors =
        Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(statboticsPriors)));
    oprs = Collections.unmodifiableMap(new LinkedHashMap<>(Objects.requireNonNull(oprs)));
  }

  /**
   * Loads an offline {@code event_cache.json} bundle from disk.
   *
   * @param path path to {@code deploy/yaece/event_cache.json}
   * @return parsed immutable event cache
   * @throws IOException if the file cannot be read
   */
  public static TbaEventCache fromPath(Path path) throws IOException {
    Objects.requireNonNull(path, "path must not be null");
    return fromJson(Files.readString(path, StandardCharsets.UTF_8));
  }

  /**
   * Parses an offline {@code event_cache.json} string using YAECE's zero-dependency {@link
   * MinimalJson}.
   *
   * <p>Also reads a {@code gears-scouting-2027} Schema v1 file, which has a {@code schemaVersion}, a
   * full TBA {@code /event/{key}/matches} reply under {@code matches}, and points per match under
   * {@code teamEpas}. Playoff matches are skipped because their numbers repeat. Unknown keys are
   * ignored.
   *
   * @param json JSON bundle string
   * @return parsed immutable event cache
   */
  public static TbaEventCache fromJson(String json) {
    Map<String, Object> root = MinimalJson.parseObject(json);
    String eventKey = MinimalJson.requireString(root, "eventKey", "TbaEventCache");
    boolean schemaV1 = root.containsKey("schemaVersion");
    if (schemaV1) {
      PitDaemonBundle.requireSchemaV1(root, "TbaEventCache");
    }
    int seasonYear =
        schemaV1 && !root.containsKey("seasonYear")
            ? yearOf(eventKey)
            : MinimalJson.requireInt(root, "seasonYear", "TbaEventCache");
    long generatedEpochSec =
        schemaV1 && !root.containsKey("generatedEpochSec")
            ? parseUtc(MinimalJson.optionalString(root, "generatedAtUtc", null, "TbaEventCache"))
            : (long) MinimalJson.optionalDouble(root, "generatedEpochSec", 0.0, "TbaEventCache");

    Map<Integer, MatchScheduleEntry> matchMap = new LinkedHashMap<>();
    List<Object> matchList = MinimalJson.optionalArray(root, "matches", "TbaEventCache");
    if (matchList != null) {
      for (int i = 0; i < matchList.size(); i++) {
        Map<String, Object> m = MinimalJson.asObject(matchList.get(i), "matches[" + i + "]");
        if (schemaV1 && !m.containsKey("matchNumber")) {
          parseTbaMatch(m, "matches[" + i + "]").ifPresent(e -> matchMap.put(e.matchNumber(), e));
          continue;
        }
        int num = MinimalJson.requireInt(m, "matchNumber", "matches[" + i + "]");
        List<Integer> red = parseIntList(m, "redTeams", "matches[" + i + "]");
        List<Integer> blue = parseIntList(m, "blueTeams", "matches[" + i + "]");
        matchMap.put(num, new MatchScheduleEntry(num, red, blue));
      }
    }

    Map<Integer, StatboticsTeamPrior> priorMap = new LinkedHashMap<>();
    List<Object> priorList = MinimalJson.optionalArray(root, "statboticsPriors", "TbaEventCache");
    if (priorList != null) {
      for (int i = 0; i < priorList.size(); i++) {
        String ctx = "statboticsPriors[" + i + "]";
        Map<String, Object> p = MinimalJson.asObject(priorList.get(i), ctx);
        int team = MinimalJson.requireInt(p, "teamNumber", ctx);
        double total = MinimalJson.requireDouble(p, "epaTotal", ctx);
        double auto = MinimalJson.optionalDouble(p, "epaAuto", 0.0, ctx);
        double teleop = MinimalJson.optionalDouble(p, "epaTeleop", total, ctx);
        double endgame = MinimalJson.optionalDouble(p, "epaEndgame", 0.0, ctx);
        double normEpa = MinimalJson.optionalDouble(p, "normEpa", 1500.0, ctx);
        double climbRate = MinimalJson.optionalDouble(p, "climbSuccessRate", 0.5, ctx);
        priorMap.put(
            team, new StatboticsTeamPrior(team, total, auto, teleop, endgame, normEpa, climbRate));
      }
    }

    Map<String, Object> teamEpas = MinimalJson.optionalObject(root, "teamEpas", "TbaEventCache");
    if (schemaV1 && teamEpas != null) {
      for (Map.Entry<String, Object> entry : teamEpas.entrySet()) {
        int team = parseTeamKey(entry.getKey());
        double epa = MinimalJson.asFiniteDouble(entry.getValue(), "teamEpas." + entry.getKey());
        priorMap.putIfAbsent(team, new StatboticsTeamPrior(team, epa, 0.0, epa, 0.0, 1500.0, 0.5));
      }
    }

    Map<Integer, Double> oprMap = new LinkedHashMap<>();
    Map<String, Object> oprObj = MinimalJson.optionalObject(root, "oprs", "TbaEventCache");
    if (oprObj != null) {
      for (Map.Entry<String, Object> entry : oprObj.entrySet()) {
        int team = parseTeamKey(entry.getKey());
        double opr = MinimalJson.asFiniteDouble(entry.getValue(), "oprs." + entry.getKey());
        oprMap.put(team, opr);
      }
    }

    return new TbaEventCache(eventKey, seasonYear, generatedEpochSec, matchMap, priorMap, oprMap);
  }

  /**
   * Resolves a {@link MatchRoster} for {@code matchNumber} and {@code ownTeamNumber} from the
   * offline schedule cache.
   *
   * @param matchNumber qualification match number
   * @param ownTeamNumber our FRC team number
   * @return resolved roster, or empty if the match or team is not present
   */
  public Optional<MatchRoster> rosterForMatch(int matchNumber, int ownTeamNumber) {
    MatchScheduleEntry entry = matches.get(matchNumber);
    if (entry == null) {
      return Optional.empty();
    }
    boolean onRed = entry.redTeams().contains(ownTeamNumber);
    boolean onBlue = entry.blueTeams().contains(ownTeamNumber);
    if (!onRed && !onBlue) {
      return Optional.empty();
    }
    List<Integer> ownAlliance = onRed ? entry.redTeams() : entry.blueTeams();
    List<Integer> oppAlliance = onRed ? entry.blueTeams() : entry.redTeams();
    List<Integer> allies = new ArrayList<>(2);
    for (int team : ownAlliance) {
      if (team != ownTeamNumber) {
        allies.add(team);
      }
    }
    return Optional.of(new MatchRoster(ownTeamNumber, allies, oppAlliance));
  }

  /**
   * Looks up the Statbotics cold-start prior for a team.
   *
   * @param teamNumber FRC team number
   * @return optional prior record
   */
  public Optional<StatboticsTeamPrior> priorForTeam(int teamNumber) {
    return Optional.ofNullable(statboticsPriors.get(teamNumber));
  }

  /**
   * Reads one match of a TBA {@code /matches} or {@code /matches/simple} reply.
   *
   * @return the match, or empty for a playoff match or one without alliances
   */
  static Optional<MatchScheduleEntry> parseTbaMatch(Map<String, Object> m, String ctx) {
    Object compLevel = m.get("comp_level");
    if (compLevel instanceof String s && !"qm".equals(s)) {
      return Optional.empty();
    }
    int matchNum = MinimalJson.requireInt(m, "match_number", ctx);
    Map<String, Object> alliances = MinimalJson.optionalObject(m, "alliances", ctx);
    if (alliances == null) {
      return Optional.empty();
    }
    Map<String, Object> red = MinimalJson.optionalObject(alliances, "red", ctx + ".alliances");
    Map<String, Object> blue = MinimalJson.optionalObject(alliances, "blue", ctx + ".alliances");
    if (red == null || blue == null) {
      return Optional.empty();
    }
    return Optional.of(
        new MatchScheduleEntry(
            matchNum,
            parseIntList(red, "team_keys", ctx + ".red"),
            parseIntList(blue, "team_keys", ctx + ".blue")));
  }

  private static int yearOf(String eventKey) {
    if (!eventKey.matches("\\d{4}.*")) {
      throw new IllegalArgumentException("eventKey must start with a year: " + eventKey);
    }
    return Integer.parseInt(eventKey.substring(0, 4));
  }

  private static long parseUtc(String text) {
    try {
      return text == null ? 0 : Instant.parse(text).getEpochSecond();
    } catch (DateTimeException ex) {
      throw new IllegalArgumentException("generatedAtUtc is not an ISO-8601 time: " + text, ex);
    }
  }

  private static List<Integer> parseIntList(Map<String, Object> obj, String key, String ctx) {
    List<Object> raw = MinimalJson.requireArray(obj, key, ctx);
    List<Integer> out = new ArrayList<>(raw.size());
    for (Object item : raw) {
      if (item instanceof Number n) {
        out.add(n.intValue());
      } else if (item instanceof String s) {
        out.add(parseTeamKey(s));
      } else {
        throw new IllegalArgumentException(ctx + "." + key + " contains non-team entry: " + item);
      }
    }
    return out;
  }

  private static int parseTeamKey(String raw) {
    String trimmed = raw.trim();
    if (trimmed.startsWith("frc") || trimmed.startsWith("FRC")) {
      trimmed = trimmed.substring(3);
    }
    return Integer.parseInt(trimmed);
  }

  private static void requireFinite(double val, String name) {
    if (!Double.isFinite(val)) {
      throw new IllegalArgumentException(name + " must be finite, got " + val);
    }
  }
}
