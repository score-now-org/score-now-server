package com.scorenow.scorenow_api.domain.match.document.sportdetail.football;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Score;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord.Total;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;

public final class FootballMatchState {

    private FootballMatchState() {}

    public static FootballDetail selectPhase(FootballDetail detail, FootballPhase phase) {
        if (phase == FootballPhase.FULL_TIME) {
            return detail.withFootballClock(FootballClock.startPhase(phase));
        }

        FootballResultRecord previous = detail.getResultRecord();
        boolean shootOut = phase == FootballPhase.PENALTY_SHOOTOUT;
        boolean extraTime = isExtraTime(phase) || shootOut && hasExtraTime(detail);
        boolean regulation = phase == FootballPhase.EXTRA_TIME_WAITING
                || extraTime || shootOut && previous != null && previous.regulationEnded();

        return detail.toBuilder()
                .clock(FootballClock.startPhase(phase))
                .resultRecord(new FootballResultRecord(extraTime, shootOut, regulation, false, null, null))
                .shootOutScore(shootOut ? detail.getShootOutScore() : null)
                .build();
    }

    public static FootballDetail updateStatus(
            FootballDetail detail, MatchStatus previous, MatchStatus next, Integer home, Integer away) {
        if (previous == MatchStatus.ENDED && next != MatchStatus.ENDED) {
            return detail.toBuilder().resultRecord(null).shootOutScore(null).clock(null).build();
        }
        if (next != MatchStatus.ENDED || previous == MatchStatus.ENDED) {
            return detail;
        }

        FootballResultRecord history = detail.getResultRecord();
        FootballPhase phase = phase(detail);
        boolean extraTime = hasExtraTime(detail);
        boolean regulation = phase == FootballPhase.SECOND_HALF || phase == FootballPhase.EXTRA_TIME_WAITING
                || history != null && history.regulationEnded();
        boolean shootOut = hasShootOut(detail);
        Score finalShootOut = shootOut ? Score.from(detail.getShootOutScore()) : null;
        if (finalShootOut == null && history != null && history.ended()) {
            finalShootOut = history.finalShootOut();
        }
        Total total = administratorTotal(home, away);

        return finish(detail, extraTime, shootOut, regulation, total, finalShootOut);
    }

    public static FootballDetail correctScore(FootballDetail detail, Integer oldHome, Integer oldAway,
                                                Integer home, Integer away) {
        FootballResultRecord record = readFinal(detail, oldHome, oldAway);
        if (record.total() != null && record.total().score().matches(home, away)) {
            return detail;
        }
        return finish(detail, record.extraTimePlayed(), record.shootOutPlayed(), record.regulationEnded(),
                administratorTotal(home, away), record.finalShootOut());
    }

    public static FootballDetail updateShootOut(FootballDetail detail, MatchStatus status, Integer home, Integer away,
                                                 FootballShootOutScore score) {
        if (status == MatchStatus.ENDED) {
            FootballResultRecord record = readFinal(detail, home, away);
            return finish(detail, record.extraTimePlayed(), true, record.regulationEnded(),
                    record.total(), Score.from(score));
        }
        return detail.withShootOutScore(score);
    }

    public static FootballDetail finish(FootballDetail detail, boolean extraTime, boolean shootOut,
                                         boolean regulation, Total total, Score finalShootOut) {
        return detail.toBuilder()
                .resultRecord(new FootballResultRecord(extraTime, shootOut, regulation, true, total, finalShootOut))
                .shootOutScore(null)
                .build();
    }

    public static FootballResultRecord readFinal(FootballDetail detail, Integer home, Integer away) {
        FootballResultRecord record = detail.getResultRecord();
        if (record != null && record.ended()) {
            return record;
        }

        FootballPhase phase = phase(detail);
        // 과거 종료 기록은 별도 결과 문서 없이 승부차기 점수를 보관했다.
        boolean legacyFinal = record == null && (phase == null || phase == FootballPhase.FULL_TIME);
        Score finalShootOut = legacyFinal ? Score.from(detail.getShootOutScore()) : null;
        return new FootballResultRecord(hasExtraTime(detail), hasShootOut(detail),
                record != null && record.regulationEnded(), true, administratorTotal(home, away), finalShootOut);
    }

    public static boolean hasExtraTime(FootballDetail detail) {
        return isExtraTime(phase(detail))
                || detail.getResultRecord() != null && detail.getResultRecord().extraTimePlayed();
    }

    public static boolean hasShootOut(FootballDetail detail) {
        return phase(detail) == FootballPhase.PENALTY_SHOOTOUT || detail.getShootOutScore() != null
                || detail.getResultRecord() != null && detail.getResultRecord().shootOutPlayed();
    }

    private static FootballPhase phase(FootballDetail detail) {
        return detail.getClock() == null ? null : detail.getClock().getPhase();
    }

    private static boolean isExtraTime(FootballPhase phase) {
        return phase == FootballPhase.EXTRA_FIRST_HALF || phase == FootballPhase.EXTRA_SECOND_HALF
                || phase == FootballPhase.EXTRA_TIME_ENDED;
    }

    private static Total administratorTotal(Integer home, Integer away) {
        Score score = Score.of(home, away);
        return score == null ? null : new Total(score);
    }
}
