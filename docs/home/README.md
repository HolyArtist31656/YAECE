---
description: >-
  Yet Another Encounter & Control Engine (YAECE): 6-DoF world modeling with FOV ghost-piece clearing,
  distance-scaled post-bump shot gating, and 3v3 scouting-driven defense arbitration for FRC 2027.
layout:
  width: wide
  title:
    visible: false
  description:
    visible: false
  tableOfContents:
    visible: false
  outline:
    visible: false
  pagination:
    visible: false
---

# Yet Another Encounter & Control Engine (YAECE)

<h2 align="center"><mark style="color:$primary;">Yet Another Encounter &amp; Control Engine (YAECE)</mark></h2>

<p align="center">Give your FRC 2027 robot match-level awareness: track every game piece and robot on the field, clear ghost detections automatically, hold shots when bumped by defense, and intercept high-threat opponents without blocking your own allies.</p>

<figure><img src=".gitbook/assets/yaece-tactical-loop-architecture.png" alt="YAECE Tactical World-Model and Decision Architecture"><figcaption><p>YAECE fuses vision, scouting priors, and IMU bumps into deterministic, AdvantageKit-replayable decisions — with zero hard dependencies on YAMS or YAPL.</p></figcaption></figure>

<table data-card-size="large" data-view="cards"><thead><tr><th></th><th></th><th></th><th data-hidden data-card-target data-type="content-ref"></th><th data-hidden data-card-cover data-type="image">Cover image</th></tr></thead><tbody><tr><td><i class="fa-brain">:brain:</i></td><td><strong>Start Your First Tactical Loop</strong></td><td>Build a 6-DoF world model, clear ghost pieces, gate shots after bumps, and add 3v3 scouting in four guided steps.</td><td><a href="../documentation/tutorials/first-tactical-loop/README.md">First Tactical Loop Tutorial</a></td><td><a href=".gitbook/assets/yaece-fov-negative-clearing.png">yaece-fov-negative-clearing.png</a></td></tr><tr><td><i class="fa-bullseye">:bullseye:</i></td><td><strong>How-To Guides</strong></td><td>Hands-on recipes for FOV negative clearing, distance-scaled shoot-on-the-move gating, 3v3 defense, and safe Commands v3 wiring.</td><td><a href="../documentation/how-to/gate-shots-on-the-move.md">How-To Guides</a></td><td><a href=".gitbook/assets/yaece-dynamic-shot-gate.png">yaece-dynamic-shot-gate.png</a></td></tr><tr><td><i class="fa-chess">:chess:</i></td><td><strong>Understand the Tactics</strong></td><td>Visual deep dives into occlusion shadows, post-bump shot holds, bumper-inflated choke points, and ally keep-out corridors.</td><td><a href="../documentation/understanding/fov-negative-clearing-and-occlusion.md">Understanding YAECE</a></td><td><a href=".gitbook/assets/yaece-scouting-defense-corridors.png">yaece-scouting-defense-corridors.png</a></td></tr><tr><td><i class="fa-code">:code:</i></td><td><strong>API &amp; Telemetry Reference</strong></td><td>Package map, default gate thresholds, NT4 topics, and troubleshooting checklist.</td><td><a href="../api-reference/README.md">API Reference</a></td><td><a href=".gitbook/assets/yaece-tactical-loop-architecture.png">yaece-tactical-loop-architecture.png</a></td></tr></tbody></table>
