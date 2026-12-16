package com.scorenow.scorenow_api.domain.user.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.scorenow.scorenow_api.domain.push.enums.PushPlatform;
import com.scorenow.scorenow_api.domain.user.entity.User;
import com.scorenow.scorenow_api.domain.user.entity.UserFcmToken;
import com.scorenow.scorenow_api.domain.user.repository.UserFcmTokenRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class UserFcmTokenService {

	private final UserReferenceService users;
	private final UserFcmTokenRepository tokens;

	public void register(Long userId, String token, PushPlatform platform) {
		User user = users.requireActiveUser(userId);
		tokens.save(new UserFcmToken(token, user, platform));
	}

	public void unregister(Long userId, String token) {
		tokens.unregister(userId, token);
	}
}
