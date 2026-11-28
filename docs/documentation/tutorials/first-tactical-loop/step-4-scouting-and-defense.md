---
icon: shield
---

# Step 4: Add 3v3 Scouting & Defense

**Goal:** Load your match's 3v3 roster and opponent scouting priors so `DefenseInterceptor` targets the biggest threat without crowding your teammates.

```java
import java.util.List;
import yaece.scouting.MatchRoster;
import yaece.scouting.OpponentProfile;
import yaece.scouting.RobotRolePrior;
import yaece.scouting.ScoutingPriorRegistry;

ScoutingPriorRegistry registry = new ScoutingPriorRegistry();

// 1. Set the 3v3 match roster (own team, 2 allies, 3 opponents)
registry.setMatchRoster(MatchRoster.of(
    2181,
    List.of(254, 1323),
    List.of(1678, 2910, 6328)
));

// 2. Register scouting priors for known opponents
registry.registerTeamProfile(OpponentProfile.of(1678, RobotRolePrior.PRIMARY_SCORER));
registry.registerTeamProfile(OpponentProfile.of(2910, RobotRolePrior.CYCLE_SPECIALIST));

// 3. Evaluate DefenseInterceptor with the latest WorldSnapshot
var decision = defenseInterceptor.evaluate(
    snapshot, ourAlliance, matchPeriod, timeRemainingSec, requestedMode, scoreProjection
);
```
