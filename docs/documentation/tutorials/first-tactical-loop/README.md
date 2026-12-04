---
description: Build a complete 6-DoF world model, dynamic shot gate, and 3v3 defense loop in four steps.
icon: brain
---

# Your First Tactical Loop

By the end of this tutorial, your robot will track game pieces and opponents in 6-DoF, clear ghost detections automatically, hold shots when bumped, and compute smart defensive intercepts that respect your allies.

<figure><img src="../../.gitbook/assets/yaece-fov-negative-clearing.png" alt="FieldWorldModel occlusion-aware camera FOV negative clearing"><figcaption><p>Ghost pieces inside the camera's unobstructed FOV disappear immediately, while occluded pieces behind an opponent stay safely tracked.</p></figcaption></figure>

## The four steps

* **[Step 1: Build FieldWorldModel & SeasonConfig](step-1-world-model-and-season.md)** - What you will do: Create your world model and feed ego pose each 20 ms tick.
* **[Step 2: Feed Vision & Clear Ghost Pieces](step-2-vision-and-fov-clearing.md)** - What you will do: Define a `CameraFovSpec` and call `recordCameraFrame(...)`.
* **[Step 3: Gate Shots Dynamically](step-3-dynamic-shot-gate.md)** - What you will do: Wire `ShotReadinessGate` with distance-scaled tolerance and post-bump holds.
* **[Step 4: Add 3v3 Scouting & Defense](step-4-scouting-and-defense.md)** - What you will do: Register your `MatchRoster`, opponent profiles, and evaluate `DefenseInterceptor`.

{% hint style="info" %}
**Before you start:** You should know basic Java and WPILib geometry types (`Pose2d`, `Pose3d`). If you have not used WPILib command-based programming yet, skim the [WPILib Command-Based Programming guide](https://docs.wpilib.org/en/stable/docs/software/commandbased/index.html) first.
{% endhint %}
