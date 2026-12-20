package com.scorenow.scorenow_api.domain.match.dto.sync;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Score;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Source;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse.Timer;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair.PeriodScore;

import java.util.Map;
import java.util.Objects;

public record FootballFinishInput(
        Score regulation, Score extraTime, Score shootOut, Score fallback, boolean regulationEnded,
        boolean extraTimeObserved, boolean shootOutObserved, Source source
) {
    public static FootballFinishInput from(Map<String, PeriodScore> scores, String ss, Timer timer, Source source) {
        Map<String, PeriodScore> periods = scores == null ? Map.of() : scores;
        Integer mode = timer == null ? null : timer.getMd();
        boolean regulationEnded = Objects.equals(mode, 1) && Objects.equals(timer.getTm(), 90)
                && "0".equals(timer.getTt());
        return new FootballFinishInput(
                score(periods.get("2")), score(periods.get("3")), score(periods.get("4")),
                score(BetsScorePair.parse(ss)), regulationEnded,
                periods.containsKey("3") || Objects.equals(mode, 2) || Objects.equals(mode, 3),
                periods.containsKey("4") || Objects.equals(mode, 4), source
        );
    }

    private static Score score(PeriodScore score) {
        return score == null ? null : score(score.toPair());
    }

    private static Score score(BetsScorePair score) {
        return score == null ? null : new Score(score.home(), score.away());
    }
}
