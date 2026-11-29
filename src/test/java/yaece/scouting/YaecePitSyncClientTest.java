// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.scouting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class YaecePitSyncClientTest {

  private static final String MATCHES_JSON =
      "[{\"comp_level\":\"qm\",\"match_number\":1,\"alliances\":"
          + "{\"red\":{\"team_keys\":[\"frc2181\",\"frc254\",\"frc1690\"]},"
          + "\"blue\":{\"team_keys\":[\"frc2056\",\"frc2910\",\"frc6328\"]}}}]";

  private static final String OPRS_JSON = "{\"oprs\":{\"frc2181\":38.5,\"frc254\":52.25}}";

  private static final String STATBOTICS_JSON =
      "[{\"team\":2181,\"climb_success_rate\":0.85,\"epa\":{\"norm\":1620.0,"
          + "\"breakdown\":{\"total_points\":42.5,\"auto_points\":12.0,"
          + "\"teleop_points\":22.5,\"endgame_points\":8.0}}}]";

  @Test
  void syncEventWritesValidCacheAndHonorsEtag304NotModified(@TempDir Path tempDir)
      throws Exception {
    AtomicReference<String> seenUserAgent = new AtomicReference<>("");
    AtomicReference<String> seenTbaKey = new AtomicReference<>("");

    HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/tba/event/2027mndu/matches/simple",
        ex -> {
          seenUserAgent.set(ex.getRequestHeaders().getFirst("User-Agent"));
          seenTbaKey.set(ex.getRequestHeaders().getFirst("X-TBA-Auth-Key"));
          respondWithEtag(ex, "\"etag-matches-1\"", MATCHES_JSON);
        });
    server.createContext(
        "/tba/event/2027mndu/oprs", ex -> respondWithEtag(ex, "\"etag-oprs-1\"", OPRS_JSON));
    server.createContext(
        "/statbotics/team_events", ex -> respondWithEtag(ex, "\"etag-sb-1\"", STATBOTICS_JSON));
    server.start();

    try {
      int port = server.getAddress().getPort();
      YaecePitSyncClient client =
          new YaecePitSyncClient(
              "http://127.0.0.1:" + port + "/tba", "http://127.0.0.1:" + port + "/statbotics");
      Path outPath = tempDir.resolve("deploy/yaece/event_cache.json");

      YaecePitSyncClient.SyncResult first =
          client.syncEvent("2027mndu", 2027, "test-key-123", outPath);
      assertEquals(3, first.http200Count());
      assertEquals(0, first.http304Count());
      assertEquals(YaecePitSyncClient.USER_AGENT, seenUserAgent.get());
      assertEquals("test-key-123", seenTbaKey.get());

      TbaEventCache cache = TbaEventCache.fromPath(outPath);
      assertEquals("2027mndu", cache.eventKey());
      assertEquals(2027, cache.seasonYear());
      assertTrue(cache.rosterForMatch(1, 2181).isPresent());
      assertEquals(38.5, cache.oprs().get(2181), 1e-6);
      assertEquals(42.5, cache.priorForTeam(2181).orElseThrow().epaTotal(), 1e-6);

      YaecePitSyncClient.SyncResult second =
          client.syncEvent("2027mndu", 2027, "test-key-123", outPath);
      assertEquals(0, second.http200Count());
      assertEquals(3, second.http304Count());
      assertEquals(cache.oprs(), second.cache().oprs());
    } finally {
      server.stop(0);
    }
  }

  private static void respondWithEtag(HttpExchange ex, String etag, String body)
      throws IOException {
    String ifNoneMatch = ex.getRequestHeaders().getFirst("If-None-Match");
    ex.getResponseHeaders().set("ETag", etag);
    ex.getResponseHeaders().set("Content-Type", "application/json");
    if (etag.equals(ifNoneMatch)) {
      ex.sendResponseHeaders(304, -1);
      ex.close();
      return;
    }
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    ex.sendResponseHeaders(200, bytes.length);
    try (OutputStream os = ex.getResponseBody()) {
      os.write(bytes);
    }
  }
}
