package com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer;

import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Source;
import com.scorenow.scorenow_api.domain.match.dto.sync.FootballFinishInput;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncStadium;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsBaseballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair;

public final class BetsViewSnapshotMapper {
    private BetsViewSnapshotMapper() {
    }

    public static MatchDetailSyncSnapshot football(
            Long matchId, SportCode sportCode, BetsFootballViewResponse.ViewResult result,
            MatchDetailSyncStadium stadium, FootballDetail detail) {
        BetsScorePair score = BetsScorePair.parse(result.getSs());
        MatchStatus status = MatchStatus.fromCode(result.getTimeStatus());
        return new MatchDetailSyncSnapshot(
                DataOrigin.BETS,
                sportCode,
                matchId,
                result.getSportId(),
                result.getHomeTeam() == null ? null : result.getHomeTeam().getId(),
                result.getAwayTeam() == null ? null : result.getAwayTeam().getId(),
                score == null ? null : score.home(),
                score == null ? null : score.away(),
                status,
                stadium,
                detail,
                status == MatchStatus.ENDED
                        ? FootballFinishInput.from(result.getScores(), result.getSs(), result.getTimer(), Source.VIEW)
                        : null
        );
    }

    public static MatchDetailSyncSnapshot baseball(
            Long matchId, SportCode sportCode, BetsBaseballViewResponse.ViewResult result,
            MatchDetailSyncStadium stadium, BaseballDetail detail) {
        return new MatchDetailSyncSnapshot(
                DataOrigin.BETS,
                sportCode,
                matchId,
                result.getSportId(),
                result.getHomeTeam() == null ? null : result.getHomeTeam().getId(),
                result.getAwayTeam() == null ? null : result.getAwayTeam().getId(),
                result.getHomeScore(),
                result.getAwayScore(),
                MatchStatus.fromCode(result.getTimeStatus()),
                stadium,
                detail
        );
    }
}
