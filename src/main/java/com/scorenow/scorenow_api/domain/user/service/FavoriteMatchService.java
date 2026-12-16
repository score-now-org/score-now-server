package com.scorenow.scorenow_api.domain.user.service;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.match.model.MatchAppStatusGroup;
import com.scorenow.scorenow_api.domain.match.service.MatchAppQueryService;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.user.dto.FavoriteMatchSliceResponse;
import com.scorenow.scorenow_api.domain.user.entity.FavoriteMatch;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.enums.UserStatus;
import com.scorenow.scorenow_api.domain.user.repository.FavoriteMatchRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FavoriteMatchService {
	private final UserRepository users;
	private final FavoriteMatchRepository favorites;
	private final MatchAppQueryService matchQueries;

	@Transactional
	public void add(Long userId, Long matchId) {
		User user = lockUser(userId);
		var match = favorites.findVisibleMatch(matchId, MatchAppStatusGroup.allStatuses())
			.orElseThrow(() -> new BusinessException(ErrorCode.MATCH_NOT_FOUND));
		if (!favorites.existsByUser_IdAndMatch_Id(userId, matchId)) {
			favorites.save(new FavoriteMatch(user, match));
		}
	}

	@Transactional
	public void remove(Long userId, Long matchId) {
		lockUser(userId);
		// 등록 후 비공개로 바뀐 경기도 해제할 수 있다.
		favorites.remove(userId, matchId);
	}

	private User lockUser(Long userId) {
		return users.findByIdForUpdate(userId).filter(user -> user.getStatus() == UserStatus.ACTIVE)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_INACTIVE));
	}

	public FavoriteMatchSliceResponse list(Long userId, LocalDate date, SportCode sportCode, Long cursor, int size) {
		if (size < 1 || size > 100 || (cursor != null && cursor < 1) || LocalDate.MAX.equals(date)) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}
		var start = date == null ? null : date.atStartOfDay();
		var rows = favorites.findFavorites(userId, cursor, start, start == null ? null : start.plusDays(1),
			sportCode, MatchAppStatusGroup.allStatuses(), PageRequest.of(0, size + 1));
		boolean hasNext = rows.size() > size;
		var matches = rows.stream().limit(size).map(FavoriteMatch::getMatch).toList();
		return new FavoriteMatchSliceResponse(matchQueries.getSelectedMatchItems(matches),
			hasNext ? rows.get(size - 1).getId() : null, hasNext);
	}

	public List<Long> selectedIds(Long userId, List<Long> matchIds) {
		if (matchIds.isEmpty() || matchIds.size() > 200 || matchIds.stream().anyMatch(id -> id == null || id < 1)) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}
		return favorites.findSelectedIds(userId, matchIds, MatchAppStatusGroup.allStatuses());
	}
}
