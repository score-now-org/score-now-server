package com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball;

import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import lombok.Getter;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

@Getter
public class BaseballInningScores {

    private final Map<BaseballHalfInning, Integer> scoresByHalfInning;

    private BaseballInningScores(Map<BaseballHalfInning, Integer> scoresByHalfInning) {
        this.scoresByHalfInning = Collections.unmodifiableMap(scoresByHalfInning);
    }

    public static BaseballInningScores initialize() {
        Map<BaseballHalfInning, Integer> inningScores = new EnumMap<>(BaseballHalfInning.class);

        for (BaseballHalfInning inning : BaseballHalfInning.values()) {
            inningScores.put(inning, null);
        }

        return new BaseballInningScores(inningScores);
    }

    public static BaseballInningScores of(Map<BaseballHalfInning, Integer> scores) {
        if (scores == null) {
            throw new BusinessException(ErrorCode.INVALID_PARAMETER, "이닝별 점수는 필수입니다.");
        }

        Map<BaseballHalfInning, Integer> copy = new EnumMap<>(BaseballHalfInning.class);
        for (var entry : scores.entrySet()) {
            if (entry.getKey() == null) {
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "이닝 정보는 필수입니다.");
            }

            Integer score = entry.getValue();
            if (score != null && score < 0) {
                throw new BusinessException(ErrorCode.INVALID_PARAMETER, "점수는 음수일 수 없습니다.");
            }

            copy.put(entry.getKey(), entry.getValue());
        }

        // 점수가 비어있는 이닝이 있다면 해당 이닝의 경우 null 로 채워준다.
        for (BaseballHalfInning halfInning : BaseballHalfInning.values()) {
            copy.putIfAbsent(halfInning, null);
        }

        return new BaseballInningScores(copy);
    }

    /**
     * 외부 API가 이번 응답에서 제공한 점수만 기존 데이터에 반영한다.
     * null은 데이터 미제공으로 간주하여 기존 값을 보존한다.
     */
    public BaseballInningScores mergeProvided(BaseballInningScores incoming) {
        if (incoming == null) {
            return this;
        }

        Map<BaseballHalfInning, Integer> merged = new EnumMap<>(BaseballHalfInning.class);
        merged.putAll(scoresByHalfInning);

        incoming.getScoresByHalfInning().forEach((halfInning, score) -> {
            if (score != null) {
                merged.put(halfInning, score);
            }
        });

        return BaseballInningScores.of(merged);
    }

    public BaseballInningScores swapSides() {
        Map<BaseballHalfInning, Integer> swapped = new EnumMap<>(BaseballHalfInning.class);
        for (int inning = BaseballHalfInning.getMinInning(); inning <= BaseballHalfInning.getMaxInning(); inning++) {
            BaseballHalfInning top = BaseballHalfInning.getTopInning(inning);
            BaseballHalfInning bottom = BaseballHalfInning.getBottomInning(inning);
            swapped.put(top, scoresByHalfInning.get(bottom));
            swapped.put(bottom, scoresByHalfInning.get(top));
        }
        return BaseballInningScores.of(swapped);
    }

    /**
     * 홈팀 총점을 계산한다. (Bottom)
     */
    public int totalHomeScore() {
        int total = 0;
        for (BaseballHalfInning halfInning : scoresByHalfInning.keySet()) {
            if (halfInning.getHalf() == BaseballHalfInning.Half.BOTTOM) {
                Integer score = scoresByHalfInning.get(halfInning);
                total = Math.addExact(total, score != null ? score : 0);
            }
        }

        return total;
    }

    /**
     * 어웨이팀 총점을 계산한다. (Top)
     */
    public int totalAwayScore() {
        int total = 0;
        for (BaseballHalfInning halfInning : scoresByHalfInning.keySet()) {
            if (halfInning.getHalf() == BaseballHalfInning.Half.TOP) {
                Integer score = scoresByHalfInning.get(halfInning);
                total = Math.addExact(total, score != null ? score : 0);
            }
        }

        return total;
    }

    /**
     * 이닝 별 점수 정보를 활용하여 현재 이닝 정보를 역산한다.
     */
    public BaseballHalfInning resolveCurrentHalfInning() {
        for (int inning = BaseballHalfInning.getMaxInning(); inning >= BaseballHalfInning.getMinInning(); inning--) {
            BaseballHalfInning bottom = BaseballHalfInning.getBottomInning(inning);
            if (scoresByHalfInning.get(bottom) != null) {
                return bottom;
            }
            BaseballHalfInning top = BaseballHalfInning.getTopInning(inning);
            if (scoresByHalfInning.get(top) != null) {
                return top;
            }
        }

        return null;
    }

    public Integer getHalfInningScore(BaseballHalfInning halfInning) {
        return scoresByHalfInning.get(halfInning);
    }

}
