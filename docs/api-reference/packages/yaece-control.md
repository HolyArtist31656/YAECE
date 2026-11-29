# `yaece.control`

Public API types in `yaece.control` (2 types).

## `CbfSafetyFilter` (`class`)

Zero-solver closed-form Control Barrier Function (CBF-QP) velocity safety filter for holonomic swerve drivetrains, eliminating artificial-potential-field oscillation in tight doorways while differentiating Nash (50/50 alliance) vs. Stackelberg (100% ego...

**Key constructors and methods:**

- `CbfSafetyFilter(double alpha, double maxSpeedMps)`
- `double getAlpha()`
- `FilterResult filter( Translation2d egoPositionMeters, Translation2d desiredVelocityMps, List<BarrierObstacle> obstacles)`

## `TopologicalPassingCommitment` (`class`)

COMPASS-style topological passing-side commitment filter with cost hysteresis `(1 + h)` and minimum dwell time to eliminate head-on passing oscillation and livelock against oncoming robots.

**Key constructors and methods:**

- `TopologicalPassingCommitment(double hysteresisRatio, double minDwellSeconds)`
- `PassingSide getCommittedSide()`
- `void reset()`
- `PassingSide update( double nowSec, Translation2d egoPos, Translation2d goalPos, Translation2d obstaclePos, double lef...`
