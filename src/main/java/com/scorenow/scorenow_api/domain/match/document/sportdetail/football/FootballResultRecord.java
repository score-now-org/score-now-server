package com.scorenow.scorenow_api.domain.match.document.sportdetail.football;

import com.scorenow.scorenow_api.domain.match.entity.MatchResult;

import java.util.Objects;

public record FootballResultRecord(
        boolean extraTimePlayed,
        boolean shootOutPlayed,
        boolean regulationEnded,
        boolean ended,
        Total total,
        Score finalShootOut
) {
    public enum Source { REGULATION_PERIOD, REGULATION_SUMMARY, EXTRA_TIME_PERIOD }

    public record Score(int home, int away) {
        public static Score of(Integer home, Integer away) {
            return home == null || away == null || home < 0 || away < 0 ? null : new Score(home, away);
        }

        public static Score from(FootballShootOutScore score) {
            return score == null ? null : of(score.getHomeScore(), score.getAwayScore());
        }

        public boolean isDraw() {
            return home == away;
        }

        public boolean matches(Integer homeScore, Integer awayScore) {
            return Objects.equals(home, homeScore) && Objects.equals(away, awayScore);
        }

        public FootballShootOutScore asShootOutScore() {
            return FootballShootOutScore.builder().homeScore(home).awayScore(away).build();
        }
    }

    public record Total(Score score, Source source) {
        public static Total recordedScore(Score score) {
            // 구버전에서도 읽을 수 있도록 외부의 구간이나 요약으로 확정하지 않은 총점은 출처를 비운다.
            return new Total(score, null);
        }

        public boolean isRecordedScore() {
            return source == null;
        }
    }

    public MatchResult resolveResult(Integer homeScore, Integer awayScore) {
        if (!ended || total == null || !total.score.matches(homeScore, awayScore)) {
            return MatchResult.UNKNOWN;
        }
        if (!shootOutPlayed) {
            return MatchResult.fromScore(homeScore, awayScore);
        }
        return !total.score.isDraw() || finalShootOut == null || finalShootOut.isDraw()
                ? MatchResult.UNKNOWN
                : MatchResult.fromScore(finalShootOut.home, finalShootOut.away);
    }
}
