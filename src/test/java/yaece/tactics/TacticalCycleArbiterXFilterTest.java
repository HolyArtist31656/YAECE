// Copyright (c) 2026 Nathan Moe / FRC Team 2181 GEARS
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.tactics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Translation2d;

class TacticalCycleArbiterXFilterTest {
  @Test
  void selectOptimalClumpTargetFiltersOutOfRangeXInsteadOfCreatingPhantomBoundaryClump() {
    TacticalCycleArbiter arbiter = new TacticalCycleArbiter();
    List<Translation2d> outOfRangeOnly =
        List.of(
            new Translation2d(0.27, 0.105),
            new Translation2d(0.17, 0.105),
            new Translation2d(0.07, 0.105));
    Optional<Translation2d> emptyResult =
        arbiter.selectOptimalClumpTarget(
            new Translation2d(6.27, 0.105),
            0.0,
            0.0,
            outOfRangeOnly,
            List.of(),
            10,
            1.0,
            16.54,
            8.21,
            4.27,
            8.02);
    assertTrue(emptyResult.isEmpty());

    List<Translation2d> mixed =
        List.of(
            new Translation2d(6.27, 1.605),
            new Translation2d(0.27, 0.105),
            new Translation2d(0.17, 0.105),
            new Translation2d(0.07, 0.105),
            new Translation2d(-0.03, 0.105));
    Optional<Translation2d> chosen =
        arbiter.selectOptimalClumpTarget(
            new Translation2d(4.77, 0.105),
            0.0,
            0.0,
            mixed,
            List.of(),
            10,
            1.05,
            16.54,
            8.21,
            4.27,
            8.02);
    assertTrue(chosen.isPresent());
    assertEquals(6.27, chosen.get().getX(), 1e-6);
    assertEquals(1.605, chosen.get().getY(), 1e-6);
  }
}
