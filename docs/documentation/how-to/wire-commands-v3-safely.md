---
icon: bolt
---

# How do I wire YAECE into Commands v3 safely?

**Goal:** Avoid duplicate trigger bindings across disable/re-enable cycles (WPILib `allwpilib#9558`) when binding YAECE tactical commands in WPILib 2027 Commands v3.

{% stepper %}
{% step %}
### Guard trigger bindings with `CommandBindingGuard`

Wrap your mode-scoped trigger registration with `yaece.commands3.CommandBindingGuard` so re-enabling teleop in practice or on the field never registers the same trigger twice.
{% endstep %}

{% step %}
### Use `YaeceCommandFactory` and `YaeceExecutionHooks`

Delegate motion and scoring actions through `YaeceExecutionHooks` so YAECE stays decoupled from your drivetrain — whether you execute paths via **YAPL**, Choreo, or a custom swerve command.
{% endstep %}
{% endstepper %}
