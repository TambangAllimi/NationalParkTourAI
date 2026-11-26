---
name: api-design
description: REST API design conventions for the "AI 기반 국립공원 초개인화 여행 매니저" Spring Boot backend, adapted from ECC generic patterns to the team's API 설계서 v1.2 (base path /api/v1, ApiResultDto wrapper, camelCase records, ErrorCode table, UUID/Long IDs, session-based access levels, async Step E with reasonStatus polling, multipart photo upload). Use when designing, adding, reviewing, or implementing REST endpoints, DTOs, status codes, error codes, enums, authorization levels, or LLM/RAG-involved APIs for this project, and when updating the API 설계서 sheets — even if the user just says "API 추가", "엔드포인트", "응답 형식", or "에러코드".
metadata:
  origin: ECC
  adapted-for: national-park-ai-travel-manager [260927_김채현_API설계서_v1.2.xlsx](API설계서 v1.2, 2026-09-27)
---

# API Design Patterns — 국립공원 AI 여행 매니저

일관되고 개발자 친화적인 REST API를 설계하기 위한 규칙입니다. ECC 범용 규칙을 **팀의 API 설계서[260927_김채현_API설계서_v1.2.xlsx](../../../docs/api/260927_%EA%B9%80%EC%B1%84%ED%98%84_API%EC%84%A4%EA%B3%84%EC%84%9C_v1.2.xlsx)** 에 맞게 조정했습니다.

**우선순위**: API 설계서 > 이 문서의 범용 권장 사항. 설계서에 이미 확정된 규칙과 충돌하면 설계서를 따르고, 설계서에 없는 항목은 아래 "열린 결정"에 해당하는지 먼저 확인합니다. 미결정(AT-번호) 항목은 임의로 확정하지 않고 **가정으로 표기**합니다.

## 설계서 구성 (Source of Truth)

| 시트 | 용도 | 이 문서에서 참조하는 때 |
|---|---|---|
| 01_공통규약 | Base Path, 식별/인증, 응답 래퍼, ID·시간 형식, AI 규칙 | 모든 API 설계 |
| 02_API명세 | API 1개 = 1행 (34개) | 새 API 추가·수정 |
| 03_DTO명세 | 주요 DTO 필드 단위 설명 | DTO 추가·변경 |
| 04_코드값(Enum) | API 표기값 ↔ DB 저장값 ↔ 화면 라벨 | enum 추가·사용 |
| 05_에러코드 | ErrorCode · HTTP · 발생 조건 · 발생 API · 프론트 처리 | 에러 처리 |
| 06_RAG·LLM호출맵 | Step A~F가 어느 클래스·API에서 동작하는지 | LLM 관여 API |
| 07_화면-API매핑 / 08_F-ID커버리지 | 화면·기능별 API 누락 점검 | API 추가 후 점검 |
| 09_이벤트카탈로그 | F15 event_type과 payload | 이벤트 기록 |
| 10_미결정(TBD) | AT-01~19 | 가정 표기 전 확인 |

## When to Activate

- 새 API 엔드포인트 설계·추가
- 기존 API 계약 검토, 요청/응답 DTO 변경
- 에러 코드·상태 코드 추가·변경
- 필터링·정렬·페이지네이션 도입 검토
- LLM(Step A/A'/E/F)·지도·날씨 등 외부 호출이 걸린 API 설계
- 인가 등급·사용자 식별 방식 관련 변경
- API 설계서(시트) 갱신

## 프로젝트 기본값 한눈에 보기

| 항목 | 이 프로젝트의 규칙 | 범용 ECC 기본값과 다른 점 |
|---|---|---|
| Base Path | `/api/v1` (모든 엔드포인트) | 동일 (URL 경로 버전) |
| 요청·응답 | JSON, UTF-8. 사진 업로드(PHO-01)만 `multipart/form-data` | - |
| JSON 필드명 | **camelCase**, DTO는 Java `record` | 범용 예시의 snake_case 사용 안 함 |
| 성공 응답 | `ApiResultDto<T>` = `{ success: true, data: T, error: null }` | 범용 `{ data }` 래퍼 대신 `success`·`error` 포함 |
| 오류 응답 | `{ success: false, data: null, error: { code, message } }` | 범용의 `error.details[]` 없음 |
| 검증 실패 | **400** `INVALID_REQUEST` | 범용의 422 사용 안 함 |
| 상태 충돌 | **409** (`INVALID_STATUS_TRANSITION`, `DUPLICATE_STORY`) | - |
| 외부 호출 실패 | **502** (`LLM_CALL_FAILED`, `ROUTE_CALL_FAILED`) | - |
| null 표기 | 값이 없는 필드도 생략하지 않고 `null`로 내려줌 (제안) | - |
| ID | Journey = UUID, userId·sessionId = UUID 문자열, 그 외 = Long | 범용 예시의 `abc-123` 형식 아님 |
| 날짜·시각 | 날짜 `YYYY-MM-DD`, 시각 `OffsetDateTime`(ISO-8601+오프셋), 하루 중 시각 `HH:mm` | - |
| enum | API는 영문 상수(`NAEJANGSAN`), DB는 `dbValue()`(한글/소문자) | - |
| 페이지네이션 | **미적용** (파일럿 2개 권역, 목록 소규모) | 범용의 cursor/offset 기본 제공 안 함 |
| 속도 제한 | **미정** | 범용의 tier 표 미채택 |
| 사용자 식별 | path `/users/{userId}/...` 또는 query `?userId=` (AT-16 미결정) | 범용의 Bearer 토큰 미채택 |

## Resource Design

### URL Structure

```
# 리소스는 복수형 명사, 소문자, kebab-case
GET    /api/v1/themes
GET    /api/v1/themes/{themeId}
POST   /api/v1/sessions
GET    /api/v1/sessions/{sessionId}
POST   /api/v1/journeys
GET    /api/v1/journeys?userId=...&status=...
GET    /api/v1/journeys/{journeyId}

# 하위 리소스: 소유 관계를 경로로 표현
GET    /api/v1/journeys/{journeyId}/items/{itemId}/candidates
POST   /api/v1/journeys/{journeyId}/photos
GET    /api/v1/journeys/{journeyId}/story

# 다형 참조 리소스: (placeType, placeRefId) 한 쌍으로 식별
GET    /api/v1/places/{placeType}/{placeRefId}     # placeType = PARK_COURSE | LOCAL_POI

# CRUD로 표현되지 않는 동작만 동사 사용 (아래 목록 외에는 추가 전 팀 확인)
POST   /api/v1/users/guest
POST   /api/v1/sessions/extract
POST   /api/v1/journeys/{journeyId}/edit/preview
POST   /api/v1/journeys/{journeyId}/edit/apply
POST   /api/v1/journeys/{journeyId}/replan
POST   /api/v1/journeys/{journeyId}/replan/confirm
PATCH  /api/v1/journeys/{journeyId}/items/{itemId}/complete
PATCH  /api/v1/journeys/{journeyId}/items/{itemId}/uncomplete
POST   /api/v1/journeys/{journeyId}/photos/auto-match
POST   /api/v1/admin/places/import
```

### Naming Rules

```
# GOOD
/api/v1/journeys/{journeyId}/items     # 소유 관계는 중첩 경로
/api/v1/journeys?userId=...            # 필터는 query parameter
/api/v1/photos/{photoId}/match         # 하위 동작은 명사/상태 이름

# BAD
/api/v1/getJourney                     # URL에 동사
/api/v1/journey                        # 단수형
/api/v1/travel_stories                 # snake_case
/api/journeys                          # Base Path 접두어(/v1) 누락
```

- **경로 변수 이름은 `{journeyId}`로 통일**합니다. 설계서 02시트의 일부 행이 `{id}`로 적혀 있으나(JRN-05 이후), 구현·문서 갱신 시 `{journeyId}`를 권장합니다.
- `complete`와 `uncomplete`처럼 되돌리기가 필요한 동작은 **쌍으로 설계**합니다. (EDT-07은 EDT-04의 되돌리기로 추가됨, AT-10 해소)
- 변경 없이 계산만 하는 요청(미리보기, 재계획 제안)도 body가 필요하면 **POST**를 사용합니다. 저장하는 API(EDT-02, EDT-06)와 `preview`/`confirm` 이름으로 구분합니다.

### 도메인 · API ID · 컨트롤러

| 도메인 | API ID 접두어 | 개수 | 대표 엔드포인트 |
|---|---|---|---|
| User | USR | 4 | `/users/guest`, `/users/{userId}/profile`, `/users/{userId}/prefill` |
| Session | SES | 3 | `/sessions`, `/sessions/extract`, `/sessions/{sessionId}` |
| Theme | THM | 2 | `/themes`, `/themes/{themeId}` |
| Journey | JRN | 6 | `/journeys`, `/journeys/{journeyId}`, `.../status`, `.../memo`, `.../live` |
| JourneyEdit | EDT | 7 | `.../edit/preview`, `.../edit/apply`, `.../replan`, `.../items/{itemId}/complete` 등 |
| Place | PLC | 2 | `/places/local`, `/places/{placeType}/{placeRefId}` |
| Photo | PHO | 4 | `/journeys/{journeyId}/photos`, `/photos/{photoId}/match`, `/photos/{photoId}/memo` |
| Story | STY | 4 | `/journeys/{journeyId}/story`, `.../story/rating` |
| Event | EVT | 1 | `/events` |
| Admin | ADM | 1 | `/admin/places/import` |

새 API ID는 `도메인 접두어-두 자리 번호`(예: `JRN-07`)로 부여합니다.

## HTTP Methods and Status Codes

### Method Semantics (이 프로젝트의 사용 기준)

| Method | 사용 | 이 프로젝트 예시 |
|---|---|---|
| GET | 조회 (저장·LLM 호출 없음) | JRN-02, JRN-06, PLC-02 |
| POST | 리소스 생성, 그리고 리소스를 만들지 않는 계산·해석·미리보기 동작 | SES-01(생성), SES-02(LLM 해석), EDT-01(미리보기) |
| PUT | 리소스(또는 하위 정보) **전체 교체** | USR-03 프로필, JRN-05 메모, STY-03 본문, STY-04 별점 |
| PATCH | 상태·일부 필드만 변경 | JRN-04 상태, EDT-04/07 완료·해제, PHO-04 사진 메모 |
| DELETE | 리소스 삭제 | **현재 삭제 API 없음** (추가 시 204) |

### Status Code Reference

```
# 성공
200 OK           — 조회·수정, 그리고 리소스를 만들지 않는 POST (SES-02, EDT-01/02/05/06, PHO-02, ADM-01)
201 Created      — 리소스를 만드는 POST (USR-01, SES-01, JRN-01, PHO-01, STY-01, EVT-01)
204 No Content   — 삭제 (현재 삭제 API 없음)

# 클라이언트 오류
400 Bad Request  — 요청 DTO 검증 실패 (INVALID_REQUEST)
404 Not Found    — 대상 없음 (USER_/SESSION_/JOURNEY_/JOURNEY_ITEM_/PLACE_/THEME_/PHOTO_/TRAVEL_STORY_NOT_FOUND)
409 Conflict     — 상태 충돌·중복 (INVALID_STATUS_TRANSITION, DUPLICATE_STORY)
401 Unauthorized — 제안: 인증 정보 없음/유효하지 않음 (AT-16과 연동, 미확정)
403 Forbidden    — 제안: 본인 소유가 아닌 리소스 접근 (AT-16과 연동, 미확정)

# 서버·외부 오류
502 Bad Gateway  — 외부 호출 실패 (LLM_CALL_FAILED, ROUTE_CALL_FAILED)
500 Internal Server Error — 예상치 못한 실패 (상세 정보 절대 노출 금지)
```

- JRN-01은 Step E가 비동기이므로 **202가 아니라 201**로 응답하고, `reasonStatus=PENDING`으로 표현합니다.
- 422는 사용하지 않습니다. 형식·값 오류는 모두 400 `INVALID_REQUEST`입니다.

### Common Mistakes

```
# BAD: HTTP 200 + success:false
HTTP/1.1 200 OK
{ "success": false, "data": null, "error": { "code": "JOURNEY_NOT_FOUND", "message": "..." } }

# GOOD: 래퍼가 있어도 HTTP 상태 코드는 의미에 맞게
HTTP/1.1 404 Not Found
{ "success": false, "data": null, "error": { "code": "JOURNEY_NOT_FOUND", "message": "Journey를 찾을 수 없습니다." } }

# BAD: 검증 실패에 500 / 상태 전이 위반에 400
# GOOD: 검증 실패 400 INVALID_REQUEST / 상태 전이 위반 409 INVALID_STATUS_TRANSITION

# BAD: 서비스 안에서 ResponseEntity나 HTTP 상태를 직접 결정
# GOOD: 서비스는 ErrorCode 예외를 던지고, 예외 핸들러가 HTTP로 변환
```

## Response Format

### Success Response

```json
{
  "success": true,
  "data": {
    "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3",
    "guest": true
  },
  "error": null
}
```

### Collection Response

목록도 같은 래퍼를 사용하며, 현재는 `meta`·`links` 없이 `data`에 배열을 담습니다. (JRN-03 `ApiResultDto<List<JourneySummaryResponseDto>>`, 최근 수정순 고정)

```json
{
  "success": true,
  "data": [
    { "journeyId": "…", "status": "PLANNING", "itemCount": 5 }
  ],
  "error": null
}
```

### Error Response

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "INVALID_STATUS_TRANSITION",
    "message": "허용되지 않는 상태 변경입니다."
  }
}
```

`code`는 05_에러코드의 ErrorCode 문자열입니다. 필드별 오류(`details[]`)는 현재 계약에 없으므로, 프론트에 필드별 메시지가 필요하면 **설계서 변경(05시트·01시트)과 함께** 추가합니다. 서비스·DB 내부 정보(스택트레이스, SQL 오류)는 응답에 노출하지 않습니다.

### 비동기 후속 처리 (Step E 추천 이유)

Journey 생성·편집·재계획은 Step B~D까지 마치고 **`reasonStatus=PENDING`** 으로 저장·응답합니다. 추천 이유(Step E)는 후속 실행으로 채워집니다.

```
POST /api/v1/journeys           → 201, items[].recommendReason = null, reasonStatus = "PENDING"
GET  /api/v1/journeys/{journeyId} (폴링) → reasonStatus = "DONE" 이면 recommendReason 채워짐
                                          reasonStatus = "FAILED" 이면 DB 필드 기반 기본 문구 표시
```

- `reasonStatus`: `PENDING` / `DONE` / `FAILED`
- Step E 실패는 예외로 전파하지 않습니다. Journey 생성은 성공 상태를 유지하고 `recommendReason=null`, `reasonStatus=FAILED`로 응답하며 `event_log`에 기록합니다.
- 동기 유지 여부는 3주차 실측 후 결정(AT-11)하므로, **`reasonStatus` 계약은 항상 포함**합니다.

## Error Codes

새 에러 코드는 **05_에러코드 시트에 먼저 등록**한 뒤 사용합니다. (ErrorCode · HTTP · 발생 조건 · 발생 API-ID · 프론트 처리 가이드)

| ErrorCode | HTTP | 상태 | 비고 |
|---|---|---|---|
| `USER_NOT_FOUND` | 404 | 확정 | 온보딩(USR-01)부터 재시작 |
| `SESSION_NOT_FOUND` | 404 | 확정 | 만료 포함, D-3부터 재시작 |
| `JOURNEY_NOT_FOUND` | 404 | 확정 | R-3 목록으로 이동 |
| `JOURNEY_ITEM_NOT_FOUND` | 404 | 확정 | 일정표 새로고침 |
| `PLACE_NOT_FOUND` | 404 | 확정 | PlaceResolver 검증 실패 |
| `INVALID_STATUS_TRANSITION` | 409 | 확정 | 계획중→진행중→종료만 허용 |
| `DUPLICATE_STORY` | 409 | 확정 | `travel_story.journey_id` UNIQUE |
| `INVALID_REQUEST` | 400 | 확정 | 모든 POST/PUT/PATCH |
| `LLM_CALL_FAILED` | 502 | 확정 | Step E 실패는 이 코드를 쓰지 않음 |
| `ROUTE_CALL_FAILED` | 502 | 확정 | 직선거리 폴백(`estimated=true`)이 실패한 극단적 경우만 |
| `THEME_NOT_FOUND` / `PHOTO_NOT_FOUND` / `TRAVEL_STORY_NOT_FOUND` | 404 | 보완 제안 | 클래스설계서 11.2에 없음 |
| `UNAUTHORIZED` / `FORBIDDEN` | 401 / 403 | 보완 제안 | AT-16 결정 후 확정 |

- **`LLM_CALL_FAILED`**: SES-02·EDT-05(Step A/A')는 저장 자체가 성공하므로 프론트는 경고 배지만 노출하고, STY-01(Step F)은 결과물이 없으므로 재시도를 노출합니다. 이 경우의 응답 형태(200+경고 vs 502)는 설계서에 명시가 없으므로 구현 전에 확인합니다.
- **`ROUTE_CALL_FAILED`**: 지도 API가 실패해도 대부분 `estimated=true`(직선거리 근사)로 폴백하며 예외로 전파하지 않습니다. 프론트는 이동시간 앞에 '약'만 표기합니다.

## Enum 코드값

- API 요청·응답에는 **영문 상수**를 사용하고, DB에는 `dbValue()`로 변환해 저장합니다. 화면 라벨은 04_코드값(Enum) 시트를 따릅니다.
- 새 enum 값은 04시트에 `API 표기값 / DB 저장값 / 화면 라벨`을 먼저 등록합니다.

```
JourneyStatus:  PLANNING → IN_PROGRESS → COMPLETED       (계획중 → 진행중 → 종료, 순서대로만 전이)
ReasonStatus:   PENDING | DONE | FAILED
DataSource:     PLAN_A_OFFICIAL | PLAN_B_PUBLIC | PLAN_B_TEAM
PlaceType:      PARK_COURSE | LOCAL_POI
MatchStatus:    AUTO | MANUAL | UNMATCHED
ReplanReason:   REDUCE_WALK | ADD_REST | PREFER_TRANSIT | KEEP_GROUP_BUS | SWITCH_INDIVIDUAL | DELAY | WEATHER | UNAVAILABLE
EditOperationType: REMOVE | REPLACE | REORDER | ADD
```

- 허용되지 않은 enum 값은 400 `INVALID_REQUEST`로 처리합니다. (단, Step A LLM 응답이 허용값 밖이면 **해당 필드만 null 처리하고 세션 저장은 계속** 진행)

## Authentication and Authorization

### 인가 등급

| 등급 | 의미 | 해당 API 예시 |
|---|---|---|
| 공개 | 로그인·세션 불필요 | USR-01, THM-01/02, PLC-02 |
| 세션(게스트 허용) | 게스트 세션으로 호출 가능 | SES-01/02, EVT-01 |
| 세션·본인 소유 | 해당 사용자·Journey의 소유자만 | USR-02~04, SES-03, JRN-01~06, EDT-*, PHO-*, STY-*, PLC-01 |
| 관리자 | 운영자 전용 | ADM-01 |

- 현재 사용자 식별은 **path variable `userId` 또는 query `?userId=`** 입니다. 토큰·인증 헤더 방식은 확정되지 않았습니다(AT-16). **Bearer 토큰·API Key 같은 방식을 임의로 도입하지 않습니다.**
- Journey ID는 UUID(추측 불가)이며 URL에 노출됩니다. 그래도 소유권 검사는 서비스 계층에서 수행해야 합니다. 세션 하이재킹 방지책은 미정(AT-16)입니다.
- 인가 등급은 새 API마다 02시트 `인가` 칼럼에 명시합니다.

## AI · RAG 관여 API 규칙

LLM이 관여하는 API(SES-02, JRN-01, EDT-02/05/06, STY-01)를 설계·구현할 때 추가로 지킵니다. (06_RAG·LLM호출맵 참조)

1. **LLM 호출 범위**: Step A(조건추출), Step A'(재계획 사유 해석, 같은 호출 지점 재사용), Step E(추천사유), Step F(여행기). 물리적 호출 지점은 3곳(A/E/F)을 유지하고, 새 호출 지점은 설계서 변경 후 추가합니다.
2. **트랜잭션 분리**: LLM·지도 API 호출은 **트랜잭션 밖**에서 하고, 조립 결과 저장만 짧은 트랜잭션으로 처리합니다.
3. **폼 값 우선 병합**: 폼 값(D-3)이 1차 입력원입니다. Step A 결과는 세션에서 비어 있는 항목만 채우고, 폼 값과 다르면 반영하지 않고 `event_log(condition_conflict)`에 기록합니다.
4. **출처 규칙**: 장소를 반환하는 모든 DTO는 `source`·`sourceUrl`을 포함합니다. 배지는 `PLAN_A_OFFICIAL` → '공식정보', 그 외 → '참고정보'입니다.
5. **스냅샷 원칙**: Journey 응답의 장소명·좌표·출처는 `journey_item`에 저장된 스냅샷을 사용하며 원천을 재조회하지 않습니다.
6. **성능 로그**: Step A·A'·E·F 호출마다 `event_log(event_type='llm_call', payload={step, latencyMs, model})`를 기록합니다. (EventLoggingLlmClient 데코레이터가 자동 기록)
7. **편집 미리보기/적용**: `previewEdit`는 readOnly 트랜잭션이며 저장·LLM 호출이 없습니다. `applyEdit`는 변경과 `JourneyEditLog`를 한 트랜잭션에서 처리한 뒤 변경 항목의 Step E만 후속 실행합니다.
8. **재계획 제안 비저장**: EDT-05(제안)는 저장하지 않고, EDT-06(확정) 때 같은 입력으로 재계산합니다. (보관 방식은 AT-02 미결정)

## Filtering, Sorting, Pagination

### 현재 계약

| API | 필터 | 정렬 | 페이지네이션 |
|---|---|---|---|
| THM-01 | `region`(선택) | 서버 고정 | 없음 |
| JRN-03 | `userId`(필수), `status`(선택, 미지정 시 전체) | 최근 수정순 고정 | 없음 |
| PLC-01 | `journeyId`(필수), `category`(선택) | 서버 고정 | 없음 |

- 정렬·검색·sparse fieldset 등 범용 query parameter(`sort`, `q`, `fields`)는 **현재 정의되어 있지 않습니다.** 필요하면 02시트에 먼저 반영합니다.
- 탭 개수 배지를 위한 카운트 API가 없어 프론트가 `status`별로 3번 호출하거나 전체를 받아 집계합니다. 전용 API 신설 여부는 협의 사항입니다.
- R-5 전체 기록 보관함은 전용 API가 없어 JRN-03 + STY-02 반복 호출(N+1)이 됩니다. `GET /api/v1/stories?userId=` 신설 여부는 **AT-09 미결정**입니다.

### 도입 기준 (필요해질 때)

파일럿은 정읍·무주 2개 권역이라 목록이 작아 **페이지네이션이 필요하지 않습니다.** 도입이 필요해지면 다음을 지키고, 래퍼에 `meta`를 추가하는 변경을 01시트에 먼저 기록합니다.

- 사용자 기록 목록처럼 증가하는 데이터: cursor 기반(`cursor`, `limit`)
- 페이지 번호가 필요한 검색 결과: offset 기반(`page`, `size`)

## File Upload

PHO-01(사진 업로드)은 이 프로젝트에서 유일한 `multipart/form-data` API입니다.

- 요청: `file`(필수), `memo`, `takenAtOverride`(선택, EXIF 없는 사진용), 경로 변수 `journeyId`
- 서버가 원본에서 EXIF(촬영시간·GPS)를 읽은 뒤 저장 시 **GPS EXIF를 제거**하고 파일명을 UUID로 바꿉니다.
- 허용 확장자·최대 용량은 `PhotoProperties`에서 관리합니다.
- 업로드 직후 `matchStatus=UNMATCHED`로 시작하며, 자동 매칭은 PHO-02에서 별도 수행합니다.
- 저장소(서버 디스크 vs 오브젝트 스토리지)는 `PhotoStorage` 포트로 분리되어 있고 결정은 AT-04입니다.

## Rate Limiting과 Versioning

- **속도 제한**: 설계서에 정의가 없습니다. 도입 시 429 + `Retry-After`를 쓰되, 01시트·05시트에 먼저 등록합니다.
- **버전**: URL 경로 버전 `/api/v1`만 사용합니다. 헤더 버전은 사용하지 않습니다.
- 새 필드 추가, 선택 query parameter 추가, 엔드포인트 추가는 버전을 올리지 않습니다. 필드 삭제·이름 변경·타입 변경·URL 구조 변경·인증 방식 변경은 breaking change이므로 새 버전이 필요합니다.

## Implementation Patterns (Spring Boot)

> 아래 클래스명·팩토리 메서드는 예시입니다. 클래스설계서 2.2·8장·11.2에 정의된 이름이 있으면 그것을 우선합니다.

### 응답 래퍼와 에러 코드

```java
public record ApiResultDto<T>(boolean success, T data, ApiErrorDto error) {
    public static <T> ApiResultDto<T> ok(T data) {
        return new ApiResultDto<>(true, data, null);
    }

    public static <T> ApiResultDto<T> fail(String code, String message) {
        return new ApiResultDto<>(false, null, new ApiErrorDto(code, message));
    }
}

public record ApiErrorDto(String code, String message) { }

public enum ErrorCode {
    JOURNEY_NOT_FOUND(HttpStatus.NOT_FOUND),
    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT),
    INVALID_REQUEST(HttpStatus.BAD_REQUEST),
    LLM_CALL_FAILED(HttpStatus.BAD_GATEWAY);
    // ... 05_에러코드 시트와 1:1로 유지

    private final HttpStatus httpStatus;
    ErrorCode(HttpStatus httpStatus) { this.httpStatus = httpStatus; }
    public HttpStatus httpStatus() { return httpStatus; }
}
```

### Controller (생성은 201, 상태 변경은 200)

```java
@RestController
@RequestMapping("/api/v1/journeys")
public class JourneyController {

    private final JourneyOrchestrator journeyOrchestrator;
    private final JourneyService journeyService;

    // JRN-01: 리소스 생성 → 201, 추천 이유(Step E)는 후속 실행 (reasonStatus=PENDING)
    @PostMapping
    public ResponseEntity<ApiResultDto<JourneyResponseDto>> create(
            @Valid @RequestBody JourneyCreateRequestDto request) {
        JourneyResponseDto created = journeyOrchestrator.create(request.sessionId());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(created));
    }

    // JRN-04: 상태 변경 → 200, 허용되지 않은 전이는 409
    @PatchMapping("/{journeyId}/status")
    public ApiResultDto<JourneySummaryResponseDto> changeStatus(
            @PathVariable UUID journeyId,
            @Valid @RequestBody JourneyStatusUpdateRequestDto request) {
        return ApiResultDto.ok(journeyService.changeStatus(journeyId, request.status()));
    }
}

public record JourneyCreateRequestDto(@NotBlank String sessionId) { }
public record JourneyStatusUpdateRequestDto(@NotNull JourneyStatus status) { }
```

### 예외 → HTTP 변환 (한 곳에서만)

```java
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResultDto<Void>> handleApi(ApiException e) {
        ErrorCode code = e.errorCode();
        return ResponseEntity.status(code.httpStatus())
                .body(ApiResultDto.fail(code.name(), e.getMessage()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResultDto<Void>> handleValidation(MethodArgumentNotValidException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResultDto.fail(ErrorCode.INVALID_REQUEST.name(), "요청 값이 올바르지 않습니다."));
    }
}
```

- Controller는 요청 변환과 응답 조립만 하고, 비즈니스 규칙은 Service/Domain에 둡니다. 서비스는 `ApiException(ErrorCode)`을 던지고 **HTTP 상태는 핸들러에서만 결정**합니다.
- 요청 DTO 검증은 Bean Validation으로 합니다. 확정된 항목(enum, 필수값)만 적용하고, 위경도·URL·시간 순서 같은 세부 조건은 데이터셋 확정 후 결정합니다(AT-06).
- Entity를 응답으로 직접 반환하지 않습니다. 응답은 항상 `*ResponseDto`(record)입니다.

## 열린 결정 (TBD) — 임의로 확정하지 말 것

API 설계에 영향을 주는 미결정 항목입니다. 해당 영역을 설계할 때는 **가정임을 명시**하고 10_미결정(TBD) 시트의 AT-번호를 비고에 적습니다.

| AT | 주제 | 현재 가정 |
|---|---|---|
| AT-16 | 사용자 식별·인증 방식 | path/query의 `userId` 유지, 401/403은 제안 상태 |
| AT-11 | Step E 비동기 채택 | `reasonStatus` 계약은 항상 포함, 3주차 실측 후 결정 |
| AT-02 | 재계획 제안 보관 방식 | 서버 미보관, 확정 시 같은 입력으로 재계산 |
| AT-09 | R-5 전체 기록 전용 API | 없음 (JRN-03 + STY-02 반복 호출) |
| AT-06 | 요청 DTO 세부 검증 조건 | enum·필수값만 적용 |
| AT-14 | 게스트 세션 유지기간·정식 계정 전환 | 미정 |
| AT-03 | 지도 API·경로 저장 약관 | 폴리라인 미저장, 직선+`estimated` 점선 |

## API Design Checklist

새 엔드포인트를 반영하기 전에 확인합니다.

**URL · 메서드 · 상태 코드**
- [ ] `/api/v1` 접두어, 복수형 명사, kebab-case, 동사 없음 (허용된 동작 목록 외에는 동사 추가 전 확인)
- [ ] 경로 변수는 `{journeyId}`처럼 의미 있는 이름
- [ ] 메서드 선택이 맞는가 (GET 조회 / POST 생성·계산 / PUT 전체 교체 / PATCH 부분·상태 변경)
- [ ] 성공 코드: 리소스 생성은 201, 그 외 200
- [ ] 오류 응답이 HTTP 상태 코드와 `ErrorCode`를 함께 사용 (200 + `success:false` 금지)

**DTO · 형식**
- [ ] 요청·응답 DTO는 Java `record`, JSON 필드는 camelCase
- [ ] ID 타입이 규칙과 일치 (Journey=UUID, userId·sessionId=UUID 문자열, 그 외 Long)
- [ ] 날짜·시각 형식이 규칙과 일치 (`YYYY-MM-DD`, `OffsetDateTime`, `HH:mm`)
- [ ] enum은 영문 상수이며 04시트에 등록됨
- [ ] 값이 없는 필드는 `null`로 내려줌 (생략 금지)
- [ ] 응답에 Entity·내부 오류 정보·스택트레이스가 없음

**인가 · 오류**
- [ ] 인가 등급(공개 / 세션 / 세션·본인 소유 / 관리자)을 명시했고 소유권 검사가 있음
- [ ] 사용한 에러 코드가 05시트에 등록됨 (새 코드는 발생 조건·API-ID·프론트 처리 가이드 포함)
- [ ] 인증 방식을 임의로 도입하지 않음 (AT-16)

**AI · RAG (해당하는 경우)**
- [ ] LLM·외부 API 호출이 트랜잭션 밖에 있음
- [ ] Step E 결과를 쓰면 `reasonStatus`(PENDING/DONE/FAILED)를 응답에 포함
- [ ] 장소를 반환하면 `source`·`sourceUrl` 포함, 스냅샷 값 사용
- [ ] LLM 호출 시 `event_log(llm_call)` 기록, 06시트에 호출 지점 반영

**설계서 동기화**
- [ ] 02_API명세에 행 추가 (No, 도메인, 기능명, F-ID, 화면 ID, Method, 엔드포인트, 요청·반환 DTO, 설명, 벨리데이션, 인가, 처리 방식, 성공 코드, 에러코드, 컨트롤러→서비스, 구현 단계, 상태, 비고)
- [ ] 설명을 **【언제】→【하는 일】→【주의】** 3단으로 작성
- [ ] 03(DTO), 04(Enum), 05(에러코드), 06(LLM 호출맵), 07(화면-API 매핑), 09(이벤트)에 변경분 반영
- [ ] 08_F-ID커버리지 자동 집계(수식)에 새 API가 잡히는지 확인
- [ ] 미결정 사항은 10_미결정(TBD)의 AT-번호로 연결

## 범용 ECC 규칙 중 이 프로젝트에서 채택하지 않는 것

| 범용 규칙 | 이유 |
|---|---|
| 422 Unprocessable Entity | 검증 실패는 400 `INVALID_REQUEST`로 통일 |
| snake_case 응답 필드 | 클래스설계서가 camelCase로 확정 |
| `{ data }` / flat 응답 변형 | `ApiResultDto` 래퍼로 확정 |
| `error.details[]` 필드별 오류 | 현재 계약에 없음 (필요 시 설계서 변경과 함께 도입) |
| 201 + `Location` 헤더 | 설계서에 정의 없음. 본문의 ID 사용 |
| Bearer / API Key 인증 | 식별 방식 미결정(AT-16) |
| 속도 제한 tier 표 · 429 | 설계서에 정의 없음 |
| cursor/offset 페이지네이션, `sort`, `fields`, `q` | 파일럿 규모상 불필요, 필요 시 설계서에 먼저 반영 |
| 헤더 버전 관리, Sunset 헤더 | URL 경로 버전만 사용 |