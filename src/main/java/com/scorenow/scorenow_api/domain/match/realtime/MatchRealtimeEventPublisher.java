package com.scorenow.scorenow_api.domain.match.realtime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.scorenow.scorenow_api.domain.match.dto.sse.*;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

import static com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventType.*;

@Component
@RequiredArgsConstructor
public class MatchRealtimeEventPublisher {

    private final MatchSseEmitterRegistry registry;
    private final ApplicationEventPublisher events;

    public void publishMatchChanged(Long matchId, SportCode sportCode, Map<String, Object> changes) {
        if (changes.isEmpty()) {
            return;
        }
        Map<String, Object> data = Collections.unmodifiableMap(new LinkedHashMap<>(changes));
        Runnable send = () -> registry.sendToMatch(matchId, MATCH_CHANGED.name(),
                new MatchChangedEvent(MATCH_CHANGED.name(), matchId, sportCode, Instant.now(), data),
                MatchSseEmitterRegistry.Format.CHANGES);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            send.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                send.run();
            }
        });
    }

    public record MatchChangedEvent(String type, Long matchId, SportCode sportCode,
            @JsonFormat(shape = JsonFormat.Shape.STRING) Instant publishedAt,
            @JsonInclude(value = JsonInclude.Include.ALWAYS, content = JsonInclude.Include.ALWAYS)
            Map<String, Object> data) {
    }

    private void publish(MatchRealtimeEvent<?> event) {
        registry.sendToMatch(event.getMatchId(), event.getType(), event);
        events.publishEvent(event);
    }

    /**
     * 중계 멘트 변경 이벤트 발행
     */
    public void publishCommentaryChanged(Long matchId, String commentaryId, String content, boolean highlighted, String imageUrl) {
        MatchCommentaryChangedPayload payload = MatchCommentaryChangedPayload.builder()
                .commentaryId(commentaryId)
                .content(content)
                .highlighted(highlighted)
                .imageUrl(imageUrl)
                .build();

        MatchRealtimeEvent<MatchCommentaryChangedPayload> data =
                MatchRealtimeEvent.of(COMMENTARY_CHANGED, matchId, payload);

        publish(data);
    }

    /**
     * 경기 점수 변경 이벤트 발행
     */
    public void publishScoreChanged(
            Long matchId,
            Integer homeScore,
            Integer awayScore) {

        MatchScoreChangedPayload payload = MatchScoreChangedPayload.builder()
                .homeScore(homeScore)
                .awayScore(awayScore)
                .build();

        MatchRealtimeEvent<MatchScoreChangedPayload> data =
                MatchRealtimeEvent.of(SCORE_CHANGED, matchId, payload);

        publish(data);
    }

    /**
     * 경기 상태 변경 이벤트 발행
     */
    public void publishMatchStatusChanged(Long matchId, MatchStatus matchStatus, String displayText) {

        MatchStatusChangedPayload payload = MatchStatusChangedPayload.builder()
                .statusCode(matchStatus.name())
                .statusName(matchStatus.getDescription())
                .displayText(displayText)
                .build();

        MatchRealtimeEvent<MatchStatusChangedPayload> data =
                MatchRealtimeEvent.of(MATCH_STATUS_CHANGED, matchId, payload);

        publish(data);
    }

    /**
     * 축구 경기 시간 변경 이벤트 발행
     * [이벤트 발행 조건]
     * 1. 축구 경기 시간 정보가 새로 생길 때
     * 2. Phase 가 바뀔 때
     * 3. running 상태가 바뀔 때
     * 4. 관리자 수동 시간 보정
     */
    public void publishFootballClockChanged(Long matchId, FootballClock newFootballClock, String displayText) {
        if (newFootballClock == null) {
            return;
        }

        FootballClockChangedPayload payload = FootballClockChangedPayload.from(newFootballClock, displayText);

        MatchRealtimeEvent<FootballClockChangedPayload> data = MatchRealtimeEvent.of(FOOTBALL_CLOCK_CHANGED, matchId, payload);

        registry.sendToMatch(matchId, FOOTBALL_CLOCK_CHANGED.name(), data);
    }

    /**
     * 축구 승부차기 스코어 변경 이벤트 발행
     */
    public void publishFootballShootOutScoreChanged(Long matchId, FootballShootOutScore newShootOutScore) {
        if (newShootOutScore == null) {
            return;
        }

        FootballShootOutScoreChangePayload payload = FootballShootOutScoreChangePayload.builder()
                .homeShootOutScore(newShootOutScore.getHomeScore())
                .awayShootOutScore(newShootOutScore.getAwayScore())
                .build();

        MatchRealtimeEvent<FootballShootOutScoreChangePayload> data = MatchRealtimeEvent.of(FOOTBALL_SHOOT_OUT_SCORE_CHANGED, matchId, payload);

        publish(data);
    }

    /**
     * 야구 상세 정보 변경 이벤트 발행
     * [이벤트 발행 조건]
     * 1. 이닝 변경
     * 2. 이닝 별 점수 변경
     * 3. 볼/아웃 카운트 변경
     * 4. 주자 진루 현황 변경
     * 5. 투수/타자 변경
     */
    public void publishBaseballDetailChanged(Long matchId, BaseballDetail baseballDetail) {
        if (baseballDetail == null) {
            return;
        }

        BaseballDetailChangedPayload payload = BaseballDetailChangedPayload.from(baseballDetail);

        MatchRealtimeEvent<BaseballDetailChangedPayload> data = MatchRealtimeEvent.of(BASEBALL_DETAIL_CHANGED, matchId, payload);

        registry.sendToMatch(matchId, BASEBALL_DETAIL_CHANGED.name(), data);
    }
}
