// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.console;

import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import org.wpilib.networktables.BooleanEntry;
import org.wpilib.networktables.DoubleEntry;
import org.wpilib.networktables.DoublePublisher;
import org.wpilib.networktables.IntegerEntry;
import org.wpilib.networktables.NetworkTableInstance;
import org.wpilib.networktables.StringEntry;
import yaece.ledger.MatchScoreLedger;
import yaece.ledger.OptimizationObjective;
import yaece.ledger.ScoreProjection;
import yaece.scouting.MatchRoster;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.scouting.TbaEventCache;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.GamePieceSpec;
import yaece.season.ScoringObjectiveSpec;
import yaece.season.SeasonConfig;
import yaece.world.DisabledRobotDetector;

/**
 * Zero-wiring NetworkTables 4 console bridge under {@code yaece/console/*}.
 *
 * <p>Publishes interactive dashboard entries for {@code playMode}, {@code defenseStrategy}, {@code
 * optimizationObjective}, {@code observedAllianceScore}, {@code teammateEstimatedPoints}, {@code
 * opponentObservedScore}, per-objective alliance counts, per-piece opponent counts, and per-slot
 * pre-match ACTIVE / DNS toggles under {@code yaece/console/dns/{red1,red2,red3,blue1,blue2,blue3}}
 * ({@code false} = ACTIVE / participating, {@code true} = DNS).
 *
 * <p>Whenever a human operator updates a numeric field or DNS toggle on Elastic, AdvantageScope, or
 * any NT4 dashboard, {@link #poll(double)} automatically timestamps numeric changes into {@link
 * MatchScoreLedger} and reflects DNS toggles live in {@link ConsoleControlState}, any bound {@link
 * ScoutingPriorRegistry} (including its active {@link MatchRoster}), and any bound {@link
 * DisabledRobotDetector}. Steady-state {@link #poll(double)} ticks perform zero heap allocations
 * inside the bridge when console entries are unchanged.
 */
public final class YaeceConsoleNtBridge implements AutoCloseable {

  /** Subtable name hosting per-slot pre-match DNS toggles ({@code yaece/console/dns/*}). */
  public static final String DNS_SUBTABLE = "dns";

  private static final int FIXED_HANDLE_COUNT = 10;
  private static final int SLOT_COUNT = AllianceSlot.VALUES.length;

  private final MatchScoreLedger ledger;
  private final StringEntry playModeEntry;
  private final StringEntry defenseStrategyEntry;
  private final StringEntry objectiveEntry;

  private final DoubleEntry observedAllianceScoreEntry;
  private final DoubleEntry teammateEstimatedPointsEntry;
  private final DoubleEntry opponentObservedScoreEntry;

  private final String[] objectiveIds;
  private final IntegerEntry[] objectiveCountEntries;
  private final long[] lastObjectiveCounts;

  private final String[] opponentPieceIds;
  private final IntegerEntry[] opponentPieceEntries;
  private final long[] lastOpponentPieceCounts;

  private final BooleanEntry[] dnsEntries = new BooleanEntry[SLOT_COUNT];
  private final boolean[] lastDnsStates = new boolean[SLOT_COUNT];

  private final DoublePublisher ourScorePub;
  private final DoublePublisher oppScorePub;
  private final DoublePublisher projectedMarginPub;
  private final DoublePublisher oppRatePub;

  private final AutoCloseable[] allHandles;

  private double lastObservedAllianceScore = -1.0;
  private double lastTeammatePoints = -1.0;
  private double lastOpponentScore = -1.0;
  private final EnumMap<AllianceSlot, Integer> slotTeamNumbers = new EnumMap<>(AllianceSlot.class);

  private ScoutingPriorRegistry scoutingPriors;
  private DisabledRobotDetector disabledRobotDetector;
  private BiConsumer<AllianceSlot, Boolean> dnsChangeListener;

  private ConsoleControlState controlState = ConsoleControlState.DEFAULT;
  private boolean closed;

  /**
   * Creates a console bridge on the default {@link NetworkTableInstance} under {@code
   * yaece/console}.
   */
  public YaeceConsoleNtBridge(SeasonConfig season, MatchScoreLedger ledger) {
    this(NetworkTableInstance.getDefault(), "yaece/console", season, ledger);
  }

  public YaeceConsoleNtBridge(
      NetworkTableInstance nt, String tablePath, SeasonConfig season, MatchScoreLedger ledger) {
    this(
        ConsoleTopicBackend.forNetworkTable(
            Objects.requireNonNull(nt, "nt must not be null")
                .getTable(requireNonBlankTablePath(tablePath))),
        season,
        ledger);
  }

  /** Package-private constructor using an injectable topic backend for pure-Java unit testing. */
  YaeceConsoleNtBridge(ConsoleTopicBackend backend, SeasonConfig season, MatchScoreLedger ledger) {
    Objects.requireNonNull(backend, "backend must not be null");
    Objects.requireNonNull(season, "season must not be null");
    this.ledger = Objects.requireNonNull(ledger, "ledger must not be null");

    List<ScoringObjectiveSpec> objectives = season.scoringObjectives();
    List<GamePieceSpec> pieces = season.gamePieces();
    this.objectiveIds = new String[objectives.size()];
    this.objectiveCountEntries = new IntegerEntry[objectives.size()];
    this.lastObjectiveCounts = new long[objectives.size()];
    this.opponentPieceIds = new String[pieces.size()];
    this.opponentPieceEntries = new IntegerEntry[pieces.size()];
    this.lastOpponentPieceCounts = new long[pieces.size()];

    AutoCloseable[] handles =
        new AutoCloseable[FIXED_HANDLE_COUNT + SLOT_COUNT + objectives.size() + pieces.size()];
    int handleCount = 0;

    try {
      this.playModeEntry = backend.stringEntry(null, "playMode", PlayMode.OFFENSE.name());
      handles[handleCount++] = this.playModeEntry;
      this.playModeEntry.set(PlayMode.OFFENSE.name());

      this.defenseStrategyEntry =
          backend.stringEntry(null, "defenseStrategy", DefenseStrategyMode.AUTO_ADAPTIVE.name());
      handles[handleCount++] = this.defenseStrategyEntry;
      this.defenseStrategyEntry.set(DefenseStrategyMode.AUTO_ADAPTIVE.name());

      this.objectiveEntry =
          backend.stringEntry(
              null, "optimizationObjective", OptimizationObjective.MATCH_POINTS.name());
      handles[handleCount++] = this.objectiveEntry;
      this.objectiveEntry.set(OptimizationObjective.MATCH_POINTS.name());

      this.observedAllianceScoreEntry = backend.doubleEntry(null, "observedAllianceScore", -1.0);
      handles[handleCount++] = this.observedAllianceScoreEntry;
      this.observedAllianceScoreEntry.set(-1.0);

      this.teammateEstimatedPointsEntry =
          backend.doubleEntry(null, "teammateEstimatedPoints", -1.0);
      handles[handleCount++] = this.teammateEstimatedPointsEntry;
      this.teammateEstimatedPointsEntry.set(-1.0);

      this.opponentObservedScoreEntry = backend.doubleEntry(null, "opponentObservedScore", -1.0);
      handles[handleCount++] = this.opponentObservedScoreEntry;
      this.opponentObservedScoreEntry.set(-1.0);

      for (int i = 0; i < objectives.size(); i++) {
        String id = objectives.get(i).id();
        IntegerEntry entry = backend.integerEntry("objectiveCount", id, -1L);
        handles[handleCount++] = entry;
        entry.set(-1L);
        objectiveIds[i] = id;
        objectiveCountEntries[i] = entry;
        lastObjectiveCounts[i] = -1L;
      }

      for (int i = 0; i < pieces.size(); i++) {
        String id = pieces.get(i).id();
        IntegerEntry entry = backend.integerEntry("opponentPieceCount", id, -1L);
        handles[handleCount++] = entry;
        entry.set(-1L);
        opponentPieceIds[i] = id;
        opponentPieceEntries[i] = entry;
        lastOpponentPieceCounts[i] = -1L;
      }

      for (int i = 0; i < SLOT_COUNT; i++) {
        AllianceSlot slot = AllianceSlot.VALUES[i];
        BooleanEntry entry = backend.booleanEntry(DNS_SUBTABLE, slot.ntKey(), false);
        handles[handleCount++] = entry;
        entry.set(false);
        dnsEntries[i] = entry;
        lastDnsStates[i] = false;
      }

      this.ourScorePub = backend.doublePublisher("telemetry", "reconciledAllianceScore");
      handles[handleCount++] = this.ourScorePub;
      this.oppScorePub = backend.doublePublisher("telemetry", "estimatedOpponentScore");
      handles[handleCount++] = this.oppScorePub;
      this.projectedMarginPub = backend.doublePublisher("telemetry", "projectedFinalMargin");
      handles[handleCount++] = this.projectedMarginPub;
      this.oppRatePub = backend.doublePublisher("telemetry", "opponentScoringRatePps");
      handles[handleCount++] = this.oppRatePub;
    } catch (RuntimeException | Error ex) {
      RuntimeException closeFailure = closeHandles(handles, handleCount);
      if (closeFailure != null) {
        ex.addSuppressed(closeFailure);
      }
      throw ex;
    }

    this.allHandles = handles;
  }

  /**
   * Attaches a {@link ScoutingPriorRegistry} so live {@code yaece/console/dns/*} toggles
   * automatically update per-team participation and the active {@link MatchRoster}.
   *
   * @param registry Scouting prior registry (may be null to detach).
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge bindScoutingRegistry(ScoutingPriorRegistry registry) {
    ensureOpen();
    this.scoutingPriors = registry;
    syncInitialDnsFromRegistry(null);
    return this;
  }

  /**
   * Attaches a {@link DisabledRobotDetector} so live {@code yaece/console/dns/*} toggles
   * automatically update manual disabled overrides for each slot (and bound team number).
   *
   * @param detector Disabled robot detector (may be null to detach).
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge bindDisabledRobotDetector(DisabledRobotDetector detector) {
    ensureOpen();
    this.disabledRobotDetector = detector;
    if (detector != null) {
      for (int i = 0; i < SLOT_COUNT; i++) {
        applyDetectorOverride(AllianceSlot.VALUES[i], lastDnsStates[i]);
      }
    }
    return this;
  }

  /**
   * Registers an optional listener invoked whenever any slot's DNS state changes (either from NT4
   * polling or programmatic {@link #setSlotDns(AllianceSlot, boolean)}).
   *
   * @param listener Callback receiving {@code (slot, isDns)} (may be null to clear).
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge setDnsChangeListener(BiConsumer<AllianceSlot, Boolean> listener) {
    ensureOpen();
    this.dnsChangeListener = listener;
    return this;
  }

  /**
   * Binds alliance station slots to distinct positive FRC team numbers and seeds {@code
   * yaece/console/dns/*} from any attached {@link ScoutingPriorRegistry}.
   *
   * @param slotTeams Mapping of {@link AllianceSlot} to positive FRC team number.
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge bindSlotTeams(Map<AllianceSlot, Integer> slotTeams) {
    ensureOpen();
    EnumMap<AllianceSlot, Integer> validated = validateSlotTeams(slotTeams);
    EnumMap<AllianceSlot, Integer> previous = new EnumMap<>(slotTeamNumbers);
    clearStaleTeamDetectorOverrides(previous, validated);
    slotTeamNumbers.clear();
    slotTeamNumbers.putAll(validated);
    if (scoutingPriors != null) {
      syncInitialDnsFromRegistry(previous);
    } else if (disabledRobotDetector != null) {
      for (int i = 0; i < SLOT_COUNT; i++) {
        applyDetectorOverride(AllianceSlot.VALUES[i], lastDnsStates[i]);
      }
    }
    return this;
  }

  /**
   * Binds all 6 alliance slots from a TBA {@link TbaEventCache.MatchScheduleEntry} and seeds {@code
   * yaece/console/dns/*} from {@code registry}'s pre-match participation flags.
   *
   * @param match Match schedule entry with Red and Blue team lists.
   * @param registry Optional scouting prior registry to keep synchronized.
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge bindMatchSchedule(
      TbaEventCache.MatchScheduleEntry match, ScoutingPriorRegistry registry) {
    ensureOpen();
    Objects.requireNonNull(match, "match must not be null");
    EnumMap<AllianceSlot, Integer> mapping = new EnumMap<>(AllianceSlot.class);
    List<AllianceSlot> redSlots = AllianceSlot.forAlliance(AllianceSide.RED);
    for (int i = 0; i < Math.min(match.redTeams().size(), redSlots.size()); i++) {
      mapping.put(redSlots.get(i), match.redTeams().get(i));
    }
    List<AllianceSlot> blueSlots = AllianceSlot.forAlliance(AllianceSide.BLUE);
    for (int i = 0; i < Math.min(match.blueTeams().size(), blueSlots.size()); i++) {
      mapping.put(blueSlots.get(i), match.blueTeams().get(i));
    }
    EnumMap<AllianceSlot, Integer> validated = validateSlotTeams(mapping);
    clearStaleTeamDetectorOverrides(slotTeamNumbers, validated);
    this.scoutingPriors = registry;
    slotTeamNumbers.clear();
    slotTeamNumbers.putAll(validated);

    for (int i = 0; i < SLOT_COUNT; i++) {
      AllianceSlot slot = AllianceSlot.VALUES[i];
      Integer team = slotTeamNumbers.get(slot);
      boolean dns = registry != null && team != null && !registry.isTeamParticipating(team);
      publishSlotDnsState(slot, dns, false);
    }
    return this;
  }

  /**
   * Binds alliance slots from a {@link MatchRoster} and our alliance color, syncing {@code roster}
   * into {@code registry} (if non-null) and seeding {@code yaece/console/dns/*} from {@code
   * roster}'s participation flags.
   *
   * @param ourAlliance Our alliance side (Red or Blue).
   * @param roster Active 6-robot match roster.
   * @param registry Optional scouting prior registry to keep synchronized.
   * @return This bridge for chaining.
   */
  public YaeceConsoleNtBridge bindMatchRoster(
      AllianceSide ourAlliance, MatchRoster roster, ScoutingPriorRegistry registry) {
    ensureOpen();
    Objects.requireNonNull(ourAlliance, "ourAlliance must not be null");
    Objects.requireNonNull(roster, "roster must not be null");
    EnumMap<AllianceSlot, Integer> mapping = new EnumMap<>(AllianceSlot.class);
    List<AllianceSlot> ownSlots = AllianceSlot.forAlliance(ourAlliance);
    mapping.put(ownSlots.get(0), roster.ownTeamNumber());
    for (int i = 0; i < Math.min(roster.allyTeamNumbers().size(), 2); i++) {
      mapping.put(ownSlots.get(i + 1), roster.allyTeamNumbers().get(i));
    }
    List<AllianceSlot> oppSlots = AllianceSlot.forAlliance(ourAlliance.opposite());
    for (int i = 0; i < Math.min(roster.opponentTeamNumbers().size(), 3); i++) {
      mapping.put(oppSlots.get(i), roster.opponentTeamNumbers().get(i));
    }
    clearStaleTeamDetectorOverrides(slotTeamNumbers, mapping);
    if (registry != null) {
      registry.setMatchRoster(roster);
    }
    this.scoutingPriors = registry;
    slotTeamNumbers.clear();
    slotTeamNumbers.putAll(mapping);

    for (int i = 0; i < SLOT_COUNT; i++) {
      AllianceSlot slot = AllianceSlot.VALUES[i];
      Integer team = slotTeamNumbers.get(slot);
      boolean dns = team != null && roster.isDns(team);
      publishSlotDnsState(slot, dns, false);
    }
    return this;
  }

  /** Returns an unmodifiable snapshot of the currently bound alliance-slot to team mappings. */
  public Map<AllianceSlot, Integer> getBoundSlotTeams() {
    return Collections.unmodifiableMap(new EnumMap<>(slotTeamNumbers));
  }

  /**
   * Polls all NT4 console entries (including {@code yaece/console/dns/*}), auto-timestamps any
   * human score changes into {@link MatchScoreLedger}, propagates DNS toggle changes into bound
   * strategy state, publishes live reconciled score telemetry, and returns the current {@link
   * ConsoleControlState}.
   *
   * <p>When console entries have not changed since the previous call, returns the cached {@link
   * ConsoleControlState} instance without allocating temporary maps, iterators, or strings.
   */
  public ConsoleControlState poll(double elapsedMatchSec) {
    ensureOpen();
    PlayMode pm =
        ConsoleControlState.parseOrDefault(
            PlayMode.class, playModeEntry.get(), controlState.playMode());
    DefenseStrategyMode dm =
        ConsoleControlState.parseOrDefault(
            DefenseStrategyMode.class,
            defenseStrategyEntry.get(),
            controlState.defenseStrategyMode());
    OptimizationObjective oo =
        ConsoleControlState.parseOrDefault(
            OptimizationObjective.class,
            objectiveEntry.get(),
            controlState.optimizationObjective());

    int changedMask = 0;
    for (int i = 0; i < SLOT_COUNT; i++) {
      boolean dns = dnsEntries[i].get();
      if (dns != lastDnsStates[i]) {
        lastDnsStates[i] = dns;
        changedMask |= (1 << i);
      }
    }

    if (pm != controlState.playMode()
        || dm != controlState.defenseStrategyMode()
        || oo != controlState.optimizationObjective()
        || changedMask != 0) {
      this.controlState = buildControlState(pm, dm, oo);
    }

    if (changedMask != 0) {
      for (int i = 0; i < SLOT_COUNT; i++) {
        if ((changedMask & (1 << i)) != 0) {
          propagateSlotDns(AllianceSlot.VALUES[i], lastDnsStates[i], true);
        }
      }
    }

    double obsAll = observedAllianceScoreEntry.get();
    if (Double.isFinite(obsAll)
        && obsAll >= 0.0
        && Math.abs(obsAll - lastObservedAllianceScore) > 1e-6) {
      lastObservedAllianceScore = obsAll;
      ledger.updateObservedAllianceScore(obsAll, elapsedMatchSec);
    }

    double tmPts = teammateEstimatedPointsEntry.get();
    if (Double.isFinite(tmPts) && tmPts >= 0.0 && Math.abs(tmPts - lastTeammatePoints) > 1e-6) {
      lastTeammatePoints = tmPts;
      ledger.updateTeammateEstimatedPoints(tmPts, elapsedMatchSec);
    }

    double oppScore = opponentObservedScoreEntry.get();
    if (Double.isFinite(oppScore)
        && oppScore >= 0.0
        && Math.abs(oppScore - lastOpponentScore) > 1e-6) {
      lastOpponentScore = oppScore;
      ledger.updateOpponentObservedScore(oppScore, elapsedMatchSec);
    }

    for (int i = 0; i < objectiveCountEntries.length; i++) {
      long val = objectiveCountEntries[i].get();
      if (val >= 0L && val <= Integer.MAX_VALUE && val != lastObjectiveCounts[i]) {
        lastObjectiveCounts[i] = val;
        ledger.updateObservedAllianceObjectiveCount(objectiveIds[i], (int) val, elapsedMatchSec);
      }
    }

    for (int i = 0; i < opponentPieceEntries.length; i++) {
      long val = opponentPieceEntries[i].get();
      if (val >= 0L && val <= Integer.MAX_VALUE && val != lastOpponentPieceCounts[i]) {
        lastOpponentPieceCounts[i] = val;
        ledger.updateOpponentObservedPieces(opponentPieceIds[i], (int) val, elapsedMatchSec);
      }
    }

    ScoreProjection proj = ledger.projectScores(elapsedMatchSec);
    ourScorePub.set(proj.ourCurrentScore());
    oppScorePub.set(proj.opponentCurrentScore());
    projectedMarginPub.set(proj.projectedMargin());
    oppRatePub.set(proj.opponentScoringRatePps());

    return controlState;
  }

  /** Programmatically sets PlayMode and syncs it to NetworkTables. */
  public void setPlayMode(PlayMode mode) {
    ensureOpen();
    Objects.requireNonNull(mode, "mode must not be null");
    playModeEntry.set(mode.name());
    if (mode != controlState.playMode()) {
      controlState =
          new ConsoleControlState(
              mode,
              controlState.defenseStrategyMode(),
              controlState.optimizationObjective(),
              controlState.dnsBySlot());
    }
  }

  /** Programmatically sets DefenseStrategyMode and syncs it to NetworkTables. */
  public void setDefenseStrategyMode(DefenseStrategyMode mode) {
    ensureOpen();
    Objects.requireNonNull(mode, "mode must not be null");
    defenseStrategyEntry.set(mode.name());
    if (mode != controlState.defenseStrategyMode()) {
      controlState =
          new ConsoleControlState(
              controlState.playMode(),
              mode,
              controlState.optimizationObjective(),
              controlState.dnsBySlot());
    }
  }

  /** Programmatically sets OptimizationObjective and syncs it to NetworkTables. */
  public void setOptimizationObjective(OptimizationObjective objective) {
    ensureOpen();
    Objects.requireNonNull(objective, "objective must not be null");
    objectiveEntry.set(objective.name());
    if (objective != controlState.optimizationObjective()) {
      controlState =
          new ConsoleControlState(
              controlState.playMode(),
              controlState.defenseStrategyMode(),
              objective,
              controlState.dnsBySlot());
    }
  }

  /**
   * Programmatically sets a slot's DNS state ({@code true} = DNS, {@code false} = ACTIVE), syncs it
   * to {@code yaece/console/dns/<slot>}, and updates bound match strategy state immediately.
   */
  public void setSlotDns(AllianceSlot slot, boolean dns) {
    ensureOpen();
    Objects.requireNonNull(slot, "slot must not be null");
    boolean changed = dns != lastDnsStates[slot.ordinal()];
    publishSlotDnsState(slot, dns, changed);
  }

  /**
   * Convenience inverse of {@link #setSlotDns(AllianceSlot, boolean)}: sets ACTIVE ({@code true})
   * or DNS ({@code false}) for {@code slot}.
   */
  public void setSlotParticipating(AllianceSlot slot, boolean participating) {
    setSlotDns(slot, !participating);
  }

  /**
   * Updates ACTIVE ({@code true}) or DNS ({@code false}) status for a bound team number, syncing
   * its corresponding {@code yaece/console/dns/<slot>} topic when the team is bound to a slot.
   *
   * @param teamNumber Positive FRC team number.
   * @param participating True when ACTIVE, false when DNS.
   * @return True if {@code teamNumber} was bound to an alliance slot and its NT4 toggle was synced.
   */
  public boolean setTeamParticipating(int teamNumber, boolean participating) {
    ensureOpen();
    if (teamNumber <= 0) {
      throw new IllegalArgumentException("teamNumber must be > 0");
    }
    for (int i = 0; i < SLOT_COUNT; i++) {
      AllianceSlot slot = AllianceSlot.VALUES[i];
      Integer boundTeam = slotTeamNumbers.get(slot);
      if (boundTeam != null && boundTeam == teamNumber) {
        setSlotParticipating(slot, participating);
        return true;
      }
    }
    if (scoutingPriors != null) {
      scoutingPriors.setTeamParticipating(teamNumber, participating);
    }
    return false;
  }

  /** Returns true if {@code slot} is currently marked DNS. */
  public boolean isSlotDns(AllianceSlot slot) {
    return controlState.isSlotDns(slot);
  }

  /** Returns true if {@code slot} is currently ACTIVE (not DNS). */
  public boolean isSlotParticipating(AllianceSlot slot) {
    return controlState.isSlotParticipating(slot);
  }

  public ConsoleControlState getControlState() {
    return controlState;
  }

  /** Returns true after {@link #close()} has been invoked on this bridge. */
  public boolean isClosed() {
    return closed;
  }

  private void syncInitialDnsFromRegistry(EnumMap<AllianceSlot, Integer> previousSlots) {
    if (scoutingPriors == null) {
      return;
    }
    for (int i = 0; i < SLOT_COUNT; i++) {
      AllianceSlot slot = AllianceSlot.VALUES[i];
      Integer team = slotTeamNumbers.get(slot);
      if (team != null) {
        boolean dns = !scoutingPriors.isTeamParticipating(team);
        publishSlotDnsState(slot, dns, false);
      } else if (previousSlots != null && previousSlots.containsKey(slot)) {
        publishSlotDnsState(slot, false, false);
      }
    }
  }

  private void publishSlotDnsState(AllianceSlot slot, boolean dns, boolean notifyListener) {
    int idx = slot.ordinal();
    dnsEntries[idx].set(dns);
    lastDnsStates[idx] = dns;
    controlState = controlState.withSlotDns(slot, dns);
    propagateSlotDns(slot, dns, notifyListener);
  }

  private void propagateSlotDns(AllianceSlot slot, boolean dns, boolean notifyListener) {
    Integer team = slotTeamNumbers.get(slot);
    if (scoutingPriors != null && team != null) {
      scoutingPriors.setTeamParticipating(team, !dns);
    }
    applyDetectorOverride(slot, dns);
    if (notifyListener && dnsChangeListener != null) {
      dnsChangeListener.accept(slot, dns);
    }
  }

  private void applyDetectorOverride(AllianceSlot slot, boolean dns) {
    if (disabledRobotDetector == null) {
      return;
    }
    disabledRobotDetector.setManualDisabled(slot.ntKey(), dns);
    Integer team = slotTeamNumbers.get(slot);
    if (team != null) {
      disabledRobotDetector.setManualDisabled(Integer.toString(team), dns);
    }
  }

  private void clearStaleTeamDetectorOverrides(
      EnumMap<AllianceSlot, Integer> previous, EnumMap<AllianceSlot, Integer> next) {
    if (disabledRobotDetector == null || previous.isEmpty()) {
      return;
    }
    for (int i = 0; i < SLOT_COUNT; i++) {
      AllianceSlot slot = AllianceSlot.VALUES[i];
      Integer oldTeam = previous.get(slot);
      if (oldTeam != null && !oldTeam.equals(next.get(slot)) && lastDnsStates[i]) {
        disabledRobotDetector.setManualDisabled(Integer.toString(oldTeam), false);
      }
    }
  }

  private ConsoleControlState buildControlState(
      PlayMode pm, DefenseStrategyMode dm, OptimizationObjective oo) {
    EnumMap<AllianceSlot, Boolean> dnsMap = new EnumMap<>(AllianceSlot.class);
    for (int i = 0; i < SLOT_COUNT; i++) {
      dnsMap.put(AllianceSlot.VALUES[i], lastDnsStates[i]);
    }
    return new ConsoleControlState(pm, dm, oo, dnsMap);
  }

  private void ensureOpen() {
    if (closed) {
      throw new IllegalStateException("YaeceConsoleNtBridge is closed");
    }
  }

  private static String requireNonBlankTablePath(String tablePath) {
    Objects.requireNonNull(tablePath, "tablePath must not be null");
    if (tablePath.isBlank()) {
      throw new IllegalArgumentException("tablePath must not be blank");
    }
    return tablePath;
  }

  private static EnumMap<AllianceSlot, Integer> validateSlotTeams(
      Map<AllianceSlot, Integer> slotTeams) {
    Objects.requireNonNull(slotTeams, "slotTeams must not be null");
    EnumMap<AllianceSlot, Integer> validated = new EnumMap<>(AllianceSlot.class);
    Set<Integer> seenTeams = new HashSet<>(slotTeams.size());
    for (Map.Entry<AllianceSlot, Integer> entry : slotTeams.entrySet()) {
      AllianceSlot slot = Objects.requireNonNull(entry.getKey(), "slot must not be null");
      Integer team = entry.getValue();
      if (team == null || team <= 0) {
        throw new IllegalArgumentException(
            "Team number for slot " + slot + " must be > 0, got " + team);
      }
      if (!seenTeams.add(team)) {
        throw new IllegalArgumentException(
            "Team number " + team + " cannot be bound to multiple alliance slots");
      }
      validated.put(slot, team);
    }
    return validated;
  }

  private static RuntimeException closeHandles(AutoCloseable[] handles, int count) {
    RuntimeException first = null;
    for (int i = 0; i < count; i++) {
      AutoCloseable handle = handles[i];
      if (handle == null) {
        continue;
      }
      try {
        handle.close();
      } catch (RuntimeException ex) {
        if (first == null) {
          first = ex;
        } else {
          first.addSuppressed(ex);
        }
      } catch (Exception ex) {
        RuntimeException wrapped = new RuntimeException("Failed closing NT4 console handle", ex);
        if (first == null) {
          first = wrapped;
        } else {
          first.addSuppressed(wrapped);
        }
      }
    }
    return first;
  }

  @Override
  public void close() {
    if (closed) {
      return;
    }
    closed = true;
    RuntimeException firstFailure = closeHandles(allHandles, allHandles.length);
    if (firstFailure != null) {
      throw firstFailure;
    }
  }
}
