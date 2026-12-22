package com.scorenow.scorenow_api.domain.match.service.sportdetail.result;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinishType;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import org.springframework.stereotype.Component;

@Component
public class FootballMatchResultResolver implements MatchResultResolver {

    @Override
    public SportCode type() {
        return SportCode.FOOTBALL;
    }

    @Override
    public MatchResult resolveResult(Match match, MatchDetailDocument matchDetailDocument) {
        FootballDetail footballDetail = resolveFootballDetail(matchDetailDocument);
        FootballResultRecord result = resolveFinalRecord(match, footballDetail);
        if (result != null) {
            return result.resolveResult(match.getHomeScore(), match.getAwayScore());
        }

        FootballShootOutScore shootOutScore = footballDetail.getShootOutScore();

        if (hasShootOutScore(shootOutScore)) {
            return MatchResult.fromScore(
                    shootOutScore.getHomeScore(),
                    shootOutScore.getAwayScore());
        }

        return MatchResult.fromScore(
                match.getHomeScore(),
                match.getAwayScore());
    }

    public static FootballFinishType resolveFinishType(Match match, MatchDetailDocument document) {
        FootballResultRecord result = resolveFinalRecord(match, resolveFootballDetail(document));
        if (result == null || result.resolveResult(match.getHomeScore(), match.getAwayScore()) == MatchResult.UNKNOWN) {
            return null;
        }
        if (result.total().score().isDraw() && result.finalShootOut() != null) {
            return FootballFinishType.PENALTY_SHOOTOUT;
        }
        return result.extraTimePlayed() ? FootballFinishType.EXTRA_TIME : FootballFinishType.REGULATION;
    }

    public static FootballShootOutScore resolveShootOutScore(Match match, MatchDetailDocument document) {
        FootballDetail detail = resolveFootballDetail(document);
        if (match.getStatusCode() == MatchStatus.IN_PLAY) {
            return detail.getShootOutScore();
        }
        FootballResultRecord record = resolveFinalRecord(match, detail);
        if (record != null) {
            return resolveFinishType(match, document) == FootballFinishType.PENALTY_SHOOTOUT
                    ? record.finalShootOut().asShootOutScore() : null;
        }
        return match.getStatusCode() == MatchStatus.ENDED && hasShootOutScore(detail.getShootOutScore())
                ? detail.getShootOutScore() : null;
    }

    public static boolean hasFinalRecord(Match match, MatchDetailDocument document) {
        return resolveFinalRecord(match, resolveFootballDetail(document)) != null;
    }

    private static FootballResultRecord resolveFinalRecord(Match match, FootballDetail detail) {
        FootballResultRecord record = detail.getResultRecord();
        return match.getStatusCode() == MatchStatus.ENDED && !match.isManual() && record != null && record.ended()
                ? record : null;
    }

    private static FootballDetail resolveFootballDetail(MatchDetailDocument matchDetailDocument) {
        if (matchDetailDocument == null) {
            return FootballDetail.empty();
        }

        SportDetail sportDetail = matchDetailDocument.getSportDetail();
        if (sportDetail instanceof FootballDetail footballDetail) {
            return footballDetail;
        }

        return FootballDetail.empty();
    }

    private static boolean hasShootOutScore(FootballShootOutScore shootOutScore) {
        return shootOutScore != null
                && shootOutScore.getHomeScore() != null
                && shootOutScore.getAwayScore() != null
                && !shootOutScore.getHomeScore().equals(shootOutScore.getAwayScore());
    }
}
