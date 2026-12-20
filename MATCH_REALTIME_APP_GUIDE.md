# 앱 경기 실시간 갱신

- `GET /api/v1/app/matches/events?matchIds=1001,1002`는 기존 이벤트 구독입니다.
- `GET /api/v1/app/matches/changes?matchIds=1001,1002`는 통합 경기 변경 구독입니다. 축구와 야구를 한 연결에서 구독할 수 있습니다.

같은 접근 조건과 ID 검증을 사용합니다. 양의 경기 ID를 최대 100개까지 요청할 수 있습니다. 두 연결 모두 `CONNECTED`와 `PING`을 받습니다.

`/changes`의 경기 메시지는 SSE 이벤트명 `MATCH_CHANGED`와 다음 JSON을 사용합니다.

```json
{
  "type": "MATCH_CHANGED",
  "matchId": 1001,
  "sportCode": "FOOTBALL",
  "publishedAt": "2026-12-20T07:00:00Z",
  "data": {
    "scoreboard": {
      "homeScore": 1,
      "awayScore": 1,
      "shootOutScore": {"homeScore": 3, "awayScore": 4},
      "finishType": "PENALTY_SHOOTOUT",
      "statusCode": "ENDED",
      "statusName": "종료",
      "statusDisplay": {
        "displayText": "무승부",
        "detail": {"result": "AWAY_WIN", "winnerTeamId": 2, "winnerTeamName": "원정팀"}
      }
    },
    "clock": null
  }
}
```

메시지가 포함한 영역은 전체를 교체합니다. 생략된 영역은 유지하고 명시적 `null`은 제거합니다. 같은 처리에서 바뀐 영역은 한 메시지로 전달합니다. 최초 축구 종료는 `scoreboard`와 `clock: null`을 함께 받습니다. 승부차기가 5-4로 정정되면 `scoreboard`만 교체합니다.

```json
{
  "type": "MATCH_CHANGED",
  "matchId": 1001,
  "sportCode": "FOOTBALL",
  "publishedAt": "2026-12-20T07:02:00Z",
  "data": {
    "scoreboard": {
      "homeScore": 1,
      "awayScore": 1,
      "shootOutScore": {"homeScore": 5, "awayScore": 4},
      "finishType": "PENALTY_SHOOTOUT",
      "statusCode": "ENDED",
      "statusName": "종료",
      "statusDisplay": {
        "displayText": "무승부",
        "detail": {"result": "HOME_WIN", "winnerTeamId": 1, "winnerTeamName": "홈팀"}
      }
    }
  }
}
```

연결이 끊긴 뒤에는 목록·상세 REST를 다시 조회해 최신 값을 복원합니다. 축구 총점과 승부차기 쌍은 별도로 제공되므로 앱에서 1(3) : 1(4)처럼 표시할 수 있습니다.

## 야구와 중계 멘트

야구 `scoreboard`는 공식 총점을 사용합니다. `inning`은 저장된 점수표 전체와 최신 H/E/B를 전달합니다. 이닝 점수표 입력 없이 3회말로 교대하면 저장된 표가 유지되고 상세중계의 주자·B/S/O가 초기화됩니다. 아래 예시에서 이미 저장된 1·2회 점수가 유지되며, 점수표에 있는 나머지 열도 함께 전달됩니다.

```json
{
  "type": "MATCH_CHANGED",
  "matchId": 1002,
  "sportCode": "BASEBALL",
  "publishedAt": "2026-12-20T07:01:00Z",
  "data": {
    "inning": {
      "currentInning": {"code":"THIRD_INNING_BOTTOM","inningNumber":3,"half":"BOTTOM","displayText":"3회말"},
      "inningScores": [
        {"inningNumber":1,"homeScore":0,"awayScore":1},
        {"inningNumber":2,"homeScore":2,"awayScore":0}
      ],
      "homeStats": {"hits":3,"errors":0,"basesOnBalls":1},
      "awayStats": {"hits":2,"errors":0,"basesOnBalls":0}
    },
    "playState": {
      "pitcher":null,
      "batter":null,
      "baseStates":[
        {"baseNumber":1,"runnerOnBase":false,"runnerName":null},
        {"baseNumber":2,"runnerOnBase":false,"runnerName":null},
        {"baseNumber":3,"runnerOnBase":false,"runnerName":null}
      ],
      "count":{"balls":0,"strikes":0,"outs":0}
    }
  }
}
```

H/E/B 또는 상세중계 설정만 바뀌면 앱 재조회에 반영합니다. 진행 중인 야구가 종료·취소·중단·연기되면 `playState: null`로 중계판을 지웁니다.

현재 멘트를 등록하면 `commentary`에 ID, 본문, 강조 여부, 이미지 URL을 제공합니다. 현재 멘트를 삭제하면 신규 `/changes`에만 `commentary: null`이 전송됩니다.
