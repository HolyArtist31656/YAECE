// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Rotation2d;

class DisabledRobotDetectorTest {

  @Test
  void flagsSustainedImmobilityRespectsExclusionZonesAndRecoversWithHysteresis() {
    DisabledRobotDetector detector = new DisabledRobotDetector(4.0, 2.0, 0.12, 0.30, 0.15);
    detector.addExclusionZone(new DisabledRobotDetector.ExclusionZone(0.0, 0.0, 2.0, 2.0));

    // Stationary inside climb/shooting exclusion zone remains ACTIVE
    Pose2d inZone = new Pose2d(1.0, 1.0, new Rotation2d());
    assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.update("ally-1", inZone, 0.0));
    assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.update("ally-1", inZone, 6.0));

    // Stationary outside exclusion zone transitions ACTIVE -> SUSPECTED_DEAD -> DISCONNECTED_AUTO
    Pose2d midField = new Pose2d(8.0, 4.0, new Rotation2d());
    assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.update("opp-2", midField, 0.0));
    assertEquals(TrackedRobotHealthStatus.SUSPECTED_DEAD, detector.update("opp-2", midField, 2.5));
    TrackedRobotHealthStatus dead = detector.update("opp-2", midField, 4.2);
    assertEquals(TrackedRobotHealthStatus.DISCONNECTED_AUTO, dead);
    assertTrue(dead.isConfirmedInactive());

    // Small 0.15 m vision jitter does NOT clear DISCONNECTED_AUTO (below 0.30 m hysteresis)
    Pose2d jitter = new Pose2d(8.15, 4.0, new Rotation2d());
    assertEquals(
        TrackedRobotHealthStatus.DISCONNECTED_AUTO, detector.update("opp-2", jitter, 4.5));

    // Real 0.45 m motion clears DISCONNECTED_AUTO back to ACTIVE
    Pose2d recovered = new Pose2d(8.45, 4.0, new Rotation2d());
    assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.update("opp-2", recovered, 5.0));
    assertFalse(detector.statusOf("opp-2").isConfirmedInactive());
  }

  @Test
  void manualOverrideTakesPrecedenceAndNonFinitePoseIsIgnored() {
    DisabledRobotDetector detector = new DisabledRobotDetector();
    detector.setManualDisabled("opp-3", true);
    assertEquals(
        TrackedRobotHealthStatus.DISABLED_MANUAL,
        detector.update("opp-3", new Pose2d(5.0, 5.0, new Rotation2d()), 1.0));
    assertEquals(
        TrackedRobotHealthStatus.DISABLED_MANUAL,
        detector.update("opp-3", new Pose2d(Double.NaN, 5.0, new Rotation2d()), 2.0));

    detector.setManualDisabled("opp-3", false);
    assertEquals(TrackedRobotHealthStatus.ACTIVE, detector.statusOf("opp-3"));
  }
}
