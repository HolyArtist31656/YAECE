// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import java.util.Arrays;
import java.util.Objects;

/**
 * Audits command lifecycles ({@code IDLE -> INITIALIZED -> RUNNING -> ENDED/INTERRUPTED}), reports
 * interrupted commands whose {@code onCancel} cleanup never ran, and suppresses duplicate trigger
 * fires within one robot tick.
 *
 * <p>All storage is allocated by the constructor and {@link #register}. Every other method is
 * allocation-free, so the tracker can run in the robot loop. It only observes: it never schedules
 * or cancels a command.
 *
 * <p>Call {@link #beginTick()} once per robot loop, before {@code Scheduler.run()}. The {@code
 * mark} methods correspond to Commands v3 as follows:
 *
 * <ul>
 *   <li>{@code SchedulerEvent.Scheduled}: {@link #markInitialized}
 *   <li>{@code SchedulerEvent.Mounted}: {@link #markRunning}
 *   <li>{@code SchedulerEvent.Completed}: {@link #markEnded}
 *   <li>{@code SchedulerEvent.Interrupted} and {@code SchedulerEvent.Canceled}: {@link
 *       #markInterrupted}
 *   <li>The command's own {@code whenCanceled(...)} callback: {@link #markCleanedUp}
 * </ul>
 *
 * <p>The scheduler runs {@code onCancel} before it emits {@code Canceled} but after it emits {@code
 * Interrupted}, so cleanup is accepted on either side of the interruption. It is overdue once the
 * next tick begins or the command is initialized again.
 *
 * <p>Not thread-safe. Use it from the robot loop thread only.
 */
public final class CommandLifecycleAuditTracker {
  /** Lifecycle state of one tracked command. */
  public enum State {
    /** Never initialized since registration or {@link #reset()}. */
    IDLE,
    /** Scheduled, but its body has not run yet. */
    INITIALIZED,
    /** Its body has run at least once. */
    RUNNING,
    /** Finished on its own. */
    ENDED,
    /** Canceled or interrupted before it finished. */
    INTERRUPTED
  }

  private static final long NEVER_FIRED = -1L;

  private final String[] names;
  private final boolean[] requiresCleanup;
  private final State[] states;
  private final boolean[] cleanupRan;
  private final boolean[] cleanupPending;
  private final int[] missedCleanups;
  private final long[] lastFiredTick;

  private int size;
  private long tick;
  private int totalMissedCleanups;
  private int invalidTransitions;
  private int suppressedTriggers;

  /**
   * Allocates storage for a fixed number of commands.
   *
   * @param capacity Maximum number of commands that can be registered. Must be positive.
   */
  public CommandLifecycleAuditTracker(int capacity) {
    if (capacity <= 0) {
      throw new IllegalArgumentException("capacity must be positive.");
    }
    names = new String[capacity];
    requiresCleanup = new boolean[capacity];
    states = new State[capacity];
    cleanupRan = new boolean[capacity];
    cleanupPending = new boolean[capacity];
    missedCleanups = new int[capacity];
    lastFiredTick = new long[capacity];
    Arrays.fill(states, State.IDLE);
    Arrays.fill(lastFiredTick, NEVER_FIRED);
  }

  /**
   * Registers a command during robot startup.
   *
   * @param name Unique command name.
   * @param needsCleanup {@code true} if the command must run {@code onCancel} when interrupted.
   * @return Id to pass to every other method.
   * @throws IllegalArgumentException if the name is already registered.
   * @throws IllegalStateException if the tracker is full.
   */
  public int register(String name, boolean needsCleanup) {
    Objects.requireNonNull(name, "name");
    for (int i = 0; i < size; i++) {
      if (names[i].equals(name)) {
        throw new IllegalArgumentException("Command is already registered: " + name);
      }
    }
    if (size == names.length) {
      throw new IllegalStateException("Tracker is full (capacity " + names.length + ").");
    }
    names[size] = name;
    requiresCleanup[size] = needsCleanup;
    return size++;
  }

  /**
   * Starts a new robot tick and audits interruptions from the previous one.
   *
   * @return Number of missing cleanups found by this call.
   */
  public int beginTick() {
    tick++;
    int missed = 0;
    for (int i = 0; i < size; i++) {
      if (recordMissedCleanup(i)) {
        missed++;
      }
    }
    return missed;
  }

  /**
   * Records that the command was scheduled. Valid from every state except {@code INITIALIZED} and
   * {@code RUNNING}. A cleanup still pending from the previous run is counted as missed.
   *
   * @return {@code false} if the transition is invalid; the state is then unchanged.
   */
  public boolean markInitialized(int id) {
    State state = getState(id);
    if (state == State.INITIALIZED || state == State.RUNNING) {
      return rejectTransition();
    }
    recordMissedCleanup(id);
    cleanupRan[id] = false;
    states[id] = State.INITIALIZED;
    return true;
  }

  /**
   * Records that the command body ran. Call it on every tick that the command runs.
   *
   * @return {@code false} if the command is not initialized or running; the state is then
   *     unchanged.
   */
  public boolean markRunning(int id) {
    State state = getState(id);
    if (state != State.INITIALIZED && state != State.RUNNING) {
      return rejectTransition();
    }
    states[id] = State.RUNNING;
    return true;
  }

  /**
   * Records that the command finished on its own.
   *
   * @return {@code false} if the command is not running, or if its cancellation cleanup already
   *     ran; the state is then unchanged.
   */
  public boolean markEnded(int id) {
    if (getState(id) != State.RUNNING || cleanupRan[id]) {
      return rejectTransition();
    }
    states[id] = State.ENDED;
    return true;
  }

  /**
   * Records that the command was interrupted or canceled. A repeated call for the same interruption
   * is accepted and changes nothing, because Commands v3 emits both {@code Interrupted} and {@code
   * Canceled} when one command evicts another.
   *
   * <p>Cleanup is only expected if the command body ran: Commands v3 does not call {@code onCancel}
   * for a command that is canceled while still queued.
   *
   * @return {@code false} if the command was not active; the state is then unchanged.
   */
  public boolean markInterrupted(int id) {
    State state = getState(id);
    if (state == State.INTERRUPTED) {
      return true;
    }
    if (state != State.INITIALIZED && state != State.RUNNING) {
      return rejectTransition();
    }
    cleanupPending[id] = state == State.RUNNING && requiresCleanup[id] && !cleanupRan[id];
    states[id] = State.INTERRUPTED;
    return true;
  }

  /**
   * Records that the command's {@code onCancel} cleanup ran. Call it from {@code
   * whenCanceled(...)}, before or after {@link #markInterrupted}. Cleanup that arrives after it was
   * counted as missed does not undo that count.
   *
   * @return {@code false} if the command is idle or ended, where no cancellation cleanup belongs.
   */
  public boolean markCleanedUp(int id) {
    State state = getState(id);
    if (state == State.IDLE || state == State.ENDED) {
      return rejectTransition();
    }
    cleanupRan[id] = true;
    cleanupPending[id] = false;
    return true;
  }

  /**
   * Accepts at most one trigger fire per command per tick. Gate the trigger's action with this
   * call, so a binding duplicated by a disable/re-enable cycle cannot fire twice.
   *
   * @return {@code true} for the first fire in this tick; {@code false} for a duplicate.
   */
  public boolean tryFireTrigger(int id) {
    Objects.checkIndex(id, size);
    if (lastFiredTick[id] == tick) {
      suppressedTriggers++;
      return false;
    }
    lastFiredTick[id] = tick;
    return true;
  }

  /**
   * Returns every command to {@code IDLE} and clears all counters. Registrations stay. Trigger
   * fires also stay recorded, so a reset during re-enable does not let a duplicate through in the
   * same tick.
   */
  public void reset() {
    for (int i = 0; i < size; i++) {
      states[i] = State.IDLE;
      cleanupRan[i] = false;
      cleanupPending[i] = false;
      missedCleanups[i] = 0;
    }
    totalMissedCleanups = 0;
    invalidTransitions = 0;
    suppressedTriggers = 0;
  }

  public State getState(int id) {
    Objects.checkIndex(id, size);
    return states[id];
  }

  public String getName(int id) {
    Objects.checkIndex(id, size);
    return names[id];
  }

  /** Returns whether the command was interrupted and its cleanup has neither run nor expired. */
  public boolean isCleanupPending(int id) {
    Objects.checkIndex(id, size);
    return cleanupPending[id];
  }

  public int getMissedCleanupCount(int id) {
    Objects.checkIndex(id, size);
    return missedCleanups[id];
  }

  public int getTotalMissedCleanupCount() {
    return totalMissedCleanups;
  }

  public int getInvalidTransitionCount() {
    return invalidTransitions;
  }

  public int getSuppressedTriggerCount() {
    return suppressedTriggers;
  }

  private boolean recordMissedCleanup(int id) {
    if (!cleanupPending[id]) {
      return false;
    }
    cleanupPending[id] = false;
    missedCleanups[id]++;
    totalMissedCleanups++;
    return true;
  }

  private boolean rejectTransition() {
    invalidTransitions++;
    return false;
  }
}
