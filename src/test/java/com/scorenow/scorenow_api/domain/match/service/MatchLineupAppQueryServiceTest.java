package com.scorenow.scorenow_api.domain.match.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.BDDMockito.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.scorenow.scorenow_api.domain.match.document.MatchLineupDocument;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppLineupResponse;
import com.scorenow.scorenow_api.domain.match.model.LineupPlayer;
import com.scorenow.scorenow_api.domain.match.model.LineupSide;
import com.scorenow.scorenow_api.domain.match.repository.mongo.MatchLineupRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;

@ExtendWith(MockitoExtension.class)
class MatchLineupAppQueryServiceTest {

	@Mock
	private MatchLineupRepository matchLineupRepository;

	@InjectMocks
	private MatchLineupAppQueryService matchLineupAppQueryService;

	@Test
	void 라인업이_존재하면_홈과_원정팀_정보를_반환한다() {
		Long matchId = 643L;

		MatchLineupDocument document = mock(MatchLineupDocument.class);
		LineupSide home = mock(LineupSide.class);
		LineupSide away = mock(LineupSide.class);
		LineupPlayer player = mock(LineupPlayer.class);

		given(matchLineupRepository.findById(matchId))
			.willReturn(Optional.of(document));

		given(document.getHome()).willReturn(home);
		given(document.getAway()).willReturn(away);

		given(home.getTeamId()).willReturn(10L);
		given(home.getFormation()).willReturn("4-3-3");
		given(home.getUniformColor()).willReturn("#FFFFFF");
		given(home.getStartingLineup()).willReturn(List.of(player));
		given(home.getSubstitutes()).willReturn(List.of());

		given(away.getTeamId()).willReturn(20L);
		given(away.getStartingLineup()).willReturn(List.of());
		given(away.getSubstitutes()).willReturn(List.of());

		given(player.getRowId()).willReturn("row-1");
		given(player.getPlayerId()).willReturn(100L);
		given(player.getKName()).willReturn("홍길동");
		given(player.getEName()).willReturn("Hong");
		given(player.getShirtNumber()).willReturn("7");
		given(player.getPosition()).willReturn("FW");

		MatchAppLineupResponse response =
			matchLineupAppQueryService.getLineup(matchId);

		assertThat(response.home().teamId()).isEqualTo(10L);
		assertThat(response.home().formation()).isEqualTo("4-3-3");
		assertThat(response.home().uniformColor()).isEqualTo("#FFFFFF");

		assertThat(response.home().startingLineup()).hasSize(1);
		assertThat(response.home().substitutes()).isEmpty();

		MatchAppLineupResponse.Player result =
			response.home().startingLineup().get(0);

		assertThat(result.rowId()).isEqualTo("row-1");
		assertThat(result.playerId()).isEqualTo(100L);
		assertThat(result.kName()).isEqualTo("홍길동");
		assertThat(result.eName()).isEqualTo("Hong");
		assertThat(result.shirtNumber()).isEqualTo("7");
		assertThat(result.position()).isEqualTo("FW");

		assertThat(response.away().teamId()).isEqualTo(20L);
		assertThat(response.away().startingLineup()).isEmpty();
		assertThat(response.away().substitutes()).isEmpty();

		verify(matchLineupRepository).findById(matchId);
	}

	@Test
	void 라인업이_없으면_예외가_발생한다() {
		Long matchId = 643L;

		given(matchLineupRepository.findById(matchId))
			.willReturn(Optional.empty());

		assertThatThrownBy(() ->
			matchLineupAppQueryService.getLineup(matchId)
		).isInstanceOf(BusinessException.class);

		verify(matchLineupRepository).findById(matchId);
	}

	@Test
	void 경기_ID가_null이면_예외가_발생한다() {
		assertThatThrownBy(() ->
			matchLineupAppQueryService.getLineup(null)
		).isInstanceOf(BusinessException.class);

		verifyNoInteractions(matchLineupRepository);
	}

}
