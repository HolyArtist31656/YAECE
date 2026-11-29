// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;
import yaece.bridges.CoprocessorLinkWatchdog;
import yaece.world.HardwareStampedParams;
import yaece.world.PreMatchSelfTest;
import yaece.world.PreMatchSelfTest.Inputs;
import yaece.world.PreMatchSelfTest.Report;
import yaece.world.PreMatchSelfTest.Severity;
import yaece.world.ShadowPoseComparator;

final class PreMatchSelfTestSuiteTest {

  @Test
  void passesWhenAllSubsystemsAndSensorsAreNominal() {
    HardwareStampedParams hw =
        new HardwareStampedParams("comp-2027", Map.of("FL", 0.250, "FR", -0.125), 0.001);
    CoprocessorLinkWatchdog wd = new CoprocessorLinkWatchdog(0.25, 0.20);
    wd.recordPacket(1L, 1.00);
    ShadowPoseComparator cmp = new ShadowPoseComparator();
    Pose2d start = new Pose2d(2.0, 4.0, new Rotation2d());
    cmp.compare("FrontCam", start, start);

    PreMatchSelfTest suite = new PreMatchSelfTest(hw, wd, cmp);
    Report report =
        suite.evaluate(
            new Inputs(
                12.6,
                true,
                false,
                "sha256-rebuilt-2027",
                "sha256-rebuilt-2027",
                start,
                new Pose2d(2.05, 4.02, Rotation2d.fromDegrees(2.0)),
                Map.of("FL", 0.2502, "FR", -0.1251),
                1.05));

    assertEquals(Severity.PASS, report.overall());
    assertTrue(report.isGoForMatch());
    assertEquals(7, report.items().size());
  }

  @Test
  void failsOnLowBatteryFmsPracticeProfileOrAutoMisalignment() {
    HardwareStampedParams hw = new HardwareStampedParams("comp-2027", Map.of("FL", 0.250), 0.001);
    CoprocessorLinkWatchdog wd = new CoprocessorLinkWatchdog(0.25, 0.20);
    wd.recordPacket(1L, 1.00);
    ShadowPoseComparator cmp = new ShadowPoseComparator();

    PreMatchSelfTest suite = new PreMatchSelfTest(hw, wd, cmp);
    Pose2d expected = new Pose2d(2.0, 4.0, new Rotation2d());
    Pose2d misaligned = new Pose2d(3.2, 4.0, Rotation2d.fromDegrees(25.0));

    Report report =
        suite.evaluate(
            new Inputs(
                11.5,
                true,
                true,
                "hash-a",
                "hash-b",
                expected,
                misaligned,
                Map.of("FL", 0.290),
                1.05));

    assertEquals(Severity.FAIL, report.overall());
    assertFalse(report.isGoForMatch());
  }
}
