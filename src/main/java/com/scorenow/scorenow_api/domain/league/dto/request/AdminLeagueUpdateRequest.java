package com.scorenow.scorenow_api.domain.league.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.scorenow.scorenow_api.domain.common.enums.TeamDisplayOrder;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Schema(description = "관리자 리그 수정 요청")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AdminLeagueUpdateRequest {

	@Schema(description = "종목 ID. null이면 변경하지 않습니다.", example = "1")
	private Long sportId;

	@Schema(description = "영문 리그명. null이면 변경하지 않습니다.", example = "Premier League")
	@JsonProperty("eName")
	private String eName;

	@Schema(description = "한글 리그명. null이면 변경하지 않습니다.", example = "프리미어리그")
	@JsonProperty("kName")
	private String kName;

	@Schema(description = "숏 리그명. null이면 변경하지 않습니다.", example = "EPL")
	@JsonProperty("sName")
	private String sName;

	@Schema(description = "팀 표시 순서. null이면 변경하지 않습니다.", example = "HOME_AWAY", allowableValues = {"HOME_AWAY", "AWAY_HOME"})
	private TeamDisplayOrder teamDisplayOrder;

	@PositiveOrZero(message = "리그 표시 우선순위는 0 이상이어야 합니다.")
	@Schema(description = "리그 표시 우선순위. 숫자가 작을수록 먼저 표시합니다. 소수부를 버린 뒤 0 이상인 값을 저장하며, 생략하면 기존 값을 유지합니다.",
		example = "10", minimum = "0")
	private Integer leagueDisplayPriority;

	@Schema(description = "기존 리그 엠블럼 제거 여부. 새 이미지와 동시에 요청할 수 없습니다.", example = "false")
	private Boolean removeEmblem;
}
