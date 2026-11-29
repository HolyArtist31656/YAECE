# `yaece.ledger`

Public API types in `yaece.ledger` (4 types).

## `DefenseModeResolver` (`class`)

Resolves the concrete defensive strategy (`DefenseStrategyMode#HIGHEST_THREAT` vs. `DefenseStrategyMode#ZONE_DEFENSE`) from driver preference and live/projected score margins.

**Key constructors and methods:**

- `DefenseStrategyMode resolve( DefenseStrategyMode requestedMode, DefenseConfigSpec defenseConfig, ScoreProjection proj...`

## `MatchScoreLedger` (`class`)

Flexible, timestamp-aware self + alliance + opposing-alliance scoring ledger and opponent score extrapolator. Key reconciliation guarantees: Every self-scored piece is recorded with a match-elapsed timestamp so human Driver Station scoreboard observations...

**Key constructors and methods:**

- `MatchScoreLedger(SeasonConfig season)`
- `void reset()`
- `void recordSelfScored( String siteId, String pieceId, MatchPeriod period, double elapsedMatchSec)`
- `void recordSelfScored( String siteId, String pieceId, MatchPeriod period, double elapsedMatchSec, DynamicScoringState...`
- `int getSelfScoredCountAtSite(String siteId)`
- `double getSelfScoredPoints()`
- `void updateObservedAllianceScore(double observedScore, double timestampSec)`
- `void updateTeammateEstimatedPoints(double teammatePoints, double timestampSec)`
- `void updateTeammateSiteCount(String siteId, int teammateCount, double timestampSec)`
- `void updateObservedAllianceObjectiveCount( String objectiveId, int observedTotalCount, double timestampSec)`
- `void updateOpponentObservedScore(double observedScore, double timestampSec)`
- `void updateOpponentObservedPieces( String pieceId, int estimatedTotalCount, double timestampSec)`
- `double getEstimatedAllianceScore()`
- `int getEstimatedSiteCount(String siteId)`
- `int getEstimatedObjectiveProgress(String objectiveId)`
- `boolean isObjectiveComplete(String objectiveId)`
- `ScoreProjection projectScores(double currentTimestampSec)`

## `OptimizationObjective` (`enum`)

Runtime toggle controlling whether YAECE optimizes for Match Points or Ranking Points.

## `ScoreProjection` (`record`)

Immutable snapshot of reconciled current alliance/opponent scores and extrapolated end-of-match projections.

**Key constructors and methods:**

- `double projectedMargin()`
- `double currentMargin()`
