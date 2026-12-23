package com.scorenow.scorenow_api.domain.match.service.sportdetail.result;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballMatchState;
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
        return resolve(match, matchDetailDocument);
    }

    public static MatchResult resolve(Match match, MatchDetailDocument document) {
        if (match.getStatusCode() != MatchStatus.ENDED) {
            return MatchResult.UNKNOWN;
        }
        return readFinal(match, document).resolveResult(match.getHomeScore(), match.getAwayScore());
    }

    public static FootballFinishType resolveFinishType(Match match, MatchDetailDocument document) {
        if (resolve(match, document) == MatchResult.UNKNOWN) {
            return null;
        }
        FootballResultRecord result = readFinal(match, document);
        if (result.shootOutPlayed()) {
            return FootballFinishType.PENALTY_SHOOTOUT;
        }
        if (result.extraTimePlayed()) {
            return FootballFinishType.EXTRA_TIME;
        }
        return result.regulationEnded() || result.total().source() == FootballResultRecord.Source.REGULATION_PERIOD
                || result.total().source() == FootballResultRecord.Source.REGULATION_SUMMARY
                ? FootballFinishType.REGULATION : null;
    }

    public static FootballShootOutScore resolveShootOutScore(Match match, MatchDetailDocument document) {
        if (match.getStatusCode() == MatchStatus.IN_PLAY) {
            return resolveFootballDetail(document).getShootOutScore();
        }
        return resolveFinishType(match, document) == FootballFinishType.PENALTY_SHOOTOUT
                ? readFinal(match, document).finalShootOut().asShootOutScore() : null;
    }

    public static boolean hasFinalRecord(Match match, MatchDetailDocument document) {
        FootballResultRecord record = resolveFootballDetail(document).getResultRecord();
        return match.getStatusCode() == MatchStatus.ENDED && record != null && record.ended();
    }

    private static FootballResultRecord readFinal(Match match, MatchDetailDocument document) {
        return FootballMatchState.readFinal(resolveFootballDetail(document), match.getHomeScore(), match.getAwayScore());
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

}
