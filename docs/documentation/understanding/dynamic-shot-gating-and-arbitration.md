---
icon: sliders
---

# Distance-Scaled Shot Gating & Tactical Arbitration

### 1. Why fixed aim tolerances cost points

A ±2° heading error at 6.0 m shifts your shot by `6.0 · sin(2°) ≈ 21 cm`. At 1.5 m, that exact same 21 cm margin corresponds to **±8–10°**! Using a single tight tolerance forces your driver to wait unnecessarily on point-blank shots, while a single loose tolerance misses every cross-field shot. `ShotReadinessGate.distanceScaledHeadingToleranceDeg(...)` interpolates linearly between `closeRangeMeters` and `farRangeMeters` so you fire as fast as geometry allows.

<figure><img src="../.gitbook/assets/yaece-dynamic-shot-gate.png" alt="Distance-scaled aim tolerance and post-bump hold timeline"><figcaption><p>Combining distance-scaled aim bands with a 0.5 s post-bump hold maximizes cycle speed without throwing away bumped shots.</p></figcaption></figure>

### 2. Nash vs. Stackelberg encounter weighting

Inside `EncounterArbiter`, **ally-to-ally** encounters use **Nash (50/50)** cooperative yielding, while **ego-vs-opponent** encounters use **Stackelberg (100% ego responsibility)** so your robot never assumes an opponent will politely get out of your way.
