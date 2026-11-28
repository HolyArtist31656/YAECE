# Contributing to YAECE

Thanks for contributing to **Yet Another Encounter & Control Engine (YAECE)**!

## Architecture & YASS Boundaries
- **YAECE** is self-contained on WPILib 2027 with **zero hard dependency** on YAMS or YAPL core classes.
- Camera localization & pose filtering live upstream in **YALL** (bridged via `YallTargetBridge`).
- All tactical gates (such as `ShotReadinessGate`) must remain **pure-input and AdvantageKit-replayable** (accept explicit timestamps instead of calling `Timer.getTimestamp()` internally).

## Local Verification Before Opening a PR
```bash
./gradlew spotlessApply spotlessCheck build test javadoc stagePagesSite
```
