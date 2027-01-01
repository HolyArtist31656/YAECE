// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.replay;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import yaece.json.MinimalJson;
import yaece.replay.MatchTelemetryRingBuffer.DrainSnapshot;
import yaece.replay.MatchTelemetryRingBuffer.Frame;

/**
 * Zero-dependency match telemetry exporter that serializes {@link MatchTelemetryRingBuffer} frames
 * to deterministic JSON Lines (JSONL) suitable for NetworkTables 4 batch publishing or offline
 * match replay logs.
 *
 * <p>All floating-point values use {@link Locale#ROOT} fixed-point formatting ({@code %.6f}) with
 * {@code -0.000000} canonicalized to {@code 0.000000}, fixed JSON key ordering, and LF ({@code \n})
 * line endings so exports are bit-identical across operating systems and host locales.
 */
public final class Nt4MatchReplayExporter {

  /** Recommended NetworkTables 4 topic path for streaming drained JSONL replay batches. */
  public static final String DEFAULT_NT4_TOPIC = "yaece/replay/jsonlBatch";

  private static final int ESTIMATED_LINE_CHARS = 180;

  /**
   * Immutable result of a bounded drain-and-serialize operation.
   *
   * @param frames immutable list of drained frames in oldest-to-newest order
   * @param jsonLines deterministic JSONL serialization of {@code frames} ({@code ""} when empty)
   * @param remainingUnread unread frames still retained untouched in the source ring buffer
   * @param totalOverwritten cumulative wrap-around overwrites reported at drain time
   */
  public record DrainResult(
      List<Frame> frames, String jsonLines, int remainingUnread, long totalOverwritten) {

    public DrainResult {
      frames = frames == null ? List.of() : List.copyOf(frames);
      Objects.requireNonNull(jsonLines, "jsonLines must not be null");
      if (remainingUnread < 0) {
        throw new IllegalArgumentException("remainingUnread must be >= 0");
      }
      if (totalOverwritten < 0) {
        throw new IllegalArgumentException("totalOverwritten must be >= 0");
      }
    }

    /** Returns the number of frames drained in this batch. */
    public int drainedCount() {
      return frames.size();
    }

    /** Returns {@code true} if no frames were drained in this batch. */
    public boolean isEmpty() {
      return frames.isEmpty();
    }
  }

  private Nt4MatchReplayExporter() {}

  /**
   * Serializes a single {@link Frame} to a compact, deterministic JSON object with fixed key order
   * and no trailing newline.
   *
   * @param frame telemetry frame to serialize (must not be null)
   * @return deterministic JSON object string
   */
  public static String formatFrameJson(Frame frame) {
    Objects.requireNonNull(frame, "frame must not be null");
    StringBuilder sb = new StringBuilder(ESTIMATED_LINE_CHARS);
    appendFrameJson(sb, frame);
    return sb.toString();
  }

  /**
   * Serializes a list of {@link Frame}s to deterministic JSONL (one JSON object per line, each
   * terminated with {@code \n}). Returns {@code ""} when {@code frames} is empty.
   *
   * @param frames ordered frames to serialize (must not be null or contain null elements)
   * @return deterministic JSONL payload
   */
  public static String toJsonLines(List<Frame> frames) {
    Objects.requireNonNull(frames, "frames must not be null");
    if (frames.isEmpty()) {
      return "";
    }
    StringBuilder sb = new StringBuilder(frames.size() * ESTIMATED_LINE_CHARS);
    for (Frame frame : frames) {
      Objects.requireNonNull(frame, "frames must not contain null elements");
      appendFrameJson(sb, frame);
      sb.append('\n');
    }
    return sb.toString();
  }

  /**
   * Non-destructively serializes all currently buffered unread frames in {@code buffer} to
   * deterministic JSONL without mutating any buffer state.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @return deterministic JSONL payload ({@code ""} when empty)
   */
  public static String exportSnapshotJsonLines(MatchTelemetryRingBuffer buffer) {
    Objects.requireNonNull(buffer, "buffer must not be null");
    return toJsonLines(buffer.snapshot());
  }

  /**
   * Non-destructively serializes up to {@code maxFrames} oldest unread frames in {@code buffer} to
   * deterministic JSONL without mutating any buffer state.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param maxFrames maximum number of frames to include ({@code >= 0})
   * @return deterministic JSONL payload ({@code ""} when empty or {@code maxFrames == 0})
   * @throws IllegalArgumentException if {@code maxFrames < 0}
   */
  public static String exportSnapshotJsonLines(MatchTelemetryRingBuffer buffer, int maxFrames) {
    Objects.requireNonNull(buffer, "buffer must not be null");
    return toJsonLines(buffer.snapshot(maxFrames));
  }

  /**
   * Drains up to {@code maxFrames} oldest unread frames from {@code buffer} and serializes them to
   * deterministic JSONL without mutating any remaining unread entries in {@code buffer}.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @return immutable {@link DrainResult} with drained frames, JSONL payload, and remaining counts
   * @throws IllegalArgumentException if {@code maxFrames < 0}
   */
  public static DrainResult drainToJsonLines(MatchTelemetryRingBuffer buffer, int maxFrames) {
    Objects.requireNonNull(buffer, "buffer must not be null");
    DrainSnapshot snap = buffer.drainSnapshot(maxFrames);
    String jsonl = toJsonLines(snap.frames());
    return new DrainResult(snap.frames(), jsonl, snap.remainingUnread(), snap.totalOverwritten());
  }

  /**
   * Convenience wrapper returning only the deterministic JSONL string from {@link
   * #drainToJsonLines(MatchTelemetryRingBuffer, int)}.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @return deterministic JSONL payload ({@code ""} when empty or {@code maxFrames == 0})
   */
  public static String drainJsonLines(MatchTelemetryRingBuffer buffer, int maxFrames) {
    return drainToJsonLines(buffer, maxFrames).jsonLines();
  }

  /**
   * Drains up to {@code maxFrames} oldest unread frames and publishes the resulting deterministic
   * JSONL batch to {@code jsonlPublisher} (such as an NT4 {@code StringPublisher::set}) only when
   * at least one frame was drained.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @param jsonlPublisher sink invoked with the non-empty JSONL batch (must not be null)
   * @return immutable {@link DrainResult} for the batch
   */
  public static DrainResult publishDrainedBatch(
      MatchTelemetryRingBuffer buffer, int maxFrames, Consumer<String> jsonlPublisher) {
    Objects.requireNonNull(jsonlPublisher, "jsonlPublisher must not be null");
    DrainResult result = drainToJsonLines(buffer, maxFrames);
    if (!result.isEmpty()) {
      jsonlPublisher.accept(result.jsonLines());
    }
    return result;
  }

  /**
   * Drains up to {@code maxFrames} oldest unread frames and appends their deterministic JSONL lines
   * to {@code out}, leaving remaining unread entries in {@code buffer} untouched.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param maxFrames maximum number of frames to drain ({@code >= 0})
   * @param out destination appendable (must not be null)
   * @return number of frames drained and written
   * @throws IOException if appending to {@code out} fails
   */
  public static int drainToAppendable(
      MatchTelemetryRingBuffer buffer, int maxFrames, Appendable out) throws IOException {
    Objects.requireNonNull(out, "out must not be null");
    DrainResult result = drainToJsonLines(buffer, maxFrames);
    if (!result.isEmpty()) {
      out.append(result.jsonLines());
    }
    return result.drainedCount();
  }

  /**
   * Writes a non-destructive UTF-8 JSONL snapshot of all currently buffered frames in {@code
   * buffer} to {@code outputFile}.
   *
   * @param buffer source telemetry ring buffer (must not be null)
   * @param outputFile destination UTF-8 file path (must not be null)
   * @throws IOException if writing to {@code outputFile} fails
   */
  public static void writeSnapshotJsonLines(MatchTelemetryRingBuffer buffer, Path outputFile)
      throws IOException {
    Objects.requireNonNull(outputFile, "outputFile must not be null");
    Files.writeString(outputFile, exportSnapshotJsonLines(buffer), StandardCharsets.UTF_8);
  }

  /**
   * Parses a JSONL string produced by this exporter back into an immutable list of {@link Frame}s
   * using {@link MinimalJson}.
   *
   * @param jsonl JSONL content (null or blank produces an empty list)
   * @return immutable list of parsed frames in line order
   */
  public static List<Frame> parseJsonLines(String jsonl) {
    if (jsonl == null || jsonl.isBlank()) {
      return List.of();
    }
    List<Frame> frames = new ArrayList<>();
    for (String line : jsonl.split("\\R")) {
      String trimmed = line.trim();
      if (trimmed.isEmpty()) {
        continue;
      }
      Map<String, Object> obj = MinimalJson.parseObject(trimmed);
      frames.add(
          new Frame(
              MinimalJson.requireDouble(obj, "timestampSec", "frame"),
              MinimalJson.requireDouble(obj, "matchTimeSec", "frame"),
              MinimalJson.requireBoolean(obj, "allianceRed", "frame"),
              MinimalJson.requireBoolean(obj, "participationActive", "frame"),
              MinimalJson.requireDouble(obj, "poseX", "frame"),
              MinimalJson.requireDouble(obj, "poseY", "frame"),
              MinimalJson.requireDouble(obj, "poseRad", "frame"),
              MinimalJson.requireInt(obj, "healthBitmask", "frame")));
    }
    return List.copyOf(frames);
  }

  private static void appendFrameJson(StringBuilder sb, Frame frame) {
    sb.append("{\"timestampSec\":")
        .append(formatDouble(frame.timestampSec()))
        .append(",\"matchTimeSec\":")
        .append(formatDouble(frame.matchTimeSec()))
        .append(",\"allianceRed\":")
        .append(frame.allianceRed())
        .append(",\"participationActive\":")
        .append(frame.participationActive())
        .append(",\"poseX\":")
        .append(formatDouble(frame.poseX()))
        .append(",\"poseY\":")
        .append(formatDouble(frame.poseY()))
        .append(",\"poseRad\":")
        .append(formatDouble(frame.poseRad()))
        .append(",\"healthBitmask\":")
        .append(frame.healthBitmask())
        .append('}');
  }

  private static String formatDouble(double value) {
    String formatted = String.format(Locale.ROOT, "%.6f", value);
    return "-0.000000".equals(formatted) ? "0.000000" : formatted;
  }
}
