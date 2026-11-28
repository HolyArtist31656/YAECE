---
icon: eye-slash
---

# FOV Negative Clearing & Occlusion Shadows

Why not just expire game pieces after 2 seconds? Because a fixed timeout creates a lose-lose trade-off:
* **Too short (0.5 s):** Pieces disappear the instant you turn away from them.
* **Too long (5.0 s):** Your robot wastes precious auto seconds driving toward pieces an opponent already scooped up.

**Negative observation clearing** solves both sides at once. Whenever a camera looks at a region of the field (`minRange ≤ d ≤ maxRange` and inside `HFOV - 2 · margin`) and *does not* detect a previously tracked piece, `FieldWorldModel` proves the piece is gone — **unless** a tracked robot casts an angular occlusion shadow over that piece's bearing.

<figure><img src="../.gitbook/assets/yaece-fov-negative-clearing.png" alt="Occlusion-aware camera FOV negative clearing"><figcaption><p>Only pieces in the unobstructed inset cone are cleared; occluded pieces remain protected.</p></figcaption></figure>
