---
description: "Runs YAECE recommendations as WPILib Commands v3 commands."
icon: terminal
---

# yaece.commands3

**Commands v3** is WPILib's command system built on **coroutines**: methods that can pause with `yield` and resume later.

Guides: [How do I run YAECE decisions as commands?](../../documentation/how-to/wire-commands-v3-safely.md), [How do I notice lost links and wrong settings?](../../documentation/how-to/pickup-watchdog-and-hardware-guards.md)

* [`YaeceCommandFactory`](#yaececommandfactory): Builds the commands.
* [`YaeceExecutionHooks`](#yaeceexecutionhooks): Your drive and mechanism actions.
* [`CommandBindingGuard`](#commandbindingguard): Stops double button bindings.

## YaeceCommandFactory

These commands only **read** the engine. You must still call `engine.updateAndEvaluate` every loop.

The two encounter commands declare no mechanism requirements. The commands they start use their own.

* **`runAutonomousEncounter(engine, hooks, driverOverride)`**: Starts a hook command for the current intent. Null arguments throw.
* **`runContinuousEncounter(engine, continuousDriveFactory, stowMechanisms, driverOverride)`**: Starts one drive command that follows a moving target. `stowMechanisms` may be null.
* **`withPossessionWatchdog(scoreCommand, hasGamePiece, fpgaTimeSecSupplier, missingTimeoutSec)`**: Stops a command if you lose the piece.

Both encounter commands **end** when `driverOverride` turns true. Schedule them again to resume.

### Autonomous encounter

A new hook command starts when the intent or target ID changes. It also starts when the target moves more than 0.20 m or turns more than 0.20 rad. The old one is told to stop.

Within 2.0 m of the same target, small target moves are ignored. This "lockout" does not apply to defense.

`SCORE` and `SHUTTLE` use `onScore`. `IDLE` starts nothing. If the recommendation asks to stow, the stow command starts first.

A hook command that finishes is not restarted until something changes.

### Continuous encounter

Your drive factory gets a `Supplier<Pose2d>` that always returns the latest target. The stow command starts each time the stow flag turns on.

Run `updateAndEvaluate` before scheduling this command. Before the first update, or after a match reset, the target is (0, 0), the **center of the field**. The robot would drive there.

### Possession watchdog

It starts `scoreCommand` and watches `hasGamePiece`. If it stays false for `missingTimeoutSec` seconds, the watchdog ends and cancels the command.

The time supplier must return **seconds**. The watchdog does not end just because `scoreCommand` finished. Add your own `until` condition if you need that.

```java
package first.robot;

import org.wpilib.command3.Command;
import org.wpilib.system.Timer;
import yaece.commands3.YaeceCommandFactory;

public final class Watchdogs {
  public static Command guard(Command score, java.util.function.BooleanSupplier hasPiece) {
    return YaeceCommandFactory.withPossessionWatchdog(
        score, hasPiece, Timer::getTimestamp, 1.5);
  }
}
```

## YaeceExecutionHooks

Each hook gets the recommendation and returns a new command.

* **`onScore`** (`Function<TacticalRecommendation, Command>`): Drive and score. Required.
* **`onGather`** (`Function<TacticalRecommendation, Command>`): Drive and intake. Required.
* **`onHoldStage`** (`Function<TacticalRecommendation, Command>`): Go to a waiting spot. Required.
* **`onDefend`** (`Function<TacticalRecommendation, Command>`): Block or back away. Required.
* **`onStowMechanisms`** (`Supplier<Command>`): Pull mechanisms inside the frame. May be null.

A missing required hook throws. To build these from a swerve drive, use [`YamsSwerveHooks`](yaece-bridges.md#yamsswervehooks).

## CommandBindingGuard

Robot code can run setup again after a disable. This class makes sure each binding happens once.

* **`bindOnce(bindingKey, binder)`**: Runs `binder` only for a new key. Returns `true` if it ran. Null arguments throw.
* **`resetScope()`**: Forgets all keys. You must call it, for example from `onExit`.
* **`isBound(bindingKey)`**: Checks one key.
* **`getBoundKeys()`**: A read-only view of the keys.

The key is saved before `binder` runs. If `binder` throws, the key stays until you reset.
