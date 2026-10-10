# Handoff Spec: journey-read (Step E 비동기 후속 실행 + JRN-02~05 조회·상태·메모)

- **슬라이스:** `journey-read` (TODO-01 4.12절) / **작성일:** 2026-10-11 / **작성:** Architect (S1 DESIGN)
- **블로킹 사항:** **없음.** 포트(`pipeline/port`)·DTO(`pipeline/dto`) 계약 변경, 새 의존성, 핫스팟 파일 수정이 모두 필요 없다(근거 7.0·8.5 #6). 사용자 확인이 있으면 좋은 항목은 7.4 #1·#4 이다(진행을 막지 않는다).
- **근거 문서:** TODO-01 2장(D1~D3)·3장·4.5·4.12·4.13, `orchestration.handoff.md` 2.3·2.8·7.5·8.5, `ports.handoff.md` 2.1~2.6·7.2 #9·7.4 #5, `session.handoff.md` 2.4·A7·A13, CSD v3 8.2·9.2·10.2·11.1, API 설계서 v1.2 JRN-02~05(505~620행)·03 DTO 시트·05 에러코드·09 이벤트 카탈로그, `V1__init_schema_v6.sql`(`journey`·`journey_item`·`event_log`·`set_updated_at` 트리거), 현재 코드(`journey/**`, `common/exception/**`, `common/security/**`, `auth/security/JwtCurrentUserProvider`, `record/**`, `session/service/**`, `pipeline/{port,dto,fake,orchestration}/**`, `application.yml`, `build.gradle`), 기존 테스트(`journey/**`, `pipeline/orchestration/**`, `session/integration/SessionIntegrationTestSupport`)
- **충돌 우선순위:** 사용자 확정(Step E 비동기·JRN-02~05 범위) > v6 결정(TODO-01 2장) > 머지된 Handoff(auth·session·ports·engine-1·orchestration) > 최신 문서 > 이전 문서. 충돌 처리는 7.2.
- **범위:** (1) Step E(`ReasonGeneration`)를 `JourneyService.save` 커밋 직후 비동기로 실행하고 결과를 `reasonStatus` DONE/FAILED 로 저장, (2) JRN-02 상세·JRN-03 목록·JRN-04 상태 전이·JRN-05 메모, (3) 응답 시각 `+09:00` 정규화, (4) 이 슬라이스가 쓰는 엔티티 메서드 테스트 보강.
- **범위 밖:** JRN-06, EDT-*, `journey.create.reason_ms` 등 4.13 측정 로그(Step E 경과 시간 한 줄만 남긴다), 서버 재시작 후 PENDING 재처리, 후보 재검색, 실제 ③ 구현체, 페이지네이션, "진행중 1개 제한"(7주차), 후보 0건·빈 타임라인 코드 변경(400 `INVALID_REQUEST` 유지).
- **금지(병렬·핫스팟):** `session/**`·`user/**`·`pipeline/{engine,port,dto,fake}/**` 읽기만. `pipeline/orchestration/**` 는 **수정하지 않는다**(이 설계는 `save` 호출부도 바꾸지 않는다 — `save` 시그니처 불변). `build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig` 수정 금지(통합 요청 8.5).

---

## 1. 도메인 용어집

- **Step E 후속 실행:** 추천 이유 생성(`ReasonGeneration.generate`)을 Journey 저장 커밋 뒤에 별도 스레드에서 실행하는 것. JRN-01 응답과는 무관하다.
- **JourneyCreatedEvent:** `JourneyService.save` 가 트랜잭션 안에서 발행하는 이벤트. `journeyId`, `userId`, `sessionId`, 응답용 `JourneyResponseDto` 스냅샷을 담는다. 커밋되지 않으면 전달되지 않는다.
- **스냅샷:** `save` 가 만든 `JourneyResponseDto`. Step E 입력(`TimelineDto`)은 이 값에서 만든다. DB 를 다시 읽지 않는다.
- **디스패처(`JourneyCreatedEventListener`):** `AFTER_COMMIT` 에서 요청 스레드로 호출되어 러너에 작업을 **제출만** 한다. 어떤 예외도 밖으로 던지지 않는다.
- **러너(`ReasonGenerationRunner`):** `@Async("stepEExecutor")` 로 실행기 스레드에서 포트를 호출하고 결과 저장을 요청한다.
- **호출자 타임아웃:** 러너가 포트 호출을 가상 스레드에 맡기고 `Future.get(timeout)` 으로 거는 시간 제한. 포트 구현 자체의 타임아웃과 별개의 방어선이다.
- **실패 원인(`ReasonFailureCause`):** FAILED 로 바꾼 사유 코드. event_log payload 와 로그에만 남고 응답에는 노출하지 않는다.
- **요약(Summary):** `JourneySummaryResponseDto` — 목록 카드·상태 변경 응답용 6필드. 항목 수(`itemCount`)를 포함한다.
- **시스템 호출:** 인증된 사용자 컨텍스트 없이 비동기 스레드에서 실행되는 서비스 호출(`updateReasons`, `failReasons`). 소유권 검사를 하지 않는다.
- **응답 시각 정규화:** DTO 변환에서 모든 `OffsetDateTime` 을 같은 순간의 `+09:00`(Asia/Seoul)으로 바꾸는 것.

---

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

| API-ID | Method | Path | 인가 | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|---|
| JRN-02 | GET | `/api/v1/journeys/{journeyId}` | 유효한 토큰 + 본인 Journey | path `journeyId`(UUID) | **200** `ApiResultDto<JourneyResponseDto>` (17필드, JRN-01 과 같은 키 집합) | 400 `INVALID_REQUEST`(UUID 형식 아님), 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `JOURNEY_NOT_FOUND` |
| JRN-03 | GET | `/api/v1/journeys` | 유효한 토큰, 토큰 사용자 본인 것만 | query `userId`(선택), `status`(선택: `PLANNING`/`IN_PROGRESS`/`COMPLETED`) | **200** `ApiResultDto<List<JourneySummaryResponseDto>>` (최근 수정순, 없으면 `[]`) | 400 `INVALID_REQUEST`(status 허용값 밖, userId 공백), 401, 403(userId ≠ 토큰 사용자) |
| JRN-04 | PATCH | `/api/v1/journeys/{journeyId}/status` | 본인 Journey | `JourneyStatusUpdateRequestDto{status}` | **200** `ApiResultDto<JourneySummaryResponseDto>` | 400, 401, 403, 404 `JOURNEY_NOT_FOUND`, **409** `INVALID_STATUS_TRANSITION` |
| JRN-05 | PUT | `/api/v1/journeys/{journeyId}/memo` | 본인 Journey | `JourneyMemoUpdateRequestDto{memo}` | **200** `ApiResultDto<JourneyResponseDto>` | 400(memo 501자 이상, 본문 형식), 401, 403, 404 |

- 경로 변수 이름은 모두 `{journeyId}` 로 통일한다(API 설계서 JRN-05 의 `{id}` 와 URL 은 같다, 7.2 #2).
- `/api/v1/journeys` 는 `PublicEndpoints` 에 없어 `anyRequest().authenticated()` 에 걸린다. **보안 설정 변경 없음.** 사용자 식별은 `CurrentUserProvider` 뿐이고 `X-User-Id` 헤더·body 는 읽지 않는다.
- Step E 는 HTTP 엔드포인트가 없다. 결과는 JRN-02 폴링으로 본다(`reasonStatus` PENDING → DONE/FAILED).

### 2.2 에러 우선순위

| API | 순서 |
|---|---|
| JRN-02, JRN-04, JRN-05 | ① 토큰 401(필터) → ② 경로 UUID 형식·본문 검증 400 → ③ Journey 조회 404 → ④ 소유권 403 → ⑤ (JRN-04) 상태 전이 409 |
| JRN-03 | ① 토큰 401 → ② `status` 허용값·`userId` 공백 400 → ③ `userId` ≠ 토큰 사용자 403 |

- 본문 검증(400)이 404/403 보다 먼저다(JRN-01 과 같은 규칙). 남의 Journey 는 내용·전이 가능 여부와 무관하게 **403** 이다.
- 소유자(`journey.user_id`)가 NULL 인 Journey(사용자 삭제 후)는 **누구에게나 403** 이다(`SessionConditionService.getOwnedSession` 선례: `assertOwner(null)`).

### 2.3 DTO

패키지 `com.npjourney.journey.dto`. 모두 `record`(불변). 필드는 CSD 8.2 그대로다.

| DTO | 구분 | 필드 · 검증 |
|---|---|---|
| `JourneySummaryResponseDto` | 신규 | `UUID journeyId, String title, ParkName region, JourneyStatus status, LocalDate startDate, int itemCount`. 엔티티를 import 하지 않는다(`from(Journey)` 를 두지 않는다 — AC-G5). 생성은 서비스·Repository 쿼리 |
| `JourneyStatusUpdateRequestDto` | 신규 | `@NotNull(message = "필수 입력입니다.") JourneyStatus status`. 허용값 밖 문자열은 역직렬화 실패 → 400 |
| `JourneyMemoUpdateRequestDto` | 신규 | `@Size(max = 500, message = "메모는 500자 이하여야 합니다.") String memo`. `null` 허용(메모 지우기). 길이는 `String.length()`(UTF-16 단위) 기준(7.3 A5) |
| `JourneyResponseDto`, `JourneyItemResponseDto` | 수정 | **필드·키 변경 없음.** `from` 에서 시각 정규화만 추가(2.10). `JourneyTimingDto`·`RouteSegmentDto`·`JourneyEndpointDto` 불변 |
| `ResponseTimes` | 신규 | package-private `final class`. `static OffsetDateTime toSeoul(OffsetDateTime)`. `JourneyResponseDto`·`JourneyItemResponseDto` 만 사용 |

- 검증 오류 메시지 형식은 기존 `GlobalExceptionHandler` 그대로 `"{field}: {message}"` 이다. 예: `memo: 메모는 500자 이하여야 합니다.`, `status: 필수 입력입니다.` — **메시지를 어노테이션에 명시**해 로케일에 따라 달라지지 않게 한다(계약 JSON 이 고정 문구를 가진다).

### 2.4 `JourneyService` (journey/service) — 메서드 추가만

클래스 기본 `@Transactional(readOnly = true)`(변경 없음). 생성자 의존은 기존 3개 뒤에 **이 순서로** 추가한다: `CurrentUserProvider currentUserProvider`, `EventLogRepository eventLogRepository`, `ApplicationEventPublisher eventPublisher`. `com.npjourney.pipeline` 을 import 하지 않는다.

| 메서드 | 트랜잭션 | 인증 | 동작 |
|---|---|---|---|
| `JourneyResponseDto save(Journey, String userId, String sessionId)` (**기존, 시그니처 불변**) | `@Transactional` | 호출자(오케스트레이터) | 기존 동작 + **`saveAndFlush` 와 DTO 변환 뒤 `eventPublisher.publishEvent(new JourneyCreatedEvent(journeyId, userId, sessionId, dto))` 1회**. 반환은 같은 `dto` |
| `JourneyResponseDto get(UUID journeyId)` | readOnly | 사용자 | `findWithItemsByJourneyId` → 없으면 404 → `assertOwner(owner==null ? null : owner.getUserId())` → `JourneyResponseDto.from` |
| `List<JourneySummaryResponseDto> listByUser(String requestedUserIdOrNull, JourneyStatus statusOrNull)` | readOnly | 사용자 | `require().userId()` 가 대상. `requestedUserIdOrNull` 이 non-null 이면 공백 → 400(`BusinessException(INVALID_REQUEST)`), 다르면 `assertOwner` → 403. 집계 쿼리 한 번(2.9) |
| `JourneySummaryResponseDto changeStatus(UUID journeyId, JourneyStatus next)` | `@Transactional` | 사용자 | 로드(`findWithItemsByJourneyId`) → 404 → 403 → `journey.changeStatus(next)`(409) → 요약 생성(`itemCount = items.size()`). `save` 호출 없이 변경 감지로 반영 |
| `JourneyResponseDto updateMemo(UUID journeyId, String memo)` | `@Transactional` | 사용자 | 로드 → 404 → 403 → `journey.updateMemo(memo)` → **`journeyRepository.flush()`** → `JourneyResponseDto.from`(최신 `updatedAt` 을 담기 위해 flush 후 변환) |
| `void updateReasons(UUID journeyId, Map<Integer, String> reasonBySeqNo)` | `@Transactional` | **없음(시스템)** | 로드 → Journey 없으면 WARN 후 반환(예외 없음) → **맵에 있는 seqNo 의 항목만** `updateReason`, 없는 항목은 건드리지 않음, 맵에만 있는 seqNo 는 무시 → `markReasonStatus(DONE)` |
| `void failReasons(UUID journeyId, String userId, String sessionId, ReasonFailureCause cause)` | `@Transactional(propagation = REQUIRES_NEW)` | **없음(시스템)** | `findById` → 없으면 WARN 후 반환(event_log 도 쓰지 않는다: FK) → `markReasonStatus(FAILED)` + `eventLogRepository.save(ReasonGenerationEvents.failed(userId, sessionId, journeyId, cause))`. 같은 트랜잭션 |

- `updateReasons`·`failReasons` 는 `CurrentUserProvider` 를 **호출하지 않는다**(비동기 스레드에는 SecurityContext 가 없어 `UNAUTHORIZED` 가 난다 — session A7 과 같은 원칙).
- `failReasons` 가 `REQUIRES_NEW` 인 이유: 거절 경로(2.5 #2-r)에서 `afterCommit` 단계의 요청 스레드가 호출하기 때문이다. 이 단계의 기존 트랜잭션 자원은 "커밋 끝났지만 참여만 하는" 상태라 새 트랜잭션을 명시해야 실제로 커밋된다.
- 이 슬라이스에서 `save` 를 오버로드하지 않는다(기존 AC-T3 가 `save` 이름으로 메서드를 찾는다).

신규 부속 타입(모두 `journey/service`, `pipeline` import 없음):

| 타입 | 시그니처 · 책임 |
|---|---|
| `JourneyCreatedEvent` | `record JourneyCreatedEvent(UUID journeyId, String userId, String sessionId, JourneyResponseDto snapshot)`. 각 필드 `requireNonNull`. 엔티티·pipeline 타입을 담지 않는다 |
| `ReasonFailureCause` | `enum { LLM_CALL_FAILED, PORT_ERROR, TIMEOUT, EMPTY_RESULT, EXECUTOR_REJECTED, INVALID_TIMELINE, SAVE_FAILED }` |
| `ReasonGenerationEvents` | `public final class`(`ConditionConflictEvents` 선례). `static final String EVENT_TYPE = "reason_generation_failed"`, `static EventLog failed(String userId, String sessionId, UUID journeyId, ReasonFailureCause cause)` — `EventLog.of(...)` 만 사용. payload 는 Jackson(`tools.jackson.databind.json.JsonMapper`) 직렬화 **정확히 2키** `{"journeyId":"<uuid>","cause":"<ENUM 이름>"}`. 예외 메시지·사용자 식별 값을 넣지 않는다 |

### 2.5 Step E 실행 흐름

| # | 단계 | 스레드 | 트랜잭션 | 실패 시 |
|---|---|---|---|---|
| 1 | `JourneyService.save`: `saveAndFlush` → 스냅샷 DTO → `publishEvent` | 요청 | save 트랜잭션 | 롤백되면 이벤트는 전달되지 않는다(`AFTER_COMMIT`) |
| 2 | 커밋 후 `JourneyCreatedEventListener.onJourneyCreated(event)` 가 `runner.run(event)` 호출 = 실행기에 제출 | 요청 | 없음(DB 접근 없음) | **2-r:** 제출이 `RuntimeException`(큐 가득·종료의 `TaskRejectedException` 포함)이면 잡아서 WARN 1줄 후 `journeyService.failReasons(…, EXECUTOR_REJECTED)` 를 **자체 try/catch 로** 호출(best-effort). **어떤 경우에도 예외를 던지지 않는다 → JRN-01 은 201** |
| 3 | `ReasonGenerationRunner.run` (`@Async("stepEExecutor")`) | `step-e-N` | 없음 | 아래 3a~3d 어느 단계든 예외는 잡아 4 로 간다. `run` 은 예외를 던지지 않는다 |
| 3a | 스냅샷 → `TimelineDto` 변환(2.6) | `step-e-N` | 없음 | `timing==null`·항목 0개·필수 시각 null → `INVALID_TIMELINE`(포트 호출 안 함) |
| 3b | `reasonGeneration.generate(timeline, List.of())` 를 **가상 스레드**에서 실행하고 `Future.get(timeout)` | `step-e-N`(대기), virtual(호출) | **없음**(`isActualTransactionActive()==false`) | 타임아웃 → `future.cancel(true)` + `TIMEOUT`. 실행 예외: `BusinessException(LLM_CALL_FAILED)` → `LLM_CALL_FAILED`, 그 밖 `Throwable` → `PORT_ERROR` |
| 3c | 결과 정규화(2.6) → `Map<Integer,String>` | `step-e-N` | 없음 | 맵이 비면 `EMPTY_RESULT` |
| 3d | `journeyService.updateReasons(journeyId, map)` | `step-e-N` | 짧은 쓰기 트랜잭션 | 예외 → `SAVE_FAILED` |
| 4 | 실패 시 `journeyService.failReasons(journeyId, userId, sessionId, cause)` | `step-e-N` | REQUIRES_NEW | 이 호출도 실패하면 WARN 만 남긴다. 상태는 PENDING 으로 남는다(7.4 #1) |
| 5 | 로그 1줄(2.11) | | | |

- 3d 성공이 곧 DONE 이다. `updateReasons` 는 일부 슬롯만 있어도 DONE 으로 저장한다(없는 슬롯의 `recommendReason` 은 NULL).
- 러너는 인터럽트(`InterruptedException`)를 받으면 인터럽트 플래그를 복원하고 `PORT_ERROR` 로 처리한다.
- 생성 응답(JRN-01 201)의 `reasonStatus` 는 **항상 PENDING** 이다. 스냅샷이 커밋 전에 만들어지기 때문이다. 포트가 즉시 끝나도 같다.

### 2.6 클래스 · 시그니처

패키지 루트 `com.npjourney`. **신규** / **수정**(메서드·어노테이션 추가만).

| 위치 | 클래스 | 구분 | 책임 · 시그니처 |
|---|---|---|---|
| `journey/controller` | `JourneyManageController` | 신규 `@RestController` | `@RequestMapping("/api/v1/journeys")`. 주입 필드는 `JourneyService` **하나**. `get`, `list(@RequestParam(required=false) String userId, @RequestParam(required=false) JourneyStatus status)`, `changeStatus(@PathVariable UUID journeyId, @Valid @RequestBody JourneyStatusUpdateRequestDto)`, `updateMemo(@PathVariable UUID journeyId, @Valid @RequestBody JourneyMemoUpdateRequestDto)`. 반환 `ApiResultDto.ok(...)`(200). Repository·엔티티·`pipeline` import 금지. `JourneyController`(JRN-01)는 **수정하지 않는다** |
| `journey/service` | `JourneyService` | 수정 | 2.4 |
| `journey/service` | `JourneyCreatedEvent`, `ReasonFailureCause`, `ReasonGenerationEvents` | 신규 | 2.4 |
| `journey/event` | `JourneyCreatedEventListener` | 신규 `@Component` | `@TransactionalEventListener(phase = AFTER_COMMIT) public void onJourneyCreated(JourneyCreatedEvent)`. 주입: `ReasonGenerationRunner`, `JourneyService`. 2.5 #2 |
| `journey/event` | `ReasonGenerationRunner` | 신규 `@Component`(non-final) | `@Async(AsyncConfig.STEP_E_EXECUTOR) public void run(JourneyCreatedEvent)`. 명시적 생성자 `(ReasonGeneration, JourneyService, @Value("${app.journey.reason-timeout:PT30S}") Duration timeout)`. 필드로 `Executors.newVirtualThreadPerTaskExecutor()`(`@PreDestroy` 에서 `shutdownNow`). package-private `static TimelineDto toTimeline(JourneyResponseDto)` / `static Map<Integer,String> toReasonMap(List<ReasonResultDto>, Set<Integer> knownSeqNos)` (단위 테스트용) |
| `common/config` | `AsyncConfig` | 신규 `@Configuration` | `@EnableAsync`. `public static final String STEP_E_EXECUTOR = "stepEExecutor"`. `@Bean(name = STEP_E_EXECUTOR) ThreadPoolTaskExecutor`: `corePoolSize = maxPoolSize = @Value("${app.journey.reason-pool-size:2}")`, `queueCapacity = @Value("${app.journey.reason-queue-capacity:50}")`, `threadNamePrefix = "step-e-"`, 거절 정책은 기본 `AbortPolicy`. JaCoCo 제외 대상(`**/common/config/**`)이라 AC-D9 로 검증 |
| `journey/dto` | 2.3 | 신규·수정 | |
| `journey/repository` | `JourneyRepository` | 수정 | 쿼리 2개 추가(2.9, 4장). 기존 메서드 유지 |
| `journey/entity` | `Journey`, `JourneyItem` | 수정 | 클래스에 `@org.hibernate.annotations.DynamicUpdate` 추가(7.3 A7). **메서드·필드 변경 없음**, setter 금지 유지 |

**스냅샷 → `TimelineDto` 변환 (`toTimeline`)**

| TimelineDto 필드 | 값 |
|---|---|
| `departure` | `snapshot.timing().departureTime()` (`timing==null` → 변환 불가) |
| `originTravelMin`, `originTravelEstimated`, `returnTravelMin`, `returnTravelEstimated` | `timing` 의 같은 이름 값 |
| `returnArrival` | `timing.returnArrivalTime()`, null 이면 마지막 슬롯의 `departure` |
| `slots` | `items` 를 그대로(이미 seqNo 순): `seqNo`, `placeType`, `placeRefId`, `placeName`, `category`, `point=GeoPointDto(lat,lng)`, `arrival`, `departure`, `stayMin = durationMin ?? 0`, `travelToNextMin`, `travelEstimated`, `source`, `sourceUrl` |
| 변환 불가 | `NullPointerException`(필수 시각 null)·`items` 비어 있음·`timing` null → `INVALID_TIMELINE`. 호출자 이름·좌표(출발지)·`userId`·`sessionId` 는 **포트에 전달하지 않는다** |

**결과 정규화 (`toReasonMap`)**: ① `knownSeqNos`(스냅샷의 seqNo)에 없는 항목 제외 ② `strip()` 후 빈 문자열 제외 ③ 500자 초과는 앞 500자로 자름(상수 `MAX_REASON_LENGTH = 500`) ④ 같은 seqNo 가 여럿이면 **첫 값** ⑤ 결과가 비면 `EMPTY_RESULT`. 포트 출력은 신뢰하지 않는다.

### 2.7 실패 원인과 event_log

| `cause` | 발생 조건 | 포트 호출 |
|---|---|---|
| `LLM_CALL_FAILED` | 포트가 `BusinessException(ErrorCode.LLM_CALL_FAILED)` | O |
| `PORT_ERROR` | 그 밖 예외(인터럽트 포함) | O |
| `TIMEOUT` | 호출자 타임아웃 | O(취소됨) |
| `EMPTY_RESULT` | 정규화 후 반영할 슬롯 0개 | O |
| `EXECUTOR_REJECTED` | 제출 거절(포화·종료) | X |
| `INVALID_TIMELINE` | 스냅샷 변환 불가 | X |
| `SAVE_FAILED` | `updateReasons` 예외 | O |

- FAILED 마다 `event_log` **정확히 1행**: `event_type='reason_generation_failed'`, `user_id`·`session_id`·`journey_id` 컬럼 채움, `payload` 2키. DONE 이면 행 없음. `llm_call` 이벤트는 ③ 데코레이터 소관이다(만들지 않는다).
- FAILED 시 `journey_item.recommend_reason` 은 건드리지 않는다(원래 NULL). 응답에는 `reasonStatus=FAILED` 와 null 이유만 나가고 `cause` 는 노출하지 않는다.

### 2.8 실행기 · 타임아웃 설정 (가정, 7.3 A1~A3)

| 키 | 기본값 | 의미 |
|---|---|---|
| `app.journey.reason-pool-size` | `2` | 동시 Step E 상한(로컬 LLM 동시 처리 한도 가정) |
| `app.journey.reason-queue-capacity` | `50` | 대기 상한. 넘으면 거절 → `EXECUTOR_REJECTED`(0 이면 `SynchronousQueue`) |
| `app.journey.reason-timeout` | `PT30S` | 호출자 타임아웃(ISO-8601 Duration) |

- 코드 기본값이다. `application.yml` 은 수정하지 않는다(핫스팟). 통합 테스트는 `@TestPropertySource` 로 덮어써 별도 컨텍스트를 만든다.
- ③ 포트 구현의 자체 타임아웃은 이 값보다 **짧아야** 한다(7.5 ③ 인계).

### 2.9 JRN-03 쿼리 (N+1 없음)

`JourneyRepository` 에 메서드를 **둘로 나눠** 둔다(`(:status is null or …)` 는 PostgreSQL 에서 파라미터 타입 추론 오류 위험).

```
List<JourneySummaryResponseDto> findSummariesByUserId(String userId)
List<JourneySummaryResponseDto> findSummariesByUserIdAndStatus(String userId, JourneyStatus status)
```
```
select new com.npjourney.journey.dto.JourneySummaryResponseDto(
         j.journeyId, j.title, j.region, j.status, j.startDate, cast(count(i) as integer))
from Journey j left join j.items i
where j.user.userId = :userId [and j.status = :status]
group by j.journeyId, j.title, j.region, j.status, j.startDate, j.updatedAt
order by j.updatedAt desc
```

- 항목이 0개여도 행이 나온다(`left join`, `itemCount=0`). 엔티티를 hydrate 하지 않는다(`entityLoadCount==0`).
- `count` 는 `Long` 이라 생성자 표현식의 `int` 에 맞추려고 `cast(... as integer)` 를 쓴다. 이 형태가 안 되면 `long` 을 받아 서비스에서 `Math.toIntExact` 로 바꿔도 된다 — **쿼리 1회·계약 DTO 불변**이 조건이다(AC-JR-L6).
- 기존 파생 메서드 `findByUser_UserIdAndStatusOrderByUpdatedAtDesc`, `findByUser_UserIdOrderByUpdatedAtDesc` 는 **그대로 둔다**(`GuestUpgradeIntegrationTest` 가 사용).

### 2.10 응답 시각 정규화

- 규칙: `ResponseTimes.toSeoul(t) = t == null ? null : t.atZoneSameInstant(Asia/Seoul).toOffsetDateTime()` → 오프셋 항상 `+09:00`, **순간 동일**. `LocalDate`(`startDate`)는 그대로.
- 적용: `JourneyResponseDto.createdAt/updatedAt`, `JourneyTimingDto.departureTime/returnArrivalTime`, `JourneyItemResponseDto.arrivalTime/departureTime`. `returnArrivalTime` 은 원본 마지막 `departureTime + returnTravelMin` 분을 계산한 뒤 변환한다.
- 엔티티·DB 값은 바꾸지 않는다(변환 계층만). 모든 API 가 `JourneyResponseDto.from` 을 거치므로 JRN-01·02·05 가 같은 규칙이 된다. 엔진이 만든 값은 이미 `+09:00` 이라 JRN-01 의 기존 값은 그대로이고 `createdAt/updatedAt` 만 결정적이 된다.
- 직렬화는 현재 `OffsetDateTime` 의 오프셋을 그대로 문자열로 쓴다(Jackson 설정 변경 없음) — AC-JR-T2 가 확인한다.

### 2.11 로깅

- SLF4J(`@Slf4j`). 성공: INFO `journey.reason.done journeyId={} status=DONE elapsedMs={} applied={} total={}`. 실패: WARN `journey.reason.failed journeyId={} cause={} elapsedMs={} errorType={}` — `errorType` 은 예외 **클래스 단순 이름**(그리고 `BusinessException` 이면 `ErrorCode` 이름)만. 예외 메시지·추천 이유 본문·메모·`userId`·`sessionId`·출발지는 어떤 로그에도 남기지 않는다. 스택트레이스는 DEBUG 에서만.
- 거절 WARN: `journey.reason.rejected journeyId={} cause=EXECUTOR_REJECTED`.
- `elapsedMs` 는 러너 시작~결과 저장(또는 실패 결정)까지다. `journey.create.reason_ms`(4.13)는 이 값을 재료로 후속에서 만든다.

---

## 3. ERD / 스키마

**변경 없음.** Flyway 신규 마이그레이션 **없음**(V30~V39 미사용). 근거(코드·DDL 확인):

| 필요한 것 | 이미 있는 것 |
|---|---|
| 메모 저장 | `journey.memo TEXT`(길이 제한은 API 에서) |
| 추천 이유·상태 | `journey_item.recommend_reason TEXT`, `journey.reason_status` CHECK (`PENDING`/`DONE`/`FAILED`) |
| 실패 기록 | `event_log(event_type TEXT, payload JSONB, user_id/session_id/journey_id FK SET NULL)`, `idx_event_log_journey_id`, `idx_event_log_event_type` |
| 목록 조회 | `idx_journey_user_id`, `idx_journey_status`. 파일럿 규모(사용자당 수십 건 이하)라 `(user_id, updated_at)` 복합 인덱스는 **추가하지 않는다**(YAGNI) |
| 상태 전이 | `journey.status` CHECK (`계획중`/`진행중`/`종료`) |

```
app_user ─1:N─ journey ─1:N─ journey_item
journey ─1:N─ event_log (journey_id, ON DELETE SET NULL)
```

- **쓰기 컬럼(이 슬라이스):** `journey.status`, `journey.memo`, `journey.reason_status`, `journey_item.recommend_reason`, `event_log` 1행(실패 시). `updated_at` 은 DB 트리거(`set_updated_at`)가 **매 UPDATE 마다 `now()` 로 덮어쓴다** → Hibernate `@UpdateTimestamp` 값과 수 ms 다를 수 있다(7.3 A6).
- **매핑 변경:** `Journey`, `JourneyItem` 에 `@DynamicUpdate`. 컬럼 변경이 없으므로 스키마·`ddl-auto=validate` 영향 없음.
- **updated_at 영향:** 상태 변경·메모 저장은 물론 **Step E 완료(DONE/FAILED)도 `updated_at` 을 갱신**하므로 JRN-03 "최근 수정순"에 반영된다(의도된 부작용, 7.3 A8).

## 4. Repository 요구사항

- `JourneyRepository.findWithItemsByJourneyId(UUID)` (기존, `@EntityGraph(items)`) — `get`, `changeStatus`, `updateMemo`, `updateReasons`. 항목 수와 무관하게 쿼리 1회(left join fetch). `user`·`session`(LAZY)은 소유자 id 확인 외에 읽지 않는다.
- `JourneyRepository.findById(UUID)` (기본) — `failReasons`(항목 불필요).
- **신규** `findSummariesByUserId`, `findSummariesByUserIdAndStatus` — 2.9. 성능 요구: 항목 수·Journey 수와 무관하게 **prepared statement 1회**, 엔티티 로드 0, 컬렉션 지연 로딩 0.
- `EventLogRepository.save(EventLog)` (기존) — `failReasons`. 테스트 확인용 `countByEventTypeAndJourneyId` 도 기존.
- `AppUserRepository.getReferenceById`, `SessionConditionRepository.getReferenceById` — `save`(기존, 불변).
- 쓰기 비용: `updateMemo` = select 1 + update 1(변경 컬럼만). `updateReasons` = select 1 + update(항목 n개, n ≤ 6) + update 1. `failReasons` = select 1 + update 1 + insert 1. 캐시 대상 없음(사용자별 데이터).

## 5. 보안 / 입력 검증

- **인증:** `Authorization: Bearer`(게스트·회원). 토큰 없음·만료·위조는 컨트롤러 전에 401, **서비스는 호출되지 않는다.**
- **인가:** 서비스 계층 `currentUserProvider.assertOwner(journey.user.userId)`. 404(없음) → 403(남의 것) 순서. 존재 여부가 구분되는 것은 사용자 확정 사항이다. 소유자 NULL → 403. 토큰의 `userId` 만 신뢰한다(`X-User-Id` 헤더·query 의 `userId` 로 사칭 불가: JRN-03 은 토큰과 다르면 403).
- **시스템 호출 경계:** `updateReasons`·`failReasons` 는 HTTP 경로로 노출되지 않는다(컨트롤러가 호출하지 않는다 — AC-JR-D4). 입력은 서버가 만든 값(이벤트)뿐이다.
- **입력 검증:**

| 입력 | 규칙 | 위반 시 |
|---|---|---|
| path `journeyId` | UUID 형식 | 400 `INVALID_REQUEST`(타입 불일치) |
| query `status` | `PLANNING`/`IN_PROGRESS`/`COMPLETED` 정확히(대소문자 구분) | 400 |
| query `userId` | 생략 가능, 있으면 비어 있지 않음 + 토큰 사용자와 같음 | 공백 400, 불일치 403 |
| body `status` | `@NotNull`, enum 3값 | 400, 허용 전이 아님 409 |
| body `memo` | `null` 허용, 최대 500자 | 501자 이상 400 |

- **외부 출력은 데이터:** 포트가 돌려준 이유 문구는 신뢰하지 않는다 — 길이 상한(500)·공백 제거·미지의 seqNo 제외(2.6). HTML 이스케이프는 서버가 하지 않고(원문 저장·JSON 응답) 프론트가 텍스트로만 렌더링한다(7.5 ①).
- **민감 정보:** 메모는 개인 기록이다 → 로그·event_log·예외 메시지에 남기지 않는다. Step E 입력(`TimelineDto`)에는 `userId`·`sessionId`·출발지 이름·메모가 없다. event_log payload 는 `journeyId`·`cause` 만이고 예외 메시지를 넣지 않는다. `cause` 는 API 응답에 노출하지 않는다.
- **자원 보호:** 풀 2·큐 50 을 넘기면 거절 → FAILED(`EXECUTOR_REJECTED`)로 기록하고 요청 스레드를 막지 않는다. Journey 생성 남용에 대한 속도 제한은 미정(orchestration 7.4 #9).
- **500 응답:** 예상 못한 예외는 `GlobalExceptionHandler` 가 기본 메시지로 변환한다(상세는 서버 로그, 메모·좌표 미포함).

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). 번호는 기존 AC(`AC-A1` 등, orchestration)와 겹치지 않도록 **`AC-JR-{그룹}{번호}`** 를 쓴다. 단위는 Spring 없는 JUnit+Mockito, 웹은 `@WebMvcTest`, 통합은 `@SpringBootTest`+Testcontainers+`@ActiveProfiles("fake")`(`JourneyIntegrationSupport` 상속). 모든 AC 는 Given/When/Then 이다.

### 6.0 공통 픽스처 · 테스트 지원 · 비동기 검증 규칙

- **재사용:** `JourneyIntegrationSupport`(세션 행 직접 삽입, `createJourneyData`, `journeyRow`, `itemRows`), `JourneyPortStubs`, `ApiJson`, `ContractAssertions.assertSameShape/assertContractError/assertNoLeak`, `JwtTestSupport`. 테스트 클래스에 `@Transactional` 을 붙이지 않는다. `Clock` 빈을 덮어쓰지 않는다. 컨트롤러·서비스 단위의 사용자 픽스처는 `OrchestrationFixtures.storedJourney()`.
- **신규 지원(모두 JDK 만, Awaitility 없음):**

| 이름 | 위치 | 계약 |
|---|---|---|
| `Eventually` | `journey/integration/Eventually.java` | `static <T> T await(String what, Supplier<T> probe, Predicate<? super T> done)`: 25ms 폴링, 기본 한도 `10s`(상수), 실패 시 `what` 과 마지막 값을 담은 `AssertionError`. `static void holds(String what, BooleanSupplier cond, Duration d)`: `d` 동안 계속 참(부정 단언용, 기본 300ms — 가능하면 쓰지 말고 동기 경계로 증명) |
| `JourneyPortStubs.ScriptableReasonGeneration` | `journey/integration/JourneyPortStubs.java`(기존 `CountingReasonGeneration` 대체) | **기본은 게이트 닫힘**: `generate` 진입을 기록(`timeline`, `candidates`, `isActualTransactionActive()`, 스레드 이름·`isVirtual()`)하고 `release()` 까지 대기. `awaitCalls(int n)`, `release()`(이후 호출은 즉시 통과), `respondWith(Function<TimelineDto,List<ReasonResultDto>>)`, `failWith(RuntimeException)`, `hang()`(인터럽트가 올 때까지 대기·인터럽트 기록), `reset()`(대기자 해제 + 게이트 재무장 + 기록 삭제), `count()` |
| `JourneyIntegrationSupport.awaitReasonStatus(String journeyId, String expected)` | 기존 지원 클래스에 추가 | `Eventually` 로 `journey.reason_status` 가 `expected` 가 될 때까지 대기 후 반환 |
| `QueryCounter` | `journey/integration/QueryCounter.java` | `EntityManagerFactory` → `SessionFactory.getStatistics()`. `setStatisticsEnabled(true)`, `clear()`, `preparedStatementCount()`, `entityLoadCount()`, `collectionFetchCount()` |
| `JourneyDbFixtures` | `journey/integration/JourneyDbFixtures.java` | JdbcTemplate 로 `journey`+`journey_item` 행 삽입: 소유자(null 가능)·status·`reason_status`·`created_at`/`updated_at`(**INSERT 시 지정**: 트리거는 UPDATE 에만 걸린다)·`departure_time`(UTC 표기로 삽입 가능)·항목 수/`seq_no` 순서·`origin_*` null 가능 |

- **게이트 규칙(기존 통합 테스트 보호):** 게이트 기본 닫힘이라 Step E 는 호출까지만 가고 결과가 오지 않는다 → 기존 테스트의 `reason_status='PENDING'` 단언이 결정적으로 유지된다. 결과(DONE/FAILED)를 보려는 새 테스트만 `release()`/`respondWith`/`failWith` 를 쓴다. 각 테스트 `@BeforeEach` 의 `reset()` 이 이전 테스트의 대기자를 풀어준다.
- **별도 컨텍스트가 필요한 클래스(프로퍼티가 다르므로):**
  - `JourneyStepETimeoutIntegrationTest`: `@TestPropertySource(properties = "app.journey.reason-timeout=PT0.5S")`
  - `JourneyStepESaturationIntegrationTest`: `app.journey.reason-pool-size=1`, `app.journey.reason-queue-capacity=0`
  - `JourneyStepEDispatchIntegrationTest`: `@MockitoBean ReasonGenerationRunner`(실행기를 거치지 않고 인계 지점을 동기적으로 검증)
- **동기 경계 원칙:** "커밋 전에는 실행되지 않음", "정확히 1회" 같은 부정·횟수 단언은 `ReasonGenerationRunner` mock 의 호출(요청 스레드, 커밋 직후 동기)로 증명하고 `sleep` 에 의존하지 않는다.
- **S_FULL 세션**·Fake 기대 일정은 orchestration 6.0 과 같다(슬롯 3개 `900001/900002/900003`).
- **오류 단언:** `ApiJson.error(result, code)`, `ContractAssertions.assertContractError(result, code, file, pointer)`.

### 6.1 A. Step E 비동기 실행 — 여행자로서, 나는 일정을 받은 뒤 추천 이유가 자동으로 채워지길 원한다. 그 이유는 일정 표시를 기다리지 않고 근거를 보기 위해서다. (TODO-01 4.12 DoD)

- **AC-JR-A1 (정상, 필수) DONE + 슬롯별 저장:** Given 포트 스텁이 슬롯마다 `"이유-{seqNo}"` 를 반환하고 게이트가 열려 있음. When 본인 세션으로 `POST /journeys`. Then ① 201 이고 `data.reasonStatus=="PENDING"`, 모든 `items[].recommendReason==null` ② `awaitReasonStatus(id,"DONE")` ③ `journey_item.recommend_reason` 이 seq 1,2,3 순으로 `이유-1`,`이유-2`,`이유-3` ④ 해당 `journey_id` 의 `reason_generation_failed` 행 0개 ⑤ `ReasonGeneration.generate` 호출 정확히 1회 ⑥ 이어서 `GET /journeys/{id}` 가 `reasonStatus=DONE` 과 같은 이유를 돌려준다.
- **AC-JR-A2 (엣지) 일부 슬롯만:** Given 포트가 seqNo 1·3 만 반환. When JRN-01. Then DONE, 항목 2 의 `recommend_reason` 은 NULL, GET 응답에서 그 키는 존재하며 `null`.
- **AC-JR-A3 (에러, 필수) 포트 실패 → FAILED + event_log 1행, 응답은 201:** Given 포트가 `BusinessException(LLM_CALL_FAILED)`. When JRN-01. Then 201(본문은 A1 과 같은 일정), `awaitReasonStatus(id,"FAILED")`, `event_log` 에 `event_type='reason_generation_failed'` 행이 **정확히 1개**: `user_id`=토큰 sub, `session_id`=요청 세션, `journey_id`=응답 값, `payload` 키가 정확히 `journeyId`,`cause` 이고 `cause=="LLM_CALL_FAILED"`. 모든 `recommend_reason` NULL. GET 응답 `reasonStatus=FAILED`, 응답 어디에도 `cause` 문자열이 없다.
- **AC-JR-A4 (에러) 일반 예외:** Given 포트가 `RuntimeException("비밀-예외-9f2a")`. When JRN-01. Then 201, FAILED, `cause=="PORT_ERROR"`, payload·캡처한 모든 로그 이벤트에 `비밀-예외-9f2a` 가 없다. 로그에 `errorType=RuntimeException` 은 있다.
- **AC-JR-A5 (엣지) 빈 결과:** Given 포트가 `List.of()`(또는 모든 reason 이 공백·미지의 seqNo 만). When JRN-01. Then FAILED, `cause=="EMPTY_RESULT"`, event_log 1행.
- **AC-JR-A6 (에러, 필수) 호출 타임아웃(별도 컨텍스트 0.5s):** Given 포트가 `hang()`. When JRN-01. Then 201 은 지연 없이(타임아웃을 기다리지 않고) 돌아오고, `Eventually` 로 FAILED, `cause=="TIMEOUT"`, event_log 1행, 스텁이 **인터럽트를 받았다**(취소됨). 이어 새 Journey 의 Step E 는 풀이 풀려 DONE 까지 간다.
- **AC-JR-A7 (에러, 필수) 실행기 포화/거절(별도 컨텍스트 pool=1, queue=0):** Given Journey#1 의 Step E 가 게이트에서 대기하며 유일한 스레드를 점유. When 두 번째 JRN-01. Then 201(본문 정상, PENDING), `awaitReasonStatus(#2,"FAILED")`, `cause=="EXECUTOR_REJECTED"`, event_log 1행, **포트는 #2 에 대해 호출되지 않았다**. `release()` 후 #1 은 DONE.
- **AC-JR-A8 (필수) 201 응답은 항상 PENDING:** Given 포트가 즉시 성공을 돌려줌. When JRN-01. Then 응답 `reasonStatus=="PENDING"`, 모든 `recommendReason==null`(Step E 가 응답보다 먼저 끝나도 같다). 이후 DB 는 DONE.
- **AC-JR-A9 (필수) 커밋 경계(Dispatch 컨텍스트, runner mock):** (a) 정상 JRN-01 → `runner.run` **정확히 1회**, 인자 `journeyId`=응답 값, `userId`=토큰 sub, `sessionId`=요청 값, `snapshot.reasonStatus==PENDING`, 그리고 호출 시점에 다른 커넥션(JdbcTemplate)으로 `journey` 행이 보인다(커밋 후). (b) `TransactionTemplate` 안에서 `journeyService.save(...)` 후 `setRollbackOnly()` → `runner.run` **0회**, `journey` 행 0. (c) 제약 위반(예: `region` null 로 조립한 Journey)으로 `save` 가 예외 → 예외 전파, `runner.run` 0회.
- **AC-JR-A10 (필수) 호출 환경:** Given 게이트 스텁. When JRN-01 후 `awaitCalls(1)`. Then 기록된 호출에서 `isActualTransactionActive()==false`, 스레드가 가상 스레드(`isVirtual()==true`), `candidates` 가 빈 목록, `timeline` 값이 응답 `items`/`timing` 과 같다(A11 의 매핑). 가능하면 Hikari 활성 커넥션 0(측정 불가면 생략하고 보고).
- **AC-JR-A11 (단위, 필수) 스냅샷 → TimelineDto:** Given 3항목 스냅샷. When `ReasonGenerationRunner.toTimeline`. Then `departure`·`originTravelMin/Estimated`·`returnTravelMin/Estimated`·`returnArrival=timing.returnArrivalTime`, 슬롯 3개의 `seqNo/placeType/placeRefId/placeName/category/point/arrival/departure/stayMin(=durationMin)/travelToNextMin/travelEstimated/source/sourceUrl` 가 스냅샷과 같다. **엣지:** `returnArrivalTime==null` → 마지막 슬롯 `departure`; `durationMin==null` → `stayMin=0`. **에러:** `timing==null`, `items` 비어 있음, 항목 `arrivalTime==null` 각각 변환 불가 → 러너가 포트를 호출하지 않고 `failReasons(INVALID_TIMELINE)`.
- **AC-JR-A12 (필수) 사용자 컨텍스트 없음:** Given SecurityContext 가 비어 있는 스레드. When `updateReasons`·`failReasons` 호출. Then 예외 없이 완료되고 `CurrentUserProvider` 는 호출되지 않는다(단위: `verifyNoInteractions`; 통합: 비동기 경로 A1·A3 이 이미 증명).
- **AC-JR-A13 (단위) `updateReasons` 의미:** (a) 맵에 있는 seqNo 만 갱신하고 이미 이유가 있던 다른 항목은 값이 보존된다 (b) 맵의 미지 seqNo(99)는 무시 (c) 호출 후 `reasonStatus==DONE` (d) Journey 가 없으면 예외 없이 반환(WARN). 통합에서 같은 내용을 DB 로 확인한다.
- **AC-JR-A14 (단위) 결과 정규화:** 공백-only·빈 문자열 슬롯 제외, 앞뒤 공백 제거, **500자는 유지·501자는 500자로 절단**, 같은 seqNo 중복은 첫 값, 스냅샷에 없는 seqNo 제외, 남는 것이 없으면 `EMPTY_RESULT`.
- **AC-JR-A15 (단위) 저장 실패:** `updateReasons` 가 예외 → 러너가 `failReasons(…, SAVE_FAILED)` 를 호출하고 예외를 전파하지 않는다.
- **AC-JR-A16 (단위, 필수) 이중 실패 비전파:** `failReasons` 도 예외 → 러너·리스너 모두 예외를 던지지 않고 WARN 1줄(`journey.reason.failed` 또는 `…rejected`)만 남긴다.
- **AC-JR-A17 (단위, 필수) 리스너의 거절 처리:** Given `runner.run` 이 `TaskRejectedException`(또는 임의 `RuntimeException`). When `onJourneyCreated`. Then 예외가 나가지 않고 `failReasons(journeyId,userId,sessionId,EXECUTOR_REJECTED)` 가 **정확히 1회**. `failReasons` 가 다시 예외여도 나가지 않는다.
- **AC-JR-A18 (단위·통합) `failReasons`:** `reasonStatus=FAILED` 와 event_log 1행(타입·컬럼 값·payload 2키). Journey 가 없으면 event_log 행도 만들지 않는다. 메서드에 `REQUIRES_NEW` 가 있다(리플렉션).
- **AC-JR-A19 (엣지) 반복 생성:** Given 같은 세션으로 JRN-01 2회, 게이트 열림. Then 서로 다른 두 Journey 모두 DONE, `generate` 호출 2회, 실패 행 0.
- **AC-JR-A20 (필수) 동시 갱신 손실 없음:** Given Journey 를 한 트랜잭션에서 로드(PLANNING)한 채로 두고, 다른 스레드가 `changeStatus(IN_PROGRESS)` 를 커밋. When 원래 트랜잭션이 `markReasonStatus(DONE)` 으로 커밋. Then DB `status=='진행중'` 이 유지되고 `reason_status=='DONE'`(`@DynamicUpdate`). 메모에도 같은 방식으로 반복(`memo` 보존).

### 6.2 G. JRN-02 상세 — 여행자로서, 나는 만든 일정을 다시 열어 보길 원한다. 그 이유는 일정표·지도·추천 이유를 확인하기 위해서다.

- **AC-JR-G1 (정상, 필수) 값 = DB:** Given JRN-01 로 만든 본인 Journey. When `GET /journeys/{id}`. Then 200, `success=true`, `error=null`, `data` 의 `journeyId/title/region/status/durationType/transport/startDate/reasonStatus/memo`, `origin{name,point}`, `timing`(5컬럼 + `returnArrivalTime = 마지막 departure + return_travel_min`, `isEqual`), `items[k]`(`itemId=journey_item.item_id` 포함 18필드), `segments`(3개 `(0,1,origin_travel_min,·)`,`(1,2,…)`,`(2,3,…)`), `routeEstimated`, `mapRoute` 4점 이 DB 행과 같다.
- **AC-JR-G2 (필수) JRN-01 과 같은 키 집합·값:** Given 같은 Journey 의 JRN-01 응답. When GET. Then `ContractAssertions.assertSameShape(getData, createData)` 통과(`items` 길이 3 포함), 값은 `createdAt`/`updatedAt`(ms 이내 허용)을 제외하고 모두 같다.
- **AC-JR-G3 (엣지) 상태별 이유:** `JourneyDbFixtures` 로 `reason_status` PENDING/DONE/FAILED 3행 → 응답 `reasonStatus` 가 같고 DONE 의 `recommendReason` 은 저장된 문구, PENDING·FAILED 의 이유는 null.
- **AC-JR-G4 (엣지) null 안전:** `origin_lat/lng` NULL·`departure_time` NULL·`source` NULL·항목 0개인 행 → 200, `origin==null`·`timing==null`·`items==[]`·`segments==[]`·`mapRoute==[]`, 키는 모두 존재한다.
- **AC-JR-G5 (엣지) 정렬:** `journey_item.seq_no` 를 3,1,2 순으로 삽입 → `items`·`segments`·`mapRoute` 가 seqNo 오름차순.
- **AC-JR-G6 (필수) 쿼리 수:** Given 항목 1개 Journey 와 항목 5개 Journey. When 각각 GET(요청 전 `QueryCounter.clear()`). Then `preparedStatementCount` 가 같고(≤ 2), `collectionFetchCount==0`.
- **AC-JR-G7 (엣지) 완료 항목·메모 반영:** `is_completed=true` 항목·`memo` 값이 `completed`·`memo` 로 나온다.

### 6.3 L. JRN-03 목록 — 여행자로서, 나는 내 여행을 탭별로 보길 원한다. 그 이유는 계획중·진행중·종료 여행을 구분해 이어 가기 위해서다.

- **AC-JR-L1 (정상, 필수):** Given 사용자 A 의 Journey 3개(PLANNING 2·IN_PROGRESS 1, 항목 수 3·1·5, `updated_at` 서로 다름)와 사용자 B 의 Journey 1개. When A 토큰으로 `GET /journeys`(쿼리 없음). Then 200, A 의 3개만, `updated_at` 내림차순, `itemCount` 가 3·1·5, 각 원소 키가 정확히 `journeyId,title,region,status,startDate,itemCount`. B 의 `journeyId` 는 응답 어디에도 없다.
- **AC-JR-L2 (정상) status 필터:** `status=PLANNING` → 2개, `IN_PROGRESS` → 1개, `COMPLETED` → `data==[]`(200).
- **AC-JR-L3 (정상/에러) userId:** `userId=<본인>` → L1 과 같은 결과. `userId=<타인>` → 403 `FORBIDDEN`. `userId=<존재하지 않는 값>` → 403. `userId=` 또는 공백 → 400 `INVALID_REQUEST`. (서비스 단위: 불일치 시 `assertOwner` 호출)
- **AC-JR-L4 (에러) status 허용값 밖:** `DONE`, `planning`, `계획중`, 빈 문자열 → 400 `INVALID_REQUEST`.
- **AC-JR-L5 (엣지):** Journey 가 0개인 사용자 → 200 `[]`. 항목 0개 Journey 는 `itemCount==0` 으로 포함된다.
- **AC-JR-L6 (필수) N+1 없음:** Given 항목 1개 Journey 1건만 가진 사용자 U1 과 항목 1~6개 Journey 10건을 가진 U2. When 각각 목록 호출(필터 없음·`status` 있음 두 경우). Then `preparedStatementCount` 가 U1·U2 에서 **같고 1**, `entityLoadCount==0`, `collectionFetchCount==0`.
- **AC-JR-L7 (엣지) 승격 연속성:** 게스트로 Journey 생성 → AUTH-01 승격 → 새 토큰으로 목록 → 기존 Journey 가 보인다.
- **AC-JR-L8 (정상) 전이와 연동:** PLANNING 목록에 있던 Journey 를 JRN-04 로 IN_PROGRESS 로 바꾸면 PLANNING 목록에서 사라지고 IN_PROGRESS 목록 맨 앞에 나온다.

### 6.4 S. JRN-04 상태 전이 — 여행자로서, 나는 여행을 시작하고 끝내고 싶다. 그 이유는 R-3 탭과 진행 화면이 상태를 따르기 때문이다.

- **AC-JR-S1 (정상, 필수) 두 번의 전이:** Given PLANNING 인 본인 Journey. When `PATCH …/status {"status":"IN_PROGRESS"}`. Then 200, `data` 키 6개, `status=="IN_PROGRESS"`, `itemCount` 정확, DB `status='진행중'`. When 이어 `{"status":"COMPLETED"}`. Then 200, DB `'종료'`.
- **AC-JR-S2 (에러, 필수) 위반 전이 409:** 현재 상태 × 요청 상태 9조합 중 허용 2개(PLANNING→IN_PROGRESS, IN_PROGRESS→COMPLETED)를 뺀 7개(건너뛰기 PLANNING→COMPLETED, 역행 IN_PROGRESS→PLANNING·COMPLETED→IN_PROGRESS·COMPLETED→PLANNING, 같은 상태 3종) 모두 → 409 `INVALID_STATUS_TRANSITION`, DB `status`·`updated_at` 불변.
- **AC-JR-S3 (에러) 본문 검증 400:** 본문 없음, `{}`, `{"status":null}`, `{"status":"DONE"}`, `{"status":"진행중"}` → 400 `INVALID_REQUEST`(null 은 메시지에 `status`), DB 불변.
- **AC-JR-S4 (에러) 우선순위:** 남의 Journey 에 위반 전이 → **403**(409 아님). 없는 Journey + 잘못된 본문 → **400**(404 아님). 없는 Journey + 올바른 본문 → 404.
- **AC-JR-S5 (정상) `updated_at` 갱신:** 전이 후 DB `updated_at` 이 호출 전보다 크다. 요약 응답에는 `items`·`createdAt` 키가 없다.
- **AC-JR-S6 (단위) 변경 감지:** 서비스가 `journeyRepository.save` 를 호출하지 않고 엔티티 상태만 바꾼 채 요약 DTO 를 돌려준다(`itemCount == items.size()`).

### 6.5 M. JRN-05 메모 — 여행자로서, 나는 오늘의 기억을 한 줄 남기고 싶다. 그 이유는 여행기(Step F)의 재료가 되기 때문이다.

- **AC-JR-M1 (정상, 필수):** Given 본인 Journey. When `PUT …/memo {"memo":"오늘 단풍이 좋았다"}`. Then 200, `data` 가 `JourneyResponseDto` 17키이며 `memo` 가 저장 값, DB `journey.memo` 동일, 응답 `updatedAt` 이 호출 전 `updatedAt` 이상이고 DB `updated_at` 과 1초 이내, 이어 GET 의 `memo` 도 같다. `status`·`title`·`items`·`reasonStatus` 는 호출 전과 같다.
- **AC-JR-M2 (엣지, 필수) 경계:** 한글 500자 → 200 저장. 501자 → 400 `INVALID_REQUEST`, 메시지 `memo: 메모는 500자 이하여야 합니다.`, DB 불변.
- **AC-JR-M3 (엣지) null·빈 값:** 기존 메모가 있는 상태에서 `{"memo":null}` 과 `{}` → 200, DB `memo IS NULL`(전체 교체). `{"memo":""}` → 200, 빈 문자열 그대로(트리밍 없음). 공백 문자열도 그대로.
- **AC-JR-M4 (정상) 덮어쓰기·특수 문자:** 두 번 PUT → 마지막 값. 줄바꿈·HTML 문자(`<script>`)·한글·이모지가 변형 없이 저장·응답된다. 이모지 250개(UTF-16 500단위)는 통과, 251개는 400(길이 기준 고정, 7.3 A5).
- **AC-JR-M5 (에러) 본문 형식:** `{"memo":{"a":1}}`, 본문 없음, 깨진 JSON → 400 `INVALID_REQUEST`, DB 불변.
- **AC-JR-M6 (필수) 로그 비노출:** 성공·실패 경로에서 캡처한 모든 로그 이벤트에 메모 문자열(`비밀메모-3c1d`)이 없다.
- **AC-JR-M7 (단위) flush 순서:** `updateMemo` 가 `journey.updateMemo` → `journeyRepository.flush()` → `JourneyResponseDto.from` 순서로 호출한다(InOrder).

### 6.6 T. 응답 시각 — 프론트엔드(①)로서, 나는 모든 시각이 같은 오프셋으로 오길 원한다. 그 이유는 화면 시간 계산을 단순하게 하기 위해서다.

- **AC-JR-T1 (단위, 필수) 정규화:** Given 시각을 `Z`, `+00:00`, `-05:00`, `+09:00` 로 섞어 채운 Journey/항목. When `JourneyResponseDto.from`. Then `timing.departureTime`, `timing.returnArrivalTime`, `items[*].arrivalTime/departureTime`, `createdAt`, `updatedAt` 의 오프셋이 모두 **정확히 `+09:00`**, `toInstant()` 는 원본과 같고 `returnArrivalTime` 은 마지막 출발 + 귀가 분과 같은 순간이다. null 시각은 null. `startDate` 불변.
- **AC-JR-T2 (통합, 필수) DB 에서 다시 읽은 시각:** Given `JourneyDbFixtures` 가 `departure_time='2026-10-17 00:00:00+00'`(UTC 표기), 항목 `arrival_time/departure_time` 도 UTC 표기로 삽입. When GET. Then 응답 문자열이 `2026-10-17T09:00:00+09:00` 형태로 `+09:00` 으로 끝나고, `jdbc.queryForObject(…, OffsetDateTime.class)` 로 **직접 읽은** `departure_time`·항목 시각·`created_at`·`updated_at` 과 **같은 순간**(`toInstant` 동일)이다.
- **AC-JR-T3 (정상) JRN-01·05 응답:** JRN-01 응답의 `createdAt`·`updatedAt` 을 포함한 모든 시각 문자열이 `+09:00` 으로 끝난다(JVM 기본 시간대와 무관). JRN-05 응답의 `updatedAt` 도 같다.
- **AC-JR-T4 (회귀) 기존 값 불변:** orchestration AC-A2·A3 의 시각 관계(`arrival_{k+1}=departure_k+travel`)와 `isEqual` 단언이 그대로 통과한다.

### 6.7 W. 보안 · 웹 — 운영자로서, 나는 남의 여행에 접근할 수 없길 원한다. 그 이유는 위치·메모가 노출되지 않게 하기 위해서다. (JRN-02~05 모두; WebMvc `JourneyManageControllerWebMvcTest` + 통합)

- **AC-JR-W1 (필수) 401:** 토큰 없음·만료·위조(`JwtTestSupport.expiredAndInvalidTokens`) → 4개 엔드포인트 모두 401 `UNAUTHORIZED`, `WWW-Authenticate: Bearer`. WebMvc: `JourneyService` 상호작용 0, 통합: DB 불변.
- **AC-JR-W2 (필수) 403:** Given 사용자 A 의 Journey. When B 토큰으로 GET / PATCH / PUT. Then 403 `FORBIDDEN`, `data=null`, 본문에 A 의 `userId`·`title`·`memo` 가 없다(`assertNoLeak`), PATCH·PUT 은 DB 불변.
- **AC-JR-W3 (필수) 404:** 존재하지 않는 UUID → JRN-02/04/05 모두 404 `JOURNEY_NOT_FOUND`, 메시지가 계약 값과 같다. 소유자 NULL Journey → 403.
- **AC-JR-W4 (에러) 경로 형식:** `/journeys/abc`(UUID 아님) → 400 `INVALID_REQUEST`(404·500 아님). 서비스 호출 0.
- **AC-JR-W5 (에러) 사칭 방지:** B 토큰 + `X-User-Id: <A>` 로 A 의 Journey → 403. JRN-03 에서 B 토큰 + `userId=<A>` → 403. 토큰 없이 헤더만 → 401.
- **AC-JR-W6 (정상) 승격 연속성:** 게스트로 만든 Journey 를 AUTH-01 승격 후 새 회원 토큰으로 GET/PATCH/PUT → 200.
- **AC-JR-W7 (WebMvc 변환):** 컨트롤러가 `get(UUID)`·`listByUser(userIdOrNull, statusOrNull)`·`changeStatus(UUID, status)`·`updateMemo(UUID, memo)` 를 올바른 인자로 1회 호출하고 200 + `ApiResultDto.ok` 로 감싼다. 서비스가 `BusinessException`(`JOURNEY_NOT_FOUND`/`FORBIDDEN`/`INVALID_STATUS_TRANSITION`/`INVALID_REQUEST`)이면 404/403/409/400, `IllegalStateException` 이면 500 `INTERNAL_ERROR`(기본 메시지).
- **AC-JR-W8 (필수) 응답 비노출:** 성공·실패 모든 응답 본문에 토큰, 다른 사용자의 `userId`, 스택트레이스가 없다.
- **AC-JR-W9 (단위) 서비스 인가:** `get/changeStatus/updateMemo` 가 조회 → `assertOwner` → 변경 순서이고, `assertOwner` 가 `BusinessException(FORBIDDEN)` 을 던지면 엔티티가 변경되지 않는다. 소유자 null → `assertOwner(null)`.

### 6.8 C. 계약 파일 — 프론트엔드(①)로서, 나는 계약 JSON 으로 MSW 를 만들고 싶다. 그 이유는 서버 응답과 어긋나지 않기 위해서다.

- **AC-JR-C1:** `journey.get.json`, `journey.list.json`, `journey.status.json`, `journey.memo.json` 이 JSON 으로 파싱된다. 각 `request.method/path` 가 2.1 과 같다.
- **AC-JR-C2 (필수):** `get.responses.200.data`·`memo.responses.200.data` 의 키 집합이 `JourneyResponseDto` 17개 구성요소(`items[*]` 18, `origin` 2, `timing` 6, `segments[*]` 4, `mapRoute[*]` 2)와 같고 `journey.create.json` `/responses/201/data` 와 `assertSameShape` 통과.
- **AC-JR-C3:** `list.responses.200.data[*]`·`status.responses.200.data` 키가 `JourneySummaryResponseDto` 6개와 같다.
- **AC-JR-C4 (필수) 실제 응답 = 계약:** 통합: 실제 JRN-02/03/04/05 응답 `data` 가 해당 계약 예시와 `assertSameShape`. WebMvc: 계약 예시를 DTO 로 구성해 서비스 mock 이 돌려주면 응답 JSON 이 예시와 값까지 같다.
- **AC-JR-C5:** 계약의 오류 예시(`400`, `401`, `403`, `404`, `409`)의 `code`·`message` 가 `ErrorCode` 기본 메시지/2.3 검증 문구와 같고 실제 응답이 `assertContractError` 를 통과한다.
- **AC-JR-C6:** 예시 정합성: `get` 200 은 `reasonStatus=DONE` 이고 모든 `recommendReason` 이 비어 있지 않다. `variants.pending` 은 PENDING·모든 이유 null, `variants.failed` 는 FAILED·모든 이유 null. 시간 관계(`arrival(n+1)=departure(n)+travelTimeToNextMin(n)`, `returnArrivalTime=마지막 departure+returnTravelMin`)와 `segments.size()==items.size()`, `mapRoute.size()==items.size()+1`, 시각 오프셋 `+09:00`.
- **AC-JR-C7:** `journey.create.json` 의 키 집합과 `journey.stub.json` 이 변경 없이 기존 AC-H1·H3·G8 을 통과한다.

### 6.9 E. 엔티티 메서드 직접 커버 — 개발자로서, 나는 이 슬라이스가 쓰는 도메인 메서드가 테스트로 고정되길 원한다. 그 이유는 `journey/entity` 라인 커버리지(89.3%)의 빈 곳이 이 메서드들이기 때문이다. (`JourneyMutationMethodsTest`, Spring 없음)

- **AC-JR-E1 `rename`:** 값이 바뀌고 다른 필드는 불변. `null` 도 그대로 반영(title 은 nullable 컬럼).
- **AC-JR-E2 `updateMemo`:** 값·`null`·빈 문자열·500자 문자열이 그대로 저장된다(길이 검증은 DTO 몫임을 확인).
- **AC-JR-E3 `changeStatus`(필수):** 9조합 — 허용 2(PLANNING→IN_PROGRESS, IN_PROGRESS→COMPLETED)는 상태가 바뀌고, 나머지 7은 `BusinessException(INVALID_STATUS_TRANSITION)` 이며 상태 불변. `changeStatus(null)` 도 같은 예외(NPE 아님).
- **AC-JR-E4 `markCompleted`/`unmarkCompleted`:** false→true, true→false, 반복 호출 멱등, 다른 항목·필드 불변.
- **AC-JR-E5 `updateReason`:** 값·`null`·덮어쓰기. 다른 필드 불변.
- **AC-JR-E6 `markReasonStatus`:** PENDING→DONE→FAILED 값이 그대로 저장된다.
- **AC-JR-E7 구조:** `Journey`·`JourneyItem` 에 `public set*` 0개, public 필드 0개(기존 AC-N4 유지). 두 클래스에 `@DynamicUpdate` 가 있다.
- **AC-JR-E8 `JourneyStatus.canChangeTo`:** `null` → false, 3×3 매트릭스(허용 2).

### 6.10 D. 의존 · 구조 — 리뷰어로서, 나는 계층 경계가 소스 수준에서 지켜지길 원한다. 그 이유는 비동기 도입이 경계를 흐리지 않게 하기 위해서다. (`JourneyReadDependencyRulesTest`, 소스 텍스트 스캔 + 리플렉션, 작업 디렉터리 `server/`)

- **AC-JR-D1:** `journey/{service,entity,dto}/**/*.java` 에 `com.npjourney.pipeline` import 가 없다(기존 AC-G6 유지, 새 파일 포함).
- **AC-JR-D2 (필수):** `journey/event` 소스는 정확히 2개(`JourneyCreatedEventListener`, `ReasonGenerationRunner`). 이 패키지의 `com.npjourney.pipeline` import 는 `pipeline.port.ReasonGeneration`, `pipeline.dto.TimelineDto`, `pipeline.dto.TimelineSlotDto`, `pipeline.dto.ReasonResultDto` **뿐**이다(`orchestration`·`engine`·`fake`·다른 포트 금지). `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data` import 가 없다.
- **AC-JR-D3:** `journey/controller` 의 모든 파일에 `.repository.`, `.entity.`, `jakarta.persistence`, `org.springframework.data` import 가 없다(기존 AC-G4 유지). `JourneyManageController` 는 `com.npjourney.pipeline` import 가 없다. `JourneyController` 는 `pipeline.orchestration.JourneyOrchestrator` 만 import 한다.
- **AC-JR-D4 (필수):** `JourneyManageController` 의 인스턴스 필드는 `JourneyService` 하나이고 메서드 시그니처에 엔티티가 없으며 `updateReasons`·`failReasons` 를 호출하지 않는다(소스에 해당 식별자 없음).
- **AC-JR-D5 (필수) 트랜잭션 어노테이션:** `JourneyService` 클래스 `readOnly=true`. `save`·`changeStatus`·`updateMemo`·`updateReasons` 에 `@Transactional`(readOnly=false), `failReasons` 에 `propagation=REQUIRES_NEW`. `get`·`listByUser` 에는 메서드 수준 쓰기 `@Transactional` 이 없다. `save` 오버로드가 없다.
- **AC-JR-D6:** `JourneyCreatedEvent` 의 구성요소 타입은 `UUID`, `String`, `String`, `JourneyResponseDto` 뿐이다(엔티티·pipeline 타입 없음).
- **AC-JR-D7:** `journey/dto` 새 3종은 `record` 이고 `journey.entity`·`common.embeddable` 을 import 하지 않는다(기존 AC-G5 유지: 해당 import 는 `JourneyResponseDto`·`JourneyItemResponseDto` 둘뿐).
- **AC-JR-D8:** `@TransactionalEventListener` 는 `JourneyCreatedEventListener.onJourneyCreated` 하나(phase `AFTER_COMMIT`, `fallbackExecution=false`). `@Async` 는 `ReasonGenerationRunner.run` 하나이고 값이 `stepEExecutor`.
- **AC-JR-D9 (`AsyncConfig`, `ApplicationContextRunner`):** `stepEExecutor` 빈이 `ThreadPoolTaskExecutor` 이고 기본 `corePoolSize==maxPoolSize==2`, `queueCapacity==50`, 스레드 이름 접두 `step-e-`. 프로퍼티(`app.journey.reason-pool-size=1`, `reason-queue-capacity=0`)로 바뀐다.
- **AC-JR-D10:** `@ActiveProfiles("fake")` 컨텍스트에 `JourneyCreatedEventListener`·`ReasonGenerationRunner` 빈이 각 1개이고 `JourneyEngine`·`Clock` 빈은 1개다(기존 AC-Q4 유지).

### 6.11 X. 회귀 — 개발자로서, 나는 기존 보장이 그대로이길 원한다. 그 이유는 Step E 가 생성 흐름의 경계를 흔들지 않아야 하기 때문이다.

- **AC-JR-X1 (필수) 외부 호출은 트랜잭션 밖:** 기존 orchestration AC-T1(`CandidateSearch`·`TravelTimeService`·`GeocodeClient` 호출이 `isActualTransactionActive()==false`)이 **수정 없이** 통과한다. 추가로 `ReasonGeneration` 호출도 `false` 다(A10).
- **AC-JR-X2:** 기존 AC-T3(오케스트레이터 계열에 `@Transactional` 없음, `JourneyService` 클래스 readOnly·`save` 쓰기)·AC-G1~G3·AC-O9(`JourneyOrchestrator` 에 `ReasonGeneration` 필드 없음)이 통과한다. `pipeline/orchestration` 소스 7개가 변경되지 않는다(리뷰: `git diff` 비어 있음).
- **AC-JR-X3:** 기존 JRN-01 통합 AC(A2~A9, A11~A13, B, C, D, F, R, T)는 게이트 기본 닫힘 상태에서 **단언 변경 없이** 통과한다. 교체 대상은 8.7 의 표뿐이다.
- **AC-JR-X4:** `./gradlew check`(전체 테스트 + JaCoCo LINE·BRANCH ≥ 80%)가 통과한다. `session/**`·`user/**`·`pipeline/{engine,port,dto,fake}/**` 변경 없음.

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- **프로젝트 내부(재사용):** `CurrentUserProvider.require/assertOwner`(`JwtCurrentUserProvider`), `SessionConditionService.getOwnedSession`(404→403 패턴, 소유자 NULL 처리), `ConditionConflictEvents`(event_log 팩토리 선례), `EventLog.of`, `EventLogRepository`, `JourneyRepository.findWithItemsByJourneyId`(@EntityGraph, 미사용이던 것), `Journey.changeStatus/updateMemo/rename/markReasonStatus`, `JourneyItem.updateReason/markCompleted/unmarkCompleted`, `JourneyResponseDto.from`, `GlobalExceptionHandler`(검증·타입 불일치→400), `FakeReasonGeneration`, `JourneyPortStubs`·`JourneyIntegrationSupport`.
- **코드 확인(사실 대조):** `@Async`·`@EnableAsync`·`TransactionalEventListener`·`ApplicationEventPublisher` 사용처 0건, `common/config` 에는 `SecurityConfig` 뿐. DB `set_updated_at()` 트리거가 매 UPDATE 마다 `updated_at=now()` 를 덮어씀. `JourneyStatus.canChangeTo` 는 `ordinal+1` 만 허용(`null` 도 false). `@WebMvcTest(JourneyController.class)` 는 새 컨트롤러를 스캔하지 않아 영향 없음. `journey/controller` 의 `controllerImportsOnlyOrchestratorFromPipeline` 은 파일마다 `containsOnly(JourneyOrchestrator)` 라서 pipeline import 가 없는 새 컨트롤러가 이 테스트를 깨뜨린다(QA 갱신 대상). `CountingReasonGeneration` 이 `List.of()` 를 반환하므로 Step E 가 실제로 돌면 FAILED + event_log 가 생긴다.
- **GitHub 검색·공식 문서 조회:** 수행하지 않았다(웹 접근 미사용, 표준 Spring/JPA/JDK 21 기능만 사용). 따라서 다음은 **가정**이며 S4/S5 테스트가 확인한다: ① `AFTER_COMMIT` 리스너 예외는 커밋 호출자에게 전파된다(Spring 6.1+, → AC-JR-A7·A17 이 요구하는 구조의 이유). ② `afterCommit` 단계에서 `REQUIRES_NEW` 가 실제 새 트랜잭션을 연다(AC-JR-A7 DB 확인). ③ `ThreadPoolTaskExecutor(queueCapacity=0)` 가 `SynchronousQueue` 로 즉시 거절한다(A7). ④ Hibernate Statistics 를 런타임에 켤 수 있다(L6·G6). ⑤ `@Value("…:PT30S")` 가 `Duration` 으로 변환된다. ⑥ `cast(count(i) as integer)` 가 생성자 표현식에 맞는다(2.9 대체안 있음). ⑦ `MethodArgumentTypeMismatchException` 이 부모 핸들러에서 400 `INVALID_REQUEST` 가 된다(W4). ⑧ `@DynamicUpdate` + `@UpdateTimestamp` 조합에서 다른 컬럼 덮어쓰기가 사라진다(A20). ⑨ Boot 4.1.1 의 `applicationTaskExecutor` 가 `@ConditionalOnMissingBean(Executor)` 이다(8.5 #4).
- 계획 문서(TODO-01)에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 오케스트레이터 제안 처리 (채택 · 수정 · 기각)

| # | 제안 | 처리 | 이유 |
|---|---|---|---|
| P1 | 별도 `JourneyManageController`, `JourneyController` 불변 | **채택** | `JourneyController` 단일 필드 규칙(AC-G4)과 병렬 슬라이스 충돌을 피한다. 대안(한 컨트롤러에 합치기)은 CSD·API 문서의 표기와는 맞지만 기존 AC 를 더 깨뜨리고 같은 파일을 여러 슬라이스가 만지게 한다. 갱신할 테스트는 import 검사 한 곳(8.7) |
| P2 | `get/listByUser/changeStatus/updateMemo/updateReasons/failReasons`, 새 의존 3개 | **수정** | `updateReasons` 는 "맵에 있는 seqNo 만" 의미로 못 박음(EDT-02/06 이 변경 항목만 재사용). `failReasons` 에 `userId/sessionId/cause` 와 `REQUIRES_NEW` 추가(거절 경로·event_log 컬럼). 이벤트 발행은 `save` 안(시그니처 불변). `JourneyCreatedEvent`·`ReasonFailureCause` 는 `journey/service` 에 둔다(2.4) |
| P3 | DTO 변환에서 +09:00 정규화 | **채택** | 엔티티·DB 불변, 모든 API 가 같은 `from` 경유. 헬퍼는 package-private `ResponseTimes` 로 중복 방지(ADR-0053) |
| P4 | `@Async("stepEExecutor")`+AFTER_COMMIT, 가상 스레드 타임아웃, 거절 불가 실행기, `AsyncConfig` | **수정** | (a) 리스너(요청 스레드, 제출만)와 러너(`@Async`)를 **두 빈으로 분리**해 제출 거절을 잡는다 — 한 빈에 `@Async` 를 붙이면 `TaskRejectedException` 이 `save` 밖으로 나가 201 이 500 이 된다. (b) 큐는 **무제한이 아니라 유한(50)** + 거절은 FAILED 로 기록: 무제한 큐는 PENDING 이 무한정 쌓이고 메모리를 소모하며 backend-patterns 스킬도 유한 큐를 요구한다. "거절 불가" 대신 "거절돼도 201 + FAILED" 로 보장한다. (c) 이벤트 레코드를 `journey/event` 가 아니라 `journey/service` 에 두어 `service↔event` 패키지 순환을 피한다(리스너·러너는 `journey/event`) |
| P5 | JRN-03 `userId` 선택, 불일치 403, status 분리 메서드, 집계 쿼리 | **채택** | 7.2 #1. 쿼리는 2.9 |
| P6 | `JourneyStatusUpdateRequestDto`, 요약 응답, `@Size(500)` memo, 새 ErrorCode 없음 | **채택** | 검증 메시지를 어노테이션에 명시해 계약 문구를 고정(2.3) |
| P7 | Flyway 없음 | **채택** | 3장 근거 |
| P8 | ADR 0052·0053 | **채택** | 7.6. `@DynamicUpdate` 는 되돌리기 쉬워 ADR 대상이 아니다(7.3 A7) |

오케스트레이터의 "확인된 사실" 10건은 모두 코드와 대조했고 다음 보강이 있다: **#6** DB 트리거가 `updated_at` 을 다시 덮어쓰므로 응답 `updatedAt`(flush 시점 JVM 시각)과 DB 값이 완전히 같지 않다(7.3 A6). **#8** 확인했고 두 빈 분리로 해결(P4a). **#10** 게이트 기본 닫힘으로 기존 단언 보호(6.0, 8.7).

### 7.2 문서 간 충돌 해소 기록

1. **API 설계서 JRN-03 "userId 필수" ↔ TODO-01 4.12 "토큰 사용자" ↔ TODO-01 4.5 "query 의 userId 는 토큰과 같아야 한다".** → `userId` 를 **선택**으로 완화: 생략하면 토큰 사용자, 있으면 토큰과 같아야 하며 다르면 403(존재하지 않는 값도 403 — 존재 여부를 알려 주지 않는다. USR-04 의 "404 먼저" 선례와 다르지만 사칭 판별 정보를 줄이는 쪽을 택했다). 필수로 보내는 클라이언트도 그대로 동작한다. 문서 갱신 대상(8.5 #7). 사용자 확인 권장(7.4 #4).
2. **API 설계서 JRN-05 경로 `{id}` ↔ api-design 스킬 `{journeyId}`.** → `{journeyId}`(URL 동일).
3. **API 설계서 JRN-02~05 "컨트롤러 → JourneyController → JourneyService.*" ↔ 코드의 `JourneyController` 단일 필드(orchestration AC-G4).** → 새 `JourneyManageController`(P1). CSD 9.1 표기 갱신(8.5 #7).
4. **CSD 9.2 `updateReasons(journeyId, reasons)` ↔ `journey/service` 의 pipeline import 금지(AC-G6).** → `Map<Integer,String>`(seqNo→문구). `ReasonResultDto` 변환은 러너가 한다.
5. **CSD 11.1 "Step E 실패 시 `recommendReason` 을 NULL 로 저장" ↔ 이 설계.** 일치: FAILED 일 때 이유 컬럼은 건드리지 않으며 원래 NULL 이다.
6. **orchestration 7.5 #1 "save 안(또는 Orchestrator)에서 이벤트 발행".** → `save` 안으로 확정(오케스트레이터 수정 금지).
7. **ports 7.2 #9·7.4 #5 / 포트 javadoc "후보에 없는 슬롯은 슬롯 값만으로 프롬프트".** → `candidates=List.of()` 호출은 포트 계약 안이다(7.3 A4, ③ 확인 7.5).
8. **orchestration 2.8 "DB 에서 읽은 값은 UTC 오프셋일 수 있다 → journey-read 가 결정".** → 변환 계층에서 +09:00 확정(ADR-0053).
9. **backend-patterns 스킬 "큐도 유한하게" ↔ 오케스트레이터 "큐 무제한 또는 거절 불가".** → 유한 채택(P4b).

범위를 바꾸는 충돌(포트·`pipeline.dto` 계약 변경 필요)은 **발견하지 못했다. 정지 요청 없음.**

### 7.3 채택한 가정

| # | 가정 | 근거 · 영향 |
|---|---|---|
| A1 | Step E 실행기: 풀 2, 큐 50 | 로컬 LLM 동시 처리 한도 미확정(CSD 10.4 "한도에 맞춘다"). 코드 기본값 + 프로퍼티. ③ 확정 시 값만 교체 |
| A2 | 호출자 타임아웃 30초 | TODO-01 에 reason 목표 시간이 없다(display 10초만). LLM 로컬 호출 상한 가정. 포트 자체 타임아웃은 이보다 짧게(7.5) |
| A3 | 가상 스레드 + `Future.get(timeout)` | JDK 21 표준, 새 의존성 없음. 포트가 인터럽트를 무시하면 취소 후에도 가상 스레드가 남을 수 있다(풀 한도를 일시 초과) — 감수 |
| A4 | Step E 후보 목록은 빈 목록 | `save` 시그니처 유지·오케스트레이터 수정 금지 + 후보는 DB 에 없다. 대안 비교는 아래 표. ③ 프롬프트 품질 확인 필요(7.5) |
| A5 | memo 길이는 `String.length()`(UTF-16) 기준 500, 하드 제한 | API 문서는 "500자 권장". 이모지는 2단위. 코드포인트 기준으로 바꾸면 검증기가 필요해 KISS 로 단순 `@Size` |
| A6 | 응답 `updatedAt` 은 flush 시점 JVM 시각, DB `updated_at` 은 트리거 `now()` | 두 값이 수 ms~초 차이 날 수 있다. 테스트는 1초 허용. GET 은 DB 값을 돌려준다 |
| A7 | `@DynamicUpdate`(Journey·JourneyItem) | Step E 의 짧은 트랜잭션이 로드 후 커밋 사이에 사용자 상태·메모 변경과 겹쳐도 전체 컬럼 덮어쓰기(상태 되돌림)가 없게 한다. 낙관적 락(`@Version`)은 Flyway·재시도가 필요해 채택하지 않는다 |
| A8 | Step E 완료도 `updated_at` 갱신 → 목록 정렬에 반영 | DB 트리거 동작. 정렬 안정성이 문제가 되면 후속에서 `reason_status` 변경은 트리거 제외 검토 |
| A9 | 같은 Journey 에 Step E 가 중복 실행되지 않는다 | `save` 1회 = 이벤트 1회. 재시도·재처리 없음. EDT 슬라이스가 재사용할 때 중복 방지를 정한다 |
| A10 | FAILED 에서 재시도 API·자동 재시도 없음 | 범위 밖. 프론트는 기본 문구로 표시 |
| A11 | JRN-04 전이는 부수 효과 없음 | `journey_status_changed` 이벤트(09 시트 "제안")를 기록하지 않는다. 필요 시 후속 |
| A12 | `GET /journeys` 정렬 동률은 정의하지 않는다 | `updated_at` 마이크로초 동률은 사실상 없음. 테스트는 시각을 다르게 둔다 |

**A4 후보 목록 대안 비교**

| 안 | 내용 | 장점 | 단점 | 판단 |
|---|---|---|---|---|
| (a) 스냅샷 + 빈 후보 | 이벤트의 `JourneyResponseDto` → `TimelineDto`, `candidates=[]` | 오케스트레이터·`save` 시그니처 불변, DB 재조회 0, 결정적 | 난이도·tags 등 후보 부가정보 없이 슬롯 값(이름·카테고리·출처·시각)만으로 프롬프트 | **채택** |
| (b) 후보 재검색 | 러너가 `CandidateSearch.search(session)` 재호출 | 후보 정보 풍부 | ③ Step B 를 한 번 더 실행(비용·비결정), 세션을 다시 읽어야 함, 결과가 생성 시점과 달라질 수 있음 | 기각 |
| (c) 장소 해석 | 슬롯마다 `PlaceResolver.resolve(PlaceRef)` | 스냅샷 값 기반 | ④ 포트 의존 추가·장소 삭제 시 `PLACE_NOT_FOUND` 처리 필요, n 회 DB 읽기 | 후속 후보(리스너의 `candidatesFor` 한 곳만 바꾸면 됨) |
| (d) 후보를 save 로 전달 | `save(…, candidates)` 오버로드 | 후보 보존 | 오케스트레이터 수정 필요 + `journey/service` 가 pipeline 타입 import(AC-G6 위반) | 기각(금지 영역) |

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ② 통합·① | **PENDING 고착.** 서버 재시작·DB 장애로 `failReasons` 도 실패하면 상태가 PENDING 으로 남는다(인메모리 실행기는 재시작 시 대기 작업 유실) | 이번에는 복구 없음. 제안: 프론트가 PENDING 60초 초과 시 FAILED 와 같이 표시 + 후속에서 기동 시 "PENDING 이고 N분 지난 Journey → FAILED" 정리. 사용자 판단 필요(범위 확대 여부) |
| 2 | ③ | 후보 빈 목록(A4)으로 프롬프트 품질이 충분한지, `candidates` 빈 목록에서 구현체가 정상 동작하는지 | 포트 계약 허용. ③ 합류 시 확인, 부족하면 안 (c) |
| 3 | ③·② | 풀 크기(2)·큐(50)·타임아웃(30s) 실측 | 가정. 4.13 측정 후 조정 |
| 4 | ①·② | JRN-03 `userId` 선택화(7.2 #1) | 선택으로 구현. 필수 유지를 원하면 `required=true` 한 줄 + 누락 400(AC-JR-L3 수정) |
| 5 | ② 7주차 | 진행중 Journey 1개 제한 | 이번 범위 아님. JRN-04 에 제한 없음 |
| 6 | ② | 목록 페이지네이션 | 미적용(스킬 "파일럿 규모") |
| 7 | ② | 메모 코드포인트 기준 길이(A5), 메모 트리밍 정책 | 현재 가정 고정 |
| 8 | ②·분석 | `journey_status_changed` 이벤트(제안) 기록 | 기록 안 함(A11) |

### 7.5 다음 슬라이스·담당 인계

1. **① 프론트(MSW·폴링):** 계약 JSON 4개(8.5 #1). JRN-01 201 은 항상 `reasonStatus=PENDING`·이유 null. 이후 `GET /journeys/{id}` 를 **2~3초 간격**으로 폴링해 `DONE`/`FAILED` 에서 멈춘다. 최대 대기 약 30초(타임아웃) + 큐 대기. FAILED 이거나 PENDING 이 60초를 넘으면 DB 필드 기본 문구로 표시한다(7.4 #1). 이유 문구·메모는 **텍스트로만 렌더링**(HTML 해석 금지). 시각은 항상 `+09:00`. JRN-03 `userId` 는 생략해도 된다. 상태 변경 409 시 현재 상태를 다시 조회.
2. **③ Step E 구현체:** `ReasonGeneration.generate(timeline, candidates)` 는 `@Async` 실행기의 **가상 스레드**에서 호출되며 트랜잭션·SecurityContext·MDC 가 없다. `candidates` 는 **빈 목록**이다(슬롯 값만으로 프롬프트). 자체 타임아웃은 30초(호출자) 보다 짧게. 실패는 `BusinessException(LLM_CALL_FAILED)`. 성공한 슬롯만 반환해도 된다(없는 seqNo 는 NULL). 반환 문구는 500자로 잘리고 공백은 제거된다. `llm_call` event_log 는 ③ 데코레이터 소관.
3. **edit/replan(EDT-02·06):** `JourneyService.updateReasons(journeyId, Map)` 는 맵에 있는 seqNo 만 갱신한다(변경 항목만 재사용 가능). 같은 `stepEExecutor`·러너 재사용 시 `reasonStatus` 를 PENDING 으로 되돌리는 도메인 메서드와 중복 실행 방지(A9)를 그쪽 Handoff 에서 정한다. `JourneyService.save` 는 EDT 와 무관하게 불변.
4. **4.13 측정:** 러너가 `elapsedMs` 로그를 남긴다. `journey.create.reason_ms`(생성 시작~추천 이유 완료)는 이벤트에 `startedAt` 을 싣거나 MDC `journeyId` 를 더하는 방식으로 4.13 이 만든다.
5. **통합 담당:** 8.5.

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호 0052·0053)

#### ADR-0052

```markdown
# ADR-0052: Step E 는 커밋 후 별도 실행기에서 호출자 타임아웃을 걸어 실행하고, 어떤 실패도 FAILED 기록으로만 처리한다

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

추천 이유 생성(Step E, LLM)은 수 초가 걸리고 실패할 수 있다. 일정 표시(JRN-01)는 10초 안에 끝나야 하며 Step E 실패가 생성 응답을 깨뜨리면 안 된다(CSD 11.1, 에러코드표). `@TransactionalEventListener(AFTER_COMMIT)` 리스너의 예외는 커밋을 호출한 쪽(`JourneyService.save` 를 부른 오케스트레이터)으로 전파될 수 있고, `@Async` 실행기가 작업을 거절하면 그 예외도 같은 경로로 나가 이미 커밋된 JRN-01 이 500 이 될 수 있다. `save` 에는 후보 목록이 없고 오케스트레이터는 이 슬라이스에서 수정할 수 없다.

## 결정 (Decision)

`save` 가 트랜잭션 안에서 `JourneyCreatedEvent`(응답 스냅샷 포함)를 발행하면, 커밋 후 얇은 리스너가 요청 스레드에서 `@Async("stepEExecutor")` 러너에 작업을 제출만 한다. 리스너는 어떤 예외도 던지지 않고 거절 시 `failReasons(EXECUTOR_REJECTED)` 를 best-effort 로 호출한다. 러너는 스냅샷으로 `TimelineDto` 를 만들어(후보는 빈 목록) 포트를 가상 스레드에서 호출하고 `Future.get(30초)` 로 타임아웃을 건 뒤, 성공이면 `updateReasons`(DONE), 그 밖의 모든 경우는 `failReasons`(FAILED + event_log 1행)로 짧은 트랜잭션에 기록한다. 실행기는 풀 2·유한 큐 50 이다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: `save` 안(또는 직후)에서 동기 실행
- **장점**: 구조가 가장 단순하고 결과가 응답에 바로 포함된다.
- **단점**: 일정 표시가 LLM 지연만큼 늦어지고 DB 커넥션을 오래 쥘 수 있다.
- **채택하지 않은 이유**: 10초 목표·"외부 호출은 트랜잭션 밖" 위반(AT-11 실측 전이라도 계약상 PENDING 을 둔다).

### 대안 2: 리스너 메서드 하나에 `@TransactionalEventListener` + `@Async` 를 함께 사용
- **장점**: 클래스가 하나다.
- **단점**: 실행기 거절 예외가 호출자에게 전파되어 커밋 후 JRN-01 이 500 이 된다. 거절 시 FAILED 로 바꿀 위치도 없다.
- **채택하지 않은 이유**: "어떻게 실패해도 201" 을 보장할 수 없다.

### 대안 3: 무제한 큐 + 호출자 스레드 실행 정책(CallerRuns)
- **장점**: 거절이 없어 PENDING 이 거의 생기지 않는다.
- **단점**: 무제한 큐는 부하 시 메모리·대기 시간이 끝없이 늘고 PENDING 이 오래 남는다. CallerRuns 는 요청 스레드를 LLM 이 막는다.
- **채택하지 않은 이유**: 유한 큐 + 명시적 FAILED 가 자원과 응답시간을 보호한다.

### 대안 4: 후보를 다시 검색하거나 장소를 재해석해 후보 목록을 채움
- **장점**: 프롬프트 정보가 풍부하다.
- **단점**: ③ Step B 재실행(비용·비결정)이거나 ④ 포트 의존 추가이고 실패 모드가 늘어난다.
- **채택하지 않은 이유**: 포트 계약이 슬롯 값만으로 프롬프트 구성을 허용한다. 필요해지면 리스너의 후보 구성 한 곳만 교체한다.

### 대안 5: DB 기반 작업 큐(outbox + 폴링 재처리)
- **장점**: 재시작·장애에도 PENDING 이 유실되지 않는다.
- **단점**: 테이블·스케줄러·재시도 정책이 늘어나 파일럿 규모에 과하다.
- **채택하지 않은 이유**: YAGNI. 유실은 PENDING 고착 정리(7.4 #1)로 후속 대응.

## 결과 (Consequences)

### 긍정적 효과
- JRN-01 은 Step E 의 성공·실패·거절·타임아웃과 무관하게 201 이다. 응답 스냅샷은 항상 PENDING 이라 결과가 결정적이다.
- 외부 LLM 호출 동안 DB 커넥션 0개. 실패 원인은 event_log 1행으로 남는다.

### 부정적 효과
- 후보 없는 프롬프트로 이유 품질이 낮을 수 있다(③ 확인 필요).
- 실행기 작업은 인메모리라 재시작 시 PENDING 이 고착될 수 있다.
- 거절 경로가 요청 스레드에서 DB 쓰기(REQUIRES_NEW)를 한 번 한다(포화 시에만).
- `AsyncConfig` 가 실행기 Executor 빈을 등록해 Boot 의 기본 `applicationTaskExecutor` 가 물러난다.

### 리스크
- 포트가 인터럽트를 무시하면 타임아웃 후에도 가상 스레드가 남는다 → 취소 + 로그, 포트 쪽 타임아웃 요구(③ 인계).
- 풀·큐·타임아웃 값은 가정이다 → 프로퍼티로 조정, 4.13 측정으로 확정.
```

#### ADR-0053

```markdown
# ADR-0053: Journey 응답의 모든 시각은 DTO 변환 계층에서 Asia/Seoul(+09:00)로 정규화한다

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

JRN-01 은 저장 직후 엔진이 만든 `+09:00` 값을 돌려주지만, JRN-02·05 처럼 DB 에서 다시 읽은 `OffsetDateTime` 은 `hibernate.jdbc.time_zone=UTC` 때문에 UTC 오프셋일 수 있다. `createdAt`/`updatedAt` 오프셋은 JVM 기본 시간대에 의존한다. 같은 Journey 의 같은 순간이 응답마다 다른 문자열이 되면 프론트의 표시·비교 로직이 복잡해지고 계약 JSON 도 고정할 수 없다.

## 결정 (Decision)

`JourneyResponseDto.from`·`JourneyItemResponseDto.from` 에서 모든 `OffsetDateTime` 을 같은 순간의 `Asia/Seoul` 오프셋(`+09:00`)으로 변환한다. 엔티티·DB·전역 Jackson/Hibernate 설정은 바꾸지 않는다. 변환은 package-private `ResponseTimes` 한 곳이 맡는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: Jackson 전역 시간대 설정으로 직렬화 시 변환
- **장점**: 코드 한 곳에서 모든 DTO 에 적용된다.
- **단점**: `application.yml`/`JacksonConfig`(핫스팟)를 건드리고 다른 슬라이스 응답까지 바뀐다. 직렬화 기능이 컨텍스트 시간대를 쓰는 조건이 버전마다 달라 검증이 어렵다.
- **채택하지 않은 이유**: 영향 범위가 전역이고 이 슬라이스의 소유 밖이다.

### 대안 2: `hibernate.jdbc.time_zone` 을 `Asia/Seoul` 로 변경
- **장점**: 읽은 값이 처음부터 `+09:00` 이다.
- **단점**: 저장·비교·트리거·다른 엔티티의 시각 해석이 모두 바뀌고 핫스팟 파일 수정이 필요하다.
- **채택하지 않은 이유**: 회귀 위험이 크고 저장 시각 규칙은 UTC 로 두는 편이 안전하다.

### 대안 3: 엔티티 getter 에서 변환
- **장점**: DTO 가 단순해진다.
- **단점**: 엔티티가 표시 규칙을 알게 되고 변경 감지·재계획 계산에서 오프셋 혼선이 생길 수 있다.
- **채택하지 않은 이유**: 표시 규칙은 변환 계층의 책임이다.

### 대안 4: 클라이언트가 변환
- **장점**: 서버 변경이 없다.
- **단점**: 계약이 "순간은 같지만 문자열은 제각각" 이 되어 ①·MSW 가 항상 방어 코드를 가져야 한다.
- **채택하지 않은 이유**: 계약 불명확.

## 결과 (Consequences)

### 긍정적 효과
- 모든 Journey 응답 시각이 환경과 무관하게 `+09:00` 이다. 계약 JSON 이 결정적이다.
- 기존 JRN-01 값은 그대로이고 `createdAt/updatedAt` 만 결정적이 된다.

### 부정적 효과
- Journey 외 DTO(세션 등)는 이 규칙을 따로 적용해야 한다(범위 밖).
- 시간대가 `Asia/Seoul` 로 고정된다(파일럿 지역 한정).

### 리스크
- 새 응답 DTO 가 `from` 을 거치지 않고 시각을 노출하면 규칙이 빠진다 → AC-JR-T1/T2 와 리뷰 체크리스트로 방어.
```

---

## 8. S2~S5 작업 분배 · 검증 명령

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.3~2.6 의 신규 타입 **뼈대**. 본문은 `throw new UnsupportedOperationException("S4")`(JPQL·통합 부분은 "S5"). **생성자·`@Bean` 은 예외를 던지지 않는다**(기존 `@SpringBootTest` 가 빈을 만든다). 값이 상수인 것은 작성: `ReasonFailureCause`, 이벤트 타입 상수, `AsyncConfig`(빈 정의), `MAX_REASON_LENGTH`, 프로퍼티 기본값. `JourneyService` 생성자 의존 3개 추가·메서드 시그니처. `Journey`/`JourneyItem` `@DynamicUpdate`. `JourneyRepository` 메서드 선언. **`JourneyServiceTest.setUp` 의 생성자 호출 한 줄만 기계적으로 수정**(새 협력자는 `mock(...)`, 테스트 컴파일 유지 목적이며 의미 변경은 QA 가 S3 에서) | `compileJava`·`compileTestJava` 성공. `NationalParkTourAiApplicationTests` 통과(새 빈 로드 확인) |
| S3 (QA RED) | QA | 6장 전 AC 의 테스트, 6.0 지원 클래스(`Eventually`, `QueryCounter`, `JourneyDbFixtures`, `ScriptableReasonGeneration`), 8.7 기존 테스트 갱신. 선행: `docs/contracts/journey.{get,list,status,memo}.json` 존재(8.5 #1) | `compileTestJava` 성공 + 행동 테스트가 assertion/UOE 로 실패(컴파일 오류 아님). **이미 통과해야 하는 것:** AC-JR-D1~D8, E7, C1~C3 의 형식 부분 |
| S4 (Impl A-2) | 구현 | 로직 전부(DB 없이 단위·WebMvc 로 검증 가능한 것): `ResponseTimes`·`from` 정규화, `ReasonGenerationRunner`·`JourneyCreatedEventListener`·`ReasonGenerationEvents`, `JourneyManageController`, `JourneyService` 메서드 본문, `AsyncConfig` | 단위·WebMvc AC(A9 제외 통합 분, A11~A17, A13, A18 단위, E, D, M7, W7·W9, T1, S6) GREEN. Docker 불필요한 `check` 통과 |
| S5 (Impl B) | 구현 | JPQL 쿼리(2.9), 통합 AC 전부(A1~A10·A18~A20, G, L, S, M, T2~T4, W, C4~C5, X) | 모든 AC GREEN, 이 슬라이스 패키지 LINE·BRANCH ≥ 80%, `./gradlew check` 통과 |

- S2~S5 에서 `session/**`·`user/**`·`pipeline/**` 는 수정하지 않는다(읽기·호출만). `pipeline/orchestration` 은 파일 단위로 변경 0 이다.

### 8.2 파일 경로

메인 `server/src/main/java/com/npjourney/`:

- `journey/controller/JourneyManageController` (신규)
- `journey/service/{JourneyService(수정), JourneyCreatedEvent, ReasonFailureCause, ReasonGenerationEvents}`
- `journey/event/{JourneyCreatedEventListener, ReasonGenerationRunner}` (신규 패키지, 파일 정확히 2개)
- `journey/dto/{JourneySummaryResponseDto, JourneyStatusUpdateRequestDto, JourneyMemoUpdateRequestDto, ResponseTimes}` (신규), `JourneyResponseDto`·`JourneyItemResponseDto` (수정)
- `journey/repository/JourneyRepository` (수정), `journey/entity/{Journey,JourneyItem}` (`@DynamicUpdate` 만)
- `common/config/AsyncConfig` (신규)

테스트 `server/src/test/java/com/npjourney/`:

| 파일 | AC |
|---|---|
| `journey/integration/Eventually`, `QueryCounter`, `JourneyDbFixtures` (지원, 신규) | 6.0 |
| `journey/integration/JourneyPortStubs`, `JourneyIntegrationSupport` (지원, 수정) | 6.0, 8.7 |
| `journey/event/ReasonGenerationRunnerTest` | A3~A6(단위: 래치 `hang`, 인터럽트), A11, A12, A14, A15, A16 |
| `journey/event/JourneyCreatedEventListenerTest` | A16, A17 |
| `journey/service/JourneyServiceTest` (수정) | 기존 S1~S5, A13(c)·A18(단위), M7 |
| `journey/service/JourneyReadServiceTest` | G(서비스), L3(서비스), S4·S6, W9 |
| `journey/entity/JourneyMutationMethodsTest` | E1~E8 |
| `journey/dto/JourneyResponseDtoTest` (추가), `JourneyReadDtoTest` | T1, 새 DTO 검증·키 집합(`status` null, `memo` 501) |
| `journey/controller/JourneyManageControllerWebMvcTest` | W1, W4, W7, W8, C4(WebMvc), S3, M5 |
| `journey/contract/JourneyReadContractFilesTest` | C1~C3, C5~C7 |
| `journey/JourneyReadDependencyRulesTest` | D1~D8, D10 |
| `common/config/AsyncConfigTest` (`ApplicationContextRunner`) | D9 |
| `journey/integration/JourneyReadIntegrationTest` | G1~G7, T2~T4, W2·W3·W5·W6, C4, L7 |
| `journey/integration/JourneyListIntegrationTest` | L1~L6, L8 |
| `journey/integration/JourneyStatusMemoIntegrationTest` | S1~S5, M1~M6, A20 |
| `journey/integration/JourneyStepEIntegrationTest` | A1~A5, A8, A10, A13~A19 |
| `journey/integration/JourneyStepEDispatchIntegrationTest` | A9 |
| `journey/integration/JourneyStepETimeoutIntegrationTest` | A6 |
| `journey/integration/JourneyStepESaturationIntegrationTest` | A7 |
| 기존 orchestration·통합 테스트 | X1~X4 (8.7 의 수정 외 변경 없음) |

### 8.3 커버리지

- `journey/{service,event,controller,entity}` 는 JaCoCo 제외 목록(`**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`)에 해당하지 않아 **측정된다**(전체 번들 LINE·BRANCH 80%, `build.gradle` 은 수정하지 않는다).
- **제외되는 것:** `AsyncConfig`(`common/config`), `journey/dto/**`(`ResponseTimes`·`from` 정규화 포함) → 게이트가 보호하지 않으므로 **AC-JR-D9, T1, T2, 새 DTO 검증 테스트를 반드시 작성**한다.
- 분기 체크(AC 로 모두 덮임): 러너 원인 7종·타임아웃·인터럽트·결과 정규화 5규칙, 리스너 정상/거절/이중 실패, `updateReasons` 있음/없음/미지 seqNo, `failReasons` 있음/없음, `listByUser` userId 없음/같음/다름/공백·status 있음/없음, `get` 404/403/소유자 null, `changeStatus` 허용/409, `updateMemo` 값/null.

### 8.4 검증 명령 (저장소 루트에서 `server/` 로 이동해 실행)

```
cd server
./gradlew compileJava compileTestJava                                           # S2, S3
./gradlew test --tests "com.npjourney.journey.event.*" --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.dto.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.JourneyReadDependencyRulesTest" --tests "com.npjourney.common.config.*"   # S4 : Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.*"                    # S5 : Docker(Testcontainers) 필요
./gradlew test --tests "com.npjourney.pipeline.orchestration.*"                 # 회귀(X1·X2)
./gradlew check                                                                 # 최종: 전체 테스트 + jacocoTestCoverageVerification
```

(PowerShell 은 `.\gradlew.bat`.) 회귀 확인: `com.npjourney.session.*`, `com.npjourney.pipeline.*`, `com.npjourney.auth.*`, `SchemaMappingTest`(새 `@Query` 도 여기서 기동 시 검증된다), `NationalParkTourAiApplicationTests`.

### 8.5 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **계약 JSON 4개 작성 (오케스트레이터, S1 직후·S3 이전).** 파일 작성은 오케스트레이터이며 Handoff 는 키·값 규칙만 준다. 공통: `ApiResultDto` 래퍼(`success`,`data`,`error`), `request.headers.Authorization = "Bearer <accessToken (본인)>"`, 모든 시각 ISO-8601 `+09:00`, `journeyId` 는 임의 UUID(스텁 고정값 아님), 값은 예시이고 테스트는 **키 집합**을 비교한다. 기존 `journey.create.json` 의 키는 불변.
   - **`journey.get.json`** `id:"JRN-02"`. `request`: `method GET`, `path /api/v1/journeys/{journeyId}`. `responses.200`(= DONE 예시): `{success:true, data:<JourneyResponseDto 17필드>, error:null}` — 키 집합은 `journey.create.json` `/responses/201/data` 와 같다(`items[*]` 18, `origin{name,point{lat,lng}}`, `timing` 6, `segments[*]` 4, `mapRoute[*]{lat,lng}`). 값: `items` 3개(`TRAIL`→`FOOD`→`SIGHTSEEING`, `placeRefId` 900001~900003), `reasonStatus="DONE"`, 모든 `recommendReason` 비어 있지 않은 문자열, `items[2].travelTimeToNextMin=null`, 시간 정합성(AC-JR-C6), `memo=null`. `variants.pending`(PENDING·이유 모두 null), `variants.failed`(FAILED·이유 모두 null) 각각 `{success,data,error}` 전체. `responses.400.invalidId`(`INVALID_REQUEST`), `401`(`UNAUTHORIZED`/`인증이 필요합니다.`), `403`(`FORBIDDEN`/`접근 권한이 없습니다.`), `404`(`JOURNEY_NOT_FOUND`/`Journey 를 찾을 수 없습니다.`). `description` 에 "reasonStatus 폴링: PENDING 이면 2~3초 간격, DONE/FAILED 에서 중단, FAILED 는 기본 문구, 시각은 +09:00" 을 적는다.
   - **`journey.list.json`** `id:"JRN-03"`. `request`: `method GET`, `path /api/v1/journeys`, `query:{userId:"선택. 생략하면 토큰 사용자, 다르면 403", status:"선택. PLANNING|IN_PROGRESS|COMPLETED"}`. `responses.200`: `data` 배열 3개(PLANNING·IN_PROGRESS·COMPLETED 각 1, 최근 수정순, `itemCount` 서로 다름) 원소 키 `journeyId,title,region,status,startDate,itemCount`. `variants.empty`: `data:[]`. `responses.400`(`status` 허용값 밖, `INVALID_REQUEST`), `401`, `403`(userId 불일치).
   - **`journey.status.json`** `id:"JRN-04"`. `request`: `method PATCH`, `path /api/v1/journeys/{journeyId}/status`, `body:{status:"IN_PROGRESS"}`, `validation:{status:"필수. PLANNING→IN_PROGRESS→COMPLETED 순서만"}`. `responses.200.data`: 요약 6키(`status="IN_PROGRESS"`). `responses.400.statusNull`(`status: 필수 입력입니다.`), `401`, `403`, `404`, `responses.409`(`INVALID_STATUS_TRANSITION`/`허용되지 않는 상태 변경입니다.`).
   - **`journey.memo.json`** `id:"JRN-05"`. `request`: `method PUT`, `path /api/v1/journeys/{journeyId}/memo`, `body:{memo:"오늘 단풍이 좋았다"}`, `validation:{memo:"null 허용(메모 지우기), 최대 500자"}`. `responses.200.data`: JourneyResponseDto 17키(`memo` 에 값). `responses.400.tooLong`(`INVALID_REQUEST`/`memo: 메모는 500자 이하여야 합니다.`), `401`, `403`, `404`.
2. **`journey.create.json` `description` 문구만 갱신(키 불변).** "…PENDING 고정" → "201 응답 시점의 reasonStatus 는 항상 PENDING 이고 이후 JRN-02 폴링에서 DONE/FAILED 가 된다" 로, "DB 에서 다시 읽은 값은 오프셋이 다를 수 있다" → "모든 시각은 항상 +09:00" 로.
3. **ADR:** 7.6 의 두 초안을 `docs/adr/0052-step-e-async-after-commit.md`, `docs/adr/0053-response-time-offset-seoul.md` 로 작성하고 `docs/adr/README.md` 색인에 추가(0054 이상 미사용).
4. **`AsyncConfig`(이 슬라이스가 `common/config` 에 신규 작성) 인계:** ① `@EnableAsync` 가 전역으로 켜진다. ② `stepEExecutor` 라는 `Executor` 빈을 등록하므로 Boot 의 기본 `applicationTaskExecutor` 자동 구성이 물러난다 — 현재 코드베이스에 이름 없는 `@Async`·MVC 비동기 사용은 0건이다. 이후 슬라이스(EDT-02/06, ③ 데코레이터)가 `@Async` 를 쓸 때는 **실행기 이름을 명시**하거나 이 설정에 전용 실행기를 추가한다(이름 없는 `@Async` 는 `SimpleAsyncTaskExecutor`(무제한 스레드)로 떨어진다). ③ 쪽에 공지.
5. **`application.yml`:** 변경 불필요(코드 기본값). 선택: `app.journey.reason-pool-size`, `reason-queue-capacity`, `reason-timeout` 세 키를 기본값과 같은 값으로 문서화.
6. **변경 불필요 확인:** `build.gradle`(새 의존성 없음: `@Async`·`TransactionalEventListener`·`ThreadPoolTaskExecutor`는 spring-context/tx, Jackson `JsonMapper` 는 기존 사용, 가상 스레드는 JDK 21, Hibernate Statistics 는 hibernate-core, JaCoCo 제외 목록 그대로), `ErrorCode`(`JOURNEY_NOT_FOUND`·`FORBIDDEN`·`UNAUTHORIZED`·`INVALID_REQUEST`·`INVALID_STATUS_TRANSITION` 모두 존재), `SecurityConfig`/`PublicEndpoints`(`/journeys/**` 는 이미 authenticated), Flyway(V30~V39 불필요).
7. **문서 갱신 PR(서버 PR 과 분리):**
   - API 설계서: JRN-02~05 "컨트롤러 → 서비스" 를 `JourneyManageController → JourneyService.*`, JRN-03 `userId` 를 선택(생략=토큰 사용자, 불일치 403)으로, JRN-02~05 주요 에러코드에 `UNAUTHORIZED`·`FORBIDDEN` 추가, JRN-04 응답 DTO `JourneySummaryResponseDto` 명시, JRN-05 경로 `{journeyId}`·`memo` 500자 하드 제한·`null` 로 지움, 02 시트 JRN-01 비고 AT-11(Step E 비동기 채택 확정), 09 이벤트 카탈로그에 `reason_generation_failed`(BE 자동, `{journeyId, cause}`) 추가.
   - CSD v3: 9.1 JRN-02~05 컨트롤러 표기, 9.2 `JourneyService.updateReasons(journeyId, Map<Integer,String>)`·`failReasons`, 10.x `AsyncConfig`(풀 2·큐 50·타임아웃 30초 가정) 및 리스너/러너 구조, 11.1 Step E 후속 실행 문장에 호출자 타임아웃·거절 처리 추가.
   - TODO-01 4.12 체크(풀·타임아웃은 가정 표기), 4.13 에 `elapsedMs` 로그 인계, `orchestration.handoff` 7.5 #1·#2 처리 완료 표시.
8. **① 프론트:** 7.5 #1.
9. **③ 인계:** 7.5 #2(후보 빈 목록·호출 환경·타임아웃 관계). 합류 시 `ReasonGeneration` 계약 테스트에 "후보 빈 목록에서도 동작" 한 건 추가 권장.

### 8.6 리뷰 체크리스트 (Review/Security 용)

- [ ] `session/**`·`user/**`·`pipeline/**`·`build.gradle`·`ErrorCode`·`application*.yml`·`V1__*`·`SecurityConfig` 변경 없음. `pipeline/orchestration` 소스 diff 비어 있음. `JourneyController`(JRN-01) 변경 없음.
- [ ] `JourneyService.save` 시그니처 불변, 이벤트는 `save` 트랜잭션 안에서 1회 발행. `save` 오버로드 없음.
- [ ] 리스너는 제출만 하고 어떤 예외도 던지지 않는다. 러너·리스너 모두 `catch` 후 FAILED 기록, 이중 실패는 WARN 만.
- [ ] 포트 호출이 트랜잭션 밖(가상 스레드), `CurrentUserProvider` 를 `updateReasons`·`failReasons` 가 호출하지 않음.
- [ ] 포트 출력 정규화(공백·500자·미지 seqNo), 예외 메시지·이유 본문·메모·userId·출발지가 로그·event_log 에 없음.
- [ ] `journey/event` 의 pipeline import 가 허용 목록뿐, `journey/{service,entity,dto}` 에 pipeline import 없음.
- [ ] 404 → 403 순서, 소유자 NULL → 403, JRN-03 `userId` 불일치 403, 본문 검증 400 이 404 보다 먼저.
- [ ] 컨트롤러는 DTO 만 반환·엔티티 import 없음. 새 요청 DTO 에 메시지가 명시된 검증.
- [ ] 목록 쿼리 1회·엔티티 로드 0, `items` 를 N 번 지연 로딩하지 않음.
- [ ] `updateMemo` 가 flush 후 변환, 모든 응답 시각이 `+09:00`, 엔티티·DB 값 불변.
- [ ] `@DynamicUpdate` 외 엔티티 변경 없음(setter·public 필드 없음), `Clock` 신규 빈 없음.
- [ ] `AsyncConfig` 가 실행기 이름·기본값을 상수/프로퍼티로 두고 큐가 유한하다. 이름 없는 `@Async` 사용 없음.
- [ ] 기존 테스트 갱신이 8.7 의 표 범위를 넘지 않는다(의도 없는 단언 약화 금지).
- [ ] 커버리지 80% 이상, AC-JR-D9·T1·T2(제외 대상 보호 테스트) 존재.

### 8.7 기존 테스트 영향 (QA 가 S3 에서 의도적으로 갱신)

| 테스트 | 영향 | 갱신 방법 |
|---|---|---|
| `pipeline/orchestration/OrchestrationDependencyRulesTest.controllerImportsOnlyOrchestratorFromPipeline` | **깨짐**: `JourneyManageController` 는 pipeline import 가 없어 `containsOnly(JourneyOrchestrator)` 가 실패 | 파일별로 분기: `JourneyController` → `containsOnly(JourneyOrchestrator import)`, 그 외 컨트롤러 → `isEmpty()`. 다른 G4 테스트(`.repository.`·`.entity.`·persistence 금지, 주입 필드 1개)는 그대로 통과 |
| `journey/service/JourneyServiceTest` | **컴파일 깨짐**: `new JourneyService(3개)` → 6개(`CurrentUserProvider`, `EventLogRepository`, `ApplicationEventPublisher` 추가) | `setUp` 에서 새 협력자 mock 주입(S2 가 한 줄 선수정). S1~S5 단언은 유지하고 S1 에 `publishEvent` 1회(InOrder: `saveAndFlush` 뒤)·이벤트 내용 검증 추가. S4(구조)는 `save` 이름 메서드가 하나뿐임을 유지 |
| `journey/integration/JourneyCreateIntegrationTest` AC-A10 | **의미 변경**: "ReasonGeneration 호출 0회"는 거짓이 된다 | "게이트 닫힘 상태에서 `generate` 가 비동기로 정확히 1회 진입(`awaitCalls(1)`)하고 응답 시점·직후 `reason_status` 는 PENDING" 으로 교체. 호출 결과 처리는 6.1 의 새 AC 가 맡는다 |
| 같은 클래스 AC-A1(`reason_status=PENDING` DB 값), AC-A3(`data.reasonStatus == DB`), R1·R2(`contentOf` 의 `reasonStatus`) | **게이트 기본 닫힘이면 변경 없이 통과**. 게이트가 열려 있으면 DONE/FAILED 와 경합 | 단언은 그대로 두고 `JourneyIntegrationSupport.resetPortStubs` 가 매 테스트 전 게이트를 재무장(`reset()`)함을 확인. 열어 둔 채 남는 테스트가 없도록 `@AfterEach` 도 `reset()` |
| `journey/integration/JourneyPortStubs.CountingReasonGeneration`, `JourneyIntegrationSupport.reasonGeneration` | **대체**: `List.of()` 반환은 EMPTY_RESULT → FAILED + event_log 를 만들고 게이트가 없다 | `ScriptableReasonGeneration`(6.0)으로 교체. 기본 동작은 게이트 닫힘. 필드 타입·`@Primary` 빈 정의 갱신, `count()` 유지 |
| `journey/integration/JourneyCreateTransactionIntegrationTest`(AC-T1·T2), `…FailureIntegrationTest`, `…OriginIntegrationTest`, `…ConditionsIntegrationTest` | 영향 없음(외부 포트 호출 시점·행 수 불변·좌표 값만 검사). 단 `journey` 행 수 단언은 Step E 가 행을 추가하지 않으므로 그대로 | 변경 없음. 각 테스트 직후 대기 중인 Step E 가 남아도 해당 Journey 의 행만 갱신된다 |
| `journey/dto/JourneyResponseDtoTest` | 영향 없음(픽스처 시각이 모두 KST) | T1 케이스만 추가 |
| `journey/contract/JourneyCreateContractFileTest` | 영향 없음(키 집합·메시지만 검사) | 변경 없음. `description` 문구 변경(8.5 #2)은 단언 대상이 아님 |
| `journey/controller/JourneyControllerWebMvcTest` | 영향 없음(`@WebMvcTest(JourneyController.class)` 가 새 컨트롤러를 스캔하지 않음) | 변경 없음 |
| `pipeline/orchestration/*`(AC-T3 포함), `SchemaMappingTest`, `GuestUpgradeIntegrationTest`, `NationalParkTourAiApplicationTests`, `FakePortRegistrationTest` | 영향 없음. 새 빈(`AsyncConfig`·리스너·러너)이 `fake` 프로필 컨텍스트에서 로드돼야 한다 | 변경 없음 |
| `journey/integration/JourneyCreateIntegrationTest` AC-A6(createdAt·updatedAt 오프셋 단언 안 함) | 영향 없음(느슨한 단언) | 선택: AC-JR-T3 로 `+09:00` 을 강화 |
