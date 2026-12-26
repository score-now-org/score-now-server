package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.league.repository.LeagueRepository;
import com.scorenow.scorenow_api.domain.league.entity.League;
import com.scorenow.scorenow_api.domain.common.enums.TeamDisplayOrder;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchCreateRequest;
import com.scorenow.scorenow_api.domain.match.dto.request.MatchUpdateRequest;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.mapper.MatchMapper;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.statusdisplay.MatchStatusDisplayResolver;
import com.scorenow.scorenow_api.domain.odds.service.MatchOddsDisplayPolicyInitializationService;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.repository.SportRepository;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import com.scorenow.scorenow_api.domain.team.repository.TeamRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class AdminMatchServiceTest {

    @InjectMocks
    private AdminMatchService adminMatchService;

    @Mock
    private MatchRepository matchRepository;
    @Mock
    private MatchDetailRepository matchDetailRepository;
    @Mock
    private MatchDetailInitializationService matchDetailInitializationService;
    @Mock
    private MatchOddsDisplayPolicyInitializationService matchOddsDisplayPolicyInitializationService;
    @Mock
    private LeagueRepository leagueRepository;
    @Mock
    private TeamRepository teamRepository;
    @Mock
    private SportRepository sportRepository;
    @Mock
    private MatchScheduledStartAtUpdater matchScheduledStartAtUpdater;
    @Mock
    private MatchMapper matchMapper;
    @Mock
    private MatchTeamDisplayOrderPolicy matchTeamDisplayOrderPolicy;
    @Mock
    private MatchRealtimeEventPublisher eventPublisher;
    @Mock
    private MatchStatusDisplayResolver matchStatusDisplayResolver;
    @Mock
    private SportCodeResolver sportCodeResolver;

    @Test
    void 경기_등록용_팀을_이름으로_검색한다() {
        given(teamRepository.searchMatchTeamCandidates(
                1L,
                null,
                "김해 FC 2008",
                PageRequest.of(0, 10)
        )).willReturn(List.of());

        adminMatchService.getTeamCandidates(" 김해 FC 2008 ", null, 1L);

        then(teamRepository).should().searchMatchTeamCandidates(
                1L,
                null,
                "김해 FC 2008",
                PageRequest.of(0, 10)
        );
    }

    @Test
    void 경기_등록용_팀을_ID로_검색한다() {
        given(teamRepository.searchMatchTeamCandidates(
                1L,
                2008L,
                null,
                PageRequest.of(0, 10)
        )).willReturn(List.of());

        adminMatchService.getTeamCandidates(null, 2008L, 1L);

        then(teamRepository).should().searchMatchTeamCandidates(
                1L,
                2008L,
                null,
                PageRequest.of(0, 10)
        );
    }

    @Test
    void 경기_시작_시각_수정을_공통_업데이터에_위임한다() {
        Long matchId = 1L;
        Match match = Match.builder()
                .id(matchId)
                .startAt(LocalDateTime.of(2026, 7, 23, 19, 0))
                .isManual(true)
                .build();

        MatchUpdateRequest request = new MatchUpdateRequest();
        request.setStartAt(LocalDateTime.of(2026, 7, 24, 19, 0));

        given(matchRepository.findByIdForUpdate(matchId)).willReturn(Optional.of(match));

        adminMatchService.updateMatch(matchId, request);

        then(matchScheduledStartAtUpdater).should()
                .update(match, LocalDateTime.of(2026, 7, 24, 19, 0));
    }

    @Test
    void 자동_경기에서_수동_전환과_시작_시각_변경을_한번에_처리할_수_없다() {
        Long matchId = 1L;
        Match match = Match.builder()
                .id(matchId)
                .startAt(LocalDateTime.of(2026, 7, 23, 19, 0))
                .isManual(false)
                .build();

        MatchUpdateRequest request = new MatchUpdateRequest();
        request.setStartAt(LocalDateTime.of(2026, 7, 24, 19, 0));
        request.setIsManual(true);

        given(matchRepository.findByIdForUpdate(matchId)).willReturn(Optional.of(match));

        assertThatThrownBy(() -> adminMatchService.updateMatch(matchId, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("데이터 관리를 수동으로 먼저 저장한 후 경기 날짜와 시간을 변경할 수 있습니다.");

        then(matchScheduledStartAtUpdater).should(never())
                .update(match, request.getStartAt());
    }

    @Test
    void 직접_등록한_경기는_자동_관리로_전환할_수_없다() {
        Match match = Match.builder().id(1L).dataOrigin(DataOrigin.MANUAL)
                .isManual(true).homeScore(2).awayScore(1).statusCode(MatchStatus.IN_PLAY).build();
        given(matchRepository.findByIdForUpdate(1L)).willReturn(Optional.of(match));
        MatchUpdateRequest request = new MatchUpdateRequest();
        request.setIsManual(false);

        assertThatThrownBy(() -> adminMatchService.updateMatch(1L, request))
                .isInstanceOf(BusinessException.class)
                .hasMessage("수동 등록 경기는 자동 관리 경기로 전환할 수 없습니다.");
        assertThat(match.isManual()).isTrue();
        assertThat(match.getHomeScore()).isEqualTo(2);
        assertThat(match.getStatusCode()).isEqualTo(MatchStatus.IN_PLAY);
        then(matchDetailRepository).shouldHaveNoInteractions();
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    void BETS_경기의_관리_방식만_전환하면_점수와_중계_기록을_보존한다() {
        Match match = Match.builder().id(1L).dataOrigin(DataOrigin.BETS)
                .homeScore(1).awayScore(1).statusCode(MatchStatus.IN_PLAY).build();
        given(matchRepository.findByIdForUpdate(1L)).willReturn(Optional.of(match));
        MatchUpdateRequest request = new MatchUpdateRequest();
        request.setIsManual(true);

        adminMatchService.updateMatch(1L, request);

        assertThat(match.isManual()).isTrue();
        assertThat(match.getStatusCode()).isEqualTo(MatchStatus.IN_PLAY);
        assertThat(match.getHomeScore()).isEqualTo(1);
        assertThat(match.getAwayScore()).isEqualTo(1);
        then(matchDetailRepository).shouldHaveNoInteractions();
        then(eventPublisher).shouldHaveNoInteractions();
    }

    @Test
    void 경기_시작_시각이_없으면_공통_업데이터를_호출하지_않는다() {
        Long matchId = 1L;
        Match match = Match.builder()
                .id(matchId)
                .startAt(LocalDateTime.of(2026, 7, 23, 19, 0))
                .build();

        MatchUpdateRequest request = new MatchUpdateRequest();
        given(matchRepository.findByIdForUpdate(matchId)).willReturn(Optional.of(match));

        adminMatchService.updateMatch(matchId, request);

        then(matchScheduledStartAtUpdater).should(never()).update(match, null);
    }

    @Test
    void 수동_경기_등록시_홈팀ID_와_어웨이팀ID가_동일한_경우_예외가_발생한다() {
        MatchCreateRequest request = new MatchCreateRequest();
        request.setHomeId(1L);
        request.setAwayId(1L);

        assertThatThrownBy(() -> adminMatchService.createMatch(request))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void 수동_경기_생성시_경기_상세와_배당률_노출_정책을_초기화한다() {
        MatchCreateRequest request = createCreateRequest();
        League league = League.builder()
                .id(request.getLeagueId())
                .sportId(request.getSportId())
                .teamDisplayOrder(TeamDisplayOrder.HOME_AWAY)
                .build();
        Match match = Match.builder()
                .id(100L)
                .sportId(request.getSportId())
                .leagueId(request.getLeagueId())
                .homeId(request.getHomeId())
                .awayId(request.getAwayId())
                .startAt(request.getStartAt())
                .build();

        givenValidCreateRequest(request);
        given(matchMapper.toEntity(request)).willReturn(match);
        given(leagueRepository.findById(request.getLeagueId())).willReturn(Optional.of(league));
        given(matchTeamDisplayOrderPolicy.decide(league)).willReturn(TeamDisplayOrder.HOME_AWAY);
        given(matchRepository.save(match)).willReturn(match);
        given(sportCodeResolver.resolveByInternalSportId(match.getSportId())).willReturn(SportCode.FOOTBALL);

        adminMatchService.createMatch(request);

        then(matchDetailInitializationService).should()
                .createIfAbsent(match.getId(), SportCode.FOOTBALL);
        then(matchOddsDisplayPolicyInitializationService).should()
                .initialize(match.getId());
    }

    private MatchCreateRequest createCreateRequest() {
        MatchCreateRequest request = new MatchCreateRequest();
        request.setSportId(1L);
        request.setLeagueId(2L);
        request.setHomeId(10L);
        request.setAwayId(20L);
        request.setStartAt(LocalDateTime.of(2026, 1, 1, 19, 0));
        return request;
    }

    private void givenValidCreateRequest(MatchCreateRequest request) {
        given(leagueRepository.existsById(request.getLeagueId())).willReturn(true);
        given(teamRepository.existsByIdAndIsActiveTrue(request.getHomeId())).willReturn(true);
        given(teamRepository.existsByIdAndIsActiveTrue(request.getAwayId())).willReturn(true);
        given(sportRepository.existsById(request.getSportId())).willReturn(true);
    }
}
