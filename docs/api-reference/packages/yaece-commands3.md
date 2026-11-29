# `yaece.commands3`

Public API types in `yaece.commands3` (3 types).

## `CommandBindingGuard` (`class`)

Idempotent Commands v3 binding guard preventing duplicate trigger or encounter-command registrations across disable/re-enable transitions in `ForOpMode` / `RobotModeScope` (guarding against `wpilibsuite/allwpilib#9558`).

**Key constructors and methods:**

- `boolean bindOnce(String bindingKey, Runnable binder)`
- `void resetScope()`
- `boolean isBound(String bindingKey)`
- `Set<String> getBoundKeys()`

## `YaeceCommandFactory` (`class`)

Builds idiomatic WPILib 2027 Commands v3 coroutine routines that execute `YaeceEngine#getLatestRecommendation()` automatically while guaranteeing: Instant single-tick driver joystick preemption, Continuous tracking of moving targets via generation-guarded...

**Key constructors and methods:**

- `Command runAutonomousEncounter( YaeceEngine engine, YaeceExecutionHooks hooks, BooleanSupplier driverOverride)`
- `Command runContinuousEncounter( YaeceEngine engine, Function<Supplier<Pose2d>, Command> continuousDriveFactory, Suppl...`
- `Command withPossessionWatchdog( Command scoreCommand, BooleanSupplier hasGamePiece, Supplier<Double> fpgaTimeSecSuppl...`

## `YaeceExecutionHooks` (`record`)

Decoupled Commands v3 execution callbacks supplied by the robot project (e.g., backed by YAMS/YAGSL swerve and mechanism commands) so YAECE automates encounters with zero vendor lock-in.
