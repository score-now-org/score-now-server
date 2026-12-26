package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer.AutomaticBetsViewSnapshotMapper;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.league.service.standings.TeamStandingLookupService;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballShootOutScore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballHalfInning;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballStats;
import com.scorenow.scorenow_api.domain.match.dto.response.BaseballAppMatchDetailResponse;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BaseballDetailNormalizer;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.FootballDetailNormalizer;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsBaseballViewResponse;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.BaseballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.service.appresponse.baseball.BaseballMatchAppSportResponseMapper;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.football.FootballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.baseball.BaseballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinishType;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;
import com.scorenow.scorenow_api.domain.match.dto.request.FootballPhaseTransitionRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchScoreUpdateRequest;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchViewRequest;
import com.scorenow.scorenow_api.external.betsapi.dto.BetsFootballViewResponse;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppItemResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.statusdisplay.EndedStatusDisplayDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.sync.MatchDetailSyncSnapshot;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchCommentaryRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.BaseballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.FootballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.domain.match.service.appresponse.MatchAppSportResponseMapperRegistry;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.BaseballDetailEventProcessor;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.FootballDetailEventProcessor;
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
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.event.TransactionalEventListener;
import com.scorenow.scorenow_api.domain.match.realtime.MatchSseEmitterRegistry;
import com.scorenow.scorenow_api.domain.match.dto.sse.BaseballDetailChangedPayload;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchRealtimeEvent;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.bson.Document;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:bets-final-score;MODE=MySQL")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({
        MatchDetailService.class, MatchAppQueryService.class,
        FootballAdminMatchDetailService.class, BaseballAdminMatchDetailService.class,
        MatchAppSportResponseMapperRegistry.class, MatchStatusDisplayResolver.class,
        InplayStatusDisplayResolverRegistry.class, MatchResultResolverRegistry.class, FootballMatchResultResolver.class,
        FootballInplayStatusDisplayResolver.class, FootballClockDisplayTextResolver.class,
        BaseballMatchResultResolver.class, BaseballMatchAppSportResponseMapper.class, BaseballInplayStatusDisplayResolver.class,
        SportDetailEventProcessorRegistry.class, FootballDetailEventProcessor.class, BaseballDetailEventProcessor.class,
        MatchRealtimeEventPublisher.class, BetsMatchFinalScoreIntegrationTest.CommittedEvents.class
})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class BetsMatchFinalScoreIntegrationTest {

    private static final LocalDateTime START_AT = LocalDateTime.of(2026, 11, 5, 18, 30);

    @Autowired private MatchAppQueryService appQueryService;
    @Autowired private MatchRepository matchRepository;
    @Autowired private MatchDetailService matchDetailService;
    @Autowired private FootballAdminMatchDetailService footballAdmin;
    @Autowired private BaseballAdminMatchDetailService baseballAdmin;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManager entityManager;

    @MockBean private MatchDetailRepository detailRepository;
    @MockBean private FootballMatchDetailRepository footballDetails;
    @MockBean private BaseballMatchDetailRepository baseballDetails;
    @MockBean private MatchScheduledStartAtUpdater scheduledStartUpdater;
    @MockBean private SportCodeResolver sportCodeResolver;
    @MockBean private MatchCommentaryRepository commentaryRepository;
    @SpyBean private MatchRealtimeEventPublisher eventPublisher;
    @MockBean private MatchSseEmitterRegistry sse;
    @Autowired private CommittedEvents committedEvents;
    @MockBean private TeamExternalLookupService teamExternalLookupService;
    @MockBean private StadiumCacheService stadiumCacheService;
    @MockBean private StadiumRepository stadiumRepository;
    @MockBean private TeamStandingLookupService teamStandingLookupService;
    @MockBean private MatchOddsAppQueryService matchOddsAppQueryService;
    @MockBean private JPAQueryFactory queryFactory;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongoMappingContext;

    static class CommittedEvents {
        private final java.util.List<MatchRealtimeEvent<?>> events = new java.util.ArrayList<>();

        @TransactionalEventListener(fallbackExecution = true)
        public void record(MatchRealtimeEvent<?> event) {
            events.add(event);
        }
    }

    @ParameterizedTest
    @CsvSource({"3, HOME_WIN, 홈승", "0, AWAY_WIN, 홈패", "1, DRAW, 무승부"})
    void 정규시간_종료는_앱과_상태_이벤트에_같은_결과를_제공한다(
            int home, MatchResult result, String text) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"%d","away":"1"}}}
                """.formatted(home));

        assertResult(match, home, 1, FootballFinishType.REGULATION, result, text, null, null);
        verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, text);
    }

    @Test
    void 총점이_같고_종료_방식만_바뀌면_재조회_문구만_바뀐다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"2","away":"1"}}}
                """);
        assertResult(match, 2, 1, FootballFinishType.REGULATION, MatchResult.HOME_WIN, "홈승", null, null);
        verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, "홈승");
        clearInvocations(eventPublisher, sse);

        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"2","away":"1"}}}
                """);
        assertResult(match, 2, 1, FootballFinishType.EXTRA_TIME, MatchResult.HOME_WIN, "연장 홈승", null, null);
        verifyNoInteractions(eventPublisher, sse);
    }

    @Test
    void 최초_종료_후_유효한_하향_정정만_반영하고_같은_응답에는_이벤트가_없다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        MatchViewRequest stale = MatchViewRequest.from(match);
        apply(match, """
                {"time_status":"3","ss":"1-1","scores":{"3":{"home":"3","away":"1"}}}
                """);
        assertResult(match, 3, 1, FootballFinishType.EXTRA_TIME, MatchResult.HOME_WIN, "연장 홈승", null, null);
        var events = inOrder(eventPublisher);
        events.verify(eventPublisher).publishScoreChanged(match.getId(), 3, 1);
        events.verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, "연장 홈승");
        verifyNoMoreInteractions(eventPublisher);
        clearInvocations(eventPublisher);

        var correction = snapshot(match, """
                {"time_status":"3","scores":{"3":{"home":"1","away":"2"}}}
                """);
        assertThat(matchDetailService.updateViewMatchDetail(stale, correction)).isFalse();
        assertThat(matchDetailService.updateViewMatchDetail(request(match), snapshot(match, """
                {"time_status":"1","ss":"9-9"}
                """))).isFalse();
        verifyNoInteractions(eventPublisher);
        assertThat(matchDetailService.updateViewMatchDetail(request(match), correction)).isTrue();
        assertThat(matchDetailService.updateViewMatchDetail(request(match), correction)).isTrue();
        assertResult(match, 1, 2, FootballFinishType.EXTRA_TIME, MatchResult.AWAY_WIN, "연장 홈패", null, null);
        verify(eventPublisher).publishScoreChanged(match.getId(), 1, 2);
        verifyNoMoreInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"CURRENT, REGULATION", "REGULATION_PERIOD,", "REGULATION_SUMMARY,"})
    void 정규시간_총점_정정은_출처를_무시하고_진행_기록만으로_종료_방식을_판정한다(
            String format, FootballFinishType expectedFinishType) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var state = givenFootballDetail(match.getId(), null);
        given(sportCodeResolver.resolveByInternalSportId(match.getSportId())).willReturn(SportCode.FOOTBALL);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"2","away":"1"}}}
                """);
        var converter = mongoConverter();
        Document stored = new Document();
        converter.write(state.get(), stored);
        Document record = stored.get("sportDetail", Document.class).get("resultRecord", Document.class);
        if ("CURRENT".equals(format)) {
            assertThat(record.get("total", Document.class)).doesNotContainKey("source");
        } else {
            record.put("regulationEnded", false);
            record.get("total", Document.class).put("source", format);
        }
        state.set(converter.read(MatchDetailDocument.class, stored));
        assertResult(match, 2, 1, expectedFinishType, MatchResult.HOME_WIN, "홈승", null, null);

        footballAdmin.updateMatchScore(match.getId(), new ObjectMapper().readValue("""
                {"homeScore":1,"awayScore":2}
                """, MatchScoreUpdateRequest.class));
        assertResult(match, 1, 2, expectedFinishType, MatchResult.AWAY_WIN, "홈패", null, null);
        apply(match, """
                {"time_status":"3","ss":"7-0"}
                """);
        assertResult(match, 1, 2, expectedFinishType, MatchResult.AWAY_WIN, "홈패", null, null);
    }

    @Test
    void 뒤늦게_연장이_확인되면_기존_총점을_표시하되_확정을_해제한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                """);
        assertResult(match, 1, 1, FootballFinishType.REGULATION, MatchResult.DRAW, "무승부", null, null);
        apply(match, """
                {"time_status":"3","timer":{"md":3},"ss":"2-1"}
                """);
        assertResult(match, 1, 1, null, MatchResult.UNKNOWN, "종료", null, null);
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"2","away":"1"}}}
                """);
        assertResult(match, 2, 1, FootballFinishType.EXTRA_TIME, MatchResult.HOME_WIN, "연장 홈승", null, null);
    }

    @ParameterizedTest
    @CsvSource({"EXTRA_TIME, DRAW, , ", "PENALTY_SHOOTOUT, HOME_WIN, 5, 4"})
    void 관리자가_표시_점수와_같은_연장_총점을_확정하면_기존_기록으로_판정하고_점수_이벤트는_보내지_않는다(
            FootballFinishType finishType, MatchResult result, Integer shootHome, Integer shootAway) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        given(sportCodeResolver.resolveByInternalSportId(match.getSportId())).willReturn(SportCode.FOOTBALL);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                """);
        apply(match, shootHome == null ? """
                {"time_status":"3","timer":{"md":3}}
                """ : """
                {"time_status":"3","timer":{"md":3},"scores":{"4":{"home":"5","away":"4"}}}
                """);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateIsManual(true));
        assertResult(match, 1, 1, null, MatchResult.UNKNOWN, "종료", null, null);
        clearInvocations(eventPublisher, detailRepository);

        var request = new ObjectMapper().readValue("""
                {"homeScore":1,"awayScore":1}
                """, MatchScoreUpdateRequest.class);
        footballAdmin.updateMatchScore(match.getId(), request);
        assertResult(match, 1, 1, finishType, result, "무승부", shootHome, shootAway);
        assertThat(footballAdmin.getFootballMatchDetail(match.getId()).getResult()).isEqualTo(result);

        footballAdmin.updateMatchScore(match.getId(), request);
        verify(detailRepository, times(1)).upsertMatchDetail(any());
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 요약으로_확정한_총점은_구간_점수로만_자동_정정한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","ss":"2-1","timer":{"md":1,"tm":90,"tt":"0"}}
                """);
        assertResult(match, 2, 1, FootballFinishType.REGULATION, MatchResult.HOME_WIN, "홈승", null, null);
        clearInvocations(eventPublisher);
        apply(match, """
                {"time_status":"3","ss":"1-1"}
                """);
        assertResult(match, 2, 1, FootballFinishType.REGULATION, MatchResult.HOME_WIN, "홈승", null, null);
        verifyNoInteractions(eventPublisher);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                """);
        assertResult(match, 1, 1, FootballFinishType.REGULATION, MatchResult.DRAW, "무승부", null, null);
    }

    @Test
    void 수동으로_후반을_시작한_뒤_자동으로_복귀해도_요약_점수만으로_결과를_확정하지_않는다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        given(sportCodeResolver.resolveByInternalSportId(match.getSportId())).willReturn(SportCode.FOOTBALL);
        var transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateIsManual(true));
        footballAdmin.updatePhase(match.getId(), new ObjectMapper().readValue("""
                {"footballPhase":"SECOND_HALF"}
                """, FootballPhaseTransitionRequest.class));
        transaction.executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateIsManual(false));

        apply(match, """
                {"time_status":"3","ss":"3-4"}
                """);

        assertResult(match, 2, 1, null, MatchResult.UNKNOWN, "종료", null, null);
    }

    @Test
    void 진행중_후반_시계는_요약_점수를_확정하지_않고_유효한_0대0을_반영한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"1","ss":"2-1","timer":{"md":1,"tm":90,"ts":50,"tt":"1"}}
                """);
        apply(match, """
                {"time_status":"3","ss":"3-4","scores":{"2":{"home":"0"}}}
                """);
        assertResult(match, 2, 1, null, MatchResult.UNKNOWN, "종료", null, null);
        apply(match, """
                {"time_status":"3","ss":"0-0","timer":{"md":1,"tm":90,"tt":"0"}}
                """);
        assertResult(match, 0, 0, FootballFinishType.REGULATION, MatchResult.DRAW, "무승부", null, null);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"0"}}}
                """);
        apply(match, """
                {"time_status":"3","ss":"8-7"}
                """);
        assertAppScore(match, 1, 0);
    }

    @ParameterizedTest
    @CsvSource({"false", "true"})
    void 연장전_기록에_따라_첫_승부차기_종료를_판정한다(boolean hadExtraTime) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var document = givenFootballDetail(match.getId(), null);
        if (hadExtraTime) {
            apply(match, """
                    {"time_status":"1","ss":"2-1","timer":{"md":2,"tm":92,"tt":"1"}}
                    """);
            var previous = (FootballDetail) document.get().getSportDetail();
            var persisted = document.get().withSportDetail(previous.withFootballClock(null));
            Document stored = new Document();
            mongoConverter().write(persisted, stored);
            // 새 매핑 컨텍스트에서 이미 저장한 종료 근거를 역직렬화한다.
            document.set(mongoConverter().read(MatchDetailDocument.class, stored));
        }
        apply(match, """
                {"time_status":"3","ss":"3-4","scores":{"2":{"home":"1","away":"1"},"4":{"home":"3","away":"4"}}}
                """);
        if (hadExtraTime) {
            assertResult(match, 2, 1, null, MatchResult.UNKNOWN, "종료", null, null);
        } else {
            assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
        }
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"2","away":"2"}}}
                """);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"},"4":{"home":"4","away":"4"}}}
                """);
        assertResult(match, 2, 2, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
        clearInvocations(eventPublisher, sse);
        committedEvents.events.clear();
        apply(match, """
                {"time_status":"3","scores":{"4":{"home":"5","away":"4"}}}
                """);
        apply(match, """
                {"time_status":"3","scores":{"4":{"home":"7"}}}
                """);
        assertResult(match, 2, 2, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.HOME_WIN, "무승부", 5, 4);
        verify(eventPublisher, times(1)).publishFootballShootOutScoreChanged(
                org.mockito.ArgumentMatchers.eq(match.getId()), any(FootballShootOutScore.class));
        verify(sse).sendToMatch(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("FOOTBALL_SHOOT_OUT_SCORE_CHANGED"), any());
        assertThat(committedEvents.events).extracting(MatchRealtimeEvent::getType)
                .containsExactly("FOOTBALL_SHOOT_OUT_SCORE_CHANGED");
        verifyNoMoreInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"3, 1", "2, 2"})
    void 종료_승부차기_점수가_진행중_점수와_다를_때만_다시_발행한다(int liveHome, int expectedCount) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"1","ss":"1-1"}
                """);
        apply(match, """
                {"time_status":"1","timer":{"md":4},"scores":{"4":{"home":"%d","away":"4"}}}
                """.formatted(liveHome));
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"},"4":{"home":"3","away":"4"}}}
                """);

        var sent = inOrder(sse);
        sent.verify(sse, times(expectedCount)).sendToMatch(
                org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("FOOTBALL_SHOOT_OUT_SCORE_CHANGED"), any());
        sent.verify(sse).sendToMatch(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("MATCH_STATUS_CHANGED"), any());
        assertThat(committedEvents.events.stream().filter(event -> match.getId().equals(event.getMatchId()))
                .filter(event -> "FOOTBALL_SHOOT_OUT_SCORE_CHANGED".equals(event.getType())).count())
                .isEqualTo(expectedCount);
        assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
    }

    @Test
    void 진행중_승부차기_점수와_종료_미확정_및_모순된_점수를_구분한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"1","ss":"0-0"}
                """);
        apply(match, """
                {"time_status":"1","ss":"2-2","timer":{"md":4},"scores":{"4":{"home":"2","away":"2"}}}
                """);
        var live = appQueryService.getMatch(match.getId());
        assertThat(live.homeScore()).isZero();
        assertThat(live.awayScore()).isZero();
        assertThat(live.finishType()).isNull();
        assertThat(live.shootOutScore().getHomeScore()).isEqualTo(2);
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"0","away":"0"},"4":{"home":"5","away":"5"}}}
                """);
        assertResult(match, 0, 0, null, MatchResult.UNKNOWN, "종료", null, null);
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"2","away":"1"},"4":{"home":"2","away":"4"}}}
                """);
        assertResult(match, 2, 1, null, MatchResult.UNKNOWN, "종료", null, null);
        clearInvocations(eventPublisher);
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"2","away":"2"}}}
                """);
        assertResult(match, 2, 2, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 2, 4);
        verify(eventPublisher, org.mockito.Mockito.never()).publishMatchStatusChanged(any(), any(), any());
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"manual", "eventId", "sport", "status"})
    void 요청_이후_자동_관리_조건이_달라지면_응답을_저장하지_않는다(String changed) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var detail = givenFootballDetail(match.getId(), null);
        var original = detail.get();
        MatchViewRequest request = request(match);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            Match locked = matchRepository.findByIdForUpdate(match.getId()).orElseThrow();
            switch (changed) {
                case "manual" -> locked.updateIsManual(true);
                case "eventId" -> entityManager.createQuery("update Match m set m.apiMatchId = :apiId where m.id = :id")
                        .setParameter("apiId", "replaced").setParameter("id", match.getId()).executeUpdate();
                case "sport" -> locked.updateSportId(locked.getSportId() + 100);
                case "status" -> locked.updateStatus(MatchStatus.POSTPONED);
                default -> throw new IllegalArgumentException(changed);
            }
        });

        assertThat(matchDetailService.updateViewMatchDetail(request, snapshot(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"0"}}}
                """))).isFalse();
        assertThat(detail.get()).isSameAs(original);
        Match stored = matchRepository.findById(match.getId()).orElseThrow();
        assertThat(stored.getHomeScore()).isEqualTo(2);
        assertThat(stored.getAwayScore()).isEqualTo(1);
        assertThat(stored.getStatusCode()).isEqualTo("status".equals(changed) ? MatchStatus.POSTPONED : MatchStatus.IN_PLAY);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 자동_복귀_후_조건에_맞는_이전_응답과_후속_점수_정정을_반영한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var detail = givenFootballDetail(match.getId(), null);
        detail.get().updateCurrentCommentary("관리자 중계", "commentary", true);
        MatchViewRequest earlierRequest = request(match);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            Match locked = matchRepository.findByIdForUpdate(match.getId()).orElseThrow();
            locked.updateIsManual(true);
            locked.updateAwayScore(0);
        });
        new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateIsManual(false));

        assertThat(matchDetailService.updateViewMatchDetail(earlierRequest, snapshot(match, """
                {"time_status":"1","ss":"1-0"}
                """))).isTrue();
        var restored = appQueryService.getMatch(match.getId());
        assertThat(restored.homeScore()).isEqualTo(1);
        assertThat(restored.awayScore()).isZero();
        assertThat(restored.currentCommentary()).isEqualTo("관리자 중계");

        apply(match, """
                {"time_status":"1","ss":"2-0"}
                """);
        assertThat(appQueryService.getMatch(match.getId()).homeScore()).isEqualTo(2);
    }

    @Test
    void 수동_전환은_기존_연장_결과를_보존하고_늦게_도착한_응답을_버린다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","scores":{"3":{"home":"1","away":"2"}}}
                """);
        MatchViewRequest inFlight = request(match);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            Match locked = matchRepository.findByIdForUpdate(match.getId()).orElseThrow();
            locked.updateIsManual(true);
        });
        clearInvocations(eventPublisher);
        assertThat(matchDetailService.updateViewMatchDetail(inFlight, snapshot(match, """
                {"time_status":"3","scores":{"3":{"home":"0","away":"2"}}}
                """))).isFalse();
        assertResult(match, 1, 2, FootballFinishType.EXTRA_TIME, MatchResult.AWAY_WIN, "연장 홈패", null, null);
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 과거_승부차기는_재조회에서_누락되면_보존하고_새_최종_점수로_정정한다() throws Exception {
        Match match = insertMatch(MatchStatus.ENDED);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateHomeScore(1));
        givenFootballDetail(match.getId(), FootballShootOutScore.builder().homeScore(3).awayScore(4).build());

        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                """);
        assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
        verifyNoInteractions(eventPublisher);

        apply(match, """
                {"time_status":"3","scores":{"4":{"home":"5","away":"4"}}}
                """);
        assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.HOME_WIN, "무승부", 5, 4);
    }

    @Test
    void 과거_확정된_승부차기를_공통_규칙으로_읽고_저장하지_않는다() {
        Match match = insertMatch(MatchStatus.ENDED);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateHomeScore(1));
        var detail = givenFootballDetail(match.getId(), FootballShootOutScore.builder().homeScore(3).awayScore(4).build());
        assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
        assertThat(((FootballDetail) detail.get().getSportDetail()).getResultRecord()).isNull();
        verifyNoInteractions(eventPublisher);
    }

    @ParameterizedTest
    @CsvSource({"4, POSTPONED", "5, CANCELLED"})
    void 취소와_연기는_저장_점수를_보존하고_앱_총점을_숨긴다(String code, MatchStatus status) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"%s","ss":"9-9"}
                """.formatted(code));
        assertThat(matchRepository.findById(match.getId()).orElseThrow().getHomeScore()).isEqualTo(2);
        var detail = appQueryService.getMatch(match.getId());
        assertThat(detail.statusCode()).isEqualTo(status.name());
        assertThat(detail.homeScore()).isNull();
        assertThat(detail.awayScore()).isNull();
        var item = appItem(match);
        assertThat(item.getHomeScore()).isNull();
        assertThat(item.getAwayScore()).isNull();
    }

    @Test
    void 종료_상세만_저장된_후_승부차기_요약으로_총점을_바꾸지_않는다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var state = givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"1","ss":"1-1"}
                """);
        var closing = snapshot(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"}}}
                """);
        doAnswer(invocation -> {
            state.set(invocation.getArgument(0));
            throw new IllegalStateException("상세 저장 후 실패");
        }).doAnswer(invocation -> {
            state.set(invocation.getArgument(0));
            return null;
        }).when(detailRepository).upsertMatchDetail(any());
        assertThatThrownBy(() -> matchDetailService.updateViewMatchDetail(request(match), closing))
                .hasMessage("상세 저장 후 실패");
        clearInvocations(eventPublisher);

        apply(match, """
                {"time_status":"1","ss":"3-4","timer":{"md":4},"scores":{"4":{"home":"3","away":"4"}}}
                """);
        var live = appQueryService.getMatch(match.getId());
        assertThat(live.homeScore()).isEqualTo(1);
        assertThat(live.awayScore()).isEqualTo(1);
        assertThat(live.shootOutScore().getAwayScore()).isEqualTo(4);
        verify(eventPublisher, org.mockito.Mockito.never()).publishScoreChanged(any(), any(), any());
    }

    @Test
    void MongoDB_실패와_MySQL_커밋_실패는_알림을_막고_재조회로_누락된_결과를_복구한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY);
        var state = givenFootballDetail(match.getId(), null);
        var closing = snapshot(match, """
                {"time_status":"3","scores":{"2":{"home":"1","away":"1"},"4":{"home":"3","away":"4"}}}
                """);
        doThrow(new IllegalStateException("MongoDB failed")).doAnswer(invocation -> {
            state.set(invocation.getArgument(0));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    throw new IllegalStateException("MySQL commit failed");
                }
            });
            return null;
        }).when(detailRepository).upsertMatchDetail(any());
        assertThatThrownBy(() -> matchDetailService.updateViewMatchDetail(request(match), closing))
                .hasMessage("MongoDB failed");
        assertThat(appQueryService.getMatch(match.getId()).statusCode()).isEqualTo("IN_PLAY");
        assertThatThrownBy(() -> matchDetailService.updateViewMatchDetail(request(match), closing))
                .hasMessage("MySQL commit failed");
        assertThat(appQueryService.getMatch(match.getId()).statusCode()).isEqualTo("IN_PLAY");
        verifyNoInteractions(eventPublisher);

        assertThat(matchDetailService.updateViewMatchDetail(request(match), closing)).isTrue();
        assertThat(matchDetailService.updateViewMatchDetail(request(match), closing)).isTrue();
        assertResult(match, 1, 1, FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN, "무승부", 3, 4);
        assertThat(footballAdmin.getFootballMatchDetail(match.getId()).getResult()).isEqualTo(MatchResult.AWAY_WIN);
        verify(detailRepository, times(2)).upsertMatchDetail(any());
        var events = inOrder(eventPublisher);
        events.verify(eventPublisher).publishScoreChanged(match.getId(), 1, 1);
        events.verify(eventPublisher).publishFootballShootOutScoreChanged(
                org.mockito.ArgumentMatchers.eq(match.getId()), any(FootballShootOutScore.class));
        events.verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, "무승부");
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    void MySQL만_최신이면_누락된_축구_상세만_복구한다() throws Exception {
        Match match = insertMatch(MatchStatus.ENDED);
        var document = givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"3","scores":{"2":{"home":"2","away":"1"}}}
                """);
        assertResult(match, 2, 1, FootballFinishType.REGULATION, MatchResult.HOME_WIN, "홈승", null, null);
        assertThat(((FootballDetail) document.get().getSportDetail()).getResultRecord()).isNotNull();
        verifyNoInteractions(eventPublisher);
    }

    @Test
    void 야구_종료_정정의_MySQL_커밋만_실패하면_같은_응답으로_총점을_복구한다() throws Exception {
        Match match = insertMatch(MatchStatus.ENDED, SportCode.BASEBALL);
        givenBaseballTeams(match);
        given(sportCodeResolver.resolveByInternalSportId(match.getSportId())).willReturn(SportCode.BASEBALL);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            Match locked = matchRepository.findByIdForUpdate(match.getId()).orElseThrow();
            locked.updateHomeScore(4);
            locked.updateAwayScore(4);
        });
        var state = givenBaseballDetail(match, BaseballDetail.builder().pitcher("등록 투수")
                .inningScores(BaseballInningScores.of(java.util.Map.of(
                        BaseballHalfInning.FIRST_INNING_TOP, 4, BaseballHalfInning.FIRST_INNING_BOTTOM, 4)))
                .build());
        String response = baseballClosing("""
                "10":{"away":"1"}
                """);
        doAnswer(invocation -> {
            state.set(state.get().withSportDetail(invocation.getArgument(1)));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    throw new IllegalStateException("MySQL commit failed");
                }
            });
            return null;
        }).when(detailRepository).updateBaseballInningState(any(), any());

        assertThatThrownBy(() -> applyBaseball(match, response)).hasMessage("MySQL commit failed");
        assertBaseballResult(match, 4, 4, "종료");
        assertThat(baseballAdmin.getBaseballMatchDetail(match.getId()).getResult()).isEqualTo(MatchResult.UNKNOWN);
        verifyNoInteractions(eventPublisher);

        applyBaseball(match, response);
        applyBaseball(match, response);
        assertBaseballResult(match, 5, 4, "홈승");
        var admin = baseballAdmin.getBaseballMatchDetail(match.getId());
        assertThat(admin.getResult()).isEqualTo(MatchResult.HOME_WIN);
        assertThat(admin.getHomeScore()).isEqualTo(5);
        assertThat(((BaseballDetail) state.get().getSportDetail()).getPitcher()).isEqualTo("등록 투수");
        verify(detailRepository, times(1)).updateBaseballInningState(any(), any());
        verify(eventPublisher).publishScoreChanged(match.getId(), 5, 4);
        verifyNoMoreInteractions(eventPublisher);
    }

    @Test
    void 야구_끝내기_득점으로_바뀐_이닝을_종료_상태_전에_한번_전달한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY, SportCode.BASEBALL);
        given(teamExternalLookupService.findTeamsByExternalInfo(org.mockito.ArgumentMatchers.eq(DataOrigin.BETS), any()))
                .willReturn(java.util.Map.of("home", Team.builder().id(match.getHomeId()).build(),
                        "away", Team.builder().id(match.getAwayId()).build()));
        givenBaseballDetail(match, BaseballDetail.builder()
                .inningScores(BaseballInningScores.of(
                        java.util.Map.of(BaseballHalfInning.getTopInning(9), 0, BaseballHalfInning.getBottomInning(9), 0)))
                .build());
        String closing = """
                {"time_status":"3","home":{"id":"away"},"away":{"id":"home"},
                 "scores":{"run":{"home":"2","away":"3"},"9":{"home":"0","away":"1"}}}
                """;
        applyBaseball(match, closing);
        applyBaseball(match, closing);

        var detailEvent = ArgumentCaptor.forClass(MatchRealtimeEvent.class);
        var sent = inOrder(sse);
        sent.verify(sse).sendToMatch(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("SCORE_CHANGED"), any());
        sent.verify(sse).sendToMatch(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("BASEBALL_DETAIL_CHANGED"), detailEvent.capture());
        sent.verify(sse).sendToMatch(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq("MATCH_STATUS_CHANGED"), any());
        verifyNoMoreInteractions(sse);

        var payload = (BaseballDetailChangedPayload) detailEvent.getValue().getData();
        assertThat(payload.getInningScores().get(8).getHomeScore()).isEqualTo(1);
        var detail = (BaseballAppMatchDetailResponse) appQueryService.getMatch(match.getId()).sportDetail();
        assertThat(detail.inningScores().get(8).homeScore()).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"away, home, 1, 4", "home, away, 4, 1"})
    void 야구_View는_진행과_종료_모두_이닝별_점수를_저장된_팀에_배정한다(
            String first, String second, int home, int away) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY, SportCode.BASEBALL);
        givenBaseballTeams(match);
        var existing = givenBaseballDetail(match, BaseballDetail.builder().homeStats(new BaseballStats(7, 1, 2)).build());

        String response = """
                {"time_status":"%s","home":{"id":"%s"},"away":{"id":"%s"},"ss":"3-1",
                 "scores":{"run":{"home":"9"},"10":{"home":"4","away":"1"}}}
                """;
        applyBaseball(match, response.formatted("1", first, second));

        var live = appQueryService.getMatch(match.getId());
        assertThat(live.homeScore()).isEqualTo(home);
        assertThat(live.awayScore()).isEqualTo(away);
        applyBaseball(match, response.formatted("3", first, second));
        String expected = home > away ? "홈승" : "홈패";
        var view = assertBaseballResult(match, home, away, expected);

        assertThat(view.homeTeam().id()).isEqualTo(match.getHomeId());
        assertThat(view.awayTeam().id()).isEqualTo(match.getAwayId());
        var saved = (BaseballDetail) existing.get().getSportDetail();
        assertThat(saved.getInningScores().getHalfInningScore(BaseballHalfInning.getBottomInning(10))).isEqualTo(home);
        assertThat(saved.getInningScores().getHalfInningScore(BaseballHalfInning.getTopInning(10))).isEqualTo(away);
        var baseballView = (BaseballAppMatchDetailResponse) view.sportDetail();
        assertThat(baseballView.inningScores().get(9).homeScore()).isEqualTo(home);
        assertThat(baseballView.inningScores().get(9).awayScore()).isEqualTo(away);
        assertThat(baseballView.homeStats().hits()).isEqualTo(7);
    }

    @Test
    void 야구_공식_총점과_달라도_이닝_합계를_사용하고_종료_재조회로_정정한다() throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY, SportCode.BASEBALL);
        givenBaseballTeams(match);
        var existing = givenBaseballDetail(match, BaseballDetail.builder()
                .homeStats(new BaseballStats(7, 1, 2)).pitcher("등록 투수").batter("등록 타자")
                .count(new com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballCount(2, 1, 1))
                .build());

        applyBaseball(match, baseballClosing("""
                "run":{"home":"4","away":"5"},"1":{"home":"4","away":"4"},"10":{"home":"0","away":"0"}
                """));
        assertBaseballResult(match, 4, 4, "무승부");

        clearInvocations(eventPublisher);
        String correction = baseballClosing("""
                "10":{"away":"1"}
                """);
        applyBaseball(match, correction);
        applyBaseball(match, correction);
        assertBaseballResult(match, 5, 4, "홈승");
        verify(eventPublisher).publishScoreChanged(match.getId(), 5, 4);
        verifyNoMoreInteractions(eventPublisher);

        applyBaseball(match, baseballClosing("""
                "10":{"away":"0"}
                """));
        assertBaseballResult(match, 4, 4, "무승부");
        var saved = (BaseballDetail) existing.get().getSportDetail();
        assertThat(saved.getPitcher()).isEqualTo("등록 투수");
        assertThat(saved.getBatter()).isEqualTo("등록 타자");
        assertThat(saved.getCount().getBalls()).isEqualTo(2);
        assertThat(saved.getInningScores().getHalfInningScore(BaseballHalfInning.getTopInning(1))).isEqualTo(4);
        assertThat(saved.getInningScores().getHalfInningScore(BaseballHalfInning.getBottomInning(10))).isZero();
    }

    @Test
    void 과거_야구_총점은_이닝이_달라지기_전까지_유지한다() throws Exception {
        Match match = insertMatch(MatchStatus.ENDED, SportCode.BASEBALL);
        givenBaseballTeams(match);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            Match locked = matchRepository.findByIdForUpdate(match.getId()).orElseThrow();
            locked.updateHomeScore(5);
            locked.updateAwayScore(4);
            locked.updateIsManual(true);
        });
        var existing = givenBaseballDetail(match, BaseballDetail.builder().inningScores(BaseballInningScores.of(
                java.util.Map.of(BaseballHalfInning.getTopInning(1), 4, BaseballHalfInning.getBottomInning(1), 4))).build());
        assertBaseballResult(match, 5, 4, "홈승");

        new TransactionTemplate(transactionManager).executeWithoutResult(tx ->
                matchRepository.findByIdForUpdate(match.getId()).orElseThrow().updateIsManual(false));

        applyBaseball(match, baseballClosing("""
                "run":{"home":"8","away":"2"},"1":{"home":"4"}
                """));
        assertBaseballResult(match, 5, 4, "홈승");
        verifyNoInteractions(eventPublisher);

        applyBaseball(match, baseballClosing("""
                "10":{"home":"1"}
                """));
        assertBaseballResult(match, 4, 5, "홈패");
        assertThat(((BaseballDetail) existing.get().getSportDetail()).getInningScores()
                .getHalfInningScore(BaseballHalfInning.getBottomInning(1))).isEqualTo(4);
    }

    @ParameterizedTest
    @CsvSource({"away, unknown", "away, away", "away, home"})
    void 야구_팀이나_이닝을_확인할_수_없으면_결과가_미확정이다(String first, String second) throws Exception {
        Match match = insertMatch(MatchStatus.IN_PLAY, SportCode.BASEBALL);
        givenBaseballDetail(match, BaseballDetail.empty());
        givenBaseballTeams(match);
        applyBaseball(match, """
                {"time_status":"3","home":{"id":"%s"},"away":{"id":"%s"},"ss":"4-1","scores":{"run":{"home":"5"}}}
                """.formatted(first, second));

        boolean identified = second.equals("home");
        var view = assertBaseballResult(match, identified ? null : 2, identified ? null : 1, "종료");
        assertThat(view.homeTeam().id()).isEqualTo(match.getHomeId());
        assertThat(((EndedStatusDisplayDetailResponse) view.statusDisplay().getDetail()).getResult()).isEqualTo("UNKNOWN");
        verify(eventPublisher).publishMatchStatusChanged(match.getId(), MatchStatus.ENDED, "종료");
    }

    private static String baseballClosing(String scores) {
        return """
                {"time_status":"3","home":{"id":"away"},"away":{"id":"home"},"ss":"9-9","scores":{%s}}
                """.formatted(scores);
    }

    private void givenBaseballTeams(Match match) {
        given(teamExternalLookupService.findTeamsByExternalInfo(org.mockito.ArgumentMatchers.eq(DataOrigin.BETS), any()))
                .willReturn(java.util.Map.of("home", Team.builder().id(match.getHomeId()).build(),
                        "away", Team.builder().id(match.getAwayId()).build()));
    }

    private MatchAppDetailResponse assertBaseballResult(Match match, Integer home, Integer away, String text) {
        var detail = appQueryService.getMatch(match.getId());
        assertThat(detail.statusCode()).isEqualTo("ENDED");
        assertThat(detail.homeScore()).isEqualTo(home);
        assertThat(detail.awayScore()).isEqualTo(away);
        assertThat(detail.statusDisplay().getDisplayText()).isEqualTo(text);

        var item = appQueryService.getMatchesWithFeatured(START_AT.toLocalDate(), SportCode.BASEBALL, match.getLeagueId())
                .getLeagueMatches().get(0).getMatches().get(0);
        assertThat(item.getStatusDisplay()).usingRecursiveComparison().isEqualTo(detail.statusDisplay());
        assertThat(item.getHomeScore()).isEqualTo(home);
        assertThat(item.getAwayScore()).isEqualTo(away);
        return detail;
    }

    private AtomicReference<MatchDetailDocument> givenBaseballDetail(Match match, BaseballDetail baseball) {
        var state = new AtomicReference<>(MatchDetailDocument.builder().id(match.getId()).type(SportCode.BASEBALL)
                .sportDetail(baseball).build());
        given(detailRepository.findById(match.getId())).willAnswer(invocation -> Optional.of(state.get()));
        doAnswer(invocation -> {
            state.set(invocation.getArgument(0));
            return null;
        }).when(detailRepository).upsertMatchDetail(any());
        given(detailRepository.findAllById(List.of(match.getId()))).willAnswer(invocation -> List.of(state.get()));
        doAnswer(invocation -> {
            var current = state.get();
            state.set(current.withSportDetail(invocation.getArgument(1)));
            return null;
        }).when(detailRepository).updateBaseballInningState(any(), any());
        return state;
    }

    private void applyBaseball(Match match, String json) throws Exception {
        var view = new ObjectMapper().readValue(json, BetsBaseballViewResponse.ViewResult.class);
        var snapshot = AutomaticBetsViewSnapshotMapper.baseball(match.getId(), view, null, new BaseballDetailNormalizer().normalize(view));
        assertThat(matchDetailService.updateViewMatchDetail(request(match), snapshot)).isTrue();
    }

    @Test
    void 과거_야구_문서와_새_미확정_기록을_저장_형식에서_구분한다() throws Exception {
        var converter = mongoConverter();
        Document old = new Document("_id", 42L).append("type", "BASEBALL")
                .append("currentCommentaryHighlighted", false)
                .append("sportDetail", new Document("_class", BaseballDetail.TYPE_ALIAS)
                        .append("detailedBroadcastEnabled", false)
                        .append("inningScores", new Document("scoresByHalfInning",
                                new Document("FIRST_INNING_TOP", 4).append("FIRST_INNING_BOTTOM", 4))));
        var legacy = (BaseballDetail) converter.read(MatchDetailDocument.class, old).getSportDetail();
        assertThat(legacy.getCalculatedScore()).isNull();
        assertThat(legacy.getInningScores().totalHomeScore()).isEqualTo(4);
        assertThat(legacy.getInningScores().totalAwayScore()).isEqualTo(4);

        Match match = insertMatch(MatchStatus.ENDED, SportCode.BASEBALL);
        givenBaseballTeams(match);
        givenBaseballDetail(match, legacy);
        applyBaseball(match, baseballClosing("""
                "1":{"home":"4","away":"4"}
                """));
        assertBaseballResult(match, 2, 1, "홈승");
        verifyNoInteractions(eventPublisher);

        Document encoded = new Document();
        converter.write(MatchDetailDocument.builder().id(43L).type(SportCode.BASEBALL)
                .sportDetail(BaseballDetail.builder().calculatedScore(new BaseballDetail.CalculatedScore(null, null)).build())
                .build(), encoded);
        var unresolved = (BaseballDetail) converter.read(MatchDetailDocument.class, encoded).getSportDetail();
        assertThat(unresolved.getCalculatedScore()).isEqualTo(new BaseballDetail.CalculatedScore(null, null));
    }

    private MappingMongoConverter mongoConverter() throws Exception {
        var mapping = new MongoMappingContext();
        var conversions = MongoCustomConversions.create(adapter -> {});
        mapping.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        mapping.setInitialEntitySet(java.util.Set.of(MatchDetailDocument.class, FootballDetail.class, BaseballDetail.class));
        mapping.afterPropertiesSet();
        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, mapping);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
        return converter;
    }

    @ParameterizedTest
    @CsvSource({"NOT_STARTED, IN_PLAY", "TO_BE_FIXED, ENDED", "INTERRUPTED, IN_PLAY", "POSTPONED, ENDED"})
    void 시작을_놓치거나_중단된_경기를_View로_진행_또는_종료에_반영한다(MatchStatus previous, MatchStatus next)
            throws Exception {
        Match match = insertMatch(previous);
        givenFootballDetail(match.getId(), null);
        apply(match, """
                {"time_status":"%s","ss":"2-1","scores":{"2":{"home":"2","away":"1"}}}
                """.formatted(next.getCode()));
        assertThat(appQueryService.getMatch(match.getId()).statusCode()).isEqualTo(next.name());
        verify(eventPublisher).publishMatchStatusChanged(org.mockito.ArgumentMatchers.eq(match.getId()),
                org.mockito.ArgumentMatchers.eq(next), org.mockito.ArgumentMatchers.anyString());
    }

    private void apply(Match match, String json) throws Exception {
        assertThat(matchDetailService.updateViewMatchDetail(request(match), snapshot(match, json))).isTrue();
    }

    private MatchViewRequest request(Match match) {
        return MatchViewRequest.from(matchRepository.findById(match.getId()).orElseThrow());
    }

    private MatchDetailSyncSnapshot snapshot(Match match, String json) throws Exception {
        var view = new ObjectMapper().readValue(json, BetsFootballViewResponse.ViewResult.class);
        var normalizer = new FootballDetailNormalizer(new MatchEventResolver());
        return AutomaticBetsViewSnapshotMapper.football(match.getId(), view, null, normalizer.normalize(view));
    }

    private void assertResult(Match match, int home, int away, FootballFinishType finishType, MatchResult expected,
            String text, Integer shootHome, Integer shootAway) {
        var detail = assertAppScore(match, home, away);
        assertThat(detail.finishType()).isEqualTo(finishType);
        assertThat(detail.statusDisplay().getDisplayText()).isEqualTo(text);
        var result = (EndedStatusDisplayDetailResponse) detail.statusDisplay().getDetail();
        assertThat(result.getResult()).isEqualTo(expected.name());
        Long winner = switch (expected) {
            case HOME_WIN -> match.getHomeId();
            case AWAY_WIN -> match.getAwayId();
            default -> null;
        };
        assertThat(result.getWinnerTeamId()).isEqualTo(winner);
        if (shootHome == null) {
            assertThat(detail.shootOutScore()).isNull();
        } else {
            assertThat(detail.shootOutScore().getHomeScore()).isEqualTo(shootHome);
            assertThat(detail.shootOutScore().getAwayScore()).isEqualTo(shootAway);
        }
    }

    private Match insertMatch(MatchStatus status) {
        return insertMatch(status, SportCode.FOOTBALL);
    }

    private Match insertMatch(MatchStatus status, SportCode sportCode) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            Sport sport = entityManager.createQuery(
                            "select s from Sport s where s.sportCode = :code", Sport.class)
                    .setParameter("code", sportCode)
                    .getResultList().stream()
                    .findFirst()
                    .orElseGet(() -> {
                        Sport created = Sport.builder().sportCode(sportCode).build();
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
            detail.set(detail.get().withSportDetail(invocation.<MatchDetailDocument>getArgument(0).getSportDetail()));
            return null;
        }).when(detailRepository).upsertMatchDetail(any(MatchDetailDocument.class));
        doAnswer(invocation -> {
            var current = detail.get();
            var football = (FootballDetail) current.getSportDetail();
            detail.set(current.withSportDetail(football.toBuilder()
                    .resultRecord(invocation.getArgument(1, FootballResultRecord.class)).build()));
            return null;
        }).when(detailRepository).updateFootballResultRecord(org.mockito.ArgumentMatchers.eq(matchId), any());
        return detail;
    }

    private MatchAppDetailResponse assertAppScore(Match match, int home, int away) {
        MatchAppDetailResponse detail = appQueryService.getMatch(match.getId());
        assertThat(detail.statusCode()).isEqualTo("ENDED");
        assertThat(detail.homeScore()).isEqualTo(home);
        assertThat(detail.awayScore()).isEqualTo(away);

        MatchAppItemResponse item = appItem(match);
        assertThat(item.getId()).isEqualTo(match.getId());
        assertThat(item.getStatusCode()).isEqualTo("ENDED");
        assertThat(item.getHomeScore()).isEqualTo(home);
        assertThat(item.getAwayScore()).isEqualTo(away);
        assertThat(item.getStatusDisplay()).usingRecursiveComparison().isEqualTo(detail.statusDisplay());
        assertThat(item.getFinishType()).isEqualTo(detail.finishType());
        assertThat(item.getShootOutScore()).usingRecursiveComparison().isEqualTo(detail.shootOutScore());
        return detail;
    }

    private MatchAppItemResponse appItem(Match match) {
        return appQueryService
                .getMatchesWithFeatured(START_AT.toLocalDate(), SportCode.FOOTBALL, match.getLeagueId())
                .getLeagueMatches().get(0).getMatches().get(0);
    }
}
