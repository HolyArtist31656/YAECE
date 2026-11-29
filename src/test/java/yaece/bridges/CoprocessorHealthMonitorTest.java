// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CoprocessorHealthMonitorTest {

  @Test
  void acceptsFreshInOrderFramesAndTracksPacketDrops() {
    CoprocessorLinkWatchdog watchdog = new CoprocessorLinkWatchdog(0.25, 0.20);
    CoprocessorHealthMonitor monitor = new CoprocessorHealthMonitor(watchdog, 0.15, 0.02);

    CoprocessorHealthMonitor.HealthSnapshot s1 = monitor.evaluateFrame(1L, 1.00, 1.02);
    assertTrue(s1.frameAccepted());
    assertEquals(0.02, s1.clockSkewSec(), 1e-6);
    assertEquals(0L, s1.droppedCount());

    CoprocessorHealthMonitor.HealthSnapshot s2 = monitor.evaluateFrame(2L, 1.04, 1.06);
    assertTrue(s2.frameAccepted());
    assertEquals(2L, monitor.getAcceptedFrames());
    assertEquals(0L, monitor.getRejectedFrames());

    CoprocessorHealthMonitor.HealthSnapshot s5 = monitor.evaluateFrame(5L, 1.10, 1.12);
    assertTrue(s5.frameAccepted());
    assertEquals(2L, s5.droppedCount());
    assertTrue(s5.packetLossRatio() > 0.0);
  }

  @Test
  void rejectsStaleFutureAndNonFiniteTimestampsWithoutThrowing() {
    CoprocessorLinkWatchdog watchdog = new CoprocessorLinkWatchdog(0.25, 0.20);
    CoprocessorHealthMonitor monitor = new CoprocessorHealthMonitor(watchdog, 0.15, 0.02);

    CoprocessorHealthMonitor.HealthSnapshot stale = monitor.evaluateFrame(1L, 1.00, 1.50);
    assertFalse(stale.frameAccepted());
    assertTrue(stale.rejectionReason().contains("stale"));

    CoprocessorHealthMonitor.HealthSnapshot future = monitor.evaluateFrame(2L, 2.10, 2.00);
    assertFalse(future.frameAccepted());
    assertTrue(future.rejectionReason().contains("future"));

    CoprocessorHealthMonitor.HealthSnapshot nanFrame = monitor.evaluateFrame(3L, Double.NaN, 2.05);
    assertFalse(nanFrame.frameAccepted());
    assertEquals(3L, monitor.getRejectedFrames());
  }

  @Test
  void pollWithoutFrameReflectsWatchdogTimeoutTransition() {
    CoprocessorLinkWatchdog watchdog = new CoprocessorLinkWatchdog(0.20, 0.25);
    CoprocessorHealthMonitor monitor = new CoprocessorHealthMonitor(watchdog, 0.15, 0.02);

    CoprocessorHealthMonitor.HealthSnapshot active = monitor.evaluateFrame(1L, 5.00, 5.02);
    assertTrue(active.frameAccepted());

    CoprocessorHealthMonitor.HealthSnapshot timedOut = monitor.pollWithoutFrame(5.50);
    assertFalse(timedOut.frameAccepted());
    assertNotEquals(active.linkState(), timedOut.linkState());
  }

  @Test
  void constructorRejectsInvalidThresholds() {
    CoprocessorLinkWatchdog watchdog = new CoprocessorLinkWatchdog(0.25, 0.20);
    assertThrows(NullPointerException.class, () -> new CoprocessorHealthMonitor(null, 0.15, 0.02));
    assertThrows(
        IllegalArgumentException.class, () -> new CoprocessorHealthMonitor(watchdog, 0.0, 0.02));
    assertThrows(
        IllegalArgumentException.class, () -> new CoprocessorHealthMonitor(watchdog, 0.15, -0.01));
  }
}
