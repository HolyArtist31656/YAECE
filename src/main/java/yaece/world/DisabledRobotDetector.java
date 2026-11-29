// Copyright (c) 2026 Yet Another Encounter Control Engine (YAECE) Contributors
// SPDX-License-Identifier: LGPL-3.0-or-later

package yaece.world;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.wpilib.math.geometry.Pose2d;
import org.wpilib.math.geometry.Translation2d;

/**
 * Exogenous Fault Detection and Diagnostics (FDD) tracker that identifies disabled or disconnected
 * robots without robot-to-robot communication.
 *
 * <p>Tracks translational displacement and heading rate over a configurable persistence window
 * {@code deadPersistenceSec} (default 4.0 s), respects false-positive exclusion zones (climbing or
 * stationary shooting boxes), applies hysteresis thresholds for clean recovery when motion resumes,
 * and honors manual pre-match/live operator overrides.
 */
public final class DisabledRobotDetector {

  /** Axis-aligned field exclusion zone where stationary robots should not be flagged dead. */
  public record ExclusionZone(double minX, double minY, double maxX, double maxY) {
    public ExclusionZone {
      if (!Double.isFinite(minX)
          || !Double.isFinite(minY)
          || !Double.isFinite(maxX)
          || !Double.isFinite(maxY)
          || minX > maxX
          || minY > maxY) {
        throw new IllegalArgumentException("Invalid ExclusionZone bounds");
      }
    }

    /**
     * Returns true if {@code pos} lies inside or on the boundary of this zone.
     *
     * @param pos field translation in meters
     * @return true when inside the exclusion zone
     */
    public boolean contains(Translation2d pos) {
      double x = pos.getX();
      double y = pos.getY();
      return x >= minX && x <= maxX && y >= minY && y <= maxY;
    }
  }

  private static final class TrackState {
    double anchorX;
    double anchorY;
    double anchorHeadingRad;
    double immobileSinceSec;
    double lastTimestampSec;
    boolean manualDisabled;
    TrackedRobotHealthStatus status = TrackedRobotHealthStatus.ACTIVE;

    TrackState(double x, double y, double headingRad, double timestampSec) {
      this.anchorX = x;
      this.anchorY = y;
      this.anchorHeadingRad = headingRad;
      this.immobileSinceSec = timestampSec;
      this.lastTimestampSec = timestampSec;
    }
  }

  private final double deadPersistenceSec;
  private final double suspectPersistenceSec;
  private final double immobileRadiusMeters;
  private final double recoveryRadiusMeters;
  private final double immobileHeadingRad;
  private final List<ExclusionZone> exclusionZones = new ArrayList<>();
  private final Map<String, TrackState> tracks = new LinkedHashMap<>();

  /**
   * Creates a detector with default FRC thresholds (4.0 s dead window, 2.0 s suspect window, 0.12 m
   * immobility radius, 0.30 m recovery hysteresis radius, 0.10 rad heading deadband).
   */
  public DisabledRobotDetector() {
    this(4.0, 2.0, 0.12, 0.30, 0.10);
  }

  /**
   * Creates a detector with custom FDD persistence and hysteresis thresholds.
   *
   * @param deadPersistenceSec sustained immobility duration before confirming {@code
   *     DISCONNECTED_AUTO} (&gt; 0)
   * @param suspectPersistenceSec duration before flagging {@code SUSPECTED_DEAD} (&gt; 0 and &lt;=
   *     deadPersistenceSec)
   * @param immobileRadiusMeters maximum drift radius considered stationary (&gt; 0)
   * @param recoveryRadiusMeters displacement required to recover from dead to active (&gt;=
   *     immobileRadiusMeters)
   * @param immobileHeadingRad heading change deadband in radians (&gt; 0)
   */
  public DisabledRobotDetector(
      double deadPersistenceSec,
      double suspectPersistenceSec,
      double immobileRadiusMeters,
      double recoveryRadiusMeters,
      double immobileHeadingRad) {
    if (!Double.isFinite(deadPersistenceSec) || deadPersistenceSec <= 0.0) {
      throw new IllegalArgumentException("deadPersistenceSec must be > 0");
    }
    if (!Double.isFinite(suspectPersistenceSec)
        || suspectPersistenceSec <= 0.0
        || suspectPersistenceSec > deadPersistenceSec) {
      throw new IllegalArgumentException(
          "suspectPersistenceSec must be in (0, deadPersistenceSec]");
    }
    if (!Double.isFinite(immobileRadiusMeters) || immobileRadiusMeters <= 0.0) {
      throw new IllegalArgumentException("immobileRadiusMeters must be > 0");
    }
    if (!Double.isFinite(recoveryRadiusMeters) || recoveryRadiusMeters < immobileRadiusMeters) {
      throw new IllegalArgumentException("recoveryRadiusMeters must be >= immobileRadiusMeters");
    }
    if (!Double.isFinite(immobileHeadingRad) || immobileHeadingRad <= 0.0) {
      throw new IllegalArgumentException("immobileHeadingRad must be > 0");
    }
    this.deadPersistenceSec = deadPersistenceSec;
    this.suspectPersistenceSec = suspectPersistenceSec;
    this.immobileRadiusMeters = immobileRadiusMeters;
    this.recoveryRadiusMeters = recoveryRadiusMeters;
    this.immobileHeadingRad = immobileHeadingRad;
  }

  /**
   * Adds an exclusion zone (e.g. climb tower or stationary shooting box) where stationary robots
   * will not be auto-flagged disconnected.
   *
   * @param zone axis-aligned field exclusion zone
   */
  public void addExclusionZone(ExclusionZone zone) {
    exclusionZones.add(Objects.requireNonNull(zone, "zone must not be null"));
  }

  /**
   * Manually sets or clears a pre-match or live operator disabled override for {@code robotId}.
   *
   * @param robotId tracked robot identifier
   * @param disabled true to force {@link TrackedRobotHealthStatus#DISABLED_MANUAL}
   */
  public void setManualDisabled(String robotId, boolean disabled) {
    Objects.requireNonNull(robotId, "robotId must not be null");
    TrackState state = tracks.computeIfAbsent(robotId, k -> new TrackState(0.0, 0.0, 0.0, 0.0));
    state.manualDisabled = disabled;
    if (disabled) {
      state.status = TrackedRobotHealthStatus.DISABLED_MANUAL;
    } else if (state.status == TrackedRobotHealthStatus.DISABLED_MANUAL) {
      state.status = TrackedRobotHealthStatus.ACTIVE;
      state.immobileSinceSec = state.lastTimestampSec;
    }
  }

  /**
   * Updates FDD state for {@code robotId} from a new tracked pose observation. Non-finite poses or
   * timestamps are ignored without corrupting state.
   *
   * @param robotId tracked robot identifier
   * @param pose observed field pose
   * @param timestampSec monotonic observation timestamp in seconds
   * @return updated {@link TrackedRobotHealthStatus}
   */
  public TrackedRobotHealthStatus update(String robotId, Pose2d pose, double timestampSec) {
    Objects.requireNonNull(robotId, "robotId must not be null");
    Objects.requireNonNull(pose, "pose must not be null");
    double x = pose.getX();
    double y = pose.getY();
    double headingRad = pose.getRotation().getRadians();
    if (!Double.isFinite(x)
        || !Double.isFinite(y)
        || !Double.isFinite(headingRad)
        || !Double.isFinite(timestampSec)) {
      return statusOf(robotId);
    }

    TrackState state = tracks.get(robotId);
    if (state == null) {
      state = new TrackState(x, y, headingRad, timestampSec);
      tracks.put(robotId, state);
      return state.status;
    }

    if (timestampSec < state.lastTimestampSec) {
      return state.status;
    }
    state.lastTimestampSec = timestampSec;

    if (state.manualDisabled) {
      state.status = TrackedRobotHealthStatus.DISABLED_MANUAL;
      return state.status;
    }

    if (isInExclusionZone(pose.getTranslation())) {
      state.anchorX = x;
      state.anchorY = y;
      state.anchorHeadingRad = headingRad;
      state.immobileSinceSec = timestampSec;
      state.status = TrackedRobotHealthStatus.ACTIVE;
      return state.status;
    }

    double dist = Math.hypot(x - state.anchorX, y - state.anchorY);
    double dHeading = Math.abs(wrapAngleRad(headingRad - state.anchorHeadingRad));
    double moveThreshold =
        state.status.isConfirmedInactive() ? recoveryRadiusMeters : immobileRadiusMeters;

    if (dist >= moveThreshold || dHeading >= immobileHeadingRad) {
      state.anchorX = x;
      state.anchorY = y;
      state.anchorHeadingRad = headingRad;
      state.immobileSinceSec = timestampSec;
      state.status = TrackedRobotHealthStatus.ACTIVE;
      return state.status;
    }

    double immobileDuration = timestampSec - state.immobileSinceSec;
    if (immobileDuration >= deadPersistenceSec) {
      state.status = TrackedRobotHealthStatus.DISCONNECTED_AUTO;
    } else if (immobileDuration >= suspectPersistenceSec) {
      state.status = TrackedRobotHealthStatus.SUSPECTED_DEAD;
    }
    return state.status;
  }

  /**
   * Returns the current health status for {@code robotId}, defaulting to {@link
   * TrackedRobotHealthStatus#ACTIVE} if unseen.
   *
   * @param robotId tracked robot identifier
   * @return current status
   */
  public TrackedRobotHealthStatus statusOf(String robotId) {
    TrackState state = tracks.get(robotId);
    return state == null ? TrackedRobotHealthStatus.ACTIVE : state.status;
  }

  private boolean isInExclusionZone(Translation2d pos) {
    for (int i = 0; i < exclusionZones.size(); i++) {
      if (exclusionZones.get(i).contains(pos)) {
        return true;
      }
    }
    return false;
  }

  private static double wrapAngleRad(double angle) {
    double a = (angle + Math.PI) % (2.0 * Math.PI);
    if (a < 0.0) {
      a += 2.0 * Math.PI;
    }
    return a - Math.PI;
  }
}
