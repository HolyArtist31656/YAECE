---
description: Decide when the robot should move on to the next waypoint.
icon: route
---

# yaece.navigation

This package helps a robot follow a list of **waypoints** (points to drive through). It only picks the next point. It does not drive the robot.

* [`TRatioWaypointHandoff`](#tratiowaypointhandoff): Moves to the next waypoint when the robot is near it or past it.

## TRatioWaypointHandoff

A robot can get bumped sideways and miss a waypoint. This class stops it from driving back to that point.

The **t-ratio** says how far along a line segment the robot is. 0 is the start and 1 is the end.

The robot moves on when either test passes:

* It is within the handoff radius of the target point.
* Its t-ratio is at least `1 - radius / segmentLength`, limited to 0 through 1.

The t-ratio test ignores sideways distance. A robot far to one side can still move on.

**Create it**

* **`new TRatioWaypointHandoff(handoffRadiusMeters)`**: Radius in meters. It throws `IllegalArgumentException` if the value is not positive and finite.

**Methods**

* **`evaluate(waypoints, currentIndex, robotPosition)`**: Returns the new target index. It can skip several points in one call.
* **`evaluate(waypoints, currentIndex, robotPosition, segmentStart)`**: The same, with a start point for the first segment.
* **`getHandoffRadiusMeters()`**: Returns the radius.

**Index 0 needs a start point.** Without `segmentStart`, only the distance test works for the first waypoint. Pass the point where the path began.

**Bad input**

* An empty list throws `IllegalArgumentException`.
* A `null` list or position throws `NullPointerException`.
* An index outside the list is moved to the first or last index.
* The index never goes past the last waypoint.

### HandoffState

* **`activeIndex`** (`int`): The waypoint to drive to now.
* **`projectionRatio`** (`double`): The t-ratio of the last segment checked.
* **`handoffThreshold`** (`double`): The t-ratio needed on that segment.
* **`advanced`** (`boolean`): `true` if the index moved forward in this call.
* **`atFinalWaypoint`** (`boolean`): `true` if the target is the last point.

If you call it already at the last point, both ratios are 1.0 and `advanced` is `false`.
