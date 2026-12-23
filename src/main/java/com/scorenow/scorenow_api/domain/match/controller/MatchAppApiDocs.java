package com.scorenow.scorenow_api.domain.match.controller;

import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppDetailResponse;
import com.scorenow.scorenow_api.domain.match.dto.response.MatchAppResponse;
import com.scorenow.scorenow_api.domain.odds.dto.response.MatchOddsHistorySliceResponse;
import com.scorenow.scorenow_api.domain.odds.enums.OddsCategory;
import com.scorenow.scorenow_api.domain.odds.enums.OddsMarketType;
import com.scorenow.scorenow_api.domain.sport.model.SportCode;
import com.scorenow.scorenow_api.global.dto.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.time.LocalDate;

@Tag(name = "Match App API", description = "앱 경기 조회 API")
public interface MatchAppApiDocs {

    @Operation(
            summary = "앱 경기 목록 및 주요 경기 조회",
            description = """
                    날짜·종목·리그 조건을 적용한 경기만 반환합니다.
                    화면은 featuredMatches.hotMatches, featuredMatches.pinnedMatches, 일반 경기 순으로 표시합니다.
                    핫매치와 상단고정은 각 배열의 순서를 따릅니다.
                    일반 경기는 orderedRegularMatchIds 순서대로 leagueMatches에서 경기와 리그 정보를 찾아 표시합니다.
                    일반 경기 ID는 진행 중·예정·종료 상태 그룹, 시작 시간, 리그 표시 우선순위(leagueDisplayPriority), 경기 ID 순으로 정렬합니다.
                    리그 표시 우선순위는 숫자가 작을수록 먼저 표시하며, 일반 경기가 없으면 빈 배열을 반환합니다.
                    POSTPONED, CANCELLED, ABANDONED 상태의 경기는 homeScore와 awayScore를 null로 반환합니다.
                    축구 경기는 총점과 승부차기 점수(shootOutScore)를 따로 제공합니다.
                    finishType은 확정된 종료 방식이며 REGULATION, EXTRA_TIME, PENALTY_SHOOTOUT 중 하나입니다.
                    총점 2-1만 확인한 축구 경기는 홈승으로 표시하고 finishType은 null입니다.
                    야구는 이닝별 점수를 합산합니다. 이닝 기록이 전혀 없는 새 종료 경기의 총점은 null입니다.
                    승부차기 종료의 표시 문구는 무승부이며 statusDisplay.detail로 실제 승리팀을 확인합니다.
                    각 경기에는 매핑된 경기장이 있으면 경기장명과 도시명을 반환하고, 없으면 stadium을 null로 반환합니다.

                    아래 응답 data 일부의 화면 표시 순서는 1701 → 1702 → 1661 → 1662 → 1663입니다.
                    ```json
                    {
                      "featuredMatches": {
                        "hotMatches": [{ "match": { "id": 1701 } }],
                        "pinnedMatches": [{ "match": { "id": 1702 } }]
                      },
                      "leagueMatches": [
                        { "leagueId": 20, "matches": [{ "id": 1661 }, { "id": 1663 }] },
                        { "leagueId": 30, "matches": [{ "id": 1662 }] }
                      ],
                      "orderedRegularMatchIds": [1661, 1662, 1663]
                    }
                    ```
                    """
    )
    ApiResponse<MatchAppResponse> getMatches(
            @Parameter(description = "조회 날짜. yyyyMMdd 형식입니다. 값이 없으면 서버 기준 오늘 날짜로 조회합니다.", example = "20260605")
            LocalDate date,
            @Parameter(description = "종목 코드", example = "FOOTBALL")
            SportCode sportCode,
            @Parameter(description = "리그 ID", example = "2")
            Long leagueId
    );

    @Operation(
            summary = "앱 경기 상세 조회",
            description = """
                    경기의 공통 정보와 지원 종목의 상세 정보를 조회합니다.
                    축구 종료 결과의 예시는 아래와 같습니다.
                    - 정규시간 2-1 홈승, REGULATION
                    - 연장전 1-2 연장 홈패, EXTRA_TIME
                    - 총점 1-1 및 승부차기 3-4, PENALTY_SHOOTOUT, 무승부 문구와 AWAY_WIN
                    - 총점 미확정, 종료 문구와 UNKNOWN, 종료 방식과 승부차기 점수는 null
                    POSTPONED, CANCELLED, ABANDONED 상태의 경기는 homeScore와 awayScore를 null로 반환합니다.
                    """
    )
    ApiResponse<MatchAppDetailResponse> getMatch(
            @Parameter(description = "경기 ID", example = "1001")
            Long matchId
    );

    @Operation(
            summary = "앱 경기 배당률 이력 조회",
            description = "카테고리와 마켓 타입에 해당하는 활성 배당률 이력을 최신순으로 커서 조회합니다."
    )
    ApiResponse<MatchOddsHistorySliceResponse> getMatchOddsHistories(
            @Parameter(description = "경기 ID", example = "1001")
            Long matchId,
            @Parameter(description = "배당률 카테고리", example = "OVERSEAS")
            OddsCategory category,
            @Parameter(description = "배당률 마켓 타입", example = "HANDICAP")
            OddsMarketType marketType,
            @Parameter(description = "이전 응답의 nextCursor. 최초 요청에는 생략합니다.")
            String cursor,
            @Parameter(description = "조회할 이력 개수. 1~50, 기본값 20", example = "20")
            int size
    );
}
