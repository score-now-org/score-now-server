package com.scorenow.scorenow_api.domain.user.dto;

import java.time.LocalDateTime;
import java.util.List;

import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.entity.UserBlock;

public record UserBlockSliceResponse(List<BlockedUser> blocks, Long nextCursor, boolean hasNext) {

	public record BlockedUser(Long userId, String nickname, String profileImageUrl, LocalDateTime blockedAt) {}

	public static UserBlockSliceResponse of(List<UserBlock> rows, int size) {
		boolean hasNext = rows.size() > size;
		List<BlockedUser> blocks = rows.stream().limit(size).map(row -> {
			User user = row.getBlocked();
			return new BlockedUser(user.getId(), user.getNickname(), user.getProfileImageUrl(), row.getCreatedAt());
		}).toList();
		Long nextCursor = hasNext ? rows.get(size - 1).getId() : null;
		return new UserBlockSliceResponse(blocks, nextCursor, hasNext);
	}
}
