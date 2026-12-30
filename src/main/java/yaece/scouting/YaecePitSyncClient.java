// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import yaece.json.MinimalJson;

/**
 * Pit-side HTTP synchronization client that fetches The Blue Alliance (TBA) match schedules and
 * OPRs plus Statbotics EPA priors using {@code ETag}/{@code If-None-Match} ({@code 304 Not
 * Modified}) caching and stages an offline {@code deploy/yaece/event_cache.json} bundle.
 *
 * <p>Run exclusively in the pits (never on the robot or FMS field VLAN). Zero third-party runtime
 * dependencies: uses standard JDK {@link HttpClient} and {@link MinimalJson}.
 */
public final class YaecePitSyncClient {

  public static final String DEFAULT_TBA_BASE_URL = "https://www.thebluealliance.com/api/v3";
  public static final String DEFAULT_STATBOTICS_BASE_URL = "https://api.statbotics.io/v3";
  public static final String USER_AGENT =
      "YAECE-PitSync/2027 (+https://github.com/HolyArtist31656/YAECE)";

  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(15);

  /** Result summary of a pit-sync run. */
  public record SyncResult(
      Path outputPath, TbaEventCache cache, int http200Count, int http304Count) {}

  private record CachedEndpoint(String etag, String body) {}

  private final HttpClient httpClient;
  private final String tbaBaseUrl;
  private final String statboticsBaseUrl;

  /** Creates a pit-sync client targeting official TBA v3 and Statbotics v3 endpoints. */
  public YaecePitSyncClient() {
    this(DEFAULT_TBA_BASE_URL, DEFAULT_STATBOTICS_BASE_URL);
  }

  /**
   * Creates a pit-sync client targeting custom base URLs (useful for offline localhost testing).
   *
   * @param tbaBaseUrl TBA v3 API base URL without trailing slash
   * @param statboticsBaseUrl Statbotics v3 API base URL without trailing slash
   */
  public YaecePitSyncClient(String tbaBaseUrl, String statboticsBaseUrl) {
    this.tbaBaseUrl = stripTrailingSlash(Objects.requireNonNull(tbaBaseUrl, "tbaBaseUrl"));
    this.statboticsBaseUrl =
        stripTrailingSlash(Objects.requireNonNull(statboticsBaseUrl, "statboticsBaseUrl"));
    this.httpClient = HttpClient.newBuilder().connectTimeout(REQUEST_TIMEOUT).build();
  }

  /**
   * Fetches TBA matches/OPRs and Statbotics team-event priors, writes {@code outputPath}, and
   * validates the bundle by round-tripping through {@link TbaEventCache#fromPath(Path)}.
   *
   * @param eventKey TBA event key (e.g. {@code 2027mndu})
   * @param seasonYear FRC competition year
   * @param tbaAuthKey TBA {@code X-TBA-Auth-Key} value (may be blank if TBA is omitted)
   * @param outputPath target path such as {@code src/main/deploy/yaece/event_cache.json}
   * @return sync summary with parsed {@link TbaEventCache} and HTTP 200/304 counts
   * @throws IOException if network or filesystem I/O fails
   * @throws InterruptedException if HTTP calls are interrupted
   */
  public SyncResult syncEvent(String eventKey, int seasonYear, String tbaAuthKey, Path outputPath)
      throws IOException, InterruptedException {
    Objects.requireNonNull(eventKey, "eventKey must not be null");
    if (eventKey.isBlank()) {
      throw new IllegalArgumentException("eventKey must not be blank");
    }
    Objects.requireNonNull(outputPath, "outputPath must not be null");

    Path sidecarPath = sidecarFor(outputPath);
    Map<String, CachedEndpoint> etagCache = loadSidecar(sidecarPath);
    int[] statusCounts = new int[2];

    String matchesUrl = tbaBaseUrl + "/event/" + eventKey + "/matches/simple";
    String oprsUrl = tbaBaseUrl + "/event/" + eventKey + "/oprs";
    String statboticsUrl = statboticsBaseUrl + "/team_events?event=" + eventKey;

    String matchesBody =
        fetchWithEtag("tba_matches", matchesUrl, tbaAuthKey, etagCache, statusCounts);
    String oprsBody = fetchWithEtag("tba_oprs", oprsUrl, tbaAuthKey, etagCache, statusCounts);
    String statboticsBody =
        fetchWithEtag("statbotics_team_events", statboticsUrl, null, etagCache, statusCounts);

    List<TbaEventCache.MatchScheduleEntry> matches = parseTbaMatches(matchesBody);
    Map<Integer, Double> oprs = parseTbaOprs(oprsBody);
    List<TbaEventCache.StatboticsTeamPrior> priors = parseStatboticsPriors(statboticsBody);

    long generatedEpochSec = Instant.now().getEpochSecond();
    String bundleJson =
        serializeBundle(eventKey, seasonYear, generatedEpochSec, matches, priors, oprs);

    TbaEventCache.fromJson(bundleJson);

    Path parent = outputPath.toAbsolutePath().getParent();
    if (parent != null) {
      Files.createDirectories(parent);
    }
    Files.writeString(outputPath, bundleJson, StandardCharsets.UTF_8);
    saveSidecar(sidecarPath, etagCache);

    TbaEventCache reloaded = TbaEventCache.fromPath(outputPath);
    return new SyncResult(outputPath, reloaded, statusCounts[0], statusCounts[1]);
  }

  /**
   * Checks a {@code gears-scouting-2027} Schema v1 folder and copies it into the robot project,
   * without any network access. {@link PitDaemonBundle#SCOUTING_PRIORS_FILE} is written next to
   * {@code outputPath}. Nothing is written when either file is bad.
   *
   * @param bundleDirectory folder that the pit daemon writes
   * @param outputPath target path such as {@code src/main/deploy/yaece/event_cache.json}
   * @return the bundle read back from the copies
   * @throws IOException if a file cannot be read or written
   */
  public static PitDaemonBundle stagePitBundle(Path bundleDirectory, Path outputPath)
      throws IOException {
    String cacheJson =
        Files.readString(
            bundleDirectory.resolve(PitDaemonBundle.EVENT_CACHE_FILE), StandardCharsets.UTF_8);
    String priorsJson =
        Files.readString(
            bundleDirectory.resolve(PitDaemonBundle.SCOUTING_PRIORS_FILE), StandardCharsets.UTF_8);
    PitDaemonBundle.fromJson(cacheJson, priorsJson);
    Path target = outputPath.toAbsolutePath();
    Path priorsTarget = target.resolveSibling(PitDaemonBundle.SCOUTING_PRIORS_FILE);
    if (priorsTarget.equals(target)) {
      throw new IllegalArgumentException("The output is the schedule file, not " + target);
    }
    Files.createDirectories(target.getParent());
    replaceFile(target, cacheJson);
    replaceFile(priorsTarget, priorsJson);
    return PitDaemonBundle.fromJson(
        Files.readString(target, StandardCharsets.UTF_8),
        Files.readString(priorsTarget, StandardCharsets.UTF_8));
  }

  private static void replaceFile(Path target, String contents) throws IOException {
    Path temp = Files.createTempFile(target.getParent(), ".yaece-", ".tmp");
    try {
      Files.writeString(temp, contents, StandardCharsets.UTF_8);
      Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
    } finally {
      Files.deleteIfExists(temp);
    }
  }

  /**
   * Pit CLI entry point.
   *
   * <p>Arguments: {@code --event <key> --year <year> --out <path> [--tba-key <key>]}, or {@code
   * --pit-bundle-dir <folder> --out <path>} to use files of the pit daemon instead of the network.
   */
  public static void main(String[] args) throws Exception {
    String eventKey = "";
    int seasonYear = 2027;
    Path outputPath = Path.of("src/main/deploy/yaece/event_cache.json");
    String tbaKey = System.getenv("TBA_AUTH_KEY");
    Path bundleDirectory = null;

    for (int i = 0; i < args.length; i++) {
      switch (args[i]) {
        case "--event" -> eventKey = requireArg(args, ++i, "--event");
        case "--year" -> seasonYear = Integer.parseInt(requireArg(args, ++i, "--year"));
        case "--out" -> outputPath = Path.of(requireArg(args, ++i, "--out"));
        case "--tba-key" -> tbaKey = requireArg(args, ++i, "--tba-key");
        case "--pit-bundle-dir" ->
            bundleDirectory = Path.of(requireArg(args, ++i, "--pit-bundle-dir"));
        default -> throw new IllegalArgumentException("Unknown argument: " + args[i]);
      }
    }
    if (bundleDirectory != null) {
      PitDaemonBundle bundle = stagePitBundle(bundleDirectory, outputPath);
      System.out.printf(
          Locale.ROOT,
          "Staged %s -> %s (matches=%d, priors=%d, scouted=%d)%n",
          bundle.eventCache().eventKey(),
          outputPath,
          bundle.eventCache().matches().size(),
          bundle.eventCache().statboticsPriors().size(),
          bundle.teamPriors().size());
      return;
    }
    if (eventKey.isBlank()) {
      throw new IllegalArgumentException(
          "Missing --event <eventKey>. Usage: --event 2027mndu --year 2027"
              + " --out src/main/deploy/yaece/event_cache.json");
    }

    YaecePitSyncClient client = new YaecePitSyncClient();
    SyncResult result = client.syncEvent(eventKey, seasonYear, tbaKey, outputPath);
    System.out.printf(
        Locale.ROOT,
        "Synced %s -> %s (matches=%d, priors=%d, oprs=%d, http200=%d, http304=%d)%n",
        eventKey,
        result.outputPath(),
        result.cache().matches().size(),
        result.cache().statboticsPriors().size(),
        result.cache().oprs().size(),
        result.http200Count(),
        result.http304Count());
  }

  private String fetchWithEtag(
      String cacheKey,
      String url,
      String tbaAuthKey,
      Map<String, CachedEndpoint> etagCache,
      int[] statusCounts)
      throws IOException, InterruptedException {
    HttpRequest.Builder req =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(REQUEST_TIMEOUT)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .GET();

    if (tbaAuthKey != null && !tbaAuthKey.isBlank()) {
      req.header("X-TBA-Auth-Key", tbaAuthKey);
    }

    CachedEndpoint cached = etagCache.get(cacheKey);
    if (cached != null && !cached.etag().isBlank()) {
      req.header("If-None-Match", cached.etag());
    }

    HttpResponse<String> resp =
        httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    int code = resp.statusCode();
    if (code == 304 && cached != null) {
      statusCounts[1]++;
      return cached.body();
    }
    if (code >= 200 && code < 300) {
      statusCounts[0]++;
      String etag = resp.headers().firstValue("ETag").orElse("");
      etagCache.put(cacheKey, new CachedEndpoint(etag, resp.body()));
      return resp.body();
    }
    throw new IOException("HTTP " + code + " fetching " + url);
  }

  private static List<TbaEventCache.MatchScheduleEntry> parseTbaMatches(String rawArrayJson) {
    Map<String, Object> wrapped = MinimalJson.parseObject("{\"items\":" + rawArrayJson + "}");
    List<Object> items = MinimalJson.requireArray(wrapped, "items", "tba_matches");
    List<TbaEventCache.MatchScheduleEntry> out = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      String ctx = "tba_matches[" + i + "]";
      Map<String, Object> m = MinimalJson.asObject(items.get(i), ctx);
      TbaEventCache.parseTbaMatch(m, ctx).ifPresent(out::add);
    }
    return out;
  }

  private static Map<Integer, Double> parseTbaOprs(String rawObjJson) {
    Map<String, Object> root = MinimalJson.parseObject(rawObjJson);
    Map<String, Object> oprsObj = MinimalJson.optionalObject(root, "oprs", "tba_oprs");
    Map<Integer, Double> out = new LinkedHashMap<>();
    if (oprsObj == null) {
      return out;
    }
    for (Map.Entry<String, Object> entry : oprsObj.entrySet()) {
      int team = parseTeamNumber(entry.getKey());
      double opr = MinimalJson.asFiniteDouble(entry.getValue(), "oprs." + entry.getKey());
      out.put(team, opr);
    }
    return out;
  }

  private static List<TbaEventCache.StatboticsTeamPrior> parseStatboticsPriors(
      String rawArrayJson) {
    Map<String, Object> wrapped = MinimalJson.parseObject("{\"items\":" + rawArrayJson + "}");
    List<Object> items = MinimalJson.requireArray(wrapped, "items", "statbotics_team_events");
    List<TbaEventCache.StatboticsTeamPrior> out = new ArrayList<>();
    for (int i = 0; i < items.size(); i++) {
      String ctx = "statbotics[" + i + "]";
      Map<String, Object> entry = MinimalJson.asObject(items.get(i), ctx);
      int team = MinimalJson.requireInt(entry, "team", ctx);
      Map<String, Object> epa = MinimalJson.optionalObject(entry, "epa", ctx);
      if (epa == null) {
        continue;
      }
      Map<String, Object> breakdown = MinimalJson.optionalObject(epa, "breakdown", ctx + ".epa");
      double total =
          breakdown != null
              ? MinimalJson.optionalDouble(breakdown, "total_points", 0.0, ctx)
              : MinimalJson.optionalDouble(epa, "total_points", 0.0, ctx);
      double autoPts =
          breakdown != null ? MinimalJson.optionalDouble(breakdown, "auto_points", 0.0, ctx) : 0.0;
      double teleopPts =
          breakdown != null
              ? MinimalJson.optionalDouble(breakdown, "teleop_points", total, ctx)
              : total;
      double endgamePts =
          breakdown != null
              ? MinimalJson.optionalDouble(breakdown, "endgame_points", 0.0, ctx)
              : 0.0;
      double normEpa = MinimalJson.optionalDouble(epa, "norm", 1500.0, ctx);
      double climbRate =
          Math.clamp(MinimalJson.optionalDouble(entry, "climb_success_rate", 0.5, ctx), 0.0, 1.0);
      out.add(
          new TbaEventCache.StatboticsTeamPrior(
              team, total, autoPts, teleopPts, endgamePts, normEpa, climbRate));
    }
    return out;
  }

  private static String serializeBundle(
      String eventKey,
      int seasonYear,
      long generatedEpochSec,
      List<TbaEventCache.MatchScheduleEntry> matches,
      List<TbaEventCache.StatboticsTeamPrior> priors,
      Map<Integer, Double> oprs) {
    StringBuilder sb = new StringBuilder(2048);
    sb.append("{\n");
    sb.append("  \"eventKey\": \"").append(escapeJson(eventKey)).append("\",\n");
    sb.append("  \"seasonYear\": ").append(seasonYear).append(",\n");
    sb.append("  \"generatedEpochSec\": ").append(generatedEpochSec).append(",\n");

    sb.append("  \"matches\": [\n");
    for (int i = 0; i < matches.size(); i++) {
      TbaEventCache.MatchScheduleEntry m = matches.get(i);
      sb.append("    {\"matchNumber\": ")
          .append(m.matchNumber())
          .append(", \"redTeams\": ")
          .append(m.redTeams())
          .append(", \"blueTeams\": ")
          .append(m.blueTeams())
          .append("}");
      sb.append(i + 1 < matches.size() ? ",\n" : "\n");
    }
    sb.append("  ],\n");

    sb.append("  \"statboticsPriors\": [\n");
    for (int i = 0; i < priors.size(); i++) {
      TbaEventCache.StatboticsTeamPrior p = priors.get(i);
      sb.append(
          String.format(
              Locale.ROOT,
              "    {\"teamNumber\": %d, \"epaTotal\": %.4f, \"epaAuto\": %.4f,"
                  + " \"epaTeleop\": %.4f, \"epaEndgame\": %.4f, \"normEpa\": %.2f,"
                  + " \"climbSuccessRate\": %.4f}",
              p.teamNumber(),
              p.epaTotal(),
              p.epaAuto(),
              p.epaTeleop(),
              p.epaEndgame(),
              p.normEpa(),
              p.climbSuccessRate()));
      sb.append(i + 1 < priors.size() ? ",\n" : "\n");
    }
    sb.append("  ],\n");

    sb.append("  \"oprs\": {\n");
    int idx = 0;
    for (Map.Entry<Integer, Double> entry : oprs.entrySet()) {
      sb.append(String.format(Locale.ROOT, "    \"%d\": %.4f", entry.getKey(), entry.getValue()));
      sb.append(++idx < oprs.size() ? ",\n" : "\n");
    }
    sb.append("  }\n");
    sb.append("}\n");
    return sb.toString();
  }

  private static Path sidecarFor(Path outputPath) {
    return outputPath.resolveSibling(outputPath.getFileName().toString() + ".etags.json");
  }

  private static Map<String, CachedEndpoint> loadSidecar(Path sidecarPath) throws IOException {
    Map<String, CachedEndpoint> result = new LinkedHashMap<>();
    if (!Files.isRegularFile(sidecarPath)) {
      return result;
    }
    Map<String, Object> root =
        MinimalJson.parseObject(Files.readString(sidecarPath, StandardCharsets.UTF_8));
    for (Map.Entry<String, Object> entry : root.entrySet()) {
      Map<String, Object> node = MinimalJson.asObject(entry.getValue(), entry.getKey());
      String etag = MinimalJson.requireString(node, "etag", entry.getKey());
      String body = MinimalJson.requireString(node, "body", entry.getKey());
      result.put(entry.getKey(), new CachedEndpoint(etag, body));
    }
    return result;
  }

  private static void saveSidecar(Path sidecarPath, Map<String, CachedEndpoint> cache)
      throws IOException {
    StringBuilder sb = new StringBuilder(1024);
    sb.append("{\n");
    int idx = 0;
    for (Map.Entry<String, CachedEndpoint> entry : cache.entrySet()) {
      sb.append("  \"")
          .append(escapeJson(entry.getKey()))
          .append("\": {\"etag\": \"")
          .append(escapeJson(entry.getValue().etag()))
          .append("\", \"body\": \"")
          .append(escapeJson(entry.getValue().body()))
          .append("\"}");
      sb.append(++idx < cache.size() ? ",\n" : "\n");
    }
    sb.append("}\n");
    Files.writeString(sidecarPath, sb.toString(), StandardCharsets.UTF_8);
  }

  private static int parseTeamNumber(String raw) {
    String trimmed = raw.trim();
    if (trimmed.startsWith("frc") || trimmed.startsWith("FRC")) {
      trimmed = trimmed.substring(3);
    }
    return Integer.parseInt(trimmed);
  }

  private static String stripTrailingSlash(String url) {
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  private static String requireArg(String[] args, int idx, String flag) {
    if (idx >= args.length) {
      throw new IllegalArgumentException("Missing value for " + flag);
    }
    return args[idx];
  }

  private static String escapeJson(String s) {
    StringBuilder out = new StringBuilder(s.length() + 8);
    for (int i = 0; i < s.length(); i++) {
      char c = s.charAt(i);
      switch (c) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        default -> out.append(c);
      }
    }
    return out.toString();
  }
}
