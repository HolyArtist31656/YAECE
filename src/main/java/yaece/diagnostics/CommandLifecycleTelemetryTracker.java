// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.diagnostics;

import java.util.Arrays;
import java.util.Objects;

/**
 * Pre-allocated fixed-slot command lifecycle telemetry tracker for 50 Hz (20 ms) and 100 Hz (10 ms)
 * SystemCore robot loops.
 *
 * <p>Records per-command {@code scheduled}, {@code interrupted}, {@code completed}, and {@code
 * loop-overrun} counts plus execution duration telemetry in parallel primitive arrays allocated
 * once at construction. Register command names during robot initialization via {@link
 * #registerCommand(String)}; every steady-state recording and query method executes with zero heap
 * allocation.
 *
 * <p><b>Timebase contract:</b> {@code *Nanos} methods take monotonic nanosecond timestamps or
 * durations (matching {@code RobotController.getTime()} or {@code System.nanoTime()}); {@code
 * *Seconds} methods take finite non-negative durations in seconds (matching {@code
 * Timer.getTimestamp()} deltas).
 *
 * <p><b>Commands v3 integration:</b> Wire {@link #recordScheduled(int)}, {@link
 * #recordCompleted(int)}, and {@link #recordInterrupted(int)} from Commands v3 lifecycle hooks
 * ({@code .whenCanceled(...)} / {@code onExit} or scheduler listeners) without using Java {@code
 * finally}.
 *
 * <p>Not thread-safe. Call all methods from the robot loop thread.
 */
public final class CommandLifecycleTelemetryTracker {

  /** Standard 50 Hz FRC robot loop budget (20 ms) in nanoseconds. */
  public static final long LOOP_BUDGET_50HZ_NANOS = 20_000_000L;

  /** High-rate 100 Hz robot loop budget (10 ms) in nanoseconds. */
  public static final long LOOP_BUDGET_100HZ_NANOS = 10_000_000L;

  /** Maximum number of pre-allocated command slots allowed in one tracker. */
  public static final int MAX_COMMANDS_LIMIT = 1_024;

  private static final long NO_TIMESTAMP = -1L;
  private static final double NANOS_PER_SECOND = 1_000_000_000.0;
  private static final double MAX_CONVERTIBLE_SECONDS = Long.MAX_VALUE / NANOS_PER_SECOND;

  private final long loopBudgetNanos;
  private final String[] names;
  private final long[] scheduledCounts;
  private final long[] interruptedCounts;
  private final long[] completedCounts;
  private final long[] loopOverrunCounts;
  private final long[] executionCounts;
  private final long[] totalExecutionNanos;
  private final long[] lastExecutionNanos;
  private final long[] maxExecutionNanos;
  private final boolean[] active;
  private final long[] activeStartNanos;

  private int registeredCount;
  private long totalScheduledCount;
  private long totalInterruptedCount;
  private long totalCompletedCount;
  private long totalLoopOverrunCount;
  private long unknownCommandEventCount;
  private long invalidDurationCount;

  /**
   * Creates a fixed-slot tracker with an explicit loop overrun budget in nanoseconds.
   *
   * @param maxCommands pre-allocated command slot capacity in {@code [1, 1024]}
   * @param loopBudgetNanos loop execution budget in nanoseconds; durations strictly greater than
   *     this threshold count as loop overruns
   */
  public CommandLifecycleTelemetryTracker(int maxCommands, long loopBudgetNanos) {
    if (maxCommands < 1 || maxCommands > MAX_COMMANDS_LIMIT) {
      throw new IllegalArgumentException("maxCommands must be in [1, " + MAX_COMMANDS_LIMIT + "]");
    }
    if (loopBudgetNanos <= 0L) {
      throw new IllegalArgumentException("loopBudgetNanos must be positive");
    }
    this.loopBudgetNanos = loopBudgetNanos;
    this.names = new String[maxCommands];
    this.scheduledCounts = new long[maxCommands];
    this.interruptedCounts = new long[maxCommands];
    this.completedCounts = new long[maxCommands];
    this.loopOverrunCounts = new long[maxCommands];
    this.executionCounts = new long[maxCommands];
    this.totalExecutionNanos = new long[maxCommands];
    this.lastExecutionNanos = new long[maxCommands];
    this.maxExecutionNanos = new long[maxCommands];
    this.active = new boolean[maxCommands];
    this.activeStartNanos = new long[maxCommands];
    Arrays.fill(activeStartNanos, NO_TIMESTAMP);
  }

  /** Creates a fixed-slot tracker configured for the standard 50 Hz (20 ms) robot loop. */
  public static CommandLifecycleTelemetryTracker for50Hz(int maxCommands) {
    return new CommandLifecycleTelemetryTracker(maxCommands, LOOP_BUDGET_50HZ_NANOS);
  }

  /** Creates a fixed-slot tracker configured for a 100 Hz (10 ms) robot loop. */
  public static CommandLifecycleTelemetryTracker for100Hz(int maxCommands) {
    return new CommandLifecycleTelemetryTracker(maxCommands, LOOP_BUDGET_100HZ_NANOS);
  }

  /**
   * Registers a named command into the next pre-allocated slot during robot initialization.
   *
   * @param name unique non-blank command name
   * @return fixed slot ID in {@code [0, maxCommands - 1]}
   * @throws NullPointerException if {@code name} is null
   * @throws IllegalArgumentException if {@code name} is blank or already registered
   * @throws IllegalStateException if all pre-allocated slots are occupied
   */
  public int registerCommand(String name) {
    Objects.requireNonNull(name, "name must not be null");
    if (name.isBlank()) {
      throw new IllegalArgumentException("name must not be blank");
    }
    for (int i = 0; i < registeredCount; i++) {
      if (names[i].equals(name)) {
        throw new IllegalArgumentException("Command already registered: " + name);
      }
    }
    if (registeredCount == names.length) {
      throw new IllegalStateException("Command telemetry tracker is full (" + names.length + ")");
    }
    int slotId = registeredCount++;
    names[slotId] = name;
    clearSlotData(slotId);
    return slotId;
  }

  /**
   * Looks up a registered command's slot ID with zero heap allocation.
   *
   * @param name command name
   * @return slot ID in {@code [0, registeredCount - 1]}, or {@code -1} if null or unregistered
   */
  public int findSlot(String name) {
    if (name == null) {
      return -1;
    }
    for (int i = 0; i < registeredCount; i++) {
      if (names[i].equals(name)) {
        return i;
      }
    }
    return -1;
  }

  /** Records that the command at {@code slotId} was scheduled. Zero heap allocation. */
  public void recordScheduled(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    scheduledCounts[slotId]++;
    totalScheduledCount++;
    active[slotId] = true;
  }

  /**
   * Records that the named command was scheduled. Returns {@code false} and increments {@link
   * #getUnknownCommandEventCount()} if {@code name} is null or unregistered. Zero heap allocation.
   */
  public boolean recordScheduled(String name) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    recordScheduled(slotId);
    return true;
  }

  /** Records that the command at {@code slotId} was interrupted or canceled. Zero allocation. */
  public void recordInterrupted(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    interruptedCounts[slotId]++;
    totalInterruptedCount++;
    active[slotId] = false;
    activeStartNanos[slotId] = NO_TIMESTAMP;
  }

  /**
   * Records that the named command was interrupted or canceled. Returns {@code false} if {@code
   * name} is null or unregistered. Zero heap allocation.
   */
  public boolean recordInterrupted(String name) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    recordInterrupted(slotId);
    return true;
  }

  /** Records that the command at {@code slotId} completed normally. Zero heap allocation. */
  public void recordCompleted(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    completedCounts[slotId]++;
    totalCompletedCount++;
    active[slotId] = false;
    activeStartNanos[slotId] = NO_TIMESTAMP;
  }

  /**
   * Records that the named command completed normally. Returns {@code false} if {@code name} is
   * null or unregistered. Zero heap allocation.
   */
  public boolean recordCompleted(String name) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    recordCompleted(slotId);
    return true;
  }

  /**
   * Explicitly records a loop overrun for {@code slotId} (for callers measuring loop budgets
   * externally). Zero heap allocation.
   */
  public void recordLoopOverrun(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    loopOverrunCounts[slotId]++;
    totalLoopOverrunCount++;
  }

  /**
   * Explicitly records a loop overrun for the named command. Returns {@code false} if {@code name}
   * is null or unregistered. Zero heap allocation.
   */
  public boolean recordLoopOverrun(String name) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    recordLoopOverrun(slotId);
    return true;
  }

  /**
   * Records one execution duration in nanoseconds for {@code slotId}. Durations strictly greater
   * than {@link #getLoopBudgetNanos()} increment the command's loop-overrun counter. Negative
   * durations fail closed, increment {@link #getInvalidDurationCount()}, and return {@code false}.
   * Zero heap allocation.
   *
   * @param slotId registered command slot ID
   * @param durationNanos non-negative execution time in nanoseconds
   * @return {@code true} if the sample was accepted
   */
  public boolean recordExecutionNanos(int slotId, long durationNanos) {
    Objects.checkIndex(slotId, registeredCount);
    if (durationNanos < 0L) {
      invalidDurationCount++;
      return false;
    }
    executionCounts[slotId]++;
    lastExecutionNanos[slotId] = durationNanos;
    totalExecutionNanos[slotId] = saturatingAdd(totalExecutionNanos[slotId], durationNanos);
    if (durationNanos > maxExecutionNanos[slotId]) {
      maxExecutionNanos[slotId] = durationNanos;
    }
    if (durationNanos > loopBudgetNanos) {
      loopOverrunCounts[slotId]++;
      totalLoopOverrunCount++;
    }
    return true;
  }

  /**
   * Records one execution duration in nanoseconds for the named command. Returns {@code false} if
   * the name is unregistered or {@code durationNanos} is negative. Zero heap allocation.
   */
  public boolean recordExecutionNanos(String name, long durationNanos) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    return recordExecutionNanos(slotId, durationNanos);
  }

  /**
   * Records one execution duration in seconds (for example, a {@code Timer.getTimestamp()} delta).
   * Rejects NaN, infinite, negative, or overflowing durations fail-closed. Zero heap allocation.
   */
  public boolean recordExecutionSeconds(int slotId, double durationSec) {
    Objects.checkIndex(slotId, registeredCount);
    if (!Double.isFinite(durationSec)
        || durationSec < 0.0
        || durationSec >= MAX_CONVERTIBLE_SECONDS) {
      invalidDurationCount++;
      return false;
    }
    long durationNanos = Math.round(durationSec * NANOS_PER_SECOND);
    return recordExecutionNanos(slotId, durationNanos);
  }

  /**
   * Records one execution duration in seconds for the named command. Zero heap allocation.
   */
  public boolean recordExecutionSeconds(String name, double durationSec) {
    int slotId = findSlot(name);
    if (slotId < 0) {
      unknownCommandEventCount++;
      return false;
    }
    return recordExecutionSeconds(slotId, durationSec);
  }

  /**
   * Marks the start of a command execution slice at monotonic timestamp {@code startNanos}. Rejects
   * negative timestamps fail-closed. Zero heap allocation.
   */
  public boolean beginExecution(int slotId, long startNanos) {
    Objects.checkIndex(slotId, registeredCount);
    if (startNanos < 0L) {
      invalidDurationCount++;
      return false;
    }
    activeStartNanos[slotId] = startNanos;
    return true;
  }

  /**
   * Marks the end of a command execution slice at monotonic timestamp {@code endNanos} and records
   * {@code endNanos - startNanos}. Rejects missing start timestamps or backwards clocks fail-closed
   * without corrupting stats. Zero heap allocation.
   */
  public boolean endExecution(int slotId, long endNanos) {
    Objects.checkIndex(slotId, registeredCount);
    long startNanos = activeStartNanos[slotId];
    activeStartNanos[slotId] = NO_TIMESTAMP;
    if (startNanos == NO_TIMESTAMP || endNanos < startNanos) {
      invalidDurationCount++;
      return false;
    }
    return recordExecutionNanos(slotId, endNanos - startNanos);
  }

  /**
   * Resets counters and timings for a single slot while keeping its command name registered. Zero
   * heap allocation.
   */
  public void resetSlot(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    totalScheduledCount -= scheduledCounts[slotId];
    totalInterruptedCount -= interruptedCounts[slotId];
    totalCompletedCount -= completedCounts[slotId];
    totalLoopOverrunCount -= loopOverrunCounts[slotId];
    clearSlotData(slotId);
  }

  /**
   * Clears all counters, timings, and active flags while preserving registered command slots. Zero
   * heap allocation.
   */
  public void resetCounters() {
    for (int i = 0; i < registeredCount; i++) {
      clearSlotData(i);
    }
    totalScheduledCount = 0L;
    totalInterruptedCount = 0L;
    totalCompletedCount = 0L;
    totalLoopOverrunCount = 0L;
    unknownCommandEventCount = 0L;
    invalidDurationCount = 0L;
  }

  public int getCapacity() {
    return names.length;
  }

  public int getRegisteredCount() {
    return registeredCount;
  }

  public long getLoopBudgetNanos() {
    return loopBudgetNanos;
  }

  public String getCommandName(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return names[slotId];
  }

  public long getScheduledCount(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return scheduledCounts[slotId];
  }

  public long getInterruptedCount(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return interruptedCounts[slotId];
  }

  public long getCompletedCount(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return completedCounts[slotId];
  }

  public long getLoopOverrunCount(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return loopOverrunCounts[slotId];
  }

  public long getExecutionCount(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return executionCounts[slotId];
  }

  public long getLastExecutionNanos(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return lastExecutionNanos[slotId];
  }

  public long getMaxExecutionNanos(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return maxExecutionNanos[slotId];
  }

  /**
   * Returns mean execution duration in nanoseconds for {@code slotId}, or {@code 0.0} when no
   * execution samples have been recorded.
   */
  public double getMeanExecutionNanos(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    long count = executionCounts[slotId];
    return count == 0L ? 0.0 : (double) totalExecutionNanos[slotId] / count;
  }

  public boolean isActive(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    return active[slotId];
  }

  /**
   * Returns the fraction of terminal command outcomes that ended via interruption in {@code [0.0,
   * 1.0]}, or {@code 0.0} before any command has completed or been interrupted.
   */
  public double getInterruptionRate(int slotId) {
    Objects.checkIndex(slotId, registeredCount);
    long interrupted = interruptedCounts[slotId];
    long terminal = saturatingAdd(completedCounts[slotId], interrupted);
    return terminal == 0L ? 0.0 : (double) interrupted / terminal;
  }

  /** Returns the number of currently active commands across all registered slots. Zero alloc. */
  public int getActiveCommandCount() {
    int count = 0;
    for (int i = 0; i < registeredCount; i++) {
      if (active[i]) {
        count++;
      }
    }
    return count;
  }

  public long getTotalScheduledCount() {
    return totalScheduledCount;
  }

  public long getTotalInterruptedCount() {
    return totalInterruptedCount;
  }

  public long getTotalCompletedCount() {
    return totalCompletedCount;
  }

  public long getTotalLoopOverrunCount() {
    return totalLoopOverrunCount;
  }

  public long getUnknownCommandEventCount() {
    return unknownCommandEventCount;
  }

  public long getInvalidDurationCount() {
    return invalidDurationCount;
  }

  private void clearSlotData(int slotId) {
    scheduledCounts[slotId] = 0L;
    interruptedCounts[slotId] = 0L;
    completedCounts[slotId] = 0L;
    loopOverrunCounts[slotId] = 0L;
    executionCounts[slotId] = 0L;
    totalExecutionNanos[slotId] = 0L;
    lastExecutionNanos[slotId] = 0L;
    maxExecutionNanos[slotId] = 0L;
    active[slotId] = false;
    activeStartNanos[slotId] = NO_TIMESTAMP;
  }

  private static long saturatingAdd(long a, long b) {
    long sum = a + b;
    if (((a ^ sum) & (b ^ sum)) < 0L) {
      return Long.MAX_VALUE;
    }
    return sum;
  }
}
