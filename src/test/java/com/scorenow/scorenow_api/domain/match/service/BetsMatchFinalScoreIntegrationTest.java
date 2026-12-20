package com.scorenow.scorenow_api.domain.match.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.fasterxml.jackson.databind.JsonNode;
import com.scorenow.scorenow_api.domain.match.controller.MatchRealtimeController;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
import com.scorenow.scorenow_api.domain.match.entity.FeaturedMatch;
import com.scorenow.scorenow_api.domain.match.entity.FeaturedMatchType;
import com.scorenow.scorenow_api.domain.match.realtime.MatchSseEmitterRegistry;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher.State;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.football.FootballInplayStatusDisplayResolver;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.http.MediaType;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.league.service.standings.TeamStandingLookupService;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.FinishType;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinalResult.Score;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BetsViewSnapshotMapper;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair.PeriodScore;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.scorenow.scorenow_api.domain.match.dto.MatchSyncLeagueTarget;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppItemResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.statusdisplay.EndedStatusDisplayDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchCommentaryRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.service.appresponse.MatchAppSportResponseMapperRegistry;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.MatchResultResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.InplayStatusDisplayResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsAppQueryService;
import com.scorenow.scorenow_api.domain.sport.entity.Sport;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.stadium.repository.StadiumRepository;
import com.scorenow.scorenow_api.domain.stadium.service.StadiumCacheService;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.team.service.TeamExternalLookupService;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsEventResponse;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.mock;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:bets-final-score;MODE=MySQL")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        FootballMatchFinalizer.class, EndedMatchSyncProcessor.class, MatchDetailService.class, MatchAppQueryService.class,
        MatchAppSportResponseMapperRegistry.class, MatchStatusDisplayResolver.class,
        InplayStatusDisplayResolverRegistry.class, MatchResultResolverRegistry.class, FootballMatchResultResolver.class,
        FootballInplayStatusDisplayResolver.class, FootballClockDisplayTextResolver.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BetsMatchFinalScoreIntegrationTest {

    private static final LocalDateTime START_AT = LocalDateTime.of(2026, 11, 5, 18, 30);

    @Autowired private MatchAppQueryService appQueryService;
    @Autowired private MatchStatusDisplayResolver statusDisplayResolver;
    @Autowired private FootballClockDisplayTextResolver clockDisplayResolver;
    @Autowired private EndedMatchSyncProcessor endedProcessor;
    @Autowired private MatchDetailService matchDetailService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;

    @MockBean private MatchScreenChangePublisher screenChanges;
    @MockBean private MatchDetailRepository detailRepository;
    @MockBean private MatchCommentaryRepository commentaryRepository;
    @MockBean private MatchRealtimeEventPublisher eventPublisher;
    @MockBean private SportDetailEventProcessorRegistry sportEventProcessors;
    @MockBean private TeamExternalLookupService teamExternalLookupService;
    @MockBean private StadiumCacheService stadiumCacheService;
    @MockBean private StadiumRepository stadiumRepository;
    @MockBean private TeamStandingLookupService teamStandingLookupService;
    @MockBean private MatchOddsAppQueryService matchOddsAppQueryService;
    @MockBean private JPAQueryFactory queryFactory;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongoMappingContext;

    @Test
    void Ended_구간_총점은_ss보다_우선한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        var event = new ObjectMapper().readValue("""
                {"time_status":"3","ss":"1-1","league":{"id":"100"},
                 "scores":{"3":{"home":"2","away":"1"}}}
                """, BetsEventResponse.Event.class);
        event.setId(match.getApiMatchId());

        assertThat(endedProcessor.process(leagueTarget(match), event)).isTrue();
        assertThat(assertAppScore(match, 2, 1).statusDisplay().getDisplayText()).isEqualTo("연장 홈승");
    }

    @ParameterizedTest
    @CsvSource({"true, 1, 2", "false, 1, 2", "true, 3, 1", "false, 1, 3"})
    void View와_Ended의_저장_순서와_관계없이_앱은_Ended_최종_점수를_읽는다(
            boolean viewFirst, int viewHomeScore, int finalHomeScore) {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        Long matchId = match.getId();
        givenFootballDetail(matchId, null);

        MatchDetailSyncSnapshot closingView = new MatchDetailSyncSnapshot(
                DataOrigin.BETS, SportCode.FOOTBALL, matchId, "1", null, null,
                viewHomeScore, 1, MatchStatus.ENDED, null, FootballDetail.empty());

        if (viewFirst) {
            matchDetailService.updateInplayMatchDetail(closingView);
            assertAppScore(match, viewHomeScore, 1);
            verify(eventPublisher).publishScoreChanged(matchId, viewHomeScore, 1);
            verify(eventPublisher).publishMatchStatusChanged(
                    matchId, MatchStatus.ENDED, viewHomeScore == 1 ? "무승부" : "홈승");
            verifyNoMoreInteractions(eventPublisher);
            clearInvocations(eventPublisher);
        }

        assertThat(endedProcessor.process(leagueTarget(match), endedEvent(match, finalHomeScore + "-1"))).isTrue();
        int homeScoreBeforeEnded = viewFirst ? viewHomeScore : match.getHomeScore();
        if (finalHomeScore != homeScoreBeforeEnded) {
            verify(eventPublisher).publishScoreChanged(matchId, finalHomeScore, 1);
        }
        if (!viewFirst) {
            verify(eventPublisher).publishMatchStatusChanged(matchId, MatchStatus.ENDED, "종료");
            verifyNoMoreInteractions(eventPublisher);
            clearInvocations(eventPublisher, detailRepository, sportEventProcessors);
            matchDetailService.updateInplayMatchDetail(new MatchDetailSyncSnapshot(
                    DataOrigin.BETS, SportCode.FOOTBALL, matchId, "1", null, null,
                    viewHomeScore, 1, MatchStatus.IN_PLAY, null, FootballDetail.empty()));
            verifyNoInteractions(eventPublisher, detailRepository, sportEventProcessors);
        }

        assertAppScore(match, finalHomeScore, 1);
        verifyNoMoreInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"3, HOME_WIN, 홈승", "0, AWAY_WIN, 홈패", "1, DRAW, 무승부"})
    void 앱_경기_목록과_상세_및_상태_변경_이벤트에_종료_문구를_사용한다(
            int homeScore, MatchResult expectedResult, String displayText) {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        MatchDetailSyncSnapshot closingView = new MatchDetailSyncSnapshot(
                DataOrigin.BETS, SportCode.FOOTBALL, match.getId(), "1", null, null,
                homeScore, 1, MatchStatus.ENDED, null, FootballDetail.empty());

        matchDetailService.updateInplayMatchDetail(closingView);

        var statusDisplay = assertAppScore(match, homeScore, 1).statusDisplay();
        assertThat(statusDisplay.getDisplayText()).isEqualTo(displayText);
        var detail = (EndedStatusDisplayDetailResponse) statusDisplay.getDetail();
        assertThat(detail.getResult()).isEqualTo(expectedResult.name());
        switch (expectedResult) {
            case HOME_WIN -> {
                assertThat(detail.getWinnerTeamId()).isEqualTo(match.getHomeId());
                assertThat(detail.getWinnerTeamName()).isEqualTo("홈팀");
            }
            case AWAY_WIN -> {
                assertThat(detail.getWinnerTeamId()).isEqualTo(match.getAwayId());
                assertThat(detail.getWinnerTeamName()).isEqualTo("원정팀");
            }
            default -> {
                assertThat(detail.getWinnerTeamId()).isNull();
                assertThat(detail.getWinnerTeamName()).isNull();
            }
        }
        verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, displayText);
    }

    @ParameterizedTest
    @CsvSource({
            "1-1, 2, 1, , , EXTRA_TIME, 연장 홈승, HOME_WIN",
            "2-4, 0, 0, 2, 4, PENALTY_SHOOTOUT, 무승부, AWAY_WIN"
    })
    void 공급자_종료_View로_앱이_총점과_승부차기를_복원한다(
            String ss, int home, int away, Integer kicksHome, Integer kicksAway,
            FinishType finishType, String display, MatchResult winner) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        var source = new ObjectMapper().readValue("""
                {"time_status":"3","ss":"%s","scores":{"3":{"home":"%d","away":"%d"}%s}}
                """.formatted(ss, home, away, kicksHome == null ? "" :
                ",\"4\":{\"home\":\"%d\",\"away\":\"%d\"}".formatted(kicksHome, kicksAway)),
                BetsFootballViewResponse.ViewResult.class);

        matchDetailService.updateInplayMatchDetail(BetsViewSnapshotMapper.football(
                match.getId(), SportCode.FOOTBALL, source, null, FootballDetail.empty()));

        var response = assertAppScore(match, home, away);
        assertThat(response.finishType()).isEqualTo(finishType);
        assertThat(response.shootOutScore()).isEqualTo(kicksHome == null ? null : new Score(kicksHome, kicksAway));
        assertThat(response.statusDisplay().getDisplayText()).isEqualTo(display);
        assertThat(((EndedStatusDisplayDetailResponse) response.statusDisplay().getDetail()).getResult())
                .isEqualTo(winner.name());
    }

    @ParameterizedTest
    @CsvSource({"2-, 종료, UNKNOWN", "0-0, 종료, UNKNOWN", "2-0, 종료, UNKNOWN"})
    void 종료_구간을_확인할_수_없는_ss를_확정_총점으로_사용하지_않는다(
            String rawScore, String display, MatchResult result) {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), FootballShootOutScore.builder().homeScore(5).awayScore(4).build());
        var event = endedEvent(match, rawScore);
        event.setScores(null);

        endedProcessor.process(leagueTarget(match), event);

        var response = assertAppScore(match, 2, 1);
        assertThat(response.shootOutScore()).isNull();
        assertThat(response.finishType()).isNull();
        assertThat(response.statusDisplay().getDisplayText()).isEqualTo(display);
        assertThat(((EndedStatusDisplayDetailResponse) response.statusDisplay().getDetail()).getResult())
                .isEqualTo(result.name());
    }

    @Test
    void 추가시간에_흐르는_후반_시계는_정규시간_종료의_근거가_되지_않는다() {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var document = givenFootballDetail(match.getId(), null);
        document.set(document.get().withSportDetail(FootballDetail.builder()
                .clock(FootballClock.startPhase(FootballPhase.SECOND_HALF)
                        .toBuilder().phaseElapsedSeconds(45 * 60 + 50).build())
                .build()));
        var input = endedEvent(match, "3-4");
        input.setScores(null);

        endedProcessor.process(leagueTarget(match), input);

        var app = assertAppScore(match, 2, 1);
        assertThat(app.finishType()).isNull();
        assertThat(app.statusDisplay().getDisplayText()).isEqualTo("종료");
        var result = (EndedStatusDisplayDetailResponse) app.statusDisplay().getDetail();
        assertThat(result.getResult()).isEqualTo("UNKNOWN");
        assertThat(result.getWinnerTeamId()).isNull();
    }

    @Test
    void 정규시간_근거가_있는_ss는_대체값이고_구조화_점수가_우선한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        var fallback = new ObjectMapper().readValue("""
                {"time_status":"3","ss":"1-0","league":{"id":"100"},"timer":{"md":1,"tm":90,"tt":"0"}}
                """, BetsEventResponse.Event.class);
        fallback.setId(match.getApiMatchId());

        endedProcessor.process(leagueTarget(match), fallback);
        assertThat(assertAppScore(match, 1, 0).finishType()).isEqualTo(FinishType.REGULATION);

        endedProcessor.process(leagueTarget(match), endedEvent(match, "0-0"));
        assertThat(assertAppScore(match, 0, 0).statusDisplay().getDisplayText()).isEqualTo("무승부");
        assertThat(endedProcessor.process(leagueTarget(match), fallback)).isFalse();
    }

    @Test
    void 승부차기_확정은_유효한_최종_쌍과_양립하는_총점이_필요하다() {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), FootballShootOutScore.builder().homeScore(5).awayScore(4).build());
        var input = endedEvent(match, "3-3");
        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("3", "3")));
        endedProcessor.process(leagueTarget(match), input);
        assertThat(assertAppScore(match, 1, 1).statusDisplay().getDisplayText()).isEqualTo("종료");

        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("3", "4")));
        endedProcessor.process(leagueTarget(match), input);
        assertThat(assertAppScore(match, 1, 1).shootOutScore()).isEqualTo(new Score(3, 4));

        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("5", null)));
        assertThat(endedProcessor.process(leagueTarget(match), input)).isFalse();
        assertThat(assertAppScore(match, 1, 1).shootOutScore()).isEqualTo(new Score(3, 4));

        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("5", "4")));
        assertThat(endedProcessor.process(leagueTarget(match), input)).isTrue();
        assertThat(assertAppScore(match, 1, 1).shootOutScore()).isEqualTo(new Score(5, 4));

        input.setScores(Map.of("3", new PeriodScore("2", "1"), "4", new PeriodScore("2", "4")));
        endedProcessor.process(leagueTarget(match), input);
        assertThat(assertAppScore(match, 2, 1).shootOutScore()).isNull();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 종료_저장_뒤_View는_건너뛰고_후속_Ended에서_보완한다(boolean viewFirst) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        var mapper = new ObjectMapper();

        if (viewFirst) {
            var first = mapper.readValue("""
                    {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                    """, BetsFootballViewResponse.ViewResult.class);
            matchDetailService.updateInplayMatchDetail(BetsViewSnapshotMapper.football(
                    match.getId(), SportCode.FOOTBALL, first, null, FootballDetail.empty()));
        } else {
            endedProcessor.process(leagueTarget(match), endedEvent(match, "1-1"));
        }
        var connection = subscribeToChanges(connectScreens(), match.getId());
        clearInvocations(eventPublisher);

        var late = mapper.readValue("""
                {"time_status":"3","ss":"3-4","scores":{"3":{"home":"2","away":"2"},"4":{"home":"3","away":"4"}}}
                """, BetsFootballViewResponse.ViewResult.class);
        matchDetailService.updateInplayMatchDetail(BetsViewSnapshotMapper.football(
                match.getId(), SportCode.FOOTBALL, late, null, FootballDetail.empty()));
        matchDetailService.updateInplayMatchDetail(new MatchDetailSyncSnapshot(
                DataOrigin.BETS, SportCode.FOOTBALL, match.getId(), "1", null, null,
                3, 0, MatchStatus.IN_PLAY, null, FootballDetail.empty()));

        assertThat(assertAppScore(match, 1, 1).shootOutScore()).isNull();
        verifyNoInteractions(eventPublisher);
        assertThat(stream(connection)).doesNotContain("event:MATCH_CHANGED");

        var ended = endedEvent(match, "3-4");
        ended.setScores(Map.of("3", new PeriodScore("2", "2"), "4", new PeriodScore("3", "4")));
        assertThat(endedProcessor.process(leagueTarget(match), ended)).isTrue();
        var corrected = assertAppScore(match, 2, 2);
        assertThat(corrected.shootOutScore()).isEqualTo(new Score(3, 4));
        assertScoreboardMatchesRest(readScoreboard(stream(connection)).get("scoreboard"), corrected);
    }

    @Test
    void Mongo_실패_이후_같은_입력으로_종료_상세를_복구한다() throws Exception {
        Match match = insertMatch(MatchStatus.ENDED);
        var detail = givenFootballDetail(match.getId(), null);
        var connection = subscribeToChanges(connectScreens(), match.getId());
        var input = endedEvent(match, "4-2");
        input.setScores(Map.of("3", new PeriodScore("2", "1")));
        doThrow(new IllegalStateException("Mongo writes fail")).doAnswer(invocation -> {
            detail.set(detail.get().withSportDetail(invocation.getArgument(2)));
            return null;
        }).when(detailRepository).updateSnapshotDetail(any(), any(), any());

        assertThatThrownBy(() -> endedProcessor.process(leagueTarget(match), input))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(eventPublisher);
        assertThat(stream(connection)).doesNotContain("event:MATCH_CHANGED");
        assertThat(endedProcessor.process(leagueTarget(match), input)).isTrue();
        var app = assertAppScore(match, 2, 1);
        assertThat(app.finishType()).isEqualTo(FinishType.EXTRA_TIME);
        assertScoreboardMatchesRest(readScoreboard(stream(connection)).get("scoreboard"), app);
        assertThat(endedProcessor.process(leagueTarget(match), input)).isFalse();
    }

    @Test
    void SQL_롤백_이후_같은_입력으로_상태와_총점을_복구한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var detail = givenFootballDetail(match.getId(), null);
        var connection = subscribeToChanges(connectScreens(), match.getId());
        var input = endedEvent(match, "0-0");
        input.setScores(Map.of("3", new PeriodScore("0", "0"), "4", new PeriodScore("2", "4")));
        doAnswer(invocation -> {
            detail.set(detail.get().withSportDetail(invocation.getArgument(2)));
            org.springframework.transaction.interceptor.TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            return null;
        }).when(detailRepository).updateSnapshotDetail(any(), any(), any());

        endedProcessor.process(leagueTarget(match), input);
        MatchStatus persistedStatus = new TransactionTemplate(transactionManager).execute(
                transaction -> entityManager.find(Match.class, match.getId()).getStatusCode());
        assertThat(persistedStatus).isEqualTo(MatchStatus.IN_PLAY);
        verifyNoInteractions(eventPublisher);
        assertThat(stream(connection)).doesNotContain("event:MATCH_CHANGED");
        assertThat(endedProcessor.process(leagueTarget(match), input)).isTrue();
        var app = assertAppScore(match, 0, 0);
        assertThat(app.shootOutScore()).isEqualTo(new Score(2, 4));
        assertScoreboardMatchesRest(readScoreboard(stream(connection)).get("scoreboard"), app);
        assertThat(endedProcessor.process(leagueTarget(match), input)).isFalse();
    }

    @Test
    void 진행_중_승부차기_집계는_앱에서_복원하지만_종료_결과로_승격하지_않는다() {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var document = givenFootballDetail(match.getId(), null);
        document.set(document.get().withSportDetail(FootballDetail.builder()
                .clock(FootballClock.startPhase(FootballPhase.PENALTY_SHOOTOUT))
                .shootOutScore(FootballShootOutScore.builder().homeScore(3).awayScore(2).build())
                .build()));
        var live = appQueryService.getMatch(match.getId());
        assertThat(live.shootOutScore()).isEqualTo(new Score(3, 2));
        assertThat(live.finishType()).isNull();

        var input = endedEvent(match, "3-2");
        input.setScores(Map.of("3", new PeriodScore("1", "1")));
        endedProcessor.process(leagueTarget(match), input);

        var ended = assertAppScore(match, 1, 1);
        assertThat(ended.shootOutScore()).isNull();
        assertThat(ended.statusDisplay().getDisplayText()).isEqualTo("종료");
    }

    @Test
    void 종료_직후_신규_SSE와_REST가_일치하고_연결_누락_후_고정과_핫매치에서도_정정을_복원한다()
            throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        Long matchId = match.getId();
        givenFootballDetail(matchId, null);
        var mvc = connectScreens();
        var open = subscribeToChanges(mvc, matchId);

        var input = endedEvent(match, "3-4");
        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("3", "4")));
        endedProcessor.process(leagueTarget(match), input);

        var emitted = readScoreboard(stream(open));
        var first = assertAppScore(match, 1, 1);
        assertThat(emitted.get("clock").isNull()).isTrue();
        assertScoreboardMatchesRest(emitted.get("scoreboard"), first);

        var reconnected = mvc.perform(get("/api/v1/app/matches/changes").param("matchIds", matchId.toString())
                .accept(MediaType.TEXT_EVENT_STREAM)).andReturn().getResponse();
        assertThat(stream(reconnected)).doesNotContain("event:MATCH_CHANGED");

        input.setScores(Map.of("3", new PeriodScore("1", "1"), "4", new PeriodScore("5", "4")));
        endedProcessor.process(leagueTarget(match), input);
        var late = mvc.perform(get("/api/v1/app/matches/changes").param("matchIds", matchId.toString())
                .accept(MediaType.TEXT_EVENT_STREAM)).andReturn().getResponse();
        assertThat(stream(late)).doesNotContain("event:MATCH_CHANGED");
        var corrected = assertAppScore(match, 1, 1);
        assertThat(corrected.shootOutScore()).isEqualTo(new Score(5, 4));
        assertThat(readScoreboard(stream(reconnected)).has("clock")).isFalse();
        assertScoreboardMatchesRest(readScoreboard(stream(reconnected)).get("scoreboard"), corrected);
        String finishedEvents = stream(reconnected);
        assertThat(endedProcessor.process(leagueTarget(match), input)).isFalse();
        assertThat(stream(reconnected)).isEqualTo(finishedEvents);

        var transactions = new TransactionTemplate(transactionManager);
        for (var type : FeaturedMatchType.values()) {
            transactions.executeWithoutResult(transaction ->
                    entityManager.persist(new FeaturedMatch(matchId, START_AT.toLocalDate(), type, 1)));
            var feed = appQueryService.getMatchesWithFeatured(START_AT.toLocalDate(), SportCode.FOOTBALL, match.getLeagueId());
            var feature = (type == FeaturedMatchType.PINNED ? feed.getFeaturedMatches().getPinnedMatches() : feed.getFeaturedMatches().getHotMatches()).get(0);
            assertThat(feature.getMatch().getShootOutScore()).isEqualTo(corrected.shootOutScore());
            assertThat(feature.getMatch().getFinishType()).isEqualTo(corrected.finishType());
            transactions.executeWithoutResult(transaction -> entityManager.createQuery(
                    "delete from FeaturedMatch f where f.matchId = :id").setParameter("id", matchId).executeUpdate());
        }
    }

    private org.springframework.test.web.servlet.MockMvc connectScreens() {
        var registry = new MatchSseEmitterRegistry();
        var broadcaster = new MatchScreenChangePublisher(new MatchRealtimeEventPublisher(registry,
                mock(org.springframework.context.ApplicationEventPublisher.class)), statusDisplayResolver, clockDisplayResolver);
        doAnswer(invocation -> {
            broadcaster.football(invocation.getArgument(0, State.class), invocation.getArgument(1),
                    invocation.getArgument(2), invocation.getArgument(3), invocation.getArgument(4));
            return null;
        }).when(screenChanges).football(any(), any(), any(), any(), eq(false));
        return MockMvcBuilders.standaloneSetup(new MatchRealtimeController(registry)).build();
    }

    private org.springframework.mock.web.MockHttpServletResponse subscribeToChanges(
            org.springframework.test.web.servlet.MockMvc mvc, Long matchId) throws Exception {
        return mvc.perform(get("/api/v1/app/matches/changes").param("matchIds", matchId.toString())
                .accept(MediaType.TEXT_EVENT_STREAM)).andReturn().getResponse();
    }

    private String stream(org.springframework.mock.web.MockHttpServletResponse response) {
        return new String(response.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private JsonNode readScoreboard(String stream) throws Exception {
        String message = stream.lines().filter(line -> line.startsWith("data:") && line.contains("scoreboard"))
                .findFirst().orElseThrow().substring("data:".length());
        return new ObjectMapper().readTree(message).get("data");
    }

    private void assertScoreboardMatchesRest(JsonNode scoreboard, MatchAppDetailResponse rest) throws Exception {
        var mapper = new ObjectMapper();
        assertThat(scoreboard.get("homeScore").intValue()).isEqualTo(rest.homeScore());
        assertThat(scoreboard.get("awayScore").intValue()).isEqualTo(rest.awayScore());
        assertThat(scoreboard.get("shootOutScore")).isEqualTo(mapper.<JsonNode>valueToTree(rest.shootOutScore()));
        assertThat(scoreboard.get("finishType").asText()).isEqualTo(rest.finishType().name());
        assertThat(scoreboard.get("statusDisplay")).isEqualTo(mapper.readTree(mapper.writeValueAsBytes(rest.statusDisplay())));
    }

    private Match insertMatch(MatchStatus status) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            Sport sport = entityManager.createQuery(
                            "select s from Sport s where s.sportCode = :code", Sport.class)
                    .setParameter("code", SportCode.FOOTBALL)
                    .getResultList().stream()
                    .findFirst()
                    .orElseGet(() -> {
                        Sport created = Sport.builder().sportCode(SportCode.FOOTBALL).build();
                        entityManager.persist(created);
                        return created;
                    });

            String externalId = UUID.randomUUID().toString();
            League league = League.builder().sportId(sport.getId()).eName(externalId).build();
            Team home = Team.builder().sport(sport).dataOrigin(DataOrigin.BETS).kName("홈팀").build();
            Team away = Team.builder().sport(sport).dataOrigin(DataOrigin.BETS).kName("원정팀").build();
            entityManager.persist(league);
            entityManager.persist(home);
            entityManager.persist(away);

            Match match = Match.builder()
                    .dataOrigin(DataOrigin.BETS)
                    .apiMatchId(externalId)
                    .sportId(sport.getId())
                    .leagueId(league.getId())
                    .homeId(home.getId())
                    .awayId(away.getId())
                    .statusCode(status)
                    .startAt(START_AT)
                    .homeScore(2)
                    .awayScore(1)
                    .build();
            entityManager.persist(match);
            return match;
        });
    }

    private AtomicReference<MatchDetailDocument> givenFootballDetail(Long matchId, FootballShootOutScore penalties) {
        AtomicReference<MatchDetailDocument> detail = new AtomicReference<>(MatchDetailDocument.builder()
                .id(matchId)
                .type(SportCode.FOOTBALL)
                .sportDetail(FootballDetail.builder().shootOutScore(penalties).build())
                .build());
        given(detailRepository.findById(matchId)).willAnswer(invocation -> Optional.of(detail.get()));
        given(detailRepository.findAllById(List.of(matchId))).willAnswer(invocation -> List.of(detail.get()));
        doAnswer(invocation -> {
            detail.set(invocation.getArgument(0));
            return null;
        }).when(detailRepository).upsertMatchDetail(any(MatchDetailDocument.class));
        org.mockito.Mockito.lenient().doAnswer(invocation -> {
            detail.set(detail.get().withSportDetail(invocation.getArgument(2)));
            return null;
        }).when(detailRepository).updateSnapshotDetail(any(), any(), any());
        return detail;
    }

    private MatchAppDetailResponse assertAppScore(Match match, int home, int away) {
        MatchAppDetailResponse detail = appQueryService.getMatch(match.getId());
        assertThat(detail.statusCode()).isEqualTo("ENDED");
        assertThat(detail.homeScore()).isEqualTo(home);
        assertThat(detail.awayScore()).isEqualTo(away);

        MatchAppItemResponse item = appQueryService
                .getMatchesWithFeatured(START_AT.toLocalDate(), SportCode.FOOTBALL, match.getLeagueId())
                .getLeagueMatches().get(0).getMatches().get(0);
        assertThat(item.getId()).isEqualTo(match.getId());
        assertThat(item.getStatusCode()).isEqualTo("ENDED");
        assertThat(item.getHomeScore()).isEqualTo(home);
        assertThat(item.getAwayScore()).isEqualTo(away);
        assertThat(item.getFinishType()).isEqualTo(detail.finishType());
        assertThat(item.getShootOutScore()).isEqualTo(detail.shootOutScore());
        assertThat(item.getStatusDisplay()).usingRecursiveComparison().isEqualTo(detail.statusDisplay());
        return detail;
    }

    private MatchSyncLeagueTarget leagueTarget(Match match) {
        return new MatchSyncLeagueTarget(DataOrigin.BETS, "1", "100",
                match.getSportId(), SportCode.FOOTBALL, match.getLeagueId(), "테스트 리그");
    }

    private BetsEventResponse.Event endedEvent(Match match, String score) {
        BetsEventResponse.League league = new BetsEventResponse.League();
        league.setId("100");
        BetsEventResponse.Event event = new BetsEventResponse.Event();
        event.setId(match.getApiMatchId());
        event.setLeague(league);
        event.setTimeStatus(MatchStatus.ENDED.getCode());
        event.setSs(score);
        var pair = com.scorenow.scorenow_api.external.betsapi.dto.BetsScorePair.parse(score);
        if (pair != null) {
            event.setScores(Map.of("2", new PeriodScore(String.valueOf(pair.home()), String.valueOf(pair.away()))));
        }
        return event;
    }
}
