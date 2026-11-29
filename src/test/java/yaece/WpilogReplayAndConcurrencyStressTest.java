// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;
import org.wpilib.datalog.DataLogWriter;
import org.wpilib.datalog.DoubleLogEntry;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;

final class WpilogReplayAndConcurrencyStressTest {

  @Test
  void wpilogBinaryReplayPreservesMicrosecondMonotonicityAndGoldenParity(@TempDir Path tempDir)
      throws IOException {
    Path logPath = tempDir.resolve("yaece_replay_gate.wpilog");
    try (DataLogWriter writer = new DataLogWriter(logPath.toString())) {
      DoubleLogEntry poseX = new DoubleLogEntry(writer, "yaece/egoPoseX");
      for (int i = 0; i < 200; i++) {
        long timestampUs = (i + 1) * 20_000L;
        poseX.append(1.5 + 0.02 * i, timestampUs);
      }
      writer.flush();
    }

    DataLogReader reader = new DataLogReader(logPath.toString());
    assertTrue(reader.isValid());
    long prevTsUs = -1L;
    int valueCount = 0;
    for (DataLogRecord rec : reader) {
      if (rec.isControl()) {
        continue;
      }
      long ts = rec.getTimestamp();
      assertTrue(ts > prevTsUs, "Timestamps must be strictly increasing");
      // Guard against accidental raw HAL nanosecond timestamps (> 1e12 for short tests)
      assertTrue(ts < 10_000_000L, "Expected microsecond timestamps");
      double expectedX = 1.5 + 0.02 * valueCount;
      assertEquals(expectedX, rec.getDouble(), 1e-9);
      prevTsUs = ts;
      valueCount++;
    }
    assertEquals(200, valueCount);
  }

  @Test
  void concurrent250HzProducerAnd50HzConsumerRunWithoutExceptions() throws InterruptedException {
    SeasonConfig season =
        SeasonConfig.fromClasspathResource("/yaece/seasons/sample_2027_template.json");
    FieldWorldModel world = new FieldWorldModel(season, 0.45);
    AtomicReference<Throwable> failure = new AtomicReference<>();
    CountDownLatch done = new CountDownLatch(2);

    Thread producer =
        new Thread(
            () -> {
              try {
                for (int i = 0; i < 5000; i++) {
                  double t = i * 0.004;
                  Pose3d piecePose = new Pose3d(new Translation3d(3.0, 2.0, 0.06), Rotation3d.ZERO);
                  world.addGamePieceObservations(
                      List.of(GamePieceObservation6DoF.field6DoF(0, piecePose, 0.9, t)));
                }
              } catch (Throwable ex) {
                failure.compareAndSet(null, ex);
              } finally {
                done.countDown();
              }
            });

    Thread consumer =
        new Thread(
            () -> {
              try {
                for (int i = 0; i < 1000; i++) {
                  double t = i * 0.02;
                  world.updateEgoPose(new Pose3d(), t);
                  world.step(t);
                }
              } catch (Throwable ex) {
                failure.compareAndSet(null, ex);
              } finally {
                done.countDown();
              }
            });

    producer.start();
    consumer.start();
    done.await();
    assertNull(failure.get());
  }
}
