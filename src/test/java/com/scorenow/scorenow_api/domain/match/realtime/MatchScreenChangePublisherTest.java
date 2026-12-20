package com.scorenow.scorenow_api.domain.match.realtime;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballCount;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballHalfInning;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballStats;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.Inning;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.PlayState;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.Scoreboard;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.State;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.BaseballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.MatchResultResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.InplayStatusDisplayResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.baseball.BaseballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MatchScreenChangePublisherTest {
    private final MatchRealtimeEventPublisher transport = mock(MatchRealtimeEventPublisher.class);
    private final MatchScreenChangePublisher screens = new MatchScreenChangePublisher(transport,
            new MatchStatusDisplayResolver(
                    new InplayStatusDisplayResolverRegistry(List.of(new BaseballInplayStatusDisplayResolver())),
                    new MatchResultResolverRegistry(List.of(new BaseballMatchResultResolver()))),
            new FootballClockDisplayTextResolver());

    @Test
    void 축구_득점만_바뀌면_같은_시계의_재동기화는_전송하지_않는다() {
        Match match = liveMatch();
        var before = document(FootballDetail.builder().clock(FootballClock.startPhase(FootballPhase.SECOND_HALF)).build());
        var after = document(FootballDetail.builder().clock(FootballClock.startPhase(FootballPhase.SECOND_HALF)).build());
        var state = State.of(match, before);
        match.updateAwayScore(2);

        screens.football(state, match, before, after, false);

        var changes = changes(SportCode.FOOTBALL);
        assertThat(changes).containsOnlyKeys("scoreboard");
        var score = (Scoreboard) changes.get("scoreboard");
        assertThat(score.awayScore()).isEqualTo(2);
        assertThat(score.statusDisplay()).isNull();
    }

    @Test
    void 축구_시계만_변경되면_clock만_보낸다() {
        Match match = liveMatch();
        var clock = FootballClock.startPhase(FootballPhase.SECOND_HALF);
        var before = document(FootballDetail.builder().clock(clock.toBuilder().running(false).build()).build());
        var after = document(FootballDetail.builder().clock(clock).build());

        screens.football(State.of(match, before), match, before, after, false);

        assertThat(changes(SportCode.FOOTBALL)).containsOnlyKeys("clock");
    }

    @Test
    void 경기_시작에_상태와_시계가_함께_바뀌면_한_메시지에_넣는다() {
        Match match = Match.builder().id(1L).homeScore(0).awayScore(0).statusCode(MatchStatus.NOT_STARTED).build();
        var before = document(FootballDetail.empty());
        var state = State.of(match, before);
        match.updateStatus(MatchStatus.IN_PLAY);
        var after = document(FootballDetail.builder().clock(FootballClock.startPhase(FootballPhase.FIRST_HALF)).build());

        screens.football(state, match, before, after, false);

        assertThat(changes(SportCode.FOOTBALL)).containsOnlyKeys("scoreboard", "clock");
    }

    @Test
    void 승부차기_진입에서_시계와_현재_승부차기_쌍을_같이_보낸다() {
        Match match = liveMatch();
        var before = document(FootballDetail.builder().clock(FootballClock.startPhase(FootballPhase.EXTRA_SECOND_HALF)).build());
        var after = document(FootballDetail.builder()
                .clock(FootballClock.startPhase(FootballPhase.PENALTY_SHOOTOUT))
                .shootOutScore(FootballShootOutScore.builder().homeScore(1).awayScore(1).build()).build());

        screens.football(State.of(match, before), match, before, after, false);

        var changes = changes(SportCode.FOOTBALL);
        assertThat(changes).containsOnlyKeys("clock", "scoreboard");
        var scoreboard = (Scoreboard) changes.get("scoreboard");
        assertThat(scoreboard.shootOutScore().homeScore()).isEqualTo(1);
        assertThat(scoreboard.finishType()).isNull();
    }

    @Test
    void 야구_교대는_기존_이닝표와_최신_HEB_그리고_초기화된_카운트를_제공한다() {
        Match match = liveMatch();
        var baseball = baseball();
        var updated = baseball.withCurrentHalfInning(BaseballHalfInning.THIRD_INNING_BOTTOM);
        screens.baseball(State.of(match, document(baseball)), match, document(baseball), document(updated));

        var changes = changes(SportCode.BASEBALL);
        assertThat(changes).containsOnlyKeys("inning", "playState");
        var inning = (Inning) changes.get("inning");
        assertThat(inning.currentInning().getCode()).isEqualTo("THIRD_INNING_BOTTOM");
        assertThat(inning.homeStats().getHits()).isEqualTo(7);
        assertThat(inning.inningScores().get(0).getAwayScore()).isEqualTo(1);
        assertThat(inning.inningScores().get(0).getHomeScore()).isZero();
        var play = (PlayState) changes.get("playState");
        assertThat(play.baseStates()).allMatch(base -> !base.isRunnerOnBase());
        assertThat(play.count().getBalls()).isZero();
    }

    @Test
    void 야구_공식_총점은_이닝표_합계와_독립적이다() {
        Match match = liveMatch();
        var baseball = baseball();
        var before = document(baseball);
        var state = State.of(match, before);
        match.updateHomeScore(8);
        var after = document(baseball.withCurrentHalfInning(BaseballHalfInning.THIRD_INNING_BOTTOM));

        screens.baseball(state, match, before, after);

        var changes = changes(SportCode.BASEBALL);
        assertThat(((Scoreboard) changes.get("scoreboard")).homeScore()).isEqualTo(8);
        assertThat(((Inning) changes.get("inning")).inningScores().get(0).getHomeScore()).isZero();
    }

    @Test
    void 야구_진행_중_카운트_단독_변경은_playState만_보낸다() {
        Match match = liveMatch();
        var baseball = baseball();
        var before = document(baseball);
        screens.baseball(State.of(match, before), match, before,
                document(baseball.withCount(new BaseballCount(3, 1, 2))));

        var changes = changes(SportCode.BASEBALL);
        assertThat(changes).containsOnlyKeys("playState");
        assertThat(((PlayState) changes.get("playState")).count().getBalls()).isEqualTo(3);
    }

    @Test
    void 야구_HEB와_중계설정의_단독_변경은_보낼_영역이_없다() {
        Match match = liveMatch();
        var baseball = baseball();
        var before = document(baseball);
        var updated = baseball.withStats(new BaseballStats(8, 0, 1), null)
                .withDetailedBroadcastEnabled(false);
        screens.baseball(State.of(match, before), match, before, document(updated));
        assertThat(changes(SportCode.BASEBALL)).isEmpty();
    }

    @Test
    void 야구_상세중계가_꺼진_경기의_이닝_교대는_중계판을_전송하지_않는다() {
        Match match = liveMatch();
        var baseball = baseball().withDetailedBroadcastEnabled(false);
        var before = document(baseball);
        var after = document(baseball.withCurrentHalfInning(BaseballHalfInning.THIRD_INNING_BOTTOM));
        screens.baseball(State.of(match, before), match, before, after);
        assertThat(changes(SportCode.BASEBALL)).containsOnlyKeys("inning");
    }

    @ParameterizedTest
    @EnumSource(value = MatchStatus.class, names = {"ENDED", "CANCELLED", "ABANDONED", "POSTPONED"})
    void 야구가_종료되면_중계판을_비운다(MatchStatus status) {
        Match match = liveMatch();
        var before = document(baseball());
        var state = State.of(match, before);
        match.updateStatus(status);
        screens.baseball(state, match, before, before);
        assertThat(changes(SportCode.BASEBALL)).containsOnlyKeys("scoreboard", "playState")
                .containsEntry("playState", null);
    }

    private BaseballDetail baseball() {
        return BaseballDetail.builder().currentHalfInning(BaseballHalfInning.THIRD_INNING_TOP)
                .inningScores(BaseballInningScores.of(Map.of(BaseballHalfInning.FIRST_INNING_TOP, 1,
                        BaseballHalfInning.FIRST_INNING_BOTTOM, 0)))
                .homeStats(new BaseballStats(7, 0, 1))
                .detailedBroadcastEnabled(true)
                .count(new BaseballCount(2, 1, 2)).build();
    }

    private Match liveMatch() {
        return Match.builder().id(1L).homeScore(2).awayScore(1).statusCode(MatchStatus.IN_PLAY).build();
    }

    private MatchDetailDocument document(SportDetail detail) {
        return MatchDetailDocument.builder().id(1L).type(detail.type()).sportDetail(detail).build();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private Map<String, Object> changes(SportCode sportCode) {
        ArgumentCaptor<Map<String, Object>> payload = ArgumentCaptor.forClass((Class) Map.class);
        verify(transport).publishMatchChanged(eq(1L), eq(sportCode), payload.capture());
        return payload.getValue();
    }
}
