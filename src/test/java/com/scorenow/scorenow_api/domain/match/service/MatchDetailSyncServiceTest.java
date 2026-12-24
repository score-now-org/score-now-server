package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.common.enums.DataOrigin;
import com.scorenow.scorenow_api.domain.match.entity.MatchStatus;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import com.scorenow.scorenow_api.domain.match.service.sportdetail.synchronizer.InplayMatchDetailSynchronizerRegistry;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.sport.service.SportCodeResolver;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import com.scorenow.scorenow_api.domain.match.dto.MatchSyncLeagueTarget;
import com.scorenow.scorenow_api.domain.match.repository.MatchDetailRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class MatchDetailSyncServiceTest {

    @InjectMocks
    private MatchDetailSyncService matchDetailSyncService;

    @Mock
    private MatchRepository matchRepository;

    @Mock
    private SportCodeResolver sportCodeResolver;

    @Mock
    private InplayMatchDetailSynchronizerRegistry synchronizerRegistry;

    @Mock
    private MatchSyncLeagueTargetReader targets;
    @Mock
    private MatchDetailRepository details;

    @Test
    void UTC_전날_경계부터_종료_전체와_15분이_지난_미시작_경기를_재조회한다() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-22T00:10:00Z"), ZoneOffset.UTC);
        LocalDateTime cutoff = LocalDateTime.of(2026, 12, 21, 9, 0);
        LocalDateTime now = LocalDateTime.of(2026, 12, 22, 9, 10);
        var statuses = Set.of(MatchStatus.NOT_STARTED, MatchStatus.TO_BE_FIXED, MatchStatus.INTERRUPTED,
                MatchStatus.POSTPONED, MatchStatus.ENDED);
        Match ended = reviewMatch(1L, MatchStatus.ENDED, cutoff);
        Match withinGrace = reviewMatch(2L, MatchStatus.NOT_STARTED, now.minusMinutes(14));
        Match pastGrace = reviewMatch(3L, MatchStatus.NOT_STARTED, now.minusMinutes(15));
        Match postponed = reviewMatch(4L, MatchStatus.POSTPONED, now.minusMinutes(2));
        Match interrupted = reviewMatch(5L, MatchStatus.INTERRUPTED, now.minusMinutes(2));
        Match toBeFixed = reviewMatch(6L, MatchStatus.TO_BE_FIXED, now.minusMinutes(2));
        Match expired = reviewMatch(7L, MatchStatus.INTERRUPTED, cutoff.minusSeconds(1));
        Match longInplay = reviewMatch(8L, MatchStatus.IN_PLAY, cutoff.minusDays(5));
        given(targets.findEnabledLeagueTargets(DataOrigin.BETS))
                .willReturn(List.of(new MatchSyncLeagueTarget(DataOrigin.BETS, "1", "league",
                        10L, SportCode.FOOTBALL, 42L, "테스트 리그")));
        given(matchRepository.findViewReviewTargets(DataOrigin.BETS, List.of(42L), statuses, cutoff, now))
                .willReturn(List.of(ended, withinGrace, pastGrace, postponed, interrupted, toBeFixed));
        given(matchRepository.findViewReviewTargets(DataOrigin.BETS, List.of(42L), statuses, cutoff.minusDays(1), cutoff))
                .willReturn(List.of(expired, ended));
        given(sportCodeResolver.resolveByInternalSportId(10L)).willReturn(SportCode.FOOTBALL);
        given(matchRepository.findByStatusCodeAndIsManualFalse(MatchStatus.IN_PLAY)).willReturn(List.of(longInplay));

        matchDetailSyncService.syncRecentMatchResults(clock);
        matchDetailSyncService.syncInplayMatchDetails();

        verify(synchronizerRegistry).sync(SportCode.FOOTBALL, List.of(ended, pastGrace, postponed, interrupted, toBeFixed));
        verify(synchronizerRegistry).sync(SportCode.FOOTBALL, List.of(longInplay));
    }

    private Match reviewMatch(long id, MatchStatus status, LocalDateTime startAt) {
        return Match.builder().id(id).sportId(10L).leagueId(42L).dataOrigin(DataOrigin.BETS)
                .apiMatchId("api-" + id).startAt(startAt).statusCode(status).homeScore(2).awayScore(1).build();
    }

    @Test
    @DisplayName("진행 중인 경기가 없으면 종목 분류와 동기화를 수행하지 않는다.")
    void syncInplayMatchDetails_WhenNoInplayMatches_ThenReturnEarly() {
        given(matchRepository.findByStatusCodeAndIsManualFalse(MatchStatus.IN_PLAY))
                .willReturn(List.of());

        matchDetailSyncService.syncInplayMatchDetails();

        verifyNoInteractions(sportCodeResolver, synchronizerRegistry);
    }

    @Test
    @DisplayName("진행 중인 경기를 종목별로 분리하여 각 Synchronizer에 위임한다.")
    void syncInplayMatchDetails_WhenMultipleSportsExist_ThenDelegateBySportCode() {
        Match footballMatch = createMatch(1L, 10L, "football-1");
        Match baseballMatch = createMatch(2L, 20L, "baseball-1");

        given(matchRepository.findByStatusCodeAndIsManualFalse(MatchStatus.IN_PLAY))
                .willReturn(List.of(footballMatch, baseballMatch));
        given(sportCodeResolver.resolveByInternalSportId(10L)).willReturn(SportCode.FOOTBALL);
        given(sportCodeResolver.resolveByInternalSportId(20L)).willReturn(SportCode.BASEBALL);

        matchDetailSyncService.syncInplayMatchDetails();

        verify(synchronizerRegistry).sync(SportCode.FOOTBALL, List.of(footballMatch));
        verify(synchronizerRegistry).sync(SportCode.BASEBALL, List.of(baseballMatch));
    }

    @Test
    @DisplayName("서로 다른 내부 종목 ID가 같은 SportCode로 매핑되면 하나의 그룹으로 합친다.")
    void syncInplayMatchDetails_WhenSportIdsResolveToSameCode_ThenMergeIntoOneGroup() {
        Match firstMatch = createMatch(1L, 10L, "football-1");
        Match secondMatch = createMatch(2L, 11L, "football-2");

        given(matchRepository.findByStatusCodeAndIsManualFalse(MatchStatus.IN_PLAY))
                .willReturn(List.of(firstMatch, secondMatch));
        given(sportCodeResolver.resolveByInternalSportId(10L)).willReturn(SportCode.FOOTBALL);
        given(sportCodeResolver.resolveByInternalSportId(11L)).willReturn(SportCode.FOOTBALL);

        matchDetailSyncService.syncInplayMatchDetails();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Match>> matchesCaptor = ArgumentCaptor.forClass(List.class);
        verify(synchronizerRegistry).sync(eq(SportCode.FOOTBALL), matchesCaptor.capture());
        verify(synchronizerRegistry, never()).sync(eq(SportCode.BASEBALL), anyList());

        assertThat(matchesCaptor.getValue()).containsExactlyInAnyOrder(firstMatch, secondMatch);
    }

    private Match createMatch(Long id, Long sportId, String apiMatchId) {
        return Match.builder().dataOrigin(DataOrigin.BETS)
                .id(id)
                .sportId(sportId)
                .apiMatchId(apiMatchId)
                .statusCode(MatchStatus.IN_PLAY)
                .build();
    }
}
