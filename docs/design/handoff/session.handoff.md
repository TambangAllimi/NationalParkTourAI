# Handoff Spec: session (조건 폼 저장·조회 + JRN-01 스텁)

- **슬라이스:** `session` (TODO-01 4.6절) · **작성일:** 2026-10-08 · **작성:** Architect (S1 DESIGN)
- **범위:** SES-01 조건 폼 저장, SES-03 조건 조회, JRN-01 스텁(고정 응답, DB 저장 없음), `SessionCondition.applyForm`, 계약 JSON 3개(부록 A)
- **재설계 아님:** CSD v3(6.3·8.1·8.2·9.1·9.2·11), API 설계서 v1.2(SES-01·SES-03·JRN-01, 03_DTO명세, 05_에러코드), `db_schema_v6.sql`, TODO-01 2장(D2·D3)·4.6, 머지된 계약 `auth.handoff.md`·`ports.handoff.md`에서 발췌했다. 여기에 v6 차이와 인수 조건을 더했다.
- **문서 우선순위:** v6 결정(TODO-01 2장) > 머지된 Handoff(auth·ports) > 최신 문서 > 이전 문서. 충돌과 채택 결과는 7.3에 있다.
- **Flyway:** 불필요(3장). **ErrorCode 추가:** 불필요(2.6). **SecurityConfig·PublicEndpoints 변경:** 불필요(5.1). **새 의존성:** 없음. **ADR:** 없음.
- **SES-02(보완 입력), 병합 정책, JRN-02 계약 JSON은 이 슬라이스 범위가 아니다**(condition·orchestration·journey-read 슬라이스).

---

## 1. 도메인 용어집

| 용어 | 정의 |
|---|---|
| 세션(조건 세션) | `session_condition` 한 행. "이번 여행에서만 적용되는 조건"(F01). `sessionId`는 서버가 발급하는 UUID 문자열이다. 로그인 세션(HTTP 세션)과 관계없다 |
| 폼 값 | D-3 조건 입력 폼의 14개 필드(2.3). 조건의 1차 입력원이다. SES-01이 저장한다 |
| 보완 값 | D-4가 채우는 `travelStyle`, `restLevel`, `refineText`. SES-02(다음 슬라이스)가 채운다. 이 슬라이스에서는 항상 null이다 |
| 세션 소유자 | `session_condition.user_id`. SES-01이 토큰 사용자(`sub`)로 채운다. 요청 body로는 정하지 않는다 |
| 소유권 검사 | `CurrentUserProvider.assertOwner(ownerUserId)`. 토큰의 `sub`와 소유자가 다르면(소유자가 null이어도) 403 `FORBIDDEN` |
| JRN-01 스텁 | 세션의 존재·소유권만 확인하고 고정된 `JourneyResponseDto`를 201로 돌려주는 임시 구현. DB에 쓰지 않는다. 3주차 orchestration 슬라이스가 `JourneyOrchestrator.create`로 바꾼다 |
| 스텁 장소 | 스텁 응답의 장소 3곳. 이름은 실재하는 지명이고 좌표는 대략값이다. `placeRefId` 990001~990003은 DB·시드·Fake(900000번대)와 겹치지 않는 예시 값이다 |
| 계약 JSON | `docs/contracts/session.create.json`, `session.get.json`, `journey.stub.json`(부록 A). ①이 MSW 목업에 그대로 쓴다. 테스트는 응답의 키 집합·값을 이 파일과 비교한다 |

---

## 2. API

공통: Base Path `/api/v1`, JSON UTF-8, 응답은 `ApiResultDto<T>` (`{success, data, error}`). 값이 없는 필드도 `null`로 내려준다(생략 금지). 검증 실패는 400 `INVALID_REQUEST`(422 사용 안 함). 컨트롤러는 엔티티를 반환하지 않는다. 날짜 `YYYY-MM-DD`, 시각 `OffsetDateTime`(ISO-8601 + 오프셋), 하루 중 시각 `HH:mm`. enum은 영문 상수(`NAEJANGSAN`)이며 DB에는 `dbValue()`(한글)로 저장된다.

### 2.1 엔드포인트 요약

| API-ID | Method | Path | 인가 | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|---|
| SES-01 | POST | `/api/v1/sessions` | 세션(게스트 허용) = 유효한 토큰 | `SessionConditionRequestDto` | **201** `SessionConditionResponseDto` | 400 `INVALID_REQUEST`, 401 `UNAUTHORIZED`, 404 `USER_NOT_FOUND`, 404 `THEME_NOT_FOUND` |
| SES-03 | GET | `/api/v1/sessions/{sessionId}` | 세션·본인 소유 | path `sessionId`(String) | **200** `SessionConditionResponseDto` | 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `SESSION_NOT_FOUND` |
| JRN-01 (스텁) | POST | `/api/v1/journeys` | 세션·본인 소유 | `JourneyCreateRequestDto{sessionId}` | **201** `JourneyResponseDto`(고정값) | 400 `INVALID_REQUEST`, 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `SESSION_NOT_FOUND` |

- 세 경로 모두 `PublicEndpoints`에 없으므로 현재 `SecurityConfig`의 `anyRequest().authenticated()`에 걸린다. 토큰 없음·만료·위조는 컨트롤러에 닿기 전에 401이다(auth 2.3).
- 사용자 식별은 `CurrentUserProvider`(JWT 구현)뿐이다. 요청에 `userId`가 없고 `X-User-Id` 헤더도 읽지 않는다.

### 2.2 처리 순서 (에러 우선순위)

| API | 순서 |
|---|---|
| SES-01 | ① 토큰(401, 필터) → ② JSON 변환·enum·날짜·시각 형식(400) → ③ 토큰 사용자 행 조회(404 `USER_NOT_FOUND`) → ④ `themeId`가 있으면 테마 조회(404 `THEME_NOT_FOUND`) → ⑤ UUID 발급, `SessionCondition.create` + `applyForm` → 저장 → 201 |
| SES-03 | ① 토큰(401) → ② 세션 조회(404 `SESSION_NOT_FOUND`) → ③ `assertOwner(세션 소유자)`(403) → 200 |
| JRN-01 | ① 토큰(401) → ② body 검증 `sessionId` 필수(400) → ③ 세션 조회(404) → ④ `assertOwner`(403) → ⑤ 고정 응답 201. 저장 없음 |

- SES-01의 ③·④는 실패하면 아무것도 저장하지 않는다(한 트랜잭션, 4.3).
- 존재 확인(404)을 소유권(403)보다 먼저 한다. `sessionId`는 추측할 수 없는 UUID이고, auth 5.1이 "남의 리소스는 404로 숨기지 않고 403"으로 정했다(7.2 A8).

### 2.3 요청 DTO와 필드별 검증

**`SessionConditionRequestDto`** (`session/dto`, record). CSD 8.1에서 v6로 `userId`, `budget`, `accommodationNeeded`, `accommodationType`, `groupMeta`를 뺀 14개 필드.

| # | 필드 | 타입 | 필수 | 검증 규칙 (위반 시 400 `INVALID_REQUEST`) | DB 컬럼 |
|---|---|---|---|---|---|
| 1 | themeId | Long | N | 정수. 값이 있으면 `theme_card`에 있어야 한다(없으면 **404** `THEME_NOT_FOUND`, 400 아님) | theme_id |
| 2 | region | ParkName | N | `NAEJANGSAN` \| `DEOGYUSAN` | region |
| 3 | purpose | String | N | 없음(자유 텍스트) | purpose |
| 4 | companion | String | N | 없음(어휘 미확정, AT-05) | companion |
| 5 | foodPref | String | N | 없음 | food_pref |
| 6 | date | LocalDate | N | `YYYY-MM-DD`. 과거 날짜 허용(AT-06) | date |
| 7 | durationType | DurationType | N | `DAY_TRIP` \| `ONE_NIGHT` | duration_type |
| 8 | departurePoint | String | N | 없음 | departure_point |
| 9 | departureLat | Double | N | 숫자. 범위 검증 없음(AT-06) | departure_lat |
| 10 | departureLng | Double | N | 숫자. 범위 검증 없음(AT-06) | departure_lng |
| 11 | availableTimeStart | LocalTime | N | `HH:mm` 정확히(`@JsonFormat(pattern = "HH:mm")`). `"09:00:00"`, `"9:00"`은 400 | available_time_start |
| 12 | availableTimeEnd | LocalTime | N | `HH:mm` 정확히. 시작보다 이른지 검사하지 않음(AT-06) | available_time_end |
| 13 | transport | TransportType | N | `PRIVATE_CAR` \| `PUBLIC_TRANSPORT` (v6: `GROUP_BUS` 없음) | transport |
| 14 | maxWalkLevel | WalkLevel | N | `EASY` \| `NORMAL` \| `HARD` | max_walk_level |

- **필수 필드는 없다.** 근거: API 03_DTO명세에서 SES-01 필드는 모두 "필수 N"이고, 유일한 "필수 Y"였던 `accommodationNeeded`는 v6에서 삭제됐다. 01시트 공통규약·CSD 2.2는 "확정된 항목(enum, 필수값)만 Bean Validation"이며 SES-01 벨리데이션 칸은 enum 허용값만 적는다. 그래서 빈 객체 `{}`도 201이다(AC-B4).
- enum·날짜·시각·숫자 형식 오류는 Jackson 역직렬화 실패 → `HttpMessageNotReadableException` → `GlobalExceptionHandler.handleExceptionInternal`이 400 `INVALID_REQUEST`로 바꾼다(코드 확인: `codeFor(400)` → `INVALID_REQUEST`, 메시지는 고정 기본 문구 "요청 값이 올바르지 않습니다."이며 입력값을 되풀이하지 않는다. `GlobalExceptionHandlerTest.malformedJson`이 같은 경로를 검증한다). enum은 대소문자를 구분한다(`naejangsan`, `"내장산"` 모두 400).
- body가 아예 없으면 400(필수 `@RequestBody`), 깨진 JSON 400, `Content-Type`이 JSON이 아니면 415 `UNSUPPORTED_MEDIA_TYPE`(기존 핸들러 동작).
- **정의되지 않은 필드는 무시한다**(`userId`, `budget`, `accommodationNeeded`, `groupMeta` 등). v1.2 형식으로 보내는 클라이언트가 깨지지 않게 하고, body의 `userId`는 절대 쓰지 않는다(auth 2.6). Spring Boot 기본 Jackson 설정(`FAIL_ON_UNKNOWN_PROPERTIES` 비활성)에 의존한다. AC-B6이 확인하고, 실패하면 DTO에 `@JsonIgnoreProperties(ignoreUnknown = true)`를 붙인다(핫스팟 `application.yml`은 건드리지 않는다).
- 컨트롤러 파라미터는 `@Valid @RequestBody`로 받는다(지금은 제약이 없지만 이후 AT-06 결정 시 자리).

**`JourneyCreateRequestDto`** (`journey/dto`, record): `@NotBlank String sessionId` 하나. 누락·null·빈 문자열·공백만 → 400 `INVALID_REQUEST`(메시지 `sessionId: ...`, 기존 `handleMethodArgumentNotValid`). 형식(UUID 여부)은 검사하지 않는다(없으면 404).

**SES-03 path `sessionId`:** 형식 검사 없음. 없는 값이면 404.

### 2.4 응답 DTO

모두 record, JSON 필드명 camelCase. 목록 필드는 compact 생성자에서 `List.copyOf`로 방어적 복사한다(null 목록 금지, 빈 목록 허용).

**`SessionConditionResponseDto`** (`session/dto`). SES-01·SES-03 공용. 키 집합은 정확히 아래 17개.

| 필드 | 타입 | 출처 |
|---|---|---|
| sessionId | String | `session_id` |
| themeId | Long | `theme`가 null이면 null, 아니면 `theme.getThemeId()`(LAZY 프록시 식별자, 초기화 없음) |
| region, purpose, companion, foodPref, date, durationType, departurePoint | 2.3과 같음 | 각 컬럼 |
| departureLat, departureLng | Double | `departure`(GeoPoint)가 null이면 둘 다 null |
| availableTimeStart, availableTimeEnd | LocalTime | `@JsonFormat(pattern = "HH:mm")`로 `"08:00"` 형식 출력 |
| transport, maxWalkLevel | enum | 각 컬럼 |
| travelStyle | String | `travel_style`(이 슬라이스에서는 항상 null) |
| restLevel | RestLevel | `rest_level`(항상 null) |

- 변환은 `static SessionConditionResponseDto from(SessionCondition)`(CSD 2.2). 서비스의 트랜잭션 안에서 호출한다(`open-in-view: false`).
- 넣지 않는 것: `userId`, `user`/`theme` 객체, `refineText`, `createdAt`, `groupMeta`(7.2 A5).

**`JourneyResponseDto`** (`journey/dto`). CSD 8.2 필드 그대로(v6 삭제분 없음).

| 필드 | 타입 | 비고 |
|---|---|---|
| journeyId | UUID | |
| title | String | |
| region | ParkName | |
| status | JourneyStatus | |
| durationType | DurationType | |
| transport | TransportType | |
| startDate | LocalDate | |
| items | List\<JourneyItemResponseDto\> | seqNo 순 |
| origin | JourneyEndpointDto | null 허용(API 03시트 "필수 N") |
| timing | JourneyTimingDto | null 허용 |
| segments | List\<RouteSegmentDto\> | |
| routeEstimated | boolean | 근사치 구간이 하나라도 있으면 true(7.2 A12) |
| reasonStatus | ReasonStatus | 필수. 스텁은 `DONE` |
| memo | String | |
| mapRoute | List\<GeoPointDto\> | origin 좌표 + items 좌표를 seqNo 순으로(직선 동선) |
| createdAt, updatedAt | OffsetDateTime | |

**`JourneyItemResponseDto`** (CSD 8.2): `itemId: Long`, `seqNo: int`, `placeType: PlaceType`, `placeRefId: Long`, `placeName: String`, `category: PlaceCategory`, `lat: Double`, `lng: Double`, `arrivalTime: OffsetDateTime`, `departureTime: OffsetDateTime`, `durationMin: Integer`, `travelTimeToNextMin: Integer`(마지막 항목 null), `travelEstimated: boolean`, `completed: boolean`, `recommendReason: String`(PENDING이면 null), `source: DataSource`(null 허용, AT-01), `sourceUrl: String`, `addedVia: AddedVia`. 18개.

**`JourneyEndpointDto`**: `name: String`, `point: GeoPointDto`. **`JourneyTimingDto`**: `departureTime: OffsetDateTime`, `originTravelMin: Integer`, `originTravelEstimated: boolean`, `returnTravelMin: Integer`, `returnTravelEstimated: boolean`, `returnArrivalTime: OffsetDateTime`(마지막 장소 출발 + `returnTravelMin`, 저장 안 함). **`RouteSegmentDto`**: `fromSeqNo: int`(0 = 출발지), `toSeqNo: int`, `durationMin: Integer`, `estimated: boolean`. 귀가 구간은 `segments`에 넣지 않고 `timing`으로만 표현한다(7.2 A13). **`GeoPointDto`**: 기존 `common.dto.GeoPointDto(double lat, double lng)` 재사용.

- `JourneyResponseDto.from(Journey)` 같은 엔티티 변환은 이 슬라이스에서 만들지 않는다(엔티티를 쓰지 않으므로. orchestration·journey-read가 추가).
- 이 DTO들과 `JourneyCreateRequestDto`, `JourneyController`의 매핑·상태 코드는 orchestration 슬라이스가 **그대로 재사용**한다. 바뀌는 것은 컨트롤러가 주입받는 서비스 한 줄뿐이다(4.2).

### 2.5 JRN-01 스텁 고정값

전체 값은 부록 A.3 `journey.stub.json`의 `responses.201.data`가 기준이다. 요약:

- `journeyId` `00000000-0000-4000-8000-000000000001`(고정, DB에 없음), `title` "내장산 국립공원 당일여행 (예시)", `NAEJANGSAN`, `PLANNING`, `DAY_TRIP`, `PRIVATE_CAR`, `startDate` 2026-10-17, `reasonStatus` `DONE`, `memo` null, `createdAt`·`updatedAt` `2026-10-08T09:00:00+09:00`(고정).
- 출발지 "전주시 덕진구"(35.847, 127.13) 08:00 출발 → ① 일주문~내장사 단풍길(`PARK_COURSE` 990001, `TRAIL`, 09:10~11:10) → ② 우화정(`LOCAL_POI` 990002, `SIGHTSEEING`, 11:15~11:45) → ③ 정읍 쌍화차거리(`LOCAL_POI` 990003, `FOOD`, 12:10~13:10) → 귀가 14:10. 모든 시각은 `+09:00`.
- 구간 ①→② 하나만 `estimated=true`(B-5 점선 확인용) → `routeEstimated=true`. 출처는 세 값(`PLAN_A_OFFICIAL`/`PLAN_B_PUBLIC`/`PLAN_B_TEAM`)을 하나씩, `sourceUrl`은 ①만 값이 있고 ②③은 null(배지·null 처리 확인용).
- 시간 정합성(테스트 가능): `arrival(n+1) = departure(n) + travelTimeToNextMin(n)`, `durationMin = departure - arrival`, `arrival(1) = timing.departureTime + originTravelMin`, `returnArrivalTime = departure(마지막) + returnTravelMin`, `segments[0] = (0, 1, originTravelMin, originTravelEstimated)`, `segments[k] = (k, k+1, items[k].travelTimeToNextMin, items[k].travelEstimated)`, `mapRoute = [origin.point, items 좌표...]`.
- 세션 조건(권역·날짜 등)은 반영하지 않는다. 덕유산 세션이어도 같은 응답이다(TODO-01 4.6 "고정 JourneyResponseDto", 7.2 A9).
- 좌표는 대략값(±0.01° 수준)이며 시드 데이터와 무관하다. 이 `journeyId`로 JRN-02를 호출할 수 없고(아직 매핑 없음), `placeRefId`로 PLC-02를 호출하면 `PLACE_NOT_FOUND`다.

### 2.6 오류 응답 형식과 ErrorCode 확인

형식: `{ "success": false, "data": null, "error": { "code": "...", "message": "..." } }`. `message`는 `ErrorCode.defaultMessage()`(검증 실패만 `필드명: 기본 메시지`).

| ErrorCode | HTTP | 이 슬라이스에서의 용도 | `ErrorCode.java` |
|---|---|---|---|
| `INVALID_REQUEST` | 400 | enum·형식 오류, body 없음, `sessionId` 누락 | 있음 |
| `UNAUTHORIZED` | 401 | 토큰 없음·만료·위조(필터) | 있음 |
| `FORBIDDEN` | 403 | 남의 세션(SES-03, JRN-01) | 있음 |
| `USER_NOT_FOUND` | 404 | 토큰은 유효하나 `app_user` 행 없음(SES-01) | 있음 |
| `THEME_NOT_FOUND` | 404 | `themeId`가 `theme_card`에 없음(SES-01) | 있음 |
| `SESSION_NOT_FOUND` | 404 | 세션 없음(SES-03, JRN-01) | 있음 |

**결론: `ErrorCode` 추가 불필요.**

---

## 3. ERD / 스키마

**변경 없음. 마이그레이션을 추가하지 않는다**(V20~V29 미사용). 실체는 `server/src/main/resources/db/migration/V1__init_schema_v6.sql`.

```
app_user (읽기만) ── 1 : N ── session_condition ── N : 1 ── theme_card (읽기만, ④ 소유)
                                    │ 1 : N (journey.session_id, SET NULL)
                                 journey ── 1 : N ── journey_item      (이 슬라이스는 쓰지 않음)

session_condition
  session_id           TEXT PRIMARY KEY            -- 서버가 UUID 문자열 발급
  user_id              TEXT FK app_user ON DELETE SET NULL   -- SES-01이 토큰 사용자로 채움
  theme_id             BIGINT FK theme_card ON DELETE SET NULL
  region               TEXT CHECK ('내장산','덕유산')
  purpose, companion, food_pref, departure_point, travel_style, refine_text  TEXT
  date                 DATE
  duration_type        TEXT CHECK ('당일','1박2일')
  departure_lat, departure_lng  DOUBLE PRECISION
  available_time_start, available_time_end  TIME
  transport            TEXT CHECK ('자차','대중교통')          -- v6: '단체버스' 제거
  max_walk_level       TEXT CHECK ('쉬움','보통','어려움')
  rest_level           TEXT CHECK ('보통','자주')
  created_at           TIMESTAMPTZ NOT NULL DEFAULT now()
  INDEX idx_session_condition_user_id(user_id)
  -- v6 삭제: budget, accommodation_needed, accommodation_type / group_meta 테이블
```

- CHECK 값은 converter가 enum에서 만든 값만 들어가므로 API에서 CHECK 위반이 날 경로가 없다(enum 밖 값은 2.3에서 400으로 먼저 막힌다).
- `journey`, `journey_item`: JRN-01 스텁은 **읽지도 쓰지도 않는다**. `JourneyItemResponseDto` 필드는 `journey_item` 컬럼(`item_id`, `seq_no`, `place_type`/`place_ref_id`, `place_name`, `lat`/`lng`, `category`, `arrival_time`/`departure_time`, `duration_min`, `travel_time_to_next_min`, `travel_estimated`, `is_completed`, `recommend_reason`, `source`/`source_url`, `added_via`)과, `JourneyTimingDto`·`JourneyEndpointDto`는 `journey`의 `origin_*`·`departure_time`·`*_travel_*` 컬럼과 1:1이다(orchestration이 쓸 매핑).
- **Flyway 불필요 근거:** 필요한 컬럼·FK·인덱스가 V1에 모두 있고, 엔티티 매핑(`SessionCondition`)도 이미 v6와 맞는다(S0 매핑 테스트 통과). 추가하는 것은 도메인 메서드뿐이다.

---

## 4. Repository 요구사항 · 클래스 구조

### 4.1 Repository (시그니처 초안)

새 Repository 메서드는 없다. 모두 기존 `JpaRepository` 기본 메서드다.

- `SessionConditionRepository.save(SessionCondition)` — SES-01 저장. `@Id`를 직접 할당하므로 Spring Data는 `merge`(PK 조회 1회 후 insert)로 처리한다. **반환값(관리 상태 인스턴스)을 사용**한다. `Persistable` 구현 등 최적화는 하지 않는다(YAGNI, 쿼리 1회).
- `SessionConditionRepository.findById(String sessionId)` — SES-03, JRN-01.
- `AppUserRepository.findById(String userId)` — SES-01 토큰 사용자 확인(`USER_NOT_FOUND`). `getReferenceById`는 쓰지 않는다(없는 사용자가 FK 위반 500이 되므로).
- `ThemeCardRepository.findById(Long themeId)` — SES-01 테마 확인(`THEME_NOT_FOUND`). theme 패키지(④ 소유)는 **읽기만** 하며 수정하지 않는다.
- 성능 요구: SES-01은 쿼리 3~4회(사용자·테마·merge 조회·insert), SES-03·JRN-01은 PK 조회 1회. `session.getUser().getUserId()`, `getTheme().getThemeId()`는 LAZY 프록시의 식별자라 추가 조회가 없다. 캐시 대상 아님.

### 4.2 패키지·클래스 목록 (구현 코드 없음, 시그니처와 책임만)

`server/src/main/java/com/npjourney/` 아래. 소유: TODO-01 1장 `session/`, `journey/` 모두 ②.

| 패키지 | 클래스 | 책임 · 시그니처 |
|---|---|---|
| `session/controller` | `SessionController` | `POST /api/v1/sessions` → `ResponseEntity.status(201).body(ApiResultDto.ok(service.saveForm(request)))`, `GET /api/v1/sessions/{sessionId}` → `ApiResultDto.ok(service.get(sessionId))`. 요청 변환·응답 조립만 한다 |
| `session/service` | `SessionConditionService` | 클래스 기본 `@Transactional(readOnly = true)`. 주입: `SessionConditionRepository`, `AppUserRepository`, `ThemeCardRepository`, `CurrentUserProvider`(인터페이스) |
| | | `@Transactional SessionConditionResponseDto saveForm(SessionConditionRequestDto request)` — 2.2 순서. `userId = currentUserProvider.require().userId()` |
| | | `SessionConditionResponseDto get(String sessionId)` — `from(getOwnedSession(sessionId))` |
| | | `SessionCondition getOwnedSession(String sessionId)` — `findById` → 없으면 `BusinessException(SESSION_NOT_FOUND)` → `currentUserProvider.assertOwner(소유자 userId 또는 null)` → 엔티티 반환. SES-03과 JRN-01 공용(orchestration도 재사용) |
| `session/dto` | `SessionConditionRequestDto`, `SessionConditionResponseDto` | 2.3·2.4 표 |
| `session/entity` | `SessionCondition` (**메서드 추가**) | `void applyForm(SessionConditionRequestDto form, ThemeCard theme)` — 4.4 |
| `journey/controller` | `JourneyController` | `POST /api/v1/journeys` → `ResponseEntity.status(201).body(ApiResultDto.ok(stubJourneyService.create(request.sessionId())))`. `@RequestMapping("/api/v1/journeys")` |
| `journey/service` | `StubJourneyService` | `JourneyResponseDto create(String sessionId)` — `sessionConditionService.getOwnedSession(sessionId)`로 404·403 확인 후 `StubJourneyFactory.naejangsanDayTrip()` 반환. **트랜잭션 없음**(실제 `JourneyOrchestrator.create`와 같은 위치·성격). 저장소를 주입받지 않는다 |
| | `StubJourneyFactory` | `final` 클래스, `static JourneyResponseDto naejangsanDayTrip()`. 2.5의 고정값을 상수로 조립한다. Spring 의존·상태 없음. **스텁 데이터는 이 클래스에만 있다** |
| `journey/dto` | `JourneyCreateRequestDto`, `JourneyResponseDto`, `JourneyItemResponseDto`, `JourneyEndpointDto`, `JourneyTimingDto`, `RouteSegmentDto` | 2.3·2.4 표 |

**orchestration 슬라이스로의 교체(인계):** `StubJourneyService`와 `StubJourneyFactory`를 삭제하고, `JourneyController`의 의존 필드를 `JourneyOrchestrator`로 바꾼다(`create(sessionId)` 같은 시그니처). 엔드포인트·DTO·상태 코드·계약 키는 바꾸지 않는다. 별도 인터페이스(`JourneyCreator` 등)는 두지 않는다(구현이 동시에 둘일 일이 없다, YAGNI).

### 4.3 트랜잭션 경계

| 메서드 | 트랜잭션 | 이유 |
|---|---|---|
| `saveForm` | `@Transactional`(쓰기) | 사용자·테마 확인과 insert를 하나로. 실패 시 아무것도 남지 않는다 |
| `get`, `getOwnedSession` | 클래스 기본 readOnly | DTO 변환(`from`)과 프록시 식별자 접근을 트랜잭션 안에서 끝낸다 |
| `StubJourneyService.create` | 없음 | 세션 확인은 `getOwnedSession`의 readOnly 트랜잭션이 담당. 스텁 조립은 DB와 무관. 실제 흐름(CSD 11.1 "Orchestrator.create에는 트랜잭션을 걸지 않는다")과 같은 경계 |

- `getOwnedSession`이 돌려준 엔티티는 트랜잭션 밖에서 **LAZY 연관(`user`, `theme`)에 접근하지 않는다**(ports 2.2와 같은 규칙). 식별자·스칼라 필드만 쓴다.

### 4.4 `SessionCondition.applyForm` 설계 결정

- **시그니처:** `public void applyForm(SessionConditionRequestDto form, ThemeCard theme)`. setter를 만들지 않는다.
- **동작:** 폼 14필드 중 `themeId`를 제외한 13개를 form 값으로 **그대로 덮어쓴다**(null 포함). `theme` 연관은 인자 `theme`(null 허용)으로 정한다. `departure`는 `departureLat`·`departureLng`가 **둘 다 null이면 null**, 아니면 `new GeoPoint(lat, lng)`(한쪽만 있어도 그대로 저장, 7.2 A2). `sessionId`, `user`, `travelStyle`, `restLevel`, `refineText`, `createdAt`은 건드리지 않는다.
- **전제(서비스가 보장, 엔티티는 검사하지 않음):** `theme`은 `form.themeId()`로 조회한 엔티티이거나, `themeId`가 null이면 null이다. 엔티티는 `form.themeId()`를 읽지 않는다.
- **DTO를 받는 이유:** ① CSD 6.3이 `applyForm(SessionConditionRequestDto)`로 정했다(재설계하지 않음). ② 값 13개를 인자로 받으면 같은 `String` 타입 인자 4개(`purpose`, `companion`, `foodPref`, `departurePoint`)가 이어져 순서 실수를 컴파일러가 잡지 못한다. ③ 같은 엔티티에 condition 슬라이스가 `applyExtracted(ExtractedConditionDto)`를 같은 방식으로 추가한다(CSD 6.3). ④ 별도 명령 객체(`FormValues` 등)는 요청 DTO와 1:1 복제라 타입만 늘어난다.
- **비용(감수):** `session.entity` → `session.dto`(요청 DTO), `session.dto`(응답 DTO의 `from`) → `session.entity`로 같은 기능 패키지 안에 의존 순환이 생긴다. 패키지 경계 검사 도구(ArchUnit)가 없고 ADR-0030이 CRUD 영역에서 엔티티=도메인을 허용하므로 받아들인다. 요청 DTO 필드가 바뀌면 엔티티도 바뀐다(어차피 컬럼과 1:1).
- **ports 테스트 헬퍼:** `pipeline/support/SessionConditionFixtures.withRegion(region)`은 `ReflectionTestUtils` 대신 `SessionCondition.create(id, null)` + `applyForm(region만 채운 요청 DTO, null)`로 바꿀 수 있다(QA 판단, 선택). 바꿔도 `FakeCandidateSearchTest`·`FakePlaceResolverTest`가 그대로 통과해야 한다.

### 4.5 계층 규칙

- 컨트롤러 → 서비스만 호출한다. 컨트롤러는 `CurrentUserProvider`·Repository를 주입받지 않는다.
- 서비스만 `CurrentUserProvider`(인터페이스)를 쓴다. `JwtCurrentUserProvider`, `SecurityContextHolder`, `Jwt`를 직접 참조하지 않는다(auth 8.2 #5 "서비스는 `CurrentUserProvider`만 사용하고 소유권은 `assertOwner`로 검증").
- 의존 방향: `journey.service` → `session.service`(한 방향). `session`은 `journey`를 참조하지 않는다. `session.service` → `user.repository`, `theme.repository`(읽기). `pipeline.port`·`pipeline.dto`는 참조하지 않는다.
- 엔티티는 컨트롤러 밖으로 나가지 않는다. 응답은 항상 `*ResponseDto`.
- 수정하지 않는 것: `build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig`, `auth/**`(PublicEndpoints 포함), `place/**`, `theme/**`, `record/**`, `pipeline/**`(테스트 헬퍼 `SessionConditionFixtures` 교체만 선택적으로 허용), 기존 Handoff(auth·ports).

---

## 5. 보안 / 입력 검증

### 5.1 인증·인가

- **인증:** `Authorization: Bearer {accessToken}`(auth 슬라이스의 HS256 JWT). 세 엔드포인트 모두 `authenticated`이며 **보안 설정 변경이 필요 없다**(`PublicEndpoints`에 없고 `anyRequest().authenticated()`에 걸림). 게스트·회원 토큰 모두 허용한다.
- **사용자 식별:** `CurrentUserProvider.require().userId()`(= 토큰 `sub`)만. body·query·헤더의 `userId`는 읽지 않는다.
- **인가:** SES-01은 "세션(게스트 허용)" — 토큰만 있으면 되고, 만든 세션의 소유자는 항상 토큰 사용자다. SES-03·JRN-01은 "세션·본인 소유" — 서비스가 `assertOwner(session_condition.user_id)`. 소유자가 다르거나 소유자가 NULL(사용자 삭제로 SET NULL)이면 403.
- **승격 연속성:** 게스트가 AUTH-01로 회원이 되어도 `user_id`가 같으므로 승격 전에 만든 세션에 새 토큰으로 접근된다(AC-E7).

### 5.2 민감 정보

- `departurePoint`·`departureLat/Lng`는 위치 정보, `purpose`·`companion`은 개인 상황 정보다. **요청 DTO·엔티티·응답을 로그에 남기지 않는다**(record 기본 `toString()`이 모든 값을 출력하므로 `log.info("{}", request)` 금지). 로그가 필요하면 `sessionId`만.
- 응답에 `userId`, 토큰, 다른 사용자 정보가 없다. 스텁 응답은 고정 데이터라 사용자 정보가 들어갈 경로가 없다.
- `sessionId`는 `UUID.randomUUID()`(암호학적 난수 기반 v4)로 만든다. 순번·시각 기반 ID를 쓰지 않는다.

### 5.3 입력 검증 경계

- 경계는 컨트롤러 요청 DTO다. enum·날짜·시각 형식은 Jackson 역직렬화가, `sessionId` 필수는 Bean Validation이 검사하고 모두 400 `INVALID_REQUEST`(2.3).
- 존재 검증(`themeId`, 사용자, 세션)은 서비스가 하고 404다(400이 아님).
- **넣지 않는 검증(AT-06 미결):** 위경도 범위, 위경도 짝(한쪽만 입력), `availableTimeStart < End`, 과거 날짜, 문자열 길이 상한. 결정되면 DTO에 Bean Validation을 추가한다. 남는 위험: 매우 긴 문자열 저장(TEXT 컬럼). 파일럿 규모에서 감수하고 7.4에 기록한다.
- 서비스는 검증된 DTO를 받는다고 가정한다. `IllegalArgumentException`을 입력 오류에 쓰지 않는다(`GlobalExceptionHandler`가 500으로 처리).

---

## 6. 인수 조건 (사용자 여정)

ID는 QA가 테스트 이름에 붙인다. 별도 지시가 없으면 응답은 `ApiResultDto` 형식이고, 성공은 `success=true, error=null`, 실패는 `success=false, data=null, error{code, message}`(키 집합 정확히 일치, `auth/support/ApiJson.successData`·`error` 재사용 가능). "유효 토큰"은 통합 테스트에서 USR-01(`POST /api/v1/users/guest`)로 받은 토큰이다.

### 6.0 테스트 구성

| 계층 | 도구 | 대상 |
|---|---|---|
| 단위 | JUnit5, Mockito | `SessionConditionService`(Repository 3개·`CurrentUserProvider` mock), `StubJourneyService`(`SessionConditionService` mock), `StubJourneyFactory`(값·시간 정합성), `SessionCondition.applyForm`, `SessionConditionResponseDto.from` |
| 웹 슬라이스 | `@WebMvcTest({SessionController.class, JourneyController.class})` + `@Import({SecurityConfig.class, GlobalExceptionHandler.class})` + `@MockitoBean SessionConditionService`, `@MockitoBean StubJourneyService` | 상태 코드, 래퍼·키 집합, 400(enum·형식·body 없음·`sessionId` 누락), 401(실제 `SecurityConfig`), 서비스 예외 → 403·404 변환. 토큰은 `JwtTestSupport.validToken(...)`(테스트 secret으로 실제 디코더 통과) |
| 통합 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Import(TestcontainersConfiguration.class)`(PostgreSQL 16, 실제 Flyway·SecurityConfig) | USR-01 토큰으로 전체 흐름, DB 행 확인, 소유권 403, 계약 JSON 비교, JRN-01 미저장 |

- **`CurrentUserProvider` `@MockitoBean`은 웹 슬라이스에 필요 없다.** 이 설계에서 컨트롤러는 `CurrentUserProvider`에 의존하지 않고 서비스(mock)만 호출하므로, 403·404는 서비스 mock이 `BusinessException`을 던지게 해서 확인한다. 넣어도 해는 없다. `CurrentUserProvider` mock은 **서비스 단위 테스트**에서 쓴다(`require()` 반환값 지정, `assertOwner`가 `FORBIDDEN`을 던지게 지정).
- **`@ActiveProfiles("fake")`는 붙이지 않는다.** 확인 결과 `server/src/main/java`에서 `pipeline.port`를 참조하는 것은 포트 인터페이스와 `pipeline/fake`뿐이고, 포트를 주입받는 빈이 없다. 이 슬라이스도 포트를 주입받지 않는다. 따라서 `fake` 없이 컨텍스트가 뜬다(기존 auth 통합 테스트와 같은 조건). orchestration이 포트 주입 빈을 추가하면 그때 모든 `@SpringBootTest`에 프로필이 필요해진다(7.4 #3).
- 통합 테스트 지원 클래스는 `session/integration/`에 새로 둔다(`AuthIntegrationTestSupport`는 package-private이라 상속할 수 없다). `auth/support/ApiJson`·`JwtTestSupport`는 public이라 재사용한다. 테마 픽스처는 `ThemeCardRepository.save(ThemeCard.create("단풍 테마", ParkName.NAEJANGSAN, null, null, null, 0))`(테스트 소스에서만 쓰기).
- 테스트 격리: `@Transactional` 롤백에 의존하지 않고 테스트마다 USR-01로 새 사용자를 만든다. DB 확인은 `JdbcTemplate`으로 `session_id` 조건을 걸어 조회한다.
- 커버리지: `session/service`, `session/controller`, `session/entity`, `journey/service`, `journey/controller`는 제외 목록에 없어 라인·분기 80%를 충족해야 한다(`**/dto/**`는 제외). `applyForm`의 `departure` 분기(둘 다 null / 하나 이상 값), 서비스의 `themeId` null/있음/없는 테마, 소유자 null 분기를 단위 테스트로 덮는다.
- 계약 JSON은 S1 직후 오케스트레이터가 부록 A 내용으로 `docs/contracts/`에 저장한다. 테스트는 `ApiJson.contract("journey.stub.json")` 등으로 읽는다(작업 디렉터리 `server/`).

### 6.1 인수 조건 목록

**A. 사용자로서, 나는 조건 입력 폼(D-3)을 저장하길 원한다. (SES-01) 그 이유는 다음 화면(D-4)과 일정 생성이 내 조건을 쓰기 위해서다.**

- AC-A1 (정상) Given USR-01 게스트 토큰과 테마 1건, When 계약 `session.create.json`의 request body(`themeId`는 만든 테마 ID로 바꿈)로 `POST /api/v1/sessions`, Then 201, `data` 키 집합이 계약 `/responses/201/data`와 정확히 같고(17개), `sessionId`를 뺀 모든 값이 계약 값(themeId는 바꾼 값)과 같으며, `travelStyle`·`restLevel`은 null 키로 존재한다.
- AC-A2 (정상, ID) Then `sessionId`는 UUID 형식(`UUID.fromString` 성공)이고, 두 번 호출하면 서로 다른 `sessionId`가 나온다(멱등 아님, 행 2개).
- AC-A3 (정상, DB) Then `session_condition`에서 그 `session_id` 행의 `user_id`가 토큰 `sub`, `region`='내장산', `transport`='자차', `duration_type`='당일', `max_walk_level`='보통', `available_time_start`=08:00, `departure_lat`=35.847, `theme_id`=만든 테마 ID, `travel_style`·`rest_level`·`refine_text`가 NULL이다.
- AC-A4 (정상, 회원) 회원 토큰으로도 201이고 소유자는 그 회원의 `userId`다.
- AC-A5 (정상, themeId 없음) `themeId`를 생략하거나 null로 보내면 201, `data.themeId=null`, DB `theme_id` NULL. 테마 조회를 하지 않는다(서비스 단위: `ThemeCardRepository`와 상호작용 없음).
- AC-A6 (정상, 시각 형식) 응답의 `availableTimeStart`/`End`는 `"08:00"`처럼 `HH:mm`이다(`"08:00:00"` 아님). `date`는 `"2026-10-17"`.

**B. 사용자로서, 나는 잘못된 값을 보내면 무엇이 잘못됐는지 400으로 알기 원한다. 그 이유는 폼을 고쳐 다시 보내기 위해서다. (SES-01 검증)**

- AC-B1 (에러, enum 허용값 밖, 필수) `region`이 `"JIRISAN"`, `"naejangsan"`(소문자), `"내장산"`(DB 값) 중 하나이면 400 `INVALID_REQUEST`, 메시지 "요청 값이 올바르지 않습니다."(입력값 미포함). `durationType`=`"TWO_NIGHTS"`, `transport`=`"GROUP_BUS"`(v6 삭제값), `maxWalkLevel`=`"EXTREME"`도 각각 400(파라미터 테스트). 실패한 요청은 `session_condition` 행을 만들지 않는다.
- AC-B2 (에러, 형식) `date`=`"2026-13-01"`·`"2026/10/17"`, `availableTimeStart`=`"25:00"`·`"9:00"`·`"09:00:00"`, `departureLat`=`"abc"`, `themeId`=`"abc"` → 각각 400 `INVALID_REQUEST`.
- AC-B3 (에러, body) body 없음 → 400 `INVALID_REQUEST`. 깨진 JSON `{` → 400. `Content-Type: text/plain` → 415 `UNSUPPORTED_MEDIA_TYPE`.
- AC-B4 (엣지, 빈 body, 필수) `{}`(모든 필드 null) → 201. `sessionId`만 값이 있고 나머지 16개 키는 모두 null로 존재한다. DB 행은 `user_id`만 채워지고 폼 컬럼은 모두 NULL이다.
- AC-B5 (엣지, AT-06 미검증) `departureLat`=999.0, `departureLng`=-999.0, `availableTimeStart`="18:00"·`End`="08:00", `date`="2000-01-01", `departureLat`만 있고 `departureLng` 없음 → 모두 201이며 값이 그대로 저장·반환된다(검증을 넣지 않았음을 고정하는 회귀 테스트. AT-06 결정 시 기대값을 바꾼다).
- AC-B6 (엣지, 알 수 없는 필드) body에 `"userId": "<다른 사용자 ID>"`, `"budget": 50000`, `"accommodationNeeded": true`, `"groupMeta": {}`를 함께 보내면 201이고, 세션 소유자는 **토큰 사용자**다(body의 `userId` 무시). 응답에 이 키들이 없다.

**C. 사용자로서, 나는 없는 테마나 사라진 계정으로는 세션이 만들어지지 않길 원한다. (SES-01 존재 확인)**

- AC-C1 (에러, themeId 없음, 필수) 유효 토큰 + DB에 없는 `themeId`(예: `Long.MAX_VALUE`) → 404 `THEME_NOT_FOUND`, 메시지 "테마를 찾을 수 없습니다.", `session_condition` 행 미생성.
- AC-C2 (에러, USER_NOT_FOUND, 필수) 서명은 유효하지만 DB에 없는 `sub`의 토큰(`JwtTestSupport.validToken(새 UUID, true)`) → 404 `USER_NOT_FOUND`, 행 미생성.
- AC-C3 (순서) 없는 사용자 + 없는 테마를 동시에 → `USER_NOT_FOUND`(사용자 확인이 먼저, 2.2). 없는 사용자 + enum 오류 → 400(형식 검증이 먼저).
- AC-C4 (서비스 단위) 사용자·테마 확인 실패 시 `SessionConditionRepository.save`가 호출되지 않는다.

**D. 사용자로서, 나는 저장한 조건을 다시 불러오길 원한다. (SES-03) 그 이유는 폼을 이어 쓰거나 일정 화면에서 원 조건을 확인하기 위해서다.**

- AC-D1 (정상, 필수) SES-01로 만든 세션을 같은 토큰으로 `GET /api/v1/sessions/{sessionId}` → 200, `data`가 SES-01 응답 `data`와 **모든 필드 값이 같다**(왕복 일치: 좌표 double, `HH:mm`, enum 포함). 키 집합은 계약 `session.get.json` `/responses/200/data`와 같다.
- AC-D2 (정상, 빈 세션) `{}`로 만든 세션 조회 → 200, `sessionId` 외 모든 값 null.
- AC-D3 (에러, 세션 없음, 필수) 존재하지 않는 `sessionId`(새 UUID, 또는 `not-a-uuid` 같은 임의 문자열) → 404 `SESSION_NOT_FOUND`.
- AC-D4 (에러, 남의 세션, 필수) 사용자 A가 만든 세션을 사용자 B(별도 USR-01) 토큰으로 조회 → 403 `FORBIDDEN`, 메시지 "접근 권한이 없습니다.", `data=null`(A의 조건 값이 본문에 없다). A 토큰으로는 200.
- AC-D5 (에러, 소유자 NULL) `user_id`가 NULL인 세션(테스트가 `JdbcTemplate`으로 직접 insert)을 아무 유효 토큰으로 조회 → 403 `FORBIDDEN`.
- AC-D6 (서비스 단위) 순서: `findById`가 비면 `assertOwner`를 호출하지 않고 `SESSION_NOT_FOUND`. 있으면 `assertOwner(소유자 userId)`를 정확히 1회 호출하고, 그 mock이 `FORBIDDEN`을 던지면 DTO를 만들지 않고 그대로 전파.

**E. 운영자로서, 나는 토큰 없이는 조건을 저장·조회할 수 없길 원한다. (SES-01·SES-03·JRN-01 공통) 그 이유는 다른 사람의 조건을 보거나 대신 만들 수 없게 하기 위해서다.**

- AC-E1 (에러, 토큰 없음, 필수) 토큰 없이 `POST /sessions`, `GET /sessions/{id}`, `POST /journeys` → 각각 401 `UNAUTHORIZED`, JSON 본문, `WWW-Authenticate: Bearer` 헤더. SES-01은 유효한 body여도 401이고 행을 만들지 않는다.
- AC-E2 (에러) 만료·위조 토큰(`JwtTestSupport.expiredAndInvalidTokens()`)으로 세 경로 → 401.
- AC-E3 (사칭 방지) `X-User-Id: <A의 userId>` 헤더만 보내면 401. B 토큰 + `X-User-Id: <A>`로 A의 세션 조회 → 403(헤더 무시).
- AC-E4 (엣지, 401 우선) 토큰 없음 + 잘못된 body(enum 오류, `sessionId` 누락) → 400이 아니라 401.
- AC-E5 (웹 슬라이스) 토큰 없이 호출하면 서비스 mock과 상호작용이 없다(`verifyNoInteractions`).
- AC-E6 (보안) 성공·실패 모든 응답 본문에 토큰 문자열, 다른 사용자의 `userId`, 스택트레이스가 없다.
- AC-E7 (승격 연속성) 게스트 토큰으로 세션 생성 → 그 토큰으로 AUTH-01 승격 → 새 회원 토큰으로 SES-03 200, JRN-01 201.

**F. 사용자로서, 나는 조건 확정 후 일정 화면(B-1)이 바로 뜨길 원한다. (JRN-01 스텁) 그 이유는 2주차에 화면 흐름을 끝까지 연결하기 위해서다.**

- AC-F1 (정상, 필수) 유효 토큰 + 본인 세션 `sessionId`로 `POST /api/v1/journeys` → 201, `data`가 계약 `journey.stub.json`의 `/responses/201/data`와 **JSON 값까지 전부 같다**(`JsonNode` 동등 비교. 시각 문자열 `+09:00` 포함).
- AC-F2 (계약 키, 필수) 키 집합이 계약과 정확히 같다: `data`(17개), `items[*]`(18개), `origin`(`name`,`point`), `origin.point`·`mapRoute[*]`(`lat`,`lng`), `timing`(6개), `segments[*]`(4개). `memo`, `items[1].sourceUrl`, `items[2].travelTimeToNextMin`은 null 값 키로 존재한다.
- AC-F3 (정상, 값 규칙) `reasonStatus="DONE"`, 모든 `recommendReason`이 비어 있지 않음, `items` 3개, `seqNo`=1,2,3, `status="PLANNING"`, `addedVia="INITIAL"`, `completed=false`.
- AC-F4 (정합성, `StubJourneyFactory` 단위) 2.5의 시간 정합성 식이 모두 성립한다. `mapRoute.size() == items.size() + 1`, `mapRoute[0] == origin.point`, `segments.size() == items.size()`, `routeEstimated == (originTravelEstimated || returnTravelEstimated || 어떤 item.travelEstimated)`. 두 번 호출한 결과가 `equals`(결정론).
- AC-F5 (DB 미저장, 필수) 호출 전후로 `select count(*) from journey`와 `journey_item` 행 수가 같고, `select count(*) from journey where session_id = ?`가 0이다. `session_condition` 행도 바뀌지 않는다.
- AC-F6 (엣지, 빈 세션) 모든 필드가 null인 세션(`{}`로 생성)으로도 201이고 같은 고정 `data`다(API JRN-01 "최소 조건이 비어 있어도 에러가 아님"). `DEOGYUSAN` 세션도 같은 내장산 `data`다(스텁은 조건을 반영하지 않음).
- AC-F7 (에러, sessionId 누락) body `{}`, `{"sessionId": null}`, `{"sessionId": ""}`, `{"sessionId": "   "}`, body 없음 → 400 `INVALID_REQUEST`. body가 있는 경우 메시지에 `sessionId`가 들어 있다. 서비스 mock과 상호작용 없음.
- AC-F8 (에러, 세션 없음, 필수) 없는 `sessionId` → 404 `SESSION_NOT_FOUND`, `journey` 행 미생성.
- AC-F9 (에러, 남의 세션, 필수) 사용자 B 토큰 + A의 `sessionId` → 403 `FORBIDDEN`, `data=null`(스텁 일정이 본문에 없다). 소유자가 NULL인 세션도 403.
- AC-F10 (서비스 단위) `StubJourneyService.create`는 `getOwnedSession(sessionId)`를 정확히 1회 호출하고, 그것이 `BusinessException`(404·403)을 던지면 팩토리 결과를 반환하지 않고 전파한다. `StubJourneyService`는 Repository를 주입받지 않는다(생성자 인자가 `SessionConditionService` 하나).

**G. 개발자로서, 나는 `SessionCondition`에 폼 값을 도메인 메서드로만 넣길 원한다. (applyForm) 그 이유는 setter 없이 상태 변경 지점을 한 곳으로 모으기 위해서다.**

- AC-G1 (정상) 14필드를 모두 채운 DTO + 테마 엔티티로 `applyForm` → 각 getter가 DTO 값과 같고(`getDeparture()`의 lat·lng 포함) `getTheme()`이 인자 테마다. `getSessionId()`·`getUser()`는 `create` 때 값 그대로다.
- AC-G2 (엣지, 좌표) lat·lng 둘 다 null → `getDeparture()==null`. lat만 값 → `GeoPoint(lat, null)`.
- AC-G3 (엣지, 보완 값 보존) `travelStyle`·`restLevel`·`refineText`가 이미 있는 엔티티(리플렉션으로 준비)에 `applyForm`해도 세 값이 바뀌지 않는다.
- AC-G4 (엣지, null 덮어쓰기) 값이 있던 필드에 null인 DTO로 `applyForm`하면 null이 된다(폼 전체 반영).
- AC-G5 (구조) `SessionCondition`에 public setter가 없다(`set`으로 시작하는 public 메서드 0개, 리플렉션 검사).
- AC-G6 (회귀) ports 테스트(`com.npjourney.pipeline.*`)가 계속 통과한다. `SessionConditionFixtures`를 `applyForm`으로 바꿨다면 `withRegion(null)`이 region null 조건을 만든다.

**H. 프론트엔드(①)로서, 나는 서버 응답이 계약 JSON과 같길 원한다. 그 이유는 MSW 목업을 그대로 쓰다가 실제 서버로 바꿔도 화면이 깨지지 않게 하기 위해서다.**

- AC-H1 (필수) 모든 성공 응답의 최상위 키는 정확히 `success`, `data`, `error`이고 `error=null`이다. 모든 실패 응답은 `success=false`, `data=null`, `error`의 키가 정확히 `code`, `message`다.
- AC-H2 (필수) 성공 응답의 `data` 키 집합이 계약 파일과 같다: SES-01 ↔ `session.create.json` `/responses/201/data`, SES-03 ↔ `session.get.json` `/responses/200/data`, JRN-01 ↔ `journey.stub.json` `/responses/201/data`(중첩 객체 포함, AC-F2).
- AC-H3 실패 응답의 `error.code`가 계약 파일의 같은 상태 코드 항목과 같다: `session.create.json` 400·401·404(`userNotFound`, `themeNotFound`), `session.get.json` 401·403·404, `journey.stub.json` 400·401·403·404. 기본 메시지를 쓰는 경우(400 enum 오류, 401, 403, 404) `message`까지 같다.
- AC-H4 계약 파일 3개는 JSON으로 파싱되고, `request.body`의 필드 이름이 요청 DTO 레코드 구성요소 이름과 같다(SES-01 14개, JRN-01 1개).

---

## 7. 근거 및 가정

### 7.1 조사 결과 (Research & Reuse)

- 프로젝트 내부(재사용): `SessionCondition`(v6 매핑 완료, `create(sessionId, user)`만 있음), `SessionConditionRepository`, `AppUserRepository`, `ThemeCardRepository`(`JpaRepository<ThemeCard, Long>`), `CurrentUserProvider`/`JwtCurrentUserProvider`(`assertOwner`는 `!require().userId().equals(owner)`이면 `FORBIDDEN` — owner null이면 403), `ApiResultDto`, `GeoPointDto(double, double)`, `ErrorCode`(필요한 6개 모두 등록됨), `GlobalExceptionHandler`(`HttpMessageNotReadableException` → `handleExceptionInternal` → 400 `INVALID_REQUEST` 기본 메시지, 코드로 확인), 테스트 도우미 `auth/support/{ApiJson, JwtTestSupport}`(public), `TestcontainersConfiguration`. enum 상수는 v6 코드와 대조했다(`TransportType` 2값, `GROUP_BUS` 없음). enum에 `@JsonValue`가 없어 JSON은 상수 이름이다.
- 보안 설정: `PublicEndpoints.PERMIT_ALL`에 `/sessions`, `/journeys`가 없어 `authenticated`. 변경 불필요.
- 포트 주입 여부: `grep pipeline.port server/src/main/java` → 포트 인터페이스와 `pipeline/fake`만. 포트를 주입받는 빈이 없어 `@ActiveProfiles("fake")` 불필요(6.0).
- 빌드: Spring Boot 4.1.1(Jackson 3, `tools.jackson.*`; 어노테이션은 `com.fasterxml.jackson.annotation`), JaCoCo 제외 `**/dto/**`·`**/common/config/**`·`**/pipeline/fake/**`. 새 라이브러리 없음.
- 로컬 Gradle 캐시의 `spring-boot-jackson-4.1.1.jar` 자동 구성 클래스에서 `FAIL_ON_UNKNOWN_PROPERTIES`, `WRITE_DATES_AS_TIMESTAMPS` 참조를 확인했다. Boot가 이 둘을 비활성화한다는 것은 **이전 버전의 동작에 근거한 가정**이며 AC-B6·AC-A6·AC-F1이 확인한다(확인용으로 jar 일부를 사용자 임시 폴더에 풀었다. 프로젝트 파일은 건드리지 않았다).
- **웹·공식 문서, `gh search`는 사용하지 않았다.** 다음은 일반 지식에 근거한 **가정**이고 구현 단계 테스트가 확인한다: ① Jackson 3에서 `@JsonFormat(pattern = "HH:mm")`이 record 구성요소에 적용되고 역직렬화도 그 패턴으로 엄격히 검사한다(AC-B2·A6), ② `OffsetDateTime`은 `spring.jackson.time-zone`이 없으면 값의 오프셋(`+09:00`)을 유지해 직렬화된다(AC-F1), ③ Hibernate LAZY 프록시의 식별자 getter는 프록시를 초기화하지 않는다(성능 가정일 뿐 정확성에는 영향 없음), ④ 할당 ID 엔티티의 `save`는 `merge`로 동작한다.
- 계획 문서(`TODO-01`)·slice-catalog에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견하지 못했다.

### 7.2 채택한 가정·결정

| # | 가정·결정 | 이유 |
|---|---|---|
| A1 | SES-01 요청 14필드는 **모두 선택**(필수 없음). `{}`도 201 | API 03시트 전부 "필수 N", 유일한 필수였던 `accommodationNeeded`는 v6 삭제. 게스트 진입 단계에서 대부분 NULL 허용(CSD 6.3). AT-06 "확정된 항목만 검증" |
| A2 | 좌표 범위·짝, 시간 순서, 과거 날짜, 길이 상한 검증 없음. lat만 있으면 `GeoPoint(lat, null)`로 저장 | AT-06 미결, 오케스트레이터 확정 요구. 회귀 테스트 AC-B5로 현재 동작을 고정 |
| A3 | 정의되지 않은 JSON 필드는 무시(`userId`, `budget` 등) | v1.2 형식 클라이언트 호환, auth 2.6 "body의 userId는 쓰지 않는다". Boot 기본값 의존, 실패 시 DTO에 `@JsonIgnoreProperties` |
| A4 | `availableTimeStart/End`는 입·출력 모두 `HH:mm` 엄격(`@JsonFormat`) | 01시트 "하루 중 시각 LocalTime(HH:mm)". Jackson 기본 출력은 `HH:mm:ss`라 계약과 어긋난다 |
| A5 | 응답에 `userId`·`createdAt`·`refineText`·`groupMeta` 없음(17개) | CSD 8.1 응답 = sessionId + 요청 필드 + travelStyle·restLevel(+groupMeta). v6로 요청의 `userId`·`groupMeta`가 빠졌다. `createdAt`은 CSD 8.1·API 03시트 어디에도 없다 |
| A6 | SES-01 확인 순서: 형식(400) → 사용자(404) → 테마(404) | 신원 확인이 먼저. 사용자 없음은 클라이언트가 USR-01부터 재시작해야 하는 더 근본적인 오류(05시트 처리 가이드) |
| A7 | 서비스가 `CurrentUserProvider`를 주입받아 `require()`·`assertOwner`를 호출. 서비스 시그니처는 CSD 9.2 그대로(`saveForm(request)`, `get(sessionId)`) | auth 8.2 #5 "서비스는 CurrentUserProvider만 사용". 소유권 로직을 서비스 한 곳에 둔다. 비동기 스레드에서는 쓰지 않는다(auth A13, 이 슬라이스에는 비동기 없음) |
| A8 | 존재(404) → 소유권(403) 순서. 소유자 NULL 세션은 403 | auth 5.1 "남의 리소스는 404로 숨기지 않는다". UUID라 존재 여부 노출 위험이 낮다. `assertOwner(null)`의 기존 동작 |
| A9 | JRN-01 스텁은 세션 값을 반영하지 않는 완전 고정값(journeyId·itemId·createdAt 포함) | TODO-01 4.6 "고정 JourneyResponseDto". 계약 JSON과 값까지 비교할 수 있어 ①의 MSW와 정확히 같아진다. 실제 값은 orchestration이 만든다 |
| A10 | 스텁 `placeRefId`는 990001~990003, `itemId` 1~3, `journeyId` `00000000-0000-4000-8000-000000000001` | DB·시드·Fake(9000xx)와 구분되고 스텁임이 눈에 띈다 |
| A11 | 스텁 생성은 `StubJourneyFactory`(정적, 순수)에, 세션 확인은 `StubJourneyService`(트랜잭션 없음)에. 인터페이스 없음 | 오케스트레이터 지시(한 클래스로 격리). 교체 시 두 클래스 삭제 + 컨트롤러 의존 한 줄 변경(4.2) |
| A12 | `routeEstimated` = `originTravelEstimated` ∨ `returnTravelEstimated` ∨ 어떤 `item.travelEstimated` | CSD 8.2에 필드만 있고 정의가 없다. JRN-02 설명 "routeEstimated 또는 segment.estimated=true면 점선"과 모순되지 않는 가장 단순한 정의. orchestration이 같은 정의를 쓰도록 인계 |
| A13 | `segments`는 출발지→첫 장소와 장소 간 구간만(n개). 귀가 구간은 `timing.returnTravel*`로만 | `RouteSegmentDto`는 `fromSeqNo=0`(출발지)만 정의하고 귀가지 번호가 없다. `mapRoute`도 origin+items만 잇는다(01시트 지도 행) |
| A14 | `applyForm(SessionConditionRequestDto, ThemeCard)` — DTO를 받는다 | 4.4. CSD 6.3, 인자 순서 실수 방지. 같은 패키지 내 entity↔dto 순환을 감수 |
| A15 | `applyForm`은 폼 13필드를 null 포함 전체 덮어쓰고 보완 값은 보존 | SES-01은 생성 시에만 호출. 보완 값은 D-4(SES-02) 소관이며 폼 재저장이 지우면 안 된다 |
| A16 | SES-01은 호출마다 새 세션(갱신 API 없음) | API에 세션 수정 API가 없다. 폼 재작성은 새 세션으로 처리 |
| A17 | `@ActiveProfiles("fake")` 없음 | 7.1 확인. YAGNI |

### 7.3 문서 간 충돌과 해소

| # | 충돌 | 채택 | 근거 |
|---|---|---|---|
| C1 | CSD 8.1·API SES-01 요청에 `userId`, `budget`, `accommodationNeeded`, `accommodationType`, `groupMeta` ↔ v6(D2)·D3 | 모두 삭제, 14필드 | v6 결정 우선. `userId`는 토큰(D3) |
| C2 | CSD 8.1 응답 `groupMeta: GroupMetaResponseDto` ↔ v6 `group_meta` 삭제 | 삭제 | D2 |
| C3 | API SES-01 벨리데이션 "transport: 3값 중 하나", 04시트 `GROUP_BUS` ↔ v6 코드 2값 | 2값 | D2, 코드 |
| C4 | API SES-01 주요 에러코드 `INVALID_REQUEST`만, `THEME_NOT_FOUND`는 05시트 "보완 제안" ↔ TODO-01 4.6 "themeId 존재 확인", 오케스트레이터 확정 요구 | 400·401·404(`USER_NOT_FOUND`, `THEME_NOT_FOUND`) 추가. `THEME_NOT_FOUND`는 `ErrorCode.java`에 이미 있음 | v6 결정·최신 지시 우선 |
| C5 | 01시트 "세션 ID 발급 주체 — 가정(검토 필요)" ↔ TODO-01 4.6 "서버가 sessionId(UUID)를 발급" | 서버 발급 확정 | TODO-01이 최신 |
| C6 | CSD 6.3 `user` "NULL 허용(게스트)" ↔ D3(게스트도 `app_user` 행과 토큰이 있음) | SES-01은 항상 토큰 사용자로 채운다. NULL은 사용자 삭제(SET NULL) 후에만 생기며 403 | D3 |
| C7 | API SES-03 "session_condition + group_meta 조회" ↔ v6 | `session_condition`만 | D2 |
| C8 | API JRN-01 "reasonStatus=PENDING으로 응답" ↔ TODO-01 4.6 스텁 "reasonStatus=DONE" | 스텁은 DONE. 계약 `description`에 실제 흐름은 PENDING이 올 수 있음을 적었다 | 최신 지시. ①은 두 경우를 모두 처리해야 한다(8.2 #3) |
| C9 | CSD 9.1 `JourneyController → JourneyOrchestrator.create` ↔ 2주차 스텁 | 임시로 `StubJourneyService`. 3주차 교체 | TODO-01 4.6·4.10 |
| C10 | CSD 9.1 `/api/sessions` ↔ API `/api/v1/sessions` | `/api/v1` | AT-18 해소 |
| C11 | API 05시트 `UNAUTHORIZED`/`FORBIDDEN` "보완 제안" ↔ D3·auth 머지 | 확정 | D3 |
| C12 | 01시트 "하루 중 시각 HH:mm" ↔ Jackson 기본 `LocalTime` 출력 `HH:mm:ss` | `@JsonFormat("HH:mm")` | 문서 규약 우선(A4) |
| C13 | TODO-01 4.6 "계약 JSON(AUTH, SES-01, JRN-01/02)" ↔ 오케스트레이터 범위(계약 3개) | JRN-02 계약은 만들지 않음 | 지시된 범위. JRN-02는 journey-read 슬라이스 |
| C14 | ports 2.2 등에서 쓴 이름 `SessionService` ↔ CSD 9.2 `SessionConditionService` | `SessionConditionService` | CSD가 클래스 이름의 기준. ports의 호출자 이름은 설명용이라 계약 변경 아님 |

### 7.4 미해결 사항 (범위를 바꾸지 않아 가정으로 진행, 결정 필요)

1. **AT-06 입력 검증:** 좌표 범위·짝, 시간 순서, 문자열 길이 상한이 없다. 결정되면 DTO에 Bean Validation을 추가하고 AC-B5 기대값을 바꾼다.
2. **스텁과 실제 흐름의 차이:** 스텁은 덕유산 세션에도 내장산 일정을 준다. 2주차 시연에서 혼란이 없게 ①에 알린다. 3주차 교체 후 `reasonStatus=PENDING`·`recommendReason=null`·`origin`/`timing` null 가능 응답을 ①이 처리해야 한다.
3. **`fake` 프로필:** orchestration이 포트를 주입받는 빈을 추가하면 기존 `@SpringBootTest`(auth·session 통합, `contextLoads`) 전부가 `fake` 없이 기동하지 못한다. 그 슬라이스가 `src/test/resources/config/application.yml`의 `spring.profiles.active: fake` 또는 각 테스트의 `@ActiveProfiles("fake")`로 처리해야 한다(통합 요청 8.2 #5).
4. **`travelStyle`·`restLevel` 칩 코드 매핑:** condition 슬라이스(SES-02)에서 ①과 정한다. 이 슬라이스 응답에서는 항상 null.
5. **세션 만료:** API SES-03 설명은 "AT-15, 게스트 세션 유지기간 미확정"이라 적었지만 TBD 표에서 그 주제는 AT-14다(AT-15는 UNAVAILABLE 재계획 UI). 세션 유지기간·삭제 정책이 없어 현재는 영구 보관한다. 문서 번호 정정은 8.2 #4에 포함한다.

범위를 바꿀 정도의 충돌은 발견하지 못했다. **정지 요청 없음.**

---

## 8. 통합 요청 (핫스팟·다른 소유 영역이라 이 슬라이스가 직접 수정하지 않는 것)

### 8.1 필요 없음 (확인 결과)

| 대상 | 결론 |
|---|---|
| `common/exception/ErrorCode.java` | 추가 불필요(2.6) |
| `common/config/SecurityConfig.java`, `auth/security/PublicEndpoints.java` | 변경 불필요. 세 경로 모두 `authenticated` |
| `application*.yml` | 변경 불필요(Jackson 기본값 의존, 실패 시 DTO 어노테이션으로 해결) |
| `build.gradle` | 변경 불필요(의존성·JaCoCo 제외 목록 그대로) |
| Flyway `V1__*`, V20~V29 | 추가 불필요(3장) |

### 8.2 필요한 변경

| # | 대상 | 변경 내용 | 담당 | 시점 |
|---|---|---|---|---|
| 1 | `docs/contracts/session.create.json`, `session.get.json`, `journey.stub.json` | 부록 A의 내용 그대로 저장 | 오케스트레이터 | S1 직후(S3 테스트가 읽음) |
| 2 | `server/src/test/java/com/npjourney/pipeline/support/SessionConditionFixtures.java` | (선택) 리플렉션 대신 `applyForm` 사용(4.4). ports 테스트 회귀 확인 | QA | S3 이후 |
| 3 | ① 프론트(MSW `web/src/mocks/handlers.js`) | 계약 JSON 3개 반영. `ApiResultDto` 래퍼, `sessionId` UUID, `seqNo`, `arrivalTime`, `HH:mm`. body에 `userId`를 넣지 않고 `Authorization: Bearer`를 붙인다. JRN-01 응답의 `reasonStatus` PENDING/DONE/FAILED 모두 처리 | ① | 계약 저장 직후 |
| 4 | `docs/api/api설계문서.md` | SES-01 요청 DTO를 v6 14필드로(`userId`·예산·숙박·단체 삭제), 벨리데이션 transport 2값, 에러코드에 401·404 `USER_NOT_FOUND`·`THEME_NOT_FOUND`, 01시트 "세션 ID 발급 주체"를 확정으로, SES-03 사용 테이블에서 `group_meta` 삭제, 03시트 `SessionConditionRequestDto` 행(budget·accommodationNeeded·groupMeta) 삭제, `routeEstimated` 정의(A12)와 귀가 구간 표현(A13) 추가, SES-03 설명의 "AT-15"를 "AT-14"로 정정 | 문서 PR(서버 PR과 분리) | 통합 |
| 5 | orchestration 슬라이스 인계 | ① `StubJourneyService`·`StubJourneyFactory` 삭제, `JourneyController` 의존을 `JourneyOrchestrator`로 교체(4.2). ② 세션 확인은 `SessionConditionService.getOwnedSession` 재사용(반환 엔티티의 LAZY 연관 접근 금지). ③ `routeEstimated`·`segments` 정의(A12·A13) 유지. ④ 포트 주입 빈 추가 시 모든 `@SpringBootTest`에 `fake` 프로필(7.4 #3). ⑤ `journey.stub.json`을 실제 값 계약(`journey.create.json` 등)으로 대체할지 ①과 합의 | orchestration | 3주차 |
| 6 | `docs/architecture/CSD_클래스설계서v3.md` | 8.1 `SessionConditionRequestDto`/`ResponseDto` v6 필드, 6.3 `applyForm(SessionConditionRequestDto, ThemeCard)` 시그니처, `getOwnedSession` 추가 | 문서 PR | 통합 |
| 7 | `docs/progress/TODO-01-백엔드코어.plan.md` 4.6 | 완료 체크 시 "계약 JSON: AUTH, SES-01, SES-03, JRN-01 스텁(JRN-02는 journey-read)"으로 범위 기록 | 오케스트레이터 | 머지 시 |

---

## 9. 작업 분배 · 검증 명령

### 9.1 단계별 산출물 (제안)

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A) | 구현 | `session/{controller,service,dto}`, `journey/{controller,service,dto}` 뼈대: DTO 전부(필드·`@JsonFormat`·`@NotBlank`·`List.copyOf`), 컨트롤러 매핑, 서비스·`StubJourneyFactory` 메서드 시그니처(본문 `UnsupportedOperationException`) | `compileJava` 성공 |
| S2 (Impl B) | 구현 | `SessionCondition.applyForm` 시그니처(본문 `UnsupportedOperationException`) | `compileJava` 성공 |
| S3 (QA RED) | QA | 6장 AC 테스트(단위·웹 슬라이스·통합), 통합 지원 클래스 | `compileTestJava` 성공, 행동 테스트가 assertion/UOE로 실패. 이미 통과해야 하는 것: AC-E1~E4(보안 필터), AC-B1~B3(Jackson·핸들러), AC-G5 |
| S4 (Impl B) | 구현 | `applyForm` 본문 | AC-G GREEN |
| S5 (Impl A) | 구현 | 서비스·팩토리 본문 | 전체 AC GREEN, `check` 통과(커버리지 80%) |

### 9.2 검증 명령 (`server/`에서 실행, PowerShell은 `.\gradlew.bat`)

```
./gradlew compileJava compileTestJava
./gradlew test --tests "com.npjourney.session.*" --tests "com.npjourney.journey.*"   # 통합 테스트는 Docker 필요
./gradlew test --tests "com.npjourney.pipeline.*"                                   # ports 회귀(Docker 불필요)
./gradlew check                                                                     # 전체 + jacocoTestCoverageVerification
```

### 9.3 리뷰 체크리스트

- [ ] 요청 DTO에 `userId`·`budget`·`accommodation*`·`groupMeta`가 없다. 서버 어디에서도 body·헤더의 `userId`를 읽지 않는다.
- [ ] 서비스만 `CurrentUserProvider`를 쓰고, `JwtCurrentUserProvider`·`SecurityContextHolder`를 직접 참조하지 않는다.
- [ ] `SessionCondition`에 setter가 없고 상태 변경은 `applyForm`뿐이다.
- [ ] 스텁 데이터가 `StubJourneyFactory` 한 곳에만 있고, JRN-01이 DB에 쓰지 않는다(`StubJourneyService`가 Repository를 주입받지 않는다).
- [ ] 요청 DTO·엔티티를 로그로 출력하지 않는다.
- [ ] 핫스팟 파일(`build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig`, `auth/**`)과 다른 소유 영역(`place`, `theme`, `record`, `pipeline/**` 메인 코드)에 변경이 없다.
- [ ] 계약 JSON 3개와 응답 키·값이 일치한다(AC-H).

---

## 부록 A. 계약 JSON (오케스트레이터가 `docs/contracts/`에 그대로 저장)

구조는 기존 `auth.*.json`을 따른다: `id`, `description`, `request{method, path, headers, body, validation}`, `responses{상태코드: ApiResultDto}`. 한 상태 코드에 오류가 둘 이상이면 `auth.me.json`의 `200.member/guest`처럼 이름 붙인 하위 키로 나눈다(`404.userNotFound`/`themeNotFound`). 시각은 ISO-8601 + 오프셋, 하루 중 시각은 `HH:mm`.

### A.1 `docs/contracts/session.create.json`

```json
{
  "id": "SES-01",
  "description": "조건 입력 폼 저장. 게스트·회원 토큰 모두 허용한다. 사용자는 토큰의 sub 이며 body 로 userId 를 받지 않는다(보내도 무시). sessionId 는 서버가 UUID 로 발급한다. 모든 필드는 선택(null 허용)이고 빈 객체 {} 도 201 이다. 정의되지 않은 필드(userId, budget, accommodationNeeded, groupMeta 등)는 무시한다. 호출마다 새 세션을 만든다(멱등 아님). travelStyle·restLevel 은 SES-02(D-4)가 채우므로 이 응답에서는 항상 null 이다.",
  "request": {
    "method": "POST",
    "path": "/api/v1/sessions",
    "headers": {
      "Authorization": "Bearer <accessToken (게스트 또는 회원)>",
      "Content-Type": "application/json"
    },
    "body": {
      "themeId": 1,
      "region": "NAEJANGSAN",
      "purpose": "단풍 구경",
      "companion": "부모님",
      "foodPref": "한식",
      "date": "2026-10-17",
      "durationType": "DAY_TRIP",
      "departurePoint": "전주시 덕진구",
      "departureLat": 35.847,
      "departureLng": 127.13,
      "availableTimeStart": "08:00",
      "availableTimeEnd": "18:00",
      "transport": "PRIVATE_CAR",
      "maxWalkLevel": "NORMAL"
    },
    "validation": {
      "themeId": "선택. 정수. 값이 있으면 theme_card 에 있어야 한다(없으면 404 THEME_NOT_FOUND)",
      "region": "선택. NAEJANGSAN | DEOGYUSAN",
      "purpose": "선택. 자유 텍스트",
      "companion": "선택. 자유 텍스트(어휘 미확정, AT-05)",
      "foodPref": "선택. 자유 텍스트",
      "date": "선택. YYYY-MM-DD",
      "durationType": "선택. DAY_TRIP | ONE_NIGHT",
      "departurePoint": "선택. 자유 텍스트",
      "departureLat": "선택. 숫자. 범위 검증 없음(AT-06)",
      "departureLng": "선택. 숫자. 범위 검증 없음(AT-06)",
      "availableTimeStart": "선택. HH:mm (초를 붙이면 400)",
      "availableTimeEnd": "선택. HH:mm (초를 붙이면 400). 시작보다 이른지 검사하지 않음(AT-06)",
      "transport": "선택. PRIVATE_CAR | PUBLIC_TRANSPORT",
      "maxWalkLevel": "선택. EASY | NORMAL | HARD"
    }
  },
  "responses": {
    "201": {
      "success": true,
      "data": {
        "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
        "themeId": 1,
        "region": "NAEJANGSAN",
        "purpose": "단풍 구경",
        "companion": "부모님",
        "foodPref": "한식",
        "date": "2026-10-17",
        "durationType": "DAY_TRIP",
        "departurePoint": "전주시 덕진구",
        "departureLat": 35.847,
        "departureLng": 127.13,
        "availableTimeStart": "08:00",
        "availableTimeEnd": "18:00",
        "transport": "PRIVATE_CAR",
        "maxWalkLevel": "NORMAL",
        "travelStyle": null,
        "restLevel": null
      },
      "error": null
    },
    "400": { "success": false, "data": null, "error": { "code": "INVALID_REQUEST", "message": "요청 값이 올바르지 않습니다." } },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "404": {
      "userNotFound": { "success": false, "data": null, "error": { "code": "USER_NOT_FOUND", "message": "사용자를 찾을 수 없습니다." } },
      "themeNotFound": { "success": false, "data": null, "error": { "code": "THEME_NOT_FOUND", "message": "테마를 찾을 수 없습니다." } }
    }
  }
}
```

### A.2 `docs/contracts/session.get.json`

```json
{
  "id": "SES-03",
  "description": "세션 조건 조회. 본인 세션만 조회한다(토큰의 sub 와 세션 소유자가 다르면 403). 응답 data 는 SES-01 응답과 같은 모양이다. travelStyle·restLevel 은 SES-02 이후 값이 생길 수 있다.",
  "request": {
    "method": "GET",
    "path": "/api/v1/sessions/{sessionId}",
    "pathVariables": { "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34" },
    "headers": { "Authorization": "Bearer <accessToken (세션 소유자)>" },
    "body": null
  },
  "responses": {
    "200": {
      "success": true,
      "data": {
        "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
        "themeId": 1,
        "region": "NAEJANGSAN",
        "purpose": "단풍 구경",
        "companion": "부모님",
        "foodPref": "한식",
        "date": "2026-10-17",
        "durationType": "DAY_TRIP",
        "departurePoint": "전주시 덕진구",
        "departureLat": 35.847,
        "departureLng": 127.13,
        "availableTimeStart": "08:00",
        "availableTimeEnd": "18:00",
        "transport": "PRIVATE_CAR",
        "maxWalkLevel": "NORMAL",
        "travelStyle": null,
        "restLevel": null
      },
      "error": null
    },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "SESSION_NOT_FOUND", "message": "조건 세션을 찾을 수 없습니다." } }
  }
}
```

### A.3 `docs/contracts/journey.stub.json`

```json
{
  "id": "JRN-01",
  "description": "Journey 생성 2주차 스텁. 세션이 있고 본인 것인지만 확인한 뒤 고정된 내장산 당일 예시를 201 로 돌려준다. DB 에 저장하지 않으며 세션의 조건 값은 반영하지 않는다(어느 세션이든 같은 data). journeyId·itemId·createdAt·updatedAt 도 고정값이고, 이 journeyId 로 JRN-02 를 호출할 수 없다. 장소 이름은 실재하는 지명이지만 좌표는 대략값이며 시드 데이터와 무관하다(placeRefId 990001~990003 은 DB 에 없다). 3주차 orchestration 이 실제 흐름으로 바꾸면 모양은 그대로이고 값이 바뀌며, reasonStatus 가 PENDING 이고 items[].recommendReason 이 null 인 응답도 온다.",
  "request": {
    "method": "POST",
    "path": "/api/v1/journeys",
    "headers": {
      "Authorization": "Bearer <accessToken (세션 소유자)>",
      "Content-Type": "application/json"
    },
    "body": { "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34" },
    "validation": {
      "sessionId": "필수. 공백 불가. 존재하고 본인 소유인 세션"
    }
  },
  "responses": {
    "201": {
      "success": true,
      "data": {
        "journeyId": "00000000-0000-4000-8000-000000000001",
        "title": "내장산 국립공원 당일여행 (예시)",
        "region": "NAEJANGSAN",
        "status": "PLANNING",
        "durationType": "DAY_TRIP",
        "transport": "PRIVATE_CAR",
        "startDate": "2026-10-17",
        "items": [
          {
            "itemId": 1,
            "seqNo": 1,
            "placeType": "PARK_COURSE",
            "placeRefId": 990001,
            "placeName": "일주문~내장사 단풍길",
            "category": "TRAIL",
            "lat": 35.4905,
            "lng": 126.8893,
            "arrivalTime": "2026-10-17T09:10:00+09:00",
            "departureTime": "2026-10-17T11:10:00+09:00",
            "durationMin": 120,
            "travelTimeToNextMin": 5,
            "travelEstimated": true,
            "completed": false,
            "recommendReason": "단풍 터널을 따라 걷는 완만한 길이라 첫 일정으로 부담이 적어요. (예시 문구)",
            "source": "PLAN_A_OFFICIAL",
            "sourceUrl": "https://www.knps.or.kr",
            "addedVia": "INITIAL"
          },
          {
            "itemId": 2,
            "seqNo": 2,
            "placeType": "LOCAL_POI",
            "placeRefId": 990002,
            "placeName": "우화정",
            "category": "SIGHTSEEING",
            "lat": 35.4866,
            "lng": 126.8935,
            "arrivalTime": "2026-10-17T11:15:00+09:00",
            "departureTime": "2026-10-17T11:45:00+09:00",
            "durationMin": 30,
            "travelTimeToNextMin": 25,
            "travelEstimated": false,
            "completed": false,
            "recommendReason": "연못에 비친 정자와 단풍을 함께 담을 수 있는 사진 명소예요. (예시 문구)",
            "source": "PLAN_B_PUBLIC",
            "sourceUrl": null,
            "addedVia": "INITIAL"
          },
          {
            "itemId": 3,
            "seqNo": 3,
            "placeType": "LOCAL_POI",
            "placeRefId": 990003,
            "placeName": "정읍 쌍화차거리",
            "category": "FOOD",
            "lat": 35.5704,
            "lng": 126.856,
            "arrivalTime": "2026-10-17T12:10:00+09:00",
            "departureTime": "2026-10-17T13:10:00+09:00",
            "durationMin": 60,
            "travelTimeToNextMin": null,
            "travelEstimated": false,
            "completed": false,
            "recommendReason": "돌아가는 길에 따뜻한 쌍화차로 쉬어 가기 좋아요. (예시 문구)",
            "source": "PLAN_B_TEAM",
            "sourceUrl": null,
            "addedVia": "INITIAL"
          }
        ],
        "origin": {
          "name": "전주시 덕진구",
          "point": { "lat": 35.847, "lng": 127.13 }
        },
        "timing": {
          "departureTime": "2026-10-17T08:00:00+09:00",
          "originTravelMin": 70,
          "originTravelEstimated": false,
          "returnTravelMin": 60,
          "returnTravelEstimated": false,
          "returnArrivalTime": "2026-10-17T14:10:00+09:00"
        },
        "segments": [
          { "fromSeqNo": 0, "toSeqNo": 1, "durationMin": 70, "estimated": false },
          { "fromSeqNo": 1, "toSeqNo": 2, "durationMin": 5, "estimated": true },
          { "fromSeqNo": 2, "toSeqNo": 3, "durationMin": 25, "estimated": false }
        ],
        "routeEstimated": true,
        "reasonStatus": "DONE",
        "memo": null,
        "mapRoute": [
          { "lat": 35.847, "lng": 127.13 },
          { "lat": 35.4905, "lng": 126.8893 },
          { "lat": 35.4866, "lng": 126.8935 },
          { "lat": 35.5704, "lng": 126.856 }
        ],
        "createdAt": "2026-10-08T09:00:00+09:00",
        "updatedAt": "2026-10-08T09:00:00+09:00"
      },
      "error": null
    },
    "400": { "success": false, "data": null, "error": { "code": "INVALID_REQUEST", "message": "sessionId: ..." } },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "SESSION_NOT_FOUND", "message": "조건 세션을 찾을 수 없습니다." } }
  }
}
```

- `400`의 `message` `"sessionId: ..."`는 형식 예시다(실제 문구는 Bean Validation 기본 메시지이며 로케일에 따라 다르다). 테스트는 `code`와 `sessionId` 포함 여부만 비교한다(AC-F7). 나머지 오류 메시지는 `ErrorCode.defaultMessage()`와 정확히 같다.
- 세 파일은 JSON 문법 검사를 통과했다(작성 시 확인).
