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
                    축구의 homeScore와 awayScore는 정규시간과 연장 득점을 포함한 총점입니다.
                    예를 들어 총점 1-1, shootOutScore={homeScore:3, awayScore:4},
                    finishType=PENALTY_SHOOTOUT이면 1(3) : 1(4)로 표시할 수 있습니다.
                    이 경우 statusDisplay.displayText는 무승부, detail.result는 AWAY_WIN입니다.
                    연장 홈팀 승리는 finishType=EXTRA_TIME, displayText=연장 홈승으로 반환합니다.

                    날짜·종목·리그 조건을 적용한 경기만 반환합니다.
                    화면은 featuredMatches.hotMatches, featuredMatches.pinnedMatches, 일반 경기 순으로 표시합니다.
                    핫매치와 상단고정은 각 배열의 순서를 따릅니다.
                    일반 경기는 orderedRegularMatchIds 순서대로 leagueMatches에서 경기와 리그 정보를 찾아 표시합니다.
                    일반 경기 ID는 진행 중·예정·종료 상태 그룹, 시작 시간, 리그 표시 우선순위(leagueDisplayPriority), 경기 ID 순으로 정렬합니다.
                    리그 표시 우선순위는 숫자가 작을수록 먼저 표시하며, 일반 경기가 없으면 빈 배열을 반환합니다.
                    POSTPONED, CANCELLED, ABANDONED 상태의 경기는 homeScore와 awayScore를 null로 반환합니다.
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
                    POSTPONED, CANCELLED, ABANDONED 상태는 homeScore와 awayScore가 null입니다.
                    축구 homeScore와 awayScore는 정규시간과 연장을 포함한 총점입니다.
                    shootOutScore는 별도의 승부차기 점수 쌍입니다. 확인된 축구 종료 방식은
                    REGULATION, EXTRA_TIME, PENALTY_SHOOTOUT 중 하나이며 확인 전에는 finishType이 null입니다.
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
