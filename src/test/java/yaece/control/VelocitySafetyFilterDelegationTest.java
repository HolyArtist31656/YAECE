// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.control;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Translation2d;
import yaece.control.CbfSafetyFilter.AgentRole;
import yaece.control.CbfSafetyFilter.BarrierObstacle;
import yaece.control.CbfSafetyFilter.FilterResult;

final class VelocitySafetyFilterDelegationTest {

  @Test
  void supportsExternalSafetyFilterDelegationAndStandaloneFallback() {
    AtomicInteger externalCalls = new AtomicInteger();
    VelocitySafetyFilter externalDelegate =
        (ego, desired, obstacles) -> {
          externalCalls.incrementAndGet();
          return new FilterResult(new Translation2d(1.5, 0.0), true, 0.25, 1);
        };

    BarrierObstacle opp =
        new BarrierObstacle(
            "opp1", new Translation2d(2.0, 0.0), new Translation2d(), 0.9, AgentRole.OPPONENT);
    FilterResult delegated =
        externalDelegate.filter(
            new Translation2d(0.5, 0.0), new Translation2d(3.0, 0.0), List.of(opp));
    assertEquals(1, externalCalls.get());
    assertTrue(delegated.filterActive());
    assertEquals(1.5, delegated.safeVelocityMps().getX(), 1e-6);

    VelocitySafetyFilter fallback = new CbfSafetyFilter(0.8, 4.0);
    FilterResult fallbackRes =
        fallback.filter(new Translation2d(0.5, 0.0), new Translation2d(3.0, 0.0), List.of(opp));
    assertTrue(fallbackRes.safeVelocityMps().getX() <= 3.0);
  }
}
