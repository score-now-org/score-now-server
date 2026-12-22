package com.scorenow.scorenow_api.domain.match.dto.sync;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Score;

public record FootballViewScores(
        Score regulation,
        Score extraTime,
        Score shootOut,
        boolean regulationEnded,
        boolean extraTimePlayed,
        boolean shootOutPlayed
) {}
