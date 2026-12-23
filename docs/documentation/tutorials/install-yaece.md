---
description: Add YAECE to a WPILib 2027 project.
icon: download
---

# Install YAECE

This page starts with nothing and ends with a robot project that builds with YAECE.

YAECE is a **vendordep**: a library that WPILib downloads for you. It needs one other vendordep, **Commands v3**, the WPILib library for commands.

## Before you start

* Install [WPILib 2027](https://docs.wpilib.org) `2027.0.0-alpha-8`. It brings VS Code, Java 25 and AdvantageScope.
* Connect the computer to the internet for the first build.

{% stepper %}
{% step %}
### Create the project

1. In WPILib VS Code, press <kbd>Ctrl+Shift+P</kbd> and run **WPILib: Create a new project**.
2. Select **Template**, then **Java**, then **Timed Robot**.
3. Choose a folder, a project name and your team number.
4. Check **Enable Desktop Support**, so that you can run the simulation.

**Check it:** Run **WPILib: Build Robot Code**. The build ends with `BUILD SUCCESSFUL`.

**If it does not work:** If the build cannot find Java 25, open the project in the VS Code that came with WPILib 2027.
{% endstep %}

{% step %}
### Install Commands v3

Click the **WPILib logo** in the left bar. It opens the list of vendor libraries. Find the WPILib library for **Commands v3** and click **Install**.

**Check it:** The folder `vendordeps` holds `CommandsV3.json`.

**If it does not work:** `CommandsV2.json` and `CommandsV3.json` cannot be in one project. Delete `CommandsV2.json`.
{% endstep %}

{% step %}
### Install YAECE

Press <kbd>Ctrl+Shift+P</kbd> and run **WPILib: Manage Vendor Libraries**. Choose **Install new libraries (online)** and paste:

```text
https://holyartist31656.github.io/YAECE/vendordeps/yaece_commands3.json
```

**Check it:** The folder `vendordeps` holds `yaece_commands3.json`. Its `groupId` is `io.github.holyartist31656.yaece`.

**If it does not work:**

* **The `groupId` is `publishing`**: You have a broken file from an older version. Delete it and install YAECE again.
* **The address does not open**: Some school networks block `github.io`. Use another network, or [build YAECE yourself](#build-yaece-yourself).
{% endstep %}

{% step %}
### Build the project

Run **WPILib: Build Robot Code** again. The first build downloads YAECE.

**Check it:** The build ends with `BUILD SUCCESSFUL`.

**If it does not work:**

* **`Could not find io.github.holyartist31656.yaece:yaece-commands3`**: Check the `groupId` as in the step before. If it is right, [build YAECE yourself](#build-yaece-yourself).
* **`Could not resolve ...`**: The computer is offline. Build once with internet.
{% endstep %}
{% endstepper %}

Your project is ready. [Your first tactical loop](first-tactical-loop/README.md) puts YAECE to work.

## Build YAECE yourself

Use this when the download does not work, or to try a change that is not released.

1. In the terminal of WPILib VS Code, download the code and build it:

   ```sh
   git clone https://github.com/HolyArtist31656/YAECE.git
   cd YAECE
   ./gradlew publishToMavenLocal
   ```

   In the Windows Command Prompt, write `gradlew` instead of `./gradlew`.

2. Copy `vendordeps/yaece_commands3.json` from the YAECE folder into the `vendordeps` folder of your robot project.
3. In the `build.gradle` of your robot project, add this above `dependencies {`:

   ```groovy
   repositories {
       mavenLocal()
   }
   ```

4. Build the robot project.

`mavenLocal()` is a folder on your computer. Every computer that builds the project needs its own copy.
