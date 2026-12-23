---
description: Tell YAECE which opponents score the most.
icon: users
---

# How do I use scouting data for defense?

`DefenseInterceptor` picks the opponent to block. Without scouting data, all opponents count the same. This page adds what your scouts know.

You need the code from [Choose who to block](../tutorials/first-tactical-loop/step-4-scouting-and-defense.md).

{% stepper %}
{% step %}
### Describe each opponent

```java
import java.util.List;
import java.util.Map;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;

ScoutingPriorRegistry scouting = new ScoutingPriorRegistry();
scouting.registerTeamProfile(
    new OpponentProfile(
        9991, // team number
        RobotRolePrior.PRIMARY_SCORER,
        35.0, // points per minute
        1.8, // how much more dangerous it is at its favorite sites
        4.8, // top speed in m/s
        0.65, // how well defense works against it
        List.of("high_post_left"), // favorite sites
        0.89, // bumper length in meters
        0.89, // bumper width in meters
        Map.of("high_post_left", 1.8))); // danger per site
scouting.registerTeamProfile(OpponentProfile.of(9992, RobotRolePrior.DEFENDER));
```

`OpponentProfile.of(...)` is enough if you know only the role. The roles are `PRIMARY_SCORER`, `SECONDARY_SCORER`, `FEEDER_PASSER`, `DEFENDER`, `ENDGAME_SPECIALIST` and `UNKNOWN`.

**Check it:** `scouting.registeredTeamCount()` returns `2`.

**If it does not work:** The names of the sites have to match the `id` in your season file.
{% endstep %}

{% step %}
### Match robots to teams

The camera sees robot 1, 2 and 3. It does not know their teams. Bind them as soon as you know:

```java
boolean known = scouting.bindTrackToTeam(opponent.trackId(), 9991);
```

Two ways to find the team:

* Read the bumper number with a camera.
* Let a drive team member press a button for the closest opponent.

If you use `YaeceEngine`, call `engine.bindOpponentTrackToTeam(trackId, team)`.

**Check it:** The `reason()` of the decision contains `Team 9991`.

**If it does not work:**

* **`known` is `false`**: That team has no profile yet.
* **The team is gone after some time**: YAECE lost the robot and gave it a new number. Bind it again.
{% endstep %}

{% step %}
### Choose a style

The fifth input of `evaluate` is the style:

* **`HIGHEST_THREAT`**: Block the opponent that will score the most.
* **`ZONE_DEFENSE`**: Guard a place. The season file lists the places in `defenseZones`.
* **`AUTO_ADAPTIVE`**: Choose by score. By default it guards a zone when you lead by 12 points.

`AUTO_ADAPTIVE` needs a score estimate as the last input. `engine.getScoreProjection(season.matchDurationSeconds() - secondsLeft)` makes one. Its input is the seconds since the match started, not the seconds left. A negative input throws an exception. With `null` it uses the default from the season file.

**Check it:** `activeDefenseStrategy()` of the decision shows the style in use.

**If it does not work:** If `ZONE_DEFENSE` still follows opponents, the season file has no `defenseZones`.
{% endstep %}
{% endstepper %}

## Good to know

* **Order**: You can register teams and set the `MatchRoster` in any order.
* **`MatchRoster`**: It stores the six teams of a match for your own code. `DefenseInterceptor` does not read it. Only the bindings count.
* **Allies**: The interceptor keeps out of the way of allies that a camera reports as `ALLY`.
* **Pins**: If you hold an opponent for too long, the decision changes to `DEFEND_PIN_RETREAT`. Drive away.
* **New match**: `engine.resetForMatch()` clears the bindings and keeps the profiles.
