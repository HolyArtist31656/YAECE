# `yaece.navigation`

Public API types in `yaece.navigation` (1 types).

## `TRatioWaypointHandoff` (`class`)

BLine-style `t`-ratio projection waypoint handoff controller preventing laterally bumped robots from reversing back to missed intermediate waypoints. For segment `A -> B` of length `L` and handoff radius `r`, the robot advances to the next waypoint as soon...

**Key constructors and methods:**

- `TRatioWaypointHandoff(double handoffRadiusMeters)`
- `double getHandoffRadiusMeters()`
- `HandoffState evaluate( List<Translation2d> waypoints, int currentIndex, Translation2d robotPosition)`
- `HandoffState evaluate( List<Translation2d> waypoints, int currentIndex, Translation2d robotPosition, Translation2d se...`
