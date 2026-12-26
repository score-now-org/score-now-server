package com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Score;
import com.scorenow.scorenow_api.domain.match.dto.sync.FootballViewScores;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncStadium;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BetsViewSnapshotMapper;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsBaseballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair;

import java.util.Map;

public final class AutomaticBetsViewSnapshotMapper {
    private AutomaticBetsViewSnapshotMapper() {}

    public static MatchDetailSyncSnapshot football(
            Long matchId, BetsFootballViewResponse.ViewResult result, MatchDetailSyncStadium stadium, FootballDetail detail) {
        var normalized = BetsViewSnapshotMapper.football(matchId, SportCode.FOOTBALL, result, stadium, detail);
        return normalized.withViewScores(readFootballScores(result, normalized.status()), null);
    }

    public static MatchDetailSyncSnapshot baseball(
            Long matchId, BetsBaseballViewResponse.ViewResult result, MatchDetailSyncStadium stadium, BaseballDetail detail) {
        var normalized = BetsViewSnapshotMapper.baseball(matchId, SportCode.BASEBALL, result, stadium, detail);
        if (normalized.status() != MatchStatus.ENDED) {
            return normalized;
        }
        var run = result.getRunScore();
        BetsScorePair official = run == null ? null : BetsScorePair.parseParts(run.getHome(), run.getAway());
        if (official == null) {
            var summary = BetsScorePair.parse(result.getSs());
            official = summary == null ? null : new BetsScorePair(summary.away(), summary.home());
        }
        return normalized.withViewScores(null, official);
    }

    private static FootballViewScores readFootballScores(BetsFootballViewResponse.ViewResult result, MatchStatus status) {
        Map<String, BetsFootballViewResponse.Score> scores = result.getScores() == null ? Map.of() : result.getScores();
        var timer = result.getTimer();
        Integer md = timer == null ? null : timer.getMd();
        Score regulation = readScore(scores.get("2"));
        boolean regulationClockStopped = Integer.valueOf(1).equals(md) && Integer.valueOf(90).equals(timer.getTm())
                && "0".equals(timer.getTt());
        boolean regulationEnded = regulationClockStopped
                || (regulation != null && status == MatchStatus.ENDED);
        boolean extraTimePlayed = Integer.valueOf(3).equals(md)
                || (Integer.valueOf(2).equals(md) && (timer.isRunning() || (timer.getTm() != null && timer.getTm() > 90)))
                || scores.get("3") != null;
        boolean shootOutPlayed = Integer.valueOf(4).equals(md) || scores.containsKey("4");
        return new FootballViewScores(regulation, readScore(scores.get("3")), readScore(scores.get("4")),
                regulationEnded, extraTimePlayed, shootOutPlayed);
    }

    private static Score readScore(BetsFootballViewResponse.Score score) {
        BetsScorePair parsed = score == null ? null : BetsScorePair.parseParts(score.home(), score.away());
        return parsed == null ? null : new Score(parsed.home(), parsed.away());
    }

}
