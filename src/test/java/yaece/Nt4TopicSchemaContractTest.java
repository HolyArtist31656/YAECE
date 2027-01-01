// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Quaternion;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.season.SeasonConfig;

/**
 * Contract for YAECE's NT4 and DataLog topic names and types.
 *
 * <p>Topic names are inline literals in the publisher classes, and unit tests do not load native
 * ntcore or DataLog libraries, so this suite reads the declarations from {@code src/main/java}. Any
 * topic or log entry declared in a form it cannot parse fails the completeness checks.
 */
final class Nt4TopicSchemaContractTest {
  private static final Path MAIN_SOURCES = Path.of("src/main/java");

  private static final List<String> BRIDGES =
      List.of(
          "yaece/bridges/AdvantageScopeTelemetryBridge.java",
          "yaece/bridges/Coprocessor6DoFNtBridge.java",
          "yaece/console/YaeceConsoleNtBridge.java");

  private static final String DATA_LOG_SINK = "yaece/replay/YaeceDataLogSink.java";

  private static final List<String> SEASONS =
      List.of(
          "/yaece/seasons/sample_2027_template.json", "/yaece/seasons/season_2026_rebuilt.json");

  /** Matches string/char literals (group 1, kept) or comments (dropped). */
  private static final Pattern LITERAL_OR_COMMENT =
      Pattern.compile(
          "(\"(?:[^\"\\\\\n]++|\\\\.)*+\"|'(?:[^'\\\\\n]++|\\\\.)*+')|//[^\n]*|/\\*.*?\\*/",
          Pattern.DOTALL);

  private static final Pattern DEFAULT_TABLE =
      Pattern.compile("this\\(\\s*NetworkTableInstance\\.getDefault\\(\\),\\s*\"([^\"]*)\"");
  private static final Pattern ROOT_TABLE =
      Pattern.compile("\\b(\\w+)\\s*=\\s*nt\\.getTable\\(\\s*tablePath\\s*\\)");
  private static final Pattern SUB_TABLE =
      Pattern.compile("\\b(\\w+)\\s*=\\s*(\\w+)\\s*\\.getSubTable\\(\\s*\"([^\"]*)\"\\s*\\)");
  private static final Pattern TOPIC =
      Pattern.compile(
          "\\b(\\w+)\\s*\\.get(\\w+)Topic\\(\\s*(\"[^\"]*\"|\\w+\\.id\\(\\))"
              + "(?:\\s*,\\s*[\\w.]+)?\\s*\\)\\s*\\.(publish|subscribe|getEntry)\\(");
  private static final Pattern LOG_ENTRY =
      Pattern.compile(
          "(?:\\b(Struct)LogEntry\\.create|\\bnew\\s+(\\w+)LogEntry)\\("
              + "\\s*log,\\s*base\\s*\\+\\s*\"([^\"]*)\"");

  private static final Pattern ANY_TOPIC_CALL = Pattern.compile("\\bget\\w*Topic\\s*\\(");
  private static final Pattern ANY_TABLE_CALL = Pattern.compile("\\bget(?:Sub)?Table\\s*\\(");
  private static final Pattern ANY_LOG_ENTRY =
      Pattern.compile("\\b\\w*LogEntry\\.create\\s*\\(|\\bnew\\s+\\w*LogEntry\\s*(?:<[^>]*>)?\\(");

  private static final Map<String, String> SOURCES = new HashMap<>();

  /** One declared topic. {@code key} is the canonical path, {@code id} segments are templated. */
  private record Topic(String key, String type, String role) {
    String line() {
      return key + " " + type + " " + role;
    }
  }

  @BeforeAll
  static void loadSources() throws IOException {
    try (Stream<Path> files = Files.walk(MAIN_SOURCES)) {
      for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
        String name = MAIN_SOURCES.relativize(file).toString().replace('\\', '/');
        SOURCES.put(name, stripComments(read(file)));
      }
    }
  }

  @Test
  void everyTopicAndLogEntryDeclarationIsCovered() {
    int topicCalls = 0;
    int tableCalls = 0;
    int logCalls = 0;
    for (Map.Entry<String, String> source : SOURCES.entrySet()) {
      int topics = count(ANY_TOPIC_CALL, source.getValue());
      int tables = count(ANY_TABLE_CALL, source.getValue());
      int logs = count(ANY_LOG_ENTRY, source.getValue());
      if (!BRIDGES.contains(source.getKey())) {
        assertEquals(0, topics + tables, "NT4 usage outside the contract: " + source.getKey());
      }
      if (!DATA_LOG_SINK.equals(source.getKey())) {
        assertEquals(0, logs, "DataLog entry outside the contract: " + source.getKey());
      }
      topicCalls += topics;
      tableCalls += tables;
      logCalls += logs;
    }

    int parsedTables = 0;
    for (String bridge : BRIDGES) {
      parsedTables += count(ROOT_TABLE, source(bridge)) + count(SUB_TABLE, source(bridge));
    }
    assertEquals(topicCalls, ntTopics(BRIDGES).size(), "unparsed NT4 topic declaration");
    assertEquals(tableCalls, parsedTables, "unparsed NT4 table declaration");
    assertEquals(logCalls, dataLogTopics().size(), "unparsed DataLog entry declaration");
  }

  @Test
  void namespacesAreRelativeInSourceAndCanonicalOnTheWire() {
    for (String bridge : BRIDGES) {
      String table = defaultTable(bridge);
      assertTrue(table.matches("yaece/[a-z]+"), "default table must be yaece/<area>: " + table);
    }
    String prefix = defaultLogPrefix();
    assertEquals("yaece", prefix);
    assertTrue(
        source(DATA_LOG_SINK).contains("? \"" + prefix + "\" : prefix"),
        "blank-prefix fallback must match the default prefix");

    for (String bridge : BRIDGES) {
      Matcher sub = SUB_TABLE.matcher(source(bridge));
      while (sub.find()) {
        assertSegment(sub.group(3));
      }
    }
    for (Topic topic : ntTopics(BRIDGES)) {
      assertTrue(topic.key().startsWith("/yaece/"), topic.key());
      assertFalse(topic.key().contains("//"), topic.key());
      assertFalse(topic.key().endsWith("/"), topic.key());
      for (String segment : topic.key().substring(1).split("/")) {
        if (!"{id}".equals(segment)) {
          assertSegment(segment);
        }
      }
    }
    for (Topic entry : dataLogTopics()) {
      assertTrue(entry.key().startsWith("yaece/"), entry.key());
      assertSegment(entry.key().substring("yaece/".length()));
    }
  }

  @Test
  void topicKeysAreUnique() {
    assertNoDuplicates(ntTopics(BRIDGES).stream().map(Topic::key).toList());
    assertNoDuplicates(dataLogTopics().stream().map(Topic::key).toList());
  }

  @Test
  void seasonIdsExpandToUniqueSingleSegmentKeys() {
    for (String resource : SEASONS) {
      SeasonConfig season = SeasonConfig.fromClasspathResource(resource);
      List<String> objectiveIds = season.scoringObjectives().stream().map(o -> o.id()).toList();
      List<String> pieceIds = season.gamePieces().stream().map(p -> p.id()).toList();

      List<String> keys = new ArrayList<>();
      for (Topic topic : ntTopics(BRIDGES)) {
        if (!topic.key().endsWith("/{id}")) {
          keys.add(topic.key());
          continue;
        }
        List<String> ids =
            topic.key().startsWith("/yaece/console/objectiveCount/") ? objectiveIds : pieceIds;
        for (String id : ids) {
          assertFalse(id.isBlank() || id.contains("/"), resource + " has an unsafe id: " + id);
          keys.add(topic.key().replace("{id}", id));
        }
      }
      assertNoDuplicates(keys);
    }
  }

  @Test
  void nt4SchemaMatchesGoldenManifest() {
    List<String> expected =
        sorted(
            "/yaece/console/defenseStrategy String getEntry",
            "/yaece/console/objectiveCount/{id} Integer getEntry",
            "/yaece/console/observedAllianceScore Double getEntry",
            "/yaece/console/opponentObservedScore Double getEntry",
            "/yaece/console/opponentPieceCount/{id} Integer getEntry",
            "/yaece/console/optimizationObjective String getEntry",
            "/yaece/console/playMode String getEntry",
            "/yaece/console/teammateEstimatedPoints Double getEntry",
            "/yaece/console/telemetry/estimatedOpponentScore Double publish",
            "/yaece/console/telemetry/opponentScoringRatePps Double publish",
            "/yaece/console/telemetry/projectedFinalMargin Double publish",
            "/yaece/console/telemetry/reconciledAllianceScore Double publish",
            "/yaece/perception/cameraBearings DoubleArray subscribe",
            "/yaece/perception/lidarClusters DoubleArray subscribe",
            "/yaece/perception/pieces6dof DoubleArray subscribe",
            "/yaece/perception/protocolVersion Integer publish",
            "/yaece/telemetry/activeDefenseStrategy String publish",
            "/yaece/telemetry/activeIntent String publish",
            "/yaece/telemetry/activeTargetId String publish",
            "/yaece/telemetry/allies StructArray publish",
            "/yaece/telemetry/egoPose Struct publish",
            "/yaece/telemetry/gamePieces StructArray publish",
            "/yaece/telemetry/opponents StructArray publish",
            "/yaece/telemetry/pinBackoffRequired Boolean publish",
            "/yaece/telemetry/reason String publish",
            "/yaece/telemetry/recommendedTarget Struct publish",
            "/yaece/telemetry/utilityScore Double publish");

    assertEquals(expected, manifest(ntTopics(BRIDGES)));
  }

  @Test
  void dataLogSchemaMatchesGoldenManifest() {
    List<String> expected =
        sorted(
            "yaece/activeIntent String append",
            "yaece/activeTargetId String append",
            "yaece/egoPose Struct append",
            "yaece/maxSpeedThrottleFactor Double append",
            "yaece/odometryConfidence Double append",
            "yaece/pinBackoffRequired Boolean append",
            "yaece/recommendedTarget Struct append",
            "yaece/utilityScore Double append");

    assertEquals(expected, manifest(dataLogTopics()));
  }

  @Test
  void manifestDoesNotDependOnDeclarationOrder() {
    List<String> reversed = new ArrayList<>(BRIDGES);
    Collections.reverse(reversed);
    assertEquals(
        String.join("\n", manifest(ntTopics(BRIDGES))),
        String.join("\n", manifest(ntTopics(reversed))));
  }

  @Test
  void structPayloadsArePose3dWithStableSchema() {
    Pattern structArgument =
        Pattern.compile(
            "(?:get(?:Struct|StructArray)Topic|StructLogEntry\\.create)"
                + "\\([^;]*?\\b(\\w+)\\.struct\\b");
    for (String name : List.of(BRIDGES.get(0), DATA_LOG_SINK)) {
      Matcher m = structArgument.matcher(source(name));
      while (m.find()) {
        assertEquals("Pose3d", m.group(1), name);
      }
    }

    assertEquals("Pose3d", Pose3d.struct.getTypeName());
    assertEquals("Translation3d translation;Rotation3d rotation", Pose3d.struct.getSchema());
    assertEquals(56, Pose3d.struct.getSize());
    assertArrayEquals(
        new Object[] {Translation3d.struct, Rotation3d.struct}, Pose3d.struct.getNested());
    assertEquals("double x;double y;double z", Translation3d.struct.getSchema());
    assertEquals("Quaternion q", Rotation3d.struct.getSchema());
    assertEquals("double w;double x;double y;double z", Quaternion.struct.getSchema());
  }

  private static List<Topic> ntTopics(List<String> bridges) {
    List<Topic> topics = new ArrayList<>();
    for (String bridge : bridges) {
      String code = source(bridge);
      Map<String, String> tables = new HashMap<>();
      Matcher root = ROOT_TABLE.matcher(code);
      while (root.find()) {
        // NT4 canonicalizes table paths to a single leading slash.
        tables.put(root.group(1), "/" + defaultTable(bridge));
      }
      Matcher sub = SUB_TABLE.matcher(code);
      while (sub.find()) {
        String parent = tables.get(sub.group(2));
        assertTrue(parent != null, "unknown parent table in " + bridge + ": " + sub.group(2));
        tables.put(sub.group(1), parent + "/" + sub.group(3));
      }
      Matcher topic = TOPIC.matcher(code);
      while (topic.find()) {
        String table = tables.get(topic.group(1));
        assertTrue(table != null, "unknown table in " + bridge + ": " + topic.group(1));
        String argument = topic.group(3);
        String leaf =
            argument.startsWith("\"") ? argument.substring(1, argument.length() - 1) : "{id}";
        topics.add(new Topic(table + "/" + leaf, topic.group(2), topic.group(4)));
      }
    }
    return topics;
  }

  private static List<Topic> dataLogTopics() {
    String prefix = defaultLogPrefix();
    List<Topic> entries = new ArrayList<>();
    Matcher m = LOG_ENTRY.matcher(source(DATA_LOG_SINK));
    while (m.find()) {
      String type = m.group(1) != null ? m.group(1) : m.group(2);
      entries.add(new Topic(prefix + m.group(3), type, "append"));
    }
    return entries;
  }

  private static List<String> manifest(List<Topic> topics) {
    return topics.stream().map(Topic::line).sorted().toList();
  }

  private static List<String> sorted(String... lines) {
    return Stream.of(lines).sorted().toList();
  }

  private static String defaultTable(String bridge) {
    return firstGroup(DEFAULT_TABLE, source(bridge), bridge);
  }

  private static String defaultLogPrefix() {
    return firstGroup(
        Pattern.compile("this\\(\\s*log,\\s*\"([^\"]*)\"\\s*\\)"),
        source(DATA_LOG_SINK),
        DATA_LOG_SINK);
  }

  private static String firstGroup(Pattern pattern, String code, String name) {
    Matcher m = pattern.matcher(code);
    assertTrue(m.find(), "default namespace not found in " + name);
    return m.group(1);
  }

  private static void assertSegment(String segment) {
    assertTrue(segment.matches("[a-z][A-Za-z0-9]*"), "segment must be lowerCamelCase: " + segment);
  }

  private static void assertNoDuplicates(List<String> keys) {
    Set<String> seen = new HashSet<>();
    List<String> duplicates = keys.stream().filter(k -> !seen.add(k)).collect(Collectors.toList());
    assertEquals(List.of(), duplicates, "duplicate topic keys");
  }

  private static int count(Pattern pattern, String code) {
    return (int) pattern.matcher(code).results().count();
  }

  private static String source(String name) {
    String code = SOURCES.get(name);
    assertTrue(code != null, "missing source file: " + name);
    return code;
  }

  private static String stripComments(String code) {
    return LITERAL_OR_COMMENT
        .matcher(code)
        .replaceAll(r -> r.group(1) == null ? " " : Matcher.quoteReplacement(r.group(1)));
  }

  private static String read(Path file) {
    try {
      return Files.readString(file, StandardCharsets.UTF_8);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
