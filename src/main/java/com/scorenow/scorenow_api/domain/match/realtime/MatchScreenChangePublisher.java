package com.scorenow.scorenow_api.domain.match.realtime;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.dto.sse.BaseballDetailChangedPayload;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.BaseballDetailEventProcessor;

import java.util.List;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.FinishType;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Score;
import com.scorenow.scorenow_api.domain.match.dto.response.statusdisplay.MatchStatusDisplayResponse;
import com.scorenow.scorenow_api.domain.match.dto.sse.FootballClockChangedPayload;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.model.FootballAppScore;
import com.scorenow.scorenow_api.domain.match.model.MatchAppScorePolicy;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class MatchScreenChangePublisher {

    private final MatchRealtimeEventPublisher publisher;
    private final MatchStatusDisplayResolver statusDisplay;
    private final FootballClockDisplayTextResolver clockDisplay;

    public void statusChanged(Match match, MatchDetailDocument detail) {
        State state = State.of(match, detail);
        publisher.publishMatchChanged(match.getId(), detail.getType(),
                Map.of("scoreboard", scoreboard(state, match, detail)));
    }

    public void football(State before, Match match, MatchDetailDocument oldDetail, MatchDetailDocument savedDetail,
            boolean clockCorrected) {
        State after = State.of(match, savedDetail);
        Map<String, Object> changes = new LinkedHashMap<>();
        if (!before.equals(after)) {
            changes.put("scoreboard", scoreboard(after, match, savedDetail));
        }

        FootballClock oldClock = before.status == MatchStatus.IN_PLAY ? clock(oldDetail) : null;
        FootballClock newClock = after.status == MatchStatus.IN_PLAY ? clock(savedDetail) : null;
        if ((after.status == MatchStatus.ENDED && before.status != after.status)
                || clockCorrected || clockChanged(oldClock, newClock)) {
            changes.put("clock", newClock == null ? null
                    : FootballClockChangedPayload.from(newClock, clockDisplay.resolve(newClock)));
        }
        publisher.publishMatchChanged(match.getId(), SportCode.FOOTBALL, changes);
    }

    public void baseball(State before, Match match, MatchDetailDocument oldDetail, MatchDetailDocument savedDetail) {
        State after = State.of(match, savedDetail);
        Map<String, Object> changes = new LinkedHashMap<>();
        if (!before.equals(after)) {
            changes.put("scoreboard", scoreboard(after, match, savedDetail));
        }

        BaseballDetail oldBaseball = baseballDetail(oldDetail);
        BaseballDetail newBaseball = baseballDetail(savedDetail);
        boolean inningChanged = BaseballDetailEventProcessor.isCommonChanged(oldBaseball, newBaseball);
        BaseballDetailChangedPayload detail = BaseballDetailChangedPayload.from(newBaseball);
        if (inningChanged) {
            changes.put("inning", new Inning(detail.getCurrentInning(), detail.getInningScores(),
                    detail.getHomeStats(), detail.getAwayStats()));
        }

        if (before.status == MatchStatus.IN_PLAY && hiddenPlayState(after.status)) {
            changes.put("playState", null);
        } else if (after.status == MatchStatus.IN_PLAY && newBaseball.isDetailedBroadcastEnabled()
                && (inningChanged || before.status != after.status
                    || BaseballDetailEventProcessor.isDetailChanged(oldBaseball, newBaseball))) {
            changes.put("playState", new PlayState(detail.getPitcher(), detail.getBatter(),
                    detail.getBaseStates(), detail.getCount()));
        }

        publisher.publishMatchChanged(match.getId(), SportCode.BASEBALL, changes);
    }

    private boolean hiddenPlayState(MatchStatus status) {
        return status == MatchStatus.ENDED || status == MatchStatus.CANCELLED
                || status == MatchStatus.ABANDONED || status == MatchStatus.POSTPONED;
    }

    private BaseballDetail baseballDetail(MatchDetailDocument detail) {
        return detail != null && detail.getSportDetail() instanceof BaseballDetail baseball
                ? baseball : BaseballDetail.empty();
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Inning(BaseballDetailChangedPayload.CurrentInning currentInning,
            List<BaseballDetailChangedPayload.InningScore> inningScores,
            BaseballDetailChangedPayload.Stats homeStats, BaseballDetailChangedPayload.Stats awayStats) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record PlayState(String pitcher, String batter, List<BaseballDetailChangedPayload.BaseState> baseStates,
            BaseballDetailChangedPayload.Count count) {
    }

    private FootballClock clock(MatchDetailDocument detail) {
        return detail != null && detail.getSportDetail() instanceof FootballDetail football ? football.getClock() : null;
    }

    private boolean clockChanged(FootballClock before, FootballClock after) {
        if (before == null || after == null) {
            return before != after;
        }
        return before.getPhase() != after.getPhase() || !Objects.equals(before.getRunning(), after.getRunning());
    }

    private Scoreboard scoreboard(State state, Match match, MatchDetailDocument detail) {
        return new Scoreboard(state.homeScore, state.awayScore, state.football.shootOutScore(), state.football.finishType(),
                state.status.name(), state.status.getDescription(),
                state.status == MatchStatus.IN_PLAY && detail != null && detail.getType() == SportCode.FOOTBALL
                        ? null : statusDisplay.resolve(match, detail));
    }

    public record State(MatchStatus status, Integer homeScore, Integer awayScore, FootballAppScore football,
            boolean processedFootballFinish) {
        public static State of(Match match, MatchDetailDocument detail) {
            MatchStatus status = match.getStatusCode();
            boolean processedFinish = status == MatchStatus.ENDED && detail != null
                    && detail.getSportDetail() instanceof FootballDetail football && football.getFinalResult() != null;
            return new State(status, MatchAppScorePolicy.resolveScore(status, match.getHomeScore()),
                    MatchAppScorePolicy.resolveScore(status, match.getAwayScore()), FootballAppScore.from(match, detail),
                    processedFinish);
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Scoreboard(Integer homeScore, Integer awayScore, Score shootOutScore, FinishType finishType,
            String statusCode, String statusName, MatchStatusDisplayResponse statusDisplay) {
    }
}
