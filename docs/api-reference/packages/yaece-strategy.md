# `yaece.strategy`

Operations-research solvers, online RLS capability tracking, and zero-radio game-theory coordination for 2027 FRC matches.

## Core Types

- **`ScoringGridState`**: Tracks scored slot occupancy, row/link completion bonuses, and remaining open slots.
- **`NextSlotOptimizer`**: Selects the next scoring slot maximizing marginal expected value per second including completion bonuses and travel time.
- **`AmplifyWindowScheduler`**: Deb and Serfozo threshold policy deciding when to trigger timed scoring amplification windows.
- **`EndgameStoppingSolver`**: 1D backward-induction dynamic programming solver deciding whether to score another cycle or depart immediately to climb.
- **`WpaObjectiveArbiter`**: Arbitrates between win-probability maximization and ranking-point (RP) thresholds based on score differential and remaining time.
- **`OnlineCapabilityTracker`**: Bounded forgetting-factor recursive least squares (RLS) estimator tracking in-match cycle-time and hit-rate degradation.
- **`PhantomCbbaCoordinator`**: Zero-radio consensus-based bundle allocation (CBBA) deconflicting alliance scoring targets using observed kinematics alone.
- **`BlottoDefenseAllocator`**: Diminishing-returns Colonel Blotto defender allocator across opponent scoring corridors.
