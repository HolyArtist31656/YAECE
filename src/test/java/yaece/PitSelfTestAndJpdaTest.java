// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.wpilib.math.geometry.Translation2d;
import yaece.world.JpdaTrackAssociator;
import yaece.world.JpdaTrackAssociator.AssociationWeights;
import yaece.world.PitActuationSelfTest;
import yaece.world.PitActuationSelfTest.BatteryLoadPulse;
import yaece.world.PitActuationSelfTest.MechanismSample;
import yaece.world.PitActuationSelfTest.Report;
import yaece.world.PitActuationSelfTest.Severity;

final class PitSelfTestAndJpdaTest {

  @Test
  void pitSelfTestPassesNominalAndFailsOnReversedEncoderOrHighRint() {
    List<MechanismSample> nominal =
        List.of(
            new MechanismSample("ShooterFlywheel", 0.25, 12.0, 5.0, 18.0, 40.0),
            new MechanismSample("HoodPivot", -0.15, -4.2, 2.0, 8.0, 25.0));
    Report passReport =
        PitActuationSelfTest.evaluate(nominal, new BatteryLoadPulse(12.8, 11.9, 60.0));
    assertEquals(Severity.PASS, passReport.overall());
    assertTrue(passReport.isPitReady());
    assertEquals(0.015, passReport.batteryInternalResistanceOhms(), 1e-6);

    List<MechanismSample> inverted =
        List.of(new MechanismSample("IntakeRoller", 0.30, -8.0, 3.0, 12.0, 30.0));
    Report failReport =
        PitActuationSelfTest.evaluate(inverted, new BatteryLoadPulse(12.4, 9.8, 50.0));
    assertEquals(Severity.FAIL, failReport.overall());
    assertFalse(failReport.isPitReady());
    assertTrue(failReport.batteryInternalResistanceOhms() > 0.040);
  }

  @Test
  void jpdaAssociatorSplitsWeightsAcrossCrossingTargetsAndRejectsOutOfGate() {
    JpdaTrackAssociator jpda = new JpdaTrackAssociator(0.25, 3.0, 0.05);
    List<Translation2d> tracks =
        List.of(new Translation2d(2.0, 2.0), new Translation2d(2.1, 2.0));
    List<Translation2d> dets =
        List.of(
            new Translation2d(2.02, 2.0),
            new Translation2d(2.08, 2.0),
            new Translation2d(9.0, 9.0));

    AssociationWeights w = jpda.associate(tracks, dets);
    assertEquals(2, w.trackToDetection().length);
    for (int t = 0; t < 2; t++) {
      double sum = w.missProbability()[t];
      for (int d = 0; d < 3; d++) {
        sum += w.trackToDetection()[t][d];
      }
      assertEquals(1.0, sum, 1e-9);
      assertEquals(0.0, w.trackToDetection()[t][2], 1e-9);
    }
    assertTrue(w.trackToDetection()[0][0] > w.trackToDetection()[0][1]);
    assertTrue(w.trackToDetection()[1][1] > w.trackToDetection()[1][0]);
  }
}
