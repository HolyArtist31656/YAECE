# Changelog

## v2027.6.6-alpha6 (2026-11-28)
- Added Spectrum 3847-style non-actuating `PreMatchSelfTest` GO/NO-GO suite (`HardwareStampedParams`, `CoprocessorLinkWatchdog`, `ShadowPoseComparator`, battery voltage gates, auto start-pose alignment, FMS practice-profile lockout, and field-map hash verification) plus `PreMatchSelfTestSuiteTest`.
- Added `PreMatchSelfTest` step to the GitBook hardware guards guide.

## v2027.6.6-alpha5 (2026-11-28)
- Added `QuadraticPickupPlanner`, `CoprocessorLinkWatchdog`, `HardwareStampedParams`, `ShadowPoseComparator`, and `EventBallisticTrim`.
- Added `YaeceEliteFeaturesTest` and GitBook how-to documentation.

## v2027.6.6-alpha4 (2026-11-28)
- Hardened `TurretChassisAuthoritySolver` (exact 2-offset rigid-body turret kinematics + finite guards), `CbfSafetyFilter` (16-pass projection + post-clamp fail-closed), `FieldWorldModel` (out-of-order timestamp guard), `TRatioWaypointHandoff` (segment-0 overload), and `ShootOnTheMoveSolver` (finite guards).
- Added `YaeceMathControlAuditTest`.

## v2027.6.6-alpha1 (2026-11-27)
- Added occlusion-aware camera FOV negative-observation clearing (`FieldWorldModel.CameraFovSpec`) and dynamic distance-scaled post-bump `ShotReadinessGate.evaluateDynamic(...)` (79/79 JUnit 5 + fuzz tests passing).
- Added scouting blocking profiles (`OpponentProfile`), 3v3 `MatchRoster`, and ally-corridor keep-out in `DefenseInterceptor`.
- Synced to WPILib `2027.0.0-alpha-8`, Java 25, and removed duplicate camera wrappers in favor of `YALL` (`YallTargetBridge`).
