# Handoff Spec: replan (재계획 제안·확정 — EDT-05·06, ReplanIntentResolver, 엔진 lockedItems)

- **슬라이스:** `replan` (TODO-01 6주차) / **작성일:** 2026-10-15 / **작성:** Architect (S1 DESIGN) / **BASE:** `63841b7`
- **정지 필요: 없음.** 포트(`pipeline/port`)·DTO(`pipeline/dto`) 변경, 새 `ErrorCode`, Flyway, 핫스팟 파일 수정이 필요 없다. 아래 "확인 요청"은 진행을 막지 않으며 각각 기본안이 있다.
- **REDUCE_WALK 실효성: 성립(정지 아님).** 엔진은 `walkLevel` 을 읽지 않지만(`JourneyEngine.plan` 에 사용처 0, 기존 AC-L2 가 이를 고정) 후보 목록을 `WalkLevel.allowedDifficulties()` 로 거르면 카테고리별 선택 풀이 달라져 결과가 실제로 바뀐다. 단, 세션 보행 수준이 이미 `EASY` 이면 결과가 바뀌지 않는 것이 정상이다. 근거와 증명 시나리오는 2.9.
- **확인 요청(오케스트레이터, 기본안으로 진행 가능):**
  1. **패키지 위치(7.4 #1).** 재계획 클래스를 새 패키지 `journey/replan` 에 둔다(`ReplanIntentResolver` 포함). 지시서의 "journey/edit"로 두면 `EditDependencyRulesTest` AC-ED-D4(허용 pipeline import 목록)에 `ConditionExtraction`·`PlanInputAssembler` 두 줄을 더해야 하고 기존 테스트 수정이 필요하다. 기본안은 **기존 테스트 수정 0건**(S3 에서 AC-M5 1건이 추가로 확인되어 승인 하에 수정됨, 7.2 ④).
  2. **`EditCommit` 구성요소 3개 추가(7.4 #2).** 지시서의 `reasonCodes`·`reasonText` 외에 전체 재계획 시 출발 시각 갱신용 `departureTime`(null 허용)을 더한다. 9인자 생성자를 유지해 기존 호출부는 그대로다.
  3. **연결 항목 이동값 클램프(7.3 B3).** `travelTimeToNextMin = min(마지막 동결→새 첫 항목 이동, 새 첫 도착 − 마지막 동결 출발)`. 지시서 기본안(이동값 그대로)은 대기 간격이 음수가 될 수 있다.
  4. **엔진 "유효 고정 슬롯" 규칙(7.3 B6).** `departure ≤ startTime` 인 `lockedItems` 만 고정으로 인정한다. 이 규칙이 기존 `JourneyEngineContractTest.lockedItemsAreIgnored`(AC-L1)를 수정 없이 통과시킨다.
  5. **이동시간 행렬 1회 호출 + 보조 지점(7.3 B4).** 귀가지·마지막 동결 항목을 후보 목록 뒤에 보조 지점으로 붙여 `buildMatrix` 를 한 번만 부른다. ④에 공지 필요(7.5 #3).
- **근거 문서:** TODO-01 2장(D1~D3)·3장·6주차, CSD v3 5.1·5.2·6.9·8.2·9.x·10.2, API 설계서 v1.2 EDT-05·06(770~830행)·03 DTO(1268~1271행)·05 에러코드·09 이벤트, `docs/architecture/JourneyEngine규칙.md`, ADR 0030·0031·0041~0043·0050~0053·0060~0063, `edit.handoff.md`·`orchestration.handoff.md`·`journey-read.handoff.md`·`engine-1/2.handoff.md`·`ports.handoff.md`(계약, 수정 금지), `db_schema_v6.sql`(`journey_edit_log`), 현재 코드(`journey/**`, `pipeline/{engine,orchestration,port,dto,fake}/**`, `common/{exception,enums}/**`, `session/service/SessionConditionService`, `user/service/UserProfileService`), 기존 테스트(`pipeline/engine/*`, `journey/**`, `pipeline/orchestration/*`)
- **충돌 우선순위:** 오케스트레이터 슬라이스 지시 > v6 결정(TODO-01 2장) > 머지된 Handoff > 최신 문서 > 이전 문서. 단 "코드가 최신 결정을 반영한 곳은 코드 기준"(예: 사유 코드 6개, `EDIT_CONFLICT` 존재). 충돌 처리는 7.2.
- **범위:** (1) EDT-05 재계획 제안(저장 없음), (2) EDT-06 재계획 확정(남은 구간 교체), (3) `ReplanIntentResolver`(사유 5종 → 계획 입력 조정), (4) 엔진 `lockedItems` 처리, (5) 자유 텍스트 해석(Step A', 0~1회), (6) 변경 이유 문장(코드값 템플릿), (7) 확정 후 Step E 후속(새 항목만).
- **범위 밖:** AT-12 낮은 평점 제외 기준·`RatingWeightProvider` 실연결(③·팀 확정 대기), `UNAVAILABLE` 사유(후순위), 서버의 날씨 자동 판단, 진행 중 Journey 1개 제한(7주차), 서버 재시작 후 PENDING 복구, 관리형 시나리오, `targetItemId` 의 의미 적용, 재계획에 따른 `journey.transport` 영속화(7.4 #6).
- **금지(병렬·핫스팟):** `build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig` 수정 금지. `place/**`·`theme/**`·`record/**`·`pipeline/{llm,search,client}`·`web/**` 수정 금지. `session/**`·`user/**` 읽기만. `pipeline/dto`·`pipeline/port` 변경 금지, `pipeline/engine` 은 **기존 파일 두 개(`JourneyEngine.java`, `MealPlanner.java`)에 추가만**(새 파일 금지), `pipeline/orchestration` 은 `PlanInputAssembler` 상수 3개의 접근 제한자만. `journey` 의 기존 클래스는 메서드·생성자 **추가**와 7.1 에 적은 `JourneyEditService.commit` 확장만 하고 기존 시그니처·동작을 바꾸지 않는다. `docs/contracts/**`·`docs/adr/**` 는 오케스트레이터가 쓴다.

---

## 1. 도메인 용어집

- **재계획(replan):** 여행 중(또는 출발 전) 상황이 바뀌어 **현재 시각·현재 위치**에서 남은 일정을 다시 짜는 것. 제안(EDT-05, 저장 없음)과 확정(EDT-06, 저장)이 **같은 계산 함수**(`ReplanPlanner.plan`) 하나를 쓴다.
- **동결 구간(frozen prefix):** `seqNo ≤ 마지막 완료 항목의 seqNo` 인 항목 전부(ADR-0063, 완료 여부 무관). 완료 항목이 없으면 길이 0 이며 **전체 재계획**이다. `frozenCount` = 동결 항목 수.
- **새 구간(new segment):** 동결 구간 뒤에 엔진이 새로 계획한 슬롯. 확정되면 모두 새 행(`addedVia=REPLAN`, 새 itemId)이고 이전 남은 구간 행은 삭제된다.
- **연결 항목(boundary):** 동결 구간의 마지막 항목. 시각·순서·완료 상태는 불변이고 `travelTimeToNextMin`·`travelEstimated` 만 "연결 항목 → 새 첫 항목" 값으로 갱신된다.
- **현재 위치·시각(currentPoint, currentTime):** 요청의 `currentLat/Lng`, `currentTime`. 엔진 `origin`·`startTime` 이 된다. 서버 시계(`Clock`)는 계산에 쓰지 않는다. 입력 오프셋과 무관하게 `Asia/Seoul` 로 정규화한 값을 쓴다.
- **귀가지(returnPoint):** 기존 Journey 의 출발지(`journey.origin`) 좌표. `journey` 에는 별도 귀가지 컬럼이 없고 생성 때 `returnPoint = origin` 이었다.
- **가용 종료 시각(availableEnd):** `journey.timing.departureTime` 의 Asia/Seoul 날짜 + (세션 `availableTimeEnd` ?? 18:00). edit 와 같은 규칙. 엔진 `endTime`(귀가 도착 마감)이 된다.
- **사유 코드(reasonCodes):** `common.enums.ReplanReason` 6개(`REDUCE_WALK`, `ADD_REST`, `PREFER_TRANSIT`, `DELAY`, `WEATHER`, `UNAVAILABLE`). API 설계서·CSD 의 8개 표기는 낡았다(7.2 #1).
- **해석된 사유 코드(resolved codes):** 요청 `reasonCodes`(있으면 그대로) 또는 `reasonText` 를 Step A'(`ConditionExtraction.interpretReplan`)로 해석한 결과. 중복 제거 후 **`ReplanReason` 선언 순서**로 정규화한다. 제안 응답의 `reasonCodes` 로 되돌려 주고, 확정 때 클라이언트가 이 값을 다시 보낸다(AT-02).
- **조정값(adjustment):** `ReplanIntentResolver` 가 사유 코드로 바꾸는 `PlanInputDto` 의 `walkLevel`·`restMin`·`transport`·`candidates`. `startTime` 은 모든 재계획에서 이미 `currentTime` 이다.
- **유효 고정 슬롯:** `lockedItems` 중 `departure ≤ input.startTime` 인 슬롯. 엔진은 이 슬롯만 고정 구간으로 인정한다(ENG-LK-08).
- **보조 지점(aux point):** 이동시간 행렬에 구간을 포함시키려고 후보 목록 뒤에 붙이는 좌표(귀가지, 마지막 동결 항목). 엔진 입력 후보(`PlanInputDto.candidates`)에는 넣지 않는다.
- **대기 간격(gap):** 연결 항목 → 새 첫 항목 사이의 `arrival(n+1) − departure(n) − travelTimeToNextMin(n)`. 새 구간 안의 이 값은 휴식 분(`restMin`)이지만 **연결 지점에서는 "현재 시각까지의 대기·지연"** 이다(2.7 R-4).
- **EDIT_CONFLICT:** 확정 중 읽기~쓰기 사이에 다른 편집·완료 토글이 먼저 커밋된 경우의 409 오류 코드(이미 `ErrorCode` 에 있음).

---

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

공통: 유효한 토큰 + 본인 Journey, 경로 변수 `{journeyId}`(UUID). `/api/v1/journeys/**` 는 `anyRequest().authenticated()` 에 걸리므로 **보안 설정 변경 없음**. 사용자 식별은 `CurrentUserProvider` 뿐이다(`X-User-Id` 무시). 성공은 둘 다 **200**(리소스를 만들지 않는 POST 는 200, api-design 스킬).

| API-ID | Method | Path | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|
| EDT-05 | POST | `/api/v1/journeys/{journeyId}/replan` | `ReplanRequestDto` | **200** `ApiResultDto<ReplanProposalResponseDto>` | 400 `INVALID_REQUEST`, 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `JOURNEY_NOT_FOUND`·`SESSION_NOT_FOUND`, **409** `INVALID_STATUS_TRANSITION`(종료된 Journey), 502 `LLM_CALL_FAILED`·`ROUTE_CALL_FAILED` |
| EDT-06 | POST | `/api/v1/journeys/{journeyId}/replan/confirm` | `ReplanConfirmRequestDto` | **200** `ApiResultDto<JourneyResponseDto>`(17필드, JRN-02 와 같은 키 집합) | EDT-05 와 같고 **409** `EDIT_CONFLICT`(동시 변경)가 하나 더 |

- 새 `ErrorCode` 는 만들지 않는다. 종료된 Journey 는 edit 와 같은 `INVALID_STATUS_TRANSITION`(메시지 `종료된 여행은 수정할 수 없습니다.`, `JourneyEditService.requireOpen` 재사용), 동시 변경은 이미 있는 `EDIT_CONFLICT`.
- Step E 후속은 HTTP 엔드포인트가 없다. 결과는 JRN-02 폴링(`reasonStatus` PENDING → DONE/FAILED)으로 본다. Step E 가 어떻게 실패해도 EDT-06 은 200 이다.
- **상태별 허용:** PLANNING·IN_PROGRESS 허용(PLANNING 이면 완료 항목이 없어 전체 재계획), COMPLETED → 409. EDT-05 도 409(저장 없는 제안이라도 종료된 여행은 재계획 대상이 아니다).
- **AT-02 한계(문서화):** 서버는 제안을 보관하지 않는다. 확정은 **같은 `reasonCodes`·`currentTime`·`currentLat/Lng`** 를 보내야 제안과 같은 결과를 낸다. 제안~확정 사이에 일정 상태(완료 토글·편집)나 후보 풀이 바뀌면 결과가 달라질 수 있다(오류는 아님).

### 2.2 에러 우선순위와 메시지

| 순서 | 단계 | 오류 |
|---|---|---|
| ① | 인증 | 401(필터, 서비스 미호출) |
| ② | 경로·본문 형식(Bean Validation, JSON 파싱, 허용값 밖 enum), 교차 필드(코드·텍스트 둘 다 없음, `UNAVAILABLE`) | 400 |
| ③ | Journey 존재 | 404 `JOURNEY_NOT_FOUND` |
| ④ | 소유권 | 403 `FORBIDDEN`(소유자 NULL 도 403) |
| ⑤ | 종료된 Journey | 409 `INVALID_STATUS_TRANSITION` |
| ⑥ | 출발·귀가 정보 없음 | 400 |
| ⑦ | `currentTime` 날짜 불일치·동결 구간보다 이름 | 400 |
| ⑧ | 세션 존재·소유(없으면 404, 남의 세션 403), 사용자 프로필(체력) 조회 | 404 `SESSION_NOT_FOUND` |
| ⑨ | 자유 텍스트 해석(코드가 없고 텍스트만 있을 때) | 502 `LLM_CALL_FAILED` / 400(해석 결과 없음) |
| ⑩ | 후보 검색·필터 후 후보 0건 | 400 |
| ⑪ | 이동시간 | 502 `ROUTE_CALL_FAILED` |
| ⑫ | 엔진 결과가 빈 타임라인(마감 안에 방문 불가) | 400 |
| ⑬ | (확정만) 쓰기 단계의 소유권·종료·지문 | 403 / 409 / 409 `EDIT_CONFLICT` |

- 비용이 큰 단계(LLM ⑨, 후보 검색 ⑩, 이동시간 ⑪)는 **값싼 검증이 모두 끝난 뒤**에 한다. 따라서 검증 실패·404·403·409 에서는 `interpretReplan`·`CandidateSearch`·`TravelTimeService` 호출이 0회다.
- 400 은 모두 `INVALID_REQUEST` 이고 **메시지로 구분**한다(규범 문자열, 테스트는 정확히 비교).

| 메시지 상수 | 문자열 | 발생 |
|---|---|---|
| `MSG_NO_REASON` | `reasonCodes 또는 reasonText 중 하나 이상이 필요합니다.` | ② 교차 필드. `reasonCodes` 가 null·`[]` 이고 `reasonText` 가 null·공백뿐 |
| `MSG_UNAVAILABLE` | `UNAVAILABLE 사유는 아직 지원하지 않습니다.` | ② 명시 코드에 `UNAVAILABLE` 포함(다른 코드와 섞여도), ⑨ 해석 결과가 `UNAVAILABLE` 뿐 |
| `MSG_NO_TIMING` | `출발·귀가 정보가 없는 일정은 재계획할 수 없습니다.` | ⑥ |
| `MSG_OTHER_DATE` | `현재 시각이 일정 날짜와 다릅니다.` | ⑦ |
| `MSG_BEFORE_FROZEN` | `현재 시각이 완료한 항목의 출발 시각보다 이릅니다.` | ⑦ |
| `MSG_NOT_UNDERSTOOD` | `입력한 내용에서 재계획 사유를 찾지 못했습니다. 사유를 선택하거나 다시 입력해 주세요.` | ⑨ 해석 결과가 빈 목록 |
| `JourneyOrchestrator.NO_CANDIDATE_MESSAGE` | `조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.` | ⑩ (기존 상수 재사용) |
| `MSG_NO_FIT` | `남은 시간 안에 방문할 수 있는 장소가 없습니다. 사유를 바꿔 다시 시도해 주세요.` | ⑫ |

- Bean Validation 메시지는 기존 `GlobalExceptionHandler` 형식 `"{field}: {message}"`. 2.3 표의 메시지를 어노테이션에 명시한다.
- **후보 0건은 400 유지**(결정 2026-10-10, 422 `NO_CANDIDATE_FOUND` 신설 없음, ADR-0051).

### 2.3 DTO

패키지 `com.npjourney.journey.dto`. 모두 `record`(불변). `journey.entity`·`common.embeddable`·`com.npjourney.pipeline` 을 import 하지 않는다(AC-JR-D1·AC-ED-D2 유지).

| DTO | 구분 | 필드 · 검증 |
|---|---|---|
| `ReplanRequestDto` | 요청 | `@Size(max=6, message="사유는 6개 이하여야 합니다.") List<@NotNull(message="필수 입력입니다.") ReplanReason> reasonCodes`(null 허용), `@Positive(message="양수여야 합니다.") Long targetItemId`(선택), `@Size(max=500, message="500자 이하여야 합니다.") String reasonText`(선택), `@NotNull(message="필수 입력입니다.") OffsetDateTime currentTime`, `@NotNull @DecimalMin("-90.0") @DecimalMax("90.0") Double currentLat`(`message="위도는 -90 이상 90 이하여야 합니다."`), `@NotNull @DecimalMin("-180.0") @DecimalMax("180.0") Double currentLng`(`message="경도는 -180 이상 180 이하여야 합니다."`) |
| `ReplanConfirmRequestDto` | 요청 | `ReplanRequestDto` 와 **같은 6필드·같은 검증**(CSD 5.2 가 두 DTO 를 따로 둔다). 내부에서는 같은 `ReplanInput` 값으로 변환한다 |
| `ReplanProposalResponseDto` | 응답 | `List<JourneyItemResponseDto> before`(저장된 **전체** 일정), `List<JourneyItemResponseDto> after`(동결 구간 + 새 구간 전체, 새 항목의 `itemId=null`), `JourneyTimingDto beforeTiming`, `JourneyTimingDto afterTiming`, `String reasonText`(변경 이유 문장, 2.10), **`List<ReplanReason> reasonCodes`(CSD 5필드 + 1: 해석 결과, 정규화 순서, 비어 있지 않음)**. 목록은 null 금지 |

- `JourneyItemResponseDto`(18필드)·`JourneyResponseDto`(17필드)·`JourneyTimingDto`(6필드) **불변**. 새 항목의 시각은 `Asia/Seoul` 로 정규화한 입력에서 `plusMinutes` 로만 만들어져 `+09:00` 이고, 확정 응답은 `JourneyResponseDto.from` 이라 ADR-0053 을 따른다(요청이 `Z` 나 다른 오프셋이어도 응답은 `+09:00`).
- 요청 `OffsetDateTime` 은 오프셋이 없으면(`2026-10-17T10:00:00`) Jackson 파싱 실패 → 400(기존 핸들러).
- 허용값 밖 코드(`KEEP_GROUP_BUS`·`SWITCH_INDIVIDUAL` 포함)는 역직렬화 실패 → 400 `INVALID_REQUEST`.
- `targetItemId` 는 형식만 검증하고 이 슬라이스에서는 읽지 않는다(`UNAVAILABLE` 후순위, 7.4 #5).
- `NaN`·`Infinity` 는 JSON 으로 올 수 없어 별도 검사하지 않는다(`Double` 파싱 기본 설정).

**`EditCommit` 확장(기존 호출부 호환):**

```
EditCommit(String baseFingerprint, EditType editType, List<EditCommitItem> items,
           Integer originTravelMin, boolean originTravelEstimated,
           Integer returnTravelMin, boolean returnTravelEstimated,
           int firstChangedIndex, List<Long> removedByRemoveOp,
           List<ReplanReason> reasonCodes,      // 추가. null → List.of(). edit 는 빈 목록
           String reasonText,                   // 추가. null 허용(사용자 자유 텍스트 원문, trim)
           OffsetDateTime departureTime)        // 추가. null = 출발 시각 불변(edit 는 항상 null)
```

- **호환 방법:** 기존 9인자 정식 생성자와 같은 시그니처의 **보조 생성자**를 record 안에 둔다 — `this(baseFingerprint, editType, items, …, removedByRemoveOp, List.of(), null, null)`. 기존 테스트의 `new EditCommit(…9인자…)` 4곳과 `equals` 비교가 그대로 통과한다. 컴팩트 생성자: `reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes)`. `EditCommitItem` 은 불변.
- 새 구성요소는 `common.enums.ReplanReason` 만 쓰므로 `journey/dto` 의 의존 규칙(pipeline·entity import 금지)을 지킨다.

### 2.4 컴포넌트 구성 (신규 / 추가)

패키지 루트 `com.npjourney`. **신규** = 새 파일, **추가** = 기존 파일에 메서드·생성자·상수만 더함.

| 위치 | 클래스 | 구분 | 책임 · 시그니처 |
|---|---|---|---|
| `journey/controller` | `JourneyEditController` | **추가(메서드 2개, 필드 불변)** | `@PostMapping("/{journeyId}/replan") ApiResultDto<ReplanProposalResponseDto> proposeReplan(@PathVariable UUID journeyId, @Valid @RequestBody ReplanRequestDto request)` → `orchestrator.proposeReplan(...)`. `@PostMapping("/{journeyId}/replan/confirm") ApiResultDto<JourneyResponseDto> confirmReplan(@PathVariable UUID, @Valid @RequestBody ReplanConfirmRequestDto)` → `orchestrator.confirmReplan(...)`. 필드는 `JourneyEditOrchestrator`·`JourneyEditService` 둘 그대로(AC-ED-D3). pipeline·persistence import 금지 |
| `journey/edit` | `JourneyEditOrchestrator` | **추가(생성자 1개 + 메서드 2개)** | 협력 객체 `ReplanOrchestrator` 1개를 **final 필드로 추가**하고, Lombok `@RequiredArgsConstructor` 를 명시 생성자 2개로 바꾼다: (a) `@Autowired` 8인자(기존 7개 + `ReplanOrchestrator`), (b) **기존 7인자 생성자 유지**(`this(…, null)`, 기존 `JourneyEditOrchestratorTest` 가 `new` 로 호출). `ReplanProposalResponseDto proposeReplan(UUID, ReplanRequestDto)`, `JourneyResponseDto confirmReplan(UUID, ReplanConfirmRequestDto)` 는 `replanOrchestrator` 위임이고 null 이면 `IllegalStateException`(테스트 전용 생성자 경로). 기존 메서드·`@Transactional` 없음 유지 |
| `journey/replan` (**신규 패키지**) | `ReplanOrchestrator` | 신규 `@Service`, **`@Transactional` 없음** | `ReplanProposalResponseDto propose(UUID journeyId, ReplanRequestDto request)`, `JourneyResponseDto confirm(UUID journeyId, ReplanConfirmRequestDto request)`. 흐름 2.6. 주입: `JourneyEditService`, `SessionConditionService`, `UserProfileService`, `ConditionExtraction`, `CurrentUserProvider`, `ReplanPlanner` |
| `journey/replan` | `ReplanPlanner` | 신규 `@Component` | `ReplanPlan plan(ReplanContext context)` — **제안과 확정이 공유하는 단 하나의 계산 함수**. 주입: `CandidateSearch`, `TravelTimeService`, `JourneyEngine`. 포트를 부르므로 트랜잭션 밖에서만 호출한다 |
| `journey/replan` | `ReplanIntentResolver` | 신규 final, 정적 메서드, **순수 Java** | `static PlanInputDto resolve(List<ReplanReason> codes, PlanInputDto base)` — 조정된 새 `PlanInputDto` 반환(CSD 10.2). 규칙 2.8. 포트·시계·Spring 없음 |
| `journey/replan` | `ReplanReasonText` | 신규 final, 정적 | `static String of(List<ReplanReason> normalizedCodes)` — 코드별 한 문장을 한 곳에 모은 `EnumMap` 상수, 공백 한 칸으로 이어 붙임(2.10) |
| `journey/replan` | `ReplanRequestValidator` | 신규 final, 정적 | `static ReplanInput validateShape(ReplanRequestDto)` / `(ReplanConfirmRequestDto)` — 교차 필드(`MSG_NO_REASON`, `MSG_UNAVAILABLE`) 검사 후 `ReplanInput(explicitCodes, reasonTextOrNull, currentTime, currentPoint)` 반환. `BusinessException(INVALID_REQUEST, 메시지)` |
| `journey/replan` | `ReplanContext`, `ReplanInput`, `ReplanPlan` | 신규 record | `ReplanContext(JourneyEditBase base, SessionCondition session, StaminaLevel staminaOrNull, List<ReplanReason> codes, String reasonTextOrNull, OffsetDateTime currentTime, GeoPointDto currentPoint)`. `ReplanPlan(List<JourneyItemResponseDto> beforeItems, List<JourneyItemResponseDto> afterItems, JourneyTimingDto beforeTiming, JourneyTimingDto afterTiming, List<ReplanReason> codes, String reasonText, EditCommit commit)` — `commit` 은 확정이 그대로 `JourneyEditService.commit` 에 넘기는 값 |
| `journey/dto` | `ReplanRequestDto`, `ReplanConfirmRequestDto`, `ReplanProposalResponseDto` | 신규 record | 2.3 |
| `journey/dto` | `EditCommit` | **추가(구성요소 3개 + 보조 생성자)** | 2.3 |
| `journey/service` | `JourneyEditService` | **추가(기존 메서드 `commit` 본문 확장)** | 2.11. 시그니처 불변. `edit_type`·스냅샷·이벤트 흐름 유지 |
| `journey/service` | `JourneyEditRecords` | **추가(메서드 1개)** | `static String reasonCodesOf(List<ReplanReason>)` — 이름을 콤마로 이음, 비면 null |
| `pipeline/engine` | `JourneyEngine` | **추가(private 메서드·중첩 private record 만)** | `plan()` 시그니처·생성자 2개·public 메서드 수 불변. `lockedItems` 분기 2.5 |
| `pipeline/engine` | `MealPlanner` | **추가(오버로드 1개)** | `insertMeals(input, rankings, plan, matrix, limit, List<TimelineSlotDto> fixedSlots)` — 기존 5인자 메서드는 `List.of()` 로 위임(동작 불변) |
| `pipeline/orchestration` | `PlanInputAssembler` | **접근 제한자만** | `DEFAULT_END`·`BASIC_REST_MIN`·`OFTEN_REST_MIN` 을 `public static final` 로(동작·값 불변). `ZONE` 등은 package-private 유지 |

- **새 `ErrorCode`·포트·DTO(pipeline)·엔티티·Repository·Flyway 없음.** `Journey`·`JourneyItem` 에 메서드를 더하지 않는다(남은 구간 교체는 `commit` 의 `rewriteItems` 가 이미 한다. API 설계서의 `Journey.replaceItemsFrom` 은 만들지 않는다, 7.2 #4).
- **패키지가 `journey/replan` 인 이유:** (1) 재계획은 `ConditionExtraction`·`JourneyEngine`·`CandidateSearch`·`TravelTimeService` 를 모두 부르는데, `journey/edit` 의 허용 pipeline import 목록(`EditDependencyRulesTest` AC-ED-D4)은 `PlaceResolver`·`CandidateSearch`·`TravelTimeService`·`WeatherClient`·`JourneyEngine`·`StayTimePolicy`·`dto.*` 뿐이라 `ConditionExtraction` 을 쓰면 기존 테스트를 고쳐야 한다. (2) `journey/service`·`entity`·`dto` 는 pipeline import 금지(AC-JR-D1), `journey/event` 는 파일 2개 고정(AC-JR-D2), `pipeline/orchestration` 은 파일 7개 고정(AC-G1)이다. (3) edit 슬라이스가 `journey/edit` 를 새 패키지로 연 선례(edit.handoff 2.4)와 같다. `journey/replan` 은 기존 경계 테스트가 스캔하지 않는다. 의존 방향은 `journey/edit → journey/replan` 한 방향이며 replan 은 `journey/edit` 를 import 하지 않는다(`ReplanIntentResolver` 도 replan 소속이므로 순환이 없다).
- **`JourneyEditController` 가 아닌 `JourneyEditOrchestrator` 에 메서드를 더하는 이유:** 지시(컨트롤러 필드 불변)와 AC-ED-D3(필드가 정확히 둘)를 지키려면 컨트롤러가 기존 오케스트레이터에 위임해야 한다. 오케스트레이터의 새 협력 객체는 생성자 추가로 넣고 기존 7인자 생성자를 남긴다. 대안(비-final `@Autowired` 필드)은 더 짧지만 불변성 규칙에 어긋나 채택하지 않았다.
- **`EditPlanner` 의 복제 상수(18:00·15·30)는 이번에 정리하지 않는다.** 정리하려면 `journey/edit` 가 `pipeline.orchestration.PlanInputAssembler` 를 import 해야 하고 AC-ED-D4 허용 목록에 한 줄을 더해야 한다(7.2 "의도된 변경 가능성" ①). 새 패키지의 재계획 코드는 공개 상수를 직접 쓴다.

### 2.5 엔진 `lockedItems` 처리 (pipeline/engine, 추가만)

**불변 보장 방법(기존 결과가 바뀌지 않는다):**

1. `plan()` 은 시작에서 **유효 고정 슬롯** `fixed = lockedItems 중 departure ≤ startTime` 을 구하고, `fixed.isEmpty()` 이면 **기존 코드 경로를 그대로 탄다**(분기). `lockedItems` 가 `null`·`[]`·무효 슬롯뿐이면 결과가 지금과 `equals` 다(ENG-LK-01).
2. 기존 `MealPlanner.insertMeals` 5인자 메서드는 새 6인자 오버로드에 `List.of()` 를 넘겨 위임한다.
3. `JourneySequencer`·`ConstraintFitter`·`TimeslotAssigner`·`StaminaPolicy`·`StayTimePolicy` 는 **수정하지 않는다**(제한값 객체만 바꿔 넘긴다).
4. 기존 엔진 테스트 전부가 수정 없이 통과해야 한다. 특히 AC-L1(`lockedItems` 슬롯 1개 → 결과 `equals`)은 그 슬롯의 `departure`(START+1h)가 `startTime`(START)보다 늦어 **무효 슬롯으로 무시되므로** 그대로 통과한다. AC-L2(`walkLevel`·`transport` 등을 바꿔도 `equals`)도 유지된다 — 엔진은 `walkLevel` 을 읽지 않는다.

**알고리즘(결정적, 순수):**

```
plan(input, matrix):
  limit  = staminaPolicy.limitOf(input.staminaLevel())
  fixed  = [s in input.lockedItems : !s.departure().isAfter(input.startTime())]   # 입력 순서 보존
  if fixed.isEmpty():
      기존 경로 그대로:
        rankings = rank(score(input.candidates())); selected = selectRanked(origin, rankings, matrix, limit.maxLegTravelMin())
        fitted = fit(input, selected, matrix, limit); return insertMeals(input, rankings, fitted, matrix, limit).timeline()
  # --- 고정 구간이 있을 때 ---
  fixedKeys  = { (s.placeType, s.placeRefId) : s in fixed }
  pool       = input.candidates − { c : (c.placeType, c.placeRefId) ∈ fixedKeys }          # (1) 점수화 전에 제외 → weightOf 호출 대상에서도 빠진다
  rankings   = rank(score(pool))                                                          # 식사 삽입용 FOOD 순위 포함(고정 FOOD 가 있어도 유지)
  coveredCat = { s.category : s in fixed }
  frame      = rankings − { r : r.category ∈ coveredCat }                                 # (2) 카테고리 틀에서 건너뛴다
  fixedTourMin = Σ s.stayMin  +  Σ s_i.travelToNextMin (i = 0..n-2, null 제외)            # (4) 고정 슬롯 사이 이동만. 마지막 고정 슬롯의 값은 연결 구간이라 제외
  planLimit  = StaminaLimit(limit.maxLegTravelMin, max(0, limit.maxTourMin − fixedTourMin))
  selected   = selectRanked(input.origin, frame, matrix, planLimit.maxLegTravelMin)       # origin = 현재 위치(첫 방문은 출발 구간 상한 없음)
  fitted     = fit(input, selected, matrix, planLimit)                                    # 체류 축소는 새 슬롯에만, 마감 판정은 input.endTime
  return mealPlanner.insertMeals(input, rankings, fitted, matrix, planLimit, fixed).timeline()   # (3) 고정 FOOD 가 창과 겹치면 그 창은 걸린 것으로 본다
```

- **(3) 식사 창:** `MealPlanner.insertFor` 의 첫 검사 `validator.coversMeal(plan.timeline(), …)` 에 `|| fixed 중 category==FOOD 인 슬롯이 ConstraintValidator.overlapsWindow(slot, window.start, window.end)` 를 더한다. 창 판정(`isApplicable`)과 삽입 로직은 그대로다. 고정 FOOD 가 점심 창을 덮어도 저녁 창은 새 구간에서 삽입될 수 있다(기존 "창마다 한 번" 규칙).
- **(5) 출력:** `TimelineDto` 에는 고정 슬롯을 **돌려주지 않는다**. `slots` 는 새로 계획한 슬롯뿐이고 `seqNo` 는 1부터다(호출자가 `frozenCount` 를 더한다). `departure`=`startTime`, `originTravelMin`=현재 위치→첫 슬롯, `returnArrival`=마지막 새 슬롯 출발 + 귀가 이동.
- **단순화(근거):** 연속 이동 상한(`maxLegTravelMin`)은 "연결 항목 → 새 첫 항목" 구간에 적용하지 않는다(엔진이 연결 항목의 위치를 모르고 첫 방문 구간은 원래도 상한 대상이 아니다). 총 탐방 상한에서 연결 구간 이동은 빼지 않는다(소폭 허용 오차). 두 가지는 `JourneyEngine규칙.md` 4장 "알려진 한계"에 기록한다.
- **소스 제약(기존 테스트 `EngineDependencyRulesTest` 가 지킨다):** 새 파일 0개(소스 16개 유지), 하위 디렉터리 금지, `org.springframework` import 금지, `pipeline.port` import 는 `RatingWeightProvider` 하나뿐, 금지 문자열 `HashMap`·`HashSet`·`groupingBy`·`parallelStream`·`Random`·`now(`·`ZoneId`·`Clock` — **`LinkedHashSet` 도 `HashSet` 부분 문자열이라 금지**이므로 `Set.copyOf`·`List` 만 쓴다. `JourneyEngine` 의 public 메서드는 `plan` 하나(AC-CP2), `RatingWeightProvider` 호출은 후보당 1회(점수화되는 후보만).
- `JourneySequencer.select` 는 호출처 없는 코드이며 이번에도 지우지 않는다(`selectRanked` 로 충분, 재사용 불필요).

**규칙 ID 제안(`JourneyEngine규칙.md` 갱신용, 7.8 #6):**

| 규칙 ID | 내용 | 대응 AC |
|---|---|---|
| ENG-LK-01 | 유효 고정 슬롯이 없으면(`null`·`[]`·전부 무효) 결과는 `lockedItems` 미지정과 `equals` | AC-RP-L1 |
| ENG-LK-02 | 고정 슬롯과 같은 `(placeType, placeRefId)` 후보는 점수화 전에 제외한다(`weightOf` 미호출) | AC-RP-L2 |
| ENG-LK-03 | 고정 슬롯이 채운 카테고리는 카테고리 틀(선택·보정)에서 건너뛴다. 식사 삽입용 FOOD 순위는 유지 | AC-RP-L3 |
| ENG-LK-04 | 고정 FOOD 슬롯이 식사 창과 겹치면 그 창에 FOOD 를 삽입하지 않는다 | AC-RP-L4 |
| ENG-LK-05 | 총 탐방 상한에서 고정 슬롯의 체류 합 + 고정 슬롯 사이 이동 합을 뺀다(0 미만은 0). 연속 이동 상한 불변 | AC-RP-L5 |
| ENG-LK-06 | 출력은 새 슬롯만, `seqNo` 1부터, 시작은 `origin`·`startTime` | AC-RP-L6 |
| ENG-LK-07 | 결정론: 같은 입력 → `equals`, `lockedItems` 의 순서는 결과에 영향이 없다 | AC-RP-L7 |
| ENG-LK-08 | `departure ≤ startTime` 인 슬롯만 고정으로 인정한다(경계: 같으면 유효, 1분 늦으면 무효) | AC-RP-L8 |

### 2.6 재계산 알고리즘 — `ReplanPlanner.plan` 과 오케스트레이션 흐름

**오케스트레이터(`ReplanOrchestrator`) 흐름** — 제안과 확정은 4단계까지 같다:

| 단계 | 제안 `propose` | 확정 `confirm` | 트랜잭션 |
|---|---|---|---|
| 0 | `ReplanRequestValidator.validateShape` (교차 필드) | 같음 | 없음 |
| 1 | `JourneyEditService.loadEditable` (404 → 403 → 409) | 같음 | readOnly(서비스 자체) |
| 2 | 시각·날짜 검증(`validateWindow`), 세션 조회(`getOwnedSession`, 없으면 404), 사용자 프로필 → `staminaLevel`(`UserProfileService.get(userId)`, 없으면 null) | 같음 | 서비스 자체 |
| 3 | 코드 결정: `explicitCodes` 가 비어 있고 텍스트가 있을 때만 `interpretReplan(text)` 1회, 아니면 0회. 정규화(중복 제거·선언 순서). `UNAVAILABLE` 제거 후 비면 400 | 같음 | **없음**(LLM) |
| 4 | `ReplanPlanner.plan(context)` → 후보 검색 1회·이동시간 1회·엔진 1회 | 같음 | **없음**(외부 호출) |
| 5 | 응답 조립(`ReplanProposalResponseDto`). 끝 | `JourneyEditService.commit(journeyId, plan.commit())` | **쓰기**(잠금 → 소유권 → 종료 → 지문 → 변경 → 이력 → 이벤트) |
| 6 | | 커밋 후 Step E 후속(2.12) | 비동기 |

**`ReplanPlanner.plan` 의사코드(제안=확정, 같은 입력 → 같은 출력):**

```
plan(ctx):
  journey = ctx.base.journey ; stored = journey.items (seqNo 오름차순)
  requireReplannable(journey)                 # timing·origin·returnArrival 이 null 이 아니고 항목 arrival/departure 가 모두 non-null 아니면 400 MSG_NO_TIMING
  frozenCount = (마지막 completed 항목 인덱스 + 1) 또는 0 ; frozen = stored[0 .. frozenCount)
  start        = ctx.currentTime.atZoneSameInstant(Asia/Seoul).toOffsetDateTime()
  availableEnd = date(journey.timing.departureTime, Asia/Seoul) + (session.availableTimeEnd ?? PlanInputAssembler.DEFAULT_END)
  returnPoint  = journey.origin.point

  # 1. 입력 조립 (PlanInputAssembler.assemble 은 쓰지 않는다: 지오코딩·창 계산을 부르기 때문)
  frozenKeys = {(placeType, placeRefId) of frozen}                     # 완료·건너뜀 모두 제외
  pool       = candidateSearch.search(ctx.session).candidates − frozenKeys    # 포트 1회, 입력 순서 보존
  base = PlanInputDto(candidates=pool, origin=ctx.currentPoint, startTime=start, endTime=availableEnd,
                      returnPoint=returnPoint,
                      restMin=restMinOf(session.restLevel)             # BASIC→BASIC_REST_MIN, OFTEN→OFTEN_REST_MIN, null→null
                      transport=journey.transport ?? PRIVATE_CAR,
                      walkLevel=session.maxWalkLevel ?? NORMAL,
                      staminaLevel=ctx.staminaOrNull, companion=session.companion,
                      lockedItems=frozen.map(toTimelineSlot))          # stayMin = durationMin ?? 0
  input = ReplanIntentResolver.resolve(ctx.codes, base)
  if input.candidates.isEmpty(): 400 NO_CANDIDATE_MESSAGE

  # 2. 이동시간 (포트 1회, 트랜잭션 밖)
  aux = []
  if frozenCount > 0:                aux += candidateOf(frozen.last)   # 연결 구간: frozen.last → 새 첫 항목
  if returnPoint != currentPoint:    aux += candidateOf(returnPoint)   # 귀가 구간: 후보 → 귀가지 (sentinel: LOCAL_POI:0 "귀가지")
  matrix = travelTimeService.buildMatrix(ctx.currentPoint, input.candidates + aux, input.transport)

  # 3. 엔진
  timeline = journeyEngine.plan(input, matrix)
  if timeline.slots.isEmpty(): 400 MSG_NO_FIT

  # 4. 연결 + 조립
  newItems  = timeline.slots.map(s -> item(seqNo = frozenCount + s.seqNo, itemId = null, addedVia = REPLAN, completed = false, recommendReason = null, …))
  boundary  = frozenCount > 0 ? frozen.last with travel = min(matrix.get(frozen.last.point, newItems[0].point).durationMin,
                                                              minutes(newItems[0].arrival − frozen.last.departure)),
                                 estimated = that leg.estimated : none
  afterItems = frozen[0..frozenCount-1) + (boundary or none) + newItems
  afterTiming = JourneyTimingDto(
        departureTime  = frozenCount == 0 ? start : stored.timing.departureTime,
        originTravel   = frozenCount == 0 ? (timeline.originTravelMin, estimated) : stored,
        returnTravel   = (timeline.returnTravelMin, estimated),
        returnArrival  = timeline.returnArrival)
  commit = EditCommit(ctx.base.fingerprint(), REPLAN, afterItems.toCommitItems(keptItemId = frozen ids / null),
                      afterTiming.originTravelMin, afterTiming.originTravelEstimated, afterTiming.returnTravelMin,
                      afterTiming.returnTravelEstimated, firstChangedIndex = frozenCount, removedByRemoveOp = [],
                      reasonCodes = ctx.codes, reasonText = ctx.reasonTextOrNull,
                      departureTime = frozenCount == 0 ? start : null)
  return ReplanPlan(stored, afterItems, stored.timing, afterTiming, ctx.codes, ReplanReasonText.of(ctx.codes), commit)
```

- **서버 시계(`Clock`)는 쓰지 않는다.** 계산에 쓰는 시각은 요청의 `currentTime` 뿐이다.
- **`PlanInputAssembler.assemble` 을 쓰지 않는 이유:** `assemble` 은 출발지 지오코딩(외부 호출)과 `window` 를 요구하고, 재계획은 `origin`·`startTime`·`endTime`·`returnPoint`·`lockedItems` 를 모두 덮어쓴다. 오케스트레이션 변경 금지이므로 오버로드(orchestration.handoff 7.5 #4 제안)도 만들지 않는다. 기본값 규칙(`walkLevel`=세션 ?? NORMAL, `transport`, `restMin` 매핑)은 같다.
- **체력 수준:** 생성 때와 같이 사용자 프로필의 `staminaLevel`(없으면 null → 엔진이 NORMAL 로 처리, ADR-0043)을 쓴다. `user.service.UserProfileService.get` 을 읽기 전용으로 부른다(저장소를 직접 import 하지 않는다).

### 2.7 동결 구간·연결 규칙·헤더 처리·`currentTime` 검증

**동결 구간 정의(ADR-0063 재사용):** `frozenCount = (마지막 completed 항목의 인덱스) + 1`, 완료 항목이 없으면 0. 완료 표시가 없는 앞쪽 항목(건너뜀)도 동결되고 장소 제외 대상이다. 완료 해제(EDT-07)로 접두 구간이 줄어들 수 있다.

**`currentTime` 검증(순서대로, LLM·포트 호출 전):**

| 규칙 | 조건 | 오류 |
|---|---|---|
| V-1 | `currentTime`(Seoul)의 날짜 ≠ `journey.timing.departureTime`(Seoul)의 날짜 | 400 `MSG_OTHER_DATE` |
| V-2 | `frozenCount > 0` 이고 `currentTime < frozen.last.departureTime`(같으면 허용) | 400 `MSG_BEFORE_FROZEN` |
| V-3 | `currentTime ≥ availableEnd` | 오류 아님 — 엔진이 빈 타임라인을 돌려 ⑫ 400 `MSG_NO_FIT` |

- V-1 은 "출발 전날 밤에 재계획" 같은 입력이 `endTime`(그날 18:00)보다 늦은 시작을 만들어 항상 마감 초과가 되는 것을 설명 가능한 메시지로 바꾼다. 하루 일정만 만들어지므로(`JourneyAssembler`) 다일 일정은 고려하지 않는다.

**연결 규칙(R):**

| # | 규칙 |
|---|---|
| R-1 | 동결 항목의 `itemId`·`seqNo`·`arrivalTime`·`departureTime`·`durationMin`·장소·`completed`·`addedVia`·`recommendReason` 은 **바꾸지 않는다**(`JourneyEditService.rewriteItems` 가 동일 값은 UPDATE 를 내지 않는다). |
| R-2 | **연결 항목**(`frozen.last`)의 `travelTimeToNextMin`·`travelEstimated` 만 갱신한다: `travelTimeToNextMin = min(leg(frozen.last → 새 첫 항목), arrival(새 첫) − departure(frozen.last))`, `travelEstimated = leg.estimated`. 시각은 그대로 두고 `JourneyItem.schedule` 에 같은 `arrival`·`departure` 를 넘긴다. |
| R-3 | 새 구간은 `startTime = currentTime`, `origin = 현재 위치` 에서 시작한다. 새 첫 항목 도착 = `currentTime + leg(현재 위치 → 새 첫)`. 새 구간 안의 인접 쌍은 `arrival(n+1) − departure(n) − travelTimeToNextMin(n) == restMin`(조정 후), 첫 새 항목 앞·귀가 구간 앞에는 휴식이 없다(`TimeslotAssigner` 규칙 그대로). |
| R-4 | **연결 지점의 gap 해석:** `arrival(새 첫) − departure(frozen.last) − travelTimeToNextMin(frozen.last)` 는 휴식이 아니라 "현재 시각까지의 대기·지연 + (현재 위치와 연결 항목 위치의 차이)" 이다. 클램프(R-2) 덕분에 **항상 0 이상**이다. 화면은 이 간격을 휴식으로 표기하지 않는다(7.5 #1, 계약 JSON `description` 에 명시). |
| R-5 | 새 구간이 비면(`MSG_NO_FIT`) 동결 항목이 있어도 400 이다. 남은 일정을 전부 지우는 것은 재계획이 아니라 EDT-02 REMOVE 로 한다. |
| R-6 | `returnPoint = journey.origin.point`. `returnArrival = 마지막 새 항목 출발 + returnTravelMin` 이 응답 `timing.returnArrivalTime` 과 같다(`JourneyResponseDto` 가 파생 계산). 엔진 `endTime`(= availableEnd) 이하임이 보장된다. |

**헤더(Journey) 처리 — `recordDeparture` 호출 의미와 결정:**

`Journey.recordDeparture(originName, origin, departureTime, originTravelMin, originTravelEstimated, returnTravelMin, returnTravelEstimated)` 는 출발지 이름·좌표, **그 날의 출발 시각**, 출발지→첫 장소 이동, 마지막 장소→귀가 이동을 헤더에 기록한다. `commit` 은 지금 `recordDeparture(journey.getOriginName(), journey.getOrigin(), journey.getDepartureTime(), commit.originTravelMin(), …, commit.returnTravelMin(), …)` 로 이름·좌표·출발 시각을 그대로 넘기고 이동값만 바꾼다. 재계획의 결정:

| 항목 | 동결 구간 있음(`frozenCount>0`) | 전체 재계획(`frozenCount==0`) |
|---|---|---|
| `originName`, `origin`(좌표) | 불변 | **불변** — `origin` 은 귀가지를 겸하고(`EditPlanner` 도 `journey.origin` 을 귀가지로 쓴다) 별도 귀가지 컬럼이 없으므로 현재 위치로 덮어쓰면 귀가지가 바뀐다 |
| `departureTime` | 불변(첫 항목이 동결) | **`currentTime`(+09:00)로 갱신** — 이후 첫 항목을 바꾸는 EDT-02 가 `departureTime` 을 앵커로 쓰므로, 옛 출발 시각이 남으면 새 구간이 과거 시각으로 다시 배정된다 |
| `originTravelMin/Estimated` | 불변 | 엔진의 현재 위치 → 새 첫 항목 값 |
| `returnTravelMin/Estimated` | 엔진의 마지막 새 항목 → 귀가지 값 | 같음 |
| `journey.transport` | 불변 | 불변 — `PREFER_TRANSIT` 는 이 계산의 조정값이고 영속하지 않는다(7.4 #6) |
| `status`·`title`·`memo`·`startDate`·`region`·`durationType` | 불변 | 불변 |

- 이 결정에 필요해서 `EditCommit.departureTime` 구성요소를 더했다. `commit` 은 `commit.departureTime() != null ? commit.departureTime() : journey.getDepartureTime()` 를 넘긴다(edit 는 항상 null → 기존 동작).
- **알려진 한계(7.4 #3):** 전체 재계획 후 `originTravelMin` 은 "현재 위치 → 첫 항목" 이고 `origin` 좌표는 기존 출발지다. 이후 첫 항목을 바꾸는 편집은 출발지 기준으로 다시 계산한다. 동결 구간이 있는 경우 연결 항목 직후 첫 항목을 바꾸는 편집은 마지막 동결 항목 출발 시각을 앵커로 다시 배정하므로 대기 간격이 사라져 새 시각이 `currentTime` 보다 이를 수 있다(`EditPlanner` 앵커 규칙, 변경 금지 영역).

### 2.8 `ReplanIntentResolver` 규칙

`static PlanInputDto resolve(List<ReplanReason> codes, PlanInputDto base)` — 입력을 바꾸지 않고 새 `PlanInputDto` 를 만든다. 코드는 정규화된 집합으로 다루므로 **입력 순서·중복과 무관**하다. 적용 순서는 아래 표의 번호(필터는 REDUCE_WALK → WEATHER).

| 코드 | 조정 | "현재" 값의 출처 | 효과가 나는 경로 |
|---|---|---|---|
| `REDUCE_WALK` | `walkLevel` 을 한 단계 낮춘다(`HARD→NORMAL→EASY`, `EASY` 는 그대로). **후보를 `lowered.allowedDifficulties()` 로 거른다**(`difficulty == null` 인 후보는 통과) | `base.walkLevel`(= 세션 `maxWalkLevel` ?? NORMAL) | 엔진은 `walkLevel` 을 읽지 않으므로 **후보 필터가 유일한 경로**(2.9) |
| `ADD_REST` | `restMin = max(base.restMin ?? 0, OFTEN_REST_MIN(30))` | `base.restMin`(세션 `restLevel` 매핑, 없으면 null→0) | 엔진 `TimeslotAssigner` 가 인접 방문 사이에 `restMin` 간격 |
| `PREFER_TRANSIT` | `transport = PUBLIC_TRANSPORT` | `base.transport` | `TravelTimeService.buildMatrix(…, transport)` 인자 → 이동시간이 달라짐(엔진 자체는 `transport` 를 읽지 않는다, 기존 AC-L2) |
| `DELAY` | **추가 조정 없음** — 모든 재계획이 이미 `startTime = currentTime`, `origin = 현재 위치` | - | `startTime` 이 저장된 일정보다 늦어 새 구간 시각이 달라진다 |
| `WEATHER` | **실내 우선(임시 규칙)**: 카테고리 `TRAIL`·`SIGHTSEEING` 후보 제외. 결과가 0건이면 **제외하지 않고** 필터 적용 전 목록을 유지한다 | - | 후보 풀 변경 |
| `UNAVAILABLE` | 조정 없음(상위에서 400 으로 거절됨. resolver 에 도달하면 무시) | - | - |

- **WEATHER 규칙은 ④와 합의 전 임시안**이다. `PlaceCandidateDto` 에 실내 여부가 없어 카테고리로 근사한다(7.3 B7, 7.5 #4). 서버는 날씨를 자동 판단하지 않고 요청에 `WEATHER` 가 담겨 온 경우만 적용한다.
- **필터 결과 0건:** REDUCE_WALK 로 후보가 0건이면 폴백 없이 0건(→ ⑩ 400). WEATHER 폴백은 "WEATHER 적용 전(= REDUCE_WALK 적용 후) 목록"으로 돌아간다.
- **누적되지 않는다:** `walkLevel` 기준은 세션 값이므로 REDUCE_WALK 를 연속 두 번 보내도 두 번째가 `EASY` 의 다음 단계가 되지 않는다(각 요청이 세션 기준 한 단계).
- 후보 순서는 입력 순서를 보존한다(엔진 타이브레이크가 입력 순서에 의존).

### 2.9 REDUCE_WALK 실효성 분석 (코드 확인)

**질문:** 엔진이 `walkLevel` 을 읽지 않는 구조에서 REDUCE_WALK 가 결과를 실제로 바꿀 수 있는가?

**사실(코드):**

| # | 사실 | 위치 |
|---|---|---|
| 1 | `JourneyEngine.plan` 은 `staminaLevel`(체력 상한)·`candidates`·`origin`·`startTime`·`endTime`·`returnPoint`·`restMin`·`matrix` 만 읽는다. `walkLevel`·`transport`·`companion` 은 사용처가 없다. | `JourneyEngine.java` 52~61행, 기존 `JourneyEngineContractTest` AC-L2 |
| 2 | `PlanInputAssembler` 는 세션 `maxWalkLevel` 을 그대로 `PlanInputDto.walkLevel` 에 넘기기만 한다. | `PlanInputAssembler.java` 67행 |
| 3 | 보행 수준의 실제 소비는 Step B(`CandidateSearch`, ③)의 난이도 필터이며 그 기준 함수가 `WalkLevel.allowedDifficulties()` 다("보행 선호 이하의 난이도만 허용"). | `WalkLevel.java`, `CandidateSearch.java` 계약 주석 |
| 4 | `PlaceCandidateDto` 는 `Difficulty difficulty`(nullable)를 가진다. 코스(`PARK_COURSE`)는 값이 있고 POI 는 null 이다. | `PlaceCandidateDto.java`, `FakePlaceData.java` |
| 5 | 엔진은 카테고리마다 상위 3곳 풀에서 최근접 1곳을 고른다(`rank` → `selectRanked` → `nearestWithinCap`). 후보를 제거하면 풀이 바뀌어 선택이 달라지거나 그 카테고리가 사라진다. | `JourneySequencer.java` 34~103행 |
| 6 | Fake 데이터: `NAEJANGSAN_TRAIL` 은 `EASY`, `DEOGYUSAN_TRAIL` 은 `NORMAL`. `FakeCandidateSearch` 는 세션 보행 수준으로 거르지 않고 권역 후보 3곳을 그대로 준다. | `FakePlaceData.java` 23·38행, `FakeCandidateSearch.java` |

**결론:** `walkLevel` 값 자체는 결과를 바꾸지 못하지만, `ReplanIntentResolver` 가 낮춘 `walkLevel` 의 `allowedDifficulties()` 로 **후보를 거르면** 결과가 실제로 바뀐다. ③이 쓰는 기준과 같은 함수를 재사용하므로 의미가 어긋나지 않는다. 포트(`CandidateSearch` 는 `SessionCondition` 을 받는다)와 엔티티를 바꾸지 않고 `PlanInputDto.candidates` 와 반환 후보의 순수 함수 필터로만 구현된다. **정지 조건 아님.**

**바뀌지 않는 정상 케이스(오류가 아니다):**
- 세션 보행 수준이 `EASY` 면 낮출 단계가 없고 ③이 이미 `EASY` 만 돌려주므로 결과가 사유 없는 재계획과 같다(`AC-RP-U1c`).
- 선택된 후보와 선택 풀(상위 3곳)에 조정 수준을 넘는 난이도가 없으면 결과가 같다.

**증명 시나리오(`AC-RP-U1`):**
1. **교체:** 세션 `maxWalkLevel=NORMAL`, TRAIL 후보 2곳 — `T_N`(`NORMAL`, 점수 높음·가까움)과 `T_E`(`EASY`) + FOOD·SIGHTSEEING 각 1곳. 기준선(사유 `DELAY` 단독)의 새 구간 TRAIL 은 `T_N`. `REDUCE_WALK` 의 TRAIL 은 `T_E` 이고 `after.items` 가 기준선과 다르다. 선택된 모든 코스의 난이도가 `EASY` 이하임을 스텁 후보 표로 확인한다.
2. **제거:** TRAIL 후보가 `T_N`(`NORMAL`)뿐이면 `REDUCE_WALK` 결과에서 TRAIL 슬롯이 사라져 슬롯 수가 줄어든다. Fake 권역 `DEOGYUSAN`(NORMAL 코스)으로 재현할 수 있다.
3. **무변화:** 세션 `EASY` 또는 Fake 권역 `NAEJANGSAN`(EASY 코스) → 기준선과 `equals`(`AC-RP-U1c`).

**대안(채택하지 않음, 7.4 #7):** 세션이 `EASY` 일 때도 효과를 내려면 REDUCE_WALK 가 `staminaLevel` 을 한 단계 낮춰 `maxTourMin`·`maxLegTravelMin` 을 줄이는 방법이 있다. 체력은 사용자 프로필 속성이라 의미가 다르고 지시의 기본안(난이도 필터)과 다르므로 팀 확인 전에는 넣지 않는다.

### 2.10 변경 이유 문장(`reasonText`, LLM 미호출)

코드값 템플릿이며 정규화된 코드를 `ReplanReason` 선언 순서로 한 문장씩 공백 한 칸으로 이어 붙인다. 문장은 `ReplanReasonText` 한 곳에만 둔다(규범 문자열, 테스트는 정확히 비교).

| 코드 | 문장 |
|---|---|
| `REDUCE_WALK` | `걷는 거리를 줄이도록 쉬운 코스 위주로 바꿨어요.` |
| `ADD_REST` | `휴식 시간을 넉넉히 넣었어요.` |
| `PREFER_TRANSIT` | `대중교통으로 이동하는 기준으로 다시 계산했어요.` |
| `DELAY` | `현재 시각부터 남은 일정을 다시 짰어요.` |
| `WEATHER` | `날씨를 고려해 실내 위주로 바꿨어요.` |

- 응답 `ReplanProposalResponseDto.reasonText` 는 이 템플릿 문장이다. **요청의 `reasonText`(사용자 자유 텍스트)와 다른 값**이므로 화면 문구에 주의한다(7.5 #1). 자유 텍스트 원문은 `journey_edit_log.reason_text` 에만 저장한다(확정 때).

### 2.11 확정(`commit`) 처리 · 이력

`JourneyEditService.commit` 은 재사용·확장한다(행 잠금 → 소유권 → 종료 거절 → 지문 검증 → 변경 → 편집 이력 → 이벤트, 같은 트랜잭션). 달라지는 곳은 3줄이다.

| 항목 | edit(기존) | replan |
|---|---|---|
| `JourneyEditLog.of(journey, editType, reasonText, reasonCodes, before, after)` | `reasonText`·`reasonCodes` 에 `null, null` | `commit.reasonText()`, `JourneyEditRecords.reasonCodesOf(commit.reasonCodes())`(비면 null) |
| `recordDeparture` 의 출발 시각 | `journey.getDepartureTime()` | `commit.departureTime() != null ? commit.departureTime() : journey.getDepartureTime()` |
| `recordRemovals` | REMOVE 연산마다 `journey_item_removed` | `removedByRemoveOp` 가 빈 목록이라 **0행** |

**journey_edit_log (확정마다 정확히 1행):**

| 컬럼 | 값 |
|---|---|
| `journey_id` | 대상 Journey |
| `edit_type` | `replan` |
| `reason_text` | 요청의 `reasonText`(trim, 최대 500자). 없으면 NULL. **변경 이유 템플릿 문장이 아니라 사용자 입력 원문**(DB 설계서: "M-3 에서 사용자가 입력한 자유 텍스트 원문") |
| `reason_codes` | 해석된 사유 코드의 상수 이름을 콤마로(예 `REDUCE_WALK,ADD_REST`, 선언 순서). 코드 없이 텍스트만 보낸 확정이라도 해석 결과가 저장된다 |
| `before_snapshot` / `after_snapshot` | `JourneyEditRecords.snapshotOf(journey, firstChangedIndex = frozenCount)` — 영향 구간(`fromSeqNo = frozenCount + 1`, 그 번호부터의 항목)과 헤더 값. 항목에 `lat`·`lng` 포함, 현재 위치·메모·이유 본문은 넣지 않는다. 전체 재계획이면 `fromSeqNo=1` 이고 헤더의 `departureTime` 이 before/after 에서 다르다 |

**event_log:** 재계획은 새 행을 만들지 않는다. 남은 구간 교체로 사라진 행에 대해 `journey_item_removed` 를 남기지 **않는다**(REMOVE 연산이 아니다). `llm_call`(Step A')은 ③ 데코레이터 소관이다. 클라이언트 행동 이벤트 `replan_requested`(09 시트)는 FE→EVT-01 이며 서버가 기록하지 않는다.

- **새 행/삭제:** `rewriteItems` 가 동결 항목(유지 id)은 그대로 두고 나머지 old 행을 `removeItem`(orphanRemoval → DELETE), 새 슬롯을 `JourneyItem.create(…, REPLAN)` 로 INSERT 한다. `uq_journey_item_seq` 는 DEFERRABLE INITIALLY DEFERRED 라 같은 `seqNo` 의 삭제·삽입이 커밋 시점에 검사된다(REPLACE 와 같은 상황). 삭제된 항목의 사진은 `journey_item_id` 가 NULL 이 된다(ON DELETE SET NULL).
- **동시 변경:** 읽기~쓰기 사이에 다른 편집·완료 토글이 커밋되면 지문이 달라 409 `EDIT_CONFLICT`, DB 변경·이력 0.
- **`updated_at`:** `@DynamicUpdate` + 트리거. 확정은 `reason_status` 가 PENDING 으로 바뀌므로 헤더가 갱신된다. 제안은 어떤 행도 쓰지 않아 `updated_at` 이 변하지 않는다.

### 2.12 Step E 후속 (새 항목만)

edit 슬라이스의 장치를 **그대로 재사용**하며 새 파일·새 어노테이션이 없다.

| 장치 | 재사용 방식 |
|---|---|
| 대상 계산 | `JourneyEditService.regenerationTargets` — 새 행 전부 + (확정 전 `reasonStatus ≠ DONE` 이면) 이유가 NULL 인 유지 행. **동결 항목의 `recommendReason` 은 보존**된다 |
| 상태 | 대상이 있으면(재계획은 항상 새 행 ≥ 1) `Journey.restartReasonGeneration()` → PENDING. 응답 `reasonStatus=PENDING`, 동결 항목은 이유가 값을 가진 채 PENDING(7.2 edit #10 과 같다) |
| 이벤트 | `JourneyEditedEvent(journeyId, userId, sessionId, revision=edit_log.log_id, snapshot=확정 응답, targetItemIds)` 를 `commit` 안에서 발행, `JourneyCreatedEventListener.onJourneyEdited`(AFTER_COMMIT)가 `ReasonGenerationRunner.noteEditRevision` → `runEdited`(`@Async(STEP_E_EXECUTOR)`) 제출 |
| 호출 | `ReasonGeneration.generate(전체 슬롯 TimelineDto, 빈 후보)` **1회**(동결 슬롯 포함, 문맥용). 결과 중 대상 itemId 만 `applyEditedReasons` 로 저장. 포트 시그니처 불변 |
| 경합 | 생성 직후 Step E(seqNo 키)는 `hasEditLog` 가드로 무시, 같은 Journey 의 이전 편집 실행은 최신 편집 우선으로 폐기 |
| 실패 | 어떤 실패(포트 예외·타임아웃·실행기 포화·저장 실패)도 `failEditedReasons`(REQUIRES_NEW, event_log 1행)로만 기록하고 EDT-06 은 200 |

- `JourneyEditedEvent` 의 구성요소(UUID, String, String, long, JourneyResponseDto, Set)와 `journey/event` 소스 2개, `@Async`·`@TransactionalEventListener` 의 파일 수가 모두 그대로라 AC-JR-D2·D6·D8, `EditDependencyRulesTest` 의 D5~D8 은 **수정 없이** 통과한다.

### 2.13 로깅 · 지표

- SLF4J. 제안: INFO `journey.replan.proposed journeyId={} codes={} source={explicit|interpreted} frozen={} items={} llmCalls={} elapsedMs={}`. 확정: INFO `journey.replan.confirmed journeyId={} codes={} frozen={} items={} targets={} elapsedMs={}`. 충돌은 기존 WARN `journey.edit.conflict`.
- 응답시간 측정: `elapsedMs` 로 제안·확정 각각 기록(10초 목표, Fake 포트에서 @Timeout 으로 검증, 실제 포트 실측은 9주차).
- **어떤 로그에도** 현재 위치(`currentLat/Lng`)·`reasonText` 원문·출발지 좌표·메모·추천 이유 본문·예외 메시지·`userId`/`sessionId` 를 남기지 않는다.

---

## 3. ERD / 스키마

**변경 없음.** Flyway 신규 마이그레이션 **없음**(V30~V39 미사용). 근거(DDL 대조):

| 필요한 것 | 이미 있는 것 |
|---|---|
| 재계획 이력 | `journey_edit_log(edit_type CHECK 'manual_edit'/'replan'/'local_add', reason_text TEXT, reason_codes TEXT, before_snapshot JSONB, after_snapshot JSONB)` + `idx_journey_edit_log_journey_id`(`hasEditLog` 가드 쿼리도 이 인덱스) |
| 새 행 출처 | `journey_item.added_via CHECK ('initial','local_add','edit','replan')` |
| 남은 구간 삭제·재번호 | `uq_journey_item_seq UNIQUE(journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED`, `journey ─1:N→ journey_item (orphanRemoval)` |
| 사진 매칭 해제 | `photo.journey_item_id … ON DELETE SET NULL` |
| 이유 상태 | `journey.reason_status CHECK ('PENDING','DONE','FAILED')` |
| 출발 시각 갱신 | `journey.departure_time TIMESTAMPTZ`(기존 컬럼) |

- **쓰기 컬럼:** `journey`(`departure_time`(전체 재계획만), `origin_travel_*`, `return_travel_*`, `reason_status`), `journey_item`(INSERT/DELETE, 연결 항목 `travel_time_to_next_min`·`travel_estimated`), `journey_edit_log` 1행. `event_log` 쓰기 없음(Step E 실패 시 `reason_generation_failed` 만).
- **`reason_codes` 길이:** 상수 이름 6개를 콤마로 이어도 100자 미만이며 `TEXT` 라 제한 없음. **`reason_text`** 는 요청 단계에서 500자로 제한한다(DB 설계서 "최대 500자 권장").
- **`LocalTime` 컬럼·`hibernate.jdbc.time_zone=UTC`:** 이 슬라이스는 `LocalTime` 컬럼을 쓰지 않는다(시각은 `TIMESTAMPTZ`). 응답은 DTO 변환에서 `+09:00` 으로 맞춘다.

## 4. Repository 요구사항

변경 없음. 새 JPQL·메서드 없음.

- `JourneyRepository.findWithItemsByJourneyId(UUID)`(기존) — `loadEditable`. 항목 수와 무관하게 쿼리 1회.
- `JourneyRepository.lockByJourneyId(UUID)`(기존, edit) — `commit` 첫 줄. `hasEditLog(UUID)`(기존) — Step E 가드.
- `JourneyEditLogRepository.save`(기존) — 확정당 1행.
- `SessionConditionService.getOwnedSession`(session, 읽기)·`UserProfileService.get`(user, 읽기)는 서비스 메서드로만 호출한다(`journey/replan` 에서 `.repository.`·`.entity.`(SessionCondition 한 줄 제외)·`jakarta.persistence`·`org.springframework.data`·`org.springframework.transaction` import 금지).
- 성능 요구: 제안의 DB 접근은 읽기 3회 내외(Journey 1·세션 1·프로필 1) + 포트 내부 조회(후보 검색). 확정의 SELECT 수는 항목 수와 무관(잠금 1 + 항목 1, edit 와 같다). 캐시 대상 없음(사용자별). 응답시간 10초 이내(Fake 포트), 실제 포트 실측은 9주차.

---

## 5. 보안 / 입력 검증

- **인증:** `Authorization: Bearer`(게스트·회원). 토큰 없음·만료·위조는 컨트롤러 전에 401, 서비스 미호출.
- **인가:** `JourneyEditService`(`loadEditable`, `commit`)가 `currentUserProvider.assertOwner(journey.user.userId)`. 404 → 403 순서, 소유자 NULL → 403. `commit` 이 소유권을 **다시** 확인한다. 세션은 `SessionConditionService.getOwnedSession` 으로 존재(404)·소유(403)를 확인한다(남의 세션이 붙은 Journey 는 정상적으로는 없다). 토큰의 `userId` 만 신뢰한다.
- **서버가 값을 정한다:** 클라이언트는 사유 코드·현재 위치·시각·자유 텍스트만 보낸다. 장소·시각·이동시간·체류는 모두 서버 계산이며 요청으로 받지 않는다. `targetItemId` 는 읽지 않는다.
- **입력 검증(경계):**

| 입력 | 규칙 | 위반 시 |
|---|---|---|
| path `journeyId` | UUID 형식 | 400 |
| `reasonCodes` | 원소는 `ReplanReason` 6값 중 하나, 최대 6개, `UNAVAILABLE` 포함 시 거절 | 400 |
| `reasonText` | 최대 500자, 공백뿐이면 없는 것으로 본다 | 400 |
| `reasonCodes`·`reasonText` | 정규화 후 둘 중 하나 이상 | 400 |
| `currentTime` | 필수, 오프셋 포함 ISO-8601, 일정 날짜와 같은 날(Seoul), 동결 구간 마지막 출발 이후 | 400 |
| `currentLat`·`currentLng` | 필수, -90~90 / -180~180 | 400 |
| `targetItemId` | 선택, 양수 | 400 |

- **LLM 입력 경계(Step A'):** 자유 텍스트는 사용자 입력이며 길이 500자·코드가 없을 때만·요청당 최대 1회로 제한한다. 반환값은 `ReplanReason` 허용값만 신뢰하고(null 원소 제거, `UNAVAILABLE` 제거) 그 밖의 문자열은 응답·DB 에 들어가지 않는다. 텍스트를 응답·프롬프트·로그로 되돌리지 않는다(변경 이유 문장은 코드값 템플릿).
- **개인정보:** 현재 위치(`currentLat/Lng`)는 이 요청의 계산(엔진 `origin`)에만 쓰고 **저장하지 않으며** 로그·`event_log`·스냅샷·예외 메시지에 넣지 않는다. 이동시간 값(현재 위치→첫 항목)만 헤더 `origin_travel_min` 에 남을 수 있다(전체 재계획).
- **자원 보호:** 제안·확정마다 후보 검색 1회·이동시간 1회(후보 수 + 보조 지점 ≤ 2)·엔진 1회·LLM ≤ 1회. 행 잠금은 `commit` 구간에만 짧게 잡는다(외부 호출은 잠금 전에 끝난다). 속도 제한은 미정(orchestration 7.4 #9).
- **외부 출력은 데이터:** `CandidateSearch`·`TravelTimeService`·`ConditionExtraction`·`ReasonGeneration` 결과는 신뢰하지 않는다(후보 필터·동결 제외, 코드 허용값 확인, 이유 정규화는 기존 러너 규칙).
- **민감 정보:** 오류 응답에 `userId`·토큰·스택트레이스가 없다. 행렬 구간 누락(`IllegalStateException`)은 500 `INTERNAL_ERROR` 기본 메시지(좌표 없음).

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). 번호는 **`AC-RP-{그룹}{번호}`**. 레벨: **단위**(Spring 없는 JUnit+Mockito), **WebMvc**(`@WebMvcTest(JourneyEditController.class)`), **통합**(`@SpringBootTest`+Testcontainers+`@ActiveProfiles("fake")`, `JourneyEditIntegrationSupport` 상속). 모든 AC 는 Given/When/Then 이다. "필수"는 지시서의 필수 테스트다.

### 6.0 공통 픽스처 · 테스트 지원 · 규칙

- **재사용:** `JourneyEditIntegrationSupport`·`JourneyIntegrationSupport`·`EditFixtures`(항목 N개·완료 여부·구간 이동시간 표)·`JourneyPortStubs`(`ScriptableCandidateSearch`·`ScriptableTravelTimeService`·`ScriptableReasonGeneration`·`CallLog`·`ConnectionProbe`)·`EditPortStubs`·`ScriptableTravelTimeService`(단위)·`Eventually`·`QueryCounter`·`ApiJson`·`ContractAssertions`·`JwtTestSupport`. `@Transactional` 을 테스트 클래스에 붙이지 않는다. `Clock` 빈을 덮어쓰지 않는다. 시각은 **현재 시각 기준 상대 픽스처**를 쓰되 `currentTime` 은 일정 날짜와 같은 날이어야 하므로 자정 경계에서 깨지지 않게 일정 날짜를 "오늘 09:00 KST" 로 고정하고 `currentTime` 은 그 이후 같은 날 값으로 둔다.
- **신규 지원(새 파일, 기존 테스트 수정 없음):** (a) `ScriptableConditionExtraction`(`interpretReplan` 결과·예외·호출 횟수·트랜잭션 여부 기록, `@Primary` 로 Fake 를 가리는 `ReplanPortStubs`), (b) `ReplanFixtures`(EditFixtures 확장: 동결 구간 N·새 구간 후보 표·난이도), (c) 후보 표 빌더(`TRAIL_N`·`TRAIL_E`·FOOD·SIGHTSEEING 등 난이도·점수·좌표 지정).
- **게이트 규칙:** Step E 스텁은 기본 게이트 닫힘(journey-read 6.0). 결과를 보는 테스트만 `release()`/`respondWith`/`failWith` 를 쓴다.
- **오류 단언:** `ApiJson.error(result, code)`, 메시지는 2.2·2.3 의 규범 문자열과 **정확히** 같다.
- **제안 = 확정 비교 규칙:** `after` 와 확정 응답 `items` 는 `(seqNo, placeType, placeRefId, arrivalTime, departureTime, durationMin, travelTimeToNextMin, travelEstimated, completed, addedVia)` 와 동결 항목의 `itemId`·`recommendReason` 이 같고 새 항목은 `itemId` 만 제외하고 같다. `afterTiming` 6값 == 확정 응답 `timing` 6값.

### 6.1 V. 요청 검증 — 여행자로서, 나는 잘못된 재계획 요청이 계산 전에 거절되길 원한다. (WebMvc + `ReplanRequestValidator` 단위, EDT-05·06 파라미터화)

- **AC-RP-V1 (정상) 형상 3종:** `reasonCodes` 만, `reasonText` 만, 둘 다 → 통과(WebMvc: `proposeReplan`/`confirmReplan` 이 올바른 인자로 1회 호출되고 200). 단위·WebMvc.
- **AC-RP-V2 (에러, 필수) 코드·텍스트 둘 다 없음:** `reasonCodes` null·`[]`, `reasonText` null·`""`·`"   "` 조합 → 400 `MSG_NO_REASON`, 서비스 호출 0. 단위·WebMvc.
- **AC-RP-V3 (에러, 필수) UNAVAILABLE:** `["UNAVAILABLE"]`, `["REDUCE_WALK","UNAVAILABLE"]` → 400 `MSG_UNAVAILABLE`(다른 코드와 섞여도), 서비스 호출 0. 단위·WebMvc.
- **AC-RP-V4 (에러) 허용값 밖 코드:** `"KEEP_GROUP_BUS"`·`"SWITCH_INDIVIDUAL"`·`"FOO"`·소문자 `"delay"` → 400 `INVALID_REQUEST`. WebMvc.
- **AC-RP-V5 (에러, 필수) 위도·경도:** `±90`·`±180` 경계 통과, `90.0001`·`-90.0001`·`180.0001`·`-180.0001` → 400(메시지 `currentLat: 위도는 -90 이상 90 이하여야 합니다.` 등 `"{field}: {message}"`), 누락·null → 400. WebMvc.
- **AC-RP-V6 (에러) currentTime:** 누락, 오프셋 없는 문자열, 날짜 아님, 깨진 JSON, 본문 없음 → 400. 오프셋이 `Z` 나 `+00:00` 이어도 통과. WebMvc.
- **AC-RP-V7 (에러) 길이·개수·형식:** `reasonText` 500자 통과·501자 400, `reasonCodes` 6개 통과·7개 400, `targetItemId` 0·-1 → 400, 양수 → 통과. 경로 `journeyId=abc` → 400(404·500 아님). WebMvc.
- **AC-RP-V8 (에러, 필수) 검증이 조회보다 먼저:** 없는 Journey + 잘못된 본문 → **400**(404 아님), 남의 Journey + 잘못된 본문 → **400**(403 아님), 없는 Journey + 올바른 본문 → 404. 통합 또는 WebMvc+서비스 mock.
- **AC-RP-V9 (정상) 중복·순서 정규화:** `["ADD_REST","REDUCE_WALK","ADD_REST"]` 와 `["REDUCE_WALK","ADD_REST"]` 는 같은 결과와 같은 `reasonCodes`(`REDUCE_WALK,ADD_REST` 선언 순서). 단위·통합.

### 6.2 I. 사유 해석 `ReplanIntentResolver` — 여행자로서, 나는 고른 사유가 계획 입력에 정확히 반영되길 원한다. (단위, Spring 없음)

- **AC-RP-I1 (정상, 필수) REDUCE_WALK:** `HARD→NORMAL`, `NORMAL→EASY`, `EASY→EASY`(변화 없음). 후보 중 `difficulty` 가 조정 수준 초과인 것 제거, `difficulty == null`(POI) 통과, 입력 순서 보존, `lockedItems`·다른 필드 불변.
- **AC-RP-I2 (정상, 필수) ADD_REST:** `restMin` null→30, 15→30, 30→30, 45→45(`max`). 상수는 `PlanInputAssembler.OFTEN_REST_MIN`.
- **AC-RP-I3 (정상, 필수) PREFER_TRANSIT:** `PRIVATE_CAR→PUBLIC_TRANSPORT`, 이미 `PUBLIC_TRANSPORT` 면 변화 없음.
- **AC-RP-I4 (정상, 필수) DELAY:** `DELAY` 단독이면 반환값이 입력과 `equals`(추가 조정 없음).
- **AC-RP-I5 (정상, 필수) WEATHER:** `TRAIL`·`SIGHTSEEING` 후보 제거. 제거 후 0건(후보가 둘 중 하나뿐인 경우)이면 **필터 적용 전 목록 그대로**(폴백). FOOD 만 있으면 그대로.
- **AC-RP-I6 (정상) 합성·순서:** 같은 집합은 입력 순서·중복과 무관하게 같은 결과. `REDUCE_WALK`+`WEATHER` 는 REDUCE_WALK 적용 후 목록에서 WEATHER 를 적용하며, REDUCE_WALK 로 0건이면 폴백 없이 0건.
- **AC-RP-I7 (필수) 순수성:** 입력 `PlanInputDto` 불변, 같은 입력 → `equals`, `UNAVAILABLE` 이 들어오면 조정 없음(예외 없음).
- **AC-RP-I8 (정상) 문장:** `ReplanReasonText.of` 가 2.10 문장을 선언 순서로 공백 한 칸으로 잇는다. 5종 단독·복합 각각 정확히 비교, 빈 목록은 빈 문자열.

### 6.3 U. 사유별 효과 — 여행자로서, 나는 고른 사유가 일정을 실제로 바꾸길 원한다. (통합 또는 `ReplanPlanner` 단위, 같은 입력의 기준선 `DELAY` 단독과 비교)

- **AC-RP-U1 (필수) REDUCE_WALK 가 결과를 바꾼다:** 2.9 증명 시나리오 1(교체)·2(제거). 세션 `NORMAL`, TRAIL `T_N`(NORMAL)·`T_E`(EASY). 기준선 TRAIL=`T_N`, REDUCE_WALK TRAIL=`T_E`, `after.items` 가 기준선과 다르고 선택된 코스 난이도가 모두 `EASY` 이하. Fake `DEOGYUSAN`(NORMAL 코스)에서 TRAIL 슬롯이 사라져 슬롯 수 감소. 통합.
- **AC-RP-U1c (엣지) 변화가 없는 정상 케이스:** 세션 `EASY` 또는 Fake `NAEJANGSAN`(EASY 코스) → 기준선과 `equals`, 200(오류 아님). 통합.
- **AC-RP-U2 (필수) ADD_REST:** 세션 `restLevel` 없음(0) → ADD_REST 후 새 구간 인접 쌍 `arrival(n+1) − departure(n) − travelTimeToNextMin(n) == 30`, 기준선과 도착 시각이 다르다. 세션 `OFTEN`(30)이면 `equals`(`max`). 통합.
- **AC-RP-U3 (필수) PREFER_TRANSIT:** `TravelTimeService` 가 받은 `transport == PUBLIC_TRANSPORT`(호출 인자 단언, `Journey.transport` 는 `PRIVATE_CAR` 로 불변), 이동시간이 달라져 `after` 시각이 기준선과 다르다. 통합.
- **AC-RP-U4 (필수) DELAY:** 새 첫 항목 도착 == `currentTime + 이동(현재 위치→첫 항목)`, `before` 의 남은 구간 시각과 다르다. `TravelTimeService` 에 넘긴 `origin` == 요청 위치. 통합.
- **AC-RP-U5 (필수) WEATHER:** 후보에 TRAIL·SIGHTSEEING·FOOD 가 있으면 새 구간에 TRAIL·SIGHTSEEING 슬롯이 없다. 후보가 TRAIL·SIGHTSEEING 뿐이면 제외하지 않고 그대로 계획된다(200). 통합.
- **AC-RP-U6 (정상) 복합:** `REDUCE_WALK`+`ADD_REST`+`PREFER_TRANSIT` 모두 반영, 응답 `reasonText` 3문장, `reasonCodes` 선언 순서. 통합.
- **AC-RP-U7 (엣지) 서버 날씨 미판단:** `WeatherClient` 호출 0(재계획 경로에서 `WeatherClient` 를 주입받지 않는다). 통합·단위.

### 6.4 L. 엔진 `lockedItems` — 개발자로서, 나는 완료 구간을 고정한 재계산이 기존 계산과 독립적으로 정확하길 원한다. (단위, `pipeline/engine`, ENG-LK-01..08)

- **AC-RP-L1 (필수, ENG-LK-01) 기존 결과 불변:** `lockedItems` 가 `null`·`[]`·**무효 슬롯뿐**일 때 기존 시나리오(AC-ST1·ME2·RE2·b0)의 결과가 `lockedItems` 미지정과 `equals`. 기존 `JourneyEngineContractTest.lockedItemsAreIgnored` 가 수정 없이 통과한다.
- **AC-RP-L2 (필수, ENG-LK-02) 후보 제외:** 고정 슬롯과 같은 `(placeType, placeRefId)` 후보는 결과에 없고 `RatingWeightProvider.weightOf` 가 그 후보에 대해 호출되지 않는다(스파이), 나머지 후보는 1회.
- **AC-RP-L3 (필수, ENG-LK-03) 카테고리 건너뜀:** 고정 TRAIL → 결과에 TRAIL 슬롯 없음, 나머지 카테고리는 `TRAIL→FOOD→SIGHTSEEING…` 순서 유지. 고정 슬롯이 없는 카테고리만 계획된다.
- **AC-RP-L4 (필수, ENG-LK-04) 식사 중복 없음:** 고정 FOOD 가 점심 창(11:30~13:30)과 겹치면 점심 창에 FOOD 가 삽입되지 않는다. 같은 입력에서 고정 FOOD 를 빼면 삽입된다(대조). 저녁 창이 새 구간에 있으면 삽입 가능.
- **AC-RP-L5 (필수, ENG-LK-05) 총 탐방 상한:** `LIGHT`(maxTour 300)에서 고정 체류 240 → 새 구간의 탐방 시간(체류+방문 간 이동) ≤ 60. 고정 슬롯 사이 이동도 합산(마지막 고정 슬롯의 `travelToNextMin` 은 제외). 고정 합이 상한 이상이면 새 슬롯 0개(빈 타임라인).
- **AC-RP-L6 (필수, ENG-LK-06) 출력 형태:** 출력 `slots` 에 고정 슬롯이 없고 `seqNo` 1..n, `departure == startTime`, `originTravelMin` 이 `origin`(현재 위치)→첫 슬롯, 마감 `endTime` 이하.
- **AC-RP-L7 (필수, ENG-LK-07) 결정론:** 같은 입력 2회 `equals`, 고정 슬롯 목록 순서를 바꿔도 결과 `equals`.
- **AC-RP-L8 (필수, ENG-LK-08) 유효 슬롯 경계:** `departure == startTime` 이면 고정, `startTime + 1분` 이면 무시(결과가 `lockedItems=[]` 와 `equals`).
- **AC-RP-L9 (회귀, 필수) 구조 불변:** `JourneyEngine` public 생성자 2개·public 메서드 `plan` 하나, `pipeline/engine` 소스 16개, 금지 문자열(`HashSet`·`LinkedHashSet` 포함 `HashSet` 부분 문자열, `now(`, `Clock`, `ZoneId`, `Random` 등)·`org.springframework` import 없음. 기존 `pipeline/engine` 테스트가 **수정 없이** 통과.
- **AC-RP-L10 (회귀) MealPlanner 기존 경로:** `MealPlanner.insertMeals` 5인자 호출이 변경 전과 같은 결과(오버로드가 `List.of()` 위임). 기존 `MealPlannerTest` 통과.

### 6.5 F. 동결 구간·연결 — 여행자로서, 나는 이미 다녀온 구간이 재계획으로 바뀌지 않고 남은 일정만 다시 짜지길 원한다. (`ReplanPlanner` 단위 + 통합)

- **AC-RP-F1 (필수) 완료 장소 재등장 없음:** 5개 일정에서 2번까지 완료(또는 3번 완료·2번 미완료=건너뜀). 후보 풀에 완료·건너뜀 장소를 모두 넣어도 새 구간·`after` 의 새 항목에 그 `(placeType, placeRefId)` 가 없다. 엔진 입력의 `candidates` 에도 없고 `lockedItems` 에 있다. 단위·통합.
- **AC-RP-F2 (필수) 동결 구간 불변:** 동결 항목의 `itemId`·`seqNo`·`arrivalTime`·`departureTime`·`durationMin`·장소·`completed`·`addedVia`·`recommendReason` 이 확정 전후 **바이트 단위로 같고**(DB 행 비교), 연결 항목의 `travelTimeToNextMin`·`travelEstimated` 만 바뀐다. 동결 항목의 `updated_at` 은 연결 항목 외에는 변하지 않는다. 단위·통합.
- **AC-RP-F3 (필수) 연결 값:** `travelTimeToNextMin(연결) == min(leg(연결→새 첫), arrival(새 첫) − departure(연결))`, `travelEstimated == leg.estimated`. 현재 위치가 새 첫 항목에 더 가까워 leg 가 간격보다 큰 경우 간격으로 클램프되어 `arrival(새 첫) − departure(연결) − travelTimeToNextMin ≥ 0`. 시각은 그대로. 단위.
- **AC-RP-F4 (필수) 완료 항목 없음 → 전체 재계획:** `lockedItems` 비어 있음, 이전 모든 항목이 삭제되고 새 행으로 교체(새 itemId·`addedVia=REPLAN`), `firstChangedIndex=0`, 스냅샷 `fromSeqNo=1`. PLANNING 상태에서도 200. 통합.
- **AC-RP-F5 (필수) 전체 재계획 헤더:** `departure_time == currentTime`(+09:00), `origin_travel_min` = 현재 위치→새 첫 항목, `origin_name`·`origin_lat/lng` 불변, `return_travel_*` 갱신, `title`·`status`·`memo`·`transport` 불변. 응답 `timing.departureTime` 이 `currentTime` 과 같은 순간. 통합.
- **AC-RP-F6 (필수) 동결 구간 있음 헤더:** `departure_time`·`origin_travel_*` 불변, `return_travel_*`·`returnArrivalTime` 갱신. 통합.
- **AC-RP-F7 (필수) currentTime 이 동결 구간보다 이름:** `currentTime < 마지막 동결 항목 출발` → 400 `MSG_BEFORE_FROZEN`(`interpretReplan`·`CandidateSearch`·`TravelTimeService` 호출 0, DB 불변). `currentTime == 출발` 은 허용. 완료 항목이 없으면 이 검사가 없다. 단위·통합.
- **AC-RP-F8 (에러) 다른 날짜:** `currentTime` 의 Seoul 날짜 ≠ 일정 날짜 → 400 `MSG_OTHER_DATE`(포트 호출 0). `Z` 오프셋으로 보낸 같은 순간은 날짜가 Seoul 기준으로 판정된다. 단위·통합.
- **AC-RP-F9 (필수) 휴식 관계식(새 구간 안):** 조정 후 `restMin=30` 인 새 구간의 모든 인접 쌍 `arrival(n+1) − departure(n) − travelTimeToNextMin(n) == 30`, `arrival(새 첫) = currentTime + originTravelMin`(휴식 없음), `returnArrival = departure(마지막) + returnTravelMin`(휴식 없음). 동결 구간이 있는 경우도 같다. 단위·통합.
- **AC-RP-F10 (필수) 귀가지는 기존 출발지:** 현재 위치 ≠ `journey.origin` 일 때 마지막 새 항목 → `journey.origin` 이동값이 `return_travel_min` 이고 엔진이 `IllegalStateException` 을 내지 않는다. `buildMatrix` 호출은 요청당 **정확히 1회**이고 인자 `origin` == 현재 위치, 후보 목록 끝에 보조 지점(귀가지, 동결 구간이 있으면 마지막 동결 항목)이 있다. 현재 위치 == 출발지이면 귀가지 보조 지점이 없다. 단위·통합.
- **AC-RP-F11 (엣지) 모든 항목 완료:** 전부 완료 후 재계획 → 동결 = 전체. 엔진 규칙 (2)(고정 슬롯이 채운 카테고리는 건너뜀) 때문에 **카테고리 틀(트레일·식사·관광·체험)이 모두 고정 슬롯으로 채워진 일정은 새 슬롯이 0개이며 400 `MSG_NO_FIT` 이다**(후보가 남아 있어도 같다. 2026-10-16 사용자 확정: 규칙 (2) 유지). 틀에 빈 카테고리가 남아 있고 새 후보가 있으면 새 구간이 뒤에 이어진다(`firstChangedIndex = n`), 후보가 없으면 400 후보 0건. 단위(목 엔진은 후자, 실제 엔진 통합은 전자를 확인).
- **AC-RP-F12 (엣지) 건너뜀 항목:** 1·3번 완료, 2번 미완료 → 1~3번 동결, 2번 장소도 새 구간에서 제외된다. 단위.

### 6.6 P. 제안 — 여행자로서, 나는 제안을 몇 번 보아도 일정이 바뀌지 않고, 확정하면 제안과 같은 결과가 적용되길 원한다. (EDT-05)

- **AC-RP-P1 (필수) 무변경:** 사유 5종 각각(복합 포함)을 여러 번 제안해도 `journey`·`journey_item`·`journey_edit_log`·`event_log` 의 **행 수·내용·`updated_at`** 과 `reason_status` 가 호출 전과 같다. 통합.
- **AC-RP-P2 (필수) LLM 호출 수:** `reasonCodes` 가 있으면 `interpretReplan` 0회(`reasonText` 를 함께 보내도 0회). `reasonCodes` 가 없고 `reasonText` 만 있으면 **정확히 1회**(트랜잭션 밖). 400(검증)·404·403·409 에서는 0회. 응답 `reasonCodes` 는 코드 요청이면 요청 코드(정규화), 텍스트면 해석 결과(정규화). 통합·단위.
- **AC-RP-P3 (필수) 제안 = 확정:** 같은 Journey·같은 요청(사유 5종 각각·복합, 동결 구간 있음·없음)의 제안 결과와 확정 결과가 6.0 비교 규칙으로 같다. 텍스트만 보낸 제안의 응답 `reasonCodes` 를 확정에 보내면 `interpretReplan` 0회이고 같은 결과다. 통합.
- **AC-RP-P4 (정상) 확정에 텍스트만 보내면:** 해석을 다시 1회 부른다(결과가 달라질 수 있다는 AT-02 한계). 스텁이 다른 코드를 돌려주면 다른 결과이며 오류가 아니다. 통합.
- **AC-RP-P5 (필수) 읽기 전용 경계·트랜잭션:** 제안 경로에서 `JourneyEditService.commit` 호출 0, `JourneyEditedEvent` 발행 0, `ReasonGeneration` 호출 0. `interpretReplan`·`CandidateSearch`·`TravelTimeService` 호출 시 `isActualTransactionActive() == false`. 통합(스텁 기록).
- **AC-RP-P6 (필수) 결정론:** 같은 입력 2회 제안 → 응답 `equals`. 통합·단위.
- **AC-RP-P7 (정상) 응답 형태:** `data` 키가 정확히 `before, after, beforeTiming, afterTiming, reasonText, reasonCodes`. `before` = 저장된 전체 일정(itemId 있음), `after` = 동결 항목(itemId 유지) + 새 항목(`itemId=null`, `completed=false`, `recommendReason=null`, `addedVia=REPLAN`), 항목 18키, timing 6키, 모든 시각 `+09:00`. `reasonText` 는 2.10 템플릿과 같고 요청 텍스트가 아니다. WebMvc·통합.
- **AC-RP-P8 (에러, 필수) LLM 실패:** `interpretReplan` 이 `BusinessException(LLM_CALL_FAILED)` → 502 `LLM_CALL_FAILED`, `CandidateSearch`·`TravelTimeService` 호출 0, DB 불변. 단위·통합.
- **AC-RP-P9 (에러, 필수) 해석 결과:** 빈 목록 → 400 `MSG_NOT_UNDERSTOOD`(포트 호출 0). `[UNAVAILABLE]` 뿐 → 400 `MSG_UNAVAILABLE`. `[UNAVAILABLE, REDUCE_WALK]` → `UNAVAILABLE` 을 제외하고 진행(응답 `reasonCodes=[REDUCE_WALK]`). null 원소·중복은 제거. 단위·통합.

### 6.7 A. 확정 — 여행자로서, 나는 확정한 재계획이 한 번에 저장되고 기록이 남길 원한다. (EDT-06)

- **AC-RP-A1 (정상, 필수) 응답 = DB:** 응답이 `JourneyResponseDto` 17키이고 `items` 의 `seqNo` 가 1..n 연속, 값이 DB 행과 같다. `uq_journey_item_seq` 위반이 없다. 이어 `GET /journeys/{id}` 가 같은 내용. 통합.
- **AC-RP-A2 (정상, 필수) journey_edit_log 1행:** 확정마다 정확히 1행. `edit_type='replan'`, `reason_codes` 가 정규화된 코드의 콤마 연결(예 `REDUCE_WALK,ADD_REST`), `reason_text` 가 요청 텍스트(없으면 NULL, 템플릿 문장이 아님), `before_snapshot`·`after_snapshot` 이 JSON 객체이고 2.11 의 키를 가지며 `fromSeqNo = frozenCount + 1`, 항목에 `lat`·`lng` 가 있고 현재 위치·메모는 없다. 통합.
- **AC-RP-A3 (정상, 필수) itemId 교체:** 이전 남은 구간 행이 모두 삭제되고 새 행(`addedVia=replan`, 이전과 다른 itemId)이 생긴다. 동결 항목의 itemId 는 유지. 삭제된 항목에 매칭된 사진의 `journey_item_id` 는 NULL. 통합.
- **AC-RP-A4 (정상) event_log:** 확정은 `journey_item_removed` 행을 만들지 않는다(0행). 제안은 0행. `llm_call` 은 만들지 않는다. 통합.
- **AC-RP-A5 (에러, 필수) 동시 변경:** 읽은 뒤 다른 편집 또는 완료 토글이 먼저 커밋된 상태에서 `commit` → 409 `EDIT_CONFLICT`(메시지 `다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.`), DB 변경·edit_log 0·이벤트 0. 단위(서비스 mock)·통합.
- **AC-RP-A6 (에러, 필수) 종료된 Journey:** COMPLETED → 409 `INVALID_STATUS_TRANSITION`(`종료된 여행은 수정할 수 없습니다.`), 제안도 409, DB 불변·LLM 0. PLANNING·IN_PROGRESS → 200. 통합.
- **AC-RP-A7 (필수) 한 트랜잭션:** 로그 저장에서 예외를 주입하면 `journey_item` 변경·`reason_status` 전이·헤더 갱신이 모두 롤백되고 이벤트가 발행되지 않는다. 통합.
- **AC-RP-A8 (필수) 잠금 직렬화:** 같은 Journey 에 두 확정 요청이 동시에 오면 **하나만** 성공하고 다른 하나는 409 이며 `journey_edit_log` 는 1행이다. 통합.
- **AC-RP-A9 (엣지) 헤더 불변 필드:** `title`·`status`·`memo`·`region`·`transport`·`start_date`·`origin_*` 가 확정 전후 같다(`departure_time` 은 F5 에서만). 통합.
- **AC-RP-A10 (엣지) 소유자 NULL·남의 Journey:** `journey.user_id IS NULL` → 403, 남의 Journey → 403(본문에 남의 `userId`·`title`·장소명 없음, DB 불변). 통합.
- **AC-RP-A11 (필수) 쿼리 수:** 항목 2개 Journey 와 8개 Journey 에서 같은 형태의 확정이 SELECT 수가 같다(UPDATE/INSERT/DELETE 는 변경 행에 비례). 통합(`QueryCounter`).

### 6.8 S. Step E 후속 — 여행자로서, 나는 새로 짠 장소의 추천 이유만 새로 생기고 이미 다녀온 장소의 이유는 그대로이길 원한다.

- **AC-RP-S1 (정상, 필수) 새 항목만 재생성:** 5개 일정(모두 이유 있음, DONE)에서 2번까지 동결 후 확정 → 응답 `reasonStatus=PENDING`, 동결 2개의 `recommendReason` 은 **이전 값 그대로**, 새 항목은 null. 게이트를 열면 `generate` 가 **정확히 1회**(전체 슬롯 `TimelineDto`: 동결 + 새 구간, `candidates` 빈 목록), 저장은 새 항목뿐이고 DONE. 동결 항목의 이유·`updated_at` 불변. 통합.
- **AC-RP-S2 (필수) 이벤트:** 확정 직후 `runEdited` 가 **정확히 1회**, `JourneyEditedEvent.targetItemIds` == 새 itemId 전부(+ 확정 전 PENDING/FAILED 이면 이유 NULL 인 동결 항목), 인자의 `snapshot` 이 응답과 같다. 커밋 전·롤백 시 0회(`@MockitoBean ReasonGenerationRunner`). 통합.
- **AC-RP-S3 (필수) 실패해도 200:** 포트 예외(`LLM_CALL_FAILED`·`RuntimeException`)·호출자 타임아웃(별도 컨텍스트 `app.journey.reason-timeout=PT0.5S`)·실행기 포화/거절 각각에서 EDT-06 은 200 이고 본문은 정상 일정(PENDING), 이어 `reason_status=FAILED`, `event_log` 에 `reason_generation_failed` 정확히 1행(`cause` `LLM_CALL_FAILED`/`PORT_ERROR`/`TIMEOUT`/`EXECUTOR_REJECTED`), **동결 항목의 이유는 그대로**. 통합.
- **AC-RP-S4 (필수) seqNo 경합 ① 생성 직후 Step E:** JRN-01 의 Step E 가 게이트에서 대기 중일 때 재계획을 확정(전체 재계획, seqNo 재부여) → 이후 게이트를 열어 생성 때의 실행이 끝나도 **어떤 항목의 `recommend_reason` 도 그 결과로 바뀌지 않는다**(`hasEditLog` 가드). 최종적으로 재계획 때의 실행이 새 항목을 itemId 로 채워 DONE. 이유 문구에 장소명이 들어가는 스텁으로 "엉뚱한 항목" 단언. 통합.
- **AC-RP-S5 (필수) 최신 편집 우선:** 재계획 확정의 Step E 가 대기 중일 때 EDT-02 편집을 적용 → 재계획 실행의 결과는 폐기(저장·FAILED 기록 없음), 편집 실행이 이유 NULL 항목을 채워 DONE. 반대(편집 후 재계획)도 같다. 단위(러너 `noteEditRevision`)·통합.
- **AC-RP-S6 (엣지) 재계획 두 번 연속:** 같은 Journey 에 확정 두 번(게이트 열림) → 매번 새 itemId, 최종 DONE, 새 항목마다 이유 존재, 실패 행 0. 통합.
- **AC-RP-S7 (필수) 호출 환경:** `generate` 호출은 트랜잭션 밖·가상 스레드, 입력에 `userId`·`sessionId`·현재 위치·출발지가 없다. 통합.

### 6.9 K. 후보 0건·마감 초과·기타 오류 응답 — 여행자로서, 나는 재계획할 수 없을 때 이유를 구분해 알고 싶다.

- **AC-RP-K1 (필수) 후보 0건:** `CandidateSearch` 가 빈 목록 → 400 `NO_CANDIDATE_MESSAGE`, `TravelTimeService`·엔진 호출 0, DB 불변. 통합.
- **AC-RP-K2 (필수) 제외·필터 후 0건:** 후보가 모두 동결 장소이거나(완료 제외) REDUCE_WALK 로 전부 걸러지면 → 400 `NO_CANDIDATE_MESSAGE`(`TravelTimeService` 호출 0). 단위·통합.
- **AC-RP-K3 (필수) 마감 초과:** `currentTime` 이 가용 종료에 가까워 어떤 후보를 넣어도 귀가 도착이 마감을 넘는다 → 엔진 빈 타임라인 → 400 `MSG_NO_FIT`. K1 과 **메시지로 구분**된다. 동결 구간이 있어도 400, DB 불변. 통합.
- **AC-RP-K4 (엣지) 마감 경계:** 귀가 도착 == 가용 종료 → 200(슬롯 있음), 1분 늦음 → 해당 후보 제외(전부 그렇다면 K3). 가용 종료는 출발일(Seoul) + 세션 `availableTimeEnd`, 값 없으면 18:00. 단위·통합.
- **AC-RP-K5 (에러) 세션 없음:** `journey.session_id IS NULL`(또는 삭제됨) → 404 `SESSION_NOT_FOUND`, 포트 호출 0. 통합.
- **AC-RP-K6 (에러) 출발·귀가 정보 없음:** `departure_time`·출발지 좌표가 NULL 인 Journey(픽스처) → 400 `MSG_NO_TIMING`. 통합.
- **AC-RP-K7 (에러) 포트 실패:** `TravelTimeService` 가 `BusinessException(ROUTE_CALL_FAILED)` → 502, 제안·확정 모두 DB 불변. 행렬 구간 누락 → 500 `INTERNAL_ERROR`(메시지에 좌표 없음). 단위·통합.
- **AC-RP-K8 (에러) 체력 프로필 없음 허용:** 프로필 행이 없는 게스트도 200(`staminaLevel=null` → NORMAL). 프로필이 `LIGHT` 이면 총 탐방 상한 300 이 적용된다(대조 시나리오). 통합.

### 6.10 W. 보안 · 웹 — 운영자로서, 나는 남의 여행을 재계획할 수 없길 원한다. (EDT-05·06)

- **AC-RP-W1 (필수) 401:** 토큰 없음·만료·위조 → 둘 다 401 `UNAUTHORIZED`, `WWW-Authenticate: Bearer`. WebMvc: 서비스 호출 0. 통합: DB 불변.
- **AC-RP-W2 (필수) 403:** 사용자 A 의 Journey 를 B 토큰으로 → 둘 다 403 `FORBIDDEN`, `data=null`, 본문에 A 의 `userId`·`title`·`memo`·장소명 없음, 확정은 DB 불변·LLM 0. 통합.
- **AC-RP-W3 (필수) 404:** 없는 Journey UUID → 둘 다 404 `JOURNEY_NOT_FOUND`. 통합.
- **AC-RP-W4 (에러) 경로 형식:** `/journeys/abc/replan` → 400 `INVALID_REQUEST`(404·500 아님), 서비스 호출 0. WebMvc.
- **AC-RP-W5 (에러) 사칭 방지:** B 토큰 + `X-User-Id: <A>` 로 A 의 Journey → 403, 토큰 없이 헤더만 → 401. 통합.
- **AC-RP-W6 (정상) 승격 연속성:** 게스트로 만든 Journey 를 AUTH-01 승격 후 새 토큰으로 두 API 호출 → 200. 통합.
- **AC-RP-W7 (WebMvc 변환):** 컨트롤러가 `proposeReplan(UUID, ReplanRequestDto)`·`confirmReplan(UUID, ReplanConfirmRequestDto)` 를 올바른 인자로 1회 호출하고 200 + `ApiResultDto.ok`. 서비스가 `BusinessException`(400/403/404/409/502)이면 해당 상태, `IllegalStateException` 이면 500 `INTERNAL_ERROR`(기본 메시지). WebMvc.
- **AC-RP-W8 (필수) 응답 비노출·로그:** 성공·실패 응답 본문에 토큰·다른 사용자의 `userId`·스택트레이스가 없다. 요청의 `currentLat/Lng`·`reasonText` 가 로그(캡처된 로그 이벤트)와 `journey_edit_log`·`event_log` 에 없다(`reason_text` 컬럼만 요청 텍스트 허용). 통합.

### 6.11 T. 응답 시각

- **AC-RP-T1 (필수) 모든 시각 `+09:00`:** 제안 `before/after` 의 `arrivalTime`·`departureTime`, `beforeTiming/afterTiming` 의 `departureTime`·`returnArrivalTime`, 확정 응답의 모든 시각이 `+09:00` 으로 끝난다. 요청 `currentTime` 을 `Z`·`-05:00` 오프셋으로 보내도 같다. 통합.
- **AC-RP-T2 (필수) DB UTC 에서 읽은 값:** `JourneyDbFixtures` 로 UTC 표기 시각을 삽입한 Journey 에 제안·확정 → 응답이 `+09:00`, 같은 순간(`toInstant` 동일). 확정 후 `GET` 도 `+09:00`. 통합.
- **AC-RP-T3 (정상) 분 단위 산술:** 새 시각이 `currentTime + 이동 + 휴식 + 체류` 분 단위 합과 같다(초 이하 0). 단위.

### 6.12 Q. 응답시간

- **AC-RP-Q1 (필수):** Fake 포트 환경에서 제안·확정 각각이 `@Timeout(10, SECONDS)` 안에 끝난다(동결 구간 있음·없음, 복합 사유). 실제 포트 실측은 9주차. 통합.

### 6.13 D. 의존 · 구조 — 리뷰어로서, 나는 새 계층이 기존 경계를 지키길 원한다. (새 파일 `ReplanDependencyRulesTest`, 소스 텍스트 스캔 + 리플렉션, 작업 디렉터리 `server/`)

- **AC-RP-D1 (필수):** `journey/{service,entity,dto}` 에 `com.npjourney.pipeline` import 없음(새 DTO·`EditCommit` 포함, 기존 AC-JR-D1·AC-ED-D1 유지).
- **AC-RP-D2 (필수):** `journey/dto` 의 새 파일(`ReplanRequestDto`·`ReplanConfirmRequestDto`·`ReplanProposalResponseDto`)은 `record` 이고 `journey.entity`·`common.embeddable` 을 import 하지 않는다. 그런 import 를 하는 파일은 여전히 `JourneyResponseDto`·`JourneyItemResponseDto` 둘뿐.
- **AC-RP-D3 (필수):** `JourneyEditController` 의 필드는 `JourneyEditOrchestrator`·`JourneyEditService` 둘 그대로이고 pipeline import 가 없다. 기존 컨트롤러 필드 불변.
- **AC-RP-D4 (필수):** `journey/replan` 에 `.repository.`·`jakarta.persistence`·`org.springframework.data`·`org.springframework.transaction` import 가 없고 `.entity.` 는 `session.entity.SessionCondition` 한 줄뿐. `@Transactional` 없음. `journey/replan` 은 `journey.edit` 를 import 하지 않는다(순환 방지). `ReplanIntentResolver` 는 `org.springframework` 와 `com.npjourney.pipeline.port` 를 import 하지 않는다(순수).
- **AC-RP-D5 (필수):** `journey/edit` 소스의 pipeline import 가 기존 허용 목록(AC-ED-D4) 그대로이고 새 import 는 `com.npjourney.journey.replan.ReplanOrchestrator` 뿐이다. `JourneyEditOrchestrator` 의 7인자 생성자가 남아 있고 `@Transactional` 이 없다.
- **AC-RP-D6 (필수):** `@TransactionalEventListener`·`@Async` 가 소스 전체에서 여전히 각각 `JourneyCreatedEventListener.java`·`ReasonGenerationRunner.java` 한 파일뿐, `journey/event` 소스 2개, `JourneyEditedEvent` 구성요소 불변(기존 AC-JR-D2·D8·AC-ED-D6~D8 변경 없이 통과).
- **AC-RP-D7:** `pipeline/orchestration` 소스 7개·`pipeline/dto` 11개·`pipeline/port` 8개·`pipeline/engine` 16개 그대로, `PlanInputAssembler` 의 변경은 상수 3개의 접근 제한자뿐(값 불변).
- **AC-RP-D8:** `@ActiveProfiles("fake")` 컨텍스트에 `ReplanOrchestrator`·`ReplanPlanner` 빈이 각 1개이고 `JourneyEditOrchestrator`·`JourneyEngine`·`Clock` 빈은 1개(기존 AC-JR-D10 유지).

### 6.14 C. 계약 파일 — 프론트엔드(①)로서, 나는 계약 JSON 으로 MSW 를 만들고 싶다. (오케스트레이터가 작성, 7.8 #1)

- **AC-RP-C1:** `replan.propose.json`·`replan.confirm.json` 이 JSON 으로 파싱되고 `request.method/path` 가 2.1 과 같다.
- **AC-RP-C2 (필수) 키 집합:** `propose.responses.200.data` 의 키가 `ReplanProposalResponseDto` 6개(`before[*]`·`after[*]` 18, `beforeTiming/afterTiming` 6, `reasonCodes[*]` 문자열)이고, `confirm` 200 의 `data` 와 `journey.get.json` 200 `data` 가 `assertSameKeysDeep` 를 통과한다.
- **AC-RP-C3 (필수) 실제 응답 = 계약:** 통합: 실제 응답 `data` 가 계약 예시와 같은 모양. 오류 예시(400·401·403·404·409 두 종류·502)의 `code`·`message` 가 2.2 표·`ErrorCode` 와 같다.
- **AC-RP-C4:** 예시 정합성 — `after` 의 동결 항목은 `before` 와 시각이 같고 연결 항목의 `travelTimeToNextMin` 만 다르며, 새 구간 안은 휴식 관계식(`restMin` 을 `description` 에 명시)이 맞고, 연결 지점의 간격이 휴식이 아닌 "대기·지연"이라는 설명이 `description` 에 있다. 새 항목 `itemId=null`, `reasonCodes` 정규화 순서, 시각 `+09:00`.

### 6.15 Y. `EditCommit`·commit 확장 — 개발자로서, 나는 edit 의 기존 동작이 그대로이길 원한다. (단위)

- **AC-RP-Y1 (회귀, 필수):** `new EditCommit(…9인자…)` 가 `reasonCodes=[]`, `reasonText=null`, `departureTime=null` 인 값과 `equals`. 기존 `JourneyEditServiceTest`·`JourneyEditApplyIntegrationTest` 가 수정 없이 통과.
- **AC-RP-Y2 (필수):** `commit` 이 `editType=REPLAN` 이면 `JourneyEditLog` 에 `reasonText`·`reasonCodes`(콤마 문자열)를 넣고, edit 이면 `null, null`. `departureTime` 이 non-null 이면 헤더에 그 값, null 이면 기존 값.
- **AC-RP-Y3:** `JourneyEditRecords.reasonCodesOf` — 빈 목록 null, 1개 `REDUCE_WALK`, 여러 개 콤마 구분(공백 없음).

### 6.16 X. 회귀 — 개발자로서, 나는 기존 3050건이 수정 없이 통과하길 원한다.

- **AC-RP-X1 (필수):** 기존 테스트 전체(3050건)가 통과한다. **수정한 기존 테스트는 1건뿐이다:** `ConditionStructureRulesTest.onlyRefineServiceInjectsConditionExtraction`(AC-M5)의 기대값·DisplayName(7.2 ④, 사용자 승인 2026-10-16). 그 외 기존 테스트 파일은 수정하지 않는다. 7.2 (A)의 ①~③ 은 대안 선택 시에만 해당한다.
- **AC-RP-X2 (필수):** 기존 edit AC(AC-ED-*)·journey-read AC·orchestration AC·engine AC 가 같은 단언으로 통과한다. 특히 `JourneyEditOrchestratorTest`(7인자 생성자), `JourneyEngineContractTest` AC-L1·L2, `EngineDependencyRulesTest`, `EditDependencyRulesTest`.
- **AC-RP-X3 (필수):** 기존 계약 JSON(`edit.*`·`item.*`·`journey.*`)의 키 집합 불변.
- **AC-RP-X4 (필수):** `./gradlew check`(전체 테스트 + JaCoCo LINE·BRANCH ≥ 80%)가 통과한다. `journey/replan`·`pipeline/engine`·`journey/service` 가 측정 대상이다(`**/dto/**` 는 제외되므로 AC-RP-D2·C2·T1 이 보호한다).

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- **프로젝트 내부(재사용):** `JourneyEditService.commit`(잠금·지문·`rewriteItems`·이력·이벤트)·`regenerationTargets`·`JourneyEditRecords.snapshotOf`, `JourneyEditedEvent`·`JourneyCreatedEventListener.onJourneyEdited`·`ReasonGenerationRunner.runEdited`·`JourneyService.applyEditedReasons/failEditedReasons`·`Journey.restartReasonGeneration`·`hasEditLog` 가드, `JourneyEngine`(`rank`·`selectRanked`·`fit`·`insertMeals`)·`TimeslotAssigner`·`ConstraintValidator.overlapsWindow`, `WalkLevel.allowedDifficulties`, `PlanInputAssembler` 상수(`DEFAULT_END`·`BASIC_REST_MIN`·`OFTEN_REST_MIN`), `JourneyOrchestrator.NO_CANDIDATE_MESSAGE`, `SessionConditionService.getOwnedSession`, `UserProfileService.get`, `CurrentUserProvider`, `JourneyEditBase.fingerprint`, `JourneyResponseDto.from`·`ResponseTimes`, `EditType.REPLAN`·`AddedVia.REPLAN`·`ReplanReason`, `FakeConditionExtraction`·`FakeCandidateSearch`·`FakeTravelTimeService`, 테스트 지원 `JourneyEditIntegrationSupport`·`EditFixtures`·`JourneyPortStubs`.
- **코드 확인(사실 대조):**
  - `JourneyEngine.plan` 은 `lockedItems` 를 읽지 않고, 기존 `JourneyEngineContractTest.lockedItemsAreIgnored`(AC-L1)가 "슬라이스 1개를 넣어도 `equals`"를 고정한다. 그 슬라이스의 `departure`(START+1h)는 `startTime`(START)보다 늦으므로 "유효 고정 슬롯 = `departure ≤ startTime`" 규칙으로 AC-L1 을 수정 없이 통과시킬 수 있다(7.3 B6).
  - `EngineDependencyRulesTest` 가 소스 16개·금지 문자열(`HashSet` 부분 문자열 포함)·`org.springframework` import 를 고정하고 `JourneyEngineCompatibilityTest.acCp2` 가 `JourneyEngine` public 메서드를 `plan` 하나로 고정한다 → `JourneyEngine.java`·`MealPlanner.java` 두 기존 파일의 private·오버로드 추가로 해결한다.
  - `EditDependencyRulesTest` AC-ED-D4 가 `journey/edit` 의 pipeline import 를 `port.{PlaceResolver,CandidateSearch,TravelTimeService,WeatherClient}`·`engine.{JourneyEngine,StayTimePolicy}`·`dto.*` 로 고정한다 → `ConditionExtraction`(Step A')·`PlanInputAssembler`(상수) 를 쓰려면 새 패키지가 필요하다(7.1 P1).
  - `new JourneyEditOrchestrator(…7인자…)`(`JourneyEditOrchestratorTest` 134행)·`new EditCommit(…9인자…)`(`JourneyEditServiceTest`·`JourneyEditApplyIntegrationTest` 4곳) 이 직접 호출된다 → 생성자·보조 생성자로 호환한다.
  - `TravelTimeService.buildMatrix(origin, candidates, transport)` 는 `origin→후보`·`후보↔후보`·`후보→origin` 구간만 담고 `returnPoint` 를 받지 않는다(ports 7.4 #1, 변경 금지). 기존 AC-X4 가 "returnPoint ≠ origin 이고 행렬이 origin 기준이면 `IllegalStateException`" 을 고정한다 → 귀가지를 **보조 후보**로 넘겨 `후보→귀가지` 구간이 행렬에 생기게 한다(후보 목록 외에 `returnPoint` 인자를 만들지 않는다).
  - `Journey` 에는 귀가지 컬럼이 없고(`EditPlanner` 도 `journey.origin` 을 귀가지로 쓴다), 가용 종료·휴식·보행 수준·체력은 저장되지 않는다(세션·프로필에만 있음).
  - `Journey.recordDeparture` 는 출발지·출발 시각·출발/귀가 이동을 한꺼번에 쓴다. `commit` 은 이름·좌표·출발 시각을 기존 값으로 넘겨 이동값만 바꾼다(2.7).
  - `FakeTravelTimeService` 는 교통수단별 속도(PRIVATE_CAR 40km/h, PUBLIC_TRANSPORT 20km/h)가 달라 PREFER_TRANSIT 가 이동시간에 반영된다. `FakeConditionExtraction.interpretReplan` 은 항상 빈 목록이라 텍스트 경로는 스텁이 필요하다.
  - JaCoCo 제외는 `**/dto/**` 등이며 `journey/replan`·`pipeline/engine` 은 측정 대상이다.
- **GitHub 검색·공식 문서 조회:** 수행하지 않았다(웹 접근 미사용, 이 슬라이스는 프로젝트 내부 계약과 JDK·Spring Boot 4.1.1 표준 기능만 쓴다, 새 의존성 없음). 따라서 다음은 **가정**이며 S4/S5 테스트가 확인한다: ① 같은 `@Service` 에 생성자가 둘일 때 `@Autowired` 가 붙은 쪽을 Spring 이 선택한다. ② record 의 추가 생성자(보조 생성자)는 정식 생성자에 위임하면 `equals` 가 구성요소로만 결정된다. ③ `List<@NotNull ReplanReason>` 와 `OffsetDateTime`·`Double` 의 Bean Validation 이 기존 `JourneyEditRequestDto` 와 같은 방식으로 동작한다(전례 있음). ④ `UserProfileService.get` 이 트랜잭션 밖(비-TX 호출자)에서도 자체 읽기 전용 트랜잭션으로 동작한다(클래스 `@Transactional(readOnly=true)`).
- 계획 문서(TODO-01)와 지시서에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 오케스트레이터 지시 처리 (채택 · 수정)

| # | 지시 | 처리 | 이유 |
|---|---|---|---|
| P1 | `ReplanIntentResolver` 를 `journey/edit` 에 둔다 | **수정: `journey/replan`(새 패키지)** | 재계획 계산은 `ConditionExtraction`·`PlanInputAssembler` 상수를 import 해야 하는데 AC-ED-D4 가 `journey/edit` 의 pipeline import 를 닫힌 목록으로 고정한다. 기존 테스트 수정 0건을 지키려면 새 패키지가 필요하고, resolver 만 `journey/edit` 에 두면 `edit ↔ replan` 순환이 생긴다. 대안 A(`journey/edit` 에 두고 허용 목록 2줄 추가)는 7.2 ① 에 |
| P2 | 컨트롤러는 필드 추가 없이 `JourneyEditOrchestrator` 에 위임 | **채택** | 오케스트레이터에 메서드 2개와 생성자 1개를 더하고 기존 7인자 생성자를 유지(2.4) |
| P3 | 제안=확정은 같은 계산 한 곳 | **채택** | `ReplanPlanner.plan` 하나. 확정은 그 결과의 `EditCommit` 을 값으로 넘긴다. 제안은 `commit` 을 부르지 않는다 |
| P4 | `EditCommit` 은 `reasonCodes`·`reasonText` 추가만 | **채택 + 1개 확장** | 전체 재계획 때 헤더 출발 시각 갱신이 필요해 `departureTime`(null 허용)을 더한다(7.4 #2). 9인자 보조 생성자로 호환 |
| P5 | 연결 항목 `travelTimeToNextMin` 을 "마지막 동결 → 새 첫 항목" 이동값으로 | **수정(클램프)** | 현재 위치가 새 첫 항목에 가까우면 이동값이 간격보다 커서 간격이 음수(휴식 표기가 음수)가 된다. `min(이동, 간격)` 으로 간격 ≥ 0 을 보장(7.3 B3) |
| P6 | `TravelTimeService` 1회 추가 호출 | **수정: 요청당 1회로 통합** | 연결 구간·귀가 구간을 후보 목록 뒤 보조 지점으로 붙여 `buildMatrix` 를 한 번만 호출한다(7.3 B4). 호출 수가 줄고 포트·DTO 변경이 없다 |
| P7 | `EditPlanner` 복제 상수를 공개 상수 참조로 | **보류(이번에 하지 않음)** | `journey/edit` 가 `PlanInputAssembler` 를 import 하면 AC-ED-D4 허용 목록이 깨진다. 상수는 공개하되(재계획이 쓴다) `EditPlanner` 정리는 허용 목록 변경과 함께 후속(7.2 ①) |
| P8 | 후보 0건은 400 유지 | **채택** | 메모리 결정 2026-10-10. `INVALID_REQUEST` + 메시지 |
| P9 | 새 클래스가 의존 규칙 테스트와 충돌하는지 확인 | **확인 완료** | 7.2 표. 기본안은 기존 테스트 수정 0건 |
| P10 | `JourneySequencer.select` 정리 | **하지 않음(언급만)** | 호출처 없는 코드지만 지우면 engine-1 테스트가 깨진다. 재사용도 필요 없다 |
| P11 | AT-12·`RatingWeightProvider` 연결 | **하지 않음** | 엔진 가중치 훅 그대로 |

### 7.2 문서 간 충돌 해소 · 기존 테스트 호환 위험

**문서 충돌:**

1. **API 설계서 EDT-05·06 "8개 코드값(KEEP_GROUP_BUS·SWITCH_INDIVIDUAL 포함)·단체버스 칩" ↔ 코드 `ReplanReason`(6개, ADR-0031).** → 코드 기준 6개. 허용값 밖은 400. 문서 갱신은 통합 요청.
2. **API 설계서 EDT-05 "사용 테이블 R: group_meta" ↔ v6 단체 기능 삭제.** → 읽는 테이블은 `journey`·`journey_item`(+ 세션·프로필).
3. **API 설계서 "컨트롤러 → `JourneyEditService.proposeReplan/confirmReplan`"·CSD 9.2 ↔ AC-JR-D1(service 의 pipeline import 금지)·journey/event 파일 수 고정.** → `JourneyEditController → JourneyEditOrchestrator → ReplanOrchestrator`, DB 단계는 기존 `JourneyEditService.commit`. 문서 갱신은 통합 요청.
4. **API 설계서 EDT-06 "`Journey.replaceItemsFrom`" ↔ edit 가 만든 `commit.rewriteItems`.** → 엔티티 메서드를 더하지 않고 `rewriteItems` 를 재사용한다(동결 유지·나머지 삭제·새 행 삽입).
5. **CSD 5.2 `ReplanProposalResponseDto` 5필드 ↔ AT-02(확정 때 같은 결과).** → `reasonCodes` 필드 +1(해석 결과 반환). 이 슬라이스 소유 DTO이며 ①에 전달(7.5 #1).
6. **API 설계서 "EDT-05 LLM 0~1회·EDT-06 LLM 0~1회(Step E 후속)" ↔ 이 설계.** → EDT-05: 텍스트만 있을 때 `interpretReplan` 1회. EDT-06: 코드가 있으면 0회(텍스트만 있으면 해석 1회 + Step E 후속 1회).
7. **`JourneyEngine규칙.md` 4장 "lockedItems·returnPoint≠origin 은 범위 밖" ↔ 이 슬라이스.** → 갱신 대상(ENG-LK-01..08, 7.8 #6).
8. **TODO-01 6주차 "엔진 `lockedItems` 처리: 완료 구간 고정, 현재 위치·시각에서 재시작" ↔ edit 의 `FixedOrderScheduler`.** → 재계획은 `plan()` + `lockedItems`(후보 재선택이 필요), 편집은 순서 보존 배정. 두 경로는 별개이며 동결 구간 정의(ADR-0063)만 공유한다.
9. **API 설계서 EDT-05 "UNAVAILABLE 후순위(파일럿 필수는 지연·피로·날씨 3종)" ↔ 지시서 400 기본안.** → 400 `INVALID_REQUEST` + `MSG_UNAVAILABLE`.

범위를 바꾸는 충돌(포트·`pipeline.dto` 변경 필요, 핫스팟 수정 필요)은 **발견하지 못했다. 정지 요청 없음.**

**기존 테스트 호환 위험 목록 (기본안 기준, 코드로 확인):**

*(A) 의도된 변경 가능성 — 기본안에서는 수정이 필요 없고, 대안을 고를 때만 수정한다.*

| # | 대상 | 언제 바뀌나 | 필요한 기대값 변경 |
|---|---|---|---|
| ① | `EditDependencyRulesTest` AC-ED-D4 `ALLOWED_EDIT_PIPELINE_IMPORTS_EXACT` | 대안 A(재계획 클래스를 `journey/edit` 에 둔다) 또는 `EditPlanner` 상수 정리를 선택할 때 | 허용 목록에 `import com.npjourney.pipeline.port.ConditionExtraction;`(대안 A) 와 `import com.npjourney.pipeline.orchestration.PlanInputAssembler;`(상수 정리) 추가. 둘 다 허용 목록 확장일 뿐 규칙 의도(영속 계층·트랜잭션 금지)는 불변 |
| ② | `JourneyEngineContractTest.lockedItemsAreIgnored`(AC-L1) | "유효 고정 슬롯(`departure ≤ startTime`)" 규칙을 채택하지 않고 `lockedItems` 를 무조건 처리할 때 | 이 규칙 하에서는 **수정 불필요**(슬롯의 `departure` 가 `startTime` 보다 늦어 무시됨). 규칙을 빼면 고정 FOOD 가 카테고리를 건너뛰어 슬롯이 2개가 되므로 기대값을 "고정 FOOD 카테고리 건너뜀"으로 바꿔야 한다 |
| ③ | `EditPlannerTest`(상수 동작) | 상수 정리 시 | 값 불변이라 수정 불필요 |
| ④ **(S3 에서 확인, 의도된 변경 — 사용자 승인 2026-10-16)** | `ConditionStructureRulesTest.onlyRefineServiceInjectsConditionExtraction`(AC-M5, 정규식 `\bConditionExtraction\s+\w+\s*[;,)]`) | 이 목록에서 빠져 있었다. `ReplanOrchestrator` 가 `private final ConditionExtraction conditionExtraction`(2.4)을 가지므로 "주입받는 main 클래스는 `SessionRefineService` 하나뿐" 이 깨진다. `session/**` 은 읽기 전용이라 `SessionRefineService` 에 재계획 해석을 넣을 수 없고, 우회(ObjectProvider 등)는 가드 의도를 피하는 것이라 채택하지 않았다 | 기대값 `["SessionRefineService.java"]` → `["ReplanOrchestrator.java", "SessionRefineService.java"]` 와 DisplayName 만 변경. 같은 파일의 `refineServiceDependencies`·`controllersDependOnServicesOnly` 는 불변. LLM 호출 지점이 둘이 된 것을 의미하며 포트 주석이 이미 호출자로 `JourneyEditService(EDT-05)` 를 명시했다 |

*(B) 회귀 위험 — 구현이 잘못되면 깨지는 기존 테스트(수정 금지, 구현이 맞춘다).*

| # | 대상 | 위험 | 막는 방법 |
|---|---|---|---|
| 1 | `JourneyEditOrchestratorTest`(134행 `new JourneyEditOrchestrator(7인자)`) | 생성자를 8인자로만 바꾸면 컴파일 실패 | 7인자 생성자 유지(2.4) |
| 2 | `JourneyEditServiceTest`·`JourneyEditApplyIntegrationTest`(`new EditCommit(9인자)`·`equals`) | 정식 생성자만 두면 컴파일 실패 | 9인자 보조 생성자, 기본값 `List.of()`·`null`·`null`(AC-RP-Y1) |
| 3 | `JourneyEditServiceTest` 의 `JourneyEditLog` 인자 단언 | edit 의 `reasonText`·`reasonCodes` 가 null 이 아니게 되면 실패 | edit 는 `null, null` 유지(`reasonCodesOf([])` = null) |
| 4 | `EngineDependencyRulesTest` | 새 파일(`engine` 17개), `LinkedHashSet`(= `HashSet` 포함), `now(`·`Clock`·`ZoneId`·`Random`, `org.springframework` import | 기존 두 파일에만 추가, 금지 문자열 회피(`Set.copyOf`) |
| 5 | `JourneyEngineCompatibilityTest` AC-CP2 | `JourneyEngine` 에 public 메서드 추가 | private 메서드·중첩 private record 만 |
| 6 | `JourneyEngineContractTest` AC-L2, `JourneyEngineWeightCallTest` | `walkLevel`·`transport` 를 읽거나 `weightOf` 호출 횟수가 바뀜 | 엔진은 `walkLevel` 을 읽지 않는다. 고정 슬롯이 없으면 기존 경로(후보당 1회) |
| 7 | `MealPlannerTest`·`JourneyEngine*MealTest` | 기존 `insertMeals` 시그니처·동작 변경 | 5인자 메서드는 6인자 오버로드에 `List.of()` 위임, `isApplicable` 정적 메서드 불변 |
| 8 | `EditDependencyRulesTest` D3(컨트롤러 필드 정확히 2개) | `JourneyEditController` 에 필드 추가 | 필드 불변, 메서드만 추가 |
| 9 | `EditDependencyRulesTest` D4(`journey/edit` import·`@Transactional`) | `journey/edit` 에서 `ConditionExtraction`·`PlanInputAssembler`·`@Transactional` 사용 | 해당 코드는 `journey/replan` 에만, `JourneyEditOrchestrator` 는 `journey.replan.ReplanOrchestrator` import 만 추가 |
| 10 | `EditDependencyRulesTest` D9·`OrchestrationDependencyRulesTest` G1·G3 | `pipeline/orchestration` 새 파일(7개 고정)·하위 디렉터리 | 새 파일 0, 접근 제한자만 변경 |
| 11 | `EditDependencyRulesTest` D6·D7·`JourneyReadDependencyRulesTest` D2·D8 | 새 `@Async`·`@TransactionalEventListener`·`journey/event` 새 파일 | 기존 `onJourneyEdited`·`runEdited` 재사용, 새 파일 0 |
| 12 | `JourneyEditSecurityIntegrationTest`(빈 개수), AC-JR-D10 | `Clock`·`JourneyEditOrchestrator` 빈이 둘이 됨 | 생성자만 둘이고 빈은 1개, `Clock` 빈 추가 없음 |
| 13 | `@SpringBootTest` 컨텍스트 로드 | 새 빈이 만족시키지 못하는 의존(`ConditionExtraction`·`UserProfileService`·`JourneyEngine`) | 모든 통합 테스트가 이미 `@ActiveProfiles("fake")` 이고 세 빈이 존재(`FakeConditionExtraction`·`@Service`·`OrchestrationConfig`) |
| 14 | `journey/contract/*ContractFilesTest` | 새 계약 JSON 이 기존 키 집합 검증에 섞임 | 테스트가 파일을 이름으로 지정해 읽고 디렉터리를 순회하지 않음(확인함). 새 JSON 은 새 테스트가 검증 |
| 15 | `SchemaMappingTest`·`JourneyMutationMethodsTest`·`JourneyEditEntityMethodsTest` | 엔티티·Repository 변경 | 엔티티·Repository 변경 없음 |

*(C) 영향 없음 확인:* `ReasonGenerationRunnerTest`·`EditedRunnerTest`·`JourneyCreatedEventListenerTest`(러너·리스너 불변), `JourneyStepE*IntegrationTest`(편집 이력 없는 Journey), `PlanInputAssemblerTest`(상수 값 불변), `JourneyEditControllerWebMvcTest`(새 메서드만 추가, 필드 불변), `GlobalExceptionHandlerTest`.

### 7.3 채택한 가정 · 결정

| # | 가정 · 결정 | 근거 · 영향 |
|---|---|---|
| B1 | 동결 구간 = 마지막 완료 항목까지의 접두 구간(완료 여부 무관), 완료 항목이 없으면 전체 재계획 | ADR-0063 재사용(edit A1) |
| B2 | 허용 상태: PLANNING·IN_PROGRESS, COMPLETED → 409(제안도) | 지시서. edit 와 같은 `loadEditable` 재사용 |
| B3 | 연결 항목 이동값 = `min(leg(연결→새 첫), arrival(새 첫) − departure(연결))`, 시각 불변 | 지시서 기본안 + 간격 음수 방지. gap 은 "대기·지연"(R-4). 사용자 확인 7.4 #4 |
| B4 | 이동시간 행렬은 `buildMatrix(현재 위치, 후보 + 보조 지점(귀가지, 마지막 동결 항목), transport)` 1회. 귀가지는 sentinel `PlaceCandidateDto`(`LOCAL_POI`, `placeRefId=0`, 이름 `귀가지`) | 포트 변경 금지(ports 7.4 #1). edit 의 앵커 항목 기법과 같다. ④에 공지(7.5 #3). `FakeTravelTimeService` 는 모든 쌍을 담아 문제없음 |
| B5 | 전체 재계획 시 헤더 `departureTime := currentTime(+09:00)`, `originTravelMin := 현재 위치→첫 항목`, `origin`·`originName` 불변 | 2.7. 이후 EDT-02 앵커가 과거 시각으로 되돌아가는 것을 막는다. `EditCommit.departureTime` 필요 |
| B6 | 엔진은 `departure ≤ startTime` 인 `lockedItems` 만 고정으로 인정한다(무효 슬롯 무시) | "고정 구간은 계획 시작 전에 끝나 있다"는 의미를 입력 검증으로 만든 것. 오케스트레이터가 `currentTime ≥ 마지막 동결 출발` 을 400 으로 보장하므로 정상 경로에서는 모두 유효. 기존 AC-L1 을 수정 없이 통과시킨다 |
| B7 | WEATHER = 카테고리 `TRAIL`·`SIGHTSEEING` 후보 제외, 0건이면 제외하지 않음 | `PlaceCandidateDto` 에 실내 여부가 없다. ④와 합의 전 임시 규칙(TODO-01 6주차 "기준은 ④와 합의"). 서버는 날씨를 자동 판단하지 않는다 |
| B8 | `targetItemId` 는 형식만 검증하고 읽지 않는다 | `UNAVAILABLE` 후순위(AT-15). 존재 검증을 하지 않아 오류를 늘리지 않는다 |
| B9 | 자유 텍스트: `reasonCodes` 가 비어 있고 텍스트가 있을 때만 `interpretReplan` 1회, 결과가 빈 목록이면 400, `LLM_CALL_FAILED` 는 502 전파 | 재계획할 코드가 없어 "경고만 남기고 진행"이 불가능하다. 제안 응답에 해석 결과 `reasonCodes` 를 실어 확정이 같은 코드를 쓰게 한다(AT-02) |
| B10 | 해석 결과의 `UNAVAILABLE` 은 제거하고, 남는 것이 없으면 `MSG_UNAVAILABLE` 400. 명시 코드의 `UNAVAILABLE` 은 400 | 후순위 사유 때문에 나머지 사유까지 버리지 않는다 |
| B11 | `reason_text` 컬럼 = 요청 자유 텍스트 원문, 변경 이유 템플릿 문장은 저장하지 않는다 | DB 설계서 `reason_text` 정의. 템플릿은 `reason_codes` 로 재생성 가능 |
| B12 | `reasonCodes` 는 중복 제거 후 `ReplanReason` 선언 순서로 정규화한다 | 같은 집합이면 같은 결과·같은 저장값(AT-02) |
| B13 | `transport`(PREFER_TRANSIT)는 `journey.transport` 에 저장하지 않는다 | 요청 범위 밖. 이후 편집은 기존 `journey.transport` 를 쓴다(7.4 #6) |
| B14 | 재계획 입력의 `walkLevel`·`restMin`·`companion` 은 세션, `transport` 는 `Journey`, `staminaLevel` 은 프로필 | 생성 흐름(`PlanInputAssembler.assemble`)과 같은 값. 재계획이 생성과 다른 입력을 쓰지 않게 한다 |
| B15 | `currentTime` 은 일정 날짜(Seoul)와 같은 날이어야 한다 | 하루 일정만 생성된다(`JourneyAssembler`). 다른 날짜는 항상 마감 초과가 되어 원인을 알기 어렵다 |
| B16 | 새 구간이 비면 동결 항목이 있어도 400 | 남은 일정을 전부 지우는 동작은 재계획이 아니라 EDT-02 REMOVE(R-5) |
| B17 | 제안~확정 사이 상태가 바뀌면 결과가 다를 수 있다(오류 아님) | AT-02 가정(서버 미보관). `commit` 의 지문 검증은 확정 요청 자체의 읽기~쓰기 사이만 지킨다 |
| B18 | 응답시간 10초 이내는 Fake 포트에서 검증, 실제 포트는 9주차 실측 | TODO-01 6주차 확인 사항 |

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | 오케스트레이터 | 재계획 클래스의 패키지(`journey/replan` vs 지시서의 `journey/edit`) | `journey/replan`(기존 테스트 수정 0건). `journey/edit` 를 원하면 `EditDependencyRulesTest` 허용 목록에 `ConditionExtraction`(+`PlanInputAssembler`) 한 줄씩 추가(7.2 ①) |
| 2 | 오케스트레이터 | `EditCommit` 에 `departureTime` 을 더하는 것 | 더한다(전체 재계획 헤더). 원치 않으면 `commit` 이 `REPLAN` 이고 `firstChangedIndex==0` 일 때 `items[0].arrival − originTravelMin` 으로 파생(암묵적이라 비권장). 출발 시각을 건드리지 않으면 AC-RP-F5 를 "불변"으로 바꾸고 7.4 #3 의 한계가 커진다 |
| 3 | ② 후속 | 재계획 직후 같은 Journey 의 EDT-02 가 앵커를 마지막 동결 항목의 출발 시각(또는 `departureTime`)으로 되돌려 대기 간격이 사라질 수 있음 | `EditPlanner` 는 이번 슬라이스에서 변경 금지. 후속 제안: 앵커 시각을 `max(앵커 출발, 변경 구간 첫 항목의 저장된 도착 − 이동 − 휴식)` 로 하거나 현재 시각을 저장 |
| 4 | ② ① | 연결 지점의 간격을 휴식으로 표기하지 않는 규칙(R-4)·이동값 클램프(B3) | 계약 JSON `description` 에 명시. 화면이 모든 인접 쌍에 휴식 공식을 쓰면 연결 지점만 "대기" 로 보임 |
| 5 | ② | `targetItemId` 의 의미(UNAVAILABLE) | 읽지 않음. UNAVAILABLE 을 구현할 때 대상 항목 제외·필터를 이 필드로 정한다 |
| 6 | ②·① | PREFER_TRANSIT 를 `journey.transport` 에 저장할지 | 저장하지 않음. 저장하려면 `Journey.changeTransport`(메서드 추가)와 `EditCommit.transport` 한 줄 + 확정 AC 1건 |
| 7 | ② ③ | REDUCE_WALK 가 세션 `EASY` 에서 효과가 없는 점 | 허용(2.9). 효과를 내려면 `staminaLevel` 한 단계 하향을 추가하는 안이 있으나 의미 확인 필요 |
| 8 | ④ | WEATHER 의 실내 판정 기준 | 임시 규칙(`TRAIL`·`SIGHTSEEING` 제외). `PlaceCandidateDto` 에 실내 여부 필드가 생기면 resolver 한 곳만 교체 |
| 9 | ② 7주차 | PENDING 고착·인메모리 최신 편집 레지스트리 | edit 7.4 #12 와 같은 후속 정리 |
| 10 | ③ | AT-12 낮은 평점 제외 기준 | 이번에 하지 않음. 엔진의 가중치 훅 그대로 |
| 11 | 오케스트레이터 | 계산 한 곳이 `PlanInputAssembler.assemble` 을 쓰지 않고 입력을 직접 만드는 중복(기본값 규칙 4줄) | orchestration 변경 금지라 감수. 오버로드가 허용되면 합친다(orchestration.handoff 7.5 #4) |

### 7.5 다음 슬라이스·담당 인계

1. **① 프론트(MSW·화면):**
   - 계약 JSON 2개(7.8 #1). 제안 응답의 **`reasonCodes`(CSD 5필드 + 1)를 확정 요청의 `reasonCodes` 로 그대로 보낸다**(텍스트만 보내면 서버가 해석을 다시 하여 결과가 달라질 수 있다). 확정은 제안 때와 **같은 `currentTime`·`currentLat/Lng`** 를 보낸다.
   - 응답의 `reasonText` 는 서버가 만든 변경 이유 문장이고, 요청의 `reasonText` 는 사용자 자유 텍스트다. 이름이 같아 혼동하지 않게 한다.
   - 제안의 `after` 는 동결 구간(완료·건너뜀 항목, `itemId` 유지)과 새 구간(`itemId=null`) 전체다. `before` 와 나란히 비교 카드를 만든다.
   - **휴식 표기:** 새 구간 안의 인접 쌍은 `arrival(n+1) − departure(n) − travelTimeToNextMin(n)` 이 휴식이다. **동결 구간 마지막 항목 → 새 첫 항목 사이의 같은 값은 휴식이 아니라 "현재 시각까지의 대기·지연"** 이다(항상 0 이상). 화면은 이 간격을 휴식으로 표기하지 않는다.
   - 확정 후 `reasonStatus=PENDING` 이어도 **동결 항목의 이유는 표시**하고 `recommendReason==null` 인 항목만 "생성 중" 으로 둔다. 2~3초 간격 JRN-02 폴링으로 DONE/FAILED.
   - **남은 항목이 없으면 재계획 버튼을 숨긴다(권장).** 남은 일정이 없거나 카테고리 틀(트레일·식사·관광·체험)이 모두 채워졌으면 새 슬롯이 0개라 서버가 400(`MSG_NO_FIT`)으로 응답한다. 엔진 규칙 (2)를 유지하기로 했다(2026-10-16).
   - **연결 지점 이동시간 표시:** 마지막 동결 항목의 `travelTimeToNextMin` 은 `min(이동값, 새 첫 도착 − 동결 마지막 출발)` 이라 **화면 표시 이동시간이 실제 이동시간보다 짧을 수 있다**(현재 위치가 새 첫 장소에 가깝거나 대기가 짧은 경우).
   - 세션 보행 수준이 "쉬움"이면 `REDUCE_WALK` 칩은 결과를 바꾸지 못한다(칩 비활성·안내 권장). `UNAVAILABLE` 칩은 아직 400 이다. 단체버스 칩은 서버에서 제거됐다.
   - 오류: 400 은 메시지로 구분(2.2 표: 사유 선택 필요 / 지원하지 않는 사유 / 현재 시각 / 후보 없음 / 시간 부족), 409 `EDIT_CONFLICT` 는 일정을 다시 불러온다, 502 는 재시도.
2. **③ Step A'·Step E:** `ConditionExtraction.interpretReplan(reasonText)` 는 코드가 없고 텍스트만 있을 때 **요청당 최대 1회**, 트랜잭션 밖에서 호출된다. 빈 목록(해석 불가)이면 서버가 400 으로 응답하고 `LLM_CALL_FAILED` 는 502 로 전파한다. 반환에 `UNAVAILABLE` 이 섞여도 서버가 제거한다. Step E 는 확정 후에도 같은 `generate(전체 슬롯 TimelineDto, 빈 후보)` 를 **전체 슬롯(동결 포함)** 으로 1회 호출하고 결과 중 새 항목 seqNo 만 저장하므로 성공한 슬롯만 반환해도 된다. 입력의 첫 슬롯들은 이미 다녀온 장소(완료 구간)일 수 있다.
3. **④ 이동시간·장소:** `TravelTimeService.buildMatrix` 의 후보 목록 끝에 **보조 지점**이 붙어 올 수 있다 — 귀가지(좌표만 의미, `placeType=LOCAL_POI`, `placeRefId=0`, 이름 `귀가지`)와 마지막 동결 항목(실제 저장된 장소). 두 지점의 구간(`후보→귀가지`, `마지막 동결→후보`)을 누락 없이 담아야 한다(포트 계약의 "구간 빠짐없이"). `origin` 은 사용자의 현재 위치이며 저장되지 않는다. `returnPoint` 인자(ports 7.4 #1)는 이번에도 만들지 않았다. **`FakeTravelTimeService` 로는 이 모양의 호출을 실제 구현이 처리하는지 확인할 수 없으므로 9주차 실측 항목에 넣는다**(귀가지 sentinel `LOCAL_POI:0` + 마지막 동결 항목을 같은 호출에 붙인 행렬, 구간 누락 여부·`placeRefId=0` 처리). WEATHER 의 실내 판정 기준(임시: `TRAIL`·`SIGHTSEEING` 제외)을 `PlaceCandidateDto` 로 표현할 수 있는지 합의가 필요하다.
4. **통합 담당:** 7.8.
5. **7주차:** 진행 중 Journey 1개 제한, 프로필 갱신 규칙, PENDING 고착 정리, 7.4 #3(앵커 시각).

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호 0070~0073)

#### ADR-0070

```markdown
# ADR-0070: 재계획은 JourneyEngine.plan 에 lockedItems(접두 구간 동결)를 넘기고, 제안과 확정은 같은 계산 함수 하나를 쓴다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

여행 중 지연·피로·날씨가 바뀌면 현재 위치·시각에서 남은 일정을 다시 짜야 한다. 편집(ADR-0060)은 사용자가 정한 순서를 보존하는 시각 배정이지만 재계획은 후보 재선택·식사·체력 상한이 필요해 `JourneyEngine.plan` 이 맞다. `PlanInputDto.lockedItems` 는 있으나 엔진이 읽지 않았고 기존 AC-L1 이 "무시"를 고정한다. 포트(`TravelTimeService`)는 `returnPoint` 를 받지 않고 변경할 수 없으며, 서버는 제안을 보관하지 않는다(AT-02).

## 결정 (Decision)

`plan()` 은 `departure ≤ startTime` 인 `lockedItems` 를 고정 구간으로 보고 같은 장소를 제외하고 채워진 카테고리를 건너뛰며 식사 창·총 탐방 상한에 합산한 뒤 새 슬롯만 돌려준다. 고정 슬롯이 없으면 기존 코드 경로를 그대로 탄다. 오케스트레이션은 `ReplanPlanner.plan` 한 곳에서 입력을 조립하고(제안=확정), 귀가지·마지막 동결 항목은 후보 목록 뒤 보조 지점으로 붙여 `buildMatrix` 를 한 번만 부른다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: FixedOrderScheduler(편집용)로 남은 구간을 재배정
- **장점**: 새 엔진 코드가 필요 없다.
- **단점**: 후보 재선택·식사·체력 상한이 없어 "다시 짜기"가 아니다.
- **채택하지 않은 이유**: 재계획의 목적(사유 반영 재선택)을 충족하지 못한다.

### 대안 2: `TravelTimeService` 에 `returnPoint` 오버로드 추가
- **장점**: 보조 지점 기법이 필요 없다.
- **단점**: 포트·Fake·실제 구현을 바꾸고 ④와 재합의가 필요하다.
- **채택하지 않은 이유**: 포트 변경 금지. 보조 지점으로 같은 효과를 낸다.

### 대안 3: 고정 슬롯을 무조건 처리(유효성 규칙 없음)
- **장점**: 규칙이 단순하다.
- **단점**: 계획 시작 이후에 끝나는 슬롯과 새 구간이 겹치고 기존 AC-L1 기대값이 바뀐다.
- **채택하지 않은 이유**: 입력 모순을 조용히 처리하지 않고 무시 규칙으로 정의하며 기존 테스트를 보존한다.

## 결과 (Consequences)

### 긍정적 효과
- 제안과 확정이 같은 입력을 쓰고 포트·DTO 변경이 없다. 기존 엔진 테스트가 수정 없이 통과한다.
- 동결 구간 정의(ADR-0063)를 편집과 재계획이 공유한다.

### 부정적 효과
- 연속 이동 상한이 연결 구간에 적용되지 않고 총 탐방 상한에서 연결 이동이 빠진다(소폭 허용 오차).
- 재계획 입력 조립이 `PlanInputAssembler` 와 일부 중복된다.

### 리스크
- ④ 구현이 후보 수에 따라 먼 구간을 생략하면 보조 지점 구간이 빠질 수 있다 → 포트 계약("누락 금지")과 AC-RP-F10 으로 감지.
```

#### ADR-0071

```markdown
# ADR-0071: REDUCE_WALK 는 엔진 입력(walkLevel)이 아니라 후보 난이도 필터로 효과를 낸다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

TODO-01 6주차는 "REDUCE_WALK: walkLevel 한 단계 하향"을 정했으나 `JourneyEngine` 은 `walkLevel` 을 읽지 않고(AC-L2 가 고정) 보행 수준은 Step B(③)의 난이도 필터(`WalkLevel.allowedDifficulties`)로만 소비된다. 포트·엔티티는 바꿀 수 없다.

## 결정 (Decision)

`ReplanIntentResolver` 가 `walkLevel` 을 한 단계 낮추고, 같은 `allowedDifficulties()` 로 `PlanInputDto.candidates` 를 거른다(`difficulty == null` 은 통과). 엔진은 바뀌지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 엔진이 walkLevel 로 난이도를 걸러내도록 변경
- **장점**: 입력만으로 의미가 완결된다.
- **단점**: 기존 엔진 계약·AC-L2 와 충돌하고 ③의 필터와 책임이 겹친다.
- **채택하지 않은 이유**: 호환 경계 위반.

### 대안 2: REDUCE_WALK 를 체력 한 단계 하향(staminaLevel)으로 구현
- **장점**: 세션이 EASY 일 때도 결과가 바뀐다.
- **단점**: 체력은 프로필 속성이라 "걷기 줄이기"와 의미가 다르다.
- **채택하지 않은 이유**: 팀 확인 전 범위 밖(7.4 #7).

## 결과 (Consequences)

### 긍정적 효과
- ③과 같은 기준 함수를 쓰므로 의미가 일치하고 엔진·포트 변경이 없다.

### 부정적 효과
- 세션 보행 수준이 EASY 이면 REDUCE_WALK 가 결과를 바꾸지 못한다(UI 안내 필요).

### 리스크
- ③이 난이도 필터 기준을 바꾸면 resolver 의 필터와 어긋날 수 있다 → 같은 `allowedDifficulties()` 를 쓰는 것으로 완화.
```

#### ADR-0072

```markdown
# ADR-0072: 자유 텍스트 해석 결과를 제안 응답에 실어 확정 요청이 코드로 보내게 한다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

서버는 재계획 제안을 보관하지 않고 확정 때 같은 입력으로 재계산한다(AT-02). 자유 텍스트를 다시 해석하면 LLM 결과가 달라져 제안과 확정이 어긋난다.

## 결정 (Decision)

`ReplanProposalResponseDto` 에 해석 결과 `reasonCodes` 를 더하고(CSD 5필드 + 1), 확정 요청에 `reasonCodes` 가 있으면 `interpretReplan` 을 호출하지 않는다. 코드가 비어 있고 텍스트만 있을 때만 요청당 1회 해석한다. 해석 결과가 빈 목록이면 400, `LLM_CALL_FAILED` 는 502 로 전파한다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 서버가 제안을 캐시(보관)
- **장점**: 확정이 제안과 반드시 같다.
- **단점**: 저장소·만료·다중 인스턴스 문제가 생기고 AT-02 결정과 어긋난다.
- **채택하지 않은 이유**: YAGNI.

### 대안 2: 해석 실패를 경고로 두고 코드 없이 진행
- **장점**: 오류가 줄어든다.
- **단점**: 재계획할 코드가 없어 의미 있는 계산이 불가능하다.
- **채택하지 않은 이유**: 빈 결과는 400 으로 사용자가 사유를 고르게 한다.

## 결과 (Consequences)

### 긍정적 효과
- 확정에서 LLM 을 다시 부르지 않아 결정론과 비용이 보장된다.

### 부정적 효과
- 화면이 응답의 `reasonCodes` 를 확정에 전달해야 한다(①에 공지).

### 리스크
- 클라이언트가 텍스트만 보내면 결과가 달라질 수 있다 → 문서화하고 AC-RP-P4 로 동작을 고정.
```

#### ADR-0073

```markdown
# ADR-0073: 재계획의 동결 구간 연결은 시각을 보존하고 이동값만 갱신하며, 전체 재계획 때만 출발 시각을 현재 시각으로 옮긴다

**날짜**: 2026-10-15
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

완료 구간의 시각은 이미 지난 일이라 바꿀 수 없고 새 구간은 현재 위치·시각에서 시작한다. 두 구간 사이에는 "현재 시각까지의 대기"가 생긴다. `Journey` 에는 귀가지 컬럼이 없고 `origin` 이 귀가지를 겸하며, 이후 편집은 `departureTime`·동결 항목 출발 시각을 앵커로 쓴다.

## 결정 (Decision)

동결 항목의 시각·순서·완료 상태는 바꾸지 않고 연결 항목의 이동값만 `min(이동시간, 간격)` 으로 갱신한다(간격 ≥ 0). 완료 항목이 없는 전체 재계획이면 `departureTime` 을 `currentTime` 으로, 출발 이동을 현재 위치→첫 항목으로 갱신하고 `origin` 은 바꾸지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 새 구간 시작을 연결 항목 출발 시각에 붙인다(현재 시각 무시)
- **장점**: 간격이 없다.
- **단점**: 이미 지난 시각으로 일정이 배정된다.
- **채택하지 않은 이유**: 재계획의 목적(현재 시각부터)에 어긋난다.

### 대안 2: 전체 재계획에서 `origin` 도 현재 위치로 덮어쓴다
- **장점**: 출발 이동과 좌표가 일치한다.
- **단점**: 귀가지가 함께 바뀐다.
- **채택하지 않은 이유**: 귀가지가 사라진다.

## 결과 (Consequences)

### 긍정적 효과
- 지난 구간은 항상 읽기 전용이고 새 구간만 바뀌며, 간격은 항상 0 이상이다.

### 부정적 효과
- 연결 지점의 간격은 휴식이 아니라 대기라 화면이 구분해야 한다.

### 리스크
- 재계획 직후 경계 항목을 바꾸는 EDT-02 가 대기 간격을 지울 수 있다(7.4 #3).
```

### 7.7 단계별 산출물 · 작업 분배 · 허용 경로 매트릭스

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| A-1 계약·뼈대 (S2) | 구현 | 2.3 DTO 3개(완전한 정의), `EditCommit` 확장+보조 생성자, `journey/replan` 클래스 뼈대(본문 `throw new UnsupportedOperationException("S4")`, 생성자·`@Bean` 은 예외 없음), `JourneyEditController` 메서드 2개, `JourneyEditOrchestrator` 생성자·위임 메서드, `PlanInputAssembler` 상수 3개 public, `MealPlanner` 6인자 오버로드(5인자 동작 위임, `fixed` 미사용) | `compileJava`·`compileTestJava`, 기존 테스트 전부 통과, 새 빈이 `fake` 컨텍스트에 로드 |
| S3 (QA RED) | QA | 6장 전 AC, 6.0 지원 클래스, (오케스트레이터) 계약 JSON 2개 선행 | 컴파일 성공 + 행동 테스트가 assertion/UOE 로 실패. 이미 통과해야 하는 것: AC-RP-D1~D7, L1(뼈대 기준), L9·L10, Y1, X1~X3 |
| A-2 로직 (S4) | 구현 | 순수 로직: 엔진 `lockedItems`(`JourneyEngine`·`MealPlanner`), `ReplanIntentResolver`·`ReplanReasonText`·`ReplanRequestValidator`·`ReplanPlanner`·`ReplanOrchestrator`, `JourneyEditService.commit` 확장·`JourneyEditRecords.reasonCodesOf`, 오케스트레이터 위임 | 단위·WebMvc AC GREEN, Docker 불필요한 `check` 통과 |
| B 영속 (S5) | 구현 | 새 JPQL·마이그레이션 없음. 통합 AC 전부(Testcontainers) GREEN 만들기 위한 수정(`commit` 헤더·스냅샷·잠금 경합 등) | 모든 AC GREEN, `./gradlew check`(JaCoCo LINE·BRANCH ≥ 80%) |

**Flyway 불필요 확인:** `journey_edit_log`(edit_type `replan`·reason_codes·reason_text·스냅샷)·`journey_item.added_via='replan'`·`journey.departure_time` 모두 V1 에 있다(3장). 필요해지면 V30~V39 이고 통합 요청으로 적는다(현재 불필요).

**파일 경로** (메인 `server/src/main/java/com/npjourney/`) 와 단계별 변경, 허용 경로 판정:

| 파일 | 변경 | A-1 | A-2 | B | 허용 경로 판정 |
|---|---|---|---|---|---|
| `journey/dto/ReplanRequestDto`·`ReplanConfirmRequestDto`·`ReplanProposalResponseDto` | 신규 | O | | | 허용(journey, 새 파일) |
| `journey/dto/EditCommit` | 구성요소 3개·보조 생성자 추가 | O | | | 허용(기존 호출부 호환, 시그니처 추가만) |
| `journey/replan/{ReplanOrchestrator, ReplanPlanner, ReplanIntentResolver, ReplanReasonText, ReplanRequestValidator, ReplanContext, ReplanInput, ReplanPlan}` | 신규 패키지 | 뼈대 | 로직 | | 허용(journey, 기존 경계 테스트가 스캔하지 않음) |
| `journey/edit/JourneyEditOrchestrator` | 생성자 1개·메서드 2개 추가(기존 7인자 유지) | O | | | 허용(journey 기존 클래스: 추가만) |
| `journey/controller/JourneyEditController` | 메서드 2개 추가(필드 불변) | O | | | 허용 |
| `journey/service/JourneyEditService` | `commit` 본문 확장(3줄) | | O | 검증 | 허용(시그니처·edit 동작 불변, 7.1 P4) |
| `journey/service/JourneyEditRecords` | 메서드 1개 추가 | | O | | 허용 |
| `pipeline/engine/JourneyEngine` | `lockedItems` 분기(private 메서드·private record 추가) | | O | | 허용(engine 추가만, 새 파일 없음) |
| `pipeline/engine/MealPlanner` | 6인자 `insertMeals` 오버로드 + `insertFor` 의 고정 FOOD 판정 | 시그니처 | 로직 | | 허용(engine 추가만, 기존 5인자 불변) |
| `pipeline/orchestration/PlanInputAssembler` | 상수 3개 접근 제한자 `public` | O | | | 허용(지시서가 열거한 범위, 값 불변) |
| `pipeline/{dto,port}`, `journey/{entity,repository,event}`, `session/**`, `user/**`, `place/**`, `theme/**`, `record/**`, `pipeline/{llm,search,client,fake}` | 변경 없음 | | | | 금지 영역 미접촉(`session`·`user` 는 서비스 메서드 호출만) |
| `build.gradle`, `ErrorCode`, `application*.yml`, `db/migration/V1__*`, `SecurityConfig` | 변경 없음 | | | | 핫스팟 미접촉(7.8 통합 요청에만 기록) |
| `docs/contracts/replan.{propose,confirm}.json`, `docs/adr/0070~0073`, `docs/design/handoff/replan.{handoff,tdd}.md` | 문서 | | | | 오케스트레이터·Architect 소관 |

**테스트** (`server/src/test/java/com/npjourney/`, **모두 새 파일**, 기존 테스트 수정 없음): `pipeline/engine/EngineLockedItemsTest`(L), `journey/replan/{ReplanIntentResolverTest, ReplanReasonTextTest, ReplanRequestValidatorTest, ReplanPlannerTest, ReplanOrchestratorTest}`(V·I·F·P·K 단위), `journey/service/JourneyEditServiceReplanTest`(A5·A7·Y), `journey/dto/EditCommitCompatibilityTest`(Y1), `journey/controller/JourneyEditControllerReplanWebMvcTest`(V·W7), `journey/contract/JourneyReplanContractFilesTest`(C), `journey/ReplanDependencyRulesTest`(D), `journey/integration/{ReplanIntegrationSupport, ReplanProposeIntegrationTest, ReplanConfirmIntegrationTest, ReplanStepEIntegrationTest, ReplanSecurityIntegrationTest, ReplanEffectIntegrationTest}` 및 `ScriptableConditionExtraction`·`ReplanPortStubs`·`ReplanFixtures`.

**검증 명령** (`server/` 에서; PowerShell 은 `.\gradlew.bat`):

```
./gradlew compileJava compileTestJava
./gradlew test --tests "com.npjourney.pipeline.engine.*" --tests "com.npjourney.journey.replan.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.*DependencyRulesTest"   # Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.*"                                                                                                                                  # Docker(Testcontainers) 필요
./gradlew test --tests "com.npjourney.pipeline.orchestration.*"                                                                                                                               # 회귀
./gradlew check                                                                                                                                                                               # 전체 3050건 + 신규 + JaCoCo
```

**리뷰 체크리스트(요약):** [ ] `pipeline/{dto,port}`·`build.gradle`·`ErrorCode`·`application*.yml`·`V1__*`·`SecurityConfig` 변경 없음, `pipeline/engine` 은 기존 두 파일에 추가만(새 파일 0, 금지 문자열 없음) [ ] `lockedItems` 가 비면 기존 경로 그대로(분기), `walkLevel` 미사용 [ ] 제안 경로에 쓰기 호출 0·`Clock` 미사용 [ ] 외부 호출(LLM·후보·이동시간)이 트랜잭션 밖이고 값싼 검증 뒤 [ ] `commit` 이 잠금 → 소유권 → 종료 → 지문 순서, edit 동작 불변 [ ] 로그·`event_log`·예외·`journey_edit_log` 에 현재 위치·메모 없음(`reason_text` 컬럼만 요청 텍스트) [ ] 새 `@Async`·`@TransactionalEventListener` 0 [ ] `journey/replan` 에 영속·트랜잭션 import 없음 [ ] 기존 테스트 파일 수정 0건.

### 7.8 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **계약 JSON 2개 작성 (오케스트레이터, S3 이전).** 공통: `ApiResultDto` 래퍼, `request.headers.Authorization = "Bearer <accessToken>"`, 모든 시각 `+09:00`, 값은 예시이고 테스트는 **키 집합**을 비교. 기존 `journey.*`·`edit.*` 키 불변.
   - **`replan.propose.json`** `id:"EDT-05"`, `POST /api/v1/journeys/{journeyId}/replan`, `body`(`reasonCodes`·`reasonText`·`currentTime`·`currentLat`·`currentLng`, 변형: 코드만/텍스트만/복합), `validation`(2.3 표). `responses.200.data`: `ReplanProposalResponseDto` 6키(`before[*]`·`after[*]` 18, `beforeTiming`·`afterTiming` 6, `reasonText`, `reasonCodes`). 변형: `variants.fullReplan`(완료 항목 없음, `afterTiming.departureTime == currentTime`), `variants.withFrozen`(동결 항목 `itemId` 유지·연결 항목 `travelTimeToNextMin` 변경·새 항목 `itemId:null`). `description` 에 "저장 없음, 동결 구간 불변, 새 구간의 휴식 관계식(`restMin` 명시), **연결 지점 간격은 휴식이 아니라 대기·지연**, 확정은 같은 `reasonCodes`·`currentTime`·좌표를 보낸다" 명시. `responses.400`(사유 없음·UNAVAILABLE·좌표·현재 시각·후보 없음·시간 부족)·`401`·`403`·`404`(Journey·세션)·`409`(종료)·`502`.
   - **`replan.confirm.json`** `id:"EDT-06"`, `POST …/replan/confirm`, 같은 `request`, `responses.200.data` = JourneyResponseDto 17키(`reasonStatus:"PENDING"`, 동결 항목 이유 있음, 새 항목 null, 새 항목 `addedVia:"REPLAN"`). `409` 두 종류(종료·`EDIT_CONFLICT`).
2. **ADR:** 7.6 의 네 초안을 `docs/adr/0070-…` ~ `0073-…` 으로 작성하고 `docs/adr/README.md` 색인에 추가(번호대 `0070~0079`).
3. **새 ErrorCode:** 필요 없음(`INVALID_REQUEST`·`INVALID_STATUS_TRANSITION`·`EDIT_CONFLICT`·`SESSION_NOT_FOUND`·`LLM_CALL_FAILED`·`ROUTE_CALL_FAILED` 로 충분). 후보 0건 전용 코드는 신설하지 않는다(2026-10-10 결정).
4. **`application.yml`·`build.gradle`·`SecurityConfig`·Flyway:** 변경 불필요(새 의존성 없음, V30~V39 미사용).
5. **`EditDependencyRulesTest` 허용 목록(선택, 기본안은 변경 없음):** `EditPlanner` 의 복제 상수(18:00·15·30)는 이 슬라이스에서 **그대로 남겼다**. 통합 담당이 AC-ED-D4 허용 목록(`import com.npjourney.pipeline.orchestration.PlanInputAssembler;` 한 줄 추가)과 함께 정리 여부를 결정한다. 재계획 클래스를 `journey/edit` 에 두려면 `import com.npjourney.pipeline.port.ConditionExtraction;` 도 더한다(7.2 ①). `PlanInputAssembler` 의 상수 3개는 이 슬라이스에서 public 으로 바꿨다.
5-1. **AC-M5 기대값 변경(이 슬라이스에서 수행, 사용자 승인 2026-10-16):** `ConditionStructureRulesTest.onlyRefineServiceInjectsConditionExtraction` 의 기대값과 DisplayName 만 `[ReplanOrchestrator.java, SessionRefineService.java]` 로 바꿨다(7.2 ④). session 소유자는 "LLM 해석 호출 지점이 둘"임을 알고 있어야 하며, 합치려면 `SessionRefineService` 에 재계획 해석 메서드를 두는 후속 변경이 필요하다.
6. **`docs/architecture/JourneyEngine규칙.md` 갱신:** 3장 규칙 표에 `ENG-LK-01`~`ENG-LK-08`(2.5 표)과 대응 테스트(AC-RP-L1~L10) 추가, 4장 "알려진 한계"의 `lockedItems`·`returnPoint ≠ origin` 줄을 "재계획에서 처리(보조 지점)"로 바꾸고 "연속 이동 상한은 연결 구간에 적용하지 않는다·총 탐방 상한에서 연결 이동은 빼지 않는다·`departure ≤ startTime` 인 고정 슬롯만 인정한다·REDUCE_WALK 는 후보 필터로 효과를 낸다" 추가, 5장 `JourneySequencer.select` "다시 볼 시점" 칸에 "6주차 재사용 불필요, 계속 보류" 기록.
7. **문서 갱신 PR(서버 PR 과 분리):**
   - API 설계서: EDT-05·06 의 코드값 8개 → 6개(`KEEP_GROUP_BUS`·`SWITCH_INDIVIDUAL` 삭제)·단체버스 칩 문구 삭제·`group_meta` 읽기 삭제, 반환 DTO 에 `reasonCodes` 추가, 컨트롤러 → 서비스 표기를 `JourneyEditController → JourneyEditOrchestrator → ReplanOrchestrator`, 주요 에러코드에 `UNAUTHORIZED`·`FORBIDDEN`·`SESSION_NOT_FOUND`·`INVALID_STATUS_TRANSITION`·`EDIT_CONFLICT`·`LLM_CALL_FAILED`·`ROUTE_CALL_FAILED` 추가, 벨리데이션(코드·텍스트 둘 중 하나·위도·경도 범위·UNAVAILABLE 400·`reasonText` 500자), 03 DTO 시트의 `ReplanRequestDto`·`ReplanProposalResponseDto`(+`reasonCodes`)·04 코드값 시트의 `ReplanReason`, EDT-06 "Journey.replaceItemsFrom" → `commit` 재사용, 05 시트의 `LLM_CALL_FAILED` 발생 API 에 EDT-05 확정.
   - CSD v3: 5.1 `ReplanReason` 8 → 6, 5.2 `ReplanProposalResponseDto` 에 `reasonCodes`, 8.x `ReplanIntentResolver.resolve` 의 책임(REDUCE_WALK = 난이도 필터, SWITCH_INDIVIDUAL 삭제), 9.x/10.2 `JourneyEditService.proposeReplan/confirmReplan`·`JourneyOrchestrator.replan` → `ReplanOrchestrator`, F10 표.
   - TODO-01 6주차 체크(완료 항목 표기, 가정 B1~B18 링크), `edit.handoff` 7.5 #4 처리 완료 표시.
8. **① 프론트:** 7.5 #1. **③ 인계:** 7.5 #2. **④ 인계:** 7.5 #3(보조 지점 포함 후보 목록, WEATHER 기준 합의).
