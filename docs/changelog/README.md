---
icon: clock-rotate-left
---

# Changelog

## `v2027.6.6-alpha1` (November 2026)

* Added occlusion-aware camera FOV negative-observation clearing in `FieldWorldModel` (`CameraFovSpec`, `recordCameraFrame`, `recordEmptyCameraObservation`).
* Added pure-input, AdvantageKit-replayable dynamic `ShotReadinessGate` (distance-scaled aim tolerance `[2°, 10°]`, `0.5 s` post-bump hold, auto-safe max hold timeout).
* Added 3v3 `MatchRoster`, bumper-inflated `OpponentProfile`, and ally corridor keep-out penalties in `DefenseInterceptor` (79/79 JUnit 5 + fuzz tests green on WPILib `2027.0.0-alpha-8`).
