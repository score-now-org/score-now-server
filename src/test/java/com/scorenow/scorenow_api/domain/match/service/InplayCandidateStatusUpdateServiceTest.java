package com.scorenow.scorenow_api.domain.match.service;

import com.querydsl.jpa.impl.JPAQueryFactory;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.controller.MatchRealtimeController;
import com.scorenow.scorenow_api.domain.match.dto.MatchCandidate;
import com.scorenow.scorenow_api.domain.match.dto.sse.MatchRealtimeEvent;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchScreenChangePublisher;
import com.scorenow.scorenow_api.domain.match.realtime.MatchSseEmitterRegistry;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.result.MatchResultResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.InplayStatusDisplayResolverRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.baseball.BaseballInplayStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.sport.entity.Sport;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:inplay-status;MODE=MySQL")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({
        InplayCandidateStatusUpdateService.class, MatchSseEmitterRegistry.class,
        MatchRealtimeEventPublisher.class, MatchScreenChangePublisher.class, MatchStatusDisplayResolver.class,
        InplayStatusDisplayResolverRegistry.class, BaseballInplayStatusDisplayResolver.class,
        MatchResultResolverRegistry.class, FootballClockDisplayTextResolver.class,
        InplayCandidateStatusUpdateServiceTest.StatusEvents.class
})
class InplayCandidateStatusUpdateServiceTest {

    @Autowired private InplayCandidateStatusUpdateService service;
    @Autowired private MatchRepository matches;
    @Autowired private MatchSseEmitterRegistry registry;
    @Autowired private EntityManager entityManager;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private StatusEvents statusEvents;

    @MockBean private MatchDetailRepository details;
    @MockBean private JPAQueryFactory queryFactory;
    @MockBean(name = "mongoMappingContext") private MongoMappingContext mongoMappingContext;

    @BeforeEach
    void clearEvents() {
        statusEvents.received.clear();
    }

    @ParameterizedTest
    @CsvSource({"FOOTBALL, IN_PLAY", "BASEBALL, IN_PLAY", "FOOTBALL, TO_BE_FIXED", "BASEBALL, TO_BE_FIXED"})
    void 자동_상태_전환은_커밋_후_신규_점수판과_기존_이벤트를_전달한다(
            SportCode sport, MatchStatus target) throws Exception {
        var candidate = insertMatch(sport, MatchStatus.NOT_STARTED, false);
        var legacy = subscribe("events", candidate);
        var changes = subscribe("changes", candidate);

        var transactions = new TransactionTemplate(transactionManager);
        transactions.executeWithoutResult(transaction -> {
            assertThat(transition(List.of(candidate), target)).isEqualTo(1);
            assertThat(body(changes)).doesNotContain("event:MATCH_CHANGED");
            assertThat(statusEvents.received).isEmpty();
        });

        assertThat(body(legacy)).contains("event:MATCH_STATUS_CHANGED").doesNotContain("event:MATCH_CHANGED");
        assertThat(body(changes)).contains("event:MATCH_CHANGED", "\"sportCode\":\"" + sport.name() + "\"",
                "\"scoreboard\":", "\"statusCode\":\"" + target.name() + "\"",
                "\"homeScore\":0", "\"awayScore\":0")
                .doesNotContain("event:MATCH_STATUS_CHANGED", "\"clock\":", "\"playState\":", "\"inning\":");
        assertThat(statusEvents.received).containsExactly("MATCH_STATUS_CHANGED");
        assertThat(matches.findById(candidate.getMatchId()).orElseThrow().getStatusCode()).isEqualTo(target);

        String previous = body(changes);
        assertThat(transition(List.of(candidate), target)).isZero();
        assertThat(body(changes)).isEqualTo(previous);
        assertThat(statusEvents.received).containsExactly("MATCH_STATUS_CHANGED");
    }

    @Test
    void 자동_상태_전환이_롤백되면_신규_점수판을_전달하지_않는다() throws Exception {
        var candidate = insertMatch(SportCode.FOOTBALL, MatchStatus.NOT_STARTED, false);
        var changes = subscribe("changes", candidate);
        new TransactionTemplate(transactionManager).executeWithoutResult(transaction -> {
            assertThat(transition(List.of(candidate), MatchStatus.IN_PLAY)).isEqualTo(1);
            transaction.setRollbackOnly();
        });
        assertThat(body(changes)).doesNotContain("event:MATCH_CHANGED");
        assertThat(statusEvents.received).isEmpty();
        assertThat(matches.findById(candidate.getMatchId()).orElseThrow().getStatusCode())
                .isEqualTo(MatchStatus.NOT_STARTED);
    }

    @Test
    void 대기열에_남은_종료_경기와_수동_경기의_상태를_보호한다() throws Exception {
        var ended = insertMatch(SportCode.FOOTBALL, MatchStatus.ENDED, false);
        var manual = insertMatch(SportCode.FOOTBALL, MatchStatus.NOT_STARTED, true);
        var changes = subscribe("changes", ended, manual);

        assertThat(transition(List.of(ended, manual), MatchStatus.IN_PLAY)).isZero();

        assertThat(body(changes)).doesNotContain("event:MATCH_CHANGED");
        assertThat(statusEvents.received).isEmpty();
        assertThat(matches.findById(ended.getMatchId()).orElseThrow().getStatusCode()).isEqualTo(MatchStatus.ENDED);
        assertThat(matches.findById(manual.getMatchId()).orElseThrow().getStatusCode()).isEqualTo(MatchStatus.NOT_STARTED);
    }

    private int transition(List<MatchCandidate> candidates, MatchStatus status) {
        return status == MatchStatus.IN_PLAY ? service.updateInplayStatuses(candidates)
                : service.updateToBeFixedStatuses(candidates);
    }

    private MatchCandidate insertMatch(SportCode code, MatchStatus status, boolean manual) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var sport = entityManager.createQuery("select s from Sport s where s.sportCode = :code", Sport.class)
                    .setParameter("code", code).getResultList().stream().findFirst()
                    .orElseGet(() -> {
                        var created = Sport.builder().sportCode(code).build();
                        entityManager.persist(created);
                        return created;
                    });
            var startAt = LocalDateTime.of(2026, 12, 20, 12, 30);
            var match = matches.save(Match.builder().sportId(sport.getId()).statusCode(status)
                    .startAt(startAt).dataOrigin(DataOrigin.BETS).homeScore(0).awayScore(0).isManual(manual).build());
            return new MatchCandidate(match.getId(), sport.getId(), DataOrigin.BETS, "100", "1", startAt);
        });
    }

    private MockHttpServletResponse subscribe(String path, MatchCandidate... candidates) throws Exception {
        var mvc = MockMvcBuilders.standaloneSetup(new MatchRealtimeController(registry)).build();
        var ids = Arrays.stream(candidates).map(c -> c.getMatchId().toString()).toArray(String[]::new);
        return mvc.perform(get("/api/v1/app/matches/" + path).param("matchIds", ids)
                        .accept(MediaType.TEXT_EVENT_STREAM)).andReturn().getResponse();
    }

    private String body(MockHttpServletResponse response) {
        return new String(response.getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    static class StatusEvents {
        private final List<String> received = new ArrayList<>();

        @TransactionalEventListener
        void onMatchEvent(MatchRealtimeEvent<?> event) {
            received.add(event.getType());
        }
    }
}
