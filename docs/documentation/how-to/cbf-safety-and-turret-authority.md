# How do I combine CBF safety filtering, passing commitment, and turret-chassis authority?

Use this guide to enforce zero-solver Control Barrier Function (CBF) obstacle avoidance, eliminate hallway passing oscillation, and share angular velocity between a turret and swerve chassis during Shoot-on-the-Move.

## Before you start

This guide assumes you already have YAECE tactical outputs running (see [How do I gate shots on the move after a bump?](gate-shots-on-the-move.md)).

## Wire CBF safety, passing hysteresis, and turret sharing

{% stepper %}
{% step %}
### Filter velocity commands with `CbfSafetyFilter` and `TopologicalPassingCommitment`

`CbfSafetyFilter` runs up to 16 alternating projections with Nash (50/50 vs. allies) and Stackelberg (100% ego vs. opponents) responsibility weights, clamping speed before checking fail-closed pinch safety (`h < 0`). Pair it with `TopologicalPassingCommitment` (COMPASS `(1 + h)` hysteresis + minimum dwell time) so two robots never oscillate left-right in a lane.

```java
// Fragment: apply CBF safety filter on SystemCore (package first.robot.control)
import yaece.control.CbfSafetyFilter;
import yaece.control.TopologicalPassingCommitment;

CbfSafetyFilter cbf = new CbfSafetyFilter();
TopologicalPassingCommitment commitment = new TopologicalPassingCommitment();
```

**Check it:** Run a doorway test between two obstacles spaced `0.7 m` apart and confirm `cbf.filter(...)` traverses smoothly without stalling or oscillating.
{% endstep %}

{% step %}
### Share angular velocity between turret and chassis with `TurretChassisAuthoritySolver`

Near the target, turret angular velocity demand scales as `-v_perp / d` (and pose sensitivity as `1 / d^2`). `TurretChassisAuthoritySolver` uses horizontal floor distance `d`, `rotateBy(-phi)` velocity alignment, exact 2-offset rigid-body kinematics (`omega_turret x r_muzzle`), and chassis rotation assist so the turret never hits its hardstop mid-shot.

```java
// Fragment: compute turret + chassis authority split
import yaece.ballistics.TurretChassisAuthoritySolver;

// Call TurretChassisAuthoritySolver.solve(...) with robot pose, chassis velocities,
// turret mount offset, muzzle offset, and target field translation.
```

**Check it:** Verify that strafing past a target at `1.5 m` splits angular rate cleanly into chassis `omega` assist when turret slew approaches its limit, and rejects non-finite inputs safely.
{% endstep %}
{% endstepper %}

## If it did not work

- **Robot stops inside a tight 2-obstacle pinch:** That is intentional fail-closed behavior when `h < 0` and no safe velocity satisfies both barriers simultaneously; widen obstacle clearance or let `TopologicalPassingCommitment` choose a clean side earlier.
- **Turret leads in the wrong direction when strafing:** Verify you pass field-relative chassis velocities in WPILib NWU coordinates (positive X forward, positive Y left, positive omega counter-clockwise).
