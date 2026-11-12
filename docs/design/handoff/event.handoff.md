# Handoff Spec: event (EVT-01 행동·평가 이벤트 기록)

- 슬라이스 담당: ③ AI·기록 백엔드. 브랜치 `feature/ai-event-log`, 기반 `origin/feature/server-init`(60536f7)
- 계약: `docs/contracts/event.create.json`(PR #10). 키 집합이 계약이다.
- 근거: API 설계서 EVT-01·09 이벤트 카탈로그, 클래스설계서 `EventLogService.record`, V1 `event_log` 테이블

## 1. 범위

| 포함 | 제외 |
|---|---|
| `POST /api/v1/events` 1개, 요청 DTO, `EventLogService.record`, 컨트롤러 | 이벤트 조회·집계(7주차 평점 가중치 슬라이스), 이벤트별 payload 스키마 검사 |
| 화면이 보낼 수 있는 4종 허용 목록, payload 형식·크기 검사, 세션·Journey 소유권 확인 | 엔티티·테이블·마이그레이션 변경(없음), 핫스팟 파일 변경(없음) |

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

`POST /api/v1/events` — 인증 필요(게스트 토큰 허용). 성공 201 `{"success":true,"data":null,"error":null}`.

### 2.2 요청 DTO (`record.dto.EventLogRequestDto`, record)

| 필드 | 타입 | 검증 (Bean Validation, 메시지) |
|---|---|---|
| `eventType` | `String` | `@NotBlank(message="필수 입력입니다.")`, `@Pattern(regexp="journey_saved\|local_poi_viewed\|replan_requested\|story_rated", message="허용되지 않은 이벤트입니다.")` |
| `sessionId` | `String` | 선택 |
| `journeyId` | `UUID` | 선택. UUID 가 아니면 본문 해석 실패 → 400 `INVALID_REQUEST` |
| `payload` | `tools.jackson.databind.JsonNode` | 선택. 서비스에서 검사(2.4) |

`userId` 는 본문으로 받지 않는다(토큰에서 정함). 알 수 없는 본문 키는 기존 전역 설정대로 처리한다.

### 2.3 클래스

| 클래스 | 위치 | 시그니처 |
|---|---|---|
| `EventLogController` (신규) | `record.controller` | `@RestController @RequestMapping("/api/v1/events")`, `@PostMapping` `ResponseEntity<ApiResultDto<Void>> record(@Valid @RequestBody EventLogRequestDto request)` → `status(CREATED).body(ApiResultDto.ok(null))` |
| `EventLogService` (신규) | `record.service` | `@Service @Transactional`, 생성자 주입 `EventLogRepository`, `JourneyRepository`, `SessionConditionService`, `CurrentUserProvider`. `void record(EventLogRequestDto request)` |
| 상수 | `EventLogService` | `static final int MAX_PAYLOAD_BYTES = 4096` |

### 2.4 서비스 흐름 (`record`)

1. `userId = currentUserProvider.require().userId()` (미인증이면 401 — 실제로는 Security 가 먼저 막는다)
2. payload 검사 (DB 조회 전):
   - `payload != null && !payload.isObject()` → `BusinessException(INVALID_REQUEST, "payload: JSON 객체여야 합니다.")`. JSON `null` 리터럴은 `null` 과 같게 본다(`payload.isNull()` → 저장 값 null).
   - `payload.toString()` 의 UTF-8 바이트 수 > 4096 → `BusinessException(INVALID_REQUEST, "payload: 4KB 이하여야 합니다.")`
3. `sessionId != null` → `sessionConditionService.getOwnedSession(sessionId)` (없으면 404 `SESSION_NOT_FOUND`, 남의 것이면 403 `FORBIDDEN`)
4. `journeyId != null` → `journeyRepository.findById` 없으면 404 `JOURNEY_NOT_FOUND`, 있으면 `assertOwner(journey.getUser() == null ? null : journey.getUser().getUserId())` 403
5. `eventLogRepository.save(EventLog.of(userId, sessionId, journeyId, eventType, payloadJsonOrNull))`
6. 로그: payload 내용은 남기지 않는다. 별도 INFO 로그 없음(KISS).

검사 순서: Bean Validation(400) → payload(400) → 세션(404·403) → Journey(404·403). sessionId 와 journeyId 가 서로 같은 여행인지는 확인하지 않는다(가정 7.2).

## 3. ERD / 스키마

변경 없음. V1 `event_log(event_id, user_id FK SET NULL, session_id FK SET NULL, journey_id FK SET NULL, event_type TEXT NOT NULL, payload JSONB, created_at)`. 엔티티 `EventLog.of(...)` 재사용.

## 4. Repository 요구사항

추가 없음. `EventLogRepository.save`, `JourneyRepository.findById`, `SessionConditionService.getOwnedSession` 재사용.

## 5. 보안

- 인증 필요(게스트 포함). `SecurityConfig` 변경 없음(`anyRequest().authenticated()`).
- `EndpointPermissionTable`(테스트)에 `POST /api/v1/events` 행 추가: 비인증 401, 게스트·회원 본인 201, 남의 journeyId/sessionId 403.
- 서버 내부 이벤트(`llm_call`, `condition_conflict`, `journey_item_removed`, `journey_completed` 등)는 허용 목록에 없으므로 400.

## 6. 인수 조건

> 테스트 이름에 AC 번호를 넣는다. "단위" = Mockito, "통합" = Testcontainers PostgreSQL + 실제 Security + `fake` 프로필(기존 `SessionIntegrationTestSupport` 계열 재사용).

### 6.1 A. 정상 기록 (통합)
- **AC-EV-A1:** 회원 토큰, `eventType=local_poi_viewed`, 본인 journeyId·sessionId, payload `{"poiId":1234,"category":"FOOD"}` → 201, 응답 `data=null`, `event_log` 1행: user_id=토큰 사용자, session_id·journey_id 일치, event_type 일치, payload JSON 이 같은 키·값.
- **AC-EV-A2:** 게스트 토큰으로도 201, user_id=게스트 id.
- **AC-EV-A3:** sessionId·journeyId·payload 모두 생략 → 201, 세 컬럼 null.
- **AC-EV-A4:** 허용 4종(`journey_saved`, `local_poi_viewed`, `replan_requested`, `story_rated`) 각각 201 (파라미터화).
- **AC-EV-A5:** payload 가 JSON `null` → 201, payload 컬럼 null.
- **AC-EV-A6:** payload 가 정확히 4096 바이트(한글 포함 UTF-8 기준) → 201.

### 6.2 B. 검증 실패 (통합, 저장 0건)
- **AC-EV-B1:** eventType 누락·공백 → 400 `INVALID_REQUEST`, 메시지 `eventType: 필수 입력입니다.` 로 시작.
- **AC-EV-B2:** 허용 목록 밖(`llm_call`, `condition_conflict`, `journey_completed`, `JOURNEY_SAVED` 대문자) → 400, 메시지에 `eventType: 허용되지 않은 이벤트입니다.`
- **AC-EV-B3:** payload 가 배열·문자열·숫자 → 400, `payload: JSON 객체여야 합니다.`
- **AC-EV-B4:** payload 4097 바이트 → 400, `payload: 4KB 이하여야 합니다.`
- **AC-EV-B5:** journeyId 가 UUID 형식이 아님 → 400 `INVALID_REQUEST`.
- 각 경우 `event_log` 행 수 변화 0.

### 6.3 C. 소유권 (통합, 저장 0건)
- **AC-EV-C1:** 없는 sessionId → 404 `SESSION_NOT_FOUND`.
- **AC-EV-C2:** 다른 사용자의 sessionId → 403 `FORBIDDEN`.
- **AC-EV-C3:** 없는 journeyId → 404 `JOURNEY_NOT_FOUND`.
- **AC-EV-C4:** 다른 사용자의 journeyId → 403 `FORBIDDEN`.
- **AC-EV-C5:** 토큰 없음 → 401 `UNAUTHORIZED`.
- **AC-EV-C6:** payload 검사 실패와 없는 journeyId 가 같이 오면 400(payload 먼저).

### 6.4 D. 서비스 단위 (Mockito)
- **AC-EV-D1:** 정상 → `save` 1회, 저장 인자의 userId 는 `require().userId()`, payload 문자열은 `payload.toString()`.
- **AC-EV-D2:** payload 검사 실패 시 세션·Journey 조회와 `save` 를 호출하지 않는다.
- **AC-EV-D3:** sessionId·journeyId 가 null 이면 `getOwnedSession`·`findById` 를 호출하지 않는다.

### 6.5 E. 계약·구조
- **AC-EV-E1 (계약):** 201 응답 키 집합이 `docs/contracts/event.create.json` 의 `responses.201` 과 같다. 400 응답 `error.code`·`message` 형식이 계약 예시와 같다(unknownEventType, payloadTooLarge).
- **AC-EV-E2 (권한 표):** `EndpointPermissionTable` 에 `POST /api/v1/events` 행이 있고 `EndpointPermissionIntegrationTest` 의 이 행 검사가 통과한다.
- **AC-EV-E3 (구조):** `EventLogService` 는 `pipeline.*` 를 import 하지 않고, 컨트롤러는 Repository 를 주입받지 않는다.

**인수 조건 합계: 22개** (A6, B5, C6, D3, E3; B·A4 는 파라미터화).

## 7. 근거 및 가정

### 7.1 조사
- 엔티티·테이블·오류 코드(`SESSION_NOT_FOUND`, `JOURNEY_NOT_FOUND`, `FORBIDDEN`, `INVALID_REQUEST`)가 이미 있어 핫스팟 변경이 없다.
- 세션 소유권은 ② 의 `SessionConditionService.getOwnedSession`(404→403 순서) 을 재사용한다(DRY).
- `@Valid` 실패 메시지 형식 `필드: 메시지` 는 `GlobalExceptionHandler.handleMethodArgumentNotValid` 가 만든다.

### 7.2 가정
1. 허용 목록은 계약의 4종으로 고정하고 상수 클래스(`EventTypes`)는 만들지 않는다. 쓰이는 곳이 DTO 의 `@Pattern` 한 곳뿐이다(YAGNI).
2. sessionId 와 journeyId 가 같은 여행에 속하는지는 확인하지 않는다. 둘 다 본인 것이면 분석용 기록으로 충분하다.
3. 이벤트별 payload 키(카탈로그의 권장 형식)는 검사하지 않는다. 계약이 "권장 형식"으로 정했고, 화면 변경 때마다 서버를 바꾸지 않게 하려는 것이다.
4. 4KB 는 `payload.toString()`(압축 JSON 직렬화)의 UTF-8 바이트 수 기준이다.
