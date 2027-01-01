// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import yaece.json.MinimalJson;

/**
 * Immutable 6-robot FRC match roster containing our own team number, up to 2 alliance partners,
 * up to 3 opposing teams, and per-team pre-match ACTIVE / DNS participation flags. Used by {@link
 * ScoutingPriorRegistry} and {@code DefenseInterceptor} to resolve per-robot capabilities and fall
 * back cleanly to {@link OpponentProfile#unknownDefaults(int)} for un-scouted teams.
 *
 * @param ownTeamNumber Our FRC team number (&gt; 0).
 * @param allyTeamNumbers Up to 2 alliance partner team numbers (distinct, disjoint from own and
 *     opponents).
 * @param opponentTeamNumbers Up to 3 opposing alliance team numbers (distinct, disjoint from own
 *     and allies).
 * @param participatingByTeam Per-team ACTIVE ({@code true}) / DNS ({@code false}) map covering
 *     every team in the roster (defaults to {@value #DEFAULT_PARTICIPATING} for omitted teams).
 */
public record MatchRoster(
    int ownTeamNumber,
    List<Integer> allyTeamNumbers,
    List<Integer> opponentTeamNumbers,
    Map<Integer, Boolean> participatingByTeam) {

  /** Maximum number of alliance partner robots in a standard 3v3 FRC match. */
  public static final int MAX_ALLIES = 2;

  /** Maximum number of opposing robots in a standard 3v3 FRC match. */
  public static final int MAX_OPPONENTS = 3;

  /** Default participation state when {@code participating} is omitted in JSON or constructors. */
  public static final boolean DEFAULT_PARTICIPATING = true;

  /** Compact constructor validating roster integrity, uniqueness, and participation flags. */
  public MatchRoster {
    if (ownTeamNumber <= 0) {
      throw new IllegalArgumentException("ownTeamNumber must be > 0");
    }
    allyTeamNumbers = validateTeamList(allyTeamNumbers, "allyTeamNumbers", MAX_ALLIES);
    opponentTeamNumbers =
        validateTeamList(opponentTeamNumbers, "opponentTeamNumbers", MAX_OPPONENTS);

    if (allyTeamNumbers.contains(ownTeamNumber)) {
      throw new IllegalArgumentException(
          "allyTeamNumbers cannot include ownTeamNumber (" + ownTeamNumber + ")");
    }
    if (opponentTeamNumbers.contains(ownTeamNumber)) {
      throw new IllegalArgumentException(
          "opponentTeamNumbers cannot include ownTeamNumber (" + ownTeamNumber + ")");
    }
    for (int ally : allyTeamNumbers) {
      if (opponentTeamNumbers.contains(ally)) {
        throw new IllegalArgumentException(
            "Team " + ally + " cannot appear in both allyTeamNumbers and opponentTeamNumbers");
      }
    }

    Map<Integer, Boolean> normalized =
        new LinkedHashMap<>(1 + allyTeamNumbers.size() + opponentTeamNumbers.size());
    normalized.put(ownTeamNumber, DEFAULT_PARTICIPATING);
    for (int ally : allyTeamNumbers) {
      normalized.put(ally, DEFAULT_PARTICIPATING);
    }
    for (int opp : opponentTeamNumbers) {
      normalized.put(opp, DEFAULT_PARTICIPATING);
    }
    if (participatingByTeam != null) {
      for (Map.Entry<Integer, Boolean> entry : participatingByTeam.entrySet()) {
        Integer team = entry.getKey();
        Boolean active = entry.getValue();
        if (team == null || !normalized.containsKey(team)) {
          throw new IllegalArgumentException(
              "participatingByTeam contains team not in roster: " + team);
        }
        if (active == null) {
          throw new IllegalArgumentException(
              "participatingByTeam value must not be null for team " + team);
        }
        normalized.put(team, active);
      }
    }
    participatingByTeam = Collections.unmodifiableMap(normalized);
  }

  /**
   * Backward-compatible 3-argument constructor defaulting every rostered team to {@code
   * participating = true}.
   *
   * @param ownTeamNumber Our FRC team number (&gt; 0).
   * @param allyTeamNumbers Up to 2 alliance partner team numbers.
   * @param opponentTeamNumbers Up to 3 opposing alliance team numbers.
   */
  public MatchRoster(
      int ownTeamNumber, List<Integer> allyTeamNumbers, List<Integer> opponentTeamNumbers) {
    this(ownTeamNumber, allyTeamNumbers, opponentTeamNumbers, Map.of());
  }

  /**
   * Creates a {@link MatchRoster} from our team number, ally team numbers, and opponent team
   * numbers, with every team defaulting to {@code participating = true}.
   *
   * @param ownTeamNumber Our FRC team number (&gt; 0).
   * @param allyTeamNumbers Up to 2 alliance partner team numbers.
   * @param opponentTeamNumbers Up to 3 opposing alliance team numbers.
   * @return Validated {@link MatchRoster}.
   */
  public static MatchRoster of(
      int ownTeamNumber, List<Integer> allyTeamNumbers, List<Integer> opponentTeamNumbers) {
    return new MatchRoster(ownTeamNumber, allyTeamNumbers, opponentTeamNumbers);
  }

  /**
   * Creates a {@link MatchRoster} with explicit per-team participation flags.
   *
   * @param ownTeamNumber Our FRC team number (&gt; 0).
   * @param allyTeamNumbers Up to 2 alliance partner team numbers.
   * @param opponentTeamNumbers Up to 3 opposing alliance team numbers.
   * @param participatingByTeam Optional map of team number to ACTIVE ({@code true}) / DNS ({@code
   *     false}); omitted teams default to {@code true}.
   * @return Validated {@link MatchRoster}.
   */
  public static MatchRoster of(
      int ownTeamNumber,
      List<Integer> allyTeamNumbers,
      List<Integer> opponentTeamNumbers,
      Map<Integer, Boolean> participatingByTeam) {
    return new MatchRoster(
        ownTeamNumber, allyTeamNumbers, opponentTeamNumbers, participatingByTeam);
  }

  /**
   * Returns true if {@code teamNumber} is our own team.
   *
   * @param teamNumber Team number to test.
   * @return True when {@code teamNumber == ownTeamNumber}.
   */
  public boolean isOwnTeam(int teamNumber) {
    return teamNumber == ownTeamNumber;
  }

  /**
   * Returns true if {@code teamNumber} is listed as an alliance partner.
   *
   * @param teamNumber Team number to test.
   * @return True when {@code teamNumber} is an ally.
   */
  public boolean isAlly(int teamNumber) {
    return allyTeamNumbers.contains(teamNumber);
  }

  /**
   * Returns true if {@code teamNumber} is listed as an opponent.
   *
   * @param teamNumber Team number to test.
   * @return True when {@code teamNumber} is an opponent.
   */
  public boolean isOpponent(int teamNumber) {
    return opponentTeamNumbers.contains(teamNumber);
  }

  /**
   * Returns all team numbers in the match (own team, then allies, then opponents).
   *
   * @return Unmodifiable list of all team numbers in the roster.
   */
  public List<Integer> allTeams() {
    List<Integer> all = new ArrayList<>(1 + allyTeamNumbers.size() + opponentTeamNumbers.size());
    all.add(ownTeamNumber);
    all.addAll(allyTeamNumbers);
    all.addAll(opponentTeamNumbers);
    return List.copyOf(all);
  }

  /**
   * Resolves {@link OpponentProfile} entries for every ally in this roster using {@code registry},
   * falling back to {@link OpponentProfile#unknownDefaults(int)} for un-scouted teams.
   *
   * @param registry Scouting prior registry.
   * @return Unmodifiable insertion-ordered map from ally team number to resolved profile.
   */
  public Map<Integer, OpponentProfile> resolveAllyProfiles(ScoutingPriorRegistry registry) {
    Objects.requireNonNull(registry, "registry must not be null");
    return resolveProfilesFor(allyTeamNumbers, registry);
  }

  /**
   * Resolves {@link OpponentProfile} entries for every opponent in this roster using {@code
   * registry}, falling back to {@link OpponentProfile#unknownDefaults(int)} for un-scouted teams.
   *
   * @param registry Scouting prior registry.
   * @return Unmodifiable insertion-ordered map from opponent team number to resolved profile.
   */
  public Map<Integer, OpponentProfile> resolveOpponentProfiles(ScoutingPriorRegistry registry) {
    Objects.requireNonNull(registry, "registry must not be null");
    return resolveProfilesFor(opponentTeamNumbers, registry);
  }

  /**
   * Returns true if {@code teamNumber} is in this roster and marked ACTIVE ({@code participating ==
   * true}).
   *
   * @param teamNumber Team number to test.
   * @return True when {@code teamNumber} is rostered and participating.
   */
  public boolean isParticipating(int teamNumber) {
    return Boolean.TRUE.equals(participatingByTeam.get(teamNumber));
  }

  /**
   * Returns true if {@code teamNumber} is in this roster and marked DNS ({@code participating ==
   * false}).
   *
   * @param teamNumber Team number to test.
   * @return True when {@code teamNumber} is rostered and marked DNS.
   */
  public boolean isDns(int teamNumber) {
    return Boolean.FALSE.equals(participatingByTeam.get(teamNumber));
  }

  /**
   * Returns an unmodifiable list of participating (ACTIVE) alliance partner team numbers.
   *
   * @return Participating ally team numbers.
   */
  public List<Integer> participatingAllies() {
    List<Integer> active = new ArrayList<>(allyTeamNumbers.size());
    for (int ally : allyTeamNumbers) {
      if (isParticipating(ally)) {
        active.add(ally);
      }
    }
    return List.copyOf(active);
  }

  /**
   * Returns an unmodifiable list of participating (ACTIVE) opposing team numbers.
   *
   * @return Participating opponent team numbers.
   */
  public List<Integer> participatingOpponents() {
    List<Integer> active = new ArrayList<>(opponentTeamNumbers.size());
    for (int opp : opponentTeamNumbers) {
      if (isParticipating(opp)) {
        active.add(opp);
      }
    }
    return List.copyOf(active);
  }

  /**
   * Returns an unmodifiable list of all participating (ACTIVE) teams in the roster.
   *
   * @return Participating teams in roster order.
   */
  public List<Integer> participatingTeams() {
    List<Integer> active = new ArrayList<>(participatingByTeam.size());
    for (Map.Entry<Integer, Boolean> e : participatingByTeam.entrySet()) {
      if (Boolean.TRUE.equals(e.getValue())) {
        active.add(e.getKey());
      }
    }
    return List.copyOf(active);
  }

  /**
   * Returns an unmodifiable list of all teams marked DNS ({@code participating == false}).
   *
   * @return DNS teams in roster order.
   */
  public List<Integer> dnsTeams() {
    List<Integer> dns = new ArrayList<>();
    for (Map.Entry<Integer, Boolean> e : participatingByTeam.entrySet()) {
      if (Boolean.FALSE.equals(e.getValue())) {
        dns.add(e.getKey());
      }
    }
    return List.copyOf(dns);
  }

  /**
   * Returns a new {@link MatchRoster} with {@code teamNumber}'s participation status updated.
   *
   * @param teamNumber Rostered FRC team number.
   * @param participating True for ACTIVE, false for DNS.
   * @return Updated immutable {@link MatchRoster}.
   */
  public MatchRoster withParticipating(int teamNumber, boolean participating) {
    if (!participatingByTeam.containsKey(teamNumber)) {
      throw new IllegalArgumentException("Team " + teamNumber + " is not in this MatchRoster");
    }
    if (participatingByTeam.get(teamNumber) == participating) {
      return this;
    }
    Map<Integer, Boolean> updated = new LinkedHashMap<>(participatingByTeam);
    updated.put(teamNumber, participating);
    return new MatchRoster(ownTeamNumber, allyTeamNumbers, opponentTeamNumbers, updated);
  }

  /**
   * Serializes this roster to JSON, including per-team {@code participating} flags.
   *
   * @return Canonical JSON representation.
   */
  public String toJson() {
    StringBuilder sb = new StringBuilder(160);
    sb.append("{\"ownTeam\":").append(ownTeamNumber);
    sb.append(",\"allies\":");
    appendIntArray(sb, allyTeamNumbers);
    sb.append(",\"opponents\":");
    appendIntArray(sb, opponentTeamNumbers);
    sb.append(",\"participating\":{");
    int idx = 0;
    for (Map.Entry<Integer, Boolean> entry : participatingByTeam.entrySet()) {
      if (idx++ > 0) {
        sb.append(',');
      }
      sb.append('"').append(entry.getKey()).append("\":").append(entry.getValue());
    }
    sb.append("}}");
    return sb.toString();
  }

  /**
   * Parses a {@link MatchRoster} from JSON using YAECE's zero-dependency {@link MinimalJson}.
   *
   * <p>Expected format (the {@code participating} map is optional and defaults every team to {@code
   * true}):
   *
   * <pre>{@code
   * {
   *   "ownTeam": 2181,
   *   "allies": [254, 1678],
   *   "opponents": [6328, 2910, 3847],
   *   "participating": { "254": false }
   * }
   * }</pre>
   *
   * @param json Raw JSON object text.
   * @return Parsed {@link MatchRoster}.
   */
  public static MatchRoster fromJson(String json) {
    Objects.requireNonNull(json, "json must not be null");
    return fromJsonMap(MinimalJson.parseObject(json), "matchRoster");
  }

  /** Package-private parser shared with {@link ScoutingPriorRegistry#fromJson(String)}. */
  static MatchRoster fromJsonMap(Map<String, Object> obj, String ctx) {
    return fromJsonMap(obj, ctx, null);
  }

  /**
   * Package-private parser that also records every team whose participation flag was explicitly
   * specified inside the {@code matchRoster} object ({@code ownParticipating}, object team entries,
   * or {@code participating} map).
   */
  static MatchRoster fromJsonMap(
      Map<String, Object> obj, String ctx, Set<Integer> explicitParticipatingTeamsOut) {
    int ownTeam = MinimalJson.requireInt(obj, "ownTeam", ctx);
    Map<Integer, Boolean> participating = new LinkedHashMap<>();
    if (obj.containsKey("ownParticipating") && obj.get("ownParticipating") != null) {
      participating.put(
          ownTeam,
          MinimalJson.optionalBoolean(obj, "ownParticipating", DEFAULT_PARTICIPATING, ctx));
      if (explicitParticipatingTeamsOut != null) {
        explicitParticipatingTeamsOut.add(ownTeam);
      }
    }
    List<Integer> allies =
        parseTeamEntries(obj, "allies", ctx, participating, explicitParticipatingTeamsOut);
    List<Integer> opponents =
        parseTeamEntries(obj, "opponents", ctx, participating, explicitParticipatingTeamsOut);

    Map<String, Object> participatingObj = MinimalJson.optionalObject(obj, "participating", ctx);
    if (participatingObj != null) {
      String pCtx = ctx + ".participating";
      Set<Integer> seenKeys = new LinkedHashSet<>(participatingObj.size());
      for (String key : participatingObj.keySet()) {
        int team = parseTeamKey(key, pCtx);
        if (!seenKeys.add(team)) {
          throw new IllegalArgumentException(pCtx + " contains duplicate key for team " + team);
        }
        boolean active = MinimalJson.requireBoolean(participatingObj, key, pCtx);
        participating.put(team, active);
        if (explicitParticipatingTeamsOut != null) {
          explicitParticipatingTeamsOut.add(team);
        }
      }
    }
    return new MatchRoster(ownTeam, allies, opponents, participating);
  }

  private static List<Integer> parseTeamEntries(
      Map<String, Object> obj,
      String key,
      String ctx,
      Map<Integer, Boolean> participatingOut,
      Set<Integer> explicitParticipatingTeamsOut) {
    List<Object> raw = MinimalJson.optionalArray(obj, key, ctx);
    List<Integer> out = new ArrayList<>(raw.size());
    for (int i = 0; i < raw.size(); i++) {
      Object item = raw.get(i);
      if (item instanceof Number num) {
        long trunc = num.longValue();
        if (trunc <= 0 || trunc > Integer.MAX_VALUE) {
          throw new IllegalArgumentException(
              ctx + "." + key + "[" + i + "] must be a positive 32-bit team number");
        }
        out.add((int) trunc);
      } else if (item instanceof Map<?, ?>) {
        String elemCtx = ctx + "." + key + "[" + i + "]";
        Map<String, Object> entry = MinimalJson.asObject(item, elemCtx);
        int team = MinimalJson.requireInt(entry, "teamNumber", elemCtx);
        boolean active =
            MinimalJson.optionalBoolean(entry, "participating", DEFAULT_PARTICIPATING, elemCtx);
        out.add(team);
        participatingOut.put(team, active);
        if (explicitParticipatingTeamsOut != null
            && entry.containsKey("participating")
            && entry.get("participating") != null) {
          explicitParticipatingTeamsOut.add(team);
        }
      } else {
        throw new IllegalArgumentException(
            ctx + "." + key + "[" + i + "] must be an integer or team entry object");
      }
    }
    return out;
  }

  private static int parseTeamKey(String raw, String ctx) {
    String trimmed = raw.trim();
    if (trimmed.regionMatches(true, 0, "frc", 0, 3)) {
      trimmed = trimmed.substring(3);
    }
    try {
      return Integer.parseInt(trimmed);
    } catch (NumberFormatException ex) {
      throw new IllegalArgumentException(ctx + " contains invalid team key: " + raw, ex);
    }
  }

  private static void appendIntArray(StringBuilder sb, List<Integer> values) {
    sb.append('[');
    for (int i = 0; i < values.size(); i++) {
      if (i > 0) {
        sb.append(',');
      }
      sb.append(values.get(i));
    }
    sb.append(']');
  }

  private static Map<Integer, OpponentProfile> resolveProfilesFor(
      List<Integer> teams, ScoutingPriorRegistry registry) {
    Map<Integer, OpponentProfile> out = new LinkedHashMap<>(teams.size());
    for (int team : teams) {
      out.put(
          team,
          registry.findTeamProfile(team).orElseGet(() -> OpponentProfile.unknownDefaults(team)));
    }
    return Collections.unmodifiableMap(out);
  }

  private static List<Integer> validateTeamList(List<Integer> raw, String name, int maxSize) {
    if (raw == null || raw.isEmpty()) {
      return List.of();
    }
    if (raw.size() > maxSize) {
      throw new IllegalArgumentException(
          name + " cannot contain more than " + maxSize + " teams (got " + raw.size() + ")");
    }
    Set<Integer> seen = new LinkedHashSet<>(raw.size());
    for (Integer team : raw) {
      if (team == null || team <= 0) {
        throw new IllegalArgumentException(name + " entries must be positive team numbers");
      }
      if (!seen.add(team)) {
        throw new IllegalArgumentException(name + " contains duplicate team number " + team);
      }
    }
    return List.copyOf(seen);
  }
}
