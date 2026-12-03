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
            new Translation2d(8.0, 4.0),
            new Translation2d(8.1, 4.0),
            new Translation2d(8.2, 4.0));
    Optional<Translation2d> emptyResult =
        arbiter.selectOptimalClumpTarget(
            new Translation2d(2.0, 4.0),
            0.0,
            0.0,
            outOfRangeOnly,
            List.of(),
            10,
            1.0,
            16.54,
            8.21,
            0.25,
            4.00);
    assertTrue(emptyResult.isEmpty());

    List<Translation2d> mixed =
        List.of(
            new Translation2d(2.0, 2.5),
            new Translation2d(8.0, 4.0),
            new Translation2d(8.1, 4.0),
            new Translation2d(8.2, 4.0),
            new Translation2d(8.3, 4.0));
    Optional<Translation2d> chosen =
        arbiter.selectOptimalClumpTarget(
            new Translation2d(3.5, 4.0),
            0.0,
            0.0,
            mixed,
            List.of(),
            10,
            1.05,
            16.54,
            8.21,
            0.25,
            4.00);
    assertTrue(chosen.isPresent());
    assertEquals(2.0, chosen.get().getX(), 1e-6);
    assertEquals(2.5, chosen.get().getY(), 1e-6);
  }
}
