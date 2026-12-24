package com.scorenow.scorenow_api.global.exception;

import org.springframework.http.HttpStatus;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ErrorCode {

	// Common
	INVALID_PARAMETER(HttpStatus.BAD_REQUEST, "C001", "입력값이 올바르지 않습니다."),
	HELP_EDIT_CONFLICT(HttpStatus.CONFLICT, "H001", "다른 관리자가 변경했습니다. 다시 조회해 주세요."),
	RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "C002", "요청한 리소스를 찾을 수 없습니다."),
	INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "C003", "서버 내부 오류가 발생했습니다."),
	METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "C004", "지원하지 않는 HTTP 메서드입니다"),

	// Match
	MATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "M001", "경기를 찾을 수 없습니다."),
	MATCH_ALREADY_EXIST(HttpStatus.CONFLICT, "M002", "이미 존재하는 경기입니다."),
	MATCH_INVALID_STATUS(HttpStatus.BAD_REQUEST, "M003", "잘못된 경기 상태입니다."),
	MATCH_STADIUM_MAPPING_INVALID_STATE(
		HttpStatus.CONFLICT,
		"M004",
		"임시 경기장이 할당된 경기에서만 매핑을 해제할 수 있습니다."
	),

	// Odds
	ODDS_INVALID_VALUE(HttpStatus.BAD_REQUEST, "O001", "배당률 값이 올바르지 않습니다."),
	ODDS_MANUAL_MARKET_REQUIRED(HttpStatus.BAD_REQUEST, "O002", "최소 한 개 이상의 배당 마켓을 입력해야 합니다."),
	ODDS_HISTORY_NOT_FOUND(HttpStatus.NOT_FOUND, "O003", "배당률 이력을 찾을 수 없습니다."),
	ODDS_INVALID_STATE(HttpStatus.CONFLICT, "O004", "현재 상태에서는 배당률을 변경할 수 없습니다."),
	ODDS_DISPLAY_POLICY_NOT_FOUND(HttpStatus.NOT_FOUND, "O005", "배당률 노출 정책을 찾을 수 없습니다."),

	// Match Detail
	MATCH_DETAIL_NOT_FOUND(HttpStatus.NOT_FOUND, "MD001", "경기 중계 정보를 찾을 수 없습니다."),
	MATCH_CLOCK_NOT_INITIALIZED(HttpStatus.CONFLICT, "MD002", "경기 시간 정보가 아직 생성되지 않았습니다."),
	MATCH_CLOCK_NOT_RESUMABLE(HttpStatus.CONFLICT, "MD003", "현재 경기 구간에서는 타이머를 재개할 수 없습니다."),
	MATCH_COMMENTARY_NOT_FOUND(HttpStatus.NOT_FOUND, "MD004", "삭제할 중계 멘트를 찾을 수 없습니다."),

	// Match Statistics
	MATCH_STATISTICS_NOT_SUPPORTED(HttpStatus.BAD_REQUEST, "MS001", "해당 종목은 경기 통계를 제공하지 않습니다."),

	// Terms
	TERMS_EDIT_CONFLICT(HttpStatus.CONFLICT, "TERMS001", "다른 관리자가 약관을 변경했습니다. 다시 조회해 주세요."),

	// FeaturedMatch
	FEATURED_MATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "FM001", "상단고정/핫매치 설정을 찾을 수 없습니다."),
	FEATURED_MATCH_ALREADY_EXISTS(HttpStatus.CONFLICT, "FM002", "이미 상단고정/핫매치로 등록된 경기입니다."),
	FEATURED_MATCH_INVALID_ORDER(HttpStatus.BAD_REQUEST, "FM003", "상단고정/핫매치 순서 정보가 올바르지 않습니다."),

	// MatchLineup
	MATCH_LINEUP_NOT_FOUND(HttpStatus.NOT_FOUND, "ML001", "라인업을 찾을 수 없습니다."),
	MATCH_LINEUP_PLAYER_NOT_FOUND(HttpStatus.NOT_FOUND, "ML002", "라인업에서 선수를 찾을 수 없습니다."),
	MATCH_LINEUP_PLAYER_ALREADY_EXISTS(HttpStatus.CONFLICT, "ML004", "이미 라인업에 존재하는 선수입니다."),
	MATCH_LINEUP_INVALID_MATCH_SPORT(HttpStatus.BAD_REQUEST, "ML003", "matchId/sportId가 일치하지 않습니다."),

	// Player
	PLAYER_NOT_FOUND(HttpStatus.NOT_FOUND, "PL001", "선수를 찾을 수 없습니다."),
	PLAYER_TEAM_DETAIL_NOT_FOUND(HttpStatus.NOT_FOUND, "PL002", "선수 팀 정보를 찾을 수 없습니다."),
	PLAYER_SPORT_MISMATCH(HttpStatus.BAD_REQUEST, "PL003", "선수와 팀의 종목이 일치하지 않습니다."),
	PLAYER_PROVIDER_REQUIRED(HttpStatus.BAD_REQUEST, "PL004", "Provider를 선택해 주세요."),
	PLAYER_MANUAL_API_ID_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "PL005", "수동 등록 시에는 API Player ID를 입력할 수 없습니다."),
	PLAYER_API_ID_REQUIRED(HttpStatus.BAD_REQUEST, "PL006", "API Player ID를 입력해 주세요."),
	PLAYER_API_ID_ALREADY_EXISTS(HttpStatus.CONFLICT, "PL007", "이미 등록된 API Player ID입니다. 기존 선수 정보를 확인해 주세요."),

	// League
	LEAGUE_NOT_FOUND(HttpStatus.NOT_FOUND, "L001", "리그를 찾을 수 없습니다."),
	LEAGUE_ALREADY_EXISTS(HttpStatus.CONFLICT, "L002", "이미 존재하는 리그입니다."),

	// Team
	TEAM_NOT_FOUND(HttpStatus.NOT_FOUND, "T001", "팀을 찾을 수 없습니다."),
	TEAM_DELETE_NOT_ALLOWED(HttpStatus.CONFLICT, "T002", "수동 등록된 팀만 삭제할 수 있습니다."),

	// Sport
	SPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "S001", "스포츠를 찾을 수 없습니다."),

	// Stadium
	STADIUM_NOT_FOUND(HttpStatus.NOT_FOUND, "STA001", "경기장을 찾을 수 없습니다."),
	STADIUM_DELETE_NOT_ALLOWED(HttpStatus.CONFLICT, "STA002", "수동 등록된 경기장만 삭제할 수 있습니다."),

	// User
	USER_NOT_FOUND(HttpStatus.NOT_FOUND, "U001", "사용자를 찾을 수 없습니다."),
	NICKNAME_DUPLICATED(HttpStatus.CONFLICT, "U002", "이미 사용중인 닉네임입니다."),
	REJOIN_RESTRICTED(HttpStatus.CONFLICT, "U003", "재가입이 제한된 계정입니다."),
	NICKNAME_RESTRICTED(HttpStatus.CONFLICT, "U004", "60일 이내 닉네임 재설정 불가합니다."),
	USER_INACTIVE(HttpStatus.FORBIDDEN, "U005", "이용할 수 없는 계정입니다."),
	SELF_BLOCK_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "U006", "자기 자신을 차단할 수 없습니다."),

	// Token
	TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "A001", "만료된 토큰입니다."),
	TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "A002", "유효하지 않은 토큰입니다."),
	TOKEN_TYPE_MISMATCH(HttpStatus.UNAUTHORIZED, "A003", "RefreshToken이 아닙니다."),
	ACCESS_TOKEN_REQUIRED(HttpStatus.UNAUTHORIZED, "A004", "AccessToken이 필요합니다."),
	SOCIAL_TOKEN_INVALID(HttpStatus.UNAUTHORIZED, "A005", "소셜 인증 토큰이 올바르지 않습니다."),
	SOCIAL_LOGIN_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "A006", "소셜 로그인 설정이 필요합니다."),
	SOCIAL_AUTH_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "A007", "소셜 인증 서비스에 연결할 수 없습니다."),
	ADMIN_LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "A008", "관리자 로그인 정보가 올바르지 않습니다."),
	ADMIN_LOGIN_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "A009", "관리자 로그인 설정이 필요합니다."),
	AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "A010", "로그인이 필요합니다."),
	ACCESS_DENIED(HttpStatus.FORBIDDEN, "A011", "접근 권한이 없습니다."),

	// Chat
	CHAT_SEND_AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "CH001", "채팅 전송에는 로그인이 필요합니다."),
	CHAT_MESSAGE_INVALID(HttpStatus.BAD_REQUEST, "CH002", "채팅 메시지가 올바르지 않습니다."),
	CHAT_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "CH003", "채팅방을 찾을 수 없습니다."),
	CHAT_MESSAGE_LENGTH_EXCEEDED(HttpStatus.BAD_REQUEST, "CH004", "채팅 메시지는 1000자를 초과할 수 없습니다."),

	// Push
	PUSH_INVALID_LANDING(HttpStatus.BAD_REQUEST, "P001", "푸시 랜딩 정보가 올바르지 않습니다."),
	PUSH_SEND_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "P002", "푸시 발송에 실패했습니다."),

	// Community
	COMMUNITY_AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "CO001", "커뮤니티 기능은 로그인이 필요합니다."),
	COMMUNITY_POST_NOT_FOUND(HttpStatus.NOT_FOUND, "CO002", "게시글을 찾을 수 없습니다."),
	COMMUNITY_COMMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "CO003", "댓글을 찾을 수 없습니다."),
	COMMUNITY_FORBIDDEN(HttpStatus.FORBIDDEN, "CO004", "권한이 없습니다."),
	COMMUNITY_INVALID_CATEGORY(HttpStatus.BAD_REQUEST, "CO005", "올바르지 않은 커뮤니티 카테고리입니다."),
	COMMUNITY_POST_INVALID(HttpStatus.BAD_REQUEST, "CO006", "게시글 내용이 올바르지 않습니다."),
	COMMUNITY_COMMENT_INVALID(HttpStatus.BAD_REQUEST, "CO007", "댓글 내용이 올바르지 않습니다."),
	COMMUNITY_IMAGE_INVALID(HttpStatus.BAD_REQUEST, "CO008", "이미지가 올바르지 않습니다."),
	COMMUNITY_IMAGE_COUNT_EXCEEDED(HttpStatus.BAD_REQUEST, "CO009", "이미지는 최대 10개까지 첨부할 수 있습니다."),
	COMMUNITY_REPORT_DUPLICATED(HttpStatus.CONFLICT, "CO010", "이미 신고한 대상입니다."),

	// File Storage
	FILE_UPLOAD_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "F001", "파일 업로드에 실패했습니다."),
	FILE_DELETE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "F002", "파일 삭제에 실패했습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final String message;
}
