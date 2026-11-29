# Changelog

## v2027.6.6-alpha8 (2026-11-29)
- Added pit-side YaecePitSyncClient (JDK HttpClient with ETag/If-None-Match 304 caching), offline HttpServer unit tests, and the yaecePitSync Gradle task targeting deploy/yaece/event_cache.json.
- Added Wave 1 offline scouting and FDD (TbaEventCache, EmpiricalBayesTeamEstimator, RobotCapabilityProfile, DisabledRobotDetector) and Wave 2 yaece.strategy OR/game-theory solvers (ScoringGridState, NextSlotOptimizer, AmplifyWindowScheduler, EndgameStoppingSolver, WpaObjectiveArbiter, OnlineCapabilityTracker, PhantomCbbaCoordinator, BlottoDefenseAllocator).
- Resolved Nov 29 8-repo line audit defects (A29-01, A29-05) and added yaece.strategy GitBook API reference.

## v2027.6.6-alpha7 (2026-11-28)
- Added FRC 135-style `PitActuationSelfTest` (polarity, travel, current ceiling, and battery internal resistance `R_int`) and zero-dependency `JpdaTrackAssociator` for dense crossing targets.
- Added `WpilogReplayAndConcurrencyStressTest` (pure-Java WPILOG v1.0 binary buffer verified via WPILib `DataLogReader` + 250 Hz/50 Hz concurrency stress test).
- Added root `AGENTS.md` + `CLAUDE.md`, full 15-package GitBook API reference (`docs/api-reference/packages/`), 4 new how-to guides, SeasonConfig understanding page, and refreshed `docs/yaece-user-guide.html`.

## v2027.6.6-alpha6 (2026-11-28)
- Added Spectrum 3847-style non-actuating `PreMatchSelfTest` GO/NO-GO suite + `PreMatchSelfTestSuiteTest`.

## v2027.6.6-alpha5 (2026-11-28)
- Added `QuadraticPickupPlanner`, `CoprocessorLinkWatchdog`, `HardwareStampedParams`, `ShadowPoseComparator`, and `EventBallisticTrim` + `YaeceEliteFeaturesTest`.

## v2027.6.6-alpha4 (2026-11-28)
- Hardened `TurretChassisAuthoritySolver`, `CbfSafetyFilter` (16-pass + post-clamp fail-closed), `FieldWorldModel` (out-of-order timestamp guard), `TRatioWaypointHandoff`, and `ShootOnTheMoveSolver`.

## v2027.6.6-alpha1 (2026-11-27)
- Added occlusion-aware camera FOV negative-observation clearing, dynamic post-bump `ShotReadinessGate.evaluateDynamic(...)`, 3v3 `MatchRoster`, and `YallTargetBridge` on WPILib `2027.0.0-alpha-8` and Java 25.
