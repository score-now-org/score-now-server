package com.scorenow.scorenow_api.domain.match.dto.response;

import java.util.List;

import com.scorenow.scorenow_api.domain.match.document.MatchLineupDocument;
import com.scorenow.scorenow_api.domain.match.model.LineupPlayer;
import com.scorenow.scorenow_api.domain.match.model.LineupSide;

public record MatchAppLineupResponse(
	TeamLineup home,
	TeamLineup away
) {
	public record TeamLineup(
		Long teamId,
		String formation,
		String uniformColor,
		List<Player> startingLineup,
		List<Player> substitutes
	) {
	}

	public record Player(
		String rowId,
		Long playerId,
		String kName,
		String eName,
		String shirtNumber,
		String position
	) {
	}

	public static MatchAppLineupResponse from(MatchLineupDocument document) {
		return new MatchAppLineupResponse(
			toTeamLineup(document.getHome()),
			toTeamLineup(document.getAway())
		);
	}

	private static TeamLineup toTeamLineup(LineupSide side) {
		if (side == null) {
			return null;
		}

		return new TeamLineup(
			side.getTeamId(),
			side.getFormation(),
			side.getUniformColor(),
			toPlayers(side.getStartingLineup()),
			toPlayers(side.getSubstitutes())
		);
	}

	private static List<Player> toPlayers(List<LineupPlayer> players) {
		if (players == null) {
			return List.of();
		}

		return players.stream()
			.map(player -> new Player(
				player.getRowId(),
				player.getPlayerId(),
				player.getKName(),
				player.getEName(),
				player.getShirtNumber(),
				player.getPosition()
			))
			.toList();
	}

}
