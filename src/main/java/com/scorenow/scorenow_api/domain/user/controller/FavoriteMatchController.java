package com.scorenow.scorenow_api.domain.user.controller;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.domain.user.dto.FavoriteMatchSliceResponse;
import com.scorenow.scorenow_api.domain.user.service.FavoriteMatchService;
import com.scorenow.scorenow_api.global.dto.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/users/me/favorite-matches")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
public class FavoriteMatchController {
	private final FavoriteMatchService favorites;

	@Operation(summary = "관심경기 등록", description = "등록한 경기의 변경 알림을 받습니다. 이미 등록한 경기도 성공합니다.")
	@PutMapping("/{matchId}")
	public ApiResponse<Void> add(@AuthenticationPrincipal Long userId, @PathVariable Long matchId) {
		favorites.add(userId, matchId);
		return ApiResponse.success();
	}

	@Operation(summary = "관심경기 해제", description = "목록에서 제거하고 해당 경기의 알림을 해제합니다.")
	@DeleteMapping("/{matchId}")
	public ApiResponse<Void> remove(@AuthenticationPrincipal Long userId, @PathVariable Long matchId) {
		favorites.remove(userId, matchId);
		return ApiResponse.success();
	}

	@Operation(summary = "내 관심경기 목록", description = "최근 등록순. 날짜(yyyyMMdd)와 종목은 선택 사항입니다. 최대 100건입니다.")
	@GetMapping
	public ApiResponse<FavoriteMatchSliceResponse> list(@AuthenticationPrincipal Long userId,
		@RequestParam(required = false) @DateTimeFormat(pattern = "yyyyMMdd") LocalDate date,
		@RequestParam(required = false) SportCode sportCode, @RequestParam(required = false) Long cursor,
		@RequestParam(defaultValue = "20") int size) {
		return ApiResponse.success(favorites.list(userId, date, sportCode, cursor, size));
	}

	@Operation(summary = "관심경기 표시 확인", description = "요청한 경기 ID(최대 200개) 중 내가 등록한 ID만 반환합니다.")
	@GetMapping("/ids")
	public ApiResponse<List<Long>> selectedIds(@AuthenticationPrincipal Long userId, @RequestParam List<Long> matchIds) {
		return ApiResponse.success(favorites.selectedIds(userId, matchIds));
	}
}
