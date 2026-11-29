# `yaece.scouting`

Public API types in `yaece.scouting` (4 types).

## `MatchRoster` (`record`)

Immutable 6-robot FRC match roster containing our own team number, up to 2 alliance partners, and up to 3 opposing teams. Used by `ScoutingPriorRegistry` and `DefenseInterceptor` to resolve per-robot capabilities and fall back cleanly to...

**Key constructors and methods:**

- `MatchRoster of( int ownTeamNumber, List<Integer> allyTeamNumbers, List<Integer> opponentTeamNumbers)`
- `boolean isOwnTeam(int teamNumber)`
- `boolean isAlly(int teamNumber)`
- `boolean isOpponent(int teamNumber)`
- `List<Integer> allTeams()`
- `Map<Integer, OpponentProfile> resolveAllyProfiles(ScoutingPriorRegistry registry)`
- `Map<Integer, OpponentProfile> resolveOpponentProfiles(ScoutingPriorRegistry registry)`
- `MatchRoster fromJson(String json)`

## `OpponentProfile` (`record`)

Immutable pre-match capability profile for a scouted FRC team or tracked robot.

**Key constructors and methods:**

- `OpponentProfile( int teamNumber, RobotRolePrior rolePrior, double expectedPointsPerMinute, double preferredSiteThreatMultiplier, double maxSpeedMps, double defenseSusceptibility, List<String> preferredSiteIds)`
- `OpponentProfile of(int teamNumber, RobotRolePrior rolePrior)`
- `OpponentProfile unknownDefaults(int teamNumber)`
- `double bumperRadiusMeters()`
- `double sitePreferenceMultiplier(String siteId)`
- `double effectiveThreatWeight( MatchPeriod period, double matchTimeRemainingSec, String inferredSiteId)`

## `RobotRolePrior` (`enum`)

Pre-match scouting role classification for an opponent robot, used to weight defensive target selection and encounter arbitration when multiple opponents are simultaneously active.

**Key constructors and methods:**

- `double baseThreatMultiplier()`
- `double nominalCycleTimeSec()`

## `ScoutingPriorRegistry` (`class`)

Thread-safe registry of pre-match scouting profiles, active `MatchRoster`, and live track-to-team bindings. Teams can load pre-match scouting JSON (generated from pit scouting, Statbotics, or TBA) using `#fromJson(String)` with zero third-party JSON...

**Key constructors and methods:**

- `ScoutingPriorRegistry()`
- `ScoutingPriorRegistry registerTeamProfile(OpponentProfile profile)`
- `ScoutingPriorRegistry setMatchRoster(MatchRoster roster)`
- `Optional<MatchRoster> getMatchRoster()`
- `void clearMatchRoster()`
- `boolean bindTrackToTeam(int trackId, int teamNumber)`
- `void bindTrackProfile(int trackId, OpponentProfile profile)`
- `Optional<OpponentProfile> findTeamProfile(int teamNumber)`
- `Optional<OpponentProfile> resolveForTrack(int trackId)`
- `OpponentProfile resolveOrDefaultForTrack(int trackId)`
- `double threatMultiplierFor( int trackId, MatchPeriod period, double matchTimeRemainingSec, String inferredSiteId)`
- `void clearTrackBindings()`
- `int registeredTeamCount()`
- `ScoutingPriorRegistry fromJson(String json)`
