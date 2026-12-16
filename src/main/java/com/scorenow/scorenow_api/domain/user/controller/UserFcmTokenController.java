package com.scorenow.scorenow_api.domain.user.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.scorenow.scorenow_api.domain.push.enums.PushPlatform;
import com.scorenow.scorenow_api.domain.user.service.UserFcmTokenService;
import com.scorenow.scorenow_api.global.dto.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/users/me/fcm-tokens")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class UserFcmTokenController {

	private final UserFcmTokenService tokens;

	public record RegisterRequest(@NotNull @Pattern(regexp = "[!-~]{1,512}") String token,
		@NotNull PushPlatform platform) {}

	public record UnregisterRequest(@NotNull @Pattern(regexp = "[!-~]{1,512}") String token) {}

	@Operation(summary = "현재 로그인 계정에 기기 FCM 토큰 등록")
	@PutMapping
	public ApiResponse<Void> register(@AuthenticationPrincipal Long userId, @Valid @RequestBody RegisterRequest request) {
		tokens.register(userId, request.token(), request.platform());
		return ApiResponse.success();
	}

	@Operation(summary = "현재 로그인 계정에서 기기 FCM 토큰 해제")
	@DeleteMapping
	public ApiResponse<Void> unregister(@AuthenticationPrincipal Long userId, @Valid @RequestBody UnregisterRequest request) {
		tokens.unregister(userId, request.token());
		return ApiResponse.success();
	}
}
