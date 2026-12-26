package com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail.CalculatedScore;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import java.util.Objects;

public final class BaseballMatchState {
    private BaseballMatchState() {}

    public static BaseballDetail applyInnings(BaseballDetail current, BaseballInningScores provided,
                                              boolean firstFinish, boolean updateHalfInning) {
        BaseballInningScores previous = current.getInningScores();
        BaseballInningScores merged = previous;
        if (hasInnings(provided)) {
            merged = previous == null ? provided : previous.mergeProvided(provided);
        }
        boolean changed = merged != previous && (previous == null || merged.getScoresByHalfInning().entrySet().stream()
                .anyMatch(entry -> !Objects.equals(previous.getHalfInningScore(entry.getKey()), entry.getValue())));
        if (!changed && !firstFinish) {
            return current;
        }

        CalculatedScore score = calculate(merged);
        if (!changed && score.equals(current.getCalculatedScore())) {
            return current;
        }
        BaseballHalfInning halfInning = changed && updateHalfInning ? merged.resolveCurrentHalfInning() : null;
        return current.toBuilder()
                .inningScores(merged)
                .currentHalfInning(halfInning == null ? current.getCurrentHalfInning() : halfInning)
                .calculatedScore(score)
                .build();
    }

    public static BaseballDetail finishWithUnidentifiedTeams(BaseballDetail current) {
        if (hasInnings(current.getInningScores()) || current.getCalculatedScore() != null) {
            return current;
        }
        return current.toBuilder().calculatedScore(new CalculatedScore(null, null)).build();
    }

    public static boolean applyCalculatedScore(Match match, BaseballDetail detail) {
        CalculatedScore score = detail.getCalculatedScore();
        if (score == null || score.matches(match.getHomeScore(), match.getAwayScore())) {
            return false;
        }
        match.updateHomeScore(score.home());
        match.updateAwayScore(score.away());
        return true;
    }

    private static CalculatedScore calculate(BaseballInningScores innings) {
        if (!hasInnings(innings)) {
            return new CalculatedScore(null, null);
        }
        try {
            return new CalculatedScore(innings.totalHomeScore(), innings.totalAwayScore());
        } catch (ArithmeticException e) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "이닝별 점수 합계가 저장 가능한 범위를 넘었습니다.");
        }
    }

    private static boolean hasInnings(BaseballInningScores innings) {
        return innings != null && innings.getScoresByHalfInning().values().stream().anyMatch(Objects::nonNull);
    }
}
