# Handoff Spec: orchestration (JRN-01 실제 생성 흐름 — 스텁 교체)

- **슬라이스:** `orchestration` (TODO-01 4.10절) / **작성일:** 2026-10-09 / **작성:** Architect (S1 DESIGN)
- **근거 문서:** TODO-01 2장(D1~D3)·3장·4.10절·5장, `engine-1.handoff.md` 2.1·2.3·2.4·2.6·2.7·7.4 #6·8.5, `ports.handoff.md` 2.1~2.6·7.4 #3·#11, `session.handoff.md` 2.4·2.5·4.2·7.2 A9·A12·A13·8.2 #5, CSD v3 8.2·9.2·10.2·11.1, API 설계서 v1.2 JRN-01(485~505행)·에러코드표, `db_schema_v6.sql`(`journey`·`journey_item`), 현재 코드(`journey/**`, `session/**`, `user/**`, `pipeline/**`, `auth/security/JwtConfig`, `common/**`), `docs/contracts/journey.stub.json`, 기존 테스트(`journey/**`, `session/integration/SessionIntegrationTestSupport`, `pipeline/contract/PortContractAssertions`)
- **충돌 우선순위:** v6 결정(TODO-01 2장) > 오케스트레이터(사용자 승인) 확정안 > 머지된 Handoff(auth·session·ports·engine-1) > 최신 문서 > 이전 문서. 충돌 처리는 7.2.
- **범위:** JRN-01 `POST /api/v1/journeys` 를 스텁에서 실제 생성 흐름(세션 확인 → B → 조립 → C → D → 조립 → 저장)으로 교체. `pipeline/orchestration/**` 신설, `journey/{service,entity,dto,controller}` 보강, 스텁 3종·스텁 테스트 3종 삭제.
- **범위 밖:** Step E(추천 이유, `reasonStatus=PENDING` 저장만 → journey-read), JRN-02~06, EDT-*, 체력·식사·휴식 슬롯(engine-2), `returnPoint ≠ origin`·`lockedItems`(replan), 실제 ③④ 구현체, 1박2일 숙박 일정.
- **금지(병렬·핫스팟):** `session/**`·`user/**`·`pipeline/{engine,port,dto,fake}/**` 수정 금지(호출만). `build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig` 수정 금지(통합 요청 8.5).

---

## 1. 도메인 용어집

- **JourneyOrchestrator:** `create(sessionId)` 한 메서드로 Step B→C→D 와 조립·저장을 순서대로 부르는 `@Service`. **트랜잭션이 없다.**
- **일정 창(ScheduleWindow):** 일정 날짜와 출발·귀가 마감 시각(`OffsetDateTime`, `+09:00`). 세션의 `date`, `availableTimeStart/End` 에서 기본값을 채워 만든다.
- **조립된 입력(AssembledPlanInput):** `PlanInputDto` 와 `originName`(응답·저장용 출발지 이름)을 묶은 값.
- **출발지 체인:** 출발 좌표 결정 순서. 세션 좌표 → `GeocodeClient` → 권역 대표 좌표(2.5).
- **권역 대표 좌표(RegionAnchors):** 권역별 이름·좌표 상수. 출발지를 알 수 없을 때의 마지막 폴백. 값은 가정(7.3 A1).
- **후보 없음 거절:** `CandidateSetDto.candidates` 가 비어 Journey 를 만들지 않고 오류로 응답하는 것. `stage` 가 `THEME_FALLBACK` 인지와 무관하다.
- **빈 타임라인 거절:** 엔진이 `slots=[]` 를 돌려줘 Journey 를 만들지 않고 오류로 응답하는 것(가용 시간 안에 방문할 장소가 없음).
- **소유자 미연결 Journey:** `JourneyAssembler` 가 만든 직후의 `Journey`(`user`·`session` 이 null). `JourneyService.save` 가 `assignOwner` 로 참조를 연결한 뒤에만 저장된다.
- **display_ms:** `create` 시작부터 `save` 반환까지의 경과 시간(ms). 추천 이유 완료 시간(`reason_ms`)은 4주차 범위.
- **PENDING 저장:** Step E 를 실행하지 않고 `reason_status='PENDING'`, 모든 `recommend_reason=NULL` 로 저장하는 것. 이 슬라이스에서는 **아무도 DONE 으로 바꾸지 않는다**(7.5 #1).

---

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

| API-ID | Method | Path | 인가 | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|---|
| JRN-01 | POST | `/api/v1/journeys` | 세션·본인 소유 = 유효한 토큰 + 본인 세션 | `JourneyCreateRequestDto{sessionId}` (변경 없음) | **201** `ApiResultDto<JourneyResponseDto>` (17필드, 변경 없음) | 400 `INVALID_REQUEST`(sessionId 누락 / 가용 시간 역전 / 후보 없음 / 빈 타임라인), 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `SESSION_NOT_FOUND`, 502 `ROUTE_CALL_FAILED`(④ 극단 실패 전파), 500 `INTERNAL_ERROR` |

- 엔드포인트·`JourneyController` 매핑·`ApiResultDto.ok` 래핑·201·`JourneyCreateRequestDto`·`JourneyResponseDto`/`JourneyItemResponseDto`/`JourneyEndpointDto`/`JourneyTimingDto`/`RouteSegmentDto` 의 **필드 이름·타입·개수는 바뀌지 않는다**(session.handoff 2.4). 바뀌는 것은 값 규칙뿐이다(2.8, 계약 JSON 규칙 8.5 #1).
- `/api/v1/journeys` 는 `PublicEndpoints` 에 없어 `anyRequest().authenticated()` 에 걸린다(코드 확인). **보안 설정 변경 없음.**
- 사용자 식별은 `CurrentUserProvider.require().userId()` 뿐이다. `X-User-Id` 헤더·body 의 `userId` 는 읽지 않는다.

### 2.2 에러 우선순위

① 토큰(401, 필터) → ② body `sessionId` 필수(400, Bean Validation) → ③ 세션 조회 404 → ④ 소유권 403 → ⑤ 가용 시간 검증 400 → ⑥ Step B 후 후보 없음 400 → ⑦ Step C·D 후 빈 타임라인 400 → ⑧ 저장.
소유권(④)이 시간 검증(⑤)보다 먼저라서 **남의 세션은 내용과 무관하게 403** 이다(정보 노출 방지).

### 2.3 `JourneyOrchestrator.create(String sessionId) → JourneyResponseDto` 단계표

| # | 단계 | 수행 | 외부 호출 | 트랜잭션 | 실패 시 응답 |
|---|---|---|---|---|---|
| 1 | 세션 확인 | `SessionConditionService.getOwnedSession(sessionId)` 재사용. 반환 엔티티의 **LAZY 연관(`user`, `theme`)은 절대 접근하지 않는다**(스칼라·임베디드만) | DB 읽기 | 서비스 자체 readOnly 트랜잭션 안에서 끝남. 반환 후 엔티티는 detached | 404 `SESSION_NOT_FOUND` / 403 `FORBIDDEN` 그대로 전파(수정 금지) |
| 2 | 사용자 식별 | `currentUserProvider.require().userId()` | - | 없음 | `UNAUTHORIZED` 전파(필터가 이미 막으므로 방어용) |
| 3 | 일정 창 | `PlanInputAssembler.resolveWindow(session)` — **외부 호출 전 fail-fast** | - | 없음 | `end <= start` → 400 `INVALID_REQUEST`, 메시지 `INVALID_WINDOW_MESSAGE`. `IllegalArgumentException` 금지 |
| 4 | Step B | `candidateSearch.search(session)` | ③ | 없음 | DB 오류는 500 전파 |
| 5 | 후보 없음 판정 | `candidates().isEmpty()` | - | 없음 | Journey **미저장**. 400 `INVALID_REQUEST`(임시), 메시지 `NO_CANDIDATE_MESSAGE`. WARN 로그에 `stage`·`fallbackThemeIds` **개수만**. 교체 지점은 2.9 |
| 6 | PlanInput 조립 | `PlanInputAssembler.assemble(session, userId, window, candidates)` — 출발지 체인(`GeocodeClient`는 좌표 없고 문자열 있을 때만), 기본값, 프로필 `staminaLevel` 읽기 | ④ Geocode(조건부), DB 읽기(`UserProfileRepository.findById`, 리포지토리 자체 트랜잭션) | 없음 | `GeocodeClient` 예외는 계약 위반이므로 잡지 않고 500 전파 |
| 7 | Step C | `travelTimeService.buildMatrix(input.origin(), input.candidates(), input.transport())` | ④ | 없음 | `ROUTE_CALL_FAILED`(502) 그대로 전파 |
| 8 | Step D | `journeyEngine.plan(input, matrix)` | - | 없음 | 행렬 구간 누락 `IllegalStateException` 은 **잡지 않는다**(호출자·④ 버그 → 500 유지) |
| 9 | 빈 타임라인 판정 | `timeline.slots().isEmpty()` | - | 없음 | Journey **미저장**. 400 `INVALID_REQUEST`(임시), 메시지 `EMPTY_TIMELINE_MESSAGE` |
| 10 | 조립 | `JourneyAssembler.assemble(session, window, plan, timeline)` → 소유자 미연결 `Journey`+`JourneyItem` | - | 없음 | 계약 위반(`region` null 등)은 500 |
| 11 | 저장 | `journeyService.save(journey, userId, sessionId)` | DB 쓰기 | **짧은 `@Transactional`**: 소유자 참조 연결 → `saveAndFlush` → 응답 DTO 변환까지 | DB 예외는 롤백 후 500 |
| 12 | 로그 | INFO 1줄 `journey.create.display_ms=…` (2.10) | - | 없음 | - |
| 13 | 응답 | 컨트롤러가 201 + `ApiResultDto.ok(dto)` (기존 그대로) | - | - | - |

- Step E(`ReasonGeneration`)는 **호출하지 않는다.** `JourneyOrchestrator` 는 `ReasonGeneration` 에 의존하지 않는다.
- 같은 `sessionId` 로 여러 번 호출하면 **호출마다 새 Journey** 가 생긴다(멱등 아님, 7.3 A12).
- `create` 에 `@Transactional` 을 붙이지 않는다. `PlanInputAssembler`·`JourneyAssembler` 에도 없다.
- `ONE_NIGHT` 도 같은 날 하루 타임라인으로 계산한다(7.3 A6).

### 2.4 클래스 · 시그니처

패키지 루트 `com.npjourney`. 표기: **신규** / **수정**(메서드 추가·교체만) / **삭제**.

| 위치 | 클래스 | 구분 | 시그니처 · 책임 |
|---|---|---|---|
| `pipeline/orchestration` | `JourneyOrchestrator` | 신규 `@Service` | `public JourneyResponseDto create(String sessionId)`. 생성자 주입(Lombok `@RequiredArgsConstructor` 허용): `SessionConditionService`, `CurrentUserProvider`, `CandidateSearch`, `PlanInputAssembler`, `TravelTimeService`, `JourneyEngine`, `JourneyAssembler`, `JourneyService`. 상수 `public static final String NO_CANDIDATE_MESSAGE`, `EMPTY_TIMELINE_MESSAGE`. 사유별 오류 생성 메서드 `private static BusinessException noCandidate(String message)` — **교체 지점(2.9)** |
| | `PlanInputAssembler` | 신규 `@Component` | 주입: `Clock`, `GeocodeClient`, `UserProfileRepository`. `public ScheduleWindow resolveWindow(SessionCondition session)` / `public AssembledPlanInput assemble(SessionCondition session, String userId, ScheduleWindow window, List<PlaceCandidateDto> candidates)` / `static Integer restMinOf(RestLevel level)`(package-private). 상수 `public static final String INVALID_WINDOW_MESSAGE` |
| | `JourneyAssembler` | 신규 `@Component` | **순수 계산**(주입 없음, I/O 없음, 시계 없음). `public Journey assemble(SessionCondition session, ScheduleWindow window, AssembledPlanInput plan, TimelineDto timeline)` / `static String titleOf(ParkName region, DurationType durationType)`(package-private) |
| | `ScheduleWindow` | 신규 `public record` | `ScheduleWindow(LocalDate date, OffsetDateTime startTime, OffsetDateTime endTime)` — compact 생성자에서 3개 모두 `requireNonNull` |
| | `AssembledPlanInput` | 신규 `public record` | `AssembledPlanInput(PlanInputDto input, String originName)` — 둘 다 `requireNonNull` |
| | `RegionAnchors` | 신규 package-private `final class` | `static GeoPointDto pointOf(ParkName region)`, `static String nameOf(ParkName region)`. 값은 2.5 표. `ParkName` 전체를 덮는다 |
| | `OrchestrationConfig` | 신규 `@Configuration` | `@Bean JourneyEngine journeyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy)` 하나. **`StayTimePolicy`·`StayTimeProperties` 는 engine-1 의 `JourneyEngineConfig` 가 이미 등록했으므로 다시 등록하지 않는다.** **`Clock` 빈을 만들지 않는다**(`auth/security/JwtConfig` 의 UTC `Clock` 주입) |
| `journey/service` | `JourneyService` | 신규 `@Service` | 클래스 기본 `@Transactional(readOnly = true)`(CSD 11.1). 주입: `JourneyRepository`, `AppUserRepository`, `SessionConditionRepository`. **`@Transactional public JourneyResponseDto save(Journey journey, String userId, String sessionId)`** 한 메서드만 추가한다(조회·목록·상태·메모 등은 journey-read 슬라이스) |
| | `StubJourneyService`, `StubJourneyFactory` | **삭제** (S4) | 8.1 |
| `journey/entity` | `Journey` | 수정(메서드 추가) | 2.7 `recordDeparture`, `assignOwner` |
| | `JourneyItem` | 수정(메서드 추가) | 2.7 `schedule` |
| `journey/dto` | `JourneyResponseDto`, `JourneyItemResponseDto` | 수정(정적 변환 추가) | `public static JourneyResponseDto from(Journey journey)`, `public static JourneyItemResponseDto from(JourneyItem item)`. 매핑은 2.8. **필드·키 변경 없음** |
| `journey/controller` | `JourneyController` | 수정(주입 한 줄) | 필드 `StubJourneyService` → `JourneyOrchestrator`, 호출 `orchestrator.create(request.sessionId())`. 매핑·상태 코드·`@Valid` 그대로. Repository·엔티티 import 금지 |

- **`JourneyService.save` 가 CSD 9.2 의 `save(Journey)` 와 다른 이유:** `JourneyAssembler` 는 트랜잭션 밖이라 관리 상태 `AppUser`/`SessionCondition` 이 없다. 소유자 식별자(문자열 둘)를 같이 넘겨 저장 트랜잭션 안에서 참조를 연결한다(7.2 #4, ADR-0050).
- `pipeline/orchestration` 아래 **하위 패키지를 만들지 않는다**(`dto/` 를 두면 JaCoCo `**/dto/**` 제외에 걸려 측정을 우회한다 — engine-1 AC-G4 와 같은 이유). `pipeline/dto` 에 파일을 추가하지 않는다(기존 AC: DTO 11개).
- 의존 방향: `pipeline.orchestration` → `journey.service`·`journey.dto`·`journey.entity`·`session.service`·`user.repository`(PlanInputAssembler 한정). `journey.{service,entity,dto}` 는 `pipeline.*` 를 import 하지 않는다. `journey.controller` 는 `pipeline.orchestration.JourneyOrchestrator` 만 import 한다.

### 2.5 PlanInputDto 조립 규칙 (`PlanInputAssembler`)

**일정 창 (`resolveWindow`)** — 상수 `ZONE = Asia/Seoul`, `DEFAULT_START = 09:00`, `DEFAULT_END = 18:00`.

| 값 | 규칙 |
|---|---|
| `date` | `session.date` 가 있으면 그 값(과거 허용, AT-06). 없으면 `LocalDate.now(clock.withZone(ZONE))`(주입된 UTC `Clock` 을 서울로 변환. UTC 날짜가 아니다) |
| `startTime` | `date.atTime(session.availableTimeStart ?? 09:00).atZone(ZONE).toOffsetDateTime()` → 오프셋 `+09:00` |
| `endTime` | `date.atTime(session.availableTimeEnd ?? 18:00)` 같은 방식 |
| 검증 | `!endTime.isAfter(startTime)` 이면 `BusinessException(INVALID_REQUEST, INVALID_WINDOW_MESSAGE)`. 같은 시각도 오류. 한쪽만 값이 있어도 기본값과 비교한다(시작 19:00 + 종료 없음 → 18:00 과 비교해 오류). 자정 넘김은 지원하지 않는다 |
| `durationType` | `ONE_NIGHT` 여도 같은 날 `date` 로 계산(7.3 A6) |

**PlanInputDto 필드 (`assemble`)**

| 필드 | 값 | 비고 |
|---|---|---|
| `candidates` | `CandidateSetDto.candidates()` **그대로**(순서·원소 변경 금지) | |
| `origin` | 출발지 체인 결과(아래) | |
| `startTime` / `endTime` | `window` 값 | |
| `returnPoint` | `null` (→ DTO 가 `origin` 으로 대체) | `returnPoint ≠ origin` 은 범위 밖 |
| `restMin` | `restMinOf(session.restLevel)`: `null→null`, `BASIC→15`, `OFTEN→30` | 임시값(7.3 A3). engine-1 은 사용하지 않음 |
| `transport` | `session.transport ?? PRIVATE_CAR` | ports 7.4 #3 확정 |
| `walkLevel` | `session.maxWalkLevel ?? NORMAL` | ports 7.4 #3 확정 |
| `staminaLevel` | `userProfileRepository.findById(userId)` 의 `staminaLevel`, 프로필 없음/값 없음이면 `null` | 읽기 전용. AT-13 은 engine-2. `UserProfile`·`user.entity` 를 import 하지 않고 람다 추론으로 읽는다 |
| `companion` | `session.companion` 그대로(null 포함) | |
| `lockedItems` | `null` (→ 빈 목록) | |

**출발지 체인 (`origin`, `originName`)** — `lat`·`lng` 둘 다 non-null 일 때만 "좌표 있음"이다(한쪽만 있으면 없음 취급). `departurePoint` 는 `strip()` 후 비어 있지 않을 때만 "문자열 있음"이다.

| 세션 상태 | `GeocodeClient` | `origin` | `originName` |
|---|---|---|---|
| 좌표 있음 | **호출 안 함** | 세션 좌표 | 문자열 있으면 그 문자열, 없으면 `"출발지"`(7.3 A2) |
| 좌표 없음 + 문자열 있음 | `geocode(strip 한 문자열)` 1회 | 결과 있으면 `(lat, lng)`(`matchedAddress` 미사용), empty 면 권역 대표 좌표 | 입력 문자열 |
| 좌표 없음 + 문자열 없음 | **호출 안 함** | 권역 대표 좌표 | 권역 대표 이름 |

**권역 대표 좌표 (`RegionAnchors`, 가정 — 7.3 A1)** — Fake 샘플 권역 인근의 대략값이며 실제 장소 위치가 아니다. Fake 샘플 6곳의 좌표와 **겹치지 않게** 골랐다(같은 좌표는 행렬에서 같은 노드가 되는 한계, ports 2.3).

| 권역 | 이름 | lat | lng |
|---|---|---|---|
| `NAEJANGSAN` | `내장산 국립공원` | 35.4880 | 126.8860 |
| `DEOGYUSAN` | `덕유산 국립공원` | 35.8640 | 127.7420 |

- 출발지 문자열·좌표는 개인정보일 수 있다 → **로그에 남기지 않는다**(예외 메시지 포함).

### 2.6 Journey · JourneyItem 조립 (`JourneyAssembler`)

| Journey 필드 | 값 |
|---|---|
| `region` | `session.region` (null 이면 `NullPointerException` — 후보가 있는데 region 이 없는 것은 ports 계약 위반, 7.3 A11) |
| `title` | `titleOf(region, session.durationType)` |
| `status` | `PLANNING` (엔티티 기본값) |
| `durationType` | `session.durationType` (null 허용) |
| `transport` | **`plan.input().transport()`** — 기본값이 적용된 실제 사용값(세션 값 아님) |
| `startDate` | `window.date()` |
| `originName` / `origin` | `plan.originName()` / `GeoPoint(plan.input().origin().lat(), .lng())` |
| `departureTime` | `timeline.departure()` |
| `originTravelMin` / `originTravelEstimated` | `timeline.originTravelMin()` / `…Estimated()` |
| `returnTravelMin` / `returnTravelEstimated` | `timeline.returnTravelMin()` / `…Estimated()` |
| `memo` | `null` |
| `reasonStatus` | `markReasonStatus(PENDING)` — 엔티티 기본값이 `DONE` 이므로 **반드시 호출** |
| `user`, `session` | 비워 둠(`save` 가 `assignOwner` 로 연결) |

| JourneyItem 필드 | 값 (슬라이스 `s` 마다) |
|---|---|
| `seqNo` | `s.seqNo()` (엔진이 1..n 연속 보장) |
| `placeRef` | `new PlaceRef(s.placeType(), s.placeRefId())` |
| `placeName` / `point` / `category` | `s.placeName()` / `GeoPoint(s.point().lat(), .lng())` / `s.category()` |
| `sourceInfo` | `new SourceInfo(s.source(), s.sourceUrl())` (둘 다 null 이어도 생성) |
| 일정 | `schedule(s.arrival(), s.departure(), s.stayMin(), s.travelToNextMin(), s.travelEstimated())` → `durationMin = stayMin` |
| `completed` / `recommendReason` | `false` / `null` (기본값) |
| `addedVia` | `INITIAL` |

- 항목은 `journey.addItem(item)` 으로 붙인다(양방향 연결). 슬롯이 비어 있으면 `IllegalStateException`(호출자 버그, 빈 타임라인은 호출 전에 걸러진다).
- **제목 규칙** — CSD 에 규칙이 없다(grep 확인). DB v6 주석 예시를 따라 `"{region.dbValue()} 국립공원 {당일여행 또는 1박2일 여행}"`: `ONE_NIGHT` 이면 `1박2일 여행`, 그 외(`DAY_TRIP`·null)는 `당일여행`. 예: `내장산 국립공원 당일여행`, `덕유산 국립공원 1박2일 여행`. 동반자 문구는 조사 처리 문제로 1차 제외(7.3 A5).

### 2.7 엔티티 도메인 메서드 (추가만, setter·public 필드 금지)

```java
// Journey
public void recordDeparture(String originName, GeoPoint origin, OffsetDateTime departureTime,
        Integer originTravelMin, boolean originTravelEstimated,
        Integer returnTravelMin, boolean returnTravelEstimated)
public void assignOwner(AppUser user, SessionCondition session)   // 둘 다 non-null(NPE), 이미 연결돼 있으면 IllegalStateException
// JourneyItem
public void schedule(OffsetDateTime arrivalTime, OffsetDateTime departureTime, Integer durationMin,
        Integer travelTimeToNextMin, boolean travelEstimated)
// 기존: Journey.create(...), addItem(item), markReasonStatus(status) — 시그니처 변경 금지
```

- **권고안 채택 근거:** 기존 `Journey.create(user, session, …)`·`JourneyItem.create(…)` 의 시그니처를 바꾸면 `SchemaMappingTest` 등이 깨진다. 헤더 값과 일정 값은 별도 도메인 메서드로 채워 팩토리를 그대로 둔다.
- **검토한 대안:** 조립 입력을 불변 레코드(Draft)로 넘기고 `save` 안에서 엔티티를 만드는 안 — 소유자 없는 엔티티 상태가 사라지지만 엔티티 필드를 복제한 레코드와 변환 코드가 늘어난다(YAGNI). `assignOwner` 의 이중 연결 가드로 위험을 낮추고 권고안을 유지한다(ADR-0050 대안 2).
- `LocalTime`/`@JdbcType(LocalTimeJdbcType)`: `journey`·`journey_item` 에 `LocalTime` 컬럼이 **없다**(시각 컬럼은 모두 `OffsetDateTime`/`TIMESTAMPTZ`). session 엔티티에 이미 적용된 처리는 이 슬라이스에 해당 없음을 확인했다.

### 2.8 `JourneyResponseDto.from(Journey)` 필드 매핑

트랜잭션 **안에서** 호출한다(`JourneyService.save`). `user`·`session`(LAZY)은 읽지 않는다. 컬렉션은 `journey.getItems()` 를 `seqNo` 오름차순으로 정렬해 변환한다. 엔티티·임베더블 타입은 DTO 에 담지 않는다.

| DTO 필드 | 값 |
|---|---|
| `journeyId`, `title`, `region`, `status`, `durationType`, `transport`, `startDate` | 엔티티 값 그대로 |
| `origin` | `origin(lat, lng)` 가 둘 다 non-null 이면 `JourneyEndpointDto(originName, GeoPointDto(lat, lng))`, 아니면 `null` |
| `timing` | `departureTime` 이 null 이면 `null`. 아니면 `JourneyTimingDto(departureTime, originTravelMin, originTravelEstimated, returnTravelMin, returnTravelEstimated, returnArrivalTime)` |
| `timing.returnArrivalTime` | 마지막 항목의 `departureTime + returnTravelMin` 분. **항목이 없거나 `returnTravelMin`/마지막 `departureTime` 이 null 이면 `null`** (저장하지 않는 계산값) |
| `segments` (session.handoff A13) | 항목 `k`(0부터, seqNo 정렬)마다 1개, **n개**. `k=0`: `(0, items[0].seqNo, originTravelMin, originTravelEstimated)`. `k≥1`: `(items[k-1].seqNo, items[k].seqNo, items[k-1].travelTimeToNextMin, items[k-1].travelEstimated)`. 귀가 구간은 넣지 않는다. 항목이 없으면 빈 목록 |
| `routeEstimated` (A12) | `originTravelEstimated ∨ returnTravelEstimated ∨ 어떤 item.travelEstimated` |
| `reasonStatus` | 엔티티 값(이 슬라이스에서는 `PENDING`) |
| `memo` | 엔티티 값(`null`) |
| `mapRoute` | `origin` 이 있으면 origin 좌표 + 항목 좌표를 seqNo 순으로. `origin` 이 null 이면 항목 좌표만 |
| `createdAt`, `updatedAt` | 엔티티 값(`saveAndFlush` 후라 non-null. 오프셋은 JVM 기본 오프셋이라 **환경 의존** — 값 오프셋을 단언하지 않는다) |
| `items[]` (`JourneyItemResponseDto.from`) | `itemId`, `seqNo`, `placeType`/`placeRefId`(← `placeRef`), `placeName`, `category`, `lat`/`lng`(← `point`), `arrivalTime`, `departureTime`, `durationMin`, `travelTimeToNextMin`, `travelEstimated`, `completed`, `recommendReason`(PENDING 이면 null), `source`/`sourceUrl`(← `sourceInfo`, **`sourceInfo` 가 null 이면 둘 다 null** — Hibernate 는 임베더블 컬럼이 모두 NULL 이면 객체를 null 로 읽는다), `addedVia` |

- 같은 `from` 을 JRN-02(journey-read)가 재사용한다. DB 에서 읽은 값은 시각 오프셋이 UTC 일 수 있다(7.5 #3).
- `JourneyResponseDto` 의 compact 생성자가 `List.copyOf` 하므로 null 목록을 넘기지 않는다.

### 2.9 오류 응답과 교체 지점 (후보 없음 / 빈 타임라인)

| 사유 | 이번 슬라이스(임시) | 최종 의도 | 메시지 상수 (정확한 문구) |
|---|---|---|---|
| 가용 시간 역전 | 400 `INVALID_REQUEST` (**최종도 동일**) | 동일 | `PlanInputAssembler.INVALID_WINDOW_MESSAGE` = `가용 시간의 종료 시각은 시작 시각보다 늦어야 합니다.` |
| 후보 없음 | 400 `INVALID_REQUEST` | 422 `NO_CANDIDATE_FOUND`(신규) | `JourneyOrchestrator.NO_CANDIDATE_MESSAGE` = `조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.` |
| 빈 타임라인 | 400 `INVALID_REQUEST` | 422 `NO_CANDIDATE_FOUND`(같은 코드, 메시지로 구분) | `JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE` = `가용 시간 안에 방문할 수 있는 장소가 없습니다. 시간을 늘려 다시 시도해 주세요.` |

- 세 메시지는 서로 구분되는 키워드를 가진다: `종료 시각` / `후보 장소` / `방문할 수 있는 장소`. 테스트는 상수와 키워드를 함께 단언한다.
- **교체 지점은 한 곳:** `JourneyOrchestrator.noCandidate(String message)` 의 `new BusinessException(ErrorCode.INVALID_REQUEST, message)` **한 줄** → `new BusinessException(ErrorCode.NO_CANDIDATE_FOUND, message)`. 테스트 쪽 교체 지점도 한 곳: `OrchestrationFixtures.NO_CANDIDATE_CODE`(= `ErrorCode.INVALID_REQUEST`) 상수 + 계약 파일 오류 예시. 통합 요청 8.5 #2.
- `THEME_FALLBACK` 응답 형태(ports 7.4 #11) 결정: **Journey 미생성 + 위 오류 응답.** `fallbackThemeIds` 는 `ErrorResponseDto`(`code`,`message`)에 담을 자리가 없으므로 응답에 싣지 않고, 로그에는 개수만 남긴다. 테마 카드 안내는 미해결(7.4 #2).
- `BusinessException` 의 메시지는 입력값을 되풀이하지 않는다.

### 2.10 빈 등록 · 로깅 · 응답 시각

- 빈: `OrchestrationConfig`(`JourneyEngine`), `PlanInputAssembler`, `JourneyAssembler`, `JourneyOrchestrator`, `JourneyService`. 포트(`RatingWeightProvider`, `CandidateSearch`, `TravelTimeService`, `GeocodeClient`)는 `fake` 프로필에서 Fake 가 채운다. **`fake` 없이 기동하면 `NoSuchBeanDefinitionException`** (ports 2.6, 의도된 동작). 기존 `@SpringBootTest` 3종(`NationalParkTourAiApplicationTests`, `AuthIntegrationTestSupport`, `SessionIntegrationTestSupport`)에는 `@ActiveProfiles("fake")` 가 **이미 있다**(코드 확인) → 추가 작업 없음. `@WebMvcTest`/`@DataJpaTest` 슬라이스는 `@Configuration` 을 스캔하지 않으므로 영향 없다(단 `JourneyControllerWebMvcTest` 는 `@MockitoBean JourneyOrchestrator` 로 바꾼다).
- 로깅(SLF4J, Lombok `@Slf4j` 허용): 성공 시 `JourneyOrchestrator` 가 **INFO 1줄** `journey.create.display_ms={ms} journeyId={uuid} items={n}`. 경과 시간은 `System.nanoTime()` 로 `create` 시작부터 `save` 반환까지. 후보 없음·빈 타임라인은 WARN 1줄 `journey.create.rejected reason={NO_CANDIDATE 또는 EMPTY_TIMELINE} stage={stage} candidates={n}`(후보 없음일 때는 `fallbackThemeCount={n}` 개수만). 출발지 문자열·좌표·`userId`·`sessionId` 값은 **어떤 로그에도 남기지 않는다.**
- 응답 시각 오프셋: 저장 **직후** 응답은 엔진/조립 값 그대로 `+09:00`. DB 에서 다시 읽은 값은 `hibernate.jdbc.time_zone=UTC` 라 UTC 오프셋일 수 있다 → journey-read(JRN-02)에 인계(7.5 #3).

---

## 3. ERD / 스키마

**변경 없음.** Flyway 신규 마이그레이션 **없음**(V30~V39 미사용). 근거: 채우는 컬럼·FK·CHECK 가 모두 `V1__init_schema_v6.sql` 에 있고, 엔티티 매핑도 맞다(S0 `SchemaMappingTest`). 실체는 `server/src/main/resources/db/migration/V1__init_schema_v6.sql`.

```
app_user ─1:N─ journey ─1:N─ journey_item
session_condition ─1:N─ journey      (journey.session_id, ON DELETE SET NULL)
```

**`journey` — 이 슬라이스가 쓰는 값**

| 컬럼 | 값 |
|---|---|
| `journey_id` | UUID (Hibernate `GenerationType.UUID`) |
| `user_id` | 토큰 `sub`(= 세션 소유자) |
| `session_id` | 요청 `sessionId` |
| `region`(NOT NULL) / `title` / `status` | 세션 권역 / 2.6 제목 / `'계획중'` |
| `duration_type` / `transport` / `start_date` | 세션 값(null 허용) / 실제 사용 값 / 일정 날짜 |
| `origin_name`, `origin_lat`, `origin_lng` | 2.5 출발지 체인 결과 |
| `departure_time` | `timeline.departure`(TIMESTAMPTZ) |
| `origin_travel_min`, `origin_travel_estimated`, `return_travel_min`, `return_travel_estimated` | 타임라인 값 |
| `memo` | NULL |
| `reason_status` | `'PENDING'` |
| `created_at`, `updated_at` | Hibernate 타임스탬프(`saveAndFlush` 로 채움) |

**`journey_item` — 이 슬라이스가 쓰는 값**

| 컬럼 | 값 |
|---|---|
| `seq_no` | 1..n 연속 (`UNIQUE(journey_id, seq_no) DEFERRABLE`) |
| `place_type`/`place_ref_id` | 후보 값 (`'park_course'`/`'local_poi'`) |
| `place_name`, `lat`, `lng`, `category` | 후보 스냅샷 (`'탐방'`·`'식음'`·`'관광'` 등) |
| `arrival_time`, `departure_time`, `duration_min` | 슬롯 값 (`duration_min = stayMin`) |
| `travel_time_to_next_min`, `travel_estimated` | 슬롯 값. 마지막 항목은 `NULL`/`false` |
| `is_completed`, `recommend_reason` | `false`, `NULL` |
| `source`, `source_url` | 후보 값(`'PLAN_A_공단'` 등, NULL 허용) |
| `added_via` | `'initial'` |

- 인덱스: `idx_journey_user_id`, `idx_journey_status` 존재. `journey(session_id)` 인덱스는 없고 이 슬라이스는 `session_id` 로 조회하지 않는다 → **추가하지 않는다**(YAGNI. 세션별 조회가 생기면 journey-read 가 판단).

## 4. Repository 요구사항

**새 메서드 없음.** 기존 `JpaRepository` 기본 메서드만 쓴다.

- `UserProfileRepository.findById(String userId)` — `PlanInputAssembler` 의 `staminaLevel` 읽기. 읽기 전용. (condition 슬라이스가 같은 파일을 수정 중일 수 있으나 이 메서드만 의존.)
- `AppUserRepository.getReferenceById(String userId)`, `SessionConditionRepository.getReferenceById(String sessionId)` — `JourneyService.save` 가 소유자 **참조**를 만든다(SELECT 없음). 세션 소유권이 이미 `getOwnedSession` 에서 검증됐고 소유자 = 토큰 사용자라 `app_user` 행이 존재한다(FK) → `getReferenceById` 가 안전하다. `findById` 는 호출하지 않는다.
- `JourneyRepository.saveAndFlush(Journey)` — 새 엔티티(`journeyId` null)라 `persist`(merge 아님). **반환 값을 사용한다.** `flush` 로 `createdAt`/`updatedAt`·`itemId`(IDENTITY)를 채우고 제약 위반을 트랜잭션 안에서 드러낸다.
- 성능: JRN-01 의 DB 접근은 세션 조회 1 + 프로필 1 + 저장 시 `1 + n` insert(n ≤ 6, IDENTITY 라 배치 안 됨). 캐시 대상 없음.

## 5. 보안 / 입력 검증

- **인증:** `Authorization: Bearer`(게스트·회원 모두). 토큰 없음·만료·위조는 컨트롤러 전에 401, **포트·Orchestrator 는 호출되지 않는다.**
- **인가:** `getOwnedSession` 의 `assertOwner` — 남의 세션·소유자 NULL 세션은 403. 이 검증이 **모든 외부 호출 이전**이다. 저장되는 `user_id` 는 `CurrentUserProvider` 의 값이며 요청 값이 아니다.
- **입력 검증 경계:**
  - 컨트롤러: `sessionId` `@NotBlank`(기존). 형식(UUID 여부)은 검사하지 않는다.
  - `PlanInputAssembler`: 일정 창(`end > start`)만 사용자 입력성 검증 → `BusinessException(INVALID_REQUEST)`. `IllegalArgumentException` 금지(500 이 된다).
  - 세션 값은 SES-01 이 enum·형식만 검증했다(AT-06). **좌표 범위·시간 순서는 신뢰하지 않는다** — 시간 순서는 위에서 걸러지고, 좌표 범위(예: 999)는 현재 걸러지지 않는다(7.4 #8).
  - 포트 반환값은 포트 계약을 신뢰한다(행렬 완전성 위반은 `IllegalStateException` → 500).
- **민감 정보:** 출발지 문자열·좌표·`userId`·`sessionId` 를 로그·예외 메시지·오류 응답에 넣지 않는다. 응답에 `userId`·토큰이 없다. 오류 응답 `data` 는 `null`.
- **500 응답:** `IllegalStateException`·DB 예외는 `GlobalExceptionHandler` 가 기본 메시지 `서버 오류가 발생했습니다.` 로 변환한다(상세는 서버 로그에만, 좌표 미포함 — engine-1 2.6).
- **남용:** 같은 세션으로 반복 호출하면 Journey 가 계속 생긴다(멱등 키·사용자별 한도 없음). 속도 제한은 미정(API 스킬 "속도 제한 미정") → 7.4 #9.
- **의존 경계(소스 텍스트 스캔, 6번 AC-G):** `pipeline/orchestration` 은 `jakarta.persistence`·`org.springframework.data`·`org.springframework.transaction`·`pipeline.fake` 를 import 하지 않는다. `.repository.` 는 `PlanInputAssembler` 의 `UserProfileRepository` 하나만. `.entity.` 허용 목록은 `session.entity.SessionCondition`, `journey.entity.{Journey,JourneyItem}`, `common.embeddable.{GeoPoint,PlaceRef,SourceInfo}` — **엔티티를 만드는 `JourneyAssembler` 가 `journey.entity` 를 import 하는 것은 허용**한다(CSD 10.2 가 조립 책임을 이 클래스에 둠. 순수 계산이라 영속성 컨텍스트를 쓰지 않는다). `journey.controller` 는 Repository·엔티티를 import 하지 않는다.

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). `Orchestrator`/`Assembler` 단위는 Spring 없는 JUnit+Mockito, WebMvc 는 `@WebMvcTest`, 통합은 `@SpringBootTest`+Testcontainers+`@ActiveProfiles("fake")`(상속: `SessionIntegrationTestSupport`).

### 6.0 공통 픽스처 · 테스트 규칙

- 테스트 지원 `OrchestrationFixtures`(`src/test/java/com/npjourney/pipeline/orchestration/`), 통합 지원 `JourneyIntegrationSupport extends SessionIntegrationTestSupport`(`journey/integration/`, `session/**` 테스트 파일은 수정하지 않는다).
- **세션 만들기(단위):** `SessionCondition.create(id, null)` + `applyForm(SessionConditionRequestDto, null)`. `restLevel` 은 폼에 없으므로 `ReflectionTestUtils.setField(session, "restLevel", …)` 한 곳의 헬퍼로 넣는다(condition 슬라이스가 도메인 메서드를 추가하면 교체).
- **tripwire 세션:** `SessionCondition` 을 Mockito mock 으로 만들어 필요한 getter 만 스텁하고 `getUser()`·`getTheme()` 는 호출 시 `AssertionError("LAZY 접근 금지")` 를 던진다.
- **통합 세션 삽입:** `JdbcTemplate` 으로 `session_condition` 행을 직접 넣는다(DB 값: `region '내장산'`, `duration_type '당일'`, `transport '자차'`, `max_walk_level '보통'`, `rest_level '자주'`). 한 API 결함이 다른 테스트로 번지지 않게 SES-01 을 거치지 않는다(A1 의 왕복 한 건만 SES-01 사용 가능).
- **S_FULL(통합 기본 세션):** `region 내장산`, `date 2026-10-17`, `DAY_TRIP`, `departure_point "전주시 덕진구"`, `departure (35.847, 127.13)`, `08:00~18:00`, `PRIVATE_CAR`, `NORMAL`, `companion "부모님"`. (`session.create.json` request.body 와 같은 값.)
- **Fake 기대 일정(S_FULL, NAEJANGSAN):** 슬롯 3개 `[PARK_COURSE 900001 TRAIL "내장산 단풍길 탐방로(샘플)", LOCAL_POI 900002 FOOD "정읍 한식당(샘플)", LOCAL_POI 900003 SIGHTSEEING "내장호 전망대(샘플)"]`, `stayMin 90/60/40`, Fake 행렬이라 모든 이동 구간 `estimated=true`(마지막 슬롯의 `travelEstimated` 는 `false`). 분 단위 값은 Haversine 근사라 **정확한 분을 단언하지 않고 관계식**(연쇄·합)만 단언한다. DEOGYUSAN 은 `900101/900102/900103`.
- **스크립트 가능한 포트 스텁(통합, `@TestConfiguration` + `@Primary`):** `CandidateSearch`(함수 주입, 받은 세션 기록), `TravelTimeService`(위임/빈 행렬/예외), `GeocodeClient`(값/empty, 호출 인자·횟수 기록), 호출 시점의 `TransactionSynchronizationManager.isActualTransactionActive()` 기록 데코레이터, `ReasonGeneration` 호출 카운터. 상태는 `@BeforeEach` 에서 초기화한다. 스텁 설정이 다른 테스트 클래스는 컨텍스트가 따로 만들어져도 괜찮다.
- **Clock:** 통합 테스트에서 `Clock` 빈을 덮어쓰지 않는다(`JwtTokenProvider` 가 같은 `Clock` 으로 토큰을 발급해 디코더의 시스템 시간과 어긋나 401 이 난다). "오늘" 검증은 단위에서 `Clock.fixed`, 통합에서는 호출 전후 서울 날짜 둘 중 하나와 같은지로 단언한다.
- **오류 단언:** `ApiJson.error(result, code)`, `ContractAssertions.assertContractError(result, code, "journey.create.json", pointer)`. `NO_CANDIDATE_CODE` 상수로 교체 지점을 한 곳에 둔다(2.9).
- **계약 JSON:** `docs/contracts/journey.create.json`(오케스트레이터가 S1 직후 작성, 8.5 #1). `journey.stub.json` 은 **삭제·수정하지 않는다**(`SessionContractFilesTest` 가 읽는다).

### 6.1 A. 전체 흐름 — 여행자로서, 나는 조건대로 만들어진 내 일정을 받고 싶다. 그 이유는 실제 DB 에 저장되어 이어서 조회·수정하기 위해서다. (JRN-01, 통합)

- **AC-A1 (정상, 필수) journey 행:** Given 게스트 토큰 + S_FULL 본인 세션. When `POST /journeys {sessionId}`. Then 201, `success=true`, `error=null`. `journey` 에 `journey_id = data.journeyId` 인 행이 **정확히 1개**: `user_id`=토큰 sub, `session_id`=요청 값, `region='내장산'`, `title='내장산 국립공원 당일여행'`, `status='계획중'`, `duration_type='당일'`, `transport='자차'`, `start_date=2026-10-17`, `reason_status='PENDING'`, `origin_name='전주시 덕진구'`, `origin_lat=35.847`, `origin_lng=127.13`, `departure_time` 이 `2026-10-17T08:00+09:00` 과 **같은 순간**(`isEqual`), `origin_travel_min>0`·`return_travel_min>0`, 두 `*_estimated=true`, `memo IS NULL`.
- **AC-A2 (정상, 필수) journey_item 행:** 위 Journey 의 항목 3행. `seq_no` 가 1,2,3 연속. `(place_type, place_ref_id)` = `(park_course,900001)`,`(local_poi,900002)`,`(local_poi,900003)`. `place_name`·`lat`·`lng`·`category('탐방','식음','관광')` 가 Fake 샘플과 같다. `duration_min` 90/60/40. 시각 관계: `arrival_1 = journey.departure_time + origin_travel_min`분, `departure_k = arrival_k + duration_min`분, `arrival_{k+1} = departure_k + travel_time_to_next_min_k`분. `travel_time_to_next_min` 은 마지막 행만 NULL. `travel_estimated` = `true,true,false`. `source` = `'PLAN_A_공단'`,`'PLAN_B_팀조사'`,`'PLAN_B_공공'`, `source_url IS NULL`, `is_completed=false`, `recommend_reason IS NULL`, `added_via='initial'`.
- **AC-A3 (정상, 필수) 응답 = DB:** 응답 `data` 의 `title/region/status/durationType/transport/startDate/reasonStatus`, `items[k]`(`itemId`=`journey_item.item_id` 포함 전 필드), `origin{name,point}`, `timing`(5개 컬럼 값)이 DB 값과 같다. `timing.returnArrivalTime` = 마지막 `item.departureTime + return_travel_min` 분(`isEqual`). `segments` 3개 `(0,1,origin_travel_min,true)`,`(1,2,item1.next,true)`,`(2,3,item2.next,false)`. `routeEstimated=true`. `mapRoute` 4점 = `[origin, item1, item2, item3]` 좌표. `memo=null`.
- **AC-A4 (계약 키, 필수):** `data` 가 `journey.create.json` `/responses/201/data` 와 `ContractAssertions.assertSameShape` 로 같다(`items` 길이 3 포함). null 값 키가 존재한다: `memo`, `items[*].recommendReason`, `items[*].sourceUrl`, `items[2].travelTimeToNextMin`.
- **AC-A5 (값 규칙):** `reasonStatus="PENDING"`, 모든 `items[].recommendReason=null`, `completed=false`, `addedVia="INITIAL"`, `status="PLANNING"`, `itemId` non-null. `journeyId` 는 `UUID.fromString` 이 성공하고 스텁 고정값(`00000000-0000-4000-8000-000000000001`)이 아니다.
- **AC-A6 (시각):** 응답의 `timing.departureTime`, `items[*].arrivalTime/departureTime`, `timing.returnArrivalTime` 문자열이 모두 `+09:00` 으로 끝난다. `createdAt`·`updatedAt` 은 null 이 아니고 ISO 로 파싱되며 오프셋 값은 단언하지 않는다.
- **AC-A7 (권역):** DEOGYUSAN 세션(같은 좌표·시간) → 201, `title='덕유산 국립공원 당일여행'`, `region=DEOGYUSAN`, `place_ref_id` 가 900101/900102/900103.
- **AC-A8 (소유자 연결·세션 불변):** 성공 후 `session_condition` 해당 행이 호출 전후 같다. `journey.session_id` 가 그 세션을 가리킨다.
- **AC-A9 (멱등 아님, 필수):** 같은 `sessionId` 로 2회 호출 → 서로 다른 `journeyId`, `journey` 행 2개(`session_id` 같음), `journey_item` 합 6.
- **AC-A10 (Step E 미실행):** `ReasonGeneration` 스텁의 호출 횟수가 0 이고 `reason_status` 는 `'PENDING'` 으로 남는다.
- **AC-A11 (ONE_NIGHT):** `duration_type='1박2일'` 세션 → 201, `title='내장산 국립공원 1박2일 여행'`, `journey.duration_type='1박2일'`, 모든 시각이 `start_date` 와 같은 날(+09:00)이고 일정 구성은 A2 와 같다(1박2일을 하루로 처리하는 가정 고정).
- **AC-A12 (엣지, durationType null):** `duration_type` NULL → 201, `journey.duration_type` NULL, 응답 `durationType` 키가 존재하며 null, `title='내장산 국립공원 당일여행'`.
- **AC-A13 (엣지, 기본값 end-to-end):** `date`·`available_time_*`·`transport`·`max_walk_level` 이 모두 NULL 이고 좌표(35.847, 127.13)·`region 내장산` 만 있는 세션 → 201. `start_date` 가 호출 전후 서울 날짜 중 하나, `departure_time` 이 그 날 `09:00+09:00`, `journey.transport='자차'`, 모든 `returnArrival ≤ 18:00+09:00`.

### 6.2 B. 조건 반영 — 여행자로서, 나는 보행량·동반자·이동수단을 바꾸면 다른 일정을 받고 싶다. 그 이유는 조건이 일정에 의미가 있어야 하기 때문이다. (TODO-01 3주차 확인 항목)

**한계(7.3 A9):** Fake `CandidateSearch` 는 `region` 만 보고 `walkLevel`·`companion` 을 무시하고 engine-1 도 이 둘을 무시한다(engine-1 AC-L2). **Fake 만으로는 보행량·동반자가 바뀌어도 일정이 달라질 수 없다.** 따라서 (a) `transport` 로 Fake 행렬이 달라지는 것, (b) 조건-민감 테스트 스텁으로 입력 전달과 결과 변화를 검증한다. 실제 ③ 구현이 합류하면 재확인한다(7.4 #3).

- **AC-B1 (a, 교통수단):** S_FULL 에서 `PRIVATE_CAR` 와 `PUBLIC_TRANSPORT` 두 세션 → `journey.transport` 가 각각 `'자차'`,`'대중교통'`. 대중교통 쪽 `timing.originTravelMin` 이 더 크고 첫 항목 `arrivalTime` 이 더 늦다. 장소 구성(place_ref_id)은 같다. 두 일정 모두 `returnArrival ≤ 18:00+09:00`(Fake 속도 40 대 20 km/h, 전주→내장산 약 45 km 기준 여유 있음).
- **AC-B2 (b, 조건 전달):** 조건-민감 `CandidateSearch` 스텁(`@Primary`)이 받은 세션의 `maxWalkLevel`·`companion` 을 기록한다. `max_walk_level='어려움'`·`companion='친구'` 세션 → 기록값이 `HARD`·`친구` 로 DB 저장값과 같다.
- **AC-B3 (b, 결과 변화, 필수):** 스텁 규칙 — `EASY` 이면 TRAIL 제외, `companion='아이와 함께'` 이면 SIGHTSEEING 제외, 나머지는 Fake 3곳. `(HARD,'친구')` → place_ref_id `{900001,900002,900003}`, `(EASY,'친구')` → `{900002,900003}`(seq 1,2), `(HARD,'아이와 함께')` → `{900001,900002}`. 각 Journey 의 `journey_item` 이 위와 같다 → 조건이 바뀌면 결과 Journey 가 달라진다.
- **AC-B4 (한계 고정):** Fake `CandidateSearch` 만 쓰고 `(maxWalkLevel, companion)` 을 `(EASY,'친구')` 와 `(HARD,'아이와 함께')` 로 바꿔도 `journey_item` 장소 구성은 같다(현재 Fake 의 한계를 고정하는 회귀 테스트. ③ 합류 시 이 테스트의 기대를 바꾸고 B3 를 계약 테스트로 승격한다).
- `PlanInputDto` 의 `walkLevel`·`companion` 전달은 AC-E7 에서 단위로 확인한다.

### 6.3 C. 실패 경로 — 사용자로서, 나는 일정을 만들 수 없을 때 이유를 알고 싶다. 그 이유는 조건을 고쳐 다시 시도하기 위해서다. (통합, 모두 `journey`·`journey_item` 행 수 불변)

- **AC-C1 (후보 없음, 필수):** `region` NULL 세션(Fake → `THEME_FALLBACK`, 좌표 없음 + `departure_point` 있음) → 400, `code=NO_CANDIDATE_CODE`(현재 `INVALID_REQUEST`), `message=NO_CANDIDATE_MESSAGE`(`후보 장소` 포함, `방문할 수 있는 장소`·`종료 시각` 미포함), `data=null`, 오류 객체 키는 정확히 `code`,`message`. `GeocodeClient`·`TravelTimeService` 호출 0회, `JourneyEngine` 미호출(후보 없음에서 중단), `journey` 행 불변.
- **AC-C2 (stage 무관):** `CandidateSearch` 스텁이 `stage=WITHOUT_COMPANION` + 빈 `candidates` 를 돌려줘도 C1 과 같은 응답·미저장.
- **AC-C3 (fallbackThemeIds 비노출):** 스텁이 `THEME_FALLBACK` + `fallbackThemeIds=[10,20]` → 400 이고 응답 본문에 `fallback` 문자열이 없다. WARN 로그에는 개수(`fallbackThemeCount=2`)만 있고 ID 값(`10`,`20`)은 로그 이벤트에 없다.
- **AC-C4 (시간 역전, fail-fast, 필수):** `available_time_start='18:00'`·`end='08:00'` → 400 `INVALID_REQUEST`, `message=INVALID_WINDOW_MESSAGE`(`종료 시각` 포함). **`CandidateSearch`·`GeocodeClient`·`TravelTimeService` 호출 0회**, 행 불변.
- **AC-C5 (경계):** `start == end`(09:00/09:00) → 400 같은 응답. `end = start + 1분` 은 시간 검증을 통과한다(이후 빈 타임라인 C7 로 400).
- **AC-C6 (한쪽만 값):** `start='19:00'` + end NULL → 400. end `'08:30'` + start NULL → 400. start `'10:00'` + end NULL → 201.
- **AC-C7 (빈 타임라인, 필수):** S_FULL 에서 `08:00~08:30` → 엔진 슬롯 없음 → 400, `message=EMPTY_TIMELINE_MESSAGE`(`방문할 수 있는 장소` 포함, `후보 장소` 미포함), 행 불변. `JourneyService.save` 미호출.
- **AC-C8 (행렬 구간 누락 = 호출자 버그):** `TravelTimeService` 스텁이 후보가 있는데 `TravelTimeMatrix.empty()` 를 돌려줌 → **500 `INTERNAL_ERROR`**(기본 메시지), 응답 본문에 좌표 숫자·`TravelTimeMatrix` 문자열이 없고, 행 불변. 오류는 잡혀 400 으로 바뀌지 않는다.
- **AC-C9 (ROUTE_CALL_FAILED 전파):** `TravelTimeService` 스텁이 `BusinessException(ROUTE_CALL_FAILED)` → 502 `ROUTE_CALL_FAILED`, 엔진 미호출, 행 불변.
- **AC-C10 (오류 순서):** 남의 세션 + 시간 역전 → **403**(400 아님). 없는 세션 → 404.

### 6.4 D. 출발지 — 사용자로서, 나는 출발지를 몰라도 일정을 받고 싶다. 그 이유는 입력이 비어 있어도 흐름이 끊기지 않아야 하기 때문이다. (단위 `PlanInputAssemblerTest` + 통합)

- **AC-D1 (세션 좌표):** 좌표 있음(+문자열 있음) → `GeocodeClient` 호출 0회. `journey.origin_lat/lng` = 세션 좌표, `origin_name` = `departurePoint` 문자열.
- **AC-D2 (Geocode empty → 대표 좌표):** 좌표 NULL + 문자열 `"전주시 덕진구"` + Fake(항상 empty) → `geocode` **1회**, 인자 `"전주시 덕진구"`(strip 한 값 그대로). `origin` = 내장산 `(35.4880, 126.8860)`, `origin_name='전주시 덕진구'`. DEOGYUSAN 세션이면 `(35.8640, 127.7420)`.
- **AC-D3 (문자열도 없음):** 좌표 NULL + 문자열 NULL 또는 `"   "` → `GeocodeClient` 호출 0회, `origin` = 대표 좌표, `origin_name` = `내장산 국립공원`(DEOGYUSAN 은 `덕유산 국립공원`).
- **AC-D4 (Geocode 값 사용):** 스텁이 `GeocodeResultDto(35.6, 126.9, "임의 주소")` → `origin` = `(35.6, 126.9)`, `origin_name` = 입력 문자열(`matchedAddress` 아님), 호출 인자 = 입력 문자열. 일정은 201.
- **AC-D5 (한쪽 좌표):** `lat` 만 있고 `lng` NULL → 좌표 없음 취급(D2 또는 D3 경로).
- **AC-D6 (이름 없음):** 좌표 있음 + 문자열 NULL → `GeocodeClient` 0회, `origin` = 세션 좌표, `origin_name='출발지'`.
- **AC-D7 (대표 좌표 상수, 단위):** `RegionAnchors` 가 2.5 표 값과 같고 `ParkName.values()` 전체를 덮는다. 각 권역 대표 좌표는 Fake 샘플 6곳의 어느 좌표와도 같지 않다.
- **AC-D8 (개인정보 로그 금지, 필수):** `departure_point='비밀출발지-7f3a'`, 좌표 `(35.84712, 127.13456)` 인 세션으로 성공·후보 없음(좌표 NULL 변형)·시간 역전 3경로를 호출하는 동안 캡처한 모든 로그 이벤트(`ListAppender`, 루트 로거)의 메시지·인자 문자열에 `비밀출발지-7f3a`, `35.84712`, `127.13456` 이 없다.
- **AC-D9 (Geocode 예외 불포장):** `GeocodeClient` 가 `RuntimeException` 을 던지면 `assemble` 이 그대로 전파한다(계약상 일어나지 않는 일이므로 잡지 않음, 7.3 A8). 단위.

### 6.5 E. 기본값 · 매핑 — 단위 `PlanInputAssemblerTest` (주입: `Clock.fixed`, Mockito `GeocodeClient`·`UserProfileRepository`, tripwire 세션)

- **AC-E1 (일정 창, 정상):** `date=2026-10-17`, `08:00`, `18:00` → `ScheduleWindow(2026-10-17, 2026-10-17T08:00+09:00, 2026-10-17T18:00+09:00)`. 두 시각의 오프셋이 정확히 `+09:00`.
- **AC-E2 (오늘·기본 시간):** 모두 null. `Clock` = `2026-10-09T14:59:59Z`(서울 10-09 23:59:59) → `date=2026-10-09`. `Clock` = `2026-10-09T15:00:00Z`(서울 10-10 00:00) → `date=2026-10-10`(UTC 날짜 아님). 시각은 `09:00+09:00`~`18:00+09:00`.
- **AC-E3 (시간 역전, 필수):** `end < start` 와 `end == start` → `BusinessException` 이며 `errorCode()==INVALID_REQUEST`, 메시지 = `INVALID_WINDOW_MESSAGE`. `end = start + 1분` 은 통과. 시작만 `19:00`(끝 기본 18:00)도 오류. 어떤 경우에도 `IllegalArgumentException` 이 아니다.
- **AC-E4 (ONE_NIGHT):** `ONE_NIGHT` 세션도 같은 날짜의 `startTime`/`endTime`(날짜가 다르지 않다).
- **AC-E5 (과거 날짜):** `date=2000-01-01` 허용(예외 없음).
- **AC-E6 (기본값):** `transport` null → `PRIVATE_CAR`, `maxWalkLevel` null → `NORMAL`. 값이 있으면 그대로(`PUBLIC_TRANSPORT`,`HARD`).
- **AC-E7 (필드 조립, 필수):** `PlanInputDto` — `candidates` 가 인자와 같은 순서·원소(변경 없음), `startTime/endTime` = 창, `returnPoint == origin`, `lockedItems` 빈 목록, `companion` = 세션 값(null 포함), **`walkLevel`=세션 `maxWalkLevel`, `companion`=세션 값 그대로**(예: `HARD`, `"아이와 함께"`). 같은 입력 2회 호출 결과 `equals`.
- **AC-E8 (restMin):** `restMinOf(null)=null`, `BASIC→15`, `OFTEN→30`. 세션 `restLevel` 을 리플렉션으로 넣은 `assemble` 결과 `restMin` 이 같다.
- **AC-E9 (staminaLevel):** `UserProfileRepository.findById(userId)` 가 `ACTIVE` 프로필 → `ACTIVE`. `Optional.empty()` → `null`. 프로필은 있으나 값 없음 → `null`. `findById` 인자 = 전달한 `userId`, 호출 1회.
- **AC-E10 (출발지 체인 단위):** D1~D6 와 같은 6가지를 단위로(호출 횟수·인자: `verify(geocode, never())`, `verify(geocode).geocode("전주시 덕진구")`). 좌표 있음·문자열 있음에서 `originName` = 문자열, 좌표 있음·문자열 없음에서 `"출발지"`, 둘 다 없음에서 대표 이름.
- **AC-E11 (tripwire):** `getUser()`/`getTheme()` 접근 시 실패하는 세션으로 `resolveWindow`·`assemble` 이 모두 통과한다.

### 6.6 F. 보안 · 웹 — 운영자로서, 나는 남의 세션으로 일정을 만들 수 없길 원한다. 그 이유는 개인 조건과 위치가 노출되지 않게 하기 위해서다. (WebMvc `JourneyControllerWebMvcTest` + 통합)

- **AC-F1 (401, 필수):** 토큰 없이 유효 body → 401 `UNAUTHORIZED`, `WWW-Authenticate: Bearer`, 계약 `journey.create.json` `/responses/401` 의 code·message 와 같다. WebMvc: `JourneyOrchestrator` 와 상호작용 0(`verifyNoInteractions`). 통합: 포트(`CandidateSearch`·`GeocodeClient`·`TravelTimeService`) 호출 0회, `journey` 행 불변.
- **AC-F2 (401):** 만료·위조 토큰(`JwtTestSupport.expiredAndInvalidTokens`) → 401, Orchestrator/포트 미호출.
- **AC-F3 (403, 필수):** 사용자 B 토큰 + A 의 `sessionId` → 403 `FORBIDDEN`, `data=null`, 계약 `/responses/403` 과 같음. 포트 호출 0회, 행 불변, 본문에 A 의 `userId`·`departure_point` 없음(`assertNoLeak`).
- **AC-F4 (403):** 소유자 NULL 세션 → 403.
- **AC-F5 (404, 필수):** 없는 `sessionId` → 404 `SESSION_NOT_FOUND`, 계약 `/responses/404` 와 같음, 포트 0회, 행 불변.
- **AC-F6 (400):** body `{}`, `{"sessionId":null}`, `""`, `"   "`, body 없음 → 400 `INVALID_REQUEST`, body 가 있으면 메시지에 `sessionId`. WebMvc: Orchestrator 미호출.
- **AC-F7 (순서):** 토큰 없음 + `sessionId` 누락 → 401(400 아님).
- **AC-F8 (사칭 방지):** B 토큰 + `X-User-Id: <A>` 로 A 의 세션 → 403. 토큰 없이 헤더만 → 401.
- **AC-F9 (승격 연속성):** 게스트로 만든 세션 → AUTH-01 승격 → 새 회원 토큰으로 JRN-01 → 201, `journey.user_id` = 기존 `userId`.
- **AC-F10 (WebMvc 변환):** 컨트롤러가 `JourneyOrchestrator.create(sessionId)` 를 호출해 201 + `ApiResultDto.ok` 로 감싼다. 서비스가 `BusinessException`(`SESSION_NOT_FOUND`/`FORBIDDEN`/`INVALID_REQUEST`)을 던지면 404/403/400, `IllegalStateException` 이면 500 `INTERNAL_ERROR`(기본 메시지).
- **AC-F11 (응답 비노출):** 성공·실패 모든 응답 본문에 토큰, 다른 사용자의 `userId`, 스택트레이스가 없다(`ContractAssertions.assertNoLeak`).
- **AC-F12 (계약 오류 예시):** `journey.create.json` 의 400(`sessionId` 누락·`noCandidate`·`invalidWindow`·`emptyTimeline`), 401, 403, 404 항목의 `code`·`message` 가 실제 응답과 같다(`assertContractError`).

### 6.7 T. 트랜잭션 경계 — 개발자로서, 나는 외부 호출 중에 DB 커넥션을 점유하지 않길 원한다. 그 이유는 느린 지도·LLM 호출이 풀을 고갈시키지 않게 하기 위해서다. (통합, TODO-01 DoD)

- **AC-T1 (필수):** 호출 시점 기록 데코레이터로 `CandidateSearch.search`, `TravelTimeService.buildMatrix`, `GeocodeClient.geocode`(좌표 없는 세션으로 호출) 각각 1회 이상 호출되었고 **모두 `isActualTransactionActive()==false`**.
- **AC-T2 (필수):** `JourneyService.save` 내부에서 `isActualTransactionActive()==true`. 확인 방법: `@MockitoSpyBean SessionConditionRepository` 의 `getReferenceById` 호출 시점을 기록(`save` 에서만 호출됨). 스파이가 Spring Data 프록시에서 불안정하면 대체: `save` 에 `@Transactional`(readOnly=false)이 있음(S4) + 저장 후 DTO 변환이 `LazyInitializationException` 없이 성공(A3).
- **AC-T3 (구조):** `JourneyOrchestrator`·`PlanInputAssembler`·`JourneyAssembler` 의 클래스와 메서드에 `@Transactional`(Spring·jakarta 모두)이 없다(리플렉션). `JourneyService.save` 에는 쓰기 `@Transactional` 이, 클래스에는 `readOnly=true` 가 있다.
- **AC-T4 (LAZY):** A1 전체 흐름이 `LazyInitializationException` 없이 끝난다. 단위: tripwire 세션으로 Orchestrator·Assembler 모두 통과(O8, E11, J6).
- **AC-T5 (권장, 선택):** 위 데코레이터 시점의 Hikari `getActiveConnections()==0`(`DataSource` 가 Hikari 일 때). 불가하면 생략하고 보고.

### 6.8 R. 결정론 — 여행자로서, 나는 같은 조건이면 같은 일정을 받길 원한다. 그 이유는 확인한 일정과 결과가 달라지면 안 되기 때문이다. (AT-02)

- **AC-R1 (통합):** 같은 세션으로 2회 → 두 Journey 의 `title`, `origin_*`, `departure_time`, 항목의 `(place_type, place_ref_id, place_name, lat, lng, category, arrival_time, departure_time, duration_min, travel_time_to_next_min, travel_estimated, source)`, `return_*` 이 같다(`journeyId`·`itemId`·`createdAt`·`updatedAt` 제외).
- **AC-R2 (통합):** 내용이 같은 서로 다른 두 세션 → 같은 구성.
- **AC-R3 (단위):** `PlanInputAssembler.assemble` 2회 → `AssembledPlanInput.equals`. `JourneyAssembler.assemble` 2회 → 헤더·항목 필드가 모두 같다(엔티티는 `equals` 없음 → 필드 비교). 입력 `timeline`/`plan` 은 변하지 않는다.

### 6.9 J. JourneyAssembler 단위 — 개발자로서, 나는 타임라인이 빠짐없이 엔티티로 옮겨지길 원한다. (`JourneyAssemblerTest`)

공통 Given: 세션(`NAEJANGSAN`, `DAY_TRIP`), `window(2026-10-17)`, `plan`(`originName="전주시 덕진구"`, `input.transport=PUBLIC_TRANSPORT`, `origin=(35.847,127.13)`), 타임라인 `departure 08:00+09:00`, `originTravelMin 70`(est false), 슬롯 3개(seq 1~3: `PARK_COURSE 900001 TRAIL arrival 09:10 departure 10:40 stay 90 next 5 est true source PLAN_A_OFFICIAL sourceUrl "https://www.knps.or.kr"` / `LOCAL_POI 900002 FOOD 10:45~11:45 stay 60 next 25 est false` / `LOCAL_POI 900003 SIGHTSEEING 12:10~12:50 stay 40 next null est false source null sourceUrl null`), `returnTravelMin 60`(est true).

- **AC-J1 (헤더):** `region=NAEJANGSAN`, `title="내장산 국립공원 당일여행"`, `status=PLANNING`, `durationType=DAY_TRIP`, **`transport=PUBLIC_TRANSPORT`(세션 값이 아니라 PlanInput 값)**, `startDate=2026-10-17`, `originName`, `origin=GeoPoint(35.847,127.13)`, `departureTime=08:00+09:00`, `originTravelMin=70/false`, `returnTravelMin=60/true`, `memo=null`, **`reasonStatus=PENDING`**, `user==null`, `session==null`.
- **AC-J2 (항목, 필수):** 3개, `seqNo` 1..3, `placeRef`(type,id), `placeName`, `point`, `category`, `sourceInfo`(source,url — 세 번째는 둘 다 null), `arrivalTime`, `departureTime`, `durationMin=stayMin`, `travelTimeToNextMin=5,25,null`, `travelEstimated=true,false,false`, `completed=false`, `recommendReason=null`, `addedVia=INITIAL`. 각 `item.getJourney()` 가 헤더와 같은 인스턴스.
- **AC-J3 (제목):** `(NAEJANGSAN,DAY_TRIP)→"내장산 국립공원 당일여행"`, `(DEOGYUSAN,ONE_NIGHT)→"덕유산 국립공원 1박2일 여행"`, `(NAEJANGSAN,null)→"내장산 국립공원 당일여행"`.
- **AC-J4 (에러):** `slots=[]` → `IllegalStateException`. `region` null 세션 → `NullPointerException`.
- **AC-J5 (순수성):** 생성자 인자 0개(포트·Repository·Clock 주입 없음). 입력 객체를 변경하지 않는다.
- **AC-J6 (tripwire):** `getUser()`/`getTheme()` 미접근.
- **AC-J7 (null 통과):** `returnTravelMin=null`, `originTravelMin=null` 이어도 그대로 옮긴다.

### 6.10 M. JourneyResponseDto.from 단위 — 프론트엔드(①)로서, 나는 저장된 값이 같은 모양의 응답이 되길 원한다. (`JourneyResponseDtoTest`; `**/dto/**` 는 JaCoCo 제외 — 그래도 검증)

공통 Given: J 그룹의 Journey(조립 결과를 `ReflectionTestUtils` 로 `journeyId`/`itemId`/`createdAt` 만 채움).

- **AC-M1 (매핑, 필수):** 2.8 표대로 모든 필드. `segments` = `(0,1,70,false)`,`(1,2,5,true)`,`(2,3,25,false)`, `routeEstimated=true`, `mapRoute` = `[origin, 항목1, 항목2, 항목3]` 4점.
- **AC-M2 (returnArrivalTime):** 마지막 `departure 12:50 + returnTravelMin 60` = `13:50+09:00`. `returnTravelMin` null → null. 항목 없음 → null. `departureTime` null → `timing` 자체가 null.
- **AC-M3 (routeEstimated):** (i) 모든 est false → false. (ii) 출발 구간만 true → true. (iii) 귀가 구간만 true → true(A12). (iv) 항목 하나만 true → true.
- **AC-M4 (정렬):** `items` 를 seqNo 역순으로 넣어도 응답 `items`·`segments`·`mapRoute` 가 seqNo 오름차순.
- **AC-M5 (null 안전):** `origin` lat/lng null → `origin=null`, `mapRoute` 는 항목 좌표만. `sourceInfo==null` → `source`/`sourceUrl` null. 항목 0개 → `segments=[]`, `mapRoute=[origin]`.
- **AC-M6 (PENDING):** `recommendReason` 이 모두 null 이어도 그대로. 엔티티가 `recommendReason` 을 가지면 그 값.
- **AC-M7 (비노출):** `JourneyResponseDto` 계열 record 의 필드 타입에 엔티티·임베더블(`journey.entity`, `common.embeddable`)이 없다(리플렉션).
- **AC-M8 (키 불변):** `JourneyResponseDto` 구성요소 17개, `JourneyItemResponseDto` 18개, `JourneyTimingDto` 6개, `RouteSegmentDto` 4개, `JourneyEndpointDto` 2개(이름이 session.handoff 2.4 와 같다).

### 6.11 N. 엔티티 도메인 메서드 단위 (`JourneyDomainMethodsTest`)

- **AC-N1:** `recordDeparture` 7개 값이 getter 로 그대로 나온다. 호출 전 `originTravelEstimated=false`, 값들은 null. `originTravelMin=null` 허용.
- **AC-N2:** `schedule` 5개 값이 getter 로 그대로. `travelTimeToNextMin=null` 허용.
- **AC-N3:** `assignOwner(user, session)` 후 `getUser()`·`getSession()` 이 인자. 인자 null → `NullPointerException`. 이미 연결된 후 재호출 → `IllegalStateException`.
- **AC-N4 (구조):** `Journey`·`JourneyItem` 에 `public set*` 메서드가 0개, public 필드 0개(리플렉션).
- **AC-N5 (회귀):** 기존 `create`/`addItem`/`markReasonStatus(PENDING)`/`changeStatus` 동작 유지, `SchemaMappingTest` 통과.

### 6.12 S. JourneyService.save 단위 (`JourneyServiceTest`, Mockito)

- **AC-S1 (필수):** 호출 순서 `appUserRepository.getReferenceById(userId)` → `sessionConditionRepository.getReferenceById(sessionId)` → `journey.assignOwner` → `journeyRepository.saveAndFlush(journey)` → 반환 엔티티로 `JourneyResponseDto.from`. 반환 값 = DTO.
- **AC-S2:** `findById` 는 어떤 Repository 에도 호출하지 않는다(`verify(…, never())`).
- **AC-S3:** `saveAndFlush` 가 예외(`DataIntegrityViolationException`)를 던지면 그대로 전파하고 DTO 변환을 하지 않는다.
- **AC-S4:** 클래스 `@Transactional(readOnly = true)`, `save` 에 `@Transactional`(readOnly=false). `save` 의 반환 타입이 DTO 이고 엔티티가 아니다.
- **AC-S5:** `JourneyService` 가 `pipeline.*` 를 import 하지 않는다(AC-G8).

### 6.13 O. JourneyOrchestrator 단위 (`JourneyOrchestratorTest`, Mockito; `JourneyEngine` 은 final 이지만 Mockito 5 기본 inline 모드로 mock 가능, 문제가 있으면 실제 엔진+스크립트 포트 사용)

- **AC-O1 (순서·인자, 필수):** `InOrder`: `getOwnedSession(sid)` → `require()` → `resolveWindow(session)` → `search(session)`(받은 객체와 `getOwnedSession` 반환 객체가 같은 인스턴스) → `assemble(session, userId, window, candidates)` → `buildMatrix(input.origin(), input.candidates(), input.transport())` → `plan(input, matrix)` → `JourneyAssembler.assemble(session, window, plan, timeline)` → `save(journey, userId, sid)`. 반환값 = `save` 반환값.
- **AC-O2:** `getOwnedSession` 이 `BusinessException(SESSION_NOT_FOUND/FORBIDDEN)` → 전파, 다른 협력자 호출 0.
- **AC-O3:** `resolveWindow` 가 `BusinessException` → 전파, `search` 호출 0.
- **AC-O4 (필수):** `candidates` 가 비면 `BusinessException(NO_CANDIDATE_CODE, NO_CANDIDATE_MESSAGE)`. `stage` 가 `THEME_FALLBACK`/`ALL_CONDITIONS`/`WITHOUT_COMPANION` 어느 쪽이든 같다. `PlanInputAssembler.assemble`·`buildMatrix`·`plan`·`JourneyAssembler`·`save` 호출 0.
- **AC-O5 (필수):** `slots` 가 비면 `BusinessException(INVALID_REQUEST, EMPTY_TIMELINE_MESSAGE)`. `JourneyAssembler`·`save` 호출 0.
- **AC-O6:** `plan` 이 `IllegalStateException` → 그대로 전파(변환·catch 없음), `save` 0.
- **AC-O7:** `buildMatrix` 가 `BusinessException(ROUTE_CALL_FAILED)` → 그대로 전파, `plan` 0.
- **AC-O8 (tripwire):** `getUser()`/`getTheme()` 접근 시 실패하는 세션을 쓰는 전체 흐름이 통과한다.
- **AC-O9 (구조):** `JourneyOrchestrator` 에 Repository·`EntityManager`·`PlatformTransactionManager`·`ReasonGeneration` 타입 필드가 없다(리플렉션).
- **AC-O10 (Step E 미호출):** 정상 흐름에서 `ReasonGeneration` 과의 상호작용이 없다(필드 자체가 없음으로 충족).

### 6.14 L. 소요시간 로그

- **AC-L1 (단위, 필수):** `ListAppender` 로 `JourneyOrchestrator` 로거를 캡처. 정상 호출 1회에 INFO 로그가 **정확히 1줄**이고 `journey.create.display_ms=` 뒤에 정수가 있으며 `journeyId`, `items` 를 담는다. 사용자 식별자·좌표·출발지 문자열이 없다. 후보 없음·빈 타임라인에서는 이 줄이 없고 WARN `journey.create.rejected` 1줄이 있다.
- **AC-L2 (측정 보고):** 통합 테스트(A1)에서 그 값을 읽어 `[PERF] journey.create.display_ms=…` 로 테스트 출력(`TestReporter.publishEntry` 또는 표준 출력)에 남긴다. QA/구현은 최종 보고에 **첫 호출(콜드)과 이후 5회**의 값, 실행 환경(Fake 포트, Testcontainers PostgreSQL)을 기록한다. 기준은 TODO-01 4주차 10초이며 Fake 값은 참고용이다.

### 6.15 Q. 합성 · 계약 — 개발자로서, 나는 ③④ 가 합류해도 연결 지점이 계약대로이길 원한다. (TODO-01 3주차 "연결 지점 계약 테스트", Spring 없음)

- **AC-Q1 (필수):** 두 권역 × (세션 좌표 `(35.847,127.13)` 또는 좌표 없음→대표 좌표) 조합마다 `PlanInputAssembler`(Fake Geocode, 프로필 mock empty, 창 `08:00~18:00`) → `new FakeTravelTimeService().buildMatrix(origin, candidates, transport)` 가 `PortContractAssertions.assertMatrixComplete(origin, candidates, matrix)` 를 통과하고, 실제 `JourneyEngine` 이 `IllegalStateException` 없이 슬롯 3개를 만들며 `returnArrival ≤ endTime`, `JourneyAssembler` 결과 항목이 3개다.
- **AC-Q2 (빈 행렬):** 같은 후보로 `TravelTimeMatrix.empty()` 를 주면 `JourneyEngine.plan` 이 `IllegalStateException` (engine-1 AC-X1 과 같은 계약, Orchestrator 가 삼키지 않음 — C8 의 단위 근거).
- **AC-Q3 (빈 등록, `ApplicationContextRunner`):** `JourneyEngineConfig`+`StayTimePolicy`+`OrchestrationConfig`+`FakeRatingWeightProvider` → `JourneyEngine` 빈 1개, `StayTimePolicy` 빈 1개(중복 등록 없음). `RatingWeightProvider` 가 없으면 컨텍스트 기동 실패(`hasFailed`).
- **AC-Q4 (회귀):** `@ActiveProfiles("fake")` 컨텍스트 로드 테스트(`NationalParkTourAiApplicationTests`)가 통과하고 `JourneyEngine`·`Clock` 빈이 각각 1개다.

### 6.16 H. 계약 파일 · 구조 · 의존 경계

- **AC-H1 (계약 파일):** `journey.create.json` 이 JSON 으로 파싱된다. `request.body` 키 = `JourneyCreateRequestDto` 구성요소(`sessionId`). `/responses/201/data` 키 집합이 `JourneyResponseDto` 구성요소와, `items[*]` 가 `JourneyItemResponseDto` 와 같다.
- **AC-H2 (예시 정합성):** 계약 예시 안에서 `arrival(n+1)=departure(n)+travelTimeToNextMin(n)`, `departure=arrival+durationMin`, `arrival(1)=timing.departureTime+originTravelMin`, `returnArrivalTime=departure(마지막)+returnTravelMin`, `segments.size()==items.size()`, `mapRoute.size()==items.size()+1`, `reasonStatus=PENDING`, 모든 `recommendReason=null`.
- **AC-H3 (오류 예시):** 계약에 `400.sessionId`/`400.noCandidate`/`400.invalidWindow`/`400.emptyTimeline`/`401`/`403`/`404` 가 있고 `message` 가 2.9 의 상수와 같다.
- **AC-G1:** `pipeline/orchestration/**/*.java` 에 `jakarta.persistence`, `org.springframework.data`, `org.springframework.transaction`, `jakarta.transaction`, `pipeline.fake` import 가 없다. 스캔 대상 파일이 정확히 7개(`JourneyOrchestrator`, `PlanInputAssembler`, `JourneyAssembler`, `OrchestrationConfig`, `RegionAnchors`, `ScheduleWindow`, `AssembledPlanInput`)인지 확인해 빈 스캔을 막는다(구현이 파일을 더 추가하면 이 수를 갱신).
- **AC-G2:** `.repository.` import 는 `PlanInputAssembler.java` 의 `com.npjourney.user.repository.UserProfileRepository` 하나뿐. `.entity.` import 는 허용 목록(`session.entity.SessionCondition`, `journey.entity.Journey`, `journey.entity.JourneyItem`)뿐이고 `user.entity` 는 없다. `common.embeddable` 은 `JourneyAssembler.java` 에만 있고 `GeoPoint`·`PlaceRef`·`SourceInfo` 뿐이다.
- **AC-G3:** `pipeline/orchestration` 아래 하위 디렉터리가 없다. `pipeline/dto` 는 11개, `pipeline/port` 는 8개 그대로(기존 `PipelineDependencyRulesTest` 가 계속 통과).
- **AC-G4 (필수):** `journey/controller/*.java` 에 `.repository.`, `.entity.`, `jakarta.persistence`, `org.springframework.data` import 가 없다. `JourneyController` 의 주입 필드는 `JourneyOrchestrator` 하나이고 메서드 반환 타입에 엔티티가 없다.
- **AC-G5:** `journey/dto/*.java` 중 `journey.entity.*`·`common.embeddable.*` import 가 있는 파일은 `JourneyResponseDto.java`, `JourneyItemResponseDto.java` 둘뿐이다.
- **AC-G6:** `journey/{service,entity,dto}/**/*.java` 에 `com.npjourney.pipeline` import 가 없다.
- **AC-G7 (삭제 확인):** `journey/service/StubJourneyService.java`·`StubJourneyFactory.java`, 테스트 `StubJourneyFactoryTest`·`StubJourneyServiceTest`·`JourneyStubIntegrationTest` 파일이 없고, `server/src` 아래 어떤 `.java` 에도 `StubJourney` 클래스 이름이 없다(이 검사 자체는 문자열을 이어 붙여 자기 자신을 걸지 않게 한다).
- **AC-G8 (기존 계약 보존):** `SessionContractFilesTest`·`SessionControllerWebMvcTest` 등 session 슬라이스 테스트와 `journey.stub.json` 이 변경 없이 통과한다.

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- **프로젝트 내부(재사용):** `SessionConditionService.getOwnedSession`(404→403, 재사용), `CurrentUserProvider`, `ApiResultDto`, `GlobalExceptionHandler`(`BusinessException`→코드/메시지, 일반 예외→500), 포트 4종과 Fake, `JourneyEngine`·`StayTimePolicy`·`JourneyEngineConfig`(engine-1), `Journey.create/addItem/markReasonStatus`, `JourneyItem.create`, `PlaceRef/SourceInfo/GeoPoint`, `journey/dto` 레코드 6종, `JwtConfig` 의 `Clock`(UTC), `PortContractAssertions.assertMatrixComplete`, `ContractAssertions.assertSameShape`, `SessionIntegrationTestSupport`(`@ActiveProfiles("fake")`, JdbcTemplate). 모두 수정하지 않는다(엔티티·DTO 는 메서드 추가만).
- **코드 확인:** `JourneyController` 는 `StubJourneyService` 하나만 주입. `/journeys` 는 `PublicEndpoints` 에 없음(authenticated). `application.yml` 에 `app.engine.stay-time` 블록이 **이미 있음**(engine-1 통합 요청 반영 완료). 세 `@SpringBootTest` 에 `@ActiveProfiles("fake")` 가 이미 있음. `Journey.reasonStatus` 기본값 `DONE`(→ PENDING 설정 필수). `BaseCreatedEntity/BaseTimeEntity` 는 `@CreationTimestamp/@UpdateTimestamp`(Auditing 아님). `SessionCondition.applyForm` 이 설정하는 필드에 `restLevel` 이 없음.
- **CSD 확인:** `grep` 결과 `title` 생성 규칙 없음(DB v6 `journey.title` 주석 예시뿐). CSD 10.2 `JourneyAssembler` 는 "Timeline + ReasonResultDto → Journey" 이나 Step E 가 후속이라 이번에는 Timeline 만.
- **GitHub 검색·공식 문서 조회:** 수행하지 않았다(웹 접근 미사용. 설계 확정 슬라이스이고 표준 Spring/JPA 기능만 사용, 새 라이브러리 없음). 따라서 다음은 **가정**이며 S4/S5 테스트가 확인한다: ① `JpaRepository.getReferenceById` 가 Boot 4.1.1/Spring Data JPA 4.x 에 존재한다. ② `@CreationTimestamp/@UpdateTimestamp` 값은 `saveAndFlush` 후 non-null 이다(AC-A6). ③ `@MockitoSpyBean` 이 Spring Data 프록시에서 동작한다(AC-T2, 대체안 있음). ④ Mockito 5 inline 이 `final class JourneyEngine` 을 mock 한다(AC-O).
- 계획 문서(TODO-01)에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 확정 결정 구체화 요약 (오케스트레이터 승인안)

| # | 확정 결정 | 이 문서의 구체화 |
|---|---|---|
| 1 | `create` 비트랜잭션, `save` 짧은 트랜잭션 | 2.3 단계표, 2.4, ADR-0050 |
| 2 | 엔티티 도메인 메서드 추가만, 소유자는 `save` 에서 `getReferenceById` | 2.7 `recordDeparture`/`schedule`/`assignOwner`, 2.4 `save(journey,userId,sessionId)` |
| 3 | 후보 0건·빈 타임라인은 임시 `INVALID_REQUEST` + 구분 메시지, 교체 한 줄 | 2.9 |
| 4 | 출발지 체인·기본값·restMin 표 | 2.5, 7.3 |
| 5 | 제목 규칙 제안 | 2.6, 7.3 A5 |
| 6 | Step E 미실행, PENDING | 2.3, 1장, 7.5 #1 |
| 7 | 스텁·스텁 테스트 삭제 | 8.1, AC-G7 |

### 7.2 문서 간 충돌 해소 기록

1. **API 설계서 JRN-01 "후보 0건→테마 폴백으로 처리, 에러 아님" ↔ 오케스트레이터 지시 "오류 응답".** → 오케스트레이터 지시 채택. 근거: `JourneyResponseDto` 에 테마 폴백 표현이 없고 `ThemeCardResponseDto`(④ 소유)가 미확정이며 ports 7.4 #11 이 "후속 Journey 슬라이스에서 결정"으로 위임했다. API 문서의 "세션 최소 조건이 비어 있어도 에러가 아님"은 `transport`·`walkLevel`·`date`·시간에 대해서는 기본값으로 지켜지지만 **`region` 이 없으면(후보 0건) 오류**다. 문서 갱신 대상(8.5 #5).
2. **TODO-01 4.10 의 항목 순서 "PlanInputDto 조립 → B" ↔ `PlanInputDto.candidates` 필수(ports 2.3).** `PlanInputDto` 는 후보를 포함하므로 **실제 순서는 일정 창 검증 → B → PlanInput 조립(+Geocode) → C → D**. 일정 창(순수 계산)만 B 앞에서 fail-fast 로 한다. 출발지 해석(Geocode)은 B 뒤라서 후보가 없으면 외부 호출을 하지 않는다. CSD 10.2 "B→C→D→조립→저장" 과는 일치.
3. **CSD 10.2 `JourneyAssembler`(Timeline+ReasonResultDto) ↔ Step E 후속.** 이 슬라이스의 `JourneyAssembler` 는 Timeline 만 받는다. `ReasonResultDto` 반영은 journey-read 가 `JourneyService.updateReasons` 로 한다.
4. **CSD 9.2 `JourneyService.save(Journey)` ↔ `save(Journey, userId, sessionId)`.** 7.1 #2·ADR-0050. CSD 갱신 대상(8.5 #5).
5. **API 스킬 "422는 사용하지 않습니다" ↔ 오케스트레이터 제안 `NO_CANDIDATE_FOUND`(422).** 이번 슬라이스는 400 으로 구현하므로 영향이 없다. 최종 코드·상태는 7.4 #1 에서 결정한다(422 를 쓰려면 API 스킬/05 시트의 "422 불사용" 규약을 함께 고쳐야 한다).
6. **session.handoff 2.5 "segments[k] = (k, k+1, items[k]…)" ↔ `journey.stub.json`.** 문구의 `items[k]` 는 seqNo 가 k 인 항목(1부터)을 뜻한다(JSON 에서 `segments[1]=(1,2,5,true)` 는 첫 항목의 값). 이 문서는 seqNo 기준으로 다시 썼다(2.8).
7. **engine-1 8.5 #2 "orchestration 이 `@ActiveProfiles("fake")` 를 부여" ↔ 현재 코드.** 이미 모두 부여되어 있다(통합 담당이 반영). 이 슬라이스에서 할 일 없음.
8. **session.handoff 8.2 #5 ⑤ "journey.stub.json 을 실제 계약으로 대체할지 합의" →** 새 파일 `journey.create.json` 을 만들고 `journey.stub.json` 은 보존한다(`SessionContractFilesTest` 가 사용). ①은 실제 응답(`PENDING`, `recommendReason=null`)을 처리해야 한다.
9. **TODO-01 4.10 "restMin(rest_level 매핑)" ↔ engine-1 은 `restMin` 을 쓰지 않음.** 값만 조립하고 소비는 engine-2.

범위를 바꾸는 충돌(포트·`pipeline.dto` 계약 변경 필요)은 **발견하지 못했다. 정지 요청 없음.**

### 7.3 채택한 가정

| # | 가정 | 근거 · 영향 |
|---|---|---|
| A1 | 권역 대표 좌표: 내장산 `(35.4880, 126.8860)`/`내장산 국립공원`, 덕유산 `(35.8640, 127.7420)`/`덕유산 국립공원` | Fake 샘플 권역 인근 대략값이며 실제 위치가 아님. 샘플 좌표와 겹치지 않게 선택. ④ 시드·팀 확정 시 `RegionAnchors` 상수만 교체 |
| A2 | 좌표는 있고 문자열이 없을 때 `originName = "출발지"` | 확정안의 "문자열 없으면 대표 좌표의 이름"을 그대로 적용하면 **사용자 좌표를 '내장산 국립공원'으로 잘못 표기**하게 된다. 확정안이 정하지 않은 하위 경우라 최소 중립 이름을 둔다. 팀 확인 필요 |
| A3 | `restMin`: `BASIC→15`, `OFTEN→30`, null→null | 임시값. engine-1 미사용, engine-2 휴식 슬롯에서 확정. 상수 이름으로 둔다(매직 넘버 금지) |
| A4 | 기본값: `transport=PRIVATE_CAR`, `walkLevel=NORMAL`, 날짜=오늘(Asia/Seoul), 시간 `09:00~18:00` | ports 7.4 #3 해소. `PlanInputDto` 필수 필드 null→NPE→500 방지. 동반자 기반 추정 등 정책은 AT-13 류 미결이라 쓰지 않음 |
| A5 | 제목 `"{내장산 또는 덕유산} 국립공원 {당일여행 또는 1박2일 여행}"`, durationType null→당일여행, 동반자 문구 제외 | DB v6 `journey.title` 주석 예시. 조사 처리(은/는, 와/과) 문제로 1차 제외. 팀 확정 시 `titleOf` 한 곳 변경 |
| A6 | `ONE_NIGHT` 도 같은 날 하루 타임라인 | 엔진은 숙박·다일 일정을 지원하지 않는다. 사용자는 1박2일을 골라도 당일 일정을 받는다 → 7.4 #5 |
| A7 | 후보 없음·빈 타임라인은 임시로 400 `INVALID_REQUEST` | 2.9. ErrorCode 는 핫스팟이라 수정 금지 |
| A8 | `GeocodeClient`·`UserProfileRepository` 예외는 잡지 않는다 | ports 계약: Geocode 는 예외 없음. 프로필 DB 오류는 일반 장애(500). 부가 정보 실패를 삼키면 원인을 가린다 |
| A9 | Fake 는 조건(`walkLevel`·`companion`)을 무시한다 | 6.2 한계. 검증은 조건-민감 스텁과 단위 전달 확인으로 대체, 실제 ③ 합류 후 재확인 |
| A10 | `saveAndFlush` 사용 | `createdAt`·`updatedAt`·`itemId` 를 응답 변환 전에 채우고 제약 위반을 트랜잭션 안에서 노출 |
| A11 | 후보가 있으면 `session.region` 은 non-null | ports 계약("region==null → 후보 0건"). 위반 시 `JourneyAssembler` 의 `NullPointerException`(500) |
| A12 | 멱등성 없음 | 같은 `sessionId` 반복 호출마다 새 Journey. 중복 생성 방지·사용자 한도는 후속 결정(7.4 #9) |
| A13 | 좌표 "있음" = `lat`·`lng` 둘 다 non-null | SES-01 은 한쪽만 저장 허용(AT-06). 한쪽만 있으면 신뢰하지 않는다 |
| A14 | 일정 창 비교는 `OffsetDateTime` 순간 비교, 자정 넘김 미지원 | `end <= start` 이면 오류. 야간 일정은 별도 결정 |
| A15 | `JourneyService` 는 `save` 만 추가 | 조회·목록·상태·메모·`updateReasons` 는 journey-read 슬라이스. 같은 파일을 이어서 수정 |

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ② 통합·① | **`NO_CANDIDATE_FOUND` 최종 코드·상태.** 오케스트레이터는 422 를 제안하나 API 스킬/05 시트는 "422 불사용". 대안: 422 유지 + 규약 개정, 또는 400 유지(메시지 구분), 또는 409 | 이번 슬라이스는 400 `INVALID_REQUEST`. 결정 후 교체 지점 한 줄(2.9, 8.5 #2) |
| 2 | ①·② | **테마 폴백 응답 형태**(ports 7.4 #11). 후보 없음 시 사용자에게 테마 카드를 보여줄지 | 이번에는 오류 응답만, `fallbackThemeIds` 미노출. 보여줘야 하면 `ErrorResponseDto` 확장 또는 프론트가 THM-01 로 폴백하는 방식을 ①과 결정 |
| 3 | ③ | **보행량·동반자가 실제로 후보를 바꾸는지.** Fake 는 무시 | ③ 합류 시 AC-B3 를 실구현 계약 테스트로 승격하고 B4 를 제거. TODO-01 3주차 확인 항목 "재확인 필요" |
| 4 | ④·② | 권역 대표 좌표·이름 확정(A1), 출발지 Geocode 실패 시 "대표 좌표로 대체했음"을 사용자에게 알릴지 | 이번에는 알리지 않는다. 응답 `origin.name` 이 사용자 입력 문자열이라 화면의 출발지와 계산 기준 좌표가 다를 수 있음 |
| 5 | ② 팀 | 1박2일 처리(A6), 제목 규칙(A5), `restMin` 값(A3) | 가정으로 진행 |
| 6 | ② | AT-13 게스트 `staminaLevel` 기본값 | `null` 전달, engine-2 가 처리 |
| 7 | ②③ | 낮은 평점 제외(AT-12) | 엔진/③ 몫. 이번 범위 아님 |
| 8 | ②·① | AT-06 입력 검증: 좌표 범위(예: 999.0)가 걸러지지 않아 Fake Haversine 이 NaN→0분 같은 비정상 값을 만들 수 있고, 실제 ④ 는 외부 API 로 전달된다 | 이번에는 검증 없음(SES-01 회귀 AC-B5 와 일관). 결정 시 `PlanInputAssembler` 에서 범위 밖 좌표를 "없음" 취급하거나 400 으로 처리 |
| 9 | ② | 중복 생성(더블클릭)·반복 호출 한도 | 미도입. 파일럿 규모에서 감수 |
| 10 | ② | `journey(session_id)` 인덱스 | 필요해질 때 journey-read/후속에서 Flyway(V30~V39) |

### 7.5 다음 슬라이스 인계 (journey-read, edit, replan, engine-2)

1. **journey-read(4.12):** 이 슬라이스는 `reason_status='PENDING'` 으로만 저장하고 **Step E 를 트리거하지 않는다**. 따라서 journey-read 합류 전까지 모든 새 Journey 는 영원히 `PENDING` 이다(①은 알 것). journey-read 는 `JourneyService.save` 안(또는 `JourneyOrchestrator`)에서 커밋 후 이벤트(`@TransactionalEventListener(AFTER_COMMIT)` + `@Async`)를 발행하되 `save` 시그니처·트랜잭션 경계(ADR-0050)를 유지하고, `JourneyService.updateReasons` 를 추가한다. 추천 이유 완료 시간 로그는 `journey.create.reason_ms`(4.13).
2. **JRN-02:** `JourneyResponseDto.from(Journey)` 재사용. **DB 에서 읽은 시각은 UTC 오프셋일 수 있다**(`hibernate.jdbc.time_zone=UTC`). 응답을 `+09:00` 으로 통일할지는 journey-read 가 결정한다(저장 직후 응답은 `+09:00`). `journey_item.source`/`sourceInfo` 가 null 이면 임베더블이 null 로 읽힘 → `from` 이 이미 null 안전. `findWithItemsByJourneyId`(@EntityGraph)로 읽을 때도 `user`/`session` LAZY 는 접근하지 않는다.
3. **계약 JSON:** `journey.create.json`(JRN-01), journey-read 가 `journey.get.json` 을 추가. 모양은 같고 `reasonStatus` 만 PENDING/DONE/FAILED.
4. **edit/replan:** `PlanInputAssembler.assemble` 은 `lockedItems=null`·`returnPoint=null` 을 만든다. replan 은 `origin=현재 위치`, `returnPoint=원래 출발지`, `lockedItems` 가 필요하므로 오버로드를 추가하되(기존 시그니처 유지) `resolveWindow` 의 기본값 규칙을 재사용한다. `TravelTimeService.buildMatrix(origin, returnPoint, …)` 오버로드는 ports 7.4 #1.
5. **engine-2:** `restMin`(15/30)·`staminaLevel`(null 가능)·`companion`·`walkLevel` 은 이미 `PlanInputDto` 에 전달된다. 엔진이 소비를 시작해도 조립 코드를 바꿀 필요가 없다. 소비로 일정이 달라지면 AC-A2·R1 의 Fake 기대 일정을 갱신한다.
6. **③ 합류:** `CandidateSearch` 가 `walkLevel`/`companion` 을 반영하는지 AC-B3 로 재확인. `TravelTimeService` 행렬 완전성은 `PortContractAssertions.assertMatrixComplete` 로 확인(AC-Q1 과 같은 호출).
7. 같은 `Clock` 빈을 쓰므로 새 `Clock` 빈을 만들지 말 것(`JwtTokenProvider` 와 공유).

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호 0050·0051 사용 — journey-read 도 0050번대이므로 0052 부터 쓴다)

#### ADR-0050

```markdown
# ADR-0050: Journey 생성은 비트랜잭션 오케스트레이션 + 짧은 저장 트랜잭션으로 하고, 소유자는 저장 시점에 참조로 연결한다

**날짜**: 2026-10-09
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

JRN-01 은 세션 조회 → 후보 검색(③) → 지도 이동시간(④) → 엔진 → 조립 → 저장 순서로 진행하며, 일정 표시까지 10초 안에 끝나야 한다. 외부 호출 중에 DB 커넥션을 쥐고 있으면 동시 사용자가 늘 때 커넥션 풀이 고갈된다(CSD 11.1, TODO-01 DoD "외부 호출은 트랜잭션 밖"). 조립은 트랜잭션 밖에서 하므로 관리 상태의 AppUser·SessionCondition 이 없고, open-in-view 가 꺼져 있어 LAZY 연관은 트랜잭션 밖에서 접근할 수 없다.

## 결정 (Decision)

`JourneyOrchestrator.create` 는 트랜잭션 없이 실행하고, `JourneyAssembler` 는 소유자가 비어 있는 Journey 를 순수 계산으로 만든다. `JourneyService.save(journey, userId, sessionId)` 가 짧은 `@Transactional` 안에서 `getReferenceById` 로 소유자 참조를 연결(`Journey.assignOwner`)하고 `saveAndFlush` 한 뒤 응답 DTO 변환까지 마친다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: `create` 전체에 `@Transactional`
- **장점**: 코드가 가장 단순하고 엔티티를 그대로 연결할 수 있다.
- **단점**: 외부 호출(수 초) 동안 커넥션을 점유한다. 풀 크기만큼의 동시 요청에서 전체 API 가 멈춘다.
- **채택하지 않은 이유**: 응답시간 목표와 CSD 11.1 위반.

### 대안 2: 불변 Draft 레코드를 넘기고 `save` 안에서 엔티티 생성
- **장점**: 소유자 없는 엔티티라는 중간 상태가 없다.
- **단점**: 엔티티 필드를 복제한 레코드와 변환 코드가 추가된다. CSD 의 JourneyAssembler 역할(Timeline → Journey)과 어긋난다.
- **채택하지 않은 이유**: 중복 비용이 이득보다 크다. `assignOwner` 의 이중 연결 가드와 테스트로 위험을 줄인다.

### 대안 3: 세션 조회 때 얻은 detached 엔티티를 Journey 에 직접 연결
- **장점**: 추가 메서드가 필요 없다.
- **단점**: detached/transient 판별이 모호해 추가 SELECT 가 생길 수 있고, 트랜잭션 밖 엔티티를 다시 쓰게 되어 LAZY 접근 금지 규칙이 깨지기 쉽다.
- **채택하지 않은 이유**: 동작이 암묵적이고 회귀 위험이 크다.

### 대안 4: `TransactionTemplate` 으로 오케스트레이터에서 직접 트랜잭션 열기
- **장점**: 서비스 클래스가 줄어든다.
- **단점**: 트랜잭션 지식이 orchestration 에 새고 CSD 의 JourneyService.save 책임과 어긋난다.
- **채택하지 않은 이유**: 계층 책임 분리.

## 결과 (Consequences)

### 긍정적 효과
- 외부 호출 동안 DB 커넥션 0개. 응답 변환이 트랜잭션 안에서 끝나 LAZY 문제가 없다.
- 소유권은 이미 검증된 식별자만 연결한다. journey-read 가 같은 경계에 Step E 후속(AFTER_COMMIT)을 붙일 수 있다.

### 부정적 효과
- 소유자가 없는 Journey 라는 중간 상태가 존재한다(가드·테스트로 방어).
- CSD 의 `save(Journey)` 시그니처와 달라진다(문서 갱신 필요).

### 리스크
- 조립 중 세션이 삭제되면 FK 위반으로 500. 드문 경우라 감수한다.
- 후속 슬라이스가 `save` 에 외부 호출을 넣으면 경계가 깨진다 → 리뷰 체크리스트에 포함.
```

#### ADR-0051

```markdown
# ADR-0051: 비어 있는 조건은 기본값·폴백 체인으로 채우고, 후보가 없으면 Journey 를 저장하지 않고 오류로 응답한다

**날짜**: 2026-10-09
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

API 설계서는 JRN-01 의 세션 조건이 비어 있어도 에러가 아니라고 한다. 그러나 PlanInputDto 의 transport·walkLevel 은 필수이고 기본값 정책이 어느 문서에도 없다(ports 7.4 #3). 출발 좌표가 없거나 지오코딩이 실패할 수 있고, 후보가 0건일 수 있다. JourneyResponseDto 에는 테마 폴백을 담을 자리가 없다(ports 7.4 #11).

## 결정 (Decision)

출발지는 세션 좌표 → Geocode → 권역 대표 좌표 순으로 정하고, transport=PRIVATE_CAR, walkLevel=NORMAL, 날짜=오늘(Asia/Seoul), 시간=09:00~18:00 을 기본값으로 쓴다. 후보 0건과 빈 타임라인은 Journey 를 저장하지 않고 오류로 응답한다(이번에는 400 INVALID_REQUEST 와 구분 메시지, 최종은 NO_CANDIDATE_FOUND).

## 검토한 대안 (Alternatives Considered)

### 대안 1: 후보 0건에 200 + 테마 폴백 응답
- **장점**: API 설계서 문구와 일치한다.
- **단점**: JourneyResponseDto 에 자리가 없고 ThemeCardResponseDto 가 미확정이며 프론트 분기가 늘어난다.
- **채택하지 않은 이유**: 계약 변경 범위가 커서 3주차에 담을 수 없다. 오류로 구분되는 편이 안전하다.

### 대안 2: 빈 Journey 를 저장하고 반환
- **장점**: 응답 형태가 항상 같다.
- **단점**: 의미 없는 행이 목록(JRN-03)을 오염시키고 화면이 빈 일정을 그려야 한다.
- **채택하지 않은 이유**: 데이터 품질.

### 대안 3: 필수값이 비면 400 으로 거절
- **장점**: 기본값 정책이 필요 없다.
- **단점**: 게스트 진입 단계에서 대부분 비어 있는 조건(CSD 6.3)과 API 문서의 "비어 있어도 에러 아님"에 어긋난다.
- **채택하지 않은 이유**: 사용자 흐름이 끊긴다.

### 대안 4: 동반자·체력에서 기본값을 추정
- **장점**: 개인화된 기본값.
- **단점**: AT-13 이 미결인 정책을 임의로 정하게 된다.
- **채택하지 않은 이유**: engine-2 와 팀 결정 이후로 미룬다.

## 결과 (Consequences)

### 긍정적 효과
- 조건이 비어 있어도 후보가 있으면 일정이 만들어지고, 실패 사유는 메시지로 구분된다.
- 기본값이 한 클래스(PlanInputAssembler)에 모여 팀 확정 시 한 곳만 바꾼다.

### 부정적 효과
- 기본값이 사용자 의도와 다를 수 있고 응답에 기본값 사용 여부가 표시되지 않는다.
- 출발지를 권역 대표 좌표로 대체해도 클라이언트는 알 수 없다.
- 후보 없음이 400 이라 클라이언트는 메시지로만 구분한다(코드 교체 전).

### 리스크
- 최종 코드(NO_CANDIDATE_FOUND) 교체 시 클라이언트·계약 JSON 변경이 필요하다 → 교체 지점을 코드 한 줄과 계약 항목 하나로 제한했다.
```

---

## 8. S2~S5 작업 분배 · 검증 명령

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.4 의 신규 타입 **뼈대**. 메서드 본문은 `throw new UnsupportedOperationException("S4")`(또는 S5). **생성자는 예외를 던지지 않는다**(필드 저장만 — 기존 `@SpringBootTest` 가 빈을 만든다). 값이 상수인 것은 작성한다: `RegionAnchors` 표, 메시지 상수 3개, `PlanInputAssembler` 기본값·`restMin` 상수, `OrchestrationConfig.journeyEngine`(본문 `new JourneyEngine(...)` 한 줄). 엔티티 `Journey.recordDeparture`/`assignOwner`, `JourneyItem.schedule`, `JourneyResponseDto.from`/`JourneyItemResponseDto.from` **시그니처만**. `JourneyService`(`save` 본문 UOE, 어노테이션은 작성). `JourneyController` 의 의존을 `JourneyOrchestrator` 로 교체. **스텁 클래스는 아직 삭제하지 않는다.** Javadoc 에 책임 한 줄 | `compileJava` 성공. 컨텍스트 로드(`NationalParkTourAiApplicationTests`) 통과. **예상된 실패:** `JourneyControllerWebMvcTest`·`JourneyStubIntegrationTest` 는 S3 에서 대체되므로 S2 시점 실패를 허용 |
| S3 (QA RED) | QA | 스텁 테스트 3종 삭제(`StubJourneyFactoryTest`, `StubJourneyServiceTest`, `JourneyStubIntegrationTest`), `JourneyControllerWebMvcTest` 를 `@MockitoBean JourneyOrchestrator` 로 재작성, 8.2 테스트 전부 + `OrchestrationFixtures`·`JourneyIntegrationSupport`·스크립트 포트 스텁. 선행: `docs/contracts/journey.create.json` 존재(8.5 #1) | `compileTestJava` 성공 + 행동 테스트가 assertion/UOE 로 실패(컴파일 오류 아님). **이미 통과해야 하는 것:** AC-D7, AC-G1~G6(스텁 파일은 아직 있으므로 G7 제외), AC-N4, AC-S4, AC-T3(어노테이션 부분), AC-M7·M8, AC-Q3·Q4, AC-H1(계약 파일 형식) |
| S4 (Impl A-2) | 구현 | 로직 전부(DB 없음): `PlanInputAssembler`, `JourneyAssembler`, `JourneyOrchestrator`, 엔티티 도메인 메서드 3개, `from` 변환, 로그. **`StubJourneyService`·`StubJourneyFactory` 삭제.** 이때 `JourneyService.save` 는 S5 | 단위·WebMvc·합성 AC(E, J, M, N, O, Q, F10·F6, L1, G 전부, H) GREEN. 통합이 필요 없는 부분의 `check` 통과 |
| S5 (Impl B) | 구현 | `JourneyService.save`(Repository 사용: `getReferenceById`/`saveAndFlush`/변환), 통합 AC 전부(A, B, C, D 통합, F, R, T, L2), 계약 JSON 일치 | 모든 AC GREEN, 이 슬라이스 패키지 LINE·BRANCH ≥ 80%, `./gradlew check` 통과 |

- S2~S4 에서 `session/**`·`user/**`·`pipeline/{engine,port,dto,fake}/**` 는 수정하지 않는다. condition 슬라이스가 동시에 `session/user` 를 수정 중이므로 **호출하는 getter·`findById`·`getOwnedSession` 만 의존**한다.

### 8.2 파일 경로

메인 `server/src/main/java/com/npjourney/`:

- `pipeline/orchestration/`: `JourneyOrchestrator`, `PlanInputAssembler`, `JourneyAssembler`, `OrchestrationConfig`, `RegionAnchors`, `ScheduleWindow`, `AssembledPlanInput` (하위 패키지 없음)
- `journey/service/JourneyService` (신규), `journey/entity/{Journey,JourneyItem}` (수정), `journey/dto/{JourneyResponseDto,JourneyItemResponseDto}` (수정), `journey/controller/JourneyController` (수정)
- 삭제: `journey/service/StubJourneyService`, `journey/service/StubJourneyFactory`

테스트 `server/src/test/java/com/npjourney/`:

| 파일 | AC |
|---|---|
| `pipeline/orchestration/OrchestrationFixtures` (지원) | 6.0 |
| `pipeline/orchestration/PlanInputAssemblerTest` | E1~E11, D1~D6(단위), D7(`RegionAnchors`), D9 |
| `pipeline/orchestration/JourneyAssemblerTest` | J1~J7, R3 |
| `pipeline/orchestration/JourneyOrchestratorTest` | O1~O10, L1 |
| `pipeline/orchestration/OrchestrationContractTest` | Q1, Q2 (Fake 직접 `new`, Spring 없음) |
| `pipeline/orchestration/OrchestrationConfigTest` | Q3 (`ApplicationContextRunner`) |
| `pipeline/orchestration/OrchestrationDependencyRulesTest` | G1~G6 (소스 텍스트 스캔, 작업 디렉터리 `server/`), G7 |
| `journey/entity/JourneyDomainMethodsTest` | N1~N5 |
| `journey/dto/JourneyResponseDtoTest` | M1~M8 |
| `journey/service/JourneyServiceTest` | S1~S5 |
| `journey/controller/JourneyControllerWebMvcTest` (재작성) | F1, F2, F6, F7, F10, F11(부분), F12(부분) |
| `journey/contract/JourneyCreateContractFileTest` | H1~H3 |
| `journey/integration/JourneyIntegrationSupport` (지원) | 6.0 |
| `journey/integration/JourneyCreateIntegrationTest` | A1~A13, F1~F5·F8~F9·F11~F12(통합), R1, R2, L2 |
| `journey/integration/JourneyCreateFailureIntegrationTest` | C1~C10 (스크립트 포트 스텁) |
| `journey/integration/JourneyCreateOriginIntegrationTest` | D1~D6, D8 (Geocode 스텁) |
| `journey/integration/JourneyCreateConditionsIntegrationTest` | B1~B4 (조건-민감 스텁) |
| `journey/integration/JourneyCreateTransactionIntegrationTest` | T1~T5 (데코레이터·스파이) |
| `NationalParkTourAiApplicationTests` (기존, 수정 금지) | Q4 회귀 |

### 8.3 커버리지

- `pipeline/orchestration/**`, `journey/service`, `journey/entity`, `journey/controller` 는 JaCoCo 제외 목록(`**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`)에 해당하지 않아 **측정된다**(전체 번들 LINE·BRANCH 80%, `check` 가 강제). `build.gradle` 은 수정하지 않는다(QA 소유 블록).
- **`journey/dto/**` 는 제외**되어 `JourneyResponseDto.from` 의 분기(returnArrivalTime, segments, routeEstimated 4가지, null 안전)가 측정되지 않는다 → 게이트가 보호하지 않으므로 **AC-M1~M8 을 반드시 작성**한다.
- 분기 체크: 일정 창 기본값/역전/경계, 출발지 체인 6분기, `restMinOf` 3분기, 프로필 있음/없음/값 없음, 제목 3분기, 후보 없음/빈 타임라인/정상, `assignOwner` 가드, `schedule` null 허용. AC 로 모두 덮인다.
- `pipeline/orchestration` 에 `dto/` 하위 디렉터리를 만들지 않는다(AC-G3).

### 8.4 검증 명령 (저장소 루트에서 `server/` 로 이동해 실행)

```
cd server
./gradlew compileJava compileTestJava                                          # S2, S3
./gradlew test --tests "com.npjourney.pipeline.orchestration.*"                # S3(RED) · S4 : Docker 불필요
./gradlew test --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.dto.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*"   # Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.*"                   # S5 : Docker(Testcontainers) 필요
./gradlew check                                                                # 최종: 전체 테스트 + jacocoTestCoverageVerification
```

(PowerShell 은 `.\gradlew.bat`.) `journey.integration.*` 는 실제 PostgreSQL 16 컨테이너가 필요하다. 회귀 확인: `com.npjourney.session.*`, `com.npjourney.pipeline.*`(특히 `PipelineDependencyRulesTest`, `engine.*`), `com.npjourney.auth.*`, `SchemaMappingTest`, `NationalParkTourAiApplicationTests`.

### 8.5 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **`docs/contracts/journey.create.json` 작성 (오케스트레이터, S1 직후·S3 이전).** 파일 작성은 오케스트레이터이며 Handoff 는 키/값 규칙만 준다.
   - `id: "JRN-01"`, `request.body: {"sessionId": "<uuid>"}`(키는 `JourneyCreateRequestDto`).
   - `responses.201.data`: 키 집합은 `journey.stub.json` 과 **같다**(17필드, `items[*]` 18필드, `origin{name,point{lat,lng}}`, `timing` 6필드, `segments[*]` 4필드, `mapRoute[*]{lat,lng}`). 값 규칙: `items` 는 **3개**(Fake NAEJANGSAN 샘플 순서 `TRAIL`→`FOOD`→`SIGHTSEEING`, `placeRefId` 900001~900003), `reasonStatus="PENDING"`, 모든 `items[].recommendReason=null`, `memo=null`, `status="PLANNING"`, `addedVia="INITIAL"`, `completed=false`, `items[2].travelTimeToNextMin=null`, `items[2].travelEstimated=false`, `title="내장산 국립공원 당일여행"`, `journeyId` 는 임의 UUID(스텁 고정값 아님), 시각 오프셋 `+09:00`, 시간 정합성(AC-H2)을 만족. 값은 예시이며 테스트는 키 집합만 비교한다(실제 Fake 실행 결과와 숫자가 달라도 된다). `description` 에 "Step E 후속 전까지 PENDING 고정, 후보 없음/가용 시간 오류는 400" 을 적는다.
   - 오류 예시(`message` 는 2.9 상수와 정확히 같다): `responses.400.sessionId`(`INVALID_REQUEST`, `sessionId: ...`), `responses.400.noCandidate`(`INVALID_REQUEST`, `NO_CANDIDATE_MESSAGE`), `responses.400.invalidWindow`(`INVALID_REQUEST`, `INVALID_WINDOW_MESSAGE`), `responses.400.emptyTimeline`(`INVALID_REQUEST`, `EMPTY_TIMELINE_MESSAGE`), `responses.401`(`UNAUTHORIZED`, `인증이 필요합니다.`), `responses.403`(`FORBIDDEN`, `접근 권한이 없습니다.`), `responses.404`(`SESSION_NOT_FOUND`, `조건 세션을 찾을 수 없습니다.`).
   - `journey.stub.json` 은 **그대로 둔다**(삭제·수정 금지).
2. **`ErrorCode.NO_CANDIDATE_FOUND` (핫스팟, 통합 담당).** 추가: `NO_CANDIDATE_FOUND(HttpStatus.UNPROCESSABLE_ENTITY, "조건에 맞는 후보 장소를 찾을 수 없습니다.")`(상태 코드는 7.4 #1 결정에 따름). 추가한 뒤 **교체 한 줄:** `JourneyOrchestrator.noCandidate` 의 `ErrorCode.INVALID_REQUEST` → `ErrorCode.NO_CANDIDATE_FOUND`, 테스트 상수 `OrchestrationFixtures.NO_CANDIDATE_CODE` 와 `journey.create.json` 의 `400.noCandidate`/`400.emptyTimeline` 항목(→ `422`). 이 슬라이스 PR 에서는 하지 않는다. 문서: API 설계서 05 시트 에러코드·`api-design` 스킬의 "422 불사용" 문구 정리.
3. **ADR:** 7.6 의 두 초안을 `docs/adr/0050-journey-create-transaction-boundary.md`, `docs/adr/0051-fallback-policy-no-candidate.md` 로 작성하고 `docs/adr/README.md` 색인에 추가. journey-read 는 `0052` 부터 사용.
4. **변경 불필요 확인:** `build.gradle`(새 의존성 없음, JaCoCo 제외 목록 그대로), `application*.yml`(`app.engine.stay-time` 이미 존재), `SecurityConfig`/`PublicEndpoints`(`/journeys` 는 이미 authenticated), Flyway(`V1__*`, V30~V39 불필요), 기존 `@ActiveProfiles("fake")`(이미 있음).
5. **문서 갱신 PR(서버 PR 과 분리):**
   - API 설계서 JRN-01: 벨리데이션 문구("후보 0건→테마 폴백")를 현재 동작으로(7.2 #1), 주요 에러코드에 `INVALID_REQUEST`(가용 시간/후보 없음)·`ROUTE_CALL_FAILED`, 시간 `+09:00` 응답.
   - CSD v3: 9.2 `JourneyService.save(Journey, userId, sessionId)`, 8.2 `JourneyResponseDto.from(Journey)`, 10.2 `JourneyAssembler`(Timeline 만, Step E 후속), 10.2 `JourneyEngine.plan(input, matrix)`(engine-1 7.2 #1)와의 일관성.
   - TODO-01 4.10 체크(JRN-01 실제 흐름 완료, 제목 규칙·기본값은 가정 표기), 3주차 확인 사항 "보행량·동반자가 달라지는지"는 **Fake 한계로 부분 확인**임을 명시, `session.handoff` 8.2 #5 처리 완료 표시.
6. **① 프론트:** JRN-01 실제 응답을 처리한다 — `reasonStatus=PENDING`/`recommendReason=null`, 400 의 후보 없음·가용 시간 오류 메시지 표시, 응답 지연(스피너). 계약은 `journey.create.json`.
7. **③④ 인계(7.5 #6):** `CandidateSearch` 의 `walkLevel`/`companion` 반영 여부 재확인(AC-B3), `TravelTimeService` 행렬 완전성 계약 테스트 재사용.

### 8.6 리뷰 체크리스트 (Review/Security 용)

- [ ] `session/**`·`user/**`·`pipeline/{engine,port,dto,fake}/**`·`build.gradle`·`ErrorCode`·`application*.yml`·`V1__*`·`SecurityConfig` 변경 없음. 엔티티·DTO 는 메서드 추가만, 기존 시그니처 유지.
- [ ] `JourneyOrchestrator`·`PlanInputAssembler`·`JourneyAssembler` 에 `@Transactional` 없음. `JourneyService.save` 만 쓰기 트랜잭션. 외부 포트 호출이 모두 `save` 밖.
- [ ] `getOwnedSession` 반환 엔티티의 `getUser()`/`getTheme()` 호출 없음. `X-User-Id` 읽는 코드 없음.
- [ ] 시간 역전 검증이 `CandidateSearch` 호출 전. 후보 없음일 때 `GeocodeClient`/`TravelTimeService` 호출 없음.
- [ ] 출발지 문자열·좌표·userId 를 로그·예외 메시지·응답에 남기지 않음. `fallbackThemeIds` 값 비노출.
- [ ] `IllegalStateException`(행렬 누락)을 잡아 400 으로 바꾸지 않음. `IllegalArgumentException` 사용 없음.
- [ ] `Journey.reasonStatus=PENDING` 을 명시 설정. `transport` 는 PlanInput 의 실제 사용 값.
- [ ] `ReasonGeneration` 의존·호출 없음. `Clock` 빈 신규 생성 없음. `StayTimePolicy`/`StayTimeProperties` 중복 등록 없음.
- [ ] `JourneyController` 가 Repository·엔티티를 import 하지 않음. 응답은 DTO 만.
- [ ] 스텁 클래스·스텁 테스트 삭제, `journey.stub.json` 보존.
- [ ] `pipeline/orchestration` 하위 패키지 없음, 커버리지 80% 이상, AC-M(DTO) 테스트 존재.
