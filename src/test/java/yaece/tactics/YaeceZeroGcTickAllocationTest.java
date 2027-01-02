// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.console.PlayMode;
import yaece.perception.GamePieceObservation6DoF;
import yaece.perception.RobotAffiliation;
import yaece.perception.RobotObservation;
import yaece.season.AllianceSide;
import yaece.season.MatchPeriod;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;
import yaece.world.WorldSnapshot;

/**
 * WAY-05 allocation-rate and tick-latency harness.
 *
 * <p>All inputs are built before measurement, so the counters see only YAECE (and the WPILib code it
 * calls). A full tick publishes immutable snapshots and recommendations, so it is <em>bounded</em>,
 * not zero-allocation; only the read accessors are asserted to be exactly zero. The byte budgets are
 * regression ceilings for a desktop or CI JVM, not SystemCore measurements. See {@code
 * docs/profiling-systemcore-java25.md} for on-target profiling.
 */
class YaeceZeroGcTickAllocationTest {
  private static final int WARMUP_TICKS = 3_000;
  private static final int MEASURED_TICKS = 1_000; // 20 s at 50 Hz
  private static final int TOTAL_TICKS = WARMUP_TICKS + MEASURED_TICKS;
  private static final double START_SEC = 10.0;
  private static final double PERIOD_SEC = 0.02;

  private static final long ENGINE_BUDGET_BYTES_PER_TICK = 64L * 1024L;
  private static final long WORLD_BUDGET_BYTES_PER_TICK = 24L * 1024L;
  private static final long LOOP_PERIOD_NANOS = 20_000_000L;
  private static final long MEDIAN_LATENCY_BUDGET_NANOS = LOOP_PERIOD_NANOS / 4;

  private static final int PIECE_COUNT = 3;
  private static final int ROBOT_COUNT = 2;

  private static final Pose3d EGO_POSE = pose(4.27, 0.035, 0.0);

  /** Pre-built sensor frames so that the harness itself allocates nothing while measuring. */
  private record Inputs(
      List<List<GamePieceObservation6DoF>> pieces, List<List<RobotObservation>> robots) {

    static Inputs create() {
      Pose3d cylinder = pose(5.0, 2.5, 0.06);
      Pose3d sphereNear = pose(2.27, 1.8, 0.12);
      Pose3d sphereFar = pose(1.5, -2.0, 0.12);
      Pose3d opponent = pose(-2.73, -0.965, 0.0);
      Pose3d ally = pose(-1.0, 2.5, 0.0);

      List<List<GamePieceObservation6DoF>> pieces = new ArrayList<>(TOTAL_TICKS);
      List<List<RobotObservation>> robots = new ArrayList<>(TOTAL_TICKS);
      for (int i = 0; i < TOTAL_TICKS; i++) {
        double t = timeOf(i);
        pieces.add(
            List.of(
                GamePieceObservation6DoF.field6DoF(0, cylinder, 0.95, t),
                GamePieceObservation6DoF.field6DoF(1, sphereNear, 0.95, t),
                GamePieceObservation6DoF.field6DoF(1, sphereFar, 0.95, t)));
        robots.add(
            List.of(
                RobotObservation.fieldRobot(opponent, RobotAffiliation.OPPONENT, 0.9, t),
                RobotObservation.fieldRobot(ally, RobotAffiliation.ALLY, 0.9, t)));
      }
      return new Inputs(pieces, robots);
    }
  }

  @Test
  void offenseEngineTickStaysWithinAllocationAndLatencyBudget() {
    assertEngineTickBounded(
        "engine-offense", PlayMode.OFFENSE, RobotInventoryState.holding("cylinder_core"));
  }

  @Test
  void defenseEngineTickStaysWithinAllocationAndLatencyBudget() {
    assertEngineTickBounded("engine-defense", PlayMode.DEFENSE, RobotInventoryState.empty());
  }

  @Test
  void worldModelTickStaysWithinAllocationAndLatencyBudget() {
    com.sun.management.ThreadMXBean bean = allocationBean();
    FieldWorldModel world = new FieldWorldModel(season(), 0.45);
    Inputs inputs = Inputs.create();

    runAndAssert(
        "world-model",
        bean,
        WORLD_BUDGET_BYTES_PER_TICK,
        i -> {
          world.updateEgoPose(EGO_POSE, timeOf(i));
          world.addGamePieceObservations(inputs.pieces().get(i));
          world.addRobotObservations(inputs.robots().get(i));
          world.step(timeOf(i));
        });

    assertTracksAlive(world.getSnapshot());
  }

  @Test
  void steadyStateReadAccessorsAllocateNothing() {
    com.sun.management.ThreadMXBean bean = allocationBean();
    YaeceEngine engine = YaeceEngine.builder(season()).withAlliance(AllianceSide.BLUE).build();
    engine.updateEgoPose(EGO_POSE, START_SEC);
    engine.updateAndEvaluate(START_SEC, RobotInventoryState.empty(), MatchPeriod.TELEOP, 120.0);

    assertEquals(4 * WARMUP_TICKS, readAccessors(engine, WARMUP_TICKS));

    long before = bean.getCurrentThreadAllocatedBytes();
    int observed = readAccessors(engine, MEASURED_TICKS);
    long allocated = bean.getCurrentThreadAllocatedBytes() - before;

    assertEquals(4 * MEASURED_TICKS, observed);
    assertEquals(0L, allocated, "Read accessors allocated bytes: " + allocated);
  }

  private static int readAccessors(YaeceEngine engine, int iterations) {
    int nonNull = 0;
    for (int i = 0; i < iterations; i++) {
      nonNull += engine.getLatestRecommendation() != null ? 1 : 0;
      nonNull += engine.getWorldSnapshot() != null ? 1 : 0;
      nonNull += engine.getRobotHealth() != null ? 1 : 0;
      nonNull += engine.getConsoleControlState() != null ? 1 : 0;
    }
    return nonNull;
  }

  private static void assertEngineTickBounded(
      String label, PlayMode mode, RobotInventoryState inventory) {
    com.sun.management.ThreadMXBean bean = allocationBean();
    YaeceEngine engine = YaeceEngine.builder(season()).withAlliance(AllianceSide.BLUE).build();
    engine.setPlayMode(mode);
    Inputs inputs = Inputs.create();

    runAndAssert(
        label,
        bean,
        ENGINE_BUDGET_BYTES_PER_TICK,
        i -> {
          double t = timeOf(i);
          engine.updateEgoPose(EGO_POSE, t);
          engine.feedGamePieces(inputs.pieces().get(i));
          engine.feedRobots(inputs.robots().get(i));
          engine.updateAndEvaluate(t, inventory, MatchPeriod.TELEOP, 120.0);
        });

    // Guard against a vacuous pass: the measured ticks must have done real tactical work.
    assertTracksAlive(engine.getWorldSnapshot());
    EncounterIntent intent = engine.getLatestRecommendation().intent();
    if (mode == PlayMode.DEFENSE) {
      assertEquals(EncounterIntent.DEFEND_INTERCEPT, intent);
    } else {
      assertTrue(intent != EncounterIntent.IDLE, "Offense scenario produced no target");
    }
  }

  private static void runAndAssert(
      String label,
      com.sun.management.ThreadMXBean bean,
      long budgetBytesPerTick,
      IntConsumer tick) {
    long[] bytes = new long[MEASURED_TICKS];
    long[] nanos = new long[MEASURED_TICKS];

    for (int i = 0; i < WARMUP_TICKS; i++) {
      tick.accept(i);
    }
    for (int n = 0; n < MEASURED_TICKS; n++) {
      long bytesBefore = bean.getCurrentThreadAllocatedBytes();
      long nanosBefore = System.nanoTime();
      tick.accept(WARMUP_TICKS + n);
      nanos[n] = System.nanoTime() - nanosBefore;
      bytes[n] = bean.getCurrentThreadAllocatedBytes() - bytesBefore;
    }

    long firstHalfMean = mean(bytes, 0, MEASURED_TICKS / 2);
    long secondHalfMean = mean(bytes, MEASURED_TICKS / 2, MEASURED_TICKS);
    long meanBytes = mean(bytes, 0, MEASURED_TICKS);
    Arrays.sort(bytes);
    Arrays.sort(nanos);
    long p99Bytes = bytes[MEASURED_TICKS * 99 / 100];
    long medianNanos = nanos[MEASURED_TICKS / 2];
    long p99Nanos = nanos[MEASURED_TICKS * 99 / 100];

    String report =
        String.format(
            Locale.ROOT,
            "WAY-05 %s: mean=%d B/tick, p99=%d B/tick, rate@50Hz=%.1f KiB/s,"
                + " median=%.1f us, p99=%.1f us",
            label,
            meanBytes,
            p99Bytes,
            meanBytes * 50.0 / 1024.0,
            medianNanos / 1e3,
            p99Nanos / 1e3);
    System.out.println(report);

    assertTrue(meanBytes > 0L, "Allocation counter did not advance. " + report);
    assertTrue(p99Bytes <= budgetBytesPerTick, "Allocation budget exceeded. " + report);
    // Steady state: per-tick allocation must not grow as the run gets longer.
    assertTrue(
        secondHalfMean <= firstHalfMean + firstHalfMean / 4 + 1024L,
        "Allocation grew from " + firstHalfMean + " to " + secondHalfMean + " B/tick. " + report);
    assertTrue(medianNanos <= MEDIAN_LATENCY_BUDGET_NANOS, "Median tick too slow. " + report);
    assertTrue(p99Nanos <= LOOP_PERIOD_NANOS, "p99 tick overran the 50 Hz period. " + report);
  }

  private static long mean(long[] values, int from, int to) {
    long sum = 0L;
    for (int i = from; i < to; i++) {
      sum += values[i];
    }
    return sum / (to - from);
  }

  private static void assertTracksAlive(WorldSnapshot snapshot) {
    assertEquals(PIECE_COUNT, snapshot.gamePieces().size());
    assertEquals(ROBOT_COUNT, snapshot.robots().size());
    assertEquals(timeOf(TOTAL_TICKS - 1), snapshot.timestampSec(), 1e-9);
  }

  private static com.sun.management.ThreadMXBean allocationBean() {
    java.lang.management.ThreadMXBean platformBean = ManagementFactory.getThreadMXBean();
    assumeTrue(platformBean instanceof com.sun.management.ThreadMXBean);
    com.sun.management.ThreadMXBean bean = (com.sun.management.ThreadMXBean) platformBean;
    assumeTrue(bean.isThreadAllocatedMemorySupported());
    bean.setThreadAllocatedMemoryEnabled(true);
    return bean;
  }

  private static SeasonConfig season() {
    return SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
  }

  private static double timeOf(int tick) {
    return START_SEC + tick * PERIOD_SEC;
  }

  private static Pose3d pose(double x, double y, double z) {
    return new Pose3d(new Translation3d(x, y, z), new Rotation3d());
  }
}
