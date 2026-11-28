---
icon: eraser
---

# How do I clear ghost game pieces with camera FOV?

**Goal:** Eliminate stale "ghost" game pieces without accidentally wiping out real pieces hidden behind another robot.

<figure><img src="../.gitbook/assets/yaece-fov-negative-clearing.png" alt="Camera FOV negative clearing with occlusion shadow behind an opponent"><figcaption><p>YAECE insets the clear cone by negativeClearMarginDeg to prevent edge flicker and casts an occlusion shadow behind every tracked robot.</p></figcaption></figure>

{% stepper %}
{% step %}
### Tune `negativeClearMarginDeg`

`CameraFovSpec.of(...)` applies a default inset margin so pieces sitting right on the noisy outer 5–6° edge of your lens aren't prematurely deleted. If your camera has heavy barrel distortion, pass an explicit `negativeClearMarginDeg` of `8.0°` using the full constructor.
{% endstep %}

{% step %}
### Feed robot tracks *before* calling `recordCameraFrame(...)`

Call `worldModel.addRobotObservations(...)` before `recordCameraFrame(...)` in the same loop tick so `FieldWorldModel` knows where every occluding opponent is standing.
{% endstep %}
{% endstepper %}
