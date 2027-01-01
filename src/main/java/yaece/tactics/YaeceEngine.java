// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import java.util.List;
import java.util.Objects;
import org.wpilib.math.geometry.Pose3d;
import yaece.bridges.AdvantageScopeTelemetryBridge;
import yaece.bridges.Coprocessor6DoFNtBridge;
import yaece.bridges.TelemetryVerbosity;
import yaece.console.AllianceSlot;
import yaece.console.ConsoleControlState;
import yaece.console.PlayMode;
import yaece.console.YaeceConsoleNtBridge;
import yaece.ledger.MatchScoreLedger;
import yaece.ledger.OptimizationObjective;
import yaece.ledger.ScoreProjection;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.RobotObservation;
import yaece.scouting.ScoutingPriorRegistry;
import yaece.scouting.TbaEventCache;
import yaece.season.AllianceSide;
import yaece.season.DefenseStrategyMode;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;
import yaece.world.RobotHealthState;
import yaece.world.WorldSnapshot;

/**
 * Simplified, strictly sensor-agnostic top-level facade for Yet Another Encounter Control Engine.
 *
 * <p>No specific cameras, LiDAR, or vision libraries are required. Feed standardized {@link Pose3d}
 * observations from any source, toggle Offense/Defense and Match Points/Ranking Points on the fly,
 * and consume either advisory {@link TacticalRecommendation}s or driver-overridable Commands v3
 * automation.
 */
public final class YaeceEngine {
  private final SeasonConfig season;
  private final FieldWorldModel world;
  private final MatchScoreLedger ledger;
  private final EncounterArbiter arbiter;
  private final DynamicScoringState dynamicScoring = new DynamicScoringState();
  private final ScoutingPriorRegistry scoutingPriors;

  private AllianceSide ourAlliance;
  private PlayMode playMode = PlayMode.OFFENSE;
  private DefenseStrategyMode defenseStrategyMode = DefenseStrategyMode.AUTO_ADAPTIVE;
  private OptimizationObjective optimizationObjective = OptimizationObjective.MATCH_POINTS;
  private ConsoleControlState consoleControlState = ConsoleControlState.DEFAULT;
  private YaeceConsoleNtBridge consoleBridge = null;
  private boolean ownsConsoleBridge = false;
  private AdvantageScopeTelemetryBridge telemetryBridge = null;
  private Coprocessor6DoFNtBridge coprocessorBridge = null;
  private volatile RobotHealthState robotHealth = RobotHealthState.NOMINAL;
  private volatile TacticalRecommendation latestRecommendation =
      TacticalRecommendation.idle(new Pose3d(), "Uninitialized");

  private YaeceEngine(
      SeasonConfig season,
      AllianceSide ourAlliance,
      RobotKinematicsSpec kinematics,
      ScoutingPriorRegistry scoutingPriors) {
    this.season = Objects.requireNonNull(season, "season must not be null");
    this.ourAlliance = Objects.requireNonNull(ourAlliance, "ourAlliance must not be null");
    this.scoutingPriors = Objects.requireNonNull(scoutingPriors, "scoutingPriors must not be null");
    this.world = new FieldWorldModel(season, kinematics.bumperRadiusMeters());
    this.ledger = new MatchScoreLedger(season);
    this.arbiter = new EncounterArbiter(season, kinematics, this.scoutingPriors);
  }

  /** Creates a builder with sensible FRC swerve defaults. */
  public static Builder builder(SeasonConfig season) {
    return new Builder(season);
  }

  public static final class Builder {
    private final SeasonConfig season;
    private AllianceSide alliance = AllianceSide.BLUE;
    private RobotKinematicsSpec kinematics = RobotKinematicsSpec.FRC_SWERVE_DEFAULT;
    private ScoutingPriorRegistry scoutingPriors = new ScoutingPriorRegistry();

    private Builder(SeasonConfig season) {
      this.season = Objects.requireNonNull(season, "season must not be null");
    }

    public Builder withAlliance(AllianceSide alliance) {
      this.alliance = Objects.requireNonNull(alliance, "alliance must not be null");
      return this;
    }

    public Builder withKinematics(RobotKinematicsSpec kinematics) {
      this.kinematics = Objects.requireNonNull(kinematics, "kinematics must not be null");
      return this;
    }

    public Builder withScoutingPriors(ScoutingPriorRegistry scoutingPriors) {
      this.scoutingPriors =
          Objects.requireNonNull(scoutingPriors, "scoutingPriors must not be null");
      return this;
    }

    public YaeceEngine build() {
      return new YaeceEngine(season, alliance, kinematics, scoutingPriors);
    }
  }

  /** Enables automatic NetworkTables 4 console exposure under {@code yaece/console/*}. */
  public YaeceConsoleNtBridge enableNetworkTablesConsole() {
    if (this.consoleBridge == null || this.consoleBridge.isClosed()) {
      attachConsoleBridge(new YaeceConsoleNtBridge(season, ledger));
      this.ownsConsoleBridge = true;
    }
    return this.consoleBridge;
  }

  /**
   * Attaches a pre-configured {@link YaeceConsoleNtBridge} to this engine and binds {@link
   * #getScoutingPriors()} (plus any active {@code MatchRoster}) so {@code yaece/console/dns/*}
   * toggles stay synchronized with live match strategy state.
   */
  public YaeceConsoleNtBridge attachConsoleBridge(YaeceConsoleNtBridge bridge) {
    YaeceConsoleNtBridge nonNull = Objects.requireNonNull(bridge, "bridge must not be null");
    if (nonNull.isClosed()) {
      throw new IllegalStateException("Cannot attach a closed YaeceConsoleNtBridge");
    }
    if (this.consoleBridge != null && this.consoleBridge != nonNull && this.ownsConsoleBridge) {
      this.consoleBridge.close();
    }
    this.consoleBridge = nonNull;
    this.ownsConsoleBridge = false;
    if (scoutingPriors.getMatchRoster().isPresent()) {
      nonNull.bindMatchRoster(ourAlliance, scoutingPriors.getMatchRoster().get(), scoutingPriors);
    } else {
      nonNull.bindScoutingRegistry(scoutingPriors);
    }
    this.consoleControlState = nonNull.getControlState();
    return this.consoleBridge;
  }

  /**
   * Binds a TBA {@link TbaEventCache.MatchScheduleEntry} to the attached console bridge so {@code
   * yaece/console/dns/*} toggles map directly to each team in the match.
   */
  public void bindMatchScheduleToConsole(TbaEventCache.MatchScheduleEntry match) {
    Objects.requireNonNull(match, "match must not be null");
    if (consoleBridge != null) {
      consoleBridge.bindMatchSchedule(match, scoutingPriors);
      this.consoleControlState = consoleBridge.getControlState();
    }
  }

  /** Enables AdvantageScope 3D Struct telemetry publishing under {@code yaece/telemetry/*}. */
  public AdvantageScopeTelemetryBridge enableAdvantageScopeTelemetry(TelemetryVerbosity verbosity) {
    if (this.telemetryBridge == null) {
      this.telemetryBridge = new AdvantageScopeTelemetryBridge(verbosity);
    } else {
      this.telemetryBridge.setVerbosity(verbosity);
    }
    return this.telemetryBridge;
  }

  /**
   * Enables automatic NT4 coprocessor 6-DoF piece &amp; 2D LiDAR ingestion under {@code
   * yaece/perception/*}.
   */
  public Coprocessor6DoFNtBridge enableCoprocessorNtBridge() {
    if (this.coprocessorBridge == null) {
      this.coprocessorBridge = new Coprocessor6DoFNtBridge();
    }
    return this.coprocessorBridge;
  }

  public void setAlliance(AllianceSide alliance) {
    this.ourAlliance = Objects.requireNonNull(alliance, "alliance must not be null");
  }

  public void setPlayMode(PlayMode mode) {
    this.playMode = Objects.requireNonNull(mode, "mode must not be null");
    if (consoleBridge != null) {
      consoleBridge.setPlayMode(mode);
      this.consoleControlState = consoleBridge.getControlState();
    } else {
      this.consoleControlState =
          new ConsoleControlState(
              mode, defenseStrategyMode, optimizationObjective, consoleControlState.dnsBySlot());
    }
  }

  public void togglePlayMode() {
    setPlayMode(playMode == PlayMode.OFFENSE ? PlayMode.DEFENSE : PlayMode.OFFENSE);
  }

  public void setDefenseStrategyMode(DefenseStrategyMode mode) {
    this.defenseStrategyMode = Objects.requireNonNull(mode, "mode must not be null");
    if (consoleBridge != null) {
      consoleBridge.setDefenseStrategyMode(mode);
      this.consoleControlState = consoleBridge.getControlState();
    } else {
      this.consoleControlState =
          new ConsoleControlState(
              playMode, mode, optimizationObjective, consoleControlState.dnsBySlot());
    }
  }

  public void setOptimizationObjective(OptimizationObjective objective) {
    this.optimizationObjective = Objects.requireNonNull(objective, "objective must not be null");
    if (consoleBridge != null) {
      consoleBridge.setOptimizationObjective(objective);
      this.consoleControlState = consoleBridge.getControlState();
    } else {
      this.consoleControlState =
          new ConsoleControlState(
              playMode, defenseStrategyMode, objective, consoleControlState.dnsBySlot());
    }
  }

  public void toggleOptimizationObjective() {
    setOptimizationObjective(
        optimizationObjective == OptimizationObjective.MATCH_POINTS
            ? OptimizationObjective.RANKING_POINTS
            : OptimizationObjective.MATCH_POINTS);
  }

  // --- Game-agnostic dynamic availability & score multipliers ---

  public void setDynamicKeyActive(String key, boolean active) {
    dynamicScoring.setKeyActive(key, active);
  }

  public void setDynamicKeyMultiplier(String key, double multiplier) {
    dynamicScoring.setKeyMultiplier(key, multiplier);
  }

  public void setDynamicKeyBonusPoints(String key, double flatBonusPoints) {
    dynamicScoring.setKeyBonusPoints(key, flatBonusPoints);
  }

  public void setDynamicKeyTimeRemaining(String key, double secondsRemaining) {
    dynamicScoring.setKeyTimeRemainingSec(key, secondsRemaining);
  }

  public DynamicScoringState getDynamicScoringState() {
    return dynamicScoring;
  }

  // --- Sensor-agnostic Pose3d feeds ---

  public void updateEgoPose(Pose3d egoPose3d, double timestampSec) {
    world.updateEgoPose(egoPose3d, timestampSec);
  }

  public void feedGamePieces(List<GamePieceObservation6DoF> observations) {
    world.addGamePieceObservations(observations);
  }

  public void feedRobots(List<RobotObservation> observations) {
    world.addRobotObservations(observations);
  }

  // --- Score recording & evaluation ---

  public void recordSelfScored(
      String siteId, String pieceId, MatchPeriod period, double elapsedMatchSec) {
    ledger.recordSelfScored(siteId, pieceId, period, elapsedMatchSec, dynamicScoring);
  }

  /** Steps the world model, polls NT4 console if enabled, and returns the live recommendation. */
  public TacticalRecommendation updateAndEvaluate(
      double fpgaTimestampSec,
      RobotInventoryState inventory,
      MatchPeriod period,
      double matchTimeRemainingSec) {
    if (!Double.isFinite(fpgaTimestampSec) || fpgaTimestampSec < 0.0) {
      throw new IllegalArgumentException("fpgaTimestampSec must be finite and >= 0");
    }
    double clampedRemaining =
        Math.max(0.0, Math.min(season.matchDurationSeconds(), matchTimeRemainingSec));
    if (consoleBridge != null) {
      double elapsed = Math.max(0.0, season.matchDurationSeconds() - clampedRemaining);
      ConsoleControlState cs = consoleBridge.poll(elapsed);
      this.consoleControlState = cs;
      this.playMode = cs.playMode();
      this.defenseStrategyMode = cs.defenseStrategyMode();
      this.optimizationObjective = cs.optimizationObjective();
    }

    if (coprocessorBridge != null) {
      coprocessorBridge.pollInto(this);
    }
    WorldSnapshot snap = world.step(fpgaTimestampSec);
    TacticalRecommendation rec =
        arbiter.evaluate(
            snap,
            ledger,
            inventory,
            ourAlliance,
            period,
            clampedRemaining,
            playMode,
            defenseStrategyMode,
            optimizationObjective,
            dynamicScoring);
    this.latestRecommendation = rec;
    if (telemetryBridge != null) {
      telemetryBridge.publish(snap, rec);
    }
    return rec;
  }

  public TacticalRecommendation getLatestRecommendation() {
    return latestRecommendation;
  }

  /** Feeds optional drivetrain odometry confidence, skid/tilt, and brownout throttle state. */
  public void updateRobotHealth(RobotHealthState health) {
    this.robotHealth = Objects.requireNonNull(health, "health must not be null");
  }

  public RobotHealthState getRobotHealth() {
    return robotHealth;
  }

  public WorldSnapshot getWorldSnapshot() {
    return world.getSnapshot();
  }

  public MatchScoreLedger getLedger() {
    return ledger;
  }

  public ConsoleControlState getConsoleControlState() {
    return consoleControlState;
  }

  /** Programmatically sets a pre-match / live DNS toggle for an alliance station slot. */
  public void setSlotDns(AllianceSlot slot, boolean dns) {
    Objects.requireNonNull(slot, "slot must not be null");
    if (consoleBridge != null) {
      consoleBridge.setSlotDns(slot, dns);
      this.consoleControlState = consoleBridge.getControlState();
    } else {
      this.consoleControlState = consoleControlState.withSlotDns(slot, dns);
    }
  }

  /** Returns true if {@code slot} is currently marked DNS in console strategy state. */
  public boolean isSlotDns(AllianceSlot slot) {
    return consoleControlState.isSlotDns(slot);
  }

  /** Returns true if {@code slot} is currently ACTIVE (participating) in console strategy state. */
  public boolean isSlotParticipating(AllianceSlot slot) {
    return consoleControlState.isSlotParticipating(slot);
  }

  /** Returns true if {@code teamNumber} is currently ACTIVE (participating) in scouting state. */
  public boolean isTeamParticipating(int teamNumber) {
    return scoutingPriors.isTeamParticipating(teamNumber);
  }

  /** Programmatically marks {@code teamNumber} ACTIVE ({@code true}) or DNS ({@code false}). */
  public void setTeamParticipating(int teamNumber, boolean participating) {
    scoutingPriors.setTeamParticipating(teamNumber, participating);
    if (consoleBridge != null && !consoleBridge.isClosed()) {
      consoleBridge.setTeamParticipating(teamNumber, participating);
      this.consoleControlState = consoleBridge.getControlState();
    }
  }

  public ScoutingPriorRegistry getScoutingPriors() {
    return scoutingPriors;
  }

  /** Binds a live tracked opponent ID to a pre-match scouted FRC team number. */
  public boolean bindOpponentTrackToTeam(int trackId, int teamNumber) {
    return scoutingPriors.bindTrackToTeam(trackId, teamNumber);
  }

  public ScoreProjection getScoreProjection(double elapsedMatchSec) {
    return ledger.projectScores(elapsedMatchSec);
  }

  public void resetForMatch() {
    world.reset();
    ledger.reset();
    arbiter.reset();
    dynamicScoring.reset();
    scoutingPriors.clearTrackBindings();
    robotHealth = RobotHealthState.NOMINAL;
    latestRecommendation = TacticalRecommendation.idle(new Pose3d(), "Match reset");
  }
}
