package com.scorenow.scorenow_api.domain.match.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.querydsl.jpa.impl.JPAQueryFactory;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.league.entity.LeagueExternalMapping;
import com.scorenow.scorenow_api.domain.league.repository.LeagueExternalMappingRepositoryImpl;
import com.scorenow.scorenow_api.domain.league.service.standings.TeamStandingLookupService;
import com.scorenow.scorenow_api.domain.match.controller.AdminEventViewSnapshotController;
import com.scorenow.scorenow_api.domain.match.controller.AdminMatchDetailController;
import com.scorenow.scorenow_api.domain.match.controller.BaseballAdminMatchDetailController;
import com.scorenow.scorenow_api.domain.match.controller.MatchAppController;
import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.SportDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballBase;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballBaseStates;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballCount;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballHalfInning;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.baseball.BaseballInningScores;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.redis.InplayRedisService;
import com.scorenow.scorenow_api.domain.match.repository.BaseballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.FootballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchCommentaryRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.repository.mongo.MatchLineupRepository;
import com.scorenow.scorenow_api.domain.match.service.appresponse.MatchAppSportResponseMapperRegistry;
import com.scorenow.scorenow_api.domain.match.service.appresponse.baseball.BaseballMatchAppSportResponseMapper;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.BaseballDetailNormalizer;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.normalizer.FootballDetailNormalizer;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.MatchResultResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.InplayStatusDisplayResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.baseball.BaseballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.football.FootballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsAppQueryService;
import com.scorenow.scorenow_api.domain.sport.entity.Sport;
import com.scorenow.scorenow_api.domain.sport.entity.SportExternalMapping;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.repository.SportExternalMappingRepositoryImpl;
import com.scorenow.scorenow_api.domain.sport.repository.SportRepository;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.domain.stadium.repository.StadiumRepository;
import com.scorenow.scorenow_api.domain.team.entity.Team;
import com.scorenow.scorenow_api.domain.team.entity.TeamExternalMapping;
import com.scorenow.scorenow_api.domain.team.service.TeamExternalLookupService;
import com.scorenow.scorenow_api.external.betsapi.BetsApiClient;
import com.scorenow.scorenow_api.global.exception.GlobalExceptionHandler;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.http.MediaType;
import org.springframework.http.converter.StringHttpMessageConverter;
import com.scorenow.scorenow_api.domain.match.dto.request.FootballPhaseTransitionRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.FootballShootOutScoreUpdateRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchStatusUpdateRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchUpdateRequest;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballFinishType;
import com.scorenow.scorenow_api.domain.match.dto.response.statusdisplay.EndedStatusDisplayDetailResponse;
import com.scorenow.scorenow_api.domain.match.entity.MatchResult;
import com.scorenow.scorenow_api.domain.match.mapper.MatchMapper;
import com.scorenow.scorenow_api.domain.match.controller.AdminMatchController;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballMatchState;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballResultRecord;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.BaseballMatchResultResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.FootballMatchResultResolver;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsDisplayPolicyInitializationService;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionSystemException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:event-view-snapshot;MODE=MySQL")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({AdminEventViewSnapshotService.class, FootballAdminMatchDetailService.class,
        AdminMatchService.class, MatchMapper.class, MatchTeamDisplayOrderPolicy.class,
        FootballMatchResultResolver.class, BaseballMatchResultResolver.class,
        FootballDetailNormalizer.class, BaseballDetailNormalizer.class, BaseballAdminMatchDetailService.class,
        MatchEventResolver.class, TeamExternalLookupService.class, MatchAppQueryService.class,
        MatchStatusDisplayResolver.class, InplayStatusDisplayResolverRegistry.class, MatchResultResolverRegistry.class,
        FootballInplayStatusDisplayResolver.class, BaseballInplayStatusDisplayResolver.class,
        FootballClockDisplayTextResolver.class, MatchAppSportResponseMapperRegistry.class,
        BaseballMatchAppSportResponseMapper.class,
        SportCodeResolver.class, LeagueExternalMappingRepositoryImpl.class, SportExternalMappingRepositoryImpl.class,
        AdminEventViewSnapshotIntegrationTest.JsonConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AdminEventViewSnapshotIntegrationTest {
    private static final String DETAIL = "/api/v1/admin/matches/{id}/detail";
    private static final String APP_DETAIL = "/api/v1/app/matches/{id}";
    private static final OffsetDateTime CAPTURED_AT = OffsetDateTime.parse("2026-11-05T18:30:00+09:00");

    @Autowired private AdminEventViewSnapshotService snapshots;
    @Autowired private AdminMatchService matchAdmin;
    @MockBean private MatchDetailInitializationService matchDetailInitialization;
    @MockBean private MatchOddsDisplayPolicyInitializationService matchOddsInitialization;
    @Autowired private FootballAdminMatchDetailService footballAdmin;
    @Autowired private BaseballAdminMatchDetailService baseballAdmin;
    @Autowired private MatchAppQueryService appQuery;
    @Autowired private MatchRepository matches;
    @Autowired private SportRepository sports;
    @Autowired private ObjectMapper mapper;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactions;

    @MockBean private MatchDetailRepository detailRepository;
    @MockBean private FootballMatchDetailRepository footballDetails;
    @MockBean private BaseballMatchDetailRepository baseballDetails;
    @MockBean private MatchRealtimeEventPublisher events;
    @MockBean private BetsApiClient bets;
    @MockBean private MatchLineupRepository lineups;
    @MockBean private InplayRedisService lineupQueue;
    @MockBean private SportDetailEventProcessorRegistry sportEvents;
    @MockBean private MatchScheduledStartAtUpdater scheduledStartAtUpdater;
    @MockBean private TeamStandingLookupService teamStandings;
    @MockBean private MatchOddsAppQueryService appOdds;
    @MockBean private MatchStatisticsAppQueryService appStatistics;
    @MockBean private MatchCommentaryRepository commentaries;
    @MockBean private StadiumRepository stadiums;
    @MockBean private JPAQueryFactory queryFactory;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongoMappingContext;

    private final Map<Long, MatchDetailDocument> details = new ConcurrentHashMap<>();
    private MockMvc mvc;
    private Long batchMatchId;
    private Long otherManualMatchId;
    private Long footballMatchId;
    private ObjectNode footballBatch;
    private ObjectNode baseballBatch;
    private Long baseballMatchId;

    @BeforeEach
    void prepareMatches() throws Exception {
        details.clear();
        when(detailRepository.findById(any())).thenAnswer(invocation ->
                Optional.ofNullable(details.get(invocation.getArgument(0))));
        when(detailRepository.findAllById(any())).thenAnswer(invocation ->
                invocation.<java.util.List<Long>>getArgument(0).stream().map(details::get).filter(Objects::nonNull).toList());
        doAnswer(invocation -> {
            MatchDetailDocument current = invocation.getArgument(0);
            SportDetail merged = invocation.getArgument(2);
            details.put(current.getId(), current.withSportDetail(merged));
            return null;
        }).when(detailRepository).updateSnapshotDetail(any(), any(), any());

        doAnswer(invocation -> {
            MatchDetailDocument next = invocation.getArgument(0);
            details.computeIfPresent(next.getId(), (id, current) -> current.withSportDetail(next.getSportDetail()));
            return null;
        }).when(detailRepository).upsertMatchDetail(any());
        doAnswer(invocation -> {
            Long id = invocation.getArgument(0);
            details.computeIfPresent(id, (key, current) -> current.withSportDetail(
                    ((FootballDetail) current.getSportDetail()).withShootOutScore(invocation.getArgument(1))));
            return null;
        }).when(footballDetails).updateShootOutScore(any(), any());

        doAnswer(invocation -> {
            MatchDetailDocument document = invocation.getArgument(0);
            details.computeIfPresent(document.getId(),
                    (key, current) -> current.withSportDetail(invocation.getArgument(1)));
            return null;
        }).when(detailRepository).updateBaseballInningState(any(), any());

        mvc = MockMvcBuilders.standaloneSetup(new AdminEventViewSnapshotController(mapper, snapshots),
                        new AdminMatchDetailController(footballAdmin), new BaseballAdminMatchDetailController(baseballAdmin),
                        new AdminMatchController(matchAdmin),
                        new MatchAppController(appQuery, appStatistics, appOdds))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setMessageConverters(new StringHttpMessageConverter(StandardCharsets.UTF_8),
                        new MappingJackson2HttpMessageConverter(mapper))
                .build();

        footballBatch = fixture("football");
        ObjectNode target = fixture("targets").withObject("/football");
        String externalSuffix = new TransactionTemplate(transactions).execute(transaction -> {
            Sport sport = sport(SportCode.FOOTBALL, "1");
            League league = League.builder().sportId(sport.getId()).eName("스냅샷 " + UUID.randomUUID()).build();
            entityManager.persist(league);
            Team home = team(sport, "홈팀");
            Team away = team(sport, "원정팀");
            String suffix = "-" + league.getId();
            entityManager.persist(LeagueExternalMapping.of(DataOrigin.BETS, "120" + suffix, league.getId(), false));
            entityManager.persist(TeamExternalMapping.of(DataOrigin.BETS, "201" + suffix, home.getId()));
            entityManager.persist(TeamExternalMapping.of(DataOrigin.BETS, "202" + suffix, away.getId()));

            footballMatchId = insertMatch(sport, league, home, away, target, DataOrigin.MANUAL, null);
            otherManualMatchId = insertMatch(sport, league, home, away, target, DataOrigin.MANUAL, null);
            batchMatchId = insertMatch(sport, league, home, away, target, DataOrigin.BETS, "7002" + suffix);
            return suffix;
        });
        ((ObjectNode) footballBatch.path("results").get(0)).put("id", "7002" + externalSuffix);
        for (var result : footballBatch.path("results")) {
            ObjectNode event = (ObjectNode) result;
            event.withObject("/league").put("id", "120" + externalSuffix);
            event.withObject("/home").put("id", "201" + externalSuffix);
            event.withObject("/away").put("id", "202" + externalSuffix);
        }
    }

    @ParameterizedTest
    @CsvSource({"phase, 2, 1, HOME_WIN, 연장 홈승", "status, 1, 2, AWAY_WIN, 연장 홈패",
            "general, 2, 1, HOME_WIN, 연장 홈승", "general, 1, 2, AWAY_WIN, 연장 홈패"})
    void 수동_연장_종료를_앱_목록과_상세에서_동일하게_표시한다(
            String path, int home, int away, MatchResult winner, String text) {
        setPhase("EXTRA_SECOND_HALF");
        MatchUpdateRequest score = new MatchUpdateRequest();
        score.setHomeScore(home);
        score.setAwayScore(away);
        if ("general".equals(path)) {
            score.setStatusCode(MatchStatus.ENDED);
        }
        matchAdmin.updateMatch(footballMatchId, score);
        if ("phase".equals(path)) {
            setPhase("FULL_TIME");
        } else if ("status".equals(path)) {
            setFootballStatus("ENDED");
        }

        assertFootballResult(text, FootballFinishType.EXTRA_TIME, winner);
        verify(events).publishMatchStatusChanged(footballMatchId, MatchStatus.ENDED, text);
    }

    @ParameterizedTest
    @CsvSource({"SECOND_HALF, REGULATION", "EXTRA_TIME_WAITING, REGULATION", "EXTRA_TIME_ENDED, EXTRA_TIME"})
    void 수동_종료에서_연장_대기와_실제_연장_경기를_구분한다(String phase, FootballFinishType finishType) {
        setPhase(phase);
        setFootballScore(2, 1);
        setPhase("FULL_TIME");

        assertFootballResult(finishType == FootballFinishType.EXTRA_TIME ? "연장 홈승" : "홈승",
                finishType, MatchResult.HOME_WIN);
    }

    @Test
    void 단계가_없으면_승패만_확정한다() {
        setFootballScore(2, 1);
        setFootballStatus("ENDED");

        assertFootballResult("홈승", null, MatchResult.HOME_WIN);
    }

    @ParameterizedTest
    @CsvSource({"SECOND_HALF, 3, 4, AWAY_WIN", "EXTRA_SECOND_HALF, 5, 4, HOME_WIN"})
    void 수동_승부차기는_총점과_최종_점수를_구분한다(
            String phase, int home, int away, MatchResult result) {
        setFootballScore(1, 1);
        setPhase(phase);
        setPhase("PENALTY_SHOOTOUT");
        setShootOut(2, 2);
        assertThat(appQuery.getMatch(footballMatchId).shootOutScore().getHomeScore()).isEqualTo(2);
        setPhase("FULL_TIME");
        assertFootballResult("종료", null, MatchResult.UNKNOWN);
        assertThat(footballAdmin.getFootballMatchDetail(footballMatchId).getResult()).isEqualTo(MatchResult.UNKNOWN);
        assertThat(appQuery.getMatch(footballMatchId).shootOutScore()).isNull();

        clearInvocations(events);
        setShootOut(home, away);
        assertFootballResult("무승부", FootballFinishType.PENALTY_SHOOTOUT, result);
        var corrected = appQuery.getMatch(footballMatchId);
        assertThat(corrected.homeScore()).isEqualTo(1);
        assertThat(corrected.awayScore()).isEqualTo(1);
        assertThat(corrected.shootOutScore().getHomeScore()).isEqualTo(home);
        assertThat(corrected.shootOutScore().getAwayScore()).isEqualTo(away);
        verify(events, org.mockito.Mockito.never()).publishMatchStatusChanged(any(), any(), any());
    }

    @Test
    void 단계_정정과_재개로_유효하지_않은_기록을_해제한_뒤_재종료한다() {
        setFootballScore(2, 1);
        setPhase("EXTRA_SECOND_HALF");
        setPhase("PENALTY_SHOOTOUT");
        setShootOut(3, 4);
        setPhase("EXTRA_SECOND_HALF");
        assertThat(appQuery.getMatch(footballMatchId).shootOutScore()).isNull();
        setPhase("SECOND_HALF");
        setPhase("FULL_TIME");
        assertFootballResult("홈승", FootballFinishType.REGULATION, MatchResult.HOME_WIN);

        setFootballStatus("IN_PLAY");
        assertThat(appQuery.getMatch(footballMatchId).homeScore()).isEqualTo(2);
        assertThat(appQuery.getMatch(footballMatchId).finishType()).isNull();
        assertThat(appQuery.getMatch(footballMatchId).statusDisplay().getDetail()).isNull();
        setPhase("EXTRA_SECOND_HALF");
        setPhase("FULL_TIME");
        assertFootballResult("연장 홈승", FootballFinishType.EXTRA_TIME, MatchResult.HOME_WIN);

        setFootballScore(1, 2);
        assertFootballResult("연장 홈패", FootballFinishType.EXTRA_TIME, MatchResult.AWAY_WIN);
    }

    @Test
    void 수동_승부차기와_총점이_맞지_않으면_총점_정정_후에만_확정한다() {
        setFootballScore(2, 1);
        setPhase("PENALTY_SHOOTOUT");
        setShootOut(3, 4);
        setFootballStatus("ENDED");
        assertFootballResult("종료", null, MatchResult.UNKNOWN);

        setFootballScore(2, 2);
        assertFootballResult("무승부", FootballFinishType.PENALTY_SHOOTOUT, MatchResult.AWAY_WIN);
    }

    @Test
    void 재개와_단계_정정_후_이전_자동_승부차기_결과를_사용하지_않는다() {
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            Match match = matches.findByIdForUpdate(batchMatchId).orElseThrow();
            match.updateHomeScore(1);
            match.updateAwayScore(1);
            match.updateStatus(MatchStatus.ENDED);
        });
        details.computeIfPresent(batchMatchId, (id, current) -> current.withSportDetail(
                FootballMatchState.finish(FootballDetail.empty(), true, true, false,
                        new FootballResultRecord.Total(new FootballResultRecord.Score(1, 1)),
                        new FootballResultRecord.Score(3, 4))));
        MatchUpdateRequest handover = new MatchUpdateRequest();
        handover.setIsManual(true);
        matchAdmin.updateMatch(batchMatchId, handover);
        assertThat(appQuery.getMatch(batchMatchId).finishType()).isEqualTo(FootballFinishType.PENALTY_SHOOTOUT);

        MatchUpdateRequest reopen = new MatchUpdateRequest();
        reopen.setStatusCode(MatchStatus.IN_PLAY);
        matchAdmin.updateMatch(batchMatchId, reopen);
        footballAdmin.updatePhase(batchMatchId,
                mapper.convertValue(Map.of("footballPhase", "SECOND_HALF"), FootballPhaseTransitionRequest.class));
        MatchUpdateRequest finish = new MatchUpdateRequest();
        finish.setStatusCode(MatchStatus.ENDED);
        matchAdmin.updateMatch(batchMatchId, finish);

        var corrected = appQuery.getMatch(batchMatchId);
        assertThat(corrected.finishType()).isEqualTo(FootballFinishType.REGULATION);
        assertThat(corrected.shootOutScore()).isNull();
        assertThat(((EndedStatusDisplayDetailResponse) corrected.statusDisplay().getDetail()).getResult())
                .isEqualTo("DRAW");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 축구_점수_API로_야구_총점을_바꿀_수_없다(boolean ended) throws Exception {
        prepareBaseballMatch();
        if (ended) {
            setBaseballStatus("ENDED");
        }
        Match before = matches.findById(baseballMatchId).orElseThrow();
        var detail = details.get(baseballMatchId);
        clearInvocations(events);

        mvc.perform(put(DETAIL + "/score", baseballMatchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"homeScore\":7,\"awayScore\":4}"))
                .andExpect(status().isBadRequest());

        Match after = matches.findById(baseballMatchId).orElseThrow();
        assertThat(after.getHomeScore()).isEqualTo(before.getHomeScore());
        assertThat(after.getAwayScore()).isEqualTo(before.getAwayScore());
        assertThat(details.get(baseballMatchId)).isSameAs(detail);
        verifyNoInteractions(events);
    }

    @Test
    void 야구_이닝을_정정한_뒤_일반_수정으로_총점을_덮어쓸_수_없다() throws Exception {
        prepareBaseballMatch();
        setBaseballInnings("""
                {"inningScores":[{"inningNumber":1,"homeScore":4,"awayScore":4},
                                 {"inningNumber":10,"homeScore":0,"awayScore":0}]}
                """);
        setBaseballStatus("ENDED");
        setBaseballInnings("""
                {"inningScores":[{"inningNumber":10,"homeScore":1}]}
                """);

        mvc.perform(patch("/api/v1/admin/matches/{id}", baseballMatchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"homeScore\":9,\"awayScore\":0}"))
                .andExpect(status().isOk());
        assertBaseballScores(5, 4, "홈승");
    }

    @Test
    void 과거_야구의_이닝이_같으면_총점을_보존하고_실제_이닝_정정만_반영한다() throws Exception {
        prepareBaseballMatch();
        new TransactionTemplate(transactions).executeWithoutResult(tx -> {
            Match match = matches.findByIdForUpdate(baseballMatchId).orElseThrow();
            match.updateStatus(MatchStatus.ENDED);
            match.updateHomeScore(5);
            match.updateAwayScore(4);
        });
        details.computeIfPresent(baseballMatchId, (id, doc) -> doc.withSportDetail(BaseballDetail.builder()
                .inningScores(BaseballInningScores.of(Map.of(BaseballHalfInning.FIRST_INNING_TOP, 4,
                        BaseballHalfInning.FIRST_INNING_BOTTOM, 4))).build()));

        assertBaseballScores(5, 4, "홈승");
        setBaseballInnings("""
                {"inningScores":[{"inningNumber":1,"homeScore":4}]}
                """);
        assertBaseballScores(5, 4, "홈승");
        verifyNoInteractions(events);
        setBaseballInnings("""
                {"inningScores":[{"inningNumber":10,"awayScore":1}]}
                """);
        assertBaseballScores(4, 5, "홈패");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void 야구_종료에서_빈_이닝과_명시적인_0점을_구분한다(boolean scored) throws Exception {
        prepareBaseballMatch();
        details.computeIfPresent(baseballMatchId, (id, doc) -> doc.withSportDetail(BaseballDetail.empty()));
        if (scored) {
            setBaseballInnings("""
                    {"inningScores":[{"inningNumber":1,"homeScore":0,"awayScore":0}]}
                    """);
        }
        setBaseballStatus("ENDED");
        assertBaseballScores(scored ? 0 : null, scored ? 0 : null, scored ? "무승부" : "종료");
    }

    private void setBaseballInnings(String body) throws Exception {
        mvc.perform(put(DETAIL + "/baseball/inning-scores", baseballMatchId)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    private void setBaseballStatus(String status) throws Exception {
        mvc.perform(put(DETAIL + "/baseball/status", baseballMatchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(Map.of("status", status))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    private void assertBaseballScores(Integer home, Integer away, String text) {
        var admin = baseballAdmin.getBaseballMatchDetail(baseballMatchId);
        var detail = appQuery.getMatch(baseballMatchId);
        assertThat(admin.getHomeScore()).isEqualTo(home);
        assertThat(admin.getAwayScore()).isEqualTo(away);
        assertThat(detail.homeScore()).isEqualTo(home);
        assertThat(detail.awayScore()).isEqualTo(away);
        assertThat(detail.statusDisplay().getDisplayText()).isEqualTo(text);
        var ended = (EndedStatusDisplayDetailResponse) detail.statusDisplay().getDetail();
        assertThat(admin.getResult().name()).isEqualTo(ended.getResult());
        Match match = matches.findById(baseballMatchId).orElseThrow();
        var item = appQuery.getMatchesWithFeatured(match.getStartAt().toLocalDate(), SportCode.BASEBALL, match.getLeagueId())
                .getLeagueMatches().get(0).getMatches().get(0);
        assertThat(item.getStatusDisplay()).usingRecursiveComparison().isEqualTo(detail.statusDisplay());
        assertThat(item.getHomeScore()).isEqualTo(home);
        assertThat(item.getAwayScore()).isEqualTo(away);
    }

    private void setFootballScore(int home, int away) {
        MatchUpdateRequest score = new MatchUpdateRequest();
        score.setHomeScore(home);
        score.setAwayScore(away);
        matchAdmin.updateMatch(footballMatchId, score);
    }

    private void setShootOut(int home, int away) {
        var request = mapper.convertValue(Map.of("homeShootOutScore", home, "awayShootOutScore", away),
                FootballShootOutScoreUpdateRequest.class);
        footballAdmin.updateShootOutScore(footballMatchId, request);
    }

    private void setPhase(String phase) {
        var request = mapper.convertValue(Map.of("footballPhase", phase), FootballPhaseTransitionRequest.class);
        footballAdmin.updatePhase(footballMatchId, request);
    }

    private void setFootballStatus(String status) {
        var request = mapper.convertValue(Map.of("status", status), MatchStatusUpdateRequest.class);
        footballAdmin.updateMatchStatus(footballMatchId, request);
    }

    private void assertFootballResult(String text, FootballFinishType finishType, MatchResult winner) {
        var detail = appQuery.getMatch(footballMatchId);
        assertThat(detail.statusCode()).isEqualTo("ENDED");
        assertThat(detail.statusDisplay().getDisplayText()).isEqualTo(text);
        assertThat(detail.finishType()).isEqualTo(finishType);
        assertThat(((EndedStatusDisplayDetailResponse) detail.statusDisplay().getDetail()).getResult())
                .isEqualTo(winner.name());
        assertThat(footballAdmin.getFootballMatchDetail(footballMatchId).getResult()).isEqualTo(winner);
        Match match = matches.findById(footballMatchId).orElseThrow();
        var item = appQuery.getMatchesWithFeatured(match.getStartAt().toLocalDate(), SportCode.FOOTBALL, match.getLeagueId())
                .getLeagueMatches().get(0).getMatches().stream()
                .filter(row -> row.getId().equals(footballMatchId)).findFirst().orElseThrow();
        assertThat(item.getStatusDisplay()).usingRecursiveComparison().isEqualTo(detail.statusDisplay());
        assertThat(item.getFinishType()).isEqualTo(finishType);
        assertThat(item.getHomeScore()).isEqualTo(detail.homeScore());
        assertThat(item.getAwayScore()).isEqualTo(detail.awayScore());
    }

    @Test
    void 수동_진행_경기_한_건의_점수만_관리자_조회에_반영한다() throws Exception {
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));

        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 2, 1);
        assertFootball(otherManualMatchId, MatchStatus.IN_PLAY, 0, 0);
        assertFootball(batchMatchId, MatchStatus.IN_PLAY, 0, 0);
        assertThat(matches.findById(footballMatchId).orElseThrow()).satisfies(match -> {
            assertThat(match.getDataOrigin()).isEqualTo(DataOrigin.MANUAL);
            assertThat(match.getApiMatchId()).isNull();
            assertThat(match.getStadiumId()).isEqualTo(41L);
        });
    }

    @Test
    void 과거_축구_시계와_팀별_통계를_반영하고_부수_작용을_발생시키지_않는다() throws Exception {
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT).andExpect(status().isOk());
        assertFrozenClock();
        Thread.sleep(1100);
        assertFrozenClock();
        mvc.perform(get(APP_DETAIL, footballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.homeScore").value(2))
                .andExpect(jsonPath("$.data.awayScore").value(1))
                .andExpect(jsonPath("$.data.statusDisplay.detail.phaseElapsedSeconds").value(740))
                .andExpect(jsonPath("$.data.statusDisplay.detail.running").value(false));
        verifyNoInteractions(bets, lineups, lineupQueue, events, sportEvents);
    }

    @Test
    void 공급자_기준_시각이_있으면_수집_시각_대신_저장한다() throws Exception {
        Instant providerTime = CAPTURED_AT.toInstant().minusSeconds(5);
        footballEvent().put("inplay_updated_at", providerTime.getEpochSecond());
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT).andExpect(status().isOk());
        mvc.perform(get(DETAIL, footballMatchId))
                .andExpect(jsonPath("$.data.footballDetail.clockSyncedAt").value(providerTime.getEpochSecond()))
                .andExpect(jsonPath("$.data.footballDetail.running").value(false));
    }

    @Test
    void 승부차기_이벤트에_null_항목이_있으면_입력을_거절하고_경기_데이터를_보존한다() throws Exception {
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outcome").value("applied"));

        ObjectNode event = footballEvent();
        event.put("time_status", "3").put("ss", "4-3");
        event.withObject("/timer").put("md", 4);
        event.putArray("events").addNull();

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT.plusMinutes(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("C001"))
                .andExpect(jsonPath("$.error.message").value("events 배열에 null 항목이 있습니다."));

        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 2, 1);
        assertFrozenClock();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 승부차기_이벤트가_생략되거나_빈_배열이어도_스냅샷을_적용한다(boolean emptyEvents) throws Exception {
        ObjectNode event = footballEvent();
        event.withObject("/timer").put("md", 4);
        if (emptyEvents) {
            event.putArray("events");
        } else {
            event.remove("events");
        }

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outcome").value("applied"));

        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
        mvc.perform(get(DETAIL, footballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.footballDetail.phaseCode").value("PENALTY_SHOOTOUT"));
    }

    private void assertFrozenClock() throws Exception {
        mvc.perform(get(DETAIL, footballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.footballDetail.phaseCode").value("FIRST_HALF"))
                .andExpect(jsonPath("$.data.footballDetail.phaseElapsedSeconds").value(740))
                .andExpect(jsonPath("$.data.footballDetail.clockSyncedAt").value(CAPTURED_AT.toEpochSecond()))
                .andExpect(jsonPath("$.data.footballDetail.running").value(false))
                .andExpect(jsonPath("$.data.footballDetail.homeStats.shots").value(12))
                .andExpect(jsonPath("$.data.footballDetail.homeStats.shotsOnTarget").value(5))
                .andExpect(jsonPath("$.data.footballDetail.awayStats.shots").value(5))
                .andExpect(jsonPath("$.data.footballDetail.awayStats.shotsOnTarget").value(3));
    }

    @Test
    void 수동_관리로_전환한_BETS_경기는_적용할_수_없다() throws Exception {
        apply(batchMatchId, "1324", footballBatch, CAPTURED_AT).andExpect(status().isBadRequest());
        verifyNoInteractions(detailRepository);
        assertFootball(batchMatchId, MatchStatus.IN_PLAY, 0, 0);
    }

    @ParameterizedTest
    @CsvSource({"NOT_STARTED", "ENDED"})
    void 진행_중이_아닌_대상은_상태를_알려주고_건너뛴다(MatchStatus currentStatus) throws Exception {
        new TransactionTemplate(transactions).executeWithoutResult(transaction ->
                matches.findById(footballMatchId).orElseThrow().updateStatus(currentStatus));

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.outcome").value("skipped"))
                .andExpect(jsonPath("$.data.reason").value(org.hamcrest.Matchers.containsString(currentStatus.name())));
        verifyNoInteractions(detailRepository);
        assertFootball(footballMatchId, currentStatus, 0, 0);
    }

    @ParameterizedTest
    @CsvSource({"sport_id,false", "league,false", "home,false", "away,false", "sport_id,true",
            "league,true", "home,true", "away,true"})
    void 종목_리그_팀_매핑이_없거나_불일치하면_저장하지_않는다(String field, boolean missing) throws Exception {
        ObjectNode event = footballEvent();
        if (missing) {
            event.remove(field);
        } else if (field.equals("sport_id")) {
            event.put(field, "unmapped");
        } else {
            event.withObject("/" + field).put("id", "unmapped");
        }
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT).andExpect(status().isBadRequest());
        verifyNoInteractions(detailRepository);
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
    }

    @Test
    void 상세_저장이_실패하면_적용_성공을_응답하지_않는다() throws Exception {
        doThrow(new DataAccessResourceFailureException("상세 저장 실패"))
                .when(detailRepository).updateSnapshotDetail(any(), any(), any());

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.success").value(false));
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
        mvc.perform(get(DETAIL, footballMatchId))
                .andExpect(jsonPath("$.data.footballDetail.phaseCode").doesNotExist());
    }

    @Test
    void 종료_상세만_남은_경기에_승부차기_원문을_적용해도_총점을_보존한다() throws Exception {
        // MySQL은 진행 중 0-0이고 MongoDB에만 정규시간 종료 기록이 남았다.
        var record = new FootballResultRecord(false, false, true, true,
                new FootballResultRecord.Total(new FootballResultRecord.Score(0, 0)), null);
        details.computeIfPresent(footballMatchId, (id, document) ->
                document.withSportDetail(FootballDetail.builder().resultRecord(record).build()));
        ObjectNode event = footballEvent();
        event.put("time_status", "1").put("ss", "3-4");
        event.withObject("/timer").put("md", 4);
        event.withObject("/scores").set("4", mapper.createObjectNode().put("home", 3).put("away", 4));

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
        assertThat(appQuery.getMatch(footballMatchId).shootOutScore().getAwayScore()).isEqualTo(4);
        verifyNoInteractions(bets, events, sportEvents);
    }

    @Test
    void 상세_저장_이후_커밋이_실패하면_경기_행을_롤백하고_실패를_응답한다() throws Exception {
        doAnswer(invocation -> {
            MatchDetailDocument current = invocation.getArgument(0);
            details.put(current.getId(), current.withSportDetail(invocation.getArgument(2)));
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    throw new TransactionSystemException("경기 행 커밋 실패");
                }
            });
            return null;
        }).when(detailRepository).updateSnapshotDetail(any(), any(), any());
        footballEvent().put("time_status", 3);

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.success").value(false));
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
        assertFrozenClock();
    }

    @Test
    void 야구_초말이_바뀌어도_관리자_중계_입력과_빠진_이닝을_유지한다() throws Exception {
        prepareBaseballMatch();

        apply(baseballMatchId, "8124", baseballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));

        mvc.perform(get(DETAIL + "/baseball", baseballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.homeScore").value(1))
                .andExpect(jsonPath("$.data.awayScore").value(2))
                .andExpect(jsonPath("$.data.baseballDetail.currentInning.halfInningCode").value("SECOND_INNING_TOP"))
                .andExpect(jsonPath("$.data.baseballDetail.inningScores[0].homeScore").value(1))
                .andExpect(jsonPath("$.data.baseballDetail.inningScores[0].awayScore").value(0))
                .andExpect(jsonPath("$.data.baseballDetail.inningScores[1].awayScore").value(2))
                .andExpect(jsonPath("$.data.baseballDetail.detailedBroadcastEnabled").value(true))
                .andExpect(jsonPath("$.data.baseballDetail.balls").value(2))
                .andExpect(jsonPath("$.data.baseballDetail.strikes").value(1))
                .andExpect(jsonPath("$.data.baseballDetail.outs").value(1))
                .andExpect(jsonPath("$.data.baseballDetail.baseStates[0].runnerName").value("첫 베이스 주자"))
                .andExpect(jsonPath("$.data.baseballDetail.pitcher").value("등록 투수"))
                .andExpect(jsonPath("$.data.baseballDetail.batter").value("등록 타자"));

        mvc.perform(get(APP_DETAIL, baseballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.homeScore").value(1))
                .andExpect(jsonPath("$.data.awayScore").value(2))
                .andExpect(jsonPath("$.data.sportDetail.currentInning.code").value("SECOND_INNING_TOP"))
                .andExpect(jsonPath("$.data.sportDetail.inningScores[1].awayScore").value(2))
                .andExpect(jsonPath("$.data.sportDetail.detailed.count.balls").value(2));
    }

    @Test
    void 야구_홈과_원정이_뒤바뀐_입력을_거절하고_팀과_점수를_보존한다() throws Exception {
        prepareBaseballMatch();
        Match before = matches.findById(baseballMatchId).orElseThrow();
        ObjectNode event = (ObjectNode) baseballBatch.path("results").get(1);
        var home = event.get("home");
        event.set("home", event.get("away"));
        event.set("away", home);

        apply(baseballMatchId, "8124", baseballBatch, CAPTURED_AT)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("홈·원정")));
        verifyNoInteractions(detailRepository);
        assertThat(matches.findById(baseballMatchId).orElseThrow()).satisfies(current -> {
            assertThat(current.getHomeId()).isEqualTo(before.getHomeId());
            assertThat(current.getAwayId()).isEqualTo(before.getAwayId());
            assertThat(current.getHomeScore()).isEqualTo(before.getHomeScore());
            assertThat(current.getAwayScore()).isEqualTo(before.getAwayScore());
            assertThat(current.getStatusCode()).isEqualTo(before.getStatusCode());
        });
    }

    @Test
    void 응답을_잃은_스냅샷을_재전송하면_다시_적용한다() throws Exception {
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT);
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 2, 1);

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        verify(detailRepository, times(2)).updateSnapshotDetail(any(), any(), any());
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 2, 1);
    }

    @Test
    void 앞서_수집한_스냅샷도_반영하고_빠진_점수와_상세는_유지한다() throws Exception {
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT).andExpect(status().isOk());
        footballEvent().put("ss", "0-0");
        footballEvent().remove("stats");
        footballEvent().remove("timer");

        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT.minusMinutes(5))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
        assertFrozenClock();

        footballEvent().put("ss", "3-");
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT.minusMinutes(10)).andExpect(status().isOk());
        assertFootball(footballMatchId, MatchStatus.IN_PLAY, 0, 0);
    }

    @Test
    void 야구_종료_스냅샷은_공식_총점과_달라도_저장된_이닝과_새_이닝을_합산한다() throws Exception {
        prepareBaseballMatch();
        var event = (ObjectNode) baseballBatch.path("results").get(1);
        event.put("time_status", "3");
        event.withObject("/scores").set("10", mapper.createObjectNode().put("away", 3).put("home", 4));
        event.withObject("/scores").remove("2");

        apply(baseballMatchId, "8124", baseballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        assertBaseballScores(4, 4, "무승부");
        var saved = (BaseballDetail) details.get(baseballMatchId).getSportDetail();
        assertThat(saved.getPitcher()).isEqualTo("등록 투수");
        assertThat(saved.getBatter()).isEqualTo("등록 타자");
        assertThat(saved.getCount().getBalls()).isEqualTo(2);
        verifyNoInteractions(bets, events, sportEvents);
    }

    @Test
    void 종료_스냅샷_적용_후_과거_진행_중_요청은_건너뛴다() throws Exception {
        footballEvent().put("time_status", 3);
        footballEvent().withObject("/scores").set("3", mapper.createObjectNode().put("home", 2).put("away", 1));
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        assertFootball(footballMatchId, MatchStatus.ENDED, 2, 1);
        assertFootballResult("연장 홈승", FootballFinishType.EXTRA_TIME, MatchResult.HOME_WIN);
        verifyNoInteractions(bets, events, sportEvents);

        clearInvocations(detailRepository);
        footballEvent().put("time_status", "1").put("ss", "1-0");
        apply(footballMatchId, "1324", footballBatch, CAPTURED_AT.minusMinutes(5))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("skipped"))
                .andExpect(jsonPath("$.data.reason").value(org.hamcrest.Matchers.containsString("ENDED")));
        verifyNoInteractions(detailRepository);
        assertFootball(footballMatchId, MatchStatus.ENDED, 2, 1);
    }

    @Test
    void 야구_총점만_받으면_별도_입력된_현재_초말을_보존한다() throws Exception {
        prepareBaseballMatch();
        details.computeIfPresent(baseballMatchId, (id, document) -> {
            BaseballDetail previous = (BaseballDetail) document.getSportDetail();
            return document.withSportDetail(previous.toBuilder()
                    .currentHalfInning(BaseballHalfInning.THIRD_INNING_TOP).build());
        });
        ObjectNode event = (ObjectNode) baseballBatch.path("results").get(1);
        event.withObject("/scores").set("2", mapper.createObjectNode().putNull("home").putNull("away"));

        apply(baseballMatchId, "8124", baseballBatch, CAPTURED_AT)
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.outcome").value("applied"));
        mvc.perform(get(DETAIL + "/baseball", baseballMatchId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.homeScore").value(1))
                .andExpect(jsonPath("$.data.awayScore").value(0))
                .andExpect(jsonPath("$.data.baseballDetail.currentInning.halfInningCode").value("THIRD_INNING_TOP"))
                .andExpect(jsonPath("$.data.baseballDetail.inningScores[0].homeScore").value(1));
    }

    private void prepareBaseballMatch() throws Exception {
        baseballBatch = fixture("baseball");
        ObjectNode target = fixture("targets").withObject("/baseball");
        String suffix = new TransactionTemplate(transactions).execute(transaction -> {
            Sport sport = sport(SportCode.BASEBALL, "16");
            League league = League.builder().sportId(sport.getId()).eName("스냅샷 " + UUID.randomUUID()).build();
            entityManager.persist(league);
            Team home = team(sport, "홈팀");
            Team away = team(sport, "원정팀");
            String externalSuffix = "-" + league.getId();
            entityManager.persist(LeagueExternalMapping.of(DataOrigin.BETS, "130" + externalSuffix, league.getId(), false));
            entityManager.persist(TeamExternalMapping.of(DataOrigin.BETS, "301" + externalSuffix, home.getId()));
            entityManager.persist(TeamExternalMapping.of(DataOrigin.BETS, "302" + externalSuffix, away.getId()));

            baseballMatchId = insertMatch(sport, league, home, away, target, DataOrigin.MANUAL, null);
            return externalSuffix;
        });
        ObjectNode event = (ObjectNode) baseballBatch.path("results").get(1);
        event.withObject("/league").put("id", "130" + suffix);
        event.withObject("/home").put("id", "302" + suffix);
        event.withObject("/away").put("id", "301" + suffix);

        BaseballDetail detail = BaseballDetail.builder()
                .inningScores(BaseballInningScores.of(Map.of(
                        BaseballHalfInning.FIRST_INNING_TOP, 0, BaseballHalfInning.FIRST_INNING_BOTTOM, 1)))
                .currentHalfInning(BaseballHalfInning.FIRST_INNING_BOTTOM)
                .detailedBroadcastEnabled(true)
                .count(new BaseballCount(2, 1, 1))
                .baseStates(BaseballBaseStates.of(Map.of(BaseballBase.FIRST_BASE,
                        new BaseballBaseStates.BaseballBaseState(true, "첫 베이스 주자"))))
                .pitcher("등록 투수")
                .batter("등록 타자")
                .build();
        details.computeIfPresent(baseballMatchId, (id, document) -> document.withSportDetail(detail));
    }

    private void assertFootball(Long id, MatchStatus matchStatus, int home, int away) throws Exception {
        mvc.perform(get(DETAIL, id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.statusCode").value(matchStatus.name()))
                .andExpect(jsonPath("$.data.homeScore").value(home))
                .andExpect(jsonPath("$.data.awayScore").value(away));
    }

    private ObjectNode footballEvent() {
        return (ObjectNode) footballBatch.path("results").get(1);
    }

    private ResultActions apply(Long id, String eventId, ObjectNode batch, OffsetDateTime capturedAt) throws Exception {
        ObjectNode body = mapper.createObjectNode()
                .put("eventId", eventId)
                .put("snapshotId", "capture-" + capturedAt.toEpochSecond())
                .put("capturedAt", capturedAt.toString())
                .put("rawResponse", batch.toString());
        return mvc.perform(post(DETAIL + "/event-view-snapshots", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.toString()));
    }

    private ObjectNode fixture(String name) throws Exception {
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/event-view-snapshots/" + name + ".json"))) {
            return (ObjectNode) mapper.readTree(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private Sport sport(SportCode code, String externalId) {
        return sports.findAllByOrderByIdAsc().stream().filter(sport -> sport.getSportCode() == code).findFirst().orElseGet(() -> {
            Sport sport = Sport.builder().sportCode(code).build();
            entityManager.persist(sport);
            entityManager.persist(SportExternalMapping.of(DataOrigin.BETS, externalId, sport.getId()));
            return sport;
        });
    }

    private Team team(Sport sport, String name) {
        Team team = Team.builder().sport(sport).dataOrigin(DataOrigin.BETS).kName(name).build();
        entityManager.persist(team);
        return team;
    }

    private Long insertMatch(Sport sport, League league, Team home, Team away, ObjectNode target,
                             DataOrigin origin, String externalId) {
        Match match = Match.builder()
                .sportId(sport.getId()).leagueId(league.getId()).homeId(home.getId()).awayId(away.getId())
                .dataOrigin(origin).apiMatchId(externalId).isManual(target.path("manual").asBoolean())
                .statusCode(MatchStatus.valueOf(target.path("statusCode").asText()))
                .startAt(LocalDateTime.of(2026, 11, 5, 18, 30))
                .homeScore(target.path("homeScore").asInt()).awayScore(target.path("awayScore").asInt())
                .stadiumId(target.path("stadiumId").asLong())
                .build();
        entityManager.persist(match);
        details.put(match.getId(), MatchDetailDocument.builder()
                .id(match.getId()).type(sport.getSportCode()).sportDetail(FootballDetail.empty()).build());
        return match.getId();
    }

    @TestConfiguration
    static class JsonConfiguration {
        @Bean
        ObjectMapper objectMapper() {
            return Jackson2ObjectMapperBuilder.json().build();
        }
    }
}
