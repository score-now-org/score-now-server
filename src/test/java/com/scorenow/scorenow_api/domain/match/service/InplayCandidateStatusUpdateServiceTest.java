package com.scorenow.scorenow_api.domain.match.service;

import com.scorenow.scorenow_api.domain.match.dto.MatchCandidate;
import com.scorenow.scorenow_api.domain.match.entity.Match;
import com.scorenow.scorenow_api.domain.match.realtime.MatchRealtimeEventPublisher;
import com.scorenow.scorenow_api.domain.match.repository.jpa.MatchRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static com.scorenow.scorenow_api.domain.common.enums.DataOrigin.BETS;
import static com.scorenow.scorenow_api.domain.match.entity.MatchStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

@ExtendWith(MockitoExtension.class)
class InplayCandidateStatusUpdateServiceTest {
    @InjectMocks private InplayCandidateStatusUpdateService service;
    @Mock private MatchRepository matches;
    @Mock private MatchRealtimeEventPublisher events;

    @Test
    void 시작_감지는_종료_경기와_수동_경기를_건너뛰고_실제_변경만_알린다() {
        Match starting = candidateMatch(1L);
        Match ended = candidateMatch(2L);
        ended.updateStatus(ENDED);
        Match manual = candidateMatch(3L);
        manual.updateIsManual(true);
        given(matches.findByIdForUpdate(1L)).willReturn(Optional.of(starting));
        given(matches.findByIdForUpdate(2L)).willReturn(Optional.of(ended));
        given(matches.findByIdForUpdate(3L)).willReturn(Optional.of(manual));

        assertThat(service.updateInplayStatuses(List.of(candidate(1L), candidate(2L), candidate(3L)))).isOne();
        assertThat(service.updateToBeFixedStatuses(List.of(candidate(1L), candidate(2L), candidate(3L)))).isZero();
        assertThat(starting.getStatusCode()).isEqualTo(IN_PLAY);
        assertThat(ended.getStatusCode()).isEqualTo(ENDED);
        assertThat(manual.getStatusCode()).isEqualTo(NOT_STARTED);
        verify(events).publishMatchStatusChanged(1L, IN_PLAY, IN_PLAY.getDescription());
        verifyNoMoreInteractions(events);
    }

    private Match candidateMatch(long id) {
        return Match.builder().id(id).statusCode(NOT_STARTED).dataOrigin(BETS).apiMatchId("api-" + id).build();
    }

    private MatchCandidate candidate(long id) {
        return new MatchCandidate(id, 1L, BETS, "api-" + id, "1", LocalDateTime.of(2026, 12, 22, 12, 0));
    }
}
