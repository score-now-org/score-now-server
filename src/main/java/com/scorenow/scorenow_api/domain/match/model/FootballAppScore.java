package com.scorenow.scorenow_api.domain.match.model;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.FinishType;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Score;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;

public record FootballAppScore(Score shootOutScore, FinishType finishType) {

    public static FootballAppScore from(Match match, MatchDetailDocument detail) {
        if (detail != null && detail.getSportDetail() instanceof FootballDetail football) {
            FootballFinalResult result = football.getFinalResult();
            if (match.getStatusCode() == MatchStatus.ENDED && result != null) {
                return new FootballAppScore(result.confirmedShootOut(match.getHomeScore(), match.getAwayScore()),
                        result.finishType(match.getHomeScore(), match.getAwayScore()));
            }

            var score = football.getShootOutScore();
            if (score != null && score.getHomeScore() != null && score.getAwayScore() != null
                    && score.getHomeScore() >= 0 && score.getAwayScore() >= 0
                    && match.getStatusCode() == MatchStatus.IN_PLAY && football.getClock() != null
                    && football.getClock().getPhase() == FootballPhase.PENALTY_SHOOTOUT) {
                return new FootballAppScore(new Score(score.getHomeScore(), score.getAwayScore()), null);
            }
        }
        return new FootballAppScore(null, null);
    }
}
