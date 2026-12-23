package com.scorenow.scorenow_api.domain.match.service.sportdetail.result;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballMatchState;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Score;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Total;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Source;
import com.scorenow.scorenow_api.domain.match.dto.sync.FootballViewScores;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public final class FootballViewResultPolicy {
    private FootballViewResultPolicy() {}

    public static FootballDetail apply(FootballDetail current, FootballDetail merged, MatchDetailSyncSnapshot snapshot) {
        FootballViewScores input = snapshot.footballViewScores();
        if (input == null) {
            return merged;
        }

        FootballResultRecord previous = current.getResultRecord();
        boolean extraTimePlayed = input.extraTimePlayed() || FootballMatchState.hasExtraTime(current);
        boolean shootOutPlayed = input.shootOutPlayed() || FootballMatchState.hasShootOut(current);
        boolean regulationEnded = input.regulationEnded() || (previous != null && previous.regulationEnded());
        if (snapshot.status() != MatchStatus.ENDED) {
            // MongoDB에 먼저 저장한 종료 결과는 유효한 종료 응답이 올 때까지 유지한다.
            FootballResultRecord progress = previous != null && previous.ended() ? previous
                    : new FootballResultRecord(extraTimePlayed, shootOutPlayed, regulationEnded, false, null, null);
            if (shootOutPlayed && input.shootOut() != null) {
                merged = merged.withShootOutScore(input.shootOut().asShootOutScore());
            }
            return merged.toBuilder().resultRecord(progress).build();
        }

        Total total = resolveTotal(input, previous, snapshot, extraTimePlayed, shootOutPlayed, regulationEnded);
        Score shootOut = input.shootOut();
        if (shootOut == null || shootOut.isDraw()) {
            shootOut = previous == null ? null : previous.finalShootOut();
        }
        if (total != null && !total.score().isDraw() && shootOut != null) {
            log.warn("축구 종료 점수 불일치. matchId={}, total={}, shootOut={}", snapshot.matchId(), total.score(), shootOut);
        }

        return FootballMatchState.finish(merged, extraTimePlayed, shootOutPlayed, regulationEnded, total, shootOut);
    }

    private static Total resolveTotal(FootballViewScores input, FootballResultRecord previous,
            MatchDetailSyncSnapshot snapshot, boolean extraTimePlayed, boolean shootOutPlayed, boolean regulationEnded) {
        Total stored = previous == null ? null : previous.total();
        if (input.extraTime() != null) {
            return new Total(input.extraTime(), Source.EXTRA_TIME_PERIOD);
        }
        if (extraTimePlayed) {
            return stored != null && (stored.source() == Source.EXTRA_TIME_PERIOD
                    || stored.isRecordedScore() && previous.extraTimePlayed()) ? stored : null;
        }
        if (input.regulation() != null) {
            return new Total(input.regulation(), Source.REGULATION_PERIOD);
        }
        if (stored != null && stored.source() == Source.REGULATION_PERIOD) {
            return stored;
        }
        if (regulationEnded && !shootOutPlayed && snapshot.homeScore() != null && snapshot.awayScore() != null) {
            return new Total(new Score(snapshot.homeScore(), snapshot.awayScore()), Source.REGULATION_SUMMARY);
        }
        return stored;
    }
}
