---
icon: download
---

# Install YAECE

**Goal:** Add YAECE `v2027.6.6-alpha1` to your WPILib `2027.0.0-alpha-8` (Java 25) robot project.

{% stepper %}
{% step %}
### Copy `YAECE.json` into `vendordeps/`

Grab `vendordeps/YAECE.json` from [HolyArtist31656/YAECE](https://github.com/HolyArtist31656/YAECE) and place it in your project's `vendordeps/` folder.
{% endstep %}

{% step %}
### Enable `mavenLocal()` if testing a local build

If you published YAECE locally via `.\gradlew publishToMavenLocal`, make sure `repositories { mavenLocal() }` is present in `build.gradle`.
{% endstep %}

{% step %}
### Verify your build

```powershell
.\gradlew.bat build test
```
{% endstep %}
{% endstepper %}

{% hint style="info" %}
**Self-contained design:** YAECE depends only on WPILib 2027. You can pair it with **YALL** (via `YallTargetBridge`), **QuestNav** (via `QuestNavAdapter`), **YAPL**, or your own custom swerve/vision code.
{% endhint %}
