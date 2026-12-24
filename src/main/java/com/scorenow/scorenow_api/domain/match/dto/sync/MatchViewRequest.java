package com.scorenow.scorenow_api.domain.match.dto.sync;

import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;

import java.util.Objects;

import static com.scorenow.scorenow_api.domain.common.enums.DataOrigin.BETS;

public record MatchViewRequest(Long matchId, String apiMatchId, Long sportId, MatchStatus status) {
    public static MatchViewRequest from(Match match) {
        return new MatchViewRequest(match.getId(), match.getApiMatchId(), match.getSportId(), match.getStatusCode());
    }

    public static boolean isEligible(Match match) {
        return match.getDataOrigin() == BETS && !match.isManual() && match.isActive()
                && match.getApiMatchId() != null && !match.getApiMatchId().isBlank();
    }

    public boolean stillAppliesTo(Match match) {
        return isEligible(match) && status == match.getStatusCode()
                && Objects.equals(apiMatchId, match.getApiMatchId()) && Objects.equals(sportId, match.getSportId());
    }
}
