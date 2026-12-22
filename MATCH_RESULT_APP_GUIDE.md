# 앱 경기 결과 표시

경기 목록(`GET /api/v1/app/matches`)과 상세 응답은 축구 총점과 승부차기 점수를 따로 제공한다. `homeScore`와 `awayScore`는 정규시간 및 연장전 득점의 총점이다. `shootOutScore`는 승부차기 점수이며 `finishType`은 확정된 종료 방식이다. 진행 중인 승부차기의 점수도 `shootOutScore`에서 확인할 수 있다. 이때 `finishType`은 null이다.

| 결과 | homeScore | awayScore | finishType | shootOutScore | statusDisplay.displayText | statusDisplay.detail.result | 승리팀 |
| --- | ---: | ---: | --- | --- | --- | --- | --- |
| 정규시간 홈팀 승리 | 2 | 1 | REGULATION | null | 홈승 | HOME_WIN | 홈팀 |
| 연장전 원정팀 승리 | 1 | 2 | EXTRA_TIME | null | 연장 홈패 | AWAY_WIN | 원정팀 |
| 승부차기 원정팀 승리 | 1 | 1 | PENALTY_SHOOTOUT | `{"homeScore":3,"awayScore":4}` | 무승부 | AWAY_WIN | 원정팀 |
| 연장 포함 총점 미확정 | 1 | 1 | null | null | 종료 | UNKNOWN | null |

승부차기로 끝난 경기의 실제 승리팀은 `statusDisplay.detail.winnerTeamId`와 `winnerTeamName`으로 표시한다. 이전 경기나 수동 관리 경기에는 기존 결과 판정을 적용하며 기록에 없는 종료 방식은 null이다. 취소 및 연기 경기의 앱 총점은 null이다.

기존 `MATCH_STATUS_CHANGED`의 `data.displayText`는 조회 응답과 같다. 최초 종료 시 바뀐 값은 `SCORE_CHANGED`, `FOOTBALL_SHOOT_OUT_SCORE_CHANGED`, `MATCH_STATUS_CHANGED` 순서로 전달된다. 승부차기 점수 정정은 기존 승부차기 이벤트로 전달된다. 결과 코드와 승리팀은 목록 또는 상세를 다시 조회해 확인할 수 있다.
