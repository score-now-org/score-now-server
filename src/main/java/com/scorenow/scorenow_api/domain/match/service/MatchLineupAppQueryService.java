package com.scorenow.scorenow_api.domain.match.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.match.document.MatchLineupDocument;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppLineupResponse;
import com.scorenow.scorenow_api.domain.match.repository.mongo.MatchLineupRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MatchLineupAppQueryService {

	private final MatchLineupRepository matchLineupRepository;

	public MatchAppLineupResponse getLineup(Long matchId) {
		if (matchId == null) {
			throw new BusinessException(
				ErrorCode.INVALID_PARAMETER,
				"matchId가 비어있습니다."
			);
		}

		MatchLineupDocument document = matchLineupRepository.findById(matchId)
			.orElseThrow(() -> new BusinessException(
				ErrorCode.MATCH_LINEUP_NOT_FOUND,
				"라인업이 존재하지 않습니다.",
				matchId
			));

		return MatchAppLineupResponse.from(document);
	}
}
