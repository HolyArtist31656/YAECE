// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.bridges;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CoprocessorWireProtocolV1Test {
  @Test
  void protocolVersionIsOneAndDropsNonFiniteAndTruncatedFrames() {
    assertEquals(1, CoprocessorWireCodec.PROTOCOL_VERSION);

    double[] badPieces = {
      0, Double.NaN, 1.0, 0.0, 0.0, 0.0, 0.0, 0.9, 0.9, 1.0, 12.0, 0, 1.0, 2.0
    };
    assertTrue(CoprocessorWireCodec.decodePieces6DoF(badPieces).isEmpty());

    double[] badLidar = {1.0, Double.POSITIVE_INFINITY, 0.5, 0.9, 12.0, 1.0, 2.0};
    assertTrue(CoprocessorWireCodec.decodeLidarClusters(badLidar).isEmpty());

    double[] badBearings = {0.1, 2.0, Double.NaN, 2.5, 12.0, 0.2};
    assertTrue(CoprocessorWireCodec.decodeCameraBearings(badBearings).isEmpty());
  }
}
