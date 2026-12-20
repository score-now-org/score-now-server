package com.scorenow.scorenow_api.domain.match.document.sportdetail.football;

import java.util.Objects;

public record FootballFinalResult(Total total, ShootOut shootOut, boolean shootOutObserved) {

    public enum FinishType { REGULATION, EXTRA_TIME, PENALTY_SHOOTOUT }

    // 자동 관리 경기의 종료 조회는 관리자 편집과 View보다 우선한다.
    public enum Source { VIEW, ADMIN, ENDED }

    public record Score(int homeScore, int awayScore) {
        public boolean tied() {
            return homeScore == awayScore;
        }

        public boolean matches(Integer home, Integer away) {
            return Objects.equals(homeScore, home) && Objects.equals(awayScore, away);
        }
    }

    public record Total(Score score, FinishType period, boolean structured, Source source) {
        public boolean canReplace(Total current) {
            if (current == null) {
                return true;
            }
            if (structured != current.structured) {
                return structured;
            }
            return source.compareTo(current.source) >= 0;
        }
    }

    public record ShootOut(Score score, Source source) {
    }

    public FinishType finishType(Integer home, Integer away) {
        if (total == null || !total.score.matches(home, away)) {
            return null;
        }
        if (total.score.tied() && shootOutObserved) {
            return shootOut == null ? null : FinishType.PENALTY_SHOOTOUT;
        }
        return total.period;
    }

    public Score confirmedShootOut(Integer home, Integer away) {
        return finishType(home, away) == FinishType.PENALTY_SHOOTOUT ? shootOut.score : null;
    }
}
