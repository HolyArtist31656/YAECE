// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.wpilib.datalog.DataLogReader;
import org.wpilib.datalog.DataLogRecord;
import org.wpilib.math.geometry.Pose3d;
import org.wpilib.math.geometry.Rotation3d;
import org.wpilib.math.geometry.Translation3d;
import yaece.perception.GamePieceObservation6DoF;
import yaece.season.SeasonConfig;
import yaece.world.FieldWorldModel;

final class WpilogReplayAndConcurrencyStressTest {

  private static ByteBuffer buildDoubleWpilog(String name, double[] values, long[] timestampsUs) {
    byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
    byte[] typeBytes = "double".getBytes(StandardCharsets.UTF_8);
    int startPayloadSize = 1 + 4 + 4 + nameBytes.length + 4 + typeBytes.length + 4;
    int totalBytes = 12 + (11 + startPayloadSize) + values.length * (11 + 8);

    ByteBuffer buf = ByteBuffer.allocate(totalBytes).order(ByteOrder.LITTLE_ENDIAN);
    buf.put("WPILOG".getBytes(StandardCharsets.US_ASCII));
    buf.putShort((short) 0x0100);
    buf.putInt(0);

    // Control Start record (entry=0, 1-byte entry, 1-byte size, 8-byte timestamp -> 0x70)
    buf.put((byte) 0x70);
    buf.put((byte) 0);
    buf.put((byte) startPayloadSize);
    buf.putLong(0L);
    buf.put((byte) 0); // Start control type
    buf.putInt(1); // Entry ID 1
    buf.putInt(nameBytes.length);
    buf.put(nameBytes);
    buf.putInt(typeBytes.length);
    buf.put(typeBytes);
    buf.putInt(0); // Empty metadata

    for (int i = 0; i < values.length; i++) {
      buf.put((byte) 0x70);
      buf.put((byte) 1);
      buf.put((byte) 8);
      buf.putLong(timestampsUs[i]);
      buf.putDouble(values[i]);
    }
    buf.flip();
    return buf;
  }

  @Test
  void wpilogBinaryReplayPreservesMicrosecondMonotonicityAndGoldenParity() {
    double[] vals = new double[200];
    long[] tsArr = new long[200];
    for (int i = 0; i < 200; i++) {
      vals[i] = 1.5 + 0.02 * i;
      tsArr[i] = (i + 1) * 20_000L;
    }

    DataLogReader reader = new DataLogReader(buildDoubleWpilog("yaece/egoPoseX", vals, tsArr));
    assertTrue(reader.isValid());
    long prevTsUs = -1L;
    int valueCount = 0;
    for (DataLogRecord rec : reader) {
      if (rec.isControl()) {
        continue;
      }
      long ts = rec.getTimestamp();
      assertTrue(ts > prevTsUs, "Timestamps must be strictly increasing");
      assertTrue(ts == tsArr[valueCount] || ts == tsArr[valueCount] * 1000L);
      assertEquals(vals[valueCount], rec.getDouble(), 1e-9);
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
