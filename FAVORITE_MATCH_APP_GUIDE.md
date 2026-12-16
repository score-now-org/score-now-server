# 관심경기 앱 연동

관심경기 탭과 **더보기 → 관심경기**는 같은 계정의 목록을 사용합니다. 모든 요청에 `Authorization: Bearer {accessToken}`을 보냅니다. 회원 ID는 로그인 토큰에서 결정하며 `matchId`는 일반 경기 목록의 `match.id`에 해당하는 서버 경기 ID입니다.

## 별표 표시와 등록

| 메서드 | 경로 | 동작 |
| --- | --- | --- |
| GET | `/api/v1/users/me/favorite-matches/ids?matchIds=101,102,103` | 요청한 경기 중 내가 등록한 ID만 반환합니다. 한 번에 1~200개를 조회합니다. |
| PUT | `/api/v1/users/me/favorite-matches/102` | 경기 102를 등록하고 알림을 구독합니다. |
| DELETE | `/api/v1/users/me/favorite-matches/102` | 경기 102를 목록과 이후 알림 대상에서 제외합니다. |

일반 목록, 상단 고정, 핫매치에 표시되는 경기 ID를 모아 `/ids`를 호출합니다. 예를 들어 `data`가 `[102]`이면 102번에만 별표를 켭니다. 상세 화면도 같은 API에 경기 ID 하나를 넘길 수 있습니다. 로그아웃하거나 계정을 바꾸면 이전 계정의 표시를 비웁니다.

등록·해제는 요청 본문이 필요 없고 여러 번 호출해도 같은 결과입니다. 성공 시 HTTP 200과 `success: true`를 반환합니다. 이미 등록한 경기의 순서는 바뀌지 않습니다. 저장에 성공하면 두 화면의 목록을 갱신합니다. 다른 기기의 변경을 반영하려면 화면에 다시 진입할 때 새로 조회합니다.

## 두 화면의 목록

```http
GET /api/v1/users/me/favorite-matches?date=20261216&sportCode=FOOTBALL&size=20
```

모든 검색 조건은 선택 사항입니다. 날짜를 생략하면 전체 기간을 최근 등록순으로 조회합니다. `date`는 일반 경기 목록과 동일한 경기 시작일(`yyyyMMdd`)이며 `sportCode`는 `FOOTBALL` 또는 `BASEBALL`입니다. `size`는 기본 20, 최대 100입니다.

아래 예시는 `data`에서 일부 경기 필드만 보여 줍니다.

```json
{
  "matches": [
    {
      "leagueId": 12,
      "leagueName": "테스트 리그",
      "leagueImageUrl": null,
      "match": {
        "id": 102,
        "date": "2026-12-16",
        "sportCode": "FOOTBALL",
        "homeTeam": { "id": 10, "name": "홈팀" },
        "awayTeam": { "id": 20, "name": "원정팀" },
        "homeScore": 1,
        "awayScore": 0,
        "statusCode": "IN_PLAY",
        "statusDisplay": { "displayText": "후반 12" },
        "currentCommentary": "홈팀이 앞서갑니다."
      }
    }
  ],
  "hasNext": false,
  "nextCursor": null
}
```

- `matches[]`는 앱의 주요 경기 항목과 같은 구조입니다. 리그 정보와 `match`를 함께 내려주므로 경기별로 상세 조회를 반복할 필요가 없습니다.
- `hasNext`가 참이면 `nextCursor` 값을 같은 조건의 다음 요청에 `cursor`로 전달합니다. 검색 조건을 바꾸면 첫 페이지부터 다시 조회합니다.
- 앱에서 숨긴 경기는 서버에서 페이지를 나누기 전에 제외합니다. 등록 후 숨겨진 경기도 ID를 알면 해제할 수 있습니다. 종료 경기는 회원이 해제할 때까지 유지합니다.
- 인증이 없거나 만료되면 HTTP 401입니다. 존재하지 않거나 앱에 공개되지 않은 경기 등록은 404(`M001`), 잘못된 크기·커서 값은 400(`C001`)입니다.

## 푸시 알림

로그인과 FCM 토큰 갱신 시 `PUT /api/v1/users/me/fcm-tokens`에 `{"platform":"IOS","token":"example-token"}`을 보냅니다. Android는 `AOS`를 사용합니다. 한 회원이 여러 기기를 등록할 수 있습니다. 토큰을 등록하지 않아도 관심경기 목록은 유지됩니다.

| 이벤트 | 알림 내용 |
| --- | --- |
| `SCORE_CHANGED` | 홈·원정 스코어 |
| `FOOTBALL_SHOOT_OUT_SCORE_CHANGED` | 승부차기 스코어 |
| `MATCH_STATUS_CHANGED` | 시작·중단·종료·취소 등 경기 상태 |
| `COMMENTARY_CHANGED` | 새 중계 멘트 또는 중계 이미지 등록 안내 |

알림 제목은 홈팀과 원정팀 이름입니다. 앱은 FCM `data`의 문자열 `matchId`로 경기 상세를 열고 최신 상태를 조회합니다.

```json
{"source":"FAVORITE_MATCH","landingType":"MATCH","matchId":"102","eventType":"SCORE_CHANGED"}
```

서버는 `firebase.enabled=true`일 때 대상 경기와 활성 회원을 확인하고 기기 토큰을 최대 500개씩 전송합니다. 경기 변경이 롤백되면 알림을 보내지 않습니다. 매초 바뀌는 경기 시간, 투구별 카운트 등은 기존 실시간 화면 갱신에만 사용합니다. 이미 FCM에 전달된 알림은 관심경기 해제 후에도 도착할 수 있습니다.

## 연동 확인 사항

- 경기 조회 담당자는 일반 경기와 관심경기의 동일한 ID, 공개 여부, 스코어·상태·중계 멘트 변경 이벤트를 확인합니다.
- 푸시 담당자는 테스트 기기를 등록한 계정으로 경기 하나를 선택해 기기별 수신과 상세 화면 이동을 확인합니다. 다른 회원과 등록 해제한 기기에는 이후 이벤트가 전달되지 않아야 합니다.
- 발송 대기열은 서버 메모리에 있습니다. 서버 재시작이나 대기열 포화 시 미발송 알림을 복구하는 기능은 포함되지 않습니다.
