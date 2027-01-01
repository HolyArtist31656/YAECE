---
description: "Describe other robots before a match and sync event data in the pits."
icon: binoculars
---

# yaece.scouting

These types hold what you know about other teams. To set them up, read the [How do I use scouting data for defense?](../../documentation/how-to/configure-3v3-scouting-and-defense.md) A **prior** is a starting guess, made before you see the match.

* [`ScoutingPriorRegistry`](#scoutingpriorregistry): Stores profiles and links them to tracked robots.
* [`OpponentProfile`](#opponentprofile): What you know about one robot.
* [`RobotRolePrior`](#robotroleprior): A robot's usual job.
* [`MatchRoster`](#matchroster): Who is in this match.
* [`RobotCapabilityProfile`](#robotcapabilityprofile): Speed and cycle numbers.
* [`EmpiricalBayesTeamEstimator`](#empiricalbayesteamestimator): Blends guesses with data.
* [`TbaEventCache`](#tbaeventcache): Offline event data.
* [`YaecePitSyncClient`](#yaecepitsyncclient): Downloads that data in the pits.
* [`PitDaemonBundle`](#pitdaemonbundle): Loads the files of the GEARS pit daemon.
* [`PitTeamPrior`](#pitteamprior): One team in those files.

## ScoutingPriorRegistry

A **track** is one robot your sensors are following. It has an id number.

* **`new ScoutingPriorRegistry()`**: An empty registry.
* **`fromJson(json)`**: Loads profiles from scouting JSON.
* **`registerTeamProfile(profile)`**: Adds or replaces a team. The team number must be above 0.
* **`setMatchRoster(roster)`**: Sets this match's teams.
* **`getMatchRoster()`**, **`clearMatchRoster()`**: Reads or removes it.
* **`setTeamParticipating(teamNumber, participating)`**, **`isTeamParticipating(teamNumber)`**, **`isTrackParticipating(trackId)`**: Set or query pre-match and live ACTIVE / DNS state.
* **`bindTrackToTeam(trackId, teamNumber)`**: Links a track to a stored team. Returns `false` for an unknown team.
* **`bindTrackProfile(trackId, profile)`**: Links a track to any profile.
* **`findTeamProfile(teamNumber)`**: An `Optional` profile.
* **`resolveForTrack(trackId)`**: The linked profile, or empty.
* **`resolveOrDefaultForTrack(trackId)`**: The linked profile, or default values.
* **`threatMultiplierFor(trackId, period, matchTimeRemainingSec, inferredSiteId)`**: The threat weight, or `1.0` if not linked.
* **`clearTrackBindings()`**: Removes links and keeps teams.
* **`registeredTeamCount()`**: Number of stored teams.

A link keeps the profile it had when made. Bind again after you replace a team profile.

### Scouting JSON

The top level has an optional `teams` list and an optional `matchRoster` object.

Each team needs `teamNumber`. These keys are optional:

* `role` (`UNKNOWN`): An unrecognized name also becomes `UNKNOWN`. Letter case does not matter.
* `expectedPointsPerMinute` (`20.0`).
* `preferredSiteThreatMultiplier` (`1.0`).
* `maxSpeedMps` (`4.5`).
* `defenseSusceptibility` (`1.0`).
* `preferredSiteIds`: A list of site ids.
* `preferredSiteWeights`: An object of site id to weight.
* `bumperLengthMeters`, `bumperWidthMeters` (`0.89`).
* `participating` (`true`): Set to `false` when a robot is pre-match DNS.

`matchRoster` uses the keys in [`MatchRoster`](#matchroster). Bad values throw.

`fromJson` also reads a `scouting_priors.json` file from the pit daemon. See [`PitTeamPrior`](#pitteamprior).

## OpponentProfile

A read-only record. A **susceptibility** of 1.0 is normal. Higher means defense hurts this robot more.

* **`teamNumber`** (`int`): 0 means unknown.
* **`rolePrior`** (`RobotRolePrior`): Its job.
* **`expectedPointsPerMinute`** (`double`, default `20.0`): Scoring rate.
* **`preferredSiteThreatMultiplier`** (`double`, default `1.0`): Extra threat weight.
* **`maxSpeedMps`** (`double`, default `4.5`): Top speed in m/s.
* **`defenseSusceptibility`** (`double`, default `1.0`): See above.
* **`preferredSiteIds`** (`List<String>`): Favorite sites.
* **`bumperLengthMeters`**, **`bumperWidthMeters`** (`double`, default `0.89`): Outer bumper size.
* **`preferredSiteWeights`** (`Map<String, Double>`): Weight per site, above 0.

Negative, zero or non-finite values throw, except that rate and team number may be 0.

### Create one

* **`new OpponentProfile(teamNumber, rolePrior, expectedPointsPerMinute, preferredSiteThreatMultiplier, maxSpeedMps, defenseSusceptibility, preferredSiteIds)`**: Default bumpers and no weights.
* **`of(teamNumber, rolePrior)`**: All default numbers.
* **`unknownDefaults(teamNumber)`**: Defaults with role `UNKNOWN`.

The full record constructor takes all ten values.

### Methods

* **`bumperRadiusMeters()`**: Half the bumper diagonal.
* **`sitePreferenceMultiplier(siteId)`**: The site's weight. Without one, a favorite site gives 1.35. Anything else gives 1.0.
* **`effectiveThreatWeight(period, matchTimeRemainingSec, inferredSiteId)`**: How much this robot is worth defending.

The threat weight multiplies these together:

* Role multiplier, site multiplier and susceptibility.
* Rate divided by 20, limited to 0.6 to 1.8. A rate of 0 skips this.
* Site preference.
* 1.5 for an endgame specialist with 30 s or less left in teleop.

The result is limited to 0.2 to 4.0.

**Constants:** `DEFAULT_BUMPER_LENGTH_METERS`, `DEFAULT_BUMPER_WIDTH_METERS`, `DEFAULT_MAX_SPEED_MPS`, `DEFAULT_EXPECTED_POINTS_PER_MINUTE`, `DEFAULT_SITE_THREAT_MULTIPLIER`, `DEFAULT_DEFENSE_SUSCEPTIBILITY`.

## RobotRolePrior

Each role has a threat multiplier and a typical cycle time in seconds.

* `PRIMARY_SCORER`: 1.45, 4.5 s.
* `SECONDARY_SCORER`: 1.0, 7.0 s.
* `FEEDER_PASSER`: 1.15, 5.5 s. Feeds pieces to partners.
* `DEFENDER`: 0.45, 18.0 s.
* `ENDGAME_SPECIALIST`: 0.85, 12.0 s.
* `UNKNOWN`: 1.0, 8.0 s.

**Getters:** `baseThreatMultiplier()`, `nominalCycleTimeSec()`.

## MatchRoster

* **`ownTeamNumber`** (`int`): Your team, above 0.
* **`allyTeamNumbers`** (`List<Integer>`): Up to two partners.
* **`opponentTeamNumbers`** (`List<Integer>`): Up to three opponents.
* **`participatingByTeam`** (`Map<Integer, Boolean>`): Per-team ACTIVE (`true`) / DNS (`false`) status. Missing teams default to `true`.

A team may appear only once. Extra, repeated or non-positive teams throw. A `null` list becomes empty.

* **`of(ownTeamNumber, allyTeamNumbers, opponentTeamNumbers)`**: Builds one with every team active.
* **`of(ownTeamNumber, allyTeamNumbers, opponentTeamNumbers, participatingByTeam)`**: Builds one with explicit participation flags.
* **`fromJson(json)`**: Reads keys `ownTeam` (required), `allies`, `opponents`, and optional `participating` map (`{"254": false}`). Decimals are cut to whole numbers.
* **`toJson()`**: Writes JSON including the `participating` map.
* **`isOwnTeam(teamNumber)`**, **`isAlly(teamNumber)`**, **`isOpponent(teamNumber)`**: Simple checks.
* **`isParticipating(teamNumber)`**, **`isDns(teamNumber)`**, **`withParticipating(teamNumber, participating)`**: Check or update one team's ACTIVE / DNS state.
* **`participatingAllies()`**, **`participatingOpponents()`**, **`participatingTeams()`**, **`dnsTeams()`**: Filter teams by participation.
* **`allTeams()`**: You, then partners, then opponents.
* **`resolveAllyProfiles(registry)`**, **`resolveOpponentProfiles(registry)`**: A map of team to profile. Unknown teams get defaults.

**Constants:** `MAX_ALLIES` is 2 and `MAX_OPPONENTS` is 3.

## RobotCapabilityProfile

A record of speed and timing numbers for one robot. YAECE does not use it on its own, so you call it.

* **`teamNumber`** (`int`): Above 0.
* **`maxGamePieceCapacity`** (`int`): At least 1.
* **`scoringRatePerSecond`** (`double`): Pieces per second while shooting or placing.
* **`maxDriveSpeedMps`** (`double`): Top speed, m/s.
* **`maxDriveAccelMps2`** (`double`): Acceleration, m/s^2.
* **`intakeTimeSec`** (`double`): Time to pick up one piece.
* **`indexingTimeSec`** (`double`): Time to move pieces inside, per cycle.
* **`alignTimeSec`** (`double`): Aiming time.
* **`shootOnTheMoveCapable`** (`boolean`): Can score while driving.
* **`defenseResistanceFactor`** (`double`): 0 to 1, higher is harder to stop.
* **`climbTimeSec`** (`double`): Climb time. Stored only.
* **`climbSuccessProb`** (`double`): 0 to 1. Stored only.

Out-of-range values throw.

### Methods

* **`estimateCycleTimeSeconds(roundTripDistanceMeters, piecesPerCycle)`**: Seconds per cycle, at least 0.25. It adds drive, intake, indexing, scoring and aiming time.
* **`expectedPointsPerSecond(roundTripDistanceMeters, piecesPerCycle, pointsPerPiece)`**: Points divided by cycle time.
* **`defenseSusceptibility(defenderMaxSpeedMps)`**: 0.05 to 1.0, higher is easier to defend.
* **`defenseValuePerSecond(expectedOpponentPps, defenderMaxSpeedMps, active)`**: Points per second your defense may deny. Returns 0 if the robot is not active.

Pieces are limited to 1 up to capacity. The drive is modeled as one speed-up and slow-down over the whole distance. Shooting on the move cuts aiming time to a quarter.

## EmpiricalBayesTeamEstimator

**Shrinkage** pulls a small sample toward a starting guess. Two matches should not fully overrule it. Bad input throws.

* **`normalNormalShrinkage(priorMean, sampleMean, sampleCount, withinTeamVariance, betweenTeamVariance)`**: Blends an average with the prior. **Variance** means spread. More matches trust your data more. Zero matches returns the prior.
* **`betaBinomialShrinkage(successes, trials, alpha0, beta0)`**: A success rate. `alpha0` and `beta0` are pretend successes and failures.
* **`huberMean(values)`**: An average that gives far-off values less weight. With one or two values it returns the median.
* **`estimateActiveAndReliability(samples, priorActiveRate, withinTeamVariance, betweenTeamVariance, disconnectAlpha0, disconnectBeta0)`**: A scoring rate and a disconnect chance.

The last method leaves disabled matches out of the rate. They still count toward the disconnect chance.

### MatchSample

One match result.

* **`metricValue`** (`double`): The number you measured.
* **`disabledOrDisconnected`** (`boolean`): The robot did not work.

### ActiveAndReliabilityEstimate

* **`shrunkenActiveRate`** (`double`): Blended rate.
* **`activeMatchCount`** (`int`): Working matches.
* **`disconnectProbability`** (`double`): 0 to 1.

## TbaEventCache

Event data saved to a file, so the robot needs no internet. TBA is The Blue Alliance. **OPR** estimates a team's point share. **EPA** is a Statbotics rating.

* **`eventKey`** (`String`): TBA event code.
* **`seasonYear`** (`int`): 2000 or later.
* **`generatedEpochSec`** (`long`): When it was made, in Unix seconds.
* **`matches`** (`Map<Integer, MatchScheduleEntry>`): Schedule by match number.
* **`statboticsPriors`** (`Map<Integer, StatboticsTeamPrior>`): Ratings by team.
* **`oprs`** (`Map<Integer, Double>`): OPR by team.

### Methods

* **`fromPath(path)`**: Reads the file. Throws `IOException` if it cannot.
* **`fromJson(json)`**: Reads text.
* **`rosterForMatch(matchNumber, ownTeamNumber)`**: A `MatchRoster`, or empty if the match or team is missing.
* **`priorForTeam(teamNumber)`**: An `Optional` rating.

`eventKey` and `seasonYear` are required. Bad values throw.

Both methods also read an `event_cache.json` file from the pit daemon. There, the year comes from `eventKey`.

### MatchScheduleEntry

* **`matchNumber`** (`int`): Above 0.
* **`redTeams`**, **`blueTeams`** (`List<Integer>`): The alliances.

### StatboticsTeamPrior

* **`teamNumber`** (`int`): Above 0.
* **`epaTotal`**, **`epaAuto`**, **`epaTeleop`**, **`epaEndgame`** (`double`): Ratings in points.
* **`normEpa`** (`double`): Normalized rating. It is `1500.0` when the file omits it.
* **`climbSuccessRate`** (`double`): 0 to 1. It is `0.5` when the file omits it.

## YaecePitSyncClient

Downloads the schedule, OPRs and ratings, then writes the cache file. Run it in the pits with internet. Never run it on the robot or the field network.

### Run it with Gradle

The `yaecePitSync` task is in the YAECE repository's `build.gradle`. Run it from a copy of YAECE. The vendordep does not add it to your robot project.

```sh
export TBA_AUTH_KEY=your_key_here
./gradlew yaecePitSync -PeventKey=2027mndu
```

* `-PeventKey`: Required.
* `-PseasonYear`: Default `2027`.
* `-PoutputFile`: Default `src/main/deploy/yaece/event_cache.json`, inside the folder you run from. Point it at your robot project.
* `-PtbaAuthKey`: Optional. Without it, the `TBA_AUTH_KEY` variable is used.

* `-PpitBundleDir`: Optional. A folder with files from the pit daemon. They are checked and copied, and nothing is downloaded. The other settings except `-PoutputFile` are not used.

Keep your key out of git.

### ETag files

An **ETag** is a version tag from a server. If nothing changed, the server answers `304` and the saved copy is reused.

The tags and saved replies go in `event_cache.json.etags.json`, next to the output.

{% hint style="warning" %}
If a server sends no ETag, the next run fails with `etag must be a non-blank string`. Delete the `.etags.json` file and run again.
{% endhint %}

### Java API

* **`new YaecePitSyncClient()`**: Uses the real TBA and Statbotics servers.
* **`new YaecePitSyncClient(tbaBaseUrl, statboticsBaseUrl)`**: Uses other addresses, for tests.
* **`syncEvent(eventKey, seasonYear, tbaAuthKey, outputPath)`**: Downloads and writes. Returns a `SyncResult`.
* **`stagePitBundle(bundleDirectory, outputPath)`**: Checks and copies the files of the pit daemon. Returns a `PitDaemonBundle`.
* **`main(args)`**: Command line: `--event`, `--year`, `--out`, `--tba-key`, `--pit-bundle-dir`. Unknown options throw.

An HTTP error throws `IOException`, and no cache file is written. Each request has a 15 s limit. Only qualification matches are kept.

**Constants:** `DEFAULT_TBA_BASE_URL`, `DEFAULT_STATBOTICS_BASE_URL`, `USER_AGENT`.

### SyncResult

* **`outputPath`** (`Path`): The file written.
* **`cache`** (`TbaEventCache`): The data read back.
* **`http200Count`** (`int`): Fresh downloads.
* **`http304Count`** (`int`): Reused copies.

## PitDaemonBundle

The `gears-scouting-2027` pit daemon writes two files, `event_cache.json` and `scouting_priors.json`. This loads both. They must be for the same event, and their `schemaVersion` must start with 1. Keys that YAECE does not know are ignored.

* **`eventCache`** (`TbaEventCache`): Schedule and ratings.
* **`teamPriors`** (`Map<Integer, PitTeamPrior>`): Scouting values by team.
* **`fromPitBundleDirectory(directory)`**: Loads both files from a folder.
* **`fromJson(eventCacheJson, scoutingPriorsJson)`**: Loads both from text.
* **`toRegistry(matchDurationSeconds)`**: A `ScoutingPriorRegistry` with every scouted team and its participation state.
* **`rosterForMatch(matchNumber, ownTeamNumber)`**: Resolves a [`MatchRoster`](#matchroster) from the event cache and applies `participating` flags from `teamPriors`.

## PitTeamPrior

One scouted team, with the numbers just as the file has them, plus an optional `participating` boolean (defaults to `true`).

* **`fromJson(json)`**, **`toJson()`**, **`withParticipating(participating)`**: Read, write, or toggle participation.
* **`toOpponentProfile(matchDurationSeconds)`**: Converts to an [`OpponentProfile`](#opponentprofile).
* **`applyTo(base)`**: Copies a [`RobotCapabilityProfile`](#robotcapabilityprofile) and sets its team, top speed, defense resistance and climb chance.

The file and `OpponentProfile` use different units, so `toOpponentProfile` changes three values:

* `priorBlendedEpa` is points per match. It becomes points per minute.
* `defenseSusceptibility` goes from 0 to 1, and 0.5 is normal. It becomes 0.5 to 1.5, and 1.0 is normal.
* `preferredSiteWeights` are shares, like 0.6 and 0.4. They become 1.2 and 0.8, so an average site is 1.0.
