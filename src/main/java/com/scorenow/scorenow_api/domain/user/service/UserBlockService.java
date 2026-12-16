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

		// 같은 회원의 동시 요청도 중복 차단 없이 성공하도록 조회와 생성을 직렬화한다.
		User blocker = users.findByIdForUpdate(userId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		if (blocks.existsByBlocker_IdAndBlocked_Id(userId, targetId)) {
			return;
		}
		User target = users.findById(targetId)
			.orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
		blocks.save(new UserBlock(blocker, target));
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
