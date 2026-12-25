// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.SplittableRandom;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Test;

/**
 * Checks that the watchdog turns nanoseconds into milliseconds.
 *
 * <p>Each result must lie between two times that the test measures around it. A slow computer makes
 * that range wider, so the test does not depend on speed.
 */
class InitWallTimeWatchdogPropertyTest {
  private static void waitUntil(long nanoTime) {
    while (System.nanoTime() - nanoTime < 0) {
      LockSupport.parkNanos(200_000L);
    }
  }

  private static void assertMillisBetween(long shortestNanos, long longestNanos, double millis) {
    String label = millis + " ms, measured " + shortestNanos + " to " + longestNanos + " ns";
    assertTrue(millis * 1e6 >= shortestNanos - 1.0, label);
    assertTrue(millis * 1e6 <= longestNanos + 1.0, label);
  }

  @Test
  void phasesAndTotalAreInMilliseconds() {
    SplittableRandom random = new SplittableRandom(0x494E4954L);
    for (int trial = 0; trial < 10; trial++) {
      long beforeStart = System.nanoTime();
      InitWallTimeWatchdog watchdog = new InitWallTimeWatchdog(1000.0);
      long afterStart = System.nanoTime();
      waitUntil(afterStart + random.nextLong(1_000_000L, 4_000_000L));

      long beforeFirst = System.nanoTime();
      double first = watchdog.markPhase("first");
      long afterFirst = System.nanoTime();
      assertMillisBetween(beforeFirst - afterStart, afterFirst - beforeStart, first);

      waitUntil(afterFirst + random.nextLong(1_000_000L, 4_000_000L));
      long beforeSecond = System.nanoTime();
      double second = watchdog.markPhase("second");
      double total = watchdog.getTotalElapsedMillis();
      long afterSecond = System.nanoTime();
      assertMillisBetween(beforeSecond - afterFirst, afterSecond - beforeFirst, second);
      assertMillisBetween(beforeSecond - afterStart, afterSecond - beforeStart, total);
    }
  }

  @Test
  void theBudgetIsInMilliseconds() {
    InitWallTimeWatchdog strict = new InitWallTimeWatchdog(1.0);
    long afterStrict = System.nanoTime();
    long beforeGenerous = System.nanoTime();
    InitWallTimeWatchdog generous = new InitWallTimeWatchdog(500.0);
    waitUntil(afterStrict + 3_000_000L);

    assertTrue(strict.isOverBudget(), "3 ms is more than 1 ms");
    boolean generousOver = generous.isOverBudget();
    if (System.nanoTime() - beforeGenerous < 500_000_000L) {
      assertFalse(generousOver, "3 ms is less than 500 ms");
    }
  }
}
