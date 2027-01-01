// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.networktables.BooleanEntry;
import org.wpilib.networktables.BooleanTopic;
import org.wpilib.networktables.DoubleEntry;
import org.wpilib.networktables.DoublePublisher;
import org.wpilib.networktables.DoubleTopic;
import org.wpilib.networktables.IntegerEntry;
import org.wpilib.networktables.IntegerTopic;
import org.wpilib.networktables.StringEntry;
import org.wpilib.networktables.StringTopic;
import org.wpilib.networktables.TimestampedBoolean;
import org.wpilib.networktables.TimestampedDouble;
import org.wpilib.networktables.TimestampedInteger;
import org.wpilib.networktables.TimestampedString;
import yaece.ledger.MatchScoreLedger;
import yaece.perception.RobotAffiliation;
import yaece.perception.RobotObservation;
import yaece.scouting.MatchRoster;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.scouting.TbaEventCache;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.tactics.EncounterIntent;
import yaece.tactics.RobotInventoryState;
import yaece.tactics.RobotKinematicsSpec;
import yaece.tactics.TacticalRecommendation;
import yaece.tactics.YaeceEngine;
import yaece.world.DisabledRobotDetector;
import yaece.world.TrackedRobot;
import yaece.world.TrackedRobotHealthStatus;

@DisplayName("YaeceConsoleNtBridge yaece/console/dns/* toggles")
class YaeceConsoleNtBridgeDnsTest {

  private static SeasonConfig loadSeason() {
    return SeasonConfig.fromClasspathResource("/yaece/seasons/season_2026_rebuilt.json");
  }

  @Test
  @DisplayName(
      "publishes all 6 yaece/console/dns/* topics defaulting false and syncs dashboard toggles")
  void publishesAndSubscribesPerSlotDnsToggles() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");
    ScoutingPriorRegistry registry = new ScoutingPriorRegistry();
    DisabledRobotDetector detector = new DisabledRobotDetector();
    List<String> events = new ArrayList<>();

    try (YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, ledger)) {
      // Verify all 6 alliance slots are published under yaece/console/dns/* with default false
      for (AllianceSlot slot : AllianceSlot.values()) {
        String topic = "yaece/console/dns/" + slot.ntKey();
        assertTrue(nt.hasBooleanTopic(topic), "Expected NT4 topic " + topic);
        assertFalse(nt.getBoolean(topic), "Default DNS toggle must be false (ACTIVE) for " + topic);
      }

      // Bind match roster where ally 254 (BLUE_2) is pre-match DNS
      MatchRoster roster =
          MatchRoster.of(2181, List.of(254, 1678), List.of(6328, 2910, 3847), Map.of(254, false));
      bridge
          .bindMatchRoster(AllianceSide.BLUE, roster, registry)
          .bindDisabledRobotDetector(detector)
          .setDnsChangeListener((slot, dns) -> events.add(slot.ntKey() + "=" + dns));

      // Seeding from MatchRoster immediately publishes blue2=true to NT4 and updates detector
      assertTrue(nt.getBoolean("yaece/console/dns/blue2"));
      assertFalse(nt.getBoolean("yaece/console/dns/red1"));
      assertTrue(bridge.isSlotDns(AllianceSlot.BLUE_2));
      assertFalse(bridge.isSlotParticipating(AllianceSlot.BLUE_2));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("blue2"));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("254"));
      assertEquals(2, bridge.getControlState().activeRobotCount(AllianceSide.BLUE));
      assertEquals(3, bridge.getControlState().activeRobotCount(AllianceSide.RED));

      // Simulate drive team toggling yaece/console/dns/red1 = true (team 6328 DNS) on dashboard
      nt.setBoolean("yaece/console/dns/red1", true);
      ConsoleControlState polled = bridge.poll(5.0);

      assertTrue(polled.isSlotDns(AllianceSlot.RED_1));
      assertFalse(polled.isSlotParticipating(AllianceSlot.RED_1));
      assertEquals(Set.of(AllianceSlot.BLUE_2, AllianceSlot.RED_1), polled.dnsSlots());
      assertEquals(2, polled.activeRobotCount(AllianceSide.RED));
      assertFalse(registry.isTeamParticipating(6328));
      assertFalse(registry.getMatchRoster().orElseThrow().isParticipating(6328));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("red1"));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("6328"));
      assertEquals(List.of("red1=true"), events);

      // Polling again with no changes does not re-fire listener
      bridge.poll(5.02);
      assertEquals(List.of("red1=true"), events);

      // Simulate drive team untoggling yaece/console/dns/red1 = false (team 6328 back ACTIVE)
      nt.setBoolean("yaece/console/dns/red1", false);
      ConsoleControlState recovered = bridge.poll(6.0);
      assertFalse(recovered.isSlotDns(AllianceSlot.RED_1));
      assertTrue(recovered.isSlotParticipating(AllianceSlot.RED_1));
      assertTrue(registry.isTeamParticipating(6328));
      assertTrue(registry.getMatchRoster().orElseThrow().isParticipating(6328));
      assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.statusOf("red1"));
      assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.statusOf("6328"));
      assertEquals(List.of("red1=true", "red1=false"), events);

      // Programmatic toggle updates NT4 entry and strategy state immediately
      bridge.setSlotParticipating(AllianceSlot.RED_3, false);
      assertTrue(nt.getBoolean("yaece/console/dns/red3"));
      assertFalse(registry.isTeamParticipating(3847));
      assertEquals(List.of("red1=true", "red1=false", "red3=true"), events);
    }

    assertEquals(6, nt.closedBooleanTopicCount(), "All 6 dns/* entries must close on close()");
  }

  @Test
  @DisplayName(
      "repeated init/close cycles leak zero NT4 handles, expose exact 6 dns/* keys, and fail closed"
          + " after close")
  void repeatedInitCloseHasZeroHandleLeaksAndExactSlotKeys() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");
    int expectedPerBridge =
        10
            + AllianceSlot.values().length
            + season.scoringObjectives().size()
            + season.gamePieces().size();

    Set<String> expectedDnsTopics =
        Set.of(
            "yaece/console/dns/red1",
            "yaece/console/dns/red2",
            "yaece/console/dns/red3",
            "yaece/console/dns/blue1",
            "yaece/console/dns/blue2",
            "yaece/console/dns/blue3");

    for (int cycle = 0; cycle < 5; cycle++) {
      YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, ledger);
      assertFalse(bridge.isClosed());
      assertEquals(expectedDnsTopics, nt.booleanTopicPaths());
      assertEquals(
          expectedPerBridge,
          nt.openHandleCount(),
          "Open handle count must match exact single bridge count on cycle " + cycle);

      nt.setBoolean("yaece/console/dns/blue3", true);
      ConsoleControlState polled = bridge.poll(1.0 + cycle);
      assertTrue(polled.isSlotDns(AllianceSlot.BLUE_3));

      int closedBefore = nt.totalClosedHandles();
      bridge.close();
      assertTrue(bridge.isClosed());
      assertEquals(0, nt.openHandleCount(), "All NT4 handles must be closed on cycle " + cycle);
      assertEquals(expectedPerBridge, nt.totalClosedHandles() - closedBefore);

      // Idempotent second close must not double-close handles
      bridge.close();
      assertEquals(expectedPerBridge, nt.totalClosedHandles() - closedBefore);

      // Post-close NT4 operations fail closed, while read-only state queries remain safe
      double closedPollSec = 2.0 + cycle;
      assertThrows(IllegalStateException.class, () -> bridge.poll(closedPollSec));
      assertThrows(IllegalStateException.class, () -> bridge.setSlotDns(AllianceSlot.RED_1, true));
      assertTrue(bridge.getControlState().isSlotDns(AllianceSlot.BLUE_3));
    }
  }

  @Test
  @DisplayName("partial constructor failure rolls back and closes all already-created NT4 handles")
  void partialInitFailureRollsBackAlreadyCreatedHandles() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");
    nt.failOnCreate("yaece/console/dns/blue1");

    assertThrows(IllegalStateException.class, () -> new YaeceConsoleNtBridge(nt, season, ledger));
    assertEquals(0, nt.openHandleCount(), "No handles may leak when constructor fails partway");
    assertTrue(nt.totalClosedHandles() > 0, "Previously created handles must have been closed");
  }

  @Test
  @DisplayName("exception during close still closes every remaining NT4 handle without leaks")
  void closeFailureStillClosesAllRemainingHandles() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");
    nt.failOnClose("yaece/console/dns/red2");

    YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, ledger);
    assertThrows(IllegalStateException.class, bridge::close);
    assertTrue(bridge.isClosed());
    assertEquals(0, nt.openHandleCount(), "Remaining handles must close even if one handle throws");
  }

  @Test
  @DisplayName("steady-state poll reuses ConsoleControlState and handles Turkish locale safely")
  void steadyStatePollReusesControlStateAndIsLocaleSafe() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");

    Locale previousLocale = Locale.getDefault();
    try (YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, ledger)) {
      ConsoleControlState baseline = bridge.poll(10.0);
      for (int i = 1; i <= 2_000; i++) {
        ConsoleControlState polled = bridge.poll(10.0 + i * 0.02);
        assertSame(
            baseline,
            polled,
            "Steady-state poll must reuse immutable ConsoleControlState without reallocating");
      }

      Locale.setDefault(Locale.forLanguageTag("tr-TR"));
      assertEquals(
          PlayMode.DEFENSE,
          ConsoleControlState.parseOrDefault(PlayMode.class, "defense", PlayMode.OFFENSE));
      assertEquals(
          yaece.ledger.OptimizationObjective.RANKING_POINTS,
          ConsoleControlState.parseOrDefault(
              yaece.ledger.OptimizationObjective.class,
              "ranking_points",
              yaece.ledger.OptimizationObjective.MATCH_POINTS));
    } finally {
      Locale.setDefault(previousLocale);
    }
  }

  @Test
  @DisplayName("non-finite doubles and int-overflow longs from NT4 are ignored without crashing")
  void nonFiniteAndOverflowNtNumericInputsAreIgnoredSafely() {
    SeasonConfig season = loadSeason();
    MatchScoreLedger ledger = new MatchScoreLedger(season);
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");

    try (YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, ledger)) {
      nt.setDouble("yaece/console/observedAllianceScore", Double.POSITIVE_INFINITY);
      nt.setDouble("yaece/console/teammateEstimatedPoints", Double.NaN);
      nt.setDouble("yaece/console/opponentObservedScore", Double.NEGATIVE_INFINITY);
      String objPath = "yaece/console/objectiveCount/" + season.scoringObjectives().get(0).id();
      String piecePath = "yaece/console/opponentPieceCount/" + season.gamePieces().get(0).id();
      nt.setInteger(objPath, (long) Integer.MAX_VALUE + 5L);
      nt.setInteger(piecePath, (long) Integer.MAX_VALUE + 10L);

      bridge.poll(15.0);
      assertEquals(0.0, ledger.getEstimatedAllianceScore(), 1e-9);
      assertEquals(0.0, ledger.getEstimatedOpponentScore(), 1e-9);

      nt.setDouble("yaece/console/observedAllianceScore", 42.0);
      bridge.poll(16.0);
      assertEquals(42.0, ledger.getEstimatedAllianceScore(), 1e-9);
    }
  }

  @Test
  @DisplayName(
      "rebinding match schedule clears stale detector overrides, rejects duplicate teams, and syncs"
          + " YaeceEngine.setTeamParticipating")
  void rebindingMatchesClearsStaleOverridesAndSyncsEngineTeamParticipation() {
    SeasonConfig season = loadSeason();
    ScoutingPriorRegistry priors = new ScoutingPriorRegistry();
    priors.setTeamParticipating(254, false);
    priors.setTeamParticipating(9999, false);
    DisabledRobotDetector detector = new DisabledRobotDetector();

    YaeceEngine engine =
        YaeceEngine.builder(season)
            .withAlliance(AllianceSide.BLUE)
            .withScoutingPriors(priors)
            .build();
    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");

    try (YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, engine.getLedger())) {
      bridge.bindDisabledRobotDetector(detector);
      engine.attachConsoleBridge(bridge);
      engine.bindMatchScheduleToConsole(
          new TbaEventCache.MatchScheduleEntry(
              1, List.of(254, 1678, 9999), List.of(2181, 2846, 4607)));

      assertTrue(nt.getBoolean("yaece/console/dns/red1"));
      assertTrue(nt.getBoolean("yaece/console/dns/red3"));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("254"));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("9999"));

      // Rebind to a 2-robot red schedule with no registry -> stale team overrides and DNS reset
      bridge.bindMatchSchedule(
          new TbaEventCache.MatchScheduleEntry(2, List.of(6328, 1678), List.of(2181, 2846, 4607)),
          null);
      assertFalse(nt.getBoolean("yaece/console/dns/red1"));
      assertFalse(nt.getBoolean("yaece/console/dns/red3"));
      assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.statusOf("254"));
      assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.statusOf("9999"));

      // Duplicate team bound to two slots must fail closed
      assertThrows(
          IllegalArgumentException.class,
          () -> bridge.bindSlotTeams(Map.of(AllianceSlot.RED_1, 6328, AllianceSlot.BLUE_1, 6328)));

      // Engine-level setTeamParticipating must stay synchronized with NT4 console dns/*
      bridge.bindScoutingRegistry(priors);
      engine.setTeamParticipating(6328, false);
      assertTrue(nt.getBoolean("yaece/console/dns/red1"));
      assertTrue(engine.isSlotDns(AllianceSlot.RED_1));
      assertFalse(engine.isTeamParticipating(6328));
      assertEquals(TrackedRobotHealthStatus.DISABLED_MANUAL, detector.statusOf("6328"));
    }

    // Attaching an already-closed bridge must fail closed
    YaeceConsoleNtBridge closedBridge = new YaeceConsoleNtBridge(nt, season, engine.getLedger());
    closedBridge.close();
    assertThrows(IllegalStateException.class, () -> engine.attachConsoleBridge(closedBridge));
  }

  @Test
  @DisplayName(
      "NT4 DNS toggle live-redirects DefenseInterceptor in YaeceEngine away from DNS opponent")
  void liveNt4DnsToggleUpdatesYaeceEngineDefenseTargeting() {
    SeasonConfig season = loadSeason();
    ScoutingPriorRegistry priors = new ScoutingPriorRegistry();
    priors.registerTeamProfile(
        new OpponentProfile(254, RobotRolePrior.PRIMARY_SCORER, 45.0, 1.3, 5.2, 1.2, List.of()));
    priors.registerTeamProfile(
        new OpponentProfile(1678, RobotRolePrior.SECONDARY_SCORER, 20.0, 1.0, 4.5, 1.0, List.of()));

    YaeceEngine engine =
        YaeceEngine.builder(season)
            .withAlliance(AllianceSide.BLUE)
            .withKinematics(RobotKinematicsSpec.FRC_SWERVE_DEFAULT)
            .withScoutingPriors(priors)
            .build();

    InMemoryConsoleBackend nt = new InMemoryConsoleBackend("yaece/console");
    try (YaeceConsoleNtBridge bridge = new YaeceConsoleNtBridge(nt, season, engine.getLedger())) {
      engine.attachConsoleBridge(bridge);
      engine.bindMatchScheduleToConsole(
          new TbaEventCache.MatchScheduleEntry(
              1, List.of(254, 1678, 9999), List.of(2181, 2846, 4607)));
      engine.setPlayMode(PlayMode.DEFENSE);
      engine.setDefenseStrategyMode(DefenseStrategyMode.HIGHEST_THREAT);

      Pose3d ego = new Pose3d(0.27, 0.035, 0.0, new Rotation3d());
      Pose3d oppA = new Pose3d(-2.23, 1.035, 0.0, new Rotation3d());
      Pose3d oppB = new Pose3d(-2.23, -0.965, 0.0, new Rotation3d());

      engine.updateEgoPose(ego, 1.00);
      engine.feedRobots(
          List.of(
              RobotObservation.fieldRobot(oppA, RobotAffiliation.OPPONENT, 0.95, 1.00),
              RobotObservation.fieldRobot(oppB, RobotAffiliation.OPPONENT, 0.95, 1.00)));
      engine.updateAndEvaluate(1.00, RobotInventoryState.empty(), MatchPeriod.TELEOP, 120.0);

      List<TrackedRobot> tracked = engine.getWorldSnapshot().opponents();
      assertEquals(2, tracked.size());
      int track254 = tracked.get(0).trackId();
      int track1678 = tracked.get(1).trackId();
      assertTrue(engine.bindOpponentTrackToTeam(track254, 254));
      assertTrue(engine.bindOpponentTrackToTeam(track1678, 1678));

      // Both active -> engine defends higher-threat Team 254 (RED_1)
      engine.updateEgoPose(ego, 1.02);
      engine.feedRobots(
          List.of(
              RobotObservation.fieldRobot(oppA, RobotAffiliation.OPPONENT, 0.95, 1.02),
              RobotObservation.fieldRobot(oppB, RobotAffiliation.OPPONENT, 0.95, 1.02)));
      TacticalRecommendation recActive =
          engine.updateAndEvaluate(1.02, RobotInventoryState.empty(), MatchPeriod.TELEOP, 119.98);
      assertEquals(EncounterIntent.DEFEND_INTERCEPT, recActive.intent());
      assertEquals("opponent:" + track254, recActive.targetId());

      // Drive team toggles yaece/console/dns/red1 = true -> Team 254 is DNS; switches to Team 1678
      nt.setBoolean("yaece/console/dns/red1", true);
      engine.updateEgoPose(ego, 1.04);
      engine.feedRobots(
          List.of(
              RobotObservation.fieldRobot(oppA, RobotAffiliation.OPPONENT, 0.95, 1.04),
              RobotObservation.fieldRobot(oppB, RobotAffiliation.OPPONENT, 0.95, 1.04)));
      TacticalRecommendation recAfterDns =
          engine.updateAndEvaluate(1.04, RobotInventoryState.empty(), MatchPeriod.TELEOP, 119.96);
      assertTrue(engine.isSlotDns(AllianceSlot.RED_1));
      assertFalse(engine.isTeamParticipating(254));
      assertEquals(EncounterIntent.DEFEND_INTERCEPT, recAfterDns.intent());
      assertEquals("opponent:" + track1678, recAfterDns.targetId());

      // Drive team untoggles yaece/console/dns/red1 = false -> Team 254 back ACTIVE
      nt.setBoolean("yaece/console/dns/red1", false);
      engine.updateEgoPose(ego, 1.06);
      engine.feedRobots(
          List.of(
              RobotObservation.fieldRobot(oppA, RobotAffiliation.OPPONENT, 0.95, 1.06),
              RobotObservation.fieldRobot(oppB, RobotAffiliation.OPPONENT, 0.95, 1.06)));
      TacticalRecommendation recRestored =
          engine.updateAndEvaluate(1.06, RobotInventoryState.empty(), MatchPeriod.TELEOP, 119.94);
      assertTrue(engine.isSlotParticipating(AllianceSlot.RED_1));
      assertTrue(engine.isTeamParticipating(254));
      assertEquals(EncounterIntent.DEFEND_INTERCEPT, recRestored.intent());
      assertEquals("opponent:" + track254, recRestored.targetId());
    }
  }

  // -------------------------------------------------------------------------
  // Pure-Java In-Memory NT4 Topic Backend (zero native JNI, zero mock libs)
  // -------------------------------------------------------------------------

  private static final class InMemoryConsoleBackend implements ConsoleTopicBackend {
    private final String rootPath;
    private final Map<String, FakeBooleanEntry> booleans = new LinkedHashMap<>();
    private final Map<String, FakeDoubleEntry> doubles = new LinkedHashMap<>();
    private final Map<String, FakeIntegerEntry> integers = new LinkedHashMap<>();
    private final AtomicInteger closedBooleans = new AtomicInteger();
    private final AtomicInteger openHandles = new AtomicInteger();
    private final AtomicInteger totalClosed = new AtomicInteger();
    private String failCreatePath;
    private String failClosePath;

    InMemoryConsoleBackend(String rootPath) {
      this.rootPath = rootPath;
    }

    private String fullPath(String subTable, String key) {
      return (subTable == null || subTable.isEmpty())
          ? rootPath + "/" + key
          : rootPath + "/" + subTable + "/" + key;
    }

    void failOnCreate(String fullPath) {
      this.failCreatePath = fullPath;
    }

    void failOnClose(String fullPath) {
      this.failClosePath = fullPath;
    }

    Set<String> booleanTopicPaths() {
      return Set.copyOf(booleans.keySet());
    }

    boolean hasBooleanTopic(String fullPath) {
      return booleans.containsKey(fullPath);
    }

    boolean getBoolean(String fullPath) {
      return booleans.get(fullPath).get();
    }

    void setBoolean(String fullPath, boolean value) {
      booleans.get(fullPath).set(value);
    }

    void setDouble(String fullPath, double value) {
      doubles.get(fullPath).set(value);
    }

    void setInteger(String fullPath, long value) {
      integers.get(fullPath).set(value);
    }

    int closedBooleanTopicCount() {
      return closedBooleans.get();
    }

    int openHandleCount() {
      return openHandles.get();
    }

    int totalClosedHandles() {
      return totalClosed.get();
    }

    private void checkCreate(String path) {
      if (path.equals(failCreatePath)) {
        throw new IllegalStateException("Injected create failure for " + path);
      }
    }

    @Override
    public StringEntry stringEntry(String subTable, String key, String defaultValue) {
      String path = fullPath(subTable, key);
      checkCreate(path);
      openHandles.incrementAndGet();
      return new FakeStringEntry(
          defaultValue, openHandles, totalClosed, path.equals(failClosePath));
    }

    @Override
    public DoubleEntry doubleEntry(String subTable, String key, double defaultValue) {
      String path = fullPath(subTable, key);
      checkCreate(path);
      openHandles.incrementAndGet();
      FakeDoubleEntry entry =
          new FakeDoubleEntry(defaultValue, openHandles, totalClosed, path.equals(failClosePath));
      doubles.put(path, entry);
      return entry;
    }

    @Override
    public IntegerEntry integerEntry(String subTable, String key, long defaultValue) {
      String path = fullPath(subTable, key);
      checkCreate(path);
      openHandles.incrementAndGet();
      FakeIntegerEntry entry =
          new FakeIntegerEntry(defaultValue, openHandles, totalClosed, path.equals(failClosePath));
      integers.put(path, entry);
      return entry;
    }

    @Override
    public BooleanEntry booleanEntry(String subTable, String key, boolean defaultValue) {
      String path = fullPath(subTable, key);
      checkCreate(path);
      openHandles.incrementAndGet();
      FakeBooleanEntry entry =
          new FakeBooleanEntry(
              defaultValue, closedBooleans, openHandles, totalClosed, path.equals(failClosePath));
      booleans.put(path, entry);
      return entry;
    }

    @Override
    public DoublePublisher doublePublisher(String subTable, String key) {
      String path = fullPath(subTable, key);
      checkCreate(path);
      openHandles.incrementAndGet();
      return new FakeDoubleEntry(0.0, openHandles, totalClosed, path.equals(failClosePath));
    }
  }

  private static final class FakeBooleanEntry implements BooleanEntry {
    private boolean value;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger closeCounter;
    private final AtomicInteger openHandles;
    private final AtomicInteger totalClosed;
    private final boolean failOnClose;

    FakeBooleanEntry(
        boolean initial,
        AtomicInteger closeCounter,
        AtomicInteger openHandles,
        AtomicInteger totalClosed,
        boolean failOnClose) {
      this.value = initial;
      this.closeCounter = closeCounter;
      this.openHandles = openHandles;
      this.totalClosed = totalClosed;
      this.failOnClose = failOnClose;
    }

    @Override
    public boolean get() {
      return value;
    }

    @Override
    public boolean get(boolean defaultValue) {
      return value;
    }

    @Override
    public void set(boolean value, long time) {
      this.value = value;
    }

    @Override
    public void setDefault(boolean value) {
      this.value = value;
    }

    @Override
    public TimestampedBoolean getAtomic() {
      return new TimestampedBoolean(0L, 0L, value);
    }

    @Override
    public TimestampedBoolean getAtomic(boolean defaultValue) {
      return new TimestampedBoolean(0L, 0L, value);
    }

    @Override
    public TimestampedBoolean[] readQueue() {
      return new TimestampedBoolean[0];
    }

    @Override
    public boolean[] readQueueValues() {
      return new boolean[0];
    }

    @Override
    public BooleanTopic getTopic() {
      return null;
    }

    @Override
    public boolean exists() {
      return true;
    }

    @Override
    public long getLastChange() {
      return 0L;
    }

    @Override
    public boolean isValid() {
      return !closed.get();
    }

    @Override
    public int getHandle() {
      return 0;
    }

    @Override
    public void unpublish() {}

    @Override
    public void close() {
      if (closed.compareAndSet(false, true)) {
        closeCounter.incrementAndGet();
        openHandles.decrementAndGet();
        totalClosed.incrementAndGet();
        if (failOnClose) {
          throw new IllegalStateException("Injected close failure");
        }
      }
    }
  }

  private static final class FakeStringEntry implements StringEntry {
    private String value;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger openHandles;
    private final AtomicInteger totalClosed;
    private final boolean failOnClose;

    FakeStringEntry(
        String initial, AtomicInteger openHandles, AtomicInteger totalClosed, boolean failOnClose) {
      this.value = initial;
      this.openHandles = openHandles;
      this.totalClosed = totalClosed;
      this.failOnClose = failOnClose;
    }

    @Override
    public String get() {
      return value;
    }

    @Override
    public String get(String defaultValue) {
      return value != null ? value : defaultValue;
    }

    @Override
    public void set(String value, long time) {
      this.value = value;
    }

    @Override
    public void setDefault(String value) {
      this.value = value;
    }

    @Override
    public TimestampedString getAtomic() {
      return new TimestampedString(0L, 0L, value);
    }

    @Override
    public TimestampedString getAtomic(String defaultValue) {
      return new TimestampedString(0L, 0L, value);
    }

    @Override
    public TimestampedString[] readQueue() {
      return new TimestampedString[0];
    }

    @Override
    public String[] readQueueValues() {
      return new String[0];
    }

    @Override
    public StringTopic getTopic() {
      return null;
    }

    @Override
    public boolean exists() {
      return true;
    }

    @Override
    public long getLastChange() {
      return 0L;
    }

    @Override
    public boolean isValid() {
      return !closed.get();
    }

    @Override
    public int getHandle() {
      return 0;
    }

    @Override
    public void unpublish() {}

    @Override
    public void close() {
      if (closed.compareAndSet(false, true)) {
        openHandles.decrementAndGet();
        totalClosed.incrementAndGet();
        if (failOnClose) {
          throw new IllegalStateException("Injected close failure");
        }
      }
    }
  }

  private static final class FakeDoubleEntry implements DoubleEntry {
    private double value;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger openHandles;
    private final AtomicInteger totalClosed;
    private final boolean failOnClose;

    FakeDoubleEntry(
        double initial, AtomicInteger openHandles, AtomicInteger totalClosed, boolean failOnClose) {
      this.value = initial;
      this.openHandles = openHandles;
      this.totalClosed = totalClosed;
      this.failOnClose = failOnClose;
    }

    @Override
    public double get() {
      return value;
    }

    @Override
    public double get(double defaultValue) {
      return value;
    }

    @Override
    public void set(double value, long time) {
      this.value = value;
    }

    @Override
    public void setDefault(double value) {
      this.value = value;
    }

    @Override
    public TimestampedDouble getAtomic() {
      return new TimestampedDouble(0L, 0L, value);
    }

    @Override
    public TimestampedDouble getAtomic(double defaultValue) {
      return new TimestampedDouble(0L, 0L, value);
    }

    @Override
    public TimestampedDouble[] readQueue() {
      return new TimestampedDouble[0];
    }

    @Override
    public double[] readQueueValues() {
      return new double[0];
    }

    @Override
    public DoubleTopic getTopic() {
      return null;
    }

    @Override
    public boolean exists() {
      return true;
    }

    @Override
    public long getLastChange() {
      return 0L;
    }

    @Override
    public boolean isValid() {
      return !closed.get();
    }

    @Override
    public int getHandle() {
      return 0;
    }

    @Override
    public void unpublish() {}

    @Override
    public void close() {
      if (closed.compareAndSet(false, true)) {
        openHandles.decrementAndGet();
        totalClosed.incrementAndGet();
        if (failOnClose) {
          throw new IllegalStateException("Injected close failure");
        }
      }
    }
  }

  private static final class FakeIntegerEntry implements IntegerEntry {
    private long value;
    private final AtomicBoolean closed = new AtomicBoolean(false);
    private final AtomicInteger openHandles;
    private final AtomicInteger totalClosed;
    private final boolean failOnClose;

    FakeIntegerEntry(
        long initial, AtomicInteger openHandles, AtomicInteger totalClosed, boolean failOnClose) {
      this.value = initial;
      this.openHandles = openHandles;
      this.totalClosed = totalClosed;
      this.failOnClose = failOnClose;
    }

    @Override
    public long get() {
      return value;
    }

    @Override
    public long get(long defaultValue) {
      return value;
    }

    @Override
    public void set(long value, long time) {
      this.value = value;
    }

    @Override
    public void setDefault(long value) {
      this.value = value;
    }

    @Override
    public TimestampedInteger getAtomic() {
      return new TimestampedInteger(0L, 0L, value);
    }

    @Override
    public TimestampedInteger getAtomic(long defaultValue) {
      return new TimestampedInteger(0L, 0L, value);
    }

    @Override
    public TimestampedInteger[] readQueue() {
      return new TimestampedInteger[0];
    }

    @Override
    public long[] readQueueValues() {
      return new long[0];
    }

    @Override
    public IntegerTopic getTopic() {
      return null;
    }

    @Override
    public boolean exists() {
      return true;
    }

    @Override
    public long getLastChange() {
      return 0L;
    }

    @Override
    public boolean isValid() {
      return !closed.get();
    }

    @Override
    public int getHandle() {
      return 0;
    }

    @Override
    public void unpublish() {}

    @Override
    public void close() {
      if (closed.compareAndSet(false, true)) {
        openHandles.decrementAndGet();
        totalClosed.incrementAndGet();
        if (failOnClose) {
          throw new IllegalStateException("Injected close failure");
        }
      }
    }
  }
}
