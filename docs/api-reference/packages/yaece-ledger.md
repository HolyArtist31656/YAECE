---
description: "Keep a running estimate of both alliance scores and pick a defense style."
icon: clipboard-list
---

# yaece.ledger

This package tracks the score during a match. It mixes what your robot knows with numbers a person types in. Goals and sites come from [`SeasonConfig`](yaece-season.md#seasonconfig).

* [`MatchScoreLedger`](#matchscoreledger): The running score.
* [`ScoreProjection`](#scoreprojection): A guess at the final score.
* [`DefenseModeResolver`](#defensemoderesolver): Picks a defense style.
* [`OptimizationObjective`](#optimizationobjective): Chase points or Ranking Points.

## MatchScoreLedger

All times are **seconds since the match started**, not time left. Negative or non-finite times and values throw `IllegalArgumentException`. Unknown ids throw it too. The class is not thread-safe, so use it from one loop.

* **`new MatchScoreLedger(season)`**: An empty ledger.
* **`reset()`**: Clears everything. Call it before each match.

### Record your own scores

* **`recordSelfScored(siteId, pieceId, period, elapsedMatchSec)`**: Adds one piece at the site's normal points. It ignores scoring intervals.
* **`recordSelfScored(siteId, pieceId, period, elapsedMatchSec, dynamicScoring)`**: Also applies intervals and live switches. With `null`, neither applies. A closed site adds 0 points but still counts a piece.
* **`getSelfScoredCountAtSite(siteId)`**: Your pieces at one site.
* **`getSelfScoredPoints()`**: Your total points.

A site that does not accept the piece throws. Site capacity is not checked.

### Add what people see

* **`updateObservedAllianceScore(observedScore, timestampSec)`**: Your alliance's scoreboard. Older updates are ignored.
* **`updateTeammateEstimatedPoints(teammatePoints, timestampSec)`**: Points by partners so far. Older updates are ignored.
* **`updateTeammateSiteCount(siteId, teammateCount, timestampSec)`**: Partner pieces at a site. The latest call wins.
* **`updateObservedAllianceObjectiveCount(objectiveId, observedTotalCount, timestampSec)`**: Alliance progress on a goal. The latest call wins.
* **`updateOpponentObservedScore(observedScore, timestampSec)`**: Opponent scoreboard. These are kept as a history.
* **`updateOpponentObservedPieces(pieceId, estimatedTotalCount, timestampSec)`**: Opponent pieces so far. Each is worth the average teleop points for that piece.

Once you record any opponent score, piece counts no longer affect the opponent total.

### Read the estimates

* **`getEstimatedAllianceScore()`**: Your alliance total. Partner points are the larger of your direct guess and the site counts.
* **`getEstimatedOpponentScore()`**: The latest opponent number, or 0.
* **`getEstimatedSiteCount(siteId)`**: Your pieces plus partner pieces.
* **`getEstimatedObjectiveProgress(objectiveId)`**: Progress on a goal. A typed total can raise it.
* **`isObjectiveComplete(objectiveId)`**: `true` at the target.
* **`projectScores(currentTimestampSec)`**: Guesses both final scores.

{% hint style="warning" %}
A partner estimate made after a scoreboard reading can be counted twice. Example: scoreboard 10 at 10 s, then partners 30 at 20 s, gives 50.
{% endhint %}

Bonus points from objectives are not added to the alliance score.

### How projection works

Your rate is your score divided by the time so far. It is 0 in the first second.

The opponent rate is a best-fit line through their history. Newer points count more. With one reading, it is score divided by that reading's time. The rate stays between 0 and 15 points per second.

## ScoreProjection

A read-only record. Scores are points and rates are points per second.

* **`currentTimestampSec`** (`double`): When it was made.
* **`ourCurrentScore`**, **`opponentCurrentScore`** (`double`): Scores now. The opponent value is rolled forward from the last reading.
* **`ourScoringRatePps`**, **`opponentScoringRatePps`** (`double`): Rates.
* **`projectedOurFinalScore`**, **`projectedOpponentFinalScore`** (`double`): Final guesses.
* **`opponentProjectionConfidence`** (`double`): 0 to 1. More readings raise it, up to three. It fades as the last one ages.
* **`projectedMargin()`**: Your final guess minus theirs.
* **`currentMargin()`**: Your score now minus theirs.

With no opponent data, the opponent values and confidence are 0.

## DefenseModeResolver

* **`resolve(requestedMode, defenseConfig, projection)`**: Returns the defense style to use.

It follows these rules in order:

1. A request other than `AUTO_ADAPTIVE` is returned as is.
2. With no projection, or confidence under 0.25, use the season's preferred mode.
3. Leading by the lead margin or more gives `ZONE_DEFENSE`.
4. Trailing by the trail margin or more gives `HIGHEST_THREAT`.
5. Otherwise use the preferred mode.

One fresh opponent reading gives confidence 0.33, which is enough to act. A `null` mode or config throws.

## OptimizationObjective

* `MATCH_POINTS`: Favor match points.
* `RANKING_POINTS`: Also push toward unfinished Ranking Point goals that there is still time to reach.
