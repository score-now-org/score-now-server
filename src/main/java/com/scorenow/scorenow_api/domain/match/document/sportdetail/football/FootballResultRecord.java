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

    public record Total(Score score, Source source) {}

    public MatchResult resolveResult(Integer homeScore, Integer awayScore) {
        if (!ended || total == null || !total.score.matches(homeScore, awayScore)) {
            return MatchResult.UNKNOWN;
        }
        if (!total.score.isDraw()) {
            return MatchResult.fromScore(homeScore, awayScore);
        }
        if (!shootOutPlayed) {
            return MatchResult.DRAW;
        }
        return finalShootOut == null
                ? MatchResult.UNKNOWN
                : MatchResult.fromScore(finalShootOut.home, finalShootOut.away);
    }
}
