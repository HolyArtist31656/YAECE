// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import yaece.json.MinimalJson;

/**
 * The two Schema v1 files that the {@code gears-scouting-2027} pit daemon writes, {@value
 * #EVENT_CACHE_FILE} and {@value #SCOUTING_PRIORS_FILE}, checked and loaded together.
 *
 * @param eventCache schedule and ratings
 * @param teamPriors scouting values by team number, in Schema v1 units
 */
public record PitDaemonBundle(TbaEventCache eventCache, Map<Integer, PitTeamPrior> teamPriors) {

  /** File name of the schedule and ratings. */
  public static final String EVENT_CACHE_FILE = "event_cache.json";

  /** File name of the scouting values. */
  public static final String SCOUTING_PRIORS_FILE = "scouting_priors.json";

  /** Compact constructor copying the map. */
  public PitDaemonBundle {
    Objects.requireNonNull(eventCache, "eventCache must not be null");
    teamPriors = Collections.unmodifiableMap(new LinkedHashMap<>(teamPriors));
  }

  /**
   * Loads both files from one folder.
   *
   * @param directory folder that has both files
   * @return the loaded bundle
   * @throws IOException if a file cannot be read
   * @throws IllegalArgumentException if a file is not Schema v1, has a bad value, or the two files
   *     are for different events
   */
  public static PitDaemonBundle fromPitBundleDirectory(Path directory) throws IOException {
    Objects.requireNonNull(directory, "directory must not be null");
    return fromJson(
        Files.readString(directory.resolve(EVENT_CACHE_FILE), StandardCharsets.UTF_8),
        Files.readString(directory.resolve(SCOUTING_PRIORS_FILE), StandardCharsets.UTF_8));
  }

  /**
   * Loads both files from text.
   *
   * @param eventCacheJson contents of {@value #EVENT_CACHE_FILE}
   * @param scoutingPriorsJson contents of {@value #SCOUTING_PRIORS_FILE}
   * @return the loaded bundle
   */
  public static PitDaemonBundle fromJson(String eventCacheJson, String scoutingPriorsJson) {
    requireSchemaV1(MinimalJson.parseObject(eventCacheJson), EVENT_CACHE_FILE);
    TbaEventCache cache = TbaEventCache.fromJson(eventCacheJson);
    Map<String, Object> priors = MinimalJson.parseObject(scoutingPriorsJson);
    requireSchemaV1(priors, SCOUTING_PRIORS_FILE);
    String priorsEvent = MinimalJson.requireString(priors, "eventKey", SCOUTING_PRIORS_FILE);
    if (!priorsEvent.equals(cache.eventKey())) {
      throw new IllegalArgumentException(
          "Files are for different events: " + cache.eventKey() + " and " + priorsEvent);
    }
    return new PitDaemonBundle(
        cache,
        PitTeamPrior.parseTeams(
            MinimalJson.requireObject(priors, "teams", SCOUTING_PRIORS_FILE), "teams"));
  }

  /**
   * Creates a registry with a profile for every scouted team.
   *
   * @param matchDurationSeconds match length of the season in seconds (&gt; 0)
   * @return new registry
   */
  public ScoutingPriorRegistry toRegistry(double matchDurationSeconds) {
    ScoutingPriorRegistry registry = new ScoutingPriorRegistry();
    for (PitTeamPrior prior : teamPriors.values()) {
      registry.registerTeamProfile(prior.toOpponentProfile(matchDurationSeconds));
    }
    return registry;
  }

  /** Accepts any 1.x version, which may add keys but not change the known ones. */
  static void requireSchemaV1(Map<String, Object> root, String context) {
    String version = MinimalJson.requireString(root, "schemaVersion", context);
    if (!version.matches("1(\\.\\d+)*")) {
      throw new IllegalArgumentException(context + " has unsupported schemaVersion " + version);
    }
  }
}
