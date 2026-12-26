package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.document.MatchDetailDocument;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballClock;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballDetail;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballPhase;
import com.scorenow.scorenow_api.domain.match.document.sportdetail.football.FootballStats;
import com.scorenow.scorenow_api.domain.match.dto.request.FootballClockCorrectionRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.FootballStatsUpdateRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchScoreUpdateRequest;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.FootballMatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.displaytext.football.FootballClockDisplayTextResolver;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.processor.SportDetailEventProcessorRegistry;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class FootballAdminMatchDetailServiceTest {

    private static final Long MATCH_ID = 1L;

    @InjectMocks
    private FootballAdminMatchDetailService service;

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private SportCodeResolver sportCodeResolver;
    @Mock
    private MatchDetailRepository matchDetailRepository;
    @Mock
    private FootballMatchDetailRepository footballMatchDetailRepository;
    @Mock
    private MatchRealtimeEventPublisher eventPublisher;
    @Mock
    private SportDetailEventProcessorRegistry eventProcessorRegistry;
    @Mock
    private FootballClockDisplayTextResolver footballClockDisplayTextResolver;
    @Mock
    private MatchStatusDisplayResolver matchStatusDisplayResolver;
    @Mock
    private MatchScheduledStartAtUpdater matchScheduledStartAtUpdater;

    @Test
    void 양팀_점수가_모두_변경되어도_점수와_이벤트를_갱신한다() {
        Match match = Match.builder()
                .id(MATCH_ID)
                .sportId(1L)
                .homeScore(0)
                .awayScore(0)
                .build();
        MatchScoreUpdateRequest request = new MatchScoreUpdateRequest();
        ReflectionTestUtils.setField(request, "homeScore", 2);
        ReflectionTestUtils.setField(request, "awayScore", 1);
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));

        given(sportCodeResolver.resolveByInternalSportId(1L)).willReturn(SportCode.FOOTBALL);
        service.updateMatchScore(MATCH_ID, request);

        assertThat(match.getHomeScore()).isEqualTo(2);
        assertThat(match.getAwayScore()).isEqualTo(1);
        then(eventPublisher).should().publishScoreChanged(MATCH_ID, 2, 1);
    }

    @Test
    void 같은_점수면_이벤트를_발행하지_않는다() {
        Match match = Match.builder()
                .id(MATCH_ID)
                .sportId(1L)
                .homeScore(2)
                .awayScore(1)
                .build();
        MatchScoreUpdateRequest request = new MatchScoreUpdateRequest();
        ReflectionTestUtils.setField(request, "homeScore", 2);
        ReflectionTestUtils.setField(request, "awayScore", 1);
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));

        given(sportCodeResolver.resolveByInternalSportId(1L)).willReturn(SportCode.FOOTBALL);
        service.updateMatchScore(MATCH_ID, request);

        then(eventPublisher).should(never()).publishScoreChanged(MATCH_ID, 2, 1);
    }

    @Test
    void 스탯은_sportDetail_전체가_아니라_스탯_경로만_수정한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        FootballStatsUpdateRequest request = createStatsRequest();
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(footballDocument(null)));

        service.updateFootballStats(MATCH_ID, request);

        ArgumentCaptor<FootballStats> homeCaptor = ArgumentCaptor.forClass(FootballStats.class);
        ArgumentCaptor<FootballStats> awayCaptor = ArgumentCaptor.forClass(FootballStats.class);
        then(footballMatchDetailRepository).should()
                .updateStats(eq(MATCH_ID), homeCaptor.capture(), awayCaptor.capture());
        assertThat(homeCaptor.getValue().getShots()).isEqualTo(10);
        assertThat(awayCaptor.getValue().getShots()).isNull();
        then(matchDetailRepository).should(never()).upsertMatchDetail(any());
    }

    @Test
    void 양팀_점유율이_모두_미입력이면_합계_검증을_생략한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        FootballStatsUpdateRequest request = createStatsRequest();
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(footballDocument(null)));

        service.updateFootballStats(MATCH_ID, request);

        then(footballMatchDetailRepository).should().updateStats(
                eq(MATCH_ID),
                any(FootballStats.class),
                any(FootballStats.class)
        );
    }

    @Test
    void 한팀_점유율만_입력하면_저장을_거절한다() {
        FootballStatsUpdateRequest request = createStatsRequest();
        ReflectionTestUtils.setField(request.getHomeStats(), "possession", 55);

        assertThatThrownBy(() -> service.updateFootballStats(MATCH_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("점유율의 합계가 100이어야 합니다.");

        then(footballMatchDetailRepository).should(never())
                .updateStats(eq(MATCH_ID), any(FootballStats.class), any(FootballStats.class));
    }

    @Test
    void 양팀_점유율_합계가_100이_아니면_저장을_거절한다() {
        FootballStatsUpdateRequest request = createStatsRequest();
        ReflectionTestUtils.setField(request.getHomeStats(), "possession", 55);
        ReflectionTestUtils.setField(request.getAwayStats(), "possession", 40);

        assertThatThrownBy(() -> service.updateFootballStats(MATCH_ID, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("점유율의 합계가 100이어야 합니다.");

        then(footballMatchDetailRepository).should(never())
                .updateStats(eq(MATCH_ID), any(FootballStats.class), any(FootballStats.class));
    }

    @Test
    void 양팀_점유율_합계가_100이면_저장한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        FootballStatsUpdateRequest request = createStatsRequest();
        ReflectionTestUtils.setField(request.getHomeStats(), "possession", 55);
        ReflectionTestUtils.setField(request.getAwayStats(), "possession", 45);
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(footballDocument(null)));

        service.updateFootballStats(MATCH_ID, request);

        ArgumentCaptor<FootballStats> homeCaptor = ArgumentCaptor.forClass(FootballStats.class);
        ArgumentCaptor<FootballStats> awayCaptor = ArgumentCaptor.forClass(FootballStats.class);
        then(footballMatchDetailRepository).should()
                .updateStats(eq(MATCH_ID), homeCaptor.capture(), awayCaptor.capture());
        assertThat(homeCaptor.getValue().getPossession()).isEqualTo(55);
        assertThat(awayCaptor.getValue().getPossession()).isEqualTo(45);
    }

    @Test
    void Clock이_없으면_일시정지를_거절한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(footballDocument(FootballDetail.empty())));

        assertThatThrownBy(() -> service.pauseClock(MATCH_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.MATCH_CLOCK_NOT_INITIALIZED));
    }

    @Test
    void 일시정지는_현재까지_흐른_시간을_누적하고_Clock_경로만_수정한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        FootballClock clock = FootballClock.builder()
                .clockSyncedAt(Instant.now().minusSeconds(60))
                .phaseElapsedSeconds(30)
                .phase(FootballPhase.FIRST_HALF)
                .running(true)
                .build();
        MatchDetailDocument document = footballDocument(FootballDetail.builder().clock(clock).build());
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));

        service.pauseClock(MATCH_ID);

        ArgumentCaptor<FootballClock> clockCaptor = ArgumentCaptor.forClass(FootballClock.class);
        then(footballMatchDetailRepository).should().updateClock(eq(MATCH_ID), clockCaptor.capture());
        assertThat(clockCaptor.getValue().getRunning()).isFalse();
        assertThat(clockCaptor.getValue().getPhaseElapsedSeconds()).isGreaterThanOrEqualTo(90);
        then(eventProcessorRegistry).should().process(
                eq(document),
                any(MatchDetailDocument.class));
    }

    @Test
    void 시간_보정은_Clock을_저장한_뒤_보정된_값으로_이벤트를_발행한다() {
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().id(MATCH_ID).build()));
        Instant providerUpdatedAt = Instant.parse("2026-08-29T03:00:00Z");

        FootballClock currentClock = FootballClock.builder()
                .clockSyncedAt(Instant.now().minusSeconds(60))
                .phaseElapsedSeconds(30)
                .phase(FootballPhase.SECOND_HALF)
                .running(true)
                .providerUpdatedAt(providerUpdatedAt)
                .build();

        MatchDetailDocument document = footballDocument(FootballDetail.builder()
                .clock(currentClock)
                .build());

        FootballClockCorrectionRequest request = new FootballClockCorrectionRequest();
        ReflectionTestUtils.setField(request, "elapsedMinutes", 12);
        ReflectionTestUtils.setField(request, "elapsedSeconds", 34);

        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));
        given(footballClockDisplayTextResolver.resolve(any(FootballClock.class))).willReturn("후반 13");

        Instant beforeCorrection = Instant.now();
        service.correctClock(MATCH_ID, request);
        Instant afterCorrection = Instant.now();

        ArgumentCaptor<FootballClock> clockCaptor = ArgumentCaptor.forClass(FootballClock.class);

        InOrder inOrder = inOrder(footballMatchDetailRepository, footballClockDisplayTextResolver, eventPublisher);
        inOrder.verify(footballMatchDetailRepository)
                .updateClock(eq(MATCH_ID), clockCaptor.capture());

        FootballClock correctedClock = clockCaptor.getValue();
        assertThat(correctedClock.getPhaseElapsedSeconds()).isEqualTo(12 * 60 + 34);
        assertThat(correctedClock.getClockSyncedAt()).isBetween(beforeCorrection, afterCorrection);
        assertThat(correctedClock.getPhase()).isEqualTo(FootballPhase.SECOND_HALF);
        assertThat(correctedClock.getRunning()).isTrue();
        assertThat(correctedClock.getProviderUpdatedAt()).isEqualTo(providerUpdatedAt);

        inOrder.verify(footballClockDisplayTextResolver).resolve(correctedClock);
        inOrder.verify(eventPublisher).publishFootballClockChanged(MATCH_ID, correctedClock, "후반 13");
    }

    @Test
    void 이미_동작중인_Clock의_재개_요청은_무시한다() {
        Match match = Match.builder()
                .id(MATCH_ID)
                .homeScore(2)
                .awayScore(1)
                .build();

        MatchDetailDocument document = footballDocument(FootballDetail.builder()
                .clock(clock(FootballPhase.FIRST_HALF, true))
                .build());

        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));


        service.resumeClock(MATCH_ID);

        then(footballMatchDetailRepository).shouldHaveNoInteractions();
        then(eventProcessorRegistry).shouldHaveNoInteractions();
    }

    @ParameterizedTest
    @EnumSource(value = FootballPhase.class, names = {
            "HALF_TIME",
            "EXTRA_TIME_WAITING",
            "EXTRA_TIME_ENDED",
            "PENALTY_SHOOTOUT",
            "FULL_TIME"
    })
    void 시간이_흐르지_않는_Phase에서는_Clock을_재개할_수_없다(FootballPhase phase) {
        MatchDetailDocument document = footballDocument(FootballDetail.builder()
                .clock(clock(phase, false))
                .build());

        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(Match.builder().build()));
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));

        assertThatThrownBy(() -> service.resumeClock(MATCH_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.MATCH_CLOCK_NOT_RESUMABLE)
                );

        then(footballMatchDetailRepository).shouldHaveNoInteractions();
        then(eventProcessorRegistry).shouldHaveNoInteractions();
    }

    @Test
    void 진행중인_경기가_아니면_Clock을_재개할_수_없다() {
        MatchDetailDocument document = footballDocument(FootballDetail.builder()
                .clock(clock(FootballPhase.SECOND_HALF, false))
                .build());
        Match match = Match.builder()
                .id(MATCH_ID)
                .statusCode(MatchStatus.ENDED)
                .build();
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));

        assertThatThrownBy(() -> service.resumeClock(MATCH_ID))
                .isInstanceOfSatisfying(BusinessException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.MATCH_CLOCK_NOT_RESUMABLE));

        then(footballMatchDetailRepository).shouldHaveNoInteractions();
        then(eventProcessorRegistry).shouldHaveNoInteractions();
    }

    @Test
    void 진행중인_경기의_시간_Phase는_Clock을_재개하고_이벤트를_발행한다() {
        MatchDetailDocument document = footballDocument(FootballDetail.builder()
                .clock(clock(FootballPhase.SECOND_HALF, false))
                .build());
        Match match = Match.builder()
                .id(MATCH_ID)
                .statusCode(MatchStatus.IN_PLAY)
                .build();
        given(matchDetailRepository.findById(MATCH_ID)).willReturn(Optional.of(document));
        given(matchRepository.findByIdForUpdate(MATCH_ID)).willReturn(Optional.of(match));

        service.resumeClock(MATCH_ID);

        ArgumentCaptor<FootballClock> clockCaptor = ArgumentCaptor.forClass(FootballClock.class);
        then(footballMatchDetailRepository).should()
                .updateClock(eq(MATCH_ID), clockCaptor.capture());
        assertThat(clockCaptor.getValue().getRunning()).isTrue();
        assertThat(clockCaptor.getValue().getPhase()).isEqualTo(FootballPhase.SECOND_HALF);
        assertThat(clockCaptor.getValue().getPhaseElapsedSeconds()).isEqualTo(30);
        then(eventProcessorRegistry).should().process(
                eq(document),
                any(MatchDetailDocument.class));
    }

    private FootballStatsUpdateRequest createStatsRequest() {
        FootballStatsUpdateRequest.TeamStats home = new FootballStatsUpdateRequest.TeamStats();
        FootballStatsUpdateRequest.TeamStats away = new FootballStatsUpdateRequest.TeamStats();
        ReflectionTestUtils.setField(home, "shots", 10);

        FootballStatsUpdateRequest request = new FootballStatsUpdateRequest();
        ReflectionTestUtils.setField(request, "homeStats", home);
        ReflectionTestUtils.setField(request, "awayStats", away);
        return request;
    }

    private MatchDetailDocument footballDocument(FootballDetail footballDetail) {
        return MatchDetailDocument.builder()
                .id(MATCH_ID)
                .type(SportCode.FOOTBALL)
                .sportDetail(footballDetail)
                .build();
    }

    private FootballClock clock(FootballPhase phase, boolean running) {
        return FootballClock.builder()
                .clockSyncedAt(Instant.now().minusSeconds(60))
                .phaseElapsedSeconds(30)
                .phase(phase)
                .running(running)
                .build();
    }
}
