---
icon: users
---

# How do I configure a 3v3 MatchRoster & defense priors?

**Goal:** Feed pre-match scouting data (opponent bumper size, max speed, and preferred scoring sites) into `DefenseInterceptor` while keeping out of your allies' scoring lanes.

<figure><img src="../.gitbook/assets/yaece-scouting-defense-corridors.png" alt="DefenseInterceptor 3v3 roster, bumper-inflated choke point, and ally keep-out corridor"><figcaption><p>DefenseInterceptor inflates choke points using opponent bumper dimensions and penalizes intercept spots that sit inside an ally's scoring corridor.</p></figcaption></figure>

```java
import java.util.List;
import java.util.Map;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;

OpponentProfile heavyScorer = new OpponentProfile(
    1678,
    RobotRolePrior.PRIMARY_SCORER,
    18.5,                     // expectedPointsPerMinute
    1.8,                      // preferredSiteThreatMultiplier
    4.8,                      // maxSpeedMps
    0.65,                     // defenseSusceptibility
    List.of("SPEAKER_LEFT"),  // preferredSiteIds
    0.89,                     // bumperLengthMeters (35 in)
    0.89,                     // bumperWidthMeters  (35 in)
    Map.of("SPEAKER_LEFT", 1.8, "AMP_SIDE", 1.1)
);

registry.registerTeamProfile(heavyScorer);
```
