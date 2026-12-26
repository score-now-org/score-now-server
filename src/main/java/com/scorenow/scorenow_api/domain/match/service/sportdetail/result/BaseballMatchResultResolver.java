package com.scorenow.scorenow_api.domain.match.service.sportdetail.result;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import org.springframework.stereotype.Component;

@Component
public class BaseballMatchResultResolver implements MatchResultResolver {
    @Override
    public SportCode type() {
        return SportCode.BASEBALL;
    }

    @Override
    public MatchResult resolveResult(Match match, MatchDetailDocument matchDetailDocument) {
        return resolve(match, matchDetailDocument);
    }

    public static MatchResult resolve(Match match, MatchDetailDocument document) {
        if (match.getStatusCode() != MatchStatus.ENDED) {
            return MatchResult.UNKNOWN;
        }
        if (document != null && document.getSportDetail() instanceof BaseballDetail detail
                && detail.getCalculatedScore() != null
                && !detail.getCalculatedScore().matches(match.getHomeScore(), match.getAwayScore())) {
            return MatchResult.UNKNOWN;
        }
        return MatchResult.fromScore(
                match.getHomeScore(),
                match.getAwayScore()
        );
    }
}
