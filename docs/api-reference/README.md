---
icon: code
---

# YAECE API Reference

Every package in `YAECE` is listed below with its primary public classes. For the NT4 coprocessor array layout and season JSON format, see [Coprocessor Wire Protocol (v1)](https://github.com/HolyArtist31656/YAECE/blob/main/docs/COPROCESSOR_WIRE_PROTOCOL.md) and [Season Import Schema](https://github.com/HolyArtist31656/YAECE/blob/main/docs/SEASON_SCHEMA.md).

| Package | Key Public Classes |
| --- | --- |
| `yaece.world` | `FieldWorldModel`, `WorldSnapshot`, `TrackedGamePiece`, `TrackedRobot`, `EgoPoseBuffer`, `HungarianMatcher`, `PinGuardTracker`, `SlotOccupancyGrid`, `RobotHealthState` |
| `yaece.tactics` | `YaeceEngine`, `EncounterArbiter`, `EncounterIntent`, `TacticalRecommendation`, `ShotReadinessGate`, `ShootOnTheMoveSolver`, `DefenseInterceptor`, `DynamicScoringState`, `HazardAutoTuck` |
| `yaece.perception` | `GamePieceObservation6DoF`, `LidarCameraRobotFuser`, `LidarCluster`, `CameraBumperBearing`, `MonocularRaycaster`, `PieceDetectionFilter`, `RobotObservation` |
| `yaece.ballistics` | `BallisticTable`, `BallisticShotParams`, `TurretChassisAuthoritySolver` |
| `yaece.scouting` | `MatchRoster`, `OpponentProfile`, `RobotRolePrior`, `ScoutingPriorRegistry` |
| `yaece.ledger` | `MatchScoreLedger`, `DefenseModeResolver`, `OptimizationObjective`, `ScoreProjection` |
| `yaece.control` | `CbfSafetyFilter`, `TopologicalPassingCommitment` |
| `yaece.navigation` | `TRatioWaypointHandoff` |
| `yaece.season` | `SeasonConfig` and season field/zone/scoring spec records |
| `yaece.replay` | `YaeceInputRecorder`, `YaeceReplayHarness`, `YaeceDataLogSink`, `RecordedTick` |
| `yaece.console` | `YaeceConsoleNtBridge`, `ConsoleControlState`, `PlayMode` |
| `yaece.json` | `MinimalJson`, `JsonParseException` |
| `yaece.util` | `InitWallTimeWatchdog` |
| `yaece.commands3` | `YaeceCommandFactory`, `CommandBindingGuard`, `YaeceExecutionHooks` |
| `yaece.bridges` | `YamsSwerveHooks`, `YallTargetBridge`, `YacSim3dBridge`, `QuestNavAdapter`, `Coprocessor6DoFNtBridge`, `CoprocessorWireCodec`, `AdvantageScopeTelemetryBridge` |

Full Javadoc is published on [HolyArtist31656/YAECE](https://github.com/HolyArtist31656/YAECE).
