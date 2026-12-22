package com.scorenow.scorenow_api.domain.match.service.sportdetail.result;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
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

    public static FootballResultRecord resolve(FootballDetail current, MatchDetailSyncSnapshot snapshot) {
        FootballViewScores input = snapshot.footballViewScores();
        FootballResultRecord previous = current.getResultRecord();
        FootballClock clock = current.getClock();
        FootballPhase phase = clock == null ? null : clock.getPhase();
        boolean extraTimePlayed = input.extraTimePlayed()
                || phase == FootballPhase.EXTRA_FIRST_HALF || phase == FootballPhase.EXTRA_SECOND_HALF
                || (previous != null && previous.extraTimePlayed());
        boolean shootOutPlayed = input.shootOutPlayed() || phase == FootballPhase.PENALTY_SHOOTOUT
                || current.getShootOutScore() != null || (previous != null && previous.shootOutPlayed());
        boolean regulationEnded = input.regulationEnded() || (previous != null && previous.regulationEnded());
        boolean ended = snapshot.status() == MatchStatus.ENDED;
        if (!ended) {
            // MongoDB에 먼저 저장한 종료 결과를 진행 응답이 덮지 않도록 별도로 보존한다.
            return new FootballResultRecord(extraTimePlayed, shootOutPlayed, regulationEnded,
                    previous != null && previous.ended(), previous == null ? null : previous.total(),
                    previous == null ? null : previous.finalShootOut());
        }

        Total total = resolveTotal(input, previous, snapshot, extraTimePlayed, shootOutPlayed, regulationEnded);
        Score shootOut = input.shootOut();
        if (shootOut == null || shootOut.isDraw()) {
            shootOut = previous == null ? null : previous.finalShootOut();
        }
        if (total != null && !total.score().isDraw() && shootOut != null) {
            log.warn("축구 종료 점수 불일치. matchId={}, total={}, shootOut={}", snapshot.matchId(), total.score(), shootOut);
            shootOut = null;
        }
        return new FootballResultRecord(extraTimePlayed, shootOutPlayed, regulationEnded, true, total, shootOut);
    }

    private static Total resolveTotal(FootballViewScores input, FootballResultRecord previous,
            MatchDetailSyncSnapshot snapshot, boolean extraTimePlayed, boolean shootOutPlayed, boolean regulationEnded) {
        Total stored = previous == null ? null : previous.total();
        if (input.extraTime() != null) {
            return new Total(input.extraTime(), Source.EXTRA_TIME_PERIOD);
        }
        if (extraTimePlayed) {
            return stored != null && stored.source() == Source.EXTRA_TIME_PERIOD ? stored : null;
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
