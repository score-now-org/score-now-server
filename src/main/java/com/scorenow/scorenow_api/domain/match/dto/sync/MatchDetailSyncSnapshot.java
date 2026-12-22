package com.scorenow.scorenow_api.domain.match.dto.sync;

import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair;

public record MatchDetailSyncSnapshot(
        DataOrigin dataOrigin,
        SportCode sportCode,
        Long matchId,
        String externalSportId,
        String externalHomeTeamId,
        String externalAwayTeamId,
        Integer homeScore,
        Integer awayScore,
        MatchStatus status,
        MatchDetailSyncStadium stadium,
        SportDetail sportDetail,
        FootballViewScores footballViewScores,
        BetsScorePair baseballFinalScore
) {
    public MatchDetailSyncSnapshot(DataOrigin dataOrigin, SportCode sportCode, Long matchId, String externalSportId,
            String externalHomeTeamId, String externalAwayTeamId, Integer homeScore, Integer awayScore,
            MatchStatus status, MatchDetailSyncStadium stadium, SportDetail sportDetail) {
        this(dataOrigin, sportCode, matchId, externalSportId, externalHomeTeamId, externalAwayTeamId,
                homeScore, awayScore, status, stadium, sportDetail, null, null);
    }

    public MatchDetailSyncSnapshot withViewScores(FootballViewScores football, BetsScorePair baseball) {
        return new MatchDetailSyncSnapshot(dataOrigin, sportCode, matchId, externalSportId, externalHomeTeamId,
                externalAwayTeamId, homeScore, awayScore, status, stadium, sportDetail, football, baseball);
    }
}
