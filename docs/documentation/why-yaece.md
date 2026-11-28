---
icon: rocket
---

# Why YAECE?

## Three match failures every competitive FRC team hits

1. **Chasing ghost game pieces:** Your camera spotted a game piece 3 seconds ago, an opponent grabbed it, and your auto still drives 4 meters to an empty spot on the carpet.
2. **Wasting shots after a bump:** A defender shoves your chassis or you clip a cable protector; your aim tolerance was fixed at 2° even at point-blank range, OR your shooter fires mid-wobble and bricks the shot.
3. **Blind defense that screens your own allies:** Without knowing the 3v3 `MatchRoster` and preferred scoring sites, a defensive robot blocks a low-scoring opponent while parking right in front of its own alliance's best scorer.

## How YAECE solves all three — cleanly and deterministically

* **Occlusion-aware FOV clearing:** `FieldWorldModel` deletes unseen pieces inside your camera's clear cone *unless* a tracked robot is blocking the camera's line of sight.
* **Pure-input `ShotReadinessGate`:** Scales heading tolerance smoothly with range (`10°` close up → `2°` far away), enforces a `0.5 s` post-bump hold after `> 0.5 g` impacts, and stays 100% AdvantageKit-replayable.
* **3v3 `MatchRoster` + `DefenseInterceptor`:** Inflates choke points by opponent bumper dimensions and adds keep-out penalties along ally scoring corridors.

<figure><img src=".gitbook/assets/yaece-tactical-loop-architecture.png" alt="YAECE Tactical World-Model and Decision Architecture"><figcaption><p>YAECE maintains zero hard dependency on YAMS or YAPL core classes — feed it poses and observations from any stack.</p></figcaption></figure>
