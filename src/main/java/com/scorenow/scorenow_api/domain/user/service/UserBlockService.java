package com.scorenow.scorenow_api.domain.user.service;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.user.dto.UserBlockSliceResponse;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.entity.UserBlock;
import com.scorenow.scorenow_api.domain.user.repository.UserBlockRepository;
import com.scorenow.scorenow_api.domain.user.repository.UserRepository;
import com.scorenow.scorenow_api.global.exception.BusinessException;
import com.scorenow.scorenow_api.global.exception.ErrorCode;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class UserBlockService {

	private final UserBlockRepository blocks;
	private final UserRepository users;

	@Transactional
	public void block(Long userId, Long targetId) {
		if (userId.equals(targetId)) {
			throw new BusinessException(ErrorCode.SELF_BLOCK_NOT_ALLOWED);
		}

		// 상호 차단 때도 두 외래 키의 잠금 순서가 같아야 교착이 발생하지 않는다.
		boolean blockerFirst = userId < targetId;
		User first = lockUser(Math.min(userId, targetId));
		User second = lockUser(Math.max(userId, targetId));
		if (blocks.existsByBlocker_IdAndBlocked_Id(userId, targetId)) {
			return;
		}
		blocks.save(blockerFirst ? new UserBlock(first, second) : new UserBlock(second, first));
	}

	private User lockUser(Long id) {
		return users.findByIdForUpdate(id)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
	}

	@Transactional
	public void unblock(Long userId, Long targetId) {
		blocks.unblock(userId, targetId);
	}

	@Transactional(readOnly = true)
	public UserBlockSliceResponse getBlocks(Long userId, Long cursor, int size) {
		if (size < 1 || size > 100 || (cursor != null && cursor < 1)) {
			throw new BusinessException(ErrorCode.INVALID_PARAMETER);
		}
		return UserBlockSliceResponse.of(blocks.findBlocks(userId, cursor, PageRequest.of(0, size + 1)), size);
	}
}
