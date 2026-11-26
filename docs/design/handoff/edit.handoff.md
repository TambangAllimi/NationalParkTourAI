# Handoff Spec: edit (일정 편집 미리보기·적용, 대체 후보, 완료 처리, 진행 화면 — EDT-01·02·03·04·07, JRN-06)

- **슬라이스:** `edit` (TODO-01 5주차) / **작성일:** 2026-10-15 / **작성:** Architect (S1 DESIGN)
- **정지 필요: 없음.** 기본안("엔진에 순서 보존 시각 배정 진입점을 추가만")이 현재 코드에서 성립함을 확인했다(2.5, 7.0). 포트(`pipeline/port`)·DTO(`pipeline/dto`)·`pipeline/orchestration` 변경, 새 의존성, 핫스팟 파일 수정이 필요 없다. 사용자 확인이 있으면 좋은 항목은 7.4 #1~#10 이다(진행을 막지 않는다).
- **근거 문서:** TODO-01 2장(D1~D3)·3장·4.9~4.12·5주차, CSD v3 5.1·6.9~6.11·8.2·8.3·9.1·9.2·11.1, API 설계서 v1.2 EDT-01~07(684~860행)·JRN-06(622행)·03 DTO 시트·05 에러코드·09 이벤트 카탈로그, `docs/architecture/JourneyEngine규칙.md`, ADR 0030·0041·0042·0050~0053, `journey-read.handoff.md`·`orchestration.handoff.md`·`engine-2.handoff.md`·`ports.handoff.md`(계약, 수정 금지), `V1__init_schema_v6.sql`, 현재 코드(`journey/**`, `pipeline/{engine,orchestration,port,dto,fake}/**`, `common/{exception,config,security}/**`, `session/service/SessionConditionService`), 기존 테스트(`journey/**`, `pipeline/{engine,orchestration}/**`)
- **충돌 우선순위:** 오케스트레이터 확정안(이 슬라이스 요구사항) > v6 결정(TODO-01 2장) > 머지된 Handoff(journey-read·orchestration·engine-2·ports) > 최신 문서 > 이전 문서. 충돌 처리는 7.2.
- **범위:** (1) EDT-01 미리보기·EDT-02 적용(연산 4종 REMOVE·REPLACE·REORDER·ADD, 완료 구간 고정, 시각 재배정), (2) EDT-03 대체 후보, (3) EDT-04 완료·EDT-07 완료 해제, (4) JRN-06 진행 화면, (5) 편집 후 Step E 후속(변경 항목만), (6) 이 슬라이스가 쓰는 엔티티 메서드 테스트.
- **범위 밖:** EDT-05·06 재계획과 `ReplanIntentResolver`(6주차), 엔진 `lockedItems` 처리(6주차), ③·④ 실제 구현, 진행중 Journey 1개 제한(7주차), 서버 재시작 후 PENDING 복구, 목록 페이지네이션, `local_add` 이벤트 기록(09 시트 "제안").
- **금지(병렬·핫스팟):** `session/**`·`user/**`·`place/**`·`theme/**`·`record/**` 읽기만. `pipeline/dto`·`pipeline/port`·`pipeline/orchestration` 변경 금지, `pipeline/engine` 은 **추가만**. `build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig` 수정 금지(통합 요청 7.8). journey-read 의 기존 클래스(`JourneyService`, `JourneyManageController`, `JourneyCreatedEventListener`, `ReasonGenerationRunner`, `Journey`, `JourneyItem`, `JourneyRepository`)는 **메서드·쿼리 추가**와 7.1 #P5 에 적은 가드 한 곳만 건드리고 기존 시그니처·생성자·기존 동작(편집 이력이 없는 Journey)을 바꾸지 않는다.

---

## 1. 도메인 용어집

- **편집 연산(operation):** `REMOVE`·`REPLACE`·`REORDER`·`ADD` 중 하나. 한 요청의 `operations` 배열은 **배열 순서대로** 적용한다.
- **작업 목록(working list):** 저장된 항목을 `seqNo` 순으로 복사한 가상 일정. 연산이 하나 적용될 때마다 새 목록이 되고 위치(1부터)는 매번 다시 매겨진다. 불변 값(`WorkingItem`)의 목록이며 DB 를 건드리지 않는다.
- **키(key):** 작업 항목이 가리키는 **저장된 itemId**. 신규 항목(ADD)은 키가 없다. REPLACE 는 키를 유지한다(뒤따르는 연산이 같은 itemId 로 그 자리를 가리킬 수 있게 하기 위함). 종류는 `KEPT`(그대로) · `REPLACED`(장소 교체) · `ADDED`(신규).
- **완료 접두 구간(frozen prefix):** `seqNo ≤ 마지막 완료 항목의 seqNo` 인 항목 전부. 완료 여부와 무관하게 순서·시각·장소를 바꿀 수 없다. 완료 항목이 없으면 길이 0.
- **첫 변경 위치(firstChanged):** 작업 목록이 저장된 목록과 처음으로 달라지는 0 기반 인덱스(키가 다르거나 `REPLACED`·`ADDED` 이거나 한쪽이 끝남). 항상 `완료 접두 구간 길이` 이상이다. **이 위치 앞의 항목은 저장된 시각을 그대로 둔다.**
- **앵커(anchor):** 재계산의 시작점. `firstChanged == 0` 이면 Journey 출발지와 저장된 출발 시각, 아니면 `firstChanged − 1` 번째 항목의 좌표와 **저장된 출발 시각**(앵커가 방문 항목이면 첫 재배정 방문 앞에 휴식 간격이 들어간다).
- **순서 보존 시각 배정(fixed-order scheduling):** 방문 순서를 입력 그대로 두고 이동시간·체류시간·휴식 간격만으로 도착·출발을 배정한 뒤 귀가 도착을 계산하는 것. 카테고리 틀·최근접 선택·체력 상한·식사 삽입·교체·제거를 하지 않는다. `JourneyEngine.plan` 이 아니다(7.1 #P1).
- **가용 종료 시각(availableEnd):** 귀가 도착 마감. Journey 출발일(Asia/Seoul) + 세션 `availableTimeEnd`, 세션이 없거나 값이 없으면 18:00(orchestration 의 기본값과 같다, 7.3 A4).
- **deltaReturnMin:** `변경 후 귀가 도착 − 변경 전 귀가 도착`(분, 음수 가능). 변경 전 값은 저장된 `timing.returnArrivalTime`.
- **overAvailableTime:** 변경 후 귀가 도착 > 가용 종료 시각(같으면 false).
- **지문(fingerprint):** 로드 시점의 `itemId:seqNo:placeType:placeRefId:completed` 목록 문자열. 쓰기 단계가 같은 값인지 확인해 그 사이의 다른 편집·완료 토글을 감지한다.
- **편집 이벤트(`JourneyEditedEvent`):** 적용 트랜잭션 안에서 발행하고 커밋 후 Step E 후속 실행의 입력(응답 스냅샷, 재생성 대상 itemId)을 담는다.
- **재생성 대상(target):** 편집 후 추천 이유를 다시 만들 항목. `ADDED`·`REPLACED` 항목 + (편집 전 `reasonStatus ≠ DONE` 이면 이유가 NULL 인 유지 항목 전부).
- **리비전(revision):** 이 편집이 남긴 `journey_edit_log.log_id`. 같은 Journey 의 Step E 실행 중 최신 편집의 것만 결과를 저장하게 하는 비교 값.

---

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

공통: 유효한 토큰 + 본인 Journey. 경로 변수는 `{journeyId}`(UUID)·`{itemId}`(Long). API 설계서의 `{id}` 와 URL 은 같다. `/api/v1/journeys/**` 는 `anyRequest().authenticated()` 에 걸리므로 **보안 설정 변경 없음**. 사용자 식별은 `CurrentUserProvider` 뿐이다.

| API-ID | Method | Path | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|
| EDT-01 | POST | `/api/v1/journeys/{journeyId}/edit/preview` | `JourneyEditRequestDto` | **200** `ApiResultDto<JourneyEditPreviewResponseDto>` | 400 `INVALID_REQUEST`, 401, 403, 404 `JOURNEY_NOT_FOUND`·`JOURNEY_ITEM_NOT_FOUND`·`PLACE_NOT_FOUND`, **409** `INVALID_STATUS_TRANSITION`(종료된 Journey), 502 `ROUTE_CALL_FAILED` |
| EDT-02 | POST | `/api/v1/journeys/{journeyId}/edit/apply` | `JourneyEditRequestDto` | **200** `ApiResultDto<JourneyResponseDto>`(17필드, JRN-02 와 같은 키 집합) | EDT-01 과 같고 **409** 가 하나 더(동시 변경 감지, 2.7 #5) |
| EDT-03 | GET | `/api/v1/journeys/{journeyId}/items/{itemId}/candidates` | 없음 | **200** `ApiResultDto<List<ReplacementCandidateResponseDto>>`(0~4개, 없으면 `[]`) | 400(경로 형식), 401, 403, 404 `JOURNEY_NOT_FOUND`·`JOURNEY_ITEM_NOT_FOUND` |
| EDT-04 | PATCH | `/api/v1/journeys/{journeyId}/items/{itemId}/complete` | 본문 없음 | **200** `ApiResultDto<JourneyItemResponseDto>`(18필드) | 400, 401, 403, 404 두 종류, **409**(종료된 Journey) |
| EDT-07 | PATCH | `/api/v1/journeys/{journeyId}/items/{itemId}/uncomplete` | 본문 없음 | **200** `ApiResultDto<JourneyItemResponseDto>` | EDT-04 와 같음 |
| JRN-06 | GET | `/api/v1/journeys/{journeyId}/live` | 없음 | **200** `ApiResultDto<JourneyLiveResponseDto>` | 400, 401, 403, 404 `JOURNEY_NOT_FOUND` (날씨 실패는 에러가 아니다) |

- 새 ErrorCode 는 만들지 않는다(요구사항). 상태 충돌 두 곳(종료된 Journey, 동시 변경)은 기존 `INVALID_STATUS_TRANSITION` 을 쓰고 **메시지로 구분**하며, 코드 교체 지점은 `JourneyEditService` 의 팩토리 메서드 한 곳으로 격리한다(통합 요청 7.8 #3).
- Step E 후속은 HTTP 엔드포인트가 없다. 결과는 JRN-02 폴링(`reasonStatus` PENDING → DONE/FAILED)으로 본다.
- `PATCH` 는 본문이 없다. 본문이 있어도 읽지 않는다.

### 2.2 에러 우선순위

| API | 순서 |
|---|---|
| EDT-01·02 | ① 토큰 401(필터) → ② 경로 형식·본문 형식·연산 필드 검증 400 → ③ Journey 404 → ④ 소유권 403 → ⑤ 종료된 Journey 409 → ⑥ 연산을 배열 순서대로: `itemId` 404 → 완료 구간 400 → 위치 범위 400 → 장소 `PLACE_NOT_FOUND` 404(ADD·REPLACE 는 이 시점에 조회) → 중복 장소 400 → ⑦ 결과가 비면 400 → ⑧ 이동시간 502 → ⑨(apply 만) 쓰기 단계의 소유권·지문 409 |
| EDT-03 | ① 401 → ② 경로 400 → ③ Journey 404 → ④ 403 → ⑤ `itemId` 404 |
| EDT-04·07 | ① 401 → ② 경로 400 → ③ Journey 404 → ④ 403 → ⑤ 종료된 Journey 409 → ⑥ `itemId` 404 |
| JRN-06 | ① 401 → ② 경로 400 → ③ 404 → ④ 403 |

- 본문 검증(400)이 404/403 보다 먼저다(journey-read 와 같은 규칙). 남의 Journey 는 내용과 무관하게 **403**, 소유자(`journey.user_id`)가 NULL 이면 누구에게나 **403**.
- ⑥ 의 첫 실패가 응답이 된다(연산 순서대로 결정적).
- `itemId` 가 다른 Journey 의 항목이면 **404 `JOURNEY_ITEM_NOT_FOUND`**(존재 여부를 알려 주지 않는다).

### 2.3 DTO

패키지 `com.npjourney.journey.dto`. 모두 `record`(불변). `journey.entity`·`common.embeddable` 을 import 하지 않는다(기존 AC-JR-D7·G5 의 "둘뿐" 유지). 필드는 CSD 8.2·8.3 그대로이고 달라진 곳은 7.2 에 적었다.

| DTO | 구분 | 필드 · 검증 |
|---|---|---|
| `JourneyEditRequestDto` | 요청 | `@NotNull @Size(min=1, max=20, message="operations: 편집 연산은 1건 이상 20건 이하여야 합니다.") List<@NotNull @Valid JourneyEditOperationDto> operations` |
| `JourneyEditOperationDto` | 요청 | `@NotNull EditOperationType type, @Positive Long itemId, @Valid JourneyItemAddRequestDto add, @Valid JourneyItemReplaceRequestDto replace, @Valid JourneyItemReorderRequestDto reorder`. **type 별 필수·금지 필드는 2.7 표**(교차 필드 검증은 `EditOperationValidator`, 2.4) |
| `JourneyItemAddRequestDto` | 요청 | `@NotNull PlaceType placeType, @NotNull @Positive Long placeRefId, @NotNull @Min(0) Integer afterSeqNo` (CSD 는 `int`; 누락을 0 으로 받지 않으려고 래퍼, 7.2 #7) |
| `JourneyItemReplaceRequestDto` | 요청 | `@NotNull PlaceType placeType, @NotNull @Positive Long placeRefId` |
| `JourneyItemReorderRequestDto` | 요청 | `@NotEmpty @Size(max=50) List<@NotNull @Positive Long> orderedItemIds` |
| `JourneyEditPreviewResponseDto` | 응답 | `List<JourneyItemResponseDto> items`(**변경 후** 일정, 신규·교체 항목의 `itemId` 는 null), `JourneyTimingDto before`, `JourneyTimingDto after`, `int deltaReturnMin`, `boolean overAvailableTime`, `List<ReplacementCandidateResponseDto> alternatives`(초과가 아니면 `[]`, null 금지) |
| `ReplacementCandidateResponseDto` | 응답 | `PlaceType placeType, Long placeRefId, String placeName, PlaceCategory category, Double lat, Double lng, DataSource source, String sourceUrl` (8필드, CSD 8.3) |
| `JourneyLiveResponseDto` | 응답 | `JourneyResponseDto journey, JourneyItemResponseDto currentItem, JourneyItemResponseDto nextItem, JourneyWeatherDto weather`. 4키는 항상 존재하고 값이 없으면 `null` |
| `JourneyWeatherDto` | 응답 | `WeatherCondition condition, Integer temperatureCelsius`. 중첩 `enum WeatherCondition { CLEAR, CLOUDY, RAIN, SNOW }`(pipeline 의 enum 을 import 하지 않는다. 이름으로 대응, 7.3 A10) |
| `JourneyEditBase` | 내부 | `JourneyResponseDto journey, String sessionId`(null 허용). `String fingerprint()`. 읽기 단계(readOnly)의 결과 |
| `EditCommit`, `EditCommitItem` | 내부 | 쓰기 단계 입력. 2.4 표 아래 정의 |

- `JourneyItemResponseDto`·`JourneyResponseDto`·`JourneyTimingDto` **불변**(필드·키·`from`). 새 응답의 시각은 입력 시각(이미 `+09:00`)에서 `plusMinutes` 로만 만들어 오프셋이 유지되고, apply 응답은 `JourneyResponseDto.from` 이라 ADR-0053 을 그대로 따른다(`ResponseTimes` 가시성은 바꾸지 않는다).
- 검증 오류 메시지 형식은 기존 `GlobalExceptionHandler` 의 `"{field}: {message}"`. 메시지는 어노테이션에 명시해 로케일과 무관하게 고정한다.
- JSON 이 enum 허용값 밖(`"type":"MOVE"`)이거나 깨졌으면 400 `INVALID_REQUEST`(기존 핸들러).

`EditCommit` / `EditCommitItem` (쓰기 단계 입력, 값만 담는다):

```
EditCommit(String baseFingerprint, EditType editType, List<EditCommitItem> items /*최종 순서, seqNo = 인덱스+1*/,
           Integer originTravelMin, boolean originTravelEstimated,
           Integer returnTravelMin, boolean returnTravelEstimated,
           int firstChangedIndex, List<Long> removedByRemoveOp)
EditCommitItem(Long keptItemId /*null = 새 행*/, PlaceType placeType, Long placeRefId, String placeName,
           PlaceCategory category, double lat, double lng, DataSource source, String sourceUrl, AddedVia addedVia,
           OffsetDateTime arrivalTime, OffsetDateTime departureTime, Integer durationMin,
           Integer travelTimeToNextMin, boolean travelEstimated)
```

### 2.4 컴포넌트 구성 (신규 / 추가)

패키지 루트 `com.npjourney`. **신규** = 새 파일, **추가** = 기존 파일에 메서드·쿼리·어노테이션만 더함.

| 위치 | 클래스 | 구분 | 책임 · 시그니처 |
|---|---|---|---|
| `journey/controller` | `JourneyEditController` | 신규 `@RestController` | `@RequestMapping("/api/v1/journeys")`. 주입 필드 `JourneyEditOrchestrator`, `JourneyEditService`. 6개 엔드포인트(2.1)를 서비스 호출로만 구현하고 `ApiResultDto.ok(...)`. `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data`·`com.npjourney.pipeline` import 금지 |
| `journey/edit` (신규 패키지) | `JourneyEditOrchestrator` | 신규 `@Service`, **`@Transactional` 없음**(JourneyOrchestrator 와 같다) | `JourneyEditPreviewResponseDto previewEdit(UUID journeyId, JourneyEditRequestDto request)`, `JourneyResponseDto applyEdit(UUID journeyId, JourneyEditRequestDto request)`, `List<ReplacementCandidateResponseDto> findReplacementCandidates(UUID journeyId, Long itemId)`, `JourneyLiveResponseDto live(UUID journeyId)`. 주입: `JourneyEditService`, `JourneyService`, `EditPlanner`, `SessionConditionService`, `CandidateSearch`, `WeatherClient`, `Clock` |
| `journey/edit` | `EditPlanner` | 신규 `@Component` | `EditPlan plan(JourneyEditBase base, SessionCondition sessionOrNull, List<JourneyEditOperationDto> operations)`. **미리보기와 적용이 공유하는 단 하나의 계산 함수**(2.6). 주입: `PlaceResolver`, `TravelTimeService`, `StayTimePolicy`. 내부에서 `new JourneyEngine.FixedOrderScheduler(stayTimePolicy)` 를 만든다 |
| `journey/edit` | `EditOperationValidator` | 신규 final(정적 메서드) | `static void validateShape(JourneyEditRequestDto)` — type 별 필수·금지 필드(2.7). `BusinessException(INVALID_REQUEST, 메시지)` |
| `journey/edit` | `EditOperationApplier` | 신규 final(정적 메서드, 순수) | `static List<WorkingItem> apply(List<WorkingItem> working, int frozenCount, JourneyEditOperationDto op, PlaceLookup lookup)` — 연산 1건을 적용한 새 목록. DB·포트·시계를 모른다 |
| `journey/edit` | `LiveItemSelector` | 신규 final(정적, 순수) | `static LiveSelection select(List<JourneyItemResponseDto> itemsBySeqNo, OffsetDateTime now)` → `(current, next)` (2.9) |
| `journey/edit` | `WorkingItem`, `EditPlan`, `PlaceLookup`, `LiveSelection` | 신규 record·인터페이스 | `WorkingItem`: 키(Long, null 가능)·종류(KEPT/REPLACED/ADDED)·장소·좌표·출처·카테고리·`durationMin`(null 허용)·`completed`·`recommendReason`·`addedVia`·시각·이동. `PlaceLookup`: `PlaceCandidateDto resolve(PlaceType, Long)`(= `PlaceResolver`) |
| `journey/service` | `JourneyEditService` | 신규 `@Service`, 클래스 `@Transactional(readOnly = true)` | **DB 단계 전담, `com.npjourney.pipeline` import 금지(기존 AC-JR-D1)**. `JourneyEditBase loadEditable(UUID)`, `JourneyEditBase loadReadable(UUID)`, `@Transactional JourneyResponseDto commit(UUID journeyId, EditCommit commit)`, `@Transactional JourneyItemResponseDto complete(UUID journeyId, Long itemId)`, `@Transactional JourneyItemResponseDto uncomplete(UUID journeyId, Long itemId)`. 주입: `JourneyRepository`, `JourneyEditLogRepository`, `EventLogRepository`, `ApplicationEventPublisher`, `CurrentUserProvider`. 스냅샷 JSON 은 `tools.jackson.databind.json.JsonMapper`(`ReasonGenerationEvents` 와 같은 방식) |
| `journey/service` | `JourneyEditedEvent` | 신규 record | `(UUID journeyId, String userId, String sessionId /*null 허용*/, long revision, JourneyResponseDto snapshot, Set<Long> targetItemIds /*비어 있지 않음*/)`. 엔티티·pipeline 타입 없음 |
| `journey/service` | `JourneyService` | **추가** | `@Transactional void applyEditedReasons(UUID journeyId, Map<Long,String> reasonByItemId)`, `@Transactional(propagation = REQUIRES_NEW) void failEditedReasons(UUID journeyId, String userId, String sessionId, ReasonFailureCause cause)` (2.8). **기존 두 메서드 `updateReasons`·`failReasons` 에 편집 이력 가드 추가**(2.8 #2, 7.1 #P5). 생성자·`save` 불변 |
| `journey/event` | `JourneyCreatedEventListener` | **추가** | `@TransactionalEventListener(phase = AFTER_COMMIT) public void onJourneyEdited(JourneyEditedEvent)`. 제출만 하고 예외를 던지지 않으며 거절 시 `failEditedReasons(EXECUTOR_REJECTED)` best-effort. **새 파일을 만들지 않는다**(AC-JR-D2 의 "정확히 2개"·D8 의 "한 파일" 유지) |
| `journey/event` | `ReasonGenerationRunner` | **추가** | `public void noteEditRevision(UUID journeyId, long revision)`(비동기 아님, 리스너가 제출 직전 호출), `@Async(AsyncConfig.STEP_E_EXECUTOR) public void runEdited(JourneyEditedEvent)`. 생성자 불변(`ConcurrentHashMap` 필드는 인라인 초기화). `toTimeline`·`toReasonMap`·포트 호출·타임아웃을 재사용 |
| `journey/entity` | `Journey` | **추가** | `Optional<JourneyItem> findItem(Long itemId)`, `void removeItem(Long itemId)`(없으면 `BusinessException(JOURNEY_ITEM_NOT_FOUND)`, `items` 에서 제거 → orphanRemoval), `void restartReasonGeneration()`(reasonStatus 를 PENDING 으로). setter 금지 유지 |
| `journey/entity` | `JourneyItem` | **추가** | `void moveTo(int seqNo)`. `schedule(...)`·`markCompleted`·`unmarkCompleted` 재사용 |
| `journey/repository` | `JourneyRepository` | **추가** | `@Lock(PESSIMISTIC_WRITE) @Query("select j from Journey j where j.journeyId = :journeyId") Optional<Journey> lockByJourneyId(UUID)`, `@Query("select count(l) > 0 from JourneyEditLog l where l.journey.journeyId = :journeyId") boolean hasEditLog(UUID)`. 기존 메서드 유지 |
| `pipeline/engine` | `JourneyEngine` | **추가(중첩 클래스만)** | `public static final class FixedOrderScheduler` + 중첩 record 3개(2.5). `plan()`·생성자·필드 불변 |

- **컨트롤러가 둘인 이유:** `JourneyManageController` 는 "필드가 `JourneyService` 하나"(AC-JR-D4)이고 `JourneyController` 는 "필드가 `JourneyOrchestrator` 하나"(AC-G4)라 어느 쪽에도 넣을 수 없다. `journey/controller` 의 기존 파일 단위 규칙(persistence import 금지, pipeline import 는 `JourneyController` 만)은 새 컨트롤러가 모두 지킨다.
- **패키지가 `journey/edit` 인 이유:** pipeline 포트·엔진을 부르는 코드는 `journey/{service,entity,dto}` 에 둘 수 없고(AC-JR-D1), `journey/event` 는 파일 2개 제한(AC-JR-D2)이며, `pipeline/orchestration` 은 변경 금지다. `journey/edit` 는 기존 경계 테스트가 스캔하지 않는 새 패키지이고 `pipeline.*` 는 포트·엔진·DTO 만 import 한다. DB 접근은 `journey/service` 의 `JourneyEditService` 로만 한다(`journey/edit` 에서 `.repository.`·`jakarta.persistence` import 금지, AC-ED-D4).
- **세션 읽기:** `SessionConditionService.getOwnedSession(sessionId)`(session 패키지, 읽기 전용 호출)를 `JourneyOrchestrator` 와 같은 방식으로 쓴다. `sessionId` 가 null 이거나 `SESSION_NOT_FOUND` 면 세션 없음으로 처리한다(오류 아님).

### 2.5 엔진 신규 public 진입점 (pipeline/engine, 추가만)

`JourneyEngine.java` 안의 **중첩 클래스**로 둔다. 새 파일을 만들면 `EngineDependencyRulesTest.ENGINE_SOURCE_COUNT`(16)가 깨지고, `JourneyEngine` 에 public 메서드를 더하면 `JourneyEngineCompatibilityTest.acCp2_onlyPlanIsPublic` 이 깨진다. 중첩 클래스는 두 테스트를 건드리지 않는다(7.1 #P1, 대안 비교는 ADR-0060).

```java
public final class JourneyEngine {
    // 기존: 생성자 2개, plan(PlanInputDto, TravelTimeMatrix) — 불변

    /** 방문 순서를 입력 그대로 두고 시각만 배정한다. 순서 결정·교체·제거·식사 삽입·체력 상한을 하지 않는다. */
    public static final class FixedOrderScheduler {

        public FixedOrderScheduler(StayTimePolicy stayTimePolicy)

        public Result schedule(Request request, TravelTimeMatrix matrix)

        /** anchorPoint/anchorTime: 재계산 시작점. anchorIsVisit: 앵커가 방문 항목이면 첫 재배정 방문 앞에 restMin 이 들어간다. */
        public record Request(GeoPointDto anchorPoint, OffsetDateTime anchorTime, boolean anchorIsVisit,
                GeoPointDto returnPoint, int restMin, OffsetDateTime endTime, List<Visit> visits) {}

        /** stayMin 이 null 이거나 음수면 StayTimePolicy.stayMinOf(place) 를 쓴다. */
        public record Visit(PlaceCandidateDto place, Integer stayMin) {}

        public record Result(TimelineDto timeline, boolean overDeadline) {}
    }
}
```

**동작(결정적, 순수):**
1. `restMin = max(0, request.restMin)`. `visits` 가 비면: 구간 `anchorPoint → returnPoint` 를 `LegLookup.require` 로 조회해 `TimelineDto(departure=anchorTime, originTravelMin=null, false, slots=[], returnTravelMin=leg.durationMin, returnTravelEstimated=leg.estimated, returnArrival=anchorTime+leg.durationMin)`. (휴식은 귀가 구간 앞에 없다.)
2. 비어 있지 않으면 `start = anchorIsVisit ? anchorTime.plusMinutes(restMin) : anchorTime`, 체류 = `Visit.stayMin`(유효) 또는 `StayTimePolicy.stayMinOf(place)`. 내부적으로 기존 `TimeslotAssigner.assign(PlanInputDto, visits, stayMinutes, matrix)` 를 **그대로** 호출한다. `PlanInputDto` 는 `candidates=visits.place`, `origin=anchorPoint`, `startTime=start`, `endTime`, `returnPoint`, `restMin` 이외의 필수 자리(`transport=PRIVATE_CAR`, `walkLevel=NORMAL`)를 상수로 채운다(`TimeslotAssigner` 가 읽지 않는 값이며 주석으로 남긴다).
3. `overDeadline = !constraintValidator.meetsReturnDeadline(timeline, endTime)`(귀가 도착 == 마감이면 false).
4. 행렬에 필요한 구간이 없으면 `IllegalStateException`(`LegLookup`, 메시지에 좌표 없음, ENG-ERR-01 과 같다).

**소스 제약(기존 테스트가 지킨다):** `JourneyEngine.java` 에 `HashMap`·`HashSet`·`groupingBy`·`parallelStream`·`Random`·`now(`·`ZoneId`·`Clock` 문자열 금지(AC-G3), `org.springframework` import 금지(AC-G2), `pipeline.port` import 는 기존 `RatingWeightProvider` 하나뿐(새 포트 import 금지). `RatingWeightProvider` 를 호출하지 않는다(`weightOf` 0회).

**호환 확인(코드 대조):** `TimeslotAssigner.assign(input, visits, stayMinutes, matrix)` 는 입력 순서대로 `seqNo=index+1`, `arrival = cursor`, `departure = cursor+stay`, `다음 도착 = departure + 이동 + restMin`, 첫 방문 앞·귀가 앞 휴식 없음, 귀가 도착 = 마지막 `cursor + 귀가 이동` 을 계산하고 순서를 바꾸지 않는다(`TimeslotAssigner.java` 41~70행). 읽는 입력은 `origin`·`startTime`·`restMin`·`returnPoint` 뿐이다.

### 2.6 재계산 알고리즘 — `EditPlanner.plan` (의사코드)

미리보기와 적용은 **이 함수 하나**를 쓴다(같은 입력 → 같은 결과). 포트 호출(PlaceResolver·TravelTimeService)은 이 함수 안에서만 일어나며 트랜잭션 밖이다.

```
plan(base, session, ops):
  journey = base.journey
  assert journey.timing != null && journey.origin != null && journey.timing.returnArrivalTime != null
         else 400 MSG_NO_TIMING
  items   = journey.items (seqNo 오름차순)
  frozen  = (마지막 completed 항목의 인덱스 + 1)        # 없으면 0

  # 1. 연산 적용 — 배열 순서대로, 매번 새 불변 목록
  working = items.map(KEPT WorkingItem)
  for op in ops:
      working = EditOperationApplier.apply(working, frozen, op, placeResolver::resolve)
        # REMOVE : 키 일치 항목 제거
        # REPLACE: 같은 위치에 새 장소(종류 REPLACED, 키 유지, addedVia=EDIT, completed=false, 이유 null, 체류=정책)
        # REORDER: orderedItemIds 순서로 재배열(전체 순열, 완료 접두 구간 고정)
        # ADD    : afterSeqNo 번째 뒤에 삽입(종류 ADDED, 키 없음, addedVia=LOCAL_ADD)
  if working.isEmpty(): 400 MSG_EMPTY_RESULT

  # 2. 첫 변경 위치
  firstChanged = 처음으로 (i >= working.size || i >= items.size ||
                           working[i].kind != KEPT || working[i].key != items[i].itemId) 가 되는 i
  unchanged = (working.size == items.size && firstChanged == items.size)

  # 3. 시각 재배정
  if unchanged:
      after = before                                     # 매트릭스 호출 없음
  else:
      anchor = firstChanged == 0
                 ? (journey.origin.point, journey.timing.departureTime, isVisit=false)
                 : (working[firstChanged-1].point, working[firstChanged-1].departureTime, isVisit=true)
      restMin = 휴식 분(아래)
      visits  = working[firstChanged..].map(w -> Visit(w.toCandidate(), w.kind==KEPT ? w.durationMin : null))
      cands   = (anchor 가 방문이면 [앵커 항목]) + visits.place
      matrix  = travelTimeService.buildMatrix(journey.origin.point, cands, journey.transport ?? PRIVATE_CAR)
      result  = scheduler.schedule(Request(anchor.point, anchor.time, anchor.isVisit,
                                           journey.origin.point /*귀가지=출발지*/, restMin,
                                           availableEnd, visits), matrix)

  # 4. 결과 조립
  앞 구간(index < firstChanged): 저장된 시각·체류·좌표 그대로
  경계 항목(index == firstChanged-1): travelTimeToNextMin/Estimated := result.timeline.originTravelMin/Estimated
                                      (visits 가 비면 null/false — 마지막 항목)
  뒤 구간: result.timeline.slots[j] 로 arrival/departure/durationMin/travelToNext/estimated 갱신, seqNo = firstChanged+1+j
  헤더: firstChanged == 0 이면 originTravelMin/Estimated := result.timeline.originTravelMin/Estimated
        returnTravelMin/Estimated := result.timeline.returnTravelMin/Estimated, departureTime 불변
  after.returnArrivalTime = result.timeline.returnArrival
  before = journey.timing                                  # 저장 값
  deltaReturnMin     = minutes(after.returnArrivalTime − before.returnArrivalTime)
  overAvailableTime  = after.returnArrivalTime > availableEnd
  editType           = ops 가 모두 ADD 이면 LOCAL_ADD, 아니면 MANUAL_EDIT
  return EditPlan(...)
```

**휴식 분(`restMin`) 결정(순서대로):** (a) 저장 항목이 2개 이상이면 첫 쌍의 `arrival(2) − departure(1) − travelTimeToNextMin(1)`(0 미만이면 0), (b) 1개이고 세션 `restLevel` 이 있으면 BASIC=15·OFTEN=30(orchestration 상수 복제, 7.3 A5), (c) 그 외 0. 같은 Journey 의 이미 저장된 구간과 같은 간격을 쓰므로 "다음 도착 = 이전 출발 + 이동 + restMin" 이 편집 후에도 성립한다.

**가용 종료 시각:** `journey.timing.departureTime` 의 Asia/Seoul 날짜 + (`session.availableTimeEnd` ?? 18:00). 세션이 없어도 계산한다.

**전체 흐름:**

| 단계 | 미리보기 `previewEdit` | 적용 `applyEdit` | 트랜잭션 |
|---|---|---|---|
| 0 | 형상 검증 `EditOperationValidator` | 같음 | 없음 |
| 1 | `loadEditable` (404 → 403 → 409) | 같음 | readOnly |
| 2 | 세션 조회(없으면 null) | 같음 | 서비스 자체 |
| 3 | `EditPlanner.plan` | 같음 | **없음**(외부 호출) |
| 4 | 초과일 때만 대체 후보 검색 → 응답 조립. 끝 | `commit(journeyId, EditCommit)` | **쓰기**(잠금 → 지문 검증 → 변경 → 로그 → 이벤트) |
| 5 | | 커밋 후 Step E 후속(2.8) | 비동기 |

### 2.7 상태별 허용표와 연산 검증 규칙

**Journey 상태별 허용(결정, 7.1 #P8):**

| API | PLANNING | IN_PROGRESS | COMPLETED |
|---|---|---|---|
| EDT-01 미리보기 | 허용 | 허용(완료 접두 구간 고정) | **409** |
| EDT-02 적용 | 허용 | 허용(완료 접두 구간 고정) | **409** |
| EDT-03 대체 후보 | 허용 | 허용 | 허용(읽기 전용) |
| EDT-04 완료 / EDT-07 해제 | 허용 | 허용 | **409** |
| JRN-06 진행 화면 | 허용 | 허용 | 허용 |

409 메시지: `종료된 여행은 수정할 수 없습니다.`(`INVALID_STATUS_TRANSITION`).

**type 별 필드 규칙(형상 검증, 400 `INVALID_REQUEST`):**

| type | 필수 | 반드시 비어 있어야 함 | 메시지 |
|---|---|---|---|
| REMOVE | `itemId` | `add`·`replace`·`reorder` | `REMOVE 연산에는 itemId 만 필요합니다.` |
| REPLACE | `itemId`, `replace`(placeType·placeRefId) | `add`·`reorder` | `REPLACE 연산에는 itemId 와 replace 가 필요합니다.` |
| REORDER | `reorder.orderedItemIds`(비어 있지 않음, null 원소 없음, **중복 없음**) | `itemId`·`add`·`replace` | `REORDER 연산에는 reorder 만 필요합니다.` / 중복: `orderedItemIds 에 중복된 itemId 가 있습니다.` |
| ADD | `add`(placeType·placeRefId·afterSeqNo ≥ 0) | `itemId`·`replace`·`reorder` | `ADD 연산에는 add 만 필요합니다.` |

**상태 의존 규칙(작업 목록 기준, 연산 순서대로):**

| # | 규칙 | 오류 |
|---|---|---|
| 1 | `itemId`(REMOVE·REPLACE)·`orderedItemIds` 의 모든 id 는 **작업 목록의 키**여야 한다(다른 Journey 의 항목·이미 제거된 항목 포함) | 404 `JOURNEY_ITEM_NOT_FOUND` |
| 2 | 완료 항목을 REMOVE·REPLACE 하거나 REORDER 에서 완료 항목의 위치가 바뀌면 거절 | 400 `완료한 항목은 삭제·교체·순서 변경할 수 없습니다.` |
| 3 | 완료 접두 구간 안의 **미완료** 항목을 REMOVE·REPLACE·REORDER(위치 변경) 하면 거절 | 400 `완료한 항목보다 앞선 구간은 변경할 수 없습니다.` |
| 4 | ADD 의 `afterSeqNo` 가 완료 접두 구간 길이보다 작으면 거절(같으면 허용) | 400 `완료한 항목보다 앞에는 장소를 추가할 수 없습니다.` |
| 5 | ADD 의 `afterSeqNo` 가 현재 작업 목록 크기를 넘으면 거절 | 400 `afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.` |
| 6 | ADD·REPLACE 대상 장소가 존재하지 않으면 거절(`PlaceResolver`) | 404 `PLACE_NOT_FOUND` |
| 7 | ADD·REPLACE 대상 장소가 작업 목록에 이미 있으면 거절(자기 자신으로 교체 포함) | 400 `이미 일정에 있는 장소입니다.` |
| 8 | REORDER 는 작업 목록의 **모든** 키를 정확히 한 번씩 담아야 한다(부분 목록 거절) | 400 `순서 변경에는 모든 항목의 itemId 를 한 번씩 보내야 합니다.` |
| 9 | 같은 요청에서 ADD 가 먼저 적용된 뒤의 REORDER 는 거절(신규 항목은 키가 없다) | 400 `새로 추가한 항목이 있으면 순서를 변경할 수 없습니다. 순서 변경 연산을 먼저 보내세요.` |
| 10 | 모든 연산 적용 후 항목이 0개면 거절 | 400 `일정에는 최소 1곳의 장소가 있어야 합니다.` |
| 11 | 저장된 Journey 에 출발·귀가 정보가 없으면 편집 불가 | 400 `출발·귀가 정보가 없는 일정은 수정할 수 없습니다.` |
| 12 | 쓰기 단계의 지문이 로드 때와 다르면(다른 편집·완료 토글이 먼저 커밋) | 409 `다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.` |

- REPLACE 는 카테고리가 달라도 허용한다(EDT-03 이 같은 카테고리를 제안할 뿐, 7.3 A9). ADD·REPLACE 의 장소가 Journey 권역과 같은지는 검증하지 않는다(PlaceResolver 결과에 권역이 없다, 7.3 A9).
- 완료 접두 구간의 REORDER: `orderedItemIds` 의 앞 `frozen` 개가 현재 앞 `frozen` 개와 **같은 순서**여야 한다(완료 항목이 움직이면 규칙 2, 미완료만 움직이면 규칙 3).
- 변경 없는 요청(예: 현재와 같은 순서의 REORDER)은 200 이고 시각은 그대로, `deltaReturnMin = 0` 이다. 적용 시에도 로그 1행은 남는다(7.3 A7).

### 2.8 Step E 후속 설계

**목표:** (1) 편집으로 seqNo 가 바뀌어도 실행 중이던 이전 Step E 결과가 엉뚱한 항목에 저장되지 않는다. (2) 변경·추가·교체된 항목만 다시 생성하고 나머지의 `recommendReason` 은 보존한다. (3) Step E 가 어떻게 실패해도 EDT-02 는 200. `ReasonGeneration` 포트·`TimelineDto` 는 불변.

| # | 결정 | 설명 |
|---|---|---|
| 1 | **REPLACE 는 새 행** | 교체된 자리는 기존 행을 orphanRemoval 하고 새 `JourneyItem`(새 itemId, `addedVia=EDIT`)을 만든다. `JourneyItem.changePlace`(CSD 6.10)를 쓰지 않는다. 그러면 **itemId ⇔ 장소 인스턴스**가 되어 행 단위 UPDATE 가 엉뚱한 장소에 닿을 수 없다(오래된 쓰기는 삭제된 행을 겨냥해 0행 갱신으로 실패한다) |
| 2 | **편집 이력 가드(생성 직후 Step E 의 seqNo 경합)** | `updateReasons`(seqNo 키)·`failReasons` 는 Journey 를 읽은 **뒤** `journeyRepository.hasEditLog(journeyId)` 로 편집 이력을 확인한다. 이력이 있으면 `updateReasons` 는 WARN 후 아무것도 저장하지 않고(상태도 DONE 으로 바꾸지 않음) `failReasons` 는 event_log 1행만 남기고 reasonStatus 는 바꾸지 않는다. 편집이 이미 이 Journey 를 재구성했으므로 seqNo 키 결과는 신뢰할 수 없고, 빠진 항목은 편집이 만든 Step E 가 채운다(#4). 이력이 없는 Journey 의 동작은 그대로다 |
| 3 | **편집 후 결과는 itemId 키로 저장** | `runEdited` 는 편집 직후 스냅샷(응답 DTO)의 `seqNo → itemId` 대응으로 결과를 `Map<Long itemId, String>` 로 바꿔 `applyEditedReasons` 로 저장한다. 그 사이 항목이 삭제됐거나 교체됐으면 그 id 는 무시된다. 저장 항목은 **재생성 대상 itemId 뿐**이다 |
| 4 | **재생성 대상** | `ADDED`·`REPLACED` 새 행 전부. 추가로 편집 전 `reasonStatus ≠ DONE`(PENDING 중이거나 FAILED)이면 이유가 NULL 인 유지 항목 전부(생성 직후 Step E 가 버려지거나 실패한 경우의 보충). REMOVE·REORDER 만 있고 편집 전 상태가 DONE 이면 대상 0개 → 이벤트·PENDING 전이 없음 |
| 5 | **PENDING 복귀** | 대상이 있으면 쓰기 트랜잭션에서 `Journey.restartReasonGeneration()`(→ PENDING). 유지 항목의 이유는 건드리지 않는다. 이 동안 JRN-02 는 `reasonStatus=PENDING` 이지만 **유지 항목의 이유는 값이 있다**(생성 시와 다름, 7.2 #10) |
| 6 | **중복 실행 방지(최신 편집 우선)** | 이벤트의 `revision`(= 새 `journey_edit_log.log_id`)을 러너가 Journey 별 `ConcurrentHashMap` 에 최댓값으로 기록한다(`noteEditRevision`, 제출 직전). 실행 시작·결과 저장 직전에 `latest != revision` 이면 이 실행은 **폐기**(저장·실패 기록 모두 하지 않고 INFO 로그). 최신 편집의 대상은 편집 전 상태가 PENDING 이면 이유 NULL 항목 전부를 포함하므로(#4) 폐기해도 빠지지 않는다. 항목은 완료·폐기 시 `remove(journeyId, revision)`(비교 후 삭제)으로 정리한다. 단일 인스턴스·인메모리 실행기 가정(7.3 A6) |
| 7 | **실패해도 200** | EDT-02 응답은 커밋 시점에 만들어지며 Step E 와 무관하다. 리스너·러너는 예외를 던지지 않는다. 실패는 `failEditedReasons`(REQUIRES_NEW): 저장된 `reasonStatus` 가 **PENDING 일 때만** FAILED 로 바꾸고(이미 DONE 이면 그대로) event_log 1행(`reason_generation_failed`, payload `{journeyId, cause}`)을 남긴다. FAILED 여도 유지 항목의 이유는 그대로다 |
| 8 | **호출 입력** | 전체 `TimelineDto`(편집 직후 스냅샷의 모든 슬롯)와 빈 후보 목록으로 `ReasonGeneration.generate` 를 **1회** 호출하고 결과 중 대상 seqNo 만 쓴다(`toReasonMap` 의 `knownSeqNos` 를 대상 seqNo 집합으로 좁힌다). 가상 스레드·호출자 타임아웃·결과 정규화(공백·500자·미지 seqNo)는 생성 때와 같다 |
| 9 | **실행기** | `@Async(AsyncConfig.STEP_E_EXECUTOR)` 를 명시한다(이름 없는 `@Async` 금지). 풀 2·큐 50·타임아웃 30초는 생성 때와 **같은 실행기·같은 프로퍼티**를 쓰며 가정으로 둔다(7.3 A6) |
| 10 | **커밋 경계** | 이벤트는 `commit` 트랜잭션 안에서 flush 뒤 1회 발행하고 `AFTER_COMMIT` 에서만 전달된다. 롤백되면 전달되지 않는다. 리스너의 제출 거절(`TaskRejectedException`)은 잡아서 `failEditedReasons(EXECUTOR_REJECTED)` |

**생성 직후 PENDING 과 편집이 겹칠 때(요약):**

```
t0 JRN-01 커밋(PENDING) → create-run 시작(seqNo 키)
t1 EDT-02 커밋: REMOVE seq1 → seqNo 재부여, edit_log 1행, 대상 = 이유 NULL 항목 전부, PENDING 유지, edit-run 제출
t2 create-run 완료 → updateReasons: journey 읽음 → hasEditLog=true → 저장 안 함(WARN)
t3 edit-run 완료 → applyEditedReasons(itemId 키) → DONE
```

**`applyEditedReasons` 의미:** Journey 가 없으면 WARN 후 반환. `reasonByItemId` 에 있고 Journey 에 있는 itemId 의 항목만 `updateReason`, 나머지는 건드리지 않음, 맵에만 있는 id 는 무시, 마지막에 `markReasonStatus(DONE)`. `CurrentUserProvider` 를 호출하지 않는다(시스템 호출).

**의존 규칙 테스트(AC-JR-D2·D6·D8) 영향 — 충돌 없음:**

| 기존 AC | 이 설계의 영향 | 근거 |
|---|---|---|
| D2 | `journey/event` 소스는 여전히 2개. pipeline import 는 허용 4종뿐. `JourneyEditedEvent` 는 `journey.service` 라 pipeline import 가 아니다 | 새 메서드를 기존 두 클래스에 추가 |
| D6 | `JourneyCreatedEvent` 불변. 편집 이벤트는 별도 record | |
| D8 | `@TransactionalEventListener`·`@Async` 가 **여전히 각 한 파일**에만 있다(파일 단위 검사). `onJourneyCreated`·`run` 의 어노테이션·시그니처 불변 | 테스트 의도("한 곳, 실행기 이름 명시")는 새 AC-ED-D6·D7 로 편집 메서드까지 확장 |
| D5 | 새 메서드 이름이 기존과 겹치지 않는다(`save`·`updateReasons`·`failReasons` 오버로드 없음). 새 쓰기 메서드는 `@Transactional`, 읽기 메서드는 클래스 readOnly | |
| D1 | `journey/{service,entity,dto}` 에 pipeline import 없음(`JourneyEditService`·새 DTO 모두) | |

### 2.9 JRN-06 규칙 (현재·다음 판정, 날씨)

- **시계:** `JourneyEditOrchestrator` 가 기존 `Clock` 빈(`JwtConfig`, UTC)을 주입받고 `now = clock.instant()` 를 쓴다. 날짜 계산이 필요하면 `clock.withZone(Asia/Seoul)`. 이 슬라이스에서 `Clock` 빈을 추가·교체하지 않는다(AC-JR-D10 유지). 단위 테스트는 `Clock.fixed(...)` 를 생성자에 넘기고, 통합 테스트는 **현재 시각 기준 상대 시각 픽스처**(±1시간 이상)를 쓴다.
- **판정(`LiveItemSelector.select(itemsBySeqNo, now)`):** 대상은 `completed == false` 이고 `arrivalTime`·`departureTime` 이 모두 non-null 인 항목.

| 값 | 규칙 |
|---|---|
| `currentItem` | 대상 중 `arrival ≤ now < departure` 인 첫 항목(seqNo 오름차순). 없으면 null |
| `nextItem` | 대상 중 `arrival > now` 인 첫 항목(seqNo 오름차순). 없으면 null |

| 상황 | current | next |
|---|---|---|
| 첫 도착 전 | null | 1번 |
| 체류 중(`arrival ≤ now < departure`) | 그 항목 | 다음 미완료(도착이 now 이후) |
| `now == departure` (이동 시작) | null | 다음 |
| 이동 중 | null | 다음 |
| 마지막 항목 체류 중 | 그 항목 | null |
| 마지막 출발 이후 | null | null |
| 모든 항목 완료 | null | null |
| 체류 중이지만 이미 완료 처리된 항목 | null(건너뜀) | 다음 미완료 |
| 시간이 지났는데 미완료인 항목 | current·next 모두 아님(체크리스트에는 남음) | 다음 항목이 있으면 그것 |
| `arrival == departure`(체류 0분) | current 가 될 수 없음 | 도착 전까지 next 가능 |

- **`journey`:** `JourneyService.get`(404 → 403, 읽기 전용 트랜잭션)의 `JourneyResponseDto`(17필드, 완료 체크 목록 포함).
- **날씨:** 좌표 = `currentItem` ?? `nextItem` ?? Journey 출발지(`journey.origin.point`). 좌표가 없으면 포트를 부르지 않고 `weather=null`. `WeatherClient.forecast(lat, lng)` 가 `Optional.empty()` 이거나 `RuntimeException` 이거나 알 수 없는 condition 이면 **200 + `weather=null`**(예외는 WARN 한 줄, 메시지·좌표 미포함). 값이 있으면 `{condition, temperatureCelsius}`. 호출은 트랜잭션 밖이다(`JourneyService.get` 반환 후).
- 서버 시각 자체는 응답에 담지 않는다(계약 4키 고정). 프론트는 자기 시계를 쓰고 이 응답을 주기적으로 다시 받는다.

### 2.10 EDT-03 후보 선정 규칙

1. `loadReadable`(404 → 403) → 항목 없음 404 `JOURNEY_ITEM_NOT_FOUND`.
2. 세션이 없으면(`sessionId` null·`SESSION_NOT_FOUND`) `[]`(200, 검색 호출 0).
3. `candidateSearch.search(session)`(트랜잭션 밖, `JourneyOrchestrator` 와 같은 호출) → 후보 중 `category == 대상 항목.category` 이고 `(placeType, placeRefId)` 가 **현재 일정의 어떤 항목에도 없는** 것만.
4. **결정적 정렬:** `score` 내림차순 → `placeType.name()` 오름차순 → `placeRefId` 오름차순(포트의 반환 순서에 의존하지 않는다). 앞 4곳(`MAX_CANDIDATES = 4`). 4곳 미만이면 있는 만큼, 0곳이면 `[]`.
5. 응답 `ReplacementCandidateResponseDto` 는 후보의 스냅샷 값(이름·좌표·출처). "같은 시간대" 조건은 `CandidateSetDto` 에 영업시간이 없어 적용하지 않는다(7.2 #2).
6. Fake 데이터는 권역당 FOOD 가 1곳이라 FOOD 항목의 후보는 `[]` 다(정상).
7. 읽기 전용: DB 쓰기 0, LLM 0, `event_log` 0.

미리보기의 `alternatives`: `overAvailableTime == true` 일 때만. 작업 목록 중 `ADDED`·`REPLACED` 항목의 카테고리(연산 순서, 중복 제거)마다 위 3~4 와 같은 규칙(**변경 후 일정**에 없는 장소만)으로 고르고, 합쳐서 최대 4곳(`MAX_CANDIDATES`), 같은 장소는 한 번. 검색은 **한 번만** 호출한다. ADD·REPLACE 가 없으면(REORDER·REMOVE 만으로 초과) `[]`. 초과가 아니면 검색을 호출하지 않는다.

### 2.11 journey_edit_log · event_log 내용

**journey_edit_log (적용마다 정확히 1행, 같은 트랜잭션):**

| 컬럼 | 값 |
|---|---|
| `journey_id` | 대상 Journey |
| `edit_type` | 모든 연산이 ADD 이면 `local_add`, 그 밖(혼합 포함)은 `manual_edit` |
| `reason_text`, `reason_codes` | NULL |
| `before_snapshot` | 변경 전, 저장된 값. `firstChanged` 번째(0 기반) 이후 항목 + 헤더 값 |
| `after_snapshot` | 변경 후(flush 로 itemId 가 나온 뒤). 같은 구간(`firstChanged` 번째 이후) + 헤더 값 |

스냅샷 JSON(키 고정, lat/lng 포함, 출발지 좌표·메모·이유 본문은 넣지 않는다):

```json
{
  "fromSeqNo": 2,
  "departureTime": "2026-10-17T09:00:00+09:00",
  "originTravelMin": 9,
  "returnTravelMin": 12,
  "returnArrivalTime": "2026-10-17T15:30:00+09:00",
  "items": [
    {"itemId": 102, "seqNo": 2, "placeType": "LOCAL_POI", "placeRefId": 900002, "placeName": "정읍 한식당(샘플)",
     "category": "FOOD", "lat": 35.5, "lng": 126.88, "arrivalTime": "...", "departureTime": "...",
     "durationMin": 60, "travelTimeToNextMin": 4, "travelEstimated": true, "completed": false, "addedVia": "INITIAL"}
  ]
}
```

- `fromSeqNo = firstChanged + 1`. 변경이 없으면(`unchanged`) `items` 는 빈 배열이고 헤더 값만 담긴다. 영향 구간이 끝까지라서 "변경 없는 앞 구간"은 들어가지 않는다.
- 시각 문자열은 `+09:00`, enum 은 API 표기(이름).

**event_log:** REMOVE 연산마다 1행 — `event_type='journey_item_removed'`, `user_id`·`session_id`·`journey_id` 컬럼 채움(세션이 없으면 `session_id` NULL), payload 3키 `{"journeyId","itemId","placeName"}`(API 설계서 09 시트). REPLACE 로 사라진 옛 행·REORDER·ADD 는 행을 만들지 않는다. 한 요청에 REMOVE 2건이면 2행. `llm_call` 은 ③ 데코레이터 소관(만들지 않는다).

### 2.12 로깅

- SLF4J. 편집: INFO `journey.edit.applied journeyId={} ops={} added={} removed={} replaced={} reordered={} firstChanged={} deltaReturnMin={} over={} targets={}`, preview 는 DEBUG. 충돌: WARN `journey.edit.conflict journeyId={}`.
- Step E: 생성 때의 `journey.reason.done`·`journey.reason.failed` 형식을 따르고 `edit=true`, `revision`, 폐기는 INFO `journey.reason.superseded journeyId={} revision={} latest={}`.
- JRN-06: 날씨 실패 WARN `journey.live.weather_failed journeyId={} errorType={}`.
- **어떤 로그에도** 출발지·좌표·메모·추천 이유 본문·예외 메시지·`userId`/`sessionId` 를 남기지 않는다.

---

## 3. ERD / 스키마

**변경 없음.** Flyway 신규 마이그레이션 **없음**(V30~V39 미사용). 근거(DDL 대조):

| 필요한 것 | 이미 있는 것 |
|---|---|
| 편집 이력 | `journey_edit_log(edit_type CHECK 'manual_edit'/'replan'/'local_add', reason_text, reason_codes, before_snapshot JSONB, after_snapshot JSONB)`, `idx_journey_edit_log_journey_id` (가드 쿼리도 이 인덱스를 쓴다) |
| 삭제 이벤트 | `event_log(event_type, payload JSONB, user_id/session_id/journey_id FK SET NULL)`, `idx_event_log_journey_id` |
| 항목 재번호 | `uq_journey_item_seq UNIQUE(journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED` — 순서 교환·삽입·삭제 중 일시 중복을 커밋 시점에 검사 |
| 추가·교체 출처 | `journey_item.added_via CHECK ('initial','local_add','edit','replan')` |
| 완료 | `journey_item.is_completed BOOLEAN NOT NULL DEFAULT FALSE` |
| 이유 상태 | `journey.reason_status CHECK ('PENDING','DONE','FAILED')` |

```
journey ─1:N─ journey_item        (orphanRemoval: REMOVE·REPLACE 로 사라진 행은 DELETE)
journey ─1:N─ journey_edit_log    (적용마다 1행)
journey ─1:N─ event_log           (journey_item_removed, ON DELETE SET NULL)
journey_item ←─ photo.journey_item_id (ON DELETE SET NULL: 삭제된 항목의 사진은 매칭 해제)
```

- **쓰기 컬럼:** `journey`(`origin_travel_*`, `return_travel_*`, `reason_status`), `journey_item`(INSERT/DELETE, `seq_no`, 시각·이동·체류, `is_completed`), `journey_edit_log` 1행, `event_log` N행.
- **`journey.updated_at`:** `@DynamicUpdate` 라 헤더 컬럼이 실제로 바뀔 때만 트리거가 갱신한다. 시각 값이 모두 같으면 갱신되지 않을 수 있다(JRN-03 정렬에 반영되지 않을 수 있음, 7.3 A8). 미리보기는 어떤 행도 쓰지 않으므로 `updated_at` 이 변하지 않는다.
- **`recommend_reason`:** 편집은 이 컬럼을 새 행에서만 NULL 로 시작시키고 유지 행의 값을 건드리지 않는다.

## 4. Repository 요구사항

- `JourneyRepository.findWithItemsByJourneyId(UUID)` (기존) — `JourneyEditService.loadEditable/loadReadable/complete/uncomplete`. 항목 수와 무관하게 쿼리 1회.
- **신규** `JourneyRepository.lockByJourneyId(UUID)` — `@Lock(PESSIMISTIC_WRITE)`, `commit` 첫 줄. **항목 fetch join 에 `FOR UPDATE` 를 붙이지 않는다**(PostgreSQL 이 nullable 쪽 outer join 에 `FOR UPDATE` 를 거절한다). 잠근 뒤 같은 영속성 컨텍스트에서 `findWithItemsByJourneyId` 또는 `getItems()` 로 항목을 읽는다.
- **신규** `JourneyRepository.hasEditLog(UUID)` — `updateReasons`·`failReasons` 가드 전용. 존재 확인 쿼리 1회.
- `JourneyEditLogRepository.save` (기존) — 적용당 1행. `EventLogRepository.save` (기존) — REMOVE 마다.
- 성능 요구: 편집 적용의 SELECT 수는 항목 수와 무관(잠금 1 + 항목 1 + 가드 0). INSERT/UPDATE/DELETE 는 변경된 행 수에 비례. 미리보기는 SELECT 만(읽기 1 + 세션 1 + 포트 내부 조회). 캐시 대상 없음(사용자별 데이터).
- `place/**` 는 읽기만 하며 `PlaceService` 를 만들지 않는다(없다). EDT-03·alternatives 는 `CandidateSearch` 포트로만 후보를 얻는다.

---

## 5. 보안 / 입력 검증

- **인증:** `Authorization: Bearer`(게스트·회원). 토큰 없음·만료·위조는 컨트롤러 전에 401, 서비스는 호출되지 않는다.
- **인가:** 서비스 계층 `currentUserProvider.assertOwner(journey.user.userId)`. 404(없음) → 403(남의 것) 순서, 소유자 NULL → 403. 쓰기 단계(`commit`)가 소유권을 **다시** 확인한다(읽기와 쓰기 사이의 소유자 변경 방어). 토큰의 `userId` 만 신뢰한다(`X-User-Id` 헤더 무시).
- **서버가 값을 정한다:** 클라이언트는 장소를 `(placeType, placeRefId)` 로만 지정한다. 장소명·좌표·출처는 `PlaceResolver` 스냅샷으로만 채운다(임의 좌표·이름 주입 불가). 시각·체류·이동시간은 모두 서버 계산이며 요청으로 받지 않는다.
- **입력 검증(경계):**

| 입력 | 규칙 | 위반 시 |
|---|---|---|
| path `journeyId` / `itemId` | UUID / Long 형식 | 400 |
| `operations` | 1~20건, null 원소 없음 | 400 |
| `type` | 4값, 필수 | 400 |
| 연산별 필드 | 2.7 표(필수·금지) | 400 |
| `itemId`·`placeRefId`·`orderedItemIds[*]` | 양수 | 400 |
| `afterSeqNo` | 필수, 0 이상, 작업 목록 크기 이하, 완료 접두 구간 길이 이상 | 400 |
| `orderedItemIds` | 중복 없음, 최대 50, 작업 목록 키의 전체 순열 | 400 / 404 |

- **자원 보호:** 연산 최대 20건(= PlaceResolver 호출 ≤ 20, Step E 대상 ≤ 20, 이동시간 후보 ≤ 항목 수 + 20). 행 잠금은 편집 적용 구간에만 짧게 잡는다(외부 호출은 잠금 전에 끝난다). 속도 제한은 미정(orchestration 7.4 #9).
- **외부 출력은 데이터:** `PlaceResolver`·`CandidateSearch`·`WeatherClient`·`ReasonGeneration` 결과는 신뢰하지 않는다(Step E 는 정규화 규칙 재사용, 날씨 알 수 없는 condition 은 null 처리, 후보는 카테고리·중복 필터).
- **민감 정보:** 출발지 좌표·메모는 로그·`journey_edit_log`·`event_log`·예외 메시지에 넣지 않는다. 스냅샷에는 장소 좌표만 있다(CSD 6.11). 오류 응답에 `userId`·토큰·스택트레이스가 없다.
- **500:** 행렬 구간 누락(`IllegalStateException`) 등 예상 못한 예외는 `GlobalExceptionHandler` 가 기본 메시지로 변환한다.

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). 번호는 기존 AC(`AC-JR-*`, `AC-A*` 등)와 겹치지 않게 **`AC-ED-{그룹}{번호}`** 를 쓴다. 레벨: **단위**(Spring 없는 JUnit+Mockito), **WebMvc**(`@WebMvcTest(JourneyEditController.class)`), **통합**(`@SpringBootTest`+Testcontainers+`@ActiveProfiles("fake")`, `JourneyIntegrationSupport` 상속). 모든 AC 는 Given/When/Then 이다. "필수"는 요구사항의 필수 테스트다.

### 6.0 공통 픽스처 · 테스트 지원 · 규칙

- **재사용:** `JourneyIntegrationSupport`(세션 행 직접 삽입, `createJourneyData`, `journeyRow`, `itemRows`, `awaitReasonStatus`), `JourneyPortStubs`(`ScriptableCandidateSearch`·`ScriptableReasonGeneration`·`ScriptableTravelTimeService` 계열, `reset()`), `JourneyDbFixtures`, `Eventually`, `QueryCounter`, `ApiJson`, `ContractAssertions`, `JwtTestSupport`. `@Transactional` 을 테스트 클래스에 붙이지 않는다. `Clock` 빈을 덮어쓰지 않는다.
- **신규 지원:** (a) `EditFixtures` — Journey 와 N개 항목(완료 여부·`restMin`·구간 이동시간 표)을 DB 에 직접 삽입, (b) `ScriptableTravelTimeService`(구간별 분·estimated·예외를 지정; 마감 초과·휴식 관계식 검증용), (c) `ScriptablePlaceResolver`(장소 표·`PLACE_NOT_FOUND`·호출 기록), (d) `ScriptableWeatherClient`(empty/예외/값, 호출 기록). Fake 장소는 6곳뿐이라(권역당 3곳, FOOD 1) 추가 장소는 (c)로 만든다.
- **게이트 규칙:** Step E 스텁은 기본 게이트 닫힘(journey-read 6.0). 결과(DONE/FAILED)를 보는 테스트만 `release()`/`respondWith`/`failWith` 를 쓴다.
- **별도 컨텍스트:** Step E 타임아웃(`app.journey.reason-timeout=PT0.5S`)·포화(`pool-size=1, queue-capacity=0`)는 journey-read 와 같은 `@TestPropertySource` 컨텍스트를 쓴다.
- **동기 경계 원칙:** "커밋 전 미실행"·"정확히 1회"·"호출 0회"는 `ReasonGenerationRunner` mock(`@MockitoBean`)의 호출로 증명하고 `sleep` 에 의존하지 않는다.
- **오류 단언:** `ApiJson.error(result, code)`, 메시지는 2.7 표의 문자열과 **정확히** 같다.
- **미리보기 = 적용 비교 규칙:** `items` 는 `(seqNo, placeType, placeRefId, arrivalTime, departureTime, durationMin, travelTimeToNextMin, travelEstimated, completed, addedVia)` 와 유지 항목의 `itemId`·`recommendReason`, 새 항목은 `itemId` 만 제외하고 같고, `after == apply.timing`(출발·이동·귀가 5값 + `returnArrivalTime`)이다.

### 6.1 V. 연산 형상 검증 — 여행자로서, 나는 잘못된 편집 요청이 저장되기 전에 거절되길 원한다. (EDT-01·02, `EditOperationValidator` 단위 + WebMvc)

- **AC-ED-V1 (정상, 필수) 4종 정상 형상:** REMOVE `{itemId}`, REPLACE `{itemId, replace}`, REORDER `{reorder}`, ADD `{add}` 각각 → 통과(WebMvc: 서비스가 올바른 인자로 1회 호출되고 200). 단위·WebMvc.
- **AC-ED-V2 (에러, 필수) type 별 필수 필드 누락:** REMOVE 에 itemId 없음, REPLACE 에 itemId 없음/replace 없음/placeRefId·placeType 없음, REORDER 에 reorder 없음/빈 목록/null 원소, ADD 에 add 없음/afterSeqNo 없음(null)/음수/placeRefId 없음 → 400 `INVALID_REQUEST`, 메시지가 2.7 표와 같고 서비스 호출 0. 단위·WebMvc.
- **AC-ED-V3 (에러, 필수) type 에 맞지 않는 필드 동시 존재:** REMOVE+add, REPLACE+reorder, REORDER+itemId, ADD+replace 등 → 400. 단위·WebMvc.
- **AC-ED-V4 (에러) operations 경계:** null·`[]`·21건 → 400(메시지 `operations: 편집 연산은 1건 이상 20건 이하여야 합니다.`), 20건은 통과. WebMvc.
- **AC-ED-V5 (에러) 형식:** `type` 누락·`"MOVE"`·본문 없음·깨진 JSON → 400. `itemId=0`·`-1`, `placeRefId=0`, `orderedItemIds` 에 중복·0·null → 400. 경로 `itemId=abc` → 400. WebMvc.
- **AC-ED-V6 (에러) 검증이 조회보다 먼저:** 없는 Journey + 잘못된 본문 → **400**(404 아님), 남의 Journey + 잘못된 본문 → **400**(403 아님), 없는 Journey + 올바른 본문 → 404. 통합 또는 WebMvc+서비스 mock.

### 6.2 O. 연산 적용 의미 — 여행자로서, 나는 빼기·바꾸기·순서변경·추가가 내가 정한 대로 반영되길 원한다. (`EditOperationApplier` 단위 + 통합)

- **AC-ED-O1 (정상, 필수) REMOVE:** 5개 일정(비완료)에서 3번 제거 → 4개, seqNo 1~4 연속, 뒤 항목의 도착·출발이 당겨졌다. 앞 항목은 시각 불변. 단위·통합.
- **AC-ED-O2 (정상, 필수) REPLACE:** 2번을 다른 장소로 교체 → 같은 위치(seqNo 2)에 새 장소, `addedVia=EDIT`, `completed=false`, `recommendReason=null`, 체류 = `StayTimePolicy`(장소의 stayMin → durationMin → 카테고리 기본값), 장소명·좌표·출처는 `PlaceResolver` 스냅샷, **itemId 는 기존 id 가 아니다**(통합: 옛 행 DELETE·새 행 INSERT). 단위·통합.
- **AC-ED-O3 (정상, 필수) REORDER:** `orderedItemIds` 순서 그대로 배열(최근접·카테고리 순서가 아니어도 엔진이 재정렬하지 않는다), seqNo 재부여, 모든 항목의 `itemId` 유지(교환이 UNIQUE 위반 없이 커밋). 단위·통합.
- **AC-ED-O4 (정상, 필수) ADD 위치:** `afterSeqNo=0` → 맨 앞, `=n` → 맨 뒤, 중간 → 그 뒤. `addedVia=LOCAL_ADD`, 새 itemId, 체류는 정책 값. 단위·통합.
- **AC-ED-O5 (엣지, 필수) 연산 순서 적용:** `[REMOVE 1번, ADD afterSeqNo=1]` 은 ADD 의 위치가 **REMOVE 적용 후의** 목록 기준(원래 2번이던 항목 뒤)이고, `[ADD afterSeqNo=1, REMOVE 1번]` 과 결과가 다르다. `[REORDER, REMOVE]` 와 `[REMOVE, REORDER]`(후자는 순열 불일치 400)도 구분. 단위·통합.
- **AC-ED-O6 (엣지) 키 유지:** REPLACE 한 자리를 같은 요청의 뒤 연산이 옛 itemId 로 가리킬 수 있다(REPLACE 후 REMOVE → 자리 제거, 새 행 없음). REMOVE 후 같은 itemId 로 REPLACE → 404 `JOURNEY_ITEM_NOT_FOUND`. 단위.
- **AC-ED-O7 (에러) ADD 뒤 REORDER:** `[ADD, REORDER]` → 400 `새로 추가한 항목이 있으면 순서를 변경할 수 없습니다. 순서 변경 연산을 먼저 보내세요.`. `[REORDER, ADD]` 는 통과. 단위·통합.
- **AC-ED-O8 (에러) 중복 장소:** 이미 일정에 있는 장소 ADD, 다른 항목의 장소로 REPLACE, 자기 자신으로 REPLACE → 400 `이미 일정에 있는 장소입니다.`. 단위.
- **AC-ED-O9 (에러, 필수) 존재하지 않는 대상:** 없는 itemId·**다른 Journey 의 itemId** → 404 `JOURNEY_ITEM_NOT_FOUND`, 없는 장소 → 404 `PLACE_NOT_FOUND`, `afterSeqNo` > 항목 수 → 400 `afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.`. DB 불변. 단위·통합.
- **AC-ED-O10 (에러) REORDER 순열:** 일부 id 만(`전체 키 누락`) → 400 `순서 변경에는 모든 항목의 itemId 를 한 번씩 보내야 합니다.`, 모르는 id → 404, 중복 → 400(V3). 단위.
- **AC-ED-O11 (에러) 결과가 비면 거절:** 모든 항목을 REMOVE → 400 `일정에는 최소 1곳의 장소가 있어야 합니다.`, DB·로그 불변. 단위·통합.
- **AC-ED-O12 (엣지) 변경 없음:** 현재와 같은 순서의 REORDER → 200, 시각·순서 불변, `deltaReturnMin=0`, 포트(`TravelTimeService`) 호출 0. 적용 시 edit_log 1행. 단위·통합.
- **AC-ED-O13 (엣지) 마지막 항목 제거·첫 항목 제거:** 마지막 제거 → 귀가 구간이 새 마지막 항목 기준, 첫 항목 제거 → 출발→첫 구간이 새 첫 항목 기준(`origin_travel_min` 갱신). 단위·통합.
- **AC-ED-O14 (엣지) 카테고리 다른 REPLACE:** FOOD 자리를 SIGHTSEEING 장소로 교체해도 허용. 단위.

### 6.3 C. 완료 항목 고정 — 여행자로서, 나는 이미 다녀온 장소와 그 시각이 편집으로 바뀌지 않길 원한다.

- **AC-ED-C1 (에러, 필수) 완료 항목 거절:** 완료 항목에 REMOVE·REPLACE, REORDER 로 완료 항목 위치 변경 → 400 `완료한 항목은 삭제·교체·순서 변경할 수 없습니다.`(미리보기·적용 동일, DB 불변). 단위·통합.
- **AC-ED-C2 (정상, 필수) 완료 구간 불변·뒤 구간 재배정:** 1·2번 완료 상태에서 4번 REMOVE → 1·2번의 `seqNo`·`arrivalTime`·`departureTime`·`durationMin`·장소가 **바이트 단위로 같고**, 3번 이후는 `arrival(3) = departure(2) + 이동(2→3) + restMin` 이다. 단위·통합.
- **AC-ED-C3 (에러, 필수) 완료 접두 구간의 미완료 항목:** 1·3번 완료, 2번 미완료 → 2번 REMOVE·REPLACE·이동 → 400 `완료한 항목보다 앞선 구간은 변경할 수 없습니다.`. 단위·통합.
- **AC-ED-C4 (에러) ADD 위치:** 마지막 완료 항목(seqNo k)에 대해 `afterSeqNo < k` → 400 `완료한 항목보다 앞에는 장소를 추가할 수 없습니다.`, `afterSeqNo == k` → 허용(완료 항목 바로 뒤). 단위·통합.
- **AC-ED-C5 (엣지, 필수) 경계 항목 이동 갱신:** 마지막 완료 항목의 `travelTimeToNextMin`·`travelEstimated` 는 새 다음 항목에 맞게 바뀌지만 `arrival`·`departure`·`seqNo` 는 불변이다. 단위·통합.
- **AC-ED-C6 (엣지) 모든 항목 완료:** 전부 완료 후 REMOVE → 400, 맨 뒤 ADD → 허용(앵커 = 마지막 완료 항목, 귀가 구간 재계산). 단위·통합.
- **AC-ED-C7 (정상) 완료 해제 후 편집:** EDT-07 로 완료를 해제하면 같은 편집이 허용된다. 통합.
- **AC-ED-C8 (엣지) 완료 항목 없음:** 앵커는 출발지와 저장된 출발 시각이며 `origin_travel_*` 가 새 첫 항목 기준으로 갱신된다(첫 항목이 바뀐 경우). 단위·통합.

### 6.4 R. 재계산 · 휴식 · 마감 — 여행자로서, 나는 편집 뒤에도 시각표가 이동·체류·휴식으로 정확히 이어지고 마감 초과를 알려 주길 원한다.

- **AC-ED-R1 (정상, 필수) 휴식 관계식 유지:** `restMin=30`(세션 OFTEN)인 일정에서 REMOVE·REPLACE·REORDER·ADD 각각 적용 후 모든 인접 쌍이 `arrival(n+1) − departure(n) − travelTimeToNextMin(n) == 30`, 첫 방문 앞(`arrival(1) = departure + originTravelMin`)과 귀가 구간 앞(`returnArrival = departure(last) + returnTravelMin`)에는 휴식이 없다. 완료 구간이 있는 경우의 경계 쌍도 같다. 단위·통합.
- **AC-ED-R2 (정상) restMin 유도:** 항목 ≥ 2 이면 저장된 첫 쌍에서, 1개이면 세션 `restLevel`(BASIC 15·OFTEN 30), 세션이 없거나 값이 없으면 0. 단위.
- **AC-ED-R3 (정상) 앞 구간 불변:** 첫 변경 위치 앞 항목의 시각·이동·체류가 저장 값 그대로다(포트가 다른 값을 돌려줘도). 단위.
- **AC-ED-R4 (정상) 체류시간:** 새 항목 = `StayTimePolicy.stayMinOf`(PlaceCandidateDto 의 stayMin → durationMin → 카테고리 기본값), 유지 항목 = 저장된 `durationMin`(null 이면 정책 값). 단위.
- **AC-ED-R5 (정상, 필수) deltaReturnMin:** `after.returnArrivalTime − before.returnArrivalTime`(분). 35분 늘어나는 ADD → `35`, 줄어드는 REMOVE → 음수, 같으면 0. `before` 는 저장된 `timing.returnArrivalTime`. 단위·통합.
- **AC-ED-R6 (엣지, 필수) overAvailableTime 경계:** 귀가 도착 == 가용 종료 → false, 1분 늦음 → true, 1분 이름 → false. 가용 종료 = 출발일(Asia/Seoul) + 세션 `availableTimeEnd`, 세션 없음·값 없음 → 18:00. 단위·통합.
- **AC-ED-R7 (정상, 필수) 초과 시 alternatives:** 초과이고 ADD·REPLACE 가 있으면 그 카테고리의 후보를 `[score↓, placeType, placeRefId]` 순으로 최대 4곳(변경 후 일정에 있는 장소 제외, 중복 없음). 초과가 아니면 `alternatives == []` 이고 `CandidateSearch` 호출 0. ADD·REPLACE 없이 초과 → `[]`. 단위·통합.
- **AC-ED-R8 (정상, 필수) 초과여도 적용:** `overAvailableTime=true` 인 편집도 apply 는 200 으로 저장되고 응답 `timing.returnArrivalTime` 이 마감 이후다. 단위·통합.
- **AC-ED-R9 (정상) 헤더 갱신:** `return_travel_min`·`return_travel_estimated` 가 새 마지막 항목 기준으로 바뀌고 `departure_time`·출발지 이름/좌표는 불변. `routeEstimated` 가 구간 estimated 와 일치. 통합.
- **AC-ED-R10 (회귀, 필수) 엔진 `plan` 미사용:** 편집 경로에서 `JourneyEngine.plan` 호출 0, `RatingWeightProvider.weightOf` 호출 0(스파이). 단위·통합.
- **AC-ED-R11 (에러) 출발·귀가 정보 없음:** `departure_time`·출발지 좌표가 NULL 인 Journey(픽스처) → 400 `출발·귀가 정보가 없는 일정은 수정할 수 없습니다.`. 통합.
- **AC-ED-R12 (에러) 포트 실패:** `TravelTimeService` 가 `BusinessException(ROUTE_CALL_FAILED)` → 502, 미리보기·적용 모두 DB 불변. 행렬 구간 누락 → 500 `INTERNAL_ERROR`(메시지에 좌표 없음). 단위·통합.
- **AC-ED-R13 (정상) 세션 없음:** `journey.session_id IS NULL` 이어도 200(기본값 18:00·휴식 유도). EDT-03 은 `[]`. 통합.

### 6.5 P. 미리보기 — 여행자로서, 나는 몇 번을 눌러 봐도 일정이 바뀌지 않고, 미리보기와 같은 결과가 적용되길 원한다. (EDT-01)

- **AC-ED-P1 (필수) 무변경:** 연산 4종 각각(혼합 포함)을 여러 번 미리보기해도 `journey`·`journey_item`·`journey_edit_log`·`event_log` 의 **행 수·내용·`updated_at`** 과 `reason_status` 가 호출 전과 같다. 통합.
- **AC-ED-P2 (필수) LLM 0회·이벤트 0건:** 미리보기 중 `ReasonGeneration` 호출 0, `JourneyEditedEvent` 발행 0, `JourneyEditService.commit` 호출 0. 단위·통합.
- **AC-ED-P3 (필수) 미리보기 = 적용:** 같은 Journey·같은 요청의 미리보기 결과와 적용 결과가 6.0 의 비교 규칙으로 같다(연산 4종 각각, 완료 항목이 있는 경우 포함). 통합.
- **AC-ED-P4 (필수) 결정론:** 같은 입력으로 미리보기를 두 번 → 응답 `equals`(순서 무관 필드 없음). 단위·통합.
- **AC-ED-P5 (필수) 읽기 전용 경계:** `JourneyEditService` 의 `loadEditable`·`loadReadable` 는 읽기 전용 트랜잭션이고 `commit`·`complete`·`uncomplete` 만 쓰기다(리플렉션). 미리보기 경로에서 `isCurrentTransactionReadOnly()` 가 true 인 구간만 DB 를 읽는다. 단위·통합.
- **AC-ED-P6 (필수) 외부 호출은 트랜잭션 밖:** `PlaceResolver`·`TravelTimeService`·`CandidateSearch` 호출 시 `isActualTransactionActive() == false`. 통합(스텁 기록).
- **AC-ED-P7 (정상) 응답 형태:** 키 집합 `items(18필드), before(6), after(6), deltaReturnMin, overAvailableTime, alternatives`. 유지 항목은 `itemId`·`recommendReason` 보존, 새 항목은 `itemId=null`·`recommendReason=null`·`completed=false`. 모든 시각 `+09:00`. WebMvc·통합.

### 6.6 A. 적용 — 여행자로서, 나는 확정한 편집이 한 번에 저장되고 기록이 남길 원한다. (EDT-02)

- **AC-ED-A1 (정상, 필수) 응답 = DB:** 응답이 `JourneyResponseDto` 17키이고 `items` 의 `seqNo` 가 1..n 연속, 값이 DB 행과 같다. REORDER 교환·REMOVE 중간 삭제 후에도 `uq_journey_item_seq` 위반이 없다. 이어 `GET /journeys/{id}` 가 같은 내용. 통합.
- **AC-ED-A2 (정상, 필수) journey_edit_log 1행:** 적용마다 정확히 1행. ADD 만 → `local_add`, REMOVE/REPLACE/REORDER 포함(혼합 포함) → `manual_edit`. `reason_text`·`reason_codes` NULL. `before_snapshot`·`after_snapshot` 이 JSON 객체이고 2.11 의 키를 가지며 항목에 `lat`·`lng` 가 있고 `fromSeqNo = firstChanged+1`, 변경 없는 앞 항목은 없다. 통합.
- **AC-ED-A3 (정상, 필수) event_log:** REMOVE 연산마다 `journey_item_removed` 정확히 1행(`user_id`=토큰 sub, `journey_id`, `session_id`, payload 키가 정확히 `journeyId,itemId,placeName`). REPLACE·ADD·REORDER 는 0행. REMOVE 2건 → 2행. 미리보기는 0행. 통합.
- **AC-ED-A4 (필수) 한 트랜잭션:** 로그 저장(`journey_edit_log` 또는 `event_log`)에서 예외를 주입하면 `journey_item` 변경·`reason_status` 전이가 모두 롤백되고 이벤트가 발행되지 않는다. 통합.
- **AC-ED-A5 (정상) orphanRemoval·사진:** 제거·교체된 항목의 행이 삭제되고, 그 항목에 매칭된 사진의 `journey_item_id` 는 NULL 이 된다. 통합.
- **AC-ED-A6 (에러, 필수) 동시 변경 감지:** 읽기 후 다른 편집(또는 완료 토글)이 먼저 커밋된 상태에서 `commit` → 409 `INVALID_STATUS_TRANSITION`, 메시지 `다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.`, DB 변경·edit_log 0. 변경이 없던 경우의 지문은 통과한다(지문 형식 일치). 단위(서비스 mock)·통합.
- **AC-ED-A7 (에러, 필수) 상태:** COMPLETED → 409 `종료된 여행은 수정할 수 없습니다.`(미리보기도 409, DB 불변). PLANNING·IN_PROGRESS → 200. 통합.
- **AC-ED-A8 (엣지) 헤더 불변 필드:** `title`·`status`·`memo`·`departure_time`·`origin_*`·`region`·`transport` 가 적용 전후 같다. 통합.
- **AC-ED-A9 (엣지) 소유자 NULL:** `journey.user_id IS NULL` → 403. 통합.
- **AC-ED-A10 (필수) 쿼리 수:** 항목 2개 Journey 와 8개 Journey 에서 같은 형태의 REORDER 를 적용할 때 SELECT 의 prepared statement 수가 같다(UPDATE 는 변경 행에 비례). 통합(`QueryCounter`).
- **AC-ED-A11 (필수) 잠금 직렬화:** 같은 Journey 에 두 적용 요청이 동시에 오면 **하나만** 성공하고 다른 하나는 409 이며 `journey_edit_log` 는 1행이다. 통합.
- **AC-ED-A12 (엣지) 변경 없음의 로그:** 변경 없는 적용도 200 이고 edit_log 1행(`items=[]`). 통합.

### 6.7 S. Step E 후속 — 여행자로서, 나는 바꾼 장소의 추천 이유만 새로 생기고 나머지는 그대로이길 원한다. 그리고 이유가 엉뚱한 장소에 붙지 않길 원한다.

- **AC-ED-S1 (정상, 필수) 변경 항목만 재생성:** 5개 일정(모두 이유 있음, DONE)에서 2번 REPLACE + ADD 1건 → 응답 `reasonStatus=PENDING`, 새 두 항목의 이유 null, **나머지 3개의 `recommendReason` 은 이전 값 그대로**. 게이트를 열면 `generate` 가 **정확히 1회**(전체 슬롯 `TimelineDto`, `candidates` 빈 목록), 저장은 새 두 항목뿐이고 DONE. 통합.
- **AC-ED-S2 (정상, 필수) 대상 없음:** REMOVE·REORDER 만이고 편집 전 DONE → `reasonStatus` DONE 유지, `generate` 0회, `JourneyEditedEvent` 0건. 단위·통합.
- **AC-ED-S3 (엣지) 미완료 상태에서의 보충:** 편집 전 `reason_status` 가 PENDING 또는 FAILED 이면 이유가 NULL 인 유지 항목도 대상에 포함된다(이유가 있는 항목은 제외). 단위·통합.
- **AC-ED-S4 (필수) seqNo 경합 ① 생성 직후 Step E:** JRN-01 의 Step E 가 게이트에서 대기 중일 때 REMOVE 1번을 적용(seqNo 재부여) → 이후 게이트를 열어 생성 때의 실행이 끝나도 **어떤 항목의 `recommend_reason` 도 그 결과로 바뀌지 않는다**(`hasEditLog` 가드, WARN). 최종적으로 편집 때의 실행이 이유 NULL 항목을 itemId 로 채워 DONE 이 된다. 이유 문구에 항목의 장소명이 들어가는 스텁으로 "엉뚱한 항목" 단언. 통합.
- **AC-ED-S5 (필수) seqNo 경합 ② 편집 후 결과의 itemId 키:** 편집 직후 Step E 가 대기 중일 때 같은 Journey 의 다른 항목을 REMOVE 하여 seqNo 가 바뀐 뒤 결과가 도착하면, 대상 id 가 남아 있는 항목에만 저장되고 삭제된 항목·REPLACE 로 새 행이 된 항목에는 저장되지 않는다. 단위(`applyEditedReasons`)·통합.
- **AC-ED-S6 (필수) 최신 편집 우선:** 편집 A 의 Step E 가 대기 중일 때 편집 B 를 적용 → A 의 결과는 폐기(저장·FAILED 기록 없음, INFO), B 의 결과가 B 의 대상(A 의 대상 중 이유 NULL 항목 포함)을 채워 DONE. 레지스트리는 완료 후 비어 있다. 단위(러너)·통합.
- **AC-ED-S7 (필수) 실패해도 200:** 포트 예외(`LLM_CALL_FAILED`·`RuntimeException`)·호출자 타임아웃(별도 컨텍스트)·실행기 포화/거절 각각에서 EDT-02 는 200 이고 본문은 정상 일정(PENDING), 이어 `reason_status=FAILED`, `event_log` 에 `reason_generation_failed` 정확히 1행(`cause` 가 각각 `LLM_CALL_FAILED`/`PORT_ERROR`/`TIMEOUT`/`EXECUTOR_REJECTED`), **유지 항목의 이유는 그대로**. 통합.
- **AC-ED-S8 (필수) 커밋 경계:** 적용 트랜잭션이 롤백되면(A4) 러너 호출 0. 커밋 직후 `runEdited` 가 **정확히 1회** 호출되고 인자의 `snapshot` 이 응답과 같다, 호출 시점에 다른 커넥션으로 새 `journey_item` 행이 보인다(커밋 후). `@MockitoBean ReasonGenerationRunner`. 통합.
- **AC-ED-S9 (필수) 호출 환경:** 편집 후 `generate` 호출은 트랜잭션 밖·가상 스레드, `timeline` 슬롯이 응답 `items` 와 같고 `candidates` 가 빈 목록, 입력에 `userId`·`sessionId`·출발지가 없다. 통합.
- **AC-ED-S10 (단위) `failEditedReasons`:** `PENDING` 일 때만 FAILED 로 바꾸고 event_log 1행. 이미 DONE 이면 상태 불변(행은 남김). Journey 가 없으면 예외 없이 반환(행 없음). `REQUIRES_NEW`(리플렉션). 단위.
- **AC-ED-S11 (단위) 편집 이력 가드:** `updateReasons` 는 `hasEditLog=true` 이면 아무 항목도 바꾸지 않고 DONE 으로 바꾸지도 않는다, `failReasons` 는 상태를 바꾸지 않고 event_log 1행만 남긴다. `hasEditLog=false` 이면 **기존 동작 그대로**(기존 AC-JR-A13·A18 변경 없이 통과). 단위.
- **AC-ED-S12 (필수) 이중 실패 비전파:** `failEditedReasons` 도 예외 → 리스너·러너 모두 던지지 않고 WARN 만. 리스너 제출 거절(`TaskRejectedException`) → `failEditedReasons(EXECUTOR_REJECTED)` 정확히 1회, 예외 전파 없음. 단위.
- **AC-ED-S13 (단위) 결과 정규화:** 편집 후에도 공백·빈 문자열 제외, 500자 유지·501자 절단, 같은 seqNo 중복은 첫 값, 대상이 아닌 seqNo 제외, 남는 것이 없으면 `EMPTY_RESULT`. 단위.
- **AC-ED-S14 (필수) 사용자 컨텍스트 없음:** `applyEditedReasons`·`failEditedReasons` 는 `CurrentUserProvider` 를 호출하지 않는다. 단위.
- **AC-ED-S15 (엣지) 반복 편집:** 같은 Journey 에 REPLACE 두 번 연속(게이트 열림) → 각 편집마다 새 itemId, 최종 DONE, 새 항목마다 이유 존재, 실패 행 0. 통합.

### 6.8 K. 대체 후보 — 여행자로서, 나는 '바꾸기'를 눌렀을 때 같은 종류의 다른 장소를 보고 싶다. (EDT-03)

- **AC-ED-K1 (정상, 필수) 선정:** 스텁 `CandidateSearch` 가 같은 category 5곳(일정에 있는 1곳 포함)과 다른 category 2곳을 돌려줄 때 → 일정에 없는 같은 category 4곳이 `score↓, placeType, placeRefId` 순으로 나온다(5번째 이후 절단). 응답 원소 키가 정확히 8개. 통합.
- **AC-ED-K2 (엣지, 필수) 0~3곳:** 후보가 3·2·1·0곳이면 있는 만큼, 0곳이면 `data == []` 200. Fake 데이터에서 FOOD 항목 → `[]`. 통합.
- **AC-ED-K3 (엣지) 제외:** 대상 항목 자신·이미 일정에 있는 장소·다른 category 는 나오지 않는다. 단위.
- **AC-ED-K4 (필수) 결정적:** 두 번 호출한 결과가 같고, 스텁의 반환 순서를 섞어도 같다. 단위.
- **AC-ED-K5 (에러, 필수) 대상·권한:** 없는 itemId·**다른 Journey 의 itemId** → 404 `JOURNEY_ITEM_NOT_FOUND`, 남의 Journey 403, 없는 Journey 404, 토큰 없음 401. 통합·WebMvc.
- **AC-ED-K6 (엣지) 세션 없음:** `session_id IS NULL` → `[]` 200, `CandidateSearch` 호출 0. 통합.
- **AC-ED-K7 (엣지) 읽기 전용:** DB 변화 0, `ReasonGeneration` 호출 0, COMPLETED Journey 에서도 200. `CandidateSearch` 는 트랜잭션 밖. 통합.

### 6.9 M. 완료·해제 — 여행자로서, 나는 다녀온 장소를 체크하고 실수하면 되돌리고 싶다. (EDT-04·07)

- **AC-ED-M1 (정상, 필수):** 본인 IN_PROGRESS Journey 의 미완료 항목에 `PATCH …/complete` → 200, `data` 가 `JourneyItemResponseDto` 18키이고 `completed=true`, DB `is_completed=true`, 다른 항목·헤더 불변. `…/uncomplete` → `completed=false`. 통합.
- **AC-ED-M2 (엣지, 필수) 멱등:** 이미 완료인 항목에 complete 를 다시 → 200(같은 응답), 이미 미완료인 항목에 uncomplete → 200. 통합.
- **AC-ED-M3 (에러, 필수) 항목 소속:** 다른 Journey 의 itemId·없는 id → 404 `JOURNEY_ITEM_NOT_FOUND`(DB 불변). 통합·WebMvc.
- **AC-ED-M4 (에러, 필수) 권한·우선순위:** 토큰 없음 401, 남의 Journey 403(항목이 없는 id 여도 403), 없는 Journey 404, 순서는 2.2(404 → 403 → 409 → 항목 404). 통합.
- **AC-ED-M5 (에러) 상태:** COMPLETED → 409(DB 불변), PLANNING·IN_PROGRESS → 200. 통합.
- **AC-ED-M6 (정상) 본문 무시:** 본문 없음·임의 본문 모두 200. WebMvc.
- **AC-ED-M7 (정상) 편집과의 연동:** complete 직후 그 항목 REMOVE → 400(C1), uncomplete 후 → 허용(C7). 통합.
- **AC-ED-M8 (단위) 도메인 메서드:** `markCompleted`·`unmarkCompleted` 의 멱등성은 기존 AC-JR-E4 가 덮는다. 서비스는 `findItem` → 변경 → DTO 순서로 호출하고 `save` 를 호출하지 않는다(변경 감지). 단위.

### 6.10 L. 진행 화면 — 여행자로서, 나는 지금 어디에 있어야 하고 다음이 어디인지 한 화면에서 보고 싶다. (JRN-06)

- **AC-ED-L1 (정상, 필수) 판정표:** 2.9 표의 모든 행을 `LiveItemSelector`(단위, 명시적 `now`)와 서비스(`Clock.fixed`)로 확인한다: 첫 도착 전, 체류 중, `now == arrival`(current), `now == departure`(current null·next 다음), 이동 중, 마지막 체류, 마지막 출발 이후, 전부 완료, 현재 항목이 이미 완료 처리됨, 시간이 지난 미완료 항목(current·next 아님), 체류 0분 항목. 단위.
- **AC-ED-L2 (정상, 필수) 날씨 없음·실패:** `WeatherClient` 가 `Optional.empty()` → 200 `weather=null`, 예외(`RuntimeException`) → 200 `weather=null`(WARN, 로그에 예외 메시지 없음), 값 있음 → `{condition, temperatureCelsius}`. 날씨 때문에 `journey`·`currentItem`·`nextItem` 이 달라지지 않는다. 단위·통합.
- **AC-ED-L3 (정상) 날씨 좌표:** 호출 좌표 = current ?? next ?? 출발지. 셋 다 없으면 호출 0·`weather=null`. 단위.
- **AC-ED-L4 (정상, 필수) 키 집합:** `data` 키가 정확히 `journey, currentItem, nextItem, weather`, 값이 없어도 키 존재(`null`). `journey` 는 JRN-02 응답과 같은 17키이고 `items[*].completed` 가 체크리스트 상태. WebMvc·통합.
- **AC-ED-L5 (정상) 상태:** PLANNING·IN_PROGRESS·COMPLETED 모두 200. 통합.
- **AC-ED-L6 (에러, 필수) 권한:** 401·403(남의 Journey)·404. 통합·WebMvc.
- **AC-ED-L7 (정상) 시계 주입:** 서비스가 주입된 `Clock` 만 사용한다(`Clock.fixed` 로 판정이 바뀐다). 통합은 상대 시각 픽스처(체류 중인 항목, 이미 지난 항목, 앞으로의 항목)로 current/next 를 확인한다. 단위·통합.
- **AC-ED-L8 (엣지) 읽기 전용:** DB 변화 0, LLM 0, 날씨 호출은 트랜잭션 밖. 통합.

### 6.11 W. 보안 · 웹 — 운영자로서, 나는 남의 여행을 읽거나 바꿀 수 없길 원한다. (6개 엔드포인트 모두)

- **AC-ED-W1 (필수) 401:** 토큰 없음·만료·위조 → 6개 모두 401 `UNAUTHORIZED`, `WWW-Authenticate: Bearer`. WebMvc: 서비스 호출 0. 통합: DB 불변.
- **AC-ED-W2 (필수) 403:** 사용자 A 의 Journey 를 B 토큰으로 → 6개 모두 403 `FORBIDDEN`, `data=null`, 본문에 A 의 `userId`·`title`·`memo`·장소명이 없다, 쓰기 API 는 DB 불변. 통합.
- **AC-ED-W3 (필수) 404:** 없는 Journey UUID → 6개 모두 404 `JOURNEY_NOT_FOUND`. 항목 대상 4개는 없는/타 Journey itemId → 404 `JOURNEY_ITEM_NOT_FOUND`. 통합.
- **AC-ED-W4 (에러) 경로 형식:** `/journeys/abc/...`·`/items/abc/...` → 400 `INVALID_REQUEST`(404·500 아님), 서비스 호출 0. WebMvc.
- **AC-ED-W5 (에러) 사칭 방지:** B 토큰 + `X-User-Id: <A>` 로 A 의 Journey → 403, 토큰 없이 헤더만 → 401. 통합.
- **AC-ED-W6 (정상) 승격 연속성:** 게스트로 만든 Journey 를 AUTH-01 승격 후 새 토큰으로 6개 호출 → 200. 통합.
- **AC-ED-W7 (WebMvc 변환):** 컨트롤러가 `previewEdit(UUID, request)`·`applyEdit(UUID, request)`·`findReplacementCandidates(UUID, Long)`·`complete(UUID, Long)`·`uncomplete(UUID, Long)`·`live(UUID)` 를 올바른 인자로 1회 호출하고 200 + `ApiResultDto.ok`. 서비스가 `BusinessException`(404/403/409/400/502)이면 해당 상태, `IllegalStateException` 이면 500 `INTERNAL_ERROR`(기본 메시지). WebMvc.
- **AC-ED-W8 (필수) 응답 비노출:** 성공·실패 응답 본문에 토큰·다른 사용자의 `userId`·스택트레이스·출발지 좌표(메모 포함 응답 제외)가 없다. 통합.

### 6.12 T. 응답 시각

- **AC-ED-T1 (필수) 모든 시각 `+09:00`:** 미리보기 `items[*].arrivalTime/departureTime`·`before/after.departureTime/returnArrivalTime`, apply 응답, complete 응답, live 의 `journey`·`currentItem`·`nextItem` 의 모든 시각 문자열이 `+09:00` 으로 끝난다. 통합.
- **AC-ED-T2 (필수) DB UTC 에서 읽은 값:** `JourneyDbFixtures` 로 UTC 표기 시각을 삽입한 Journey 에 미리보기·적용 → 응답이 `+09:00`, 같은 순간(`toInstant` 동일). 앵커·쓰기 값이 UTC 로 저장돼도 `GET` 이 `+09:00`. 통합.
- **AC-ED-T3 (정상) 분 단위 산술:** 새 시각이 `앵커 + 이동 + 휴식 + 체류` 분 단위 합과 같다(초 이하 0). 단위.

### 6.13 E. 엔진 `FixedOrderScheduler` — 개발자로서, 나는 순서 보존 시각 배정이 `plan` 과 독립적으로 정확하길 원한다. (단위, `pipeline/engine`)

- **AC-ED-E1 (정상, 필수) 순서 보존:** 입력 순서와 카테고리·거리와 무관하게 `slots` 의 순서·`seqNo`(1..n)가 입력과 같다(같은 입력에 `plan` 은 다른 순서를 만드는 케이스로 대조).
- **AC-ED-E2 (정상) 시각:** `arrival(1) = anchorTime + 앵커→첫 방문 이동`, `departure = arrival + stay`, `arrival(n+1) = departure(n) + 이동 + restMin`, `returnArrival = departure(last) + 귀가 이동`. estimated 는 행렬 값 그대로.
- **AC-ED-E3 (필수) 휴식:** `restMin>0` 이면 인접 방문 쌍 사이에만. `anchorIsVisit=true` 면 `arrival(1) − anchorTime − 앵커→첫 이동 == restMin`, `false` 면 0. `restMin` 음수·0 → 휴식 없음.
- **AC-ED-E4 (정상) 체류:** `Visit.stayMin` 이 유효하면 그 값(0 포함), null·음수면 `StayTimePolicy.stayMinOf`.
- **AC-ED-E5 (필수) 마감 판정:** `returnArrival == endTime` → `overDeadline=false`, 1분 늦음 → true. 초과해도 슬롯을 제거·교체·축소하지 않는다(체류 불변).
- **AC-ED-E6 (엣지) 빈 방문:** `visits=[]` → `slots=[]`, `originTravelMin=null`, `returnTravelMin = 앵커→returnPoint`, `returnArrival = anchorTime + 그 이동`(휴식 없음).
- **AC-ED-E7 (에러) 행렬 누락:** 필요한 구간이 없으면 `IllegalStateException`, 메시지에 좌표 없음.
- **AC-ED-E8 (필수) 결정론·오프셋:** 같은 입력 → `equals`, 모든 출력 시각이 `anchorTime` 의 오프셋을 유지.
- **AC-ED-E9 (회귀, 필수) 기존 엔진 불변:** `JourneyEngine` public 생성자 2개·public 메서드 `plan` 하나, 기존 `pipeline/engine` 테스트가 **수정 없이** 통과(특히 `EngineDependencyRulesTest` 16개·AC-G3 금지 문자열, `JourneyEngineCompatibilityTest`).

### 6.14 Y. 엔티티 메서드 — 개발자로서, 나는 이 슬라이스가 쓰는 도메인 메서드가 테스트로 고정되길 원한다. (Spring 없음, `JourneyMutationMethodsTest` 확장)

- **AC-ED-Y1:** `Journey.removeItem(itemId)` — 항목이 목록에서 사라지고 다른 항목 불변, 없는 id → `BusinessException(JOURNEY_ITEM_NOT_FOUND)`. `findItem` — 있으면 Optional, 없으면 empty.
- **AC-ED-Y2:** `Journey.restartReasonGeneration()` — DONE·FAILED·PENDING 모두 PENDING, 다른 필드 불변.
- **AC-ED-Y3:** `JourneyItem.moveTo(seqNo)` — 값 변경, 다른 필드 불변.
- **AC-ED-Y4 (회귀):** `Journey`·`JourneyItem` 에 `public set*` 0개·public 필드 0개(기존 AC-JR-E7 유지), `@DynamicUpdate` 유지.
- **AC-ED-Y5:** `markCompleted`·`unmarkCompleted`(기존 AC-JR-E4)가 이 슬라이스의 EDT-04·07 경로에서 통합으로 다시 덮인다(M1·M2).

### 6.15 D. 의존 · 구조 — 리뷰어로서, 나는 새 계층이 기존 경계를 지키길 원한다. (`EditDependencyRulesTest`, 소스 텍스트 스캔 + 리플렉션, 작업 디렉터리 `server/`)

- **AC-ED-D1 (필수):** `journey/{service,entity,dto}` 소스에 `com.npjourney.pipeline` import 가 없다(새 `JourneyEditService`·`JourneyEditedEvent`·새 DTO 포함, 기존 AC-JR-D1·G6 유지).
- **AC-ED-D2 (필수):** `journey/dto` 의 새 파일은 모두 `record`(또는 enum 중첩)이고 `journey.entity`·`common.embeddable` 을 import 하지 않는다. 그런 import 를 하는 파일은 여전히 `JourneyResponseDto`·`JourneyItemResponseDto` 둘뿐(기존 AC-JR-D7·G5).
- **AC-ED-D3 (필수):** `journey/controller` 의 모든 파일에 `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data` import 가 없다. `JourneyEditController` 는 `com.npjourney.pipeline` import 가 없다. 기존 `JourneyManageController`·`JourneyController` 의 필드·import 불변(기존 AC-JR-D3·D4, AC-G4).
- **AC-ED-D4 (필수):** `journey/edit` 소스에 `.repository.`·`.entity.`(단 `session.entity.SessionCondition` 한 줄만 허용)·`jakarta.persistence`·`org.springframework.data`·`org.springframework.transaction` import 가 없다. `com.npjourney.pipeline` import 는 `port.{PlaceResolver,CandidateSearch,TravelTimeService,WeatherClient}`, `dto.*`, `engine.{JourneyEngine,StayTimePolicy}` 뿐. `journey/edit` 클래스·메서드에 `@Transactional` 이 없다.
- **AC-ED-D5 (필수):** `JourneyEditService` 클래스 `readOnly=true`, `commit`·`complete`·`uncomplete` 는 쓰기 `@Transactional`(REQUIRED), `loadEditable`·`loadReadable` 에는 쓰기 어노테이션 없음. `JourneyService.applyEditedReasons` 는 쓰기, `failEditedReasons` 는 `REQUIRES_NEW`. `JourneyService` 에 `updateReasons`·`failReasons`·`save` 오버로드가 없다.
- **AC-ED-D6 (필수):** `@TransactionalEventListener` 는 소스 전체에서 여전히 `JourneyCreatedEventListener.java` 한 파일뿐이고 `onJourneyEdited` 도 `phase=AFTER_COMMIT`, `fallbackExecution=false`. (기존 AC-JR-D8 변경 없이 통과)
- **AC-ED-D7 (필수):** `@Async` 는 소스 전체에서 여전히 `ReasonGenerationRunner.java` 한 파일뿐이고 `run` 과 `runEdited` 모두 값이 `stepEExecutor`(= `AsyncConfig.STEP_E_EXECUTOR`). 이름 없는 `@Async` 0개. (기존 AC-JR-D8 변경 없이 통과)
- **AC-ED-D8 (필수):** `journey/event` 소스는 여전히 정확히 2개이고 pipeline import 는 기존 허용 4종뿐(기존 AC-JR-D2 변경 없이 통과). `JourneyEditedEvent` 의 구성요소는 `UUID, String, String, long, JourneyResponseDto, Set<Long>` 뿐(엔티티·pipeline 타입 없음).
- **AC-ED-D9:** `pipeline/orchestration` 소스 7개·`pipeline/dto` 11개·`pipeline/port` 8개 변경 없음(기존 AC-G1·G3), `pipeline/engine` 소스 수 16 유지.
- **AC-ED-D10:** `@ActiveProfiles("fake")` 컨텍스트에 `JourneyEditController`·`JourneyEditOrchestrator`·`EditPlanner`·`JourneyEditService` 빈이 각 1개이고 `JourneyEngine`·`Clock` 빈은 1개(기존 AC-JR-D10 유지).

### 6.16 F. 계약 파일 — 프론트엔드(①)로서, 나는 계약 JSON 으로 MSW 를 만들고 싶다. (오케스트레이터가 작성, 7.8 #1)

- **AC-ED-F1:** `edit.preview.json`·`edit.apply.json`·`item.candidates.json`·`item.complete.json`·`item.uncomplete.json`·`journey.live.json` 이 JSON 으로 파싱되고 `request.method/path` 가 2.1 과 같다.
- **AC-ED-F2 (필수) 키 집합:** `preview.responses.200.data` 의 키가 `JourneyEditPreviewResponseDto` 6개(`items[*]` 18, `before/after` 6, `alternatives[*]` 8)이고, `apply` 200 의 `data` 와 `journey.get.json` 200 `data` 가 `assertSameShape` 를 통과한다. `complete/uncomplete` 200 `data` 의 키는 `JourneyItemResponseDto` 18개. `live` 200 `data` 는 4키이고 `journey` 는 17키, `weather` 는 `{condition, temperatureCelsius}` 또는 `null` 변형 포함.
- **AC-ED-F3 (필수) 실제 응답 = 계약:** 통합: 실제 응답 `data` 가 계약 예시와 `assertSameShape`. 오류 예시(400·401·403·404·409)의 `code`·`message` 가 2.7 표·`ErrorCode` 와 같고 `assertContractError` 통과.
- **AC-ED-F4:** 예시 정합성 — `preview` 200 예시는 휴식 관계식(`restMin` 이 `description` 에 명시)과 `deltaReturnMin = after.returnArrivalTime − before.returnArrivalTime` 이 맞고, `overAvailableTime=true` 변형은 `alternatives` 가 채워져 있고 `false` 변형은 `[]`. 새 항목 `itemId=null`. 시각 `+09:00`.

### 6.17 X. 회귀 — 개발자로서, 나는 기존 2399건이 수정 없이 통과하길 원한다.

- **AC-ED-X1 (필수):** 기존 테스트 전체(2399건)가 **수정 없이** 통과한다. 이 슬라이스가 바꾸는 기대값은 없다(7.2 "기존 테스트 영향" 표).
- **AC-ED-X2 (필수):** 기존 journey-read AC(A1~A20, G, L, S, M, T, W, C, E, D)와 orchestration AC(A~T)·engine AC 가 같은 단언으로 통과한다. 특히 JRN-01 의 `generate` 호출 정확히 1회·`reasonStatus=PENDING` 응답, `updateReasons`·`failReasons`(편집 이력 없음) 동작.
- **AC-ED-X3 (필수):** 기존 계약 JSON(`journey.create/get/list/status/memo`)의 키 집합 불변.
- **AC-ED-X4 (필수):** `./gradlew check`(전체 테스트 + JaCoCo LINE·BRANCH ≥ 80%)가 통과한다. `journey/edit`·`journey/service`·`journey/event`·`pipeline/engine` 은 측정 대상이다(`journey/dto/**` 는 제외되므로 AC-ED-D2·F2·T1 이 보호한다).

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- **프로젝트 내부(재사용):** `TimeslotAssigner.assign`(순서 보존 시각 배정이 이미 있음)·`ConstraintValidator.meetsReturnDeadline`·`LegLookup`, `StayTimePolicy`(public bean), `Journey.addItem/recordDeparture/markReasonStatus`, `JourneyItem.schedule/markCompleted/unmarkCompleted`, `JourneyEditLog.of`·`EditType`·`AddedVia`, `JourneyEditLogRepository`, `EventLog.of`·`EventLogRepository`, `ReasonGenerationEvents`(event_log 팩토리 선례), `JourneyService.get/updateReasons/failReasons`, `ReasonGenerationRunner` 의 `toTimeline`·`toReasonMap`·가상 스레드 타임아웃, `SessionConditionService.getOwnedSession`, `CurrentUserProvider`, `ResponseTimes`, `JourneyResponseDto.from`, `Clock` 빈, `FakeCandidateSearch`·`FakePlaceResolver`·`FakeTravelTimeService`·`FakeWeatherClient`, `JourneyPortStubs`·`JourneyIntegrationSupport`·`QueryCounter`·`Eventually`.
- **코드 확인(사실 대조):**
  - `JourneyEngine.plan` 은 `rank → selectRanked → fit → insertMeals` 라 입력 후보에서 카테고리당 1곳을 고르고 순서를 스스로 정한다 → REORDER·REPLACE 의 사용자 순서를 보장하지 못한다(요구사항 서술과 일치).
  - `TimeslotAssigner.assign(input, visits, stayMinutes, matrix)` 는 package-private 이며 순서를 바꾸지 않고 휴식을 방문 쌍 사이에만 넣는다. `JourneyEngine` 은 이 객체를 로컬 변수로만 만들고 필드로 갖지 않는다.
  - 엔진 테스트의 고정 제약: `EngineDependencyRulesTest.ENGINE_SOURCE_COUNT=16`(새 파일 금지), `JourneyEngineCompatibilityTest.acCp2_onlyPlanIsPublic`(`JourneyEngine` 의 public 메서드 1개), AC-G2·G3(import·금지 문자열), AC-G4(하위 디렉터리 금지) → 중첩 클래스는 이 모두를 건드리지 않는다.
  - `TravelTimeService.buildMatrix(origin, candidates, transport)` 는 origin→후보, 후보↔후보, 후보→origin 구간을 담는다. 앵커가 방문 항목일 때 앵커 항목을 후보에 넣으면 한 번의 호출로 `앵커→방문`·`방문→출발지(귀가)` 구간이 모두 생긴다.
  - `Journey` 에는 가용 종료 시각·휴식 분·체력·보행 수준이 저장되지 않는다(세션에만 있음, 세션은 `ON DELETE SET NULL`). → 7.3 A4·A5.
  - `JourneyCreatedEvent`·`JourneyCreatedEventListener`·`ReasonGenerationRunner`·`AsyncConfig`·`JourneyService` 의 생성자는 기존 단위 테스트가 직접 호출한다(`new JourneyService(6개)`, `new ReasonGenerationRunner(3개)`) → 생성자 변경 금지.
  - `Clock` 빈은 `JwtConfig`(UTC)에 하나뿐이고 AC-JR-D10 이 1개를 요구한다 → 새 `Clock` 빈 금지.
  - `uq_journey_item_seq` 는 DEFERRABLE INITIALLY DEFERRED 라 REORDER·삽입·삭제 중 일시 중복이 커밋 시점에 검사된다. Hibernate 의 flush 순서(insert → update → delete)와 충돌하지 않는다.
  - `place/**` 에는 `PlaceService` 가 없다(엔티티·Repository 뿐) → EDT-03 은 `CandidateSearch` 포트.
- **GitHub 검색·공식 문서 조회:** 수행하지 않았다(웹 접근 미사용, Spring/JPA/JDK 21 표준 기능만 사용). 따라서 다음은 **가정**이며 S4/S5 테스트가 확인한다: ① `@Lock(PESSIMISTIC_WRITE)` 가 엔티티 단건 조회에서 `select … for update`(PostgreSQL)로 번역되고 같은 영속성 컨텍스트에서 이후 `getItems()`/entity graph 조회가 정상 동작한다. ② `select count(l) > 0 from JourneyEditLog l where l.journey.journeyId = :id` 가 `boolean` 반환으로 매핑된다(안 되면 `long` 개수 비교). ③ 같은 `@Component` 안의 두 `@Async`·두 `@TransactionalEventListener` 메서드가 각각 독립적으로 프록시된다. ④ `AFTER_COMMIT` 에서 `REQUIRES_NEW` 가 새 트랜잭션을 연다(journey-read 와 같은 가정). ⑤ 커밋 후 `JourneyResponseDto.from` 이 아니라 flush 후 변환이므로 새 행의 `itemId` 가 채워져 있다(IDENTITY 는 persist 시점).
- 계획 문서(TODO-01)에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 오케스트레이터 지시 처리 (채택 · 수정)

| # | 지시 | 처리 | 이유 |
|---|---|---|---|
| P1 | "pipeline/engine 에 public 진입점을 추가만" | **채택(중첩 클래스로 구체화)** | 2.5. 별도 파일은 `ENGINE_SOURCE_COUNT` 16→17 로 기존 테스트 1건의 상수가 바뀐다("수정 없이 통과" 위반). `JourneyEngine` 에 public 메서드 추가는 `acCp2_onlyPlanIsPublic` 위반. 중첩 클래스는 둘 다 피한다. 단점: 한 파일이 커진다(70줄 → 약 160줄) |
| P2 | 미리보기 = 적용(같은 계산 함수) | **채택** | `EditPlanner.plan` 하나. 적용은 그 결과를 쓰기 단계에 값으로 넘긴다(2.6) |
| P3 | 완료 항목 고정, 시작점 = 마지막 완료 항목 | **채택(구체화)** | "완료 접두 구간"으로 일반화(7.3 A1). 앵커는 `max(완료 접두, firstChanged)` 앞 항목 — 변경 앞 구간의 저장 시각을 보존해 불필요한 시각 변동을 막는다 |
| P4 | previewEdit 은 readOnly 트랜잭션 | **수정(해석)** | CSD 11.1 의 "readOnly"를 "DB 는 읽기 전용 트랜잭션에서만 읽고 쓰기 메서드를 부르지 않는다"로 해석한다. 이동시간 호출(실제 지도 API)을 DB 트랜잭션 안에 두지 않기 위해 읽기 → 계산 → (적용 시) 쓰기의 3단계로 나눈다(ADR-0061, TODO-01 DoD "외부 호출은 트랜잭션 밖") |
| P5 | Step E 가드·PENDING 복귀·중복 실행 방지 | **채택(방식 확정)** | 2.8. 기존 `updateReasons`·`failReasons` 의 **본문에 편집 이력 가드 한 곳**을 넣는 것이 seqNo 경합을 막는 유일한 방법이다(호출부 `ReasonGenerationRunner.saveReasons` 와 그 테스트가 `updateReasons(journeyId, Map<Integer,String>)` 를 직접 검증하므로 호출부를 바꿀 수 없다). 이력이 없는 Journey 의 동작·시그니처·생성자는 불변이고 기존 단위 테스트는 mock 의 기본 반환(`false`)으로 그대로 통과한다 |
| P6 | 새 이벤트·러너를 만들면 D2·D6·D8 확인 | **확인 완료** | 2.8 표: 새 파일 0, 어노테이션은 기존 두 파일에만, 기존 AC 변경 없이 통과 → Conflicts 에 적을 기대값 변경 **없음** |
| P7 | 새 ErrorCode 는 통합 요청 | **채택** | 7.8 #3. 지금은 `INVALID_STATUS_TRANSITION` + 메시지, 교체 지점은 `JourneyEditService` 한 곳 |
| P8 | Journey 상태별 편집 허용 결정 | **결정** | 2.7: COMPLETED 만 거절(409). PLANNING·IN_PROGRESS 허용. 근거 7.3 A2 |
| P9 | 새 항목의 체류 = StayTimePolicy, 기존 = 저장된 durationMin | **채택** | `Visit.stayMin` 으로 전달(2.5) |
| P10 | EDT-03: 포트·DTO 변경 금지, PlaceService 만들지 않음 | **채택** | 2.10 |
| P11 | JRN-06 의 Clock | **수정** | "주입 가능한 Clock(Asia/Seoul)" 을 새 빈이 아니라 기존 `Clock` 빈 주입 + 단위 테스트에서 `Clock.fixed` 로 해석(AC-JR-D10 이 `Clock` 빈 1개를 요구, journey-read 6.0 이 `Clock` 덮어쓰기 금지) |

### 7.2 문서 간 충돌 해소 기록

1. **API 설계서 EDT-01 "Step B~D 를 다시 계산" ↔ 슬라이스 요구사항(순서 보존 시각 배정).** → 후자. Step B(후보 검색)·최근접 선택·식사 삽입은 편집에서 하지 않는다. TODO-01 5주차의 "엔진으로 영향 구간 재계산"은 `FixedOrderScheduler` 로 충족한다.
2. **API 설계서 EDT-03 "같은 category·같은 시간대" ↔ `CandidateSetDto`(영업시간 없음).** → 시간대 조건은 적용하지 않는다(7.3 A3). 포트·DTO 변경 금지.
3. **CSD 9.1·9.2 `JourneyEditService`(단일) / `PlaceService.findReplacementCandidates` ↔ AC-JR-D1(service 의 pipeline import 금지)·PlaceService 부재.** → DB 단계 `journey/service/JourneyEditService`, 포트·엔진을 부르는 `journey/edit/JourneyEditOrchestrator`·`EditPlanner` 로 분리. EDT-03 은 `CandidateSearch`. CSD 표기 갱신은 통합 요청.
4. **CSD 6.10 `JourneyItem.changePlace` + `addedVia=EDIT` ↔ itemId ⇔ 장소 인스턴스 불변식.** → REPLACE 는 새 행(`addedVia=EDIT`). `changePlace` 는 이번에 만들지 않는다(replan 에서 필요하면 그때).
5. **CSD 6.9 `Journey.removeItem(itemId): 삭제 후 seqNo 를 다시 매기고 뒤 구간을 재계산` ↔ 이 설계.** → 엔티티 메서드는 제거만, 재번호·재계산은 `commit` 이 `EditCommit` 값으로 수행한다(`JourneyItem.moveTo`, `schedule`).
6. **API 설계서 EDT-02 "Step E: 변경 항목 수만큼 LLM 호출" ↔ 포트 시그니처(전체 `TimelineDto` → `List<ReasonResultDto>`).** → 요구사항대로 전체 타임라인으로 **1회** 호출하고 대상 seqNo 만 저장한다. 호출 수는 1(대상 수 아님). 대상만 담은 부분 타임라인은 슬롯 간 맥락을 잃으므로 쓰지 않는다. ③ 에 공지(7.5 #3).
7. **CSD 8.3 `JourneyItemAddRequestDto.afterSeqNo: int` ↔ 누락 검출.** → `Integer`(`@NotNull`). JSON 키·의미는 같다.
8. **API 설계서 03 시트 "alternatives: overAvailableTime=true 일 때만 채움" ↔ api-design 스킬의 null 표기·journey 응답의 "목록은 null 금지".** → 초과가 아니면 `[]`.
9. **CSD 11.1 "previewEdit 은 readOnly 트랜잭션으로 Step B~D 만 실행"·"applyEdit 는 변경과 JourneyEditLog 기록을 한 트랜잭션" ↔ DoD "외부 호출은 트랜잭션 밖".** → 3단계로 분리하고 쓰기 단계가 변경과 로그·이벤트를 **한 트랜잭션**에서 처리(요구사항 충족). 이동시간 계산은 그 앞에서 한다.
10. **API 설계서 03 시트 "reasonStatus 가 PENDING 이면 각 item.recommendReason 이 null" ↔ "변경 없는 항목의 이유 보존".** → 생성 직후(PENDING)에는 모두 null 이고, **편집 후 PENDING 에서는 유지 항목의 이유가 값을 가진다.** 프론트는 `reasonStatus` 가 아니라 항목별 `recommendReason` 으로 표시한다(7.5 #1).
11. **API 설계서 EDT-04 비고 "완료 해제 API 부재" ↔ EDT-07 존재(AT-10 해소).** → EDT-07 이 쌍. 설계서 EDT-04 비고는 낡은 문구(문서 갱신 대상).
12. **CSD 9.1 경로 `/api/journeys` ↔ `/api/v1/journeys`.** → `/api/v1`(공통 규약 확정).
13. **API 설계서 JRN-06 "JourneyController → JourneyService.get(+live 가공)" ↔ 컨트롤러 필드 규칙.** → `JourneyEditController` → `JourneyEditOrchestrator.live`(내부에서 `JourneyService.get` 사용).
14. **API 설계서 주요 에러코드(EDT-01~04 에 401·403·409·PLACE_NOT_FOUND 없음).** → 401·403·`PLACE_NOT_FOUND`·409(`INVALID_STATUS_TRANSITION`)·502 를 이 Handoff 가 확정, 문서 갱신 대상.

범위를 바꾸는 충돌(포트·`pipeline.dto` 변경 필요, 핫스팟 수정 필요)은 **발견하지 못했다. 정지 요청 없음.**

**기존 테스트 영향(Conflicts):** 2399건 중 이 설계로 **기대값을 바꿔야 하는 테스트는 없다.**

| 대상 | 영향 | 근거 |
|---|---|---|
| `EngineDependencyRulesTest`(16개·AC-G1~G5), `JourneyEngineCompatibilityTest`, 나머지 `pipeline/engine/*` | 영향 없음 | 중첩 클래스, 새 파일·새 public 메서드·금지 문자열 없음 |
| `JourneyReadDependencyRulesTest` D1~D10 | 영향 없음(전부 그대로 통과) | 2.8 표. 새 `journey/event` 파일 0 |
| `OrchestrationDependencyRulesTest`(G1~G7, T3) | 영향 없음 | `JourneyEditController` 에 pipeline·persistence import 없음, orchestration 소스 불변 |
| `JourneyServiceTest`·`JourneyReadServiceTest` | 영향 없음 | 생성자 불변, 새 가드 쿼리는 mock 기본값 `false` |
| `ReasonGenerationRunnerTest`·`JourneyCreatedEventListenerTest` | 영향 없음 | 생성자·기존 메서드 불변, 새 메서드만 추가 |
| `JourneyStepE*IntegrationTest` | 영향 없음 | 편집 이력이 없는 Journey 만 다룸 |
| `SchemaMappingTest` | 영향 없음(새 `@Query` 2개는 기동 시 검증됨) | |
| `JourneyManageControllerWebMvcTest`·`JourneyControllerWebMvcTest` | 영향 없음 | `@WebMvcTest(X.class)` 가 새 컨트롤러를 스캔하지 않는다 |
| (대안 채택 시) 별도 엔진 파일 | `EngineDependencyRulesTest.ENGINE_SOURCE_COUNT` 16 → 17 한 줄 | P1 의 대안 — 사용자 승인이 필요하면 7.4 #9 |

### 7.3 채택한 가정

| # | 가정 | 근거 · 영향 |
|---|---|---|
| A1 | 완료 접두 구간(마지막 완료 항목까지)은 완료 여부와 무관하게 동결한다 | "마지막 완료 항목의 위치와 출발 시각에서 시작"하면 그 앞은 시각이 이미 지났다. 미완료 항목 편집을 허용하면 완료 항목 시각과의 정합이 깨진다. 사용자 판단 7.4 #3 |
| A2 | 편집·완료 허용 상태: COMPLETED 만 거절(409) | "종료된 여행은 변경 불가"가 유일한 불변 규칙이다. PLANNING 에서도 체크가 가능해야 M-1 진입 시점 논의(화면정의서 미확정)와 충돌이 없다. 사용자 판단 7.4 #4·#5 |
| A3 | EDT-03 후보 수 상한 4, 정렬 `score↓, placeType, placeRefId`, 시간대 조건 없음 | API 설계서 "3~4개". 포트 반환 순서에 의존하지 않는 결정적 정렬. `PlaceCandidateDto` 에 영업시간 없음 |
| A4 | 가용 종료 시각 = 출발일 + 세션 `availableTimeEnd`, 없으면 18:00 | `Journey` 에 저장되지 않음(세션 `SET NULL` 가능). 기본값 18:00 은 `PlanInputAssembler.DEFAULT_END`(package-private)의 복제 — 통합 요청 7.8 #6 |
| A5 | 휴식 분은 저장 항목 첫 쌍에서 유도, 1개면 세션 `restLevel`(BASIC 15·OFTEN 30 복제), 없으면 0 | 편집 결과가 같은 Journey 의 기존 구간과 같은 간격을 갖게 한다. 상수 복제는 7.8 #6 |
| A6 | Step E 실행기·타임아웃은 생성 때와 공유: 풀 2·큐 50·타임아웃 30초 | 요구사항 지시. 인메모리·단일 인스턴스 가정(최신 편집 우선 레지스트리도 인메모리). 값은 가정으로 기록, `app.journey.*` 프로퍼티로 조정 |
| A7 | 변경 없는 적용도 edit_log 1행 | 요청 기록이 목적이고 판별 비용이 더 크다. 노이즈가 문제면 후속에서 생략 |
| A8 | `journey.updated_at` 은 헤더 컬럼이 실제로 바뀔 때만 갱신 | `@DynamicUpdate`+트리거. 편집한 Journey 가 JRN-03 맨 위로 오는 것은 보장하지 않는다(필요하면 후속) |
| A9 | REPLACE 는 카테고리·권역을 검증하지 않는다 | EDT-03 이 같은 카테고리를 제안할 뿐 강제하지 않는다. `PlaceCandidateDto` 에 권역이 없다. 필요하면 후속 |
| A10 | `JourneyWeatherDto.condition` 은 `WeatherForecastDto.WeatherCondition` 과 이름으로 대응 | ④ 가 DTO 를 교체하면 매핑 한 곳만 수정. 대응 불가 값은 `weather=null` |
| A11 | 연산 최대 20건, `orderedItemIds` 최대 50 | 입력 크기 방어(파일럿 일정은 수 곳). 상수 한 곳 |
| A12 | 초과(`overAvailableTime=true`)여도 apply 는 허용 | 미리보기가 경고를 보여 주고 사용자가 확정한 것으로 본다(B-3 "추가할까요?"). 사용자 판단 7.4 #1 |
| A13 | 체력 상한·식사 창은 수동 편집에 적용하지 않는다 | 요구사항("순서 결정·교체·식사 끼워 넣기는 하지 않는다"). 경고 필드는 DTO 에 없다 |
| A14 | REORDER·REMOVE 는 Step E 재생성 대상이 아니다 | 이유는 "왜 이 장소인가"라 장소가 같으면 유효하다. `distanceFromPreviousKm` 맥락이 바뀌는 것은 허용 오차. 사용자 판단 7.4 #2 |
| A15 | 후보 검색(`CandidateSearch`)·포트 호출 실패는 별도 오류 코드 없이 포트 계약을 따른다 | `ROUTE_CALL_FAILED`(502) 전파, 그 밖은 500 |

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ②·① | 마감 초과 편집을 apply 에서 거절할지(A12) | 허용(경고만). 거절을 원하면 `EditPlanner` 결과가 over 일 때 400 한 줄 + AC-ED-R8 수정 |
| 2 | ②·③ | REORDER 로 이동한 항목도 이유를 다시 만들지(A14) | 만들지 않음(ADD·REPLACE 만). 대상에 포함하려면 `EditPlan` 의 대상 계산 한 곳 |
| 3 | ②·① | 완료 접두 구간의 **미완료** 항목 편집을 막는 것(A1) | 막는다(400). 허용으로 바꾸면 규칙 3·AC-ED-C3 삭제 + 시각 정합 규칙 필요 |
| 4 | ②·① | PLANNING 에서 완료 처리 허용(A2) | 허용. IN_PROGRESS 만 허용하려면 `JourneyEditService.complete` 의 상태 조건 한 줄 |
| 5 | ②·① | IN_PROGRESS 에서 편집 허용(A2) | 허용(완료 구간 고정이 이 상황을 위한 규칙) |
| 6 | ① | REPLACE 로 `itemId` 가 바뀌는 것(새 행) | 응답이 새 `items` 를 주므로 화면은 응답으로 갱신한다. 미리보기의 새 항목 `itemId=null`. FE 가 itemId 로 상태를 들고 있다면 영향 |
| 7 | ② | 가용 종료 시각의 출처(A4) | 세션 → 18:00. Journey 에 저장하려면 Flyway(V30~) + 생성 흐름 변경(orchestration) 필요 → 6주차 재계획과 함께 결정 권장 |
| 8 | ②·① | alternatives 의 의미(ADD·REPLACE 카테고리, 최대 4) | 초안. 화면정의서 B-3 의 기대(예: 더 가까운 같은 종류)와 다르면 정렬 기준(이동시간 증가량)을 정해야 함 — 행렬 호출이 늘어난다 |
| 9 | ② | 엔진 진입점을 별도 파일로 둘지 | 중첩 클래스 채택. 별도 파일을 원하면 `ENGINE_SOURCE_COUNT` 16→17 승인 필요 |
| 10 | ② 통합 | 동시 변경용 ErrorCode 신설 여부 | 지금은 `INVALID_STATUS_TRANSITION`(409)+메시지. `EDIT_CONFLICT` 신설 권장 |
| 11 | ③ | 편집 후 Step E 가 전체 타임라인을 받는다(LLM 비용) | 가정. 부분 타임라인을 원하면 ③ 과 `ReasonGeneration` 계약 합의 필요 |
| 12 | ② 7주차 | PENDING 고착(재시작·큐 유실)과 인메모리 최신 편집 레지스트리 | journey-read 7.4 #1 과 같은 후속 정리(기동 시 PENDING 정리). 다중 인스턴스에서는 레지스트리가 무효 → 그때 DB 기반(예: edit_log 최댓값 비교)으로 교체 |

### 7.5 다음 슬라이스·담당 인계

1. **① 프론트(MSW·화면):** 계약 JSON 6개(7.8 #1). 미리보기 `items` 의 새 항목은 `itemId=null`·시각 포함, 유지 항목은 `recommendReason` 보존. 적용 응답이 새 `items`(REPLACE 한 자리는 **새 itemId**)이므로 로컬 상태를 응답으로 교체한다. 편집 후 `reasonStatus=PENDING` 이어도 **유지 항목의 이유는 표시**하고 `recommendReason==null` 인 항목만 "생성 중" 으로 둔다. 2~3초 간격 폴링으로 DONE/FAILED, FAILED 면 새 항목은 기본 문구. 409 → 일정을 다시 불러온다. 완료한 항목·그보다 앞선 항목은 편집 UI 를 막는다(서버도 400). 휴식 분은 `arrival(n+1) − departure(n) − travelTimeToNextMin(n)` 으로 계산(engine 규칙 6장). `alternatives` 는 초과일 때만 채워진다.
2. **④ 장소·날씨:** `PlaceResolver.resolve` 는 ADD·REPLACE 마다 최대 20회 호출된다(읽기 전용, 존재하지 않으면 `PLACE_NOT_FOUND`). 권역 정보가 `PlaceCandidateDto` 에 없어 서버가 권역 일치를 검증하지 않는다. `WeatherClient.forecast` 는 JRN-06 에서 호출되며 실패해도 서버는 `weather=null` 로 응답한다(예외 허용되나 로그만). `WeatherForecastDto` 확정 시 `JourneyWeatherDto` 매핑 한 곳을 갱신.
3. **③ Step E 구현체:** 편집 후에도 같은 `ReasonGeneration.generate(timeline, List.of())` 를 **전체 슬롯**으로 1회 호출한다(생성 때와 같은 환경: 트랜잭션·SecurityContext 없음, 가상 스레드). 결과 중 재생성 대상 seqNo 만 저장하므로 성공한 슬롯만 반환해도 된다. 타임아웃 30초는 공유.
4. **replan(6주차):** `EditPlanner`·`FixedOrderScheduler` 는 순서 보존 계산이다 — 재계획은 `lockedItems` 로 `plan` 을 쓰되 완료 접두 구간·앵커 개념을 재사용할 수 있다. `Journey.restartReasonGeneration`·`JourneyEditedEvent`·`applyEditedReasons`·`failEditedReasons`·편집 이력 가드·최신 편집 우선은 EDT-06 이 그대로 재사용한다(`edit_type=REPLAN`, `reason_codes`). `hasEditLog` 는 어떤 유형의 이력이든 true 이다.
5. **통합 담당:** 7.8.

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호 0060~0063)

#### ADR-0060

```markdown
# ADR-0060: 편집 재계산은 순서를 보존하는 시각 배정(FixedOrderScheduler)으로 하고 JourneyEngine.plan 을 재사용하지 않는다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

M-2·B-3 편집(빼기·바꾸기·순서변경·추가)은 사용자가 정한 순서를 그대로 보여 주고 이동·체류·휴식으로 시각만 다시 계산해야 한다. `JourneyEngine.plan` 은 카테고리 틀과 그리디 최근접으로 순서를 스스로 정하고 카테고리당 1곳만 고르며 식사 끼워 넣기·교체·제거를 하므로 사용자의 순서를 보장하지 못한다. `lockedItems` 처리는 6주차 범위다. 기존 엔진 테스트는 `JourneyEngine` 의 public 메서드 1개와 소스 파일 16개를 고정한다.

## 결정 (Decision)

`JourneyEngine` 안에 중첩 public 클래스 `FixedOrderScheduler` 를 추가한다. 입력 순서·체류시간·휴식 간격으로 도착·출발을 배정하는 기존 `TimeslotAssigner` 를 그대로 재사용하고, 귀가 마감은 판정만 한다(`overDeadline`). 완료·변경 앞 구간은 저장된 시각을 앵커로 보존한다. `plan()`·생성자·포트·DTO 는 바꾸지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: `plan()` 을 편집 후 후보 목록으로 다시 호출
- **장점**: 새 코드가 없다.
- **단점**: 순서·구성이 바뀌고(식사 삽입·교체·제거) 사용자의 REORDER·REPLACE 를 무시한다.
- **채택하지 않은 이유**: 요구사항(사용자 순서 보장)과 충돌한다.

### 대안 2: 별도 파일 `FixedOrderScheduler.java` 를 engine 에 추가
- **장점**: 파일 단위 분리가 깔끔하다.
- **단점**: `EngineDependencyRulesTest.ENGINE_SOURCE_COUNT`(16)를 17 로 바꿔야 해 "기존 테스트 수정 없음" 을 깬다.
- **채택하지 않은 이유**: 중첩 클래스가 같은 효과를 테스트 변경 없이 낸다. 승인 시 전환은 파일 이동 한 번이다.

### 대안 3: `journey/edit` 에서 시각을 직접 계산
- **장점**: 엔진을 건드리지 않는다.
- **단점**: 휴식·체류·귀가 규칙이 두 곳에 복제되어 엔진 규칙(ADR-0041)과 어긋날 수 있다.
- **채택하지 않은 이유**: DRY 위반, 규칙 변경 시 불일치.

### 대안 4: `plan()` 에 순서 고정 모드 플래그 추가
- **장점**: 진입점이 하나다.
- **단점**: 시그니처·호환 테스트(AC-CP2) 변경, 규칙 분기가 `plan` 안에 섞인다.
- **채택하지 않은 이유**: 호환 경계 위반.

## 결과 (Consequences)

### 긍정적 효과
- 사용자가 정한 순서와 완료 구간이 그대로 보존되고 휴식 관계식이 유지된다.
- 엔진 테스트·포트·DTO 변경이 없다. 미리보기와 적용이 같은 순수 계산을 쓴다.

### 부정적 효과
- 수동 편집은 체력 상한·식사 창을 적용하지 않는다(경고 필드 없음).
- `JourneyEngine.java` 가 커진다(중첩 클래스).

### 리스크
- 마감 초과를 허용하므로 화면이 `overAvailableTime` 을 반드시 노출해야 한다.
- 6주차 `lockedItems` 와 개념이 겹친다 → 그때 재계획이 이 앵커·접두 구간 개념을 재사용한다.
```

#### ADR-0061

```markdown
# ADR-0061: 편집 적용은 읽기 트랜잭션 → 트랜잭션 밖 계산 → 짧은 쓰기 트랜잭션(행 잠금 + 지문 검증)으로 나눈다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

편집 계산은 장소 조회(`PlaceResolver`)와 이동시간(`TravelTimeService`, 실제 구현은 지도 API)을 부른다. 팀 규약은 외부 호출을 트랜잭션 밖에서 하라고 한다(ADR-0050, TODO-01 DoD). 동시에 변경 + `journey_edit_log` + `event_log` 는 한 트랜잭션이어야 한다(CSD 11.1). 계산 중에 다른 편집·완료 체크가 끼어들 수 있다.

## 결정 (Decision)

(1) 소유권·상태 확인과 항목 로드는 읽기 전용 트랜잭션, (2) 장소·이동시간 호출과 순수 계산은 트랜잭션 밖, (3) 적용은 `journey` 행을 `PESSIMISTIC_WRITE` 로 잠그고 로드 시점의 지문이 같은지 확인한 뒤 변경·로그·이벤트를 한 트랜잭션에서 처리한다. 지문이 다르면 409(`INVALID_STATUS_TRANSITION` + 메시지). 미리보기는 (1)(2)만 수행한다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 전체를 하나의 트랜잭션에서 처리
- **장점**: 단순하고 경합이 없다.
- **단점**: 외부 지도 호출 동안 DB 커넥션·행 잠금을 쥔다.
- **채택하지 않은 이유**: 외부 호출 트랜잭션 분리 규약 위반.

### 대안 2: 낙관적 락(@Version)
- **장점**: 잠금 없이 충돌 감지.
- **단점**: 컬럼 추가(Flyway)와 재시도 설계가 필요하고 `@DynamicUpdate` 방침(journey-read A7)과 어긋난다.
- **채택하지 않은 이유**: 파일럿 규모에서 과하다.

### 대안 3: 잠금·지문 없이 마지막 쓰기 우선
- **장점**: 가장 단순하다.
- **단점**: 동시에 두 편집이 오면 한쪽이 다른 쪽을 모르고 시각·순서를 덮어쓴다.
- **채택하지 않은 이유**: 완료 구간 고정·seqNo 정합이 깨질 수 있다.

## 결과 (Consequences)

### 긍정적 효과
- 외부 호출 중 DB 자원을 쥐지 않고 동시 편집이 직렬화된다.
- 미리보기는 쓰기 경로를 전혀 타지 않는다.

### 부정적 효과
- 읽기와 쓰기 사이에 변경이 있으면 사용자가 다시 시도해야 한다(409).
- 서비스가 둘(`JourneyEditOrchestrator`, `JourneyEditService`)로 나뉜다.

### 리스크
- Step E 의 쓰기(이유·상태)는 지문에 포함하지 않아 불필요한 충돌을 만들지 않지만, 그 사이 항목이 삭제되면 해당 쓰기는 0행 갱신으로 실패해 FAILED 처리된다(허용).
```

#### ADR-0062

```markdown
# ADR-0062: 편집 후 Step E 는 추가·교체된 항목만 itemId 키로 다시 만들고, 오래된 실행은 편집 이력 가드와 최신 편집 우선으로 무시한다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

`JourneyService.updateReasons` 는 seqNo 를 키로 쓴다. 편집이 seqNo 를 다시 매기면 아직 실행 중이던 생성 직후 Step E 의 결과가 다른 장소에 저장될 수 있다. 편집 후 Step E 끼리도 겹칠 수 있다. 변경 없는 항목의 `recommendReason` 은 보존하고 변경된 항목만 다시 생성해야 한다. `ReasonGeneration` 포트와 `JourneyCreatedEvent`·기존 러너 테스트는 바꿀 수 없다.

## 결정 (Decision)

(a) REPLACE 는 새 행(새 itemId)으로 만들어 itemId 가 장소 인스턴스와 1:1 이 되게 한다. (b) 편집 이력이 있는 Journey 에는 seqNo 키 `updateReasons`·`failReasons` 가 결과를 반영하지 않는다. (c) 편집 후 결과는 itemId 키 `applyEditedReasons` 로 저장하고 대상은 ADD·REPLACE 새 행(+ 편집 전 PENDING·FAILED 이면 이유 NULL 항목)뿐이다. (d) 같은 Journey 의 이전 편집 실행은 최신 편집의 리비전과 다르면 결과를 폐기한다. 상태는 `restartReasonGeneration()` 으로 PENDING 으로 되돌리고, 어떤 실패도 응답(200)에 영향을 주지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 편집이 진행 중인 Step E 를 기다리거나 PENDING 동안 편집을 거절
- **장점**: 경합이 원천 차단된다.
- **단점**: 생성 직후 수십 초 편집 불가, PENDING 고착 시 영구 차단, API 계약에 없는 오류.
- **채택하지 않은 이유**: 사용성·계약 위반.

### 대안 2: 편집 후 항상 모든 항목의 이유를 덮어쓰기
- **장점**: 상태가 단순하고 경합 결과가 마지막 실행으로 수렴한다.
- **단점**: 변경 없는 항목까지 LLM 비용이 들고, 느린 이전 실행이 나중에 도착하면 틀린 결과가 남을 수 있다.
- **채택하지 않은 이유**: "변경 항목만 재생성, 나머지 보존" 요구 위반.

### 대안 3: `journey.reason_revision` 컬럼 + 이벤트에 리비전 전달
- **장점**: 인스턴스·재시작에 강하다.
- **단점**: Flyway 와 `JourneyCreatedEvent`(고정 구성요소) 변경이 필요하다.
- **채택하지 않은 이유**: 범위 초과(YAGNI). 다중 인스턴스 전환 시 edit_log 최댓값 비교로 대체 가능.

### 대안 4: 생성 직후 러너의 호출부를 itemId 키로 변경
- **장점**: 가드 없이 일관된 키.
- **단점**: 기존 `updateReasons(journeyId, Map<Integer,String>)` 계약과 그 테스트를 깨뜨린다.
- **채택하지 않은 이유**: 기존 계약 변경 금지.

## 결과 (Consequences)

### 긍정적 효과
- 이유가 다른 장소에 붙는 일이 구조적으로 불가능하다(행 키 = 장소 인스턴스).
- 유지 항목의 이유가 보존되고 LLM 호출은 편집당 1회다.

### 부정적 효과
- REPLACE 마다 itemId 가 바뀐다(화면은 응답으로 갱신해야 한다).
- 편집된 Journey 의 생성 직후 Step E 결과는 버려지고(LLM 호출 낭비) 편집 후 실행이 보충한다.
- PENDING 중에도 일부 항목은 이유가 있다(문서의 "PENDING 이면 전부 null" 과 다름).

### 리스크
- 최신 편집 레지스트리는 인메모리라 재시작·다중 인스턴스에서 무효다(PENDING 고착과 함께 후속 정리).
```

#### ADR-0063

```markdown
# ADR-0063: 완료 구간 고정은 마지막 완료 항목까지의 접두 구간 동결로 하고, 편집은 종료된 Journey 에서만 거절한다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

완료 항목은 이미 지난 일이므로 순서·시각을 바꾸면 안 된다(TODO-01 5주차). 사용자는 완료 체크를 순서와 무관하게 할 수 있어 "완료 1·3번, 미완료 2번" 같은 상태가 생긴다. 편집을 허용할 Journey 상태도 정해야 한다. 재계산의 시작점은 마지막 완료 항목의 위치와 출발 시각이다.

## 결정 (Decision)

`seqNo ≤ 마지막 완료 항목의 seqNo` 인 모든 항목(완료 여부 무관)을 동결한다. 동결 항목에 대한 REMOVE·REPLACE·REORDER·앞쪽 ADD 는 400(메시지로 완료 항목 / 완료 앞선 구간 / 추가 위치를 구분)이고, 시각은 마지막 완료 항목의 저장된 출발 시각에서 재배정한다. 편집·완료 처리는 COMPLETED 상태에서만 409 로 거절하고 PLANNING·IN_PROGRESS 는 허용한다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 완료한 항목만 고정하고 미완료 항목은 자유 편집
- **장점**: 사용자 자유도가 높다.
- **단점**: 완료 항목 사이의 미완료 항목을 빼면 이미 지난 시각의 정합(이동·휴식 관계)이 깨진다.
- **채택하지 않은 이유**: 시각 일관성.

### 대안 2: IN_PROGRESS 에서는 편집 전면 금지
- **장점**: 단순하다.
- **단점**: 여행 중 남은 일정 수정(가장 흔한 사용)이 막히고 완료 구간 고정 규칙이 무의미해진다.
- **채택하지 않은 이유**: 요구사항(완료 항목 고정)이 이 상황을 전제한다.

## 결과 (Consequences)

### 긍정적 효과
- 지난 구간은 항상 읽기 전용이고 새 구간만 재배정되어 휴식 관계식이 경계에서도 성립한다.
- 규칙이 한 줄("마지막 완료 이전은 동결")로 설명된다.

### 부정적 효과
- 건너뛴 장소(완료 표시 안 한 앞선 항목)는 지울 수 없다 — 완료 해제 또는 완료 처리 후 처리해야 한다.

### 리스크
- 사용자가 실수로 뒤쪽을 완료하면 앞쪽이 잠긴다 → EDT-07 로 되돌리면 해제된다.
```

### 7.7 단계별 산출물 · 작업 분배 (요약)

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.3~2.5 의 신규 타입 **뼈대**(본문 `throw new UnsupportedOperationException("S4")`/JPQL "S5"). 생성자·`@Bean` 은 예외를 던지지 않는다. 엔티티·리포지토리 메서드 선언, `JourneyEngine.FixedOrderScheduler` 시그니처 | `compileJava`·`compileTestJava`, 기존 테스트 전부 통과, 새 빈이 `fake` 컨텍스트에 로드 |
| S3 (QA RED) | QA | 6장 전 AC, 6.0 지원 클래스, (오케스트레이터) 계약 JSON 6개 선행 | 컴파일 성공 + 행동 테스트가 assertion/UOE 로 실패. 이미 통과해야 하는 것: AC-ED-D1~D3·D5~D9, Y4, E9, X1~X3 |
| S4 (Impl A-2) | 구현 | 순수 로직: `FixedOrderScheduler`, `EditOperationValidator`·`Applier`, `EditPlanner`, `LiveItemSelector`, 엔티티·서비스·러너·리스너 메서드, 컨트롤러 | 단위·WebMvc AC GREEN, Docker 불필요한 `check` 통과 |
| S5 (Impl B) | 구현 | JPQL 2개, `commit` 잠금·지문, 통합 AC 전부 | 모든 AC GREEN, 패키지 LINE·BRANCH ≥ 80%, `./gradlew check` |

**파일 경로** (메인 `server/src/main/java/com/npjourney/`):

- `journey/controller/JourneyEditController` (신규)
- `journey/edit/{JourneyEditOrchestrator, EditPlanner, EditOperationValidator, EditOperationApplier, LiveItemSelector, WorkingItem, EditPlan, PlaceLookup, LiveSelection}` (신규 패키지)
- `journey/service/{JourneyEditService, JourneyEditedEvent}` (신규), `JourneyService` (추가)
- `journey/event/{JourneyCreatedEventListener, ReasonGenerationRunner}` (추가, 새 파일 없음)
- `journey/dto/{JourneyEditRequestDto, JourneyEditOperationDto, JourneyItemAddRequestDto, JourneyItemReplaceRequestDto, JourneyItemReorderRequestDto, JourneyEditPreviewResponseDto, ReplacementCandidateResponseDto, JourneyLiveResponseDto, JourneyWeatherDto, JourneyEditBase, EditCommit, EditCommitItem}` (신규)
- `journey/entity/{Journey, JourneyItem}` (메서드 추가), `journey/repository/JourneyRepository` (쿼리 추가)
- `pipeline/engine/JourneyEngine` (중첩 클래스 추가)

**테스트** (`server/src/test/java/com/npjourney/`): `pipeline/engine/FixedOrderSchedulerTest`(E), `journey/edit/{EditOperationValidatorTest, EditOperationApplierTest, EditPlannerTest, LiveItemSelectorTest, JourneyEditOrchestratorTest}`(V·O·C·R·L 단위), `journey/service/JourneyEditServiceTest`(A·M 단위), `journey/service/JourneyEditReasonGuardTest`(S10·S11·S14), `journey/event/{EditedRunnerTest, EditedListenerTest}`(S6·S12·S13), `journey/entity/JourneyMutationMethodsTest`(Y 추가), `journey/controller/JourneyEditControllerWebMvcTest`(V·W), `journey/contract/JourneyEditContractFilesTest`(F), `journey/EditDependencyRulesTest`(D), `journey/integration/{JourneyEditPreviewIntegrationTest, JourneyEditApplyIntegrationTest, JourneyEditStepEIntegrationTest, JourneyEditCandidatesIntegrationTest, JourneyItemCompleteIntegrationTest, JourneyLiveIntegrationTest, JourneyEditSecurityIntegrationTest}` 및 `EditFixtures`·`Scriptable*` 지원 클래스.

**검증 명령** (`server/` 에서; PowerShell 은 `.\gradlew.bat`):

```
./gradlew compileJava compileTestJava
./gradlew test --tests "com.npjourney.pipeline.engine.*" --tests "com.npjourney.journey.edit.*" --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.event.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.*DependencyRulesTest"   # Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.*"                                                                                                                                              # Docker(Testcontainers) 필요
./gradlew test --tests "com.npjourney.pipeline.orchestration.*"                                                                                                                                           # 회귀
./gradlew check                                                                                                                                                                                           # 전체 2399건 + 신규 + JaCoCo
```

**리뷰 체크리스트(요약):** [ ] `pipeline/{dto,port,orchestration}`·`build.gradle`·`ErrorCode`·`application*.yml`·`V1__*`·`SecurityConfig` 변경 없음, `pipeline/engine` 은 `JourneyEngine.java` 중첩 클래스 추가뿐 [ ] `journey/event` 새 파일 0, `@Async`·`@TransactionalEventListener` 파일 수 불변, `@Async` 에 실행기 이름 명시 [ ] 편집 경로에서 `JourneyEngine.plan`·`weightOf` 미호출 [ ] 미리보기 경로에 쓰기 호출 0 [ ] `commit` 이 잠금 → 소유권 → 지문 → 변경 → 로그 → 이벤트 순서 [ ] 외부 호출이 트랜잭션 밖 [ ] 로그·event_log·예외에 출발지·메모·좌표(이벤트 payload 의 `placeName` 제외)·예외 메시지 없음 [ ] 새 엔티티 메서드에 setter 없음 [ ] `updateReasons`·`failReasons` 의 가드가 이력 없는 Journey 동작을 바꾸지 않음.

### 7.8 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **계약 JSON 6개 작성 (오케스트레이터, S3 이전).** 공통: `ApiResultDto` 래퍼, `request.headers.Authorization = "Bearer <accessToken (Journey 소유자)>"`, 모든 시각 ISO-8601 `+09:00`, `journeyId` 임의 UUID, 값은 예시이고 테스트는 **키 집합**을 비교. 기존 `journey.*.json` 키 불변.
   - **`edit.preview.json`** `id:"EDT-01"`, `POST /api/v1/journeys/{journeyId}/edit/preview`, `body.operations` 예시(REMOVE·REPLACE·REORDER·ADD 각 변형), `validation`(2.7 표). `responses.200.data`: `JourneyEditPreviewResponseDto` 6키(`items[*]` 18, `before`·`after` 6, `deltaReturnMin`, `overAvailableTime`, `alternatives[*]` 8). `variants.overAvailable`(true + alternatives 2~4개)·`variants.within`(false + `[]`). 새 항목 `itemId:null`. `description` 에 "완료 구간 고정, 휴식 관계식, 저장 없음" 명시. `responses.400`(형상·완료 항목·결과 비어 있음)·`401`·`403`·`404`(Journey·항목·장소)·`409`(종료된 Journey).
   - **`edit.apply.json`** `id:"EDT-02"`, 같은 `request`, `responses.200.data` = JourneyResponseDto 17키(`reasonStatus:"PENDING"`, 유지 항목 이유 있음, 새 항목 null). `409` 두 종류(종료·동시 변경).
   - **`item.candidates.json`** `id:"EDT-03"`, `GET …/items/{itemId}/candidates`, `responses.200.data` 3~4개 원소 8키, `variants.empty`(`[]`), `403`·`404`.
   - **`item.complete.json`** `id:"EDT-04"`, `item.uncomplete.json` `id:"EDT-07"`: `PATCH`, 본문 없음, `200.data` 18키(`completed` true/false), `404`·`409`.
   - **`journey.live.json`** `id:"JRN-06"`, `GET …/live`, `200.data` 4키, `variants.beforeDeparture`(current null)·`variants.travelling`·`variants.noWeather`(`weather:null`)·`variants.afterEnd`(둘 다 null).
2. **ADR:** 7.6 의 네 초안을 `docs/adr/0060-…` ~ `0063-…` 으로 작성하고 `docs/adr/README.md` 색인에 추가(0064 이상 미사용).
3. **새 ErrorCode 권장:** `EDIT_CONFLICT`(409, "일정이 먼저 변경되었습니다."). 도입 시 `JourneyEditService` 의 팩토리 한 곳과 AC-ED-A6·W7·F3 의 코드만 교체. 종료된 Journey 거절도 별도 코드(예: `JOURNEY_COMPLETED`)를 원하면 같은 팩토리 한 곳.
4. **`application.yml`:** 변경 불필요. 선택: `app.journey.reason-*` 3키를 기본값으로 문서화(journey-read 8.5 #5 와 같음).
5. **`build.gradle`·`SecurityConfig`·Flyway:** 변경 불필요(새 의존성 없음: `@Lock`·Hibernate `@DynamicUpdate` 는 기존, 가상 스레드는 JDK 21). V30~V39 미사용. 단, 7.4 #7 의 "가용 종료 시각 저장" 을 채택하면 Flyway(V30~) + orchestration `JourneyAssembler` 변경이 필요하다.
6. **orchestration 상수 공개(후속 리팩터):** `PlanInputAssembler` 의 `DEFAULT_END`(18:00)·`BASIC_REST_MIN`(15)·`OFTEN_REST_MIN`(30)가 package-private 이라 `EditPlanner` 가 복제한다. 공용 위치(예: `common` 또는 `ScheduleDefaults`)로 옮기면 두 곳이 어긋나지 않는다(6주차 replan 도 필요).
7. **`docs/architecture/JourneyEngine규칙.md`:** 규칙 표에 `ENG-ED-01`(순서 보존 시각 배정: 입력 순서 고정, 앵커·휴식 간격, 마감은 판정만, 체력·식사 미적용)과 대응 테스트(AC-ED-E1~E9) 추가, 4장 "알려진 한계"에 "수동 편집은 체력·식사 규칙을 적용하지 않는다" 한 줄.
8. **문서 갱신 PR(서버 PR 과 분리):**
   - API 설계서: EDT-01~04·07·JRN-06 의 "컨트롤러 → 서비스" 를 `JourneyEditController → JourneyEditOrchestrator/JourneyEditService`, EDT-03 을 `CandidateSearch` 기반(시간대 조건 미적용), JRN-06 `JourneyLiveResponseDto` 필드 타입(`journey: JourneyResponseDto`, `currentItem/nextItem: JourneyItemResponseDto`, `weather: {condition, temperatureCelsius}`), EDT-01 `alternatives` 의 의미·`[]`, 주요 에러코드에 `UNAUTHORIZED`·`FORBIDDEN`·`PLACE_NOT_FOUND`·409(`INVALID_STATUS_TRANSITION`) 추가, EDT-02 의 LLM 호출 수(1회, 대상 항목만 저장), EDT-04 비고(EDT-07 해소), `afterSeqNo` 필수.
   - CSD v3: 9.1 `JourneyEditController` 경로(`/api/v1`)·JRN-06, 9.2 `JourneyEditService`(DB 단계)와 `JourneyEditOrchestrator` 분리·`updateReasons`/`failReasons` 편집 이력 가드·`applyEditedReasons`/`failEditedReasons`, 6.9 `Journey.removeItem`/`restartReasonGeneration`·6.10 `JourneyItem.moveTo`(`changePlace` 대신 새 행 교체), 8.3 `afterSeqNo` 래퍼 타입, 11.1 "previewEdit 읽기 단계" 표현.
   - TODO-01 5주차 체크(가정 표기: 완료 접두 구간 동결, 상태 허용표), `journey-read.handoff` 7.5 #3 처리 완료 표시.
9. **① 프론트:** 7.5 #1. **③ 인계:** 7.5 #3 (`ReasonGeneration` 계약 테스트에 "편집 후 전체 타임라인·빈 후보에서도 동작" 한 건). **④ 인계:** 7.5 #2.

### 7.9 구현 단계에서 확정한 결정 (S3~S7, 오케스트레이터 기록)

| # | 결정 | 근거 |
|---|---|---|
| I1 | REORDER 검사 순서: 작업 목록에 없는 id(제거된 id 포함) 404 → 규칙 9(새 항목 뒤 REORDER) → 규칙 8(전체 순열) → 규칙 2·3. 2.7 표의 8→9 순서와 다르다 | AC-ED-O7 이 요구하는 결과와 표의 순서가 충돌. 규칙 2·3 은 순열이 확정된 뒤에만 평가 가능 |
| I2 | `commit` 도 COMPLETED 를 409 로 거절한다. 순서는 잠금 → 소유권 403 → 종료 409 → 지문 409 | 읽기와 쓰기 사이에 종료된 경합 방어 |
| I3 | 변경 없는 행에는 UPDATE 를 내지 않는다(seqNo 가 같으면 `moveTo` 생략, 시각이 같은 순간이면 `schedule` 생략) | AC-ED-A10·A12 |
| I4 | `runEdited` 는 리비전 기록이 없으면 폐기로 본다. 실패 기록 직전에도 폐기 여부를 다시 확인하고 종료 시 비교 후 삭제한다 | 최신 편집 우선(AC-ED-S6) |
| I5 | 레지스트리 크기를 보는 테스트 훅 `ReasonGenerationRunner.trackedEditRevisionCount()`(패키지 접근) 추가 | AC-ED-S6 "완료 후 비어 있다" 단언. 테스트는 리플렉션으로 호출 |
| I6 | 로그 `journey.edit.applied` 의 `targets` 는 `reasonStatus=PENDING` 일 때 응답 항목 중 `recommendReason==null` 개수로 근사 | 오케스트레이터가 정확한 대상 수를 모른다. 정확한 값이 필요하면 로그를 서비스로 옮긴다 |
| I7 | `JourneyEditRecords`(journey/service, 패키지 전용 정적 도우미) 신규: 스냅샷 JSON·`journey_item_removed` 행 생성 | `JourneyEditService` 를 300줄 이하로 유지하고 키 고정·`+09:00`·민감 값 제외를 한 곳에 모음 |
| I8 | `FixedOrderScheduler` 는 앵커가 방문이어도 `timeline.departure()` 가 `anchorTime`(휴식 미포함)이다. 휴식은 첫 방문 도착에만 반영 | 2.5 동작 3 의 해석 |
| I9 | 엔티티 메서드 본문(`Journey.findItem/removeItem/restartReasonGeneration`, `JourneyItem.moveTo`)을 S4 에서 구현했다. S2 뼈대 단계의 엔티티·Repository 선언도 오케스트레이터가 승인한 예외 | S3 테스트 컴파일 필요, 순수 인메모리 도메인 메서드, 7.7 의 분배와 일치 |
| I10 | 계약 JSON 파일명은 사용자 지시(`edit.preview`·`edit.apply`·`item.candidates`·`item.complete`·`item.uncomplete`·`journey.live`)를 따른다. 본 문서의 파일명도 맞췄다 | 기존 `<도메인>.<동작>` 규칙 |
| I11 | AC-ED-F2 의 비교 도우미: `assertSameShape` 는 배열 길이까지 같아야 해서 apply 예시(4항목)와 `journey.get.json`(3항목)을 비교할 수 없다. 키 집합과 배열 원소 모양을 비교하는 `assertSameKeysDeep` 로 대체했다 | 테스트 도우미 한계. 문구 정정 후보 |
| I12 | 새 테스트는 모두 새 파일이다. Handoff 6.14 의 "JourneyMutationMethodsTest 확장"은 `JourneyEditEntityMethodsTest` 새 클래스로 대체했다 | 기존 2399건 무변경 원칙 |
