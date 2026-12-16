package com.scorenow.scorenow_api.domain.user.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.scorenow.scorenow_api.domain.user.dto.UserBlockSliceResponse;
import com.scorenow.scorenow_api.domain.user.service.UserBlockService;
import com.scorenow.scorenow_api.global.dto.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
@SecurityRequirement(name = "bearerAuth")
public class UserBlockController {

	private final UserBlockService blockService;

	@Operation(summary = "사용자 차단")
	@PostMapping("/{userId}/block")
	public ApiResponse<Void> block(@AuthenticationPrincipal Long viewerId, @PathVariable Long userId) {
		blockService.block(viewerId, userId);
		return ApiResponse.success();
	}

	@Operation(summary = "사용자 차단 해제")
	@DeleteMapping("/{userId}/block")
	public ApiResponse<Void> unblock(@AuthenticationPrincipal Long viewerId, @PathVariable Long userId) {
		blockService.unblock(viewerId, userId);
		return ApiResponse.success();
	}

	@Operation(summary = "내 차단 목록 조회", description = "최근 차단 순으로 조회합니다. 다음 요청에 nextCursor를 사용합니다.")
	@GetMapping("/me/blocks")
	public ApiResponse<UserBlockSliceResponse> getBlocks(@AuthenticationPrincipal Long viewerId,
		@RequestParam(required = false) Long cursor, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.success(blockService.getBlocks(viewerId, cursor, size));
	}
}
