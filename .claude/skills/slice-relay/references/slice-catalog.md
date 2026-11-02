# 슬라이스 목록 (② 백엔드 코어, TODO-01 기준)

다음 슬라이스는 **"의존" 열의 슬라이스가 모두 통합된 것** 중에서 고른다. 일정(주차)이 같으면 의존이 적은 것부터. 상태는 통합할 때마다 갱신한다.

## 1. 목록

| 슬라이스 | TODO-01 | 주차 | 의존 | 상태 | 수정 경로 (server/src/main/java/com/npjourney/…) | Flyway | ADR |
|---|---|---|---|---|---|---|---|
| ports | 4.7 | 2 | — | 통합됨(10/6 리베이스 이전 이력) | `pipeline/{port,dto,fake}` | 없음 | 0020~0029 |
| auth | 4.5 | 2 | — | 통합됨(00d282c) | `auth/**`, `user/{controller,service,dto}`, `common/config/SecurityConfig`(예외) | V10~V19 | 0001~0009 |
| session | 4.6 | 2 | auth | 통합됨(f9d9d8c) | `session/**`, `journey/{controller,dto,service}`(JRN-01 스텁) | V20~V29 | 0010~0019 |
| engine-1 | 4.9 | 3 | ports | 통합됨(c3ab0d0) | `pipeline/engine/**` | 없음 | 0040~0049 |
| condition | 4.8 | 3 | session, ports | 통합됨(090fc21) | `session/**`(병합 정책·SES-02), `user/**`(USR-02~04) | V20~V29 | 0010~0019 |
| orchestration | 4.10 | 3 | session, engine-1 | 통합됨(70c8b86) | `pipeline/orchestration/**`, `journey/**` | V30~V39 | 0050~0059 |
| engine-2 | 4.11 | 4 | engine-1 | 통합됨(4a188ce) | `pipeline/engine/**` | 없음 | 0041~0049 |
| journey-read | 4.12 | 4 | orchestration | 통합됨(6d80280) | `journey/**`, `common/config/AsyncConfig`(통합 요청) | V30~V39 | 0052~0059 |
| edit | 5주차 | 5 | journey-read | 통합됨(fdcc23c) | `journey/**`(편집), `pipeline/orchestration/**` | V30~V39 | 0060~0069 |
| replan | 6주차 | 6 | edit | 통합됨(154a684) | `pipeline/engine/**`(lockedItems), `journey/**`(replan) | 없음 | 0070~0079 |
| manage | 7주차 | 7 | replan | 통합됨(7acaf20) | `journey/**`, `user/**`(프로필 승격·잠금 조회) | 없음 | 0080~0089 |

번호대: 통합 담당 ADR `0030~0039`, engine Flyway `V40~`. 사용 중인 ADR: 0010(condition), 0040(engine-1), 0041~0043(engine-2), 0050·0051(orchestration), 0052·0053(journey-read), 0060~0063(edit), 0070~0073(replan), 0080~0085(manage). 다음 슬라이스는 `0090~`을 쓴다. 새 슬라이스가 생기면 비어 있는 10단위 번호대를 배정하고 이 표에 적는다.

## 2. 슬라이스 블록 (프롬프트 작성용)

공통 블록(`assets/common-block.md`) 뒤에 붙인다. 아래 블록은 작성 시점의 계약을 반영한 것이다. 쓰기 전에 직전 통합의 보고서·Handoff에서 바뀐 계약(포트 시그니처, ③④ 합의 결과)이 있는지 확인해 고친다.

### session (4.6) — auth 통합 후

```
[슬라이스: session — TODO-01 4.6절]
- 사용자 식별은 CurrentUserProvider(JWT 구현, auth 머지됨)만 사용한다. @WebMvcTest 에서는 CurrentUserProvider 를 @MockitoBean 으로 대체하고, 통합 테스트는 USR-01 로 받은 Bearer 토큰을 쓴다.
- SES-01 POST /api/v1/sessions → 201 SessionConditionResponseDto. 요청에 userId 는 받지 않는다(토큰 사용자). sessionId 는 서버가 UUID 로 발급. themeId 가 있으면 존재 확인(없으면 THEME_NOT_FOUND), 사용자 행이 없으면 USER_NOT_FOUND.
- 요청 DTO 필드(v6): themeId, region, purpose, companion, foodPref, date, durationType, departurePoint, departureLat/Lng, availableTimeStart/End, transport, maxWalkLevel. 예산·숙박·단체 필드는 없다. enum 허용값 밖은 400. 좌표 범위·시간 순서 검증은 확정 전(AT-06)이라 넣지 않는다.
- SessionCondition 엔티티에 폼 반영 도메인 메서드(applyForm 등)를 추가한다(setter 금지). 응답은 SessionConditionResponseDto.from(entity). ports 슬라이스의 테스트 헬퍼 SessionConditionFixtures(ReflectionTestUtils 사용)는 새 도메인 메서드로 교체해도 된다(ports 테스트가 계속 통과해야 함).
- SES-03 GET /api/v1/sessions/{sessionId}: 본인 것만(assertOwner). 없으면 SESSION_NOT_FOUND, 남의 것이면 403.
- JRN-01 스텁 POST /api/v1/journeys, body {sessionId}: 세션 존재·본인 확인 후 고정된 JourneyResponseDto(reasonStatus=DONE, 내장산 당일 예시 2~3곳, origin·timing·segments·mapRoute 포함)를 201 로 반환하고 DB 에 저장하지 않는다. 필드는 CSD v3 8.2절(v6 삭제분 제외)·API 설계서 v1.2 필드명 그대로. 이후 orchestration 슬라이스가 실제 흐름으로 교체하므로 스텁 생성부는 한 클래스(예: StubJourneyFactory)로 격리하고 컨트롤러·DTO 는 유지한다.
- Flyway 는 필요 없을 가능성이 높다(필요하면 V20~V29).
- 필수 테스트: enum 허용값 밖 400, themeId 없음 404, 토큰 없음 401, 남의 세션 403, 응답 래퍼와 필드명이 계약 JSON 과 일치.
- 계약 JSON: docs/contracts/session.create.json, session.get.json, journey.stub.json (요청·응답 쌍, ApiResultDto 래퍼, 시각은 ISO-8601 오프셋). ①이 MSW 목업에 그대로 쓸 수 있어야 한다.
- ADR 은 필요 없다.
```

### engine-1 (4.9) — ports 통합 후

```
[슬라이스: engine-1 — TODO-01 4.9절 + docs/design/handoff/ports.handoff.md 2.2~2.4, 7.3~7.4]
- 패키지 com.npjourney.pipeline.engine. 순수 Java·불변 record, jakarta.persistence/org.springframework.data import 금지. DB·Flyway·컨트롤러·계약 JSON 없음. 엔진 클래스를 이름이 dto 인 하위 패키지에 두지 않는다(build.gradle coverageExcludes 의 **/dto/** 에 걸려 측정에서 빠진다).
- 입력·출력은 pipeline.dto 의 PlanInputDto → TimelineDto 를 그대로 쓴다. ports 계약(pipeline.port, pipeline.dto)은 수정 금지 — 바꿔야 하면 정지하고 보고한다. 10/7 ③④ 합의로 포트 의미가 바뀌었다는 지시가 따로 오기 전에는 현재 Handoff 를 따른다.
- 빈 등록 금지(이 슬라이스 한정): 기존 NationalParkTourAiApplicationTests(@SpringBootTest, 프로필 없음)는 수정하지 않는다. RatingWeightProvider 실구현(③, @Profile("!fake"))이 아직 없어 포트를 주입받는 빈을 등록하면 이 테스트가 NoSuchBeanDefinitionException 으로 깨진다. 엔진 클래스는 생성자 주입을 받는 일반 클래스로만 만들고, 빈 등록(@Configuration)과 @EnableConfigurationProperties 는 orchestration 슬라이스로 넘긴다. StayTimeProperties 는 @ConfigurationProperties 를 붙인 record(코드 기본값)로 두되 테스트에서는 직접 생성한다. 이 결정을 Handoff 7번과 최종 보고에 적는다.
- 클래스: StayTimeProperties·StayTimePolicy(후보 stayMin 우선 → durationMin → 카테고리 기본값), JourneySequencer, TimeslotAssigner, ConstraintValidator(1차: 귀가 도착 마감만), JourneyEngine. 시그니처는 new JourneyEngine(RatingWeightProvider, StayTimePolicy) + TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix). 엔진은 RatingWeightProvider 외의 포트를 호출하지 않는다. 다르게 정해야 하면 Handoff 2번에 근거와 함께 적는다.
- 순서 규칙: 카테고리 큰 틀 TRAIL→FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING(COMMERCIAL 위치는 가정, Handoff 7번). 같은 카테고리 안에서는 score × weightOf(placeType, placeRefId) 상위 후보를 먼저 고려하고, 직전 위치에서 그리디 최근접으로 고른다. 가중치는 엔진에서 한 번만, 후보당 1회 호출로 곱한다(ports 2.4 #2). 동점은 입력 순서 유지. 가중치 0.0 은 제외가 아니라 최하위(AT-12 미결, 가정으로 기록).
- 시간: startTime 출발 → origin→첫 장소 → 체류 → … → 마지막 장소→input.returnPoint(). 이동시간은 TravelTimeMatrix 에서만 가져오고, 구간 누락(returnPoint≠origin 포함)은 계약 위반(IllegalStateException, 호출자 버그)으로 본다. estimated 플래그를 슬롯·출발·귀가 구간에 그대로 전달한다. 시간대는 입력 OffsetDateTime 의 오프셋을 유지한다.
- 마감 초과(returnArrival > endTime): 다음 순위 후보로 교체 → 그래도 넘으면 마지막 장소 제거 → 반복. endTime <= startTime 도 예외 없이 이 규칙을 거쳐 빈 결과가 된다(입력 검증은 호출자 책임).
- 빈 결과(후보 0건 또는 전부 제거): slots 빈 목록, departure = returnArrival = startTime, originTravelMin·returnTravelMin = null, 두 estimated = false. ports 7.3 의 "returnArrival 필수 재확인"을 이 정책으로 닫는다.
- lockedItems 는 입력으로만 받고 사용하지 않는다(6주차). staminaLevel·식사시간·restMin 규칙은 engine-2(4.11) 범위라 넣지 않는다.
- StayTimeProperties 기본값은 코드 기본값(예시: FOOD 60, SIGHTSEEING 60, EXPERIENCE 90, COMMERCIAL 40, LODGING 0, TRAIL 은 durationMin, 없으면 카테고리 기본값). 값 확정은 팀 결정 대기로 Handoff 7번에 기록하고, application.yml 키·기본값 제안은 통합 요청에 적는다(반영은 orchestration 이 빈을 등록할 때).
- 필수 테스트(Spring 없는 순수 JUnit): 고정 후보·행렬로 기대 순서, 시각 배정(출발·귀가 포함, 오프셋 유지), 마감 초과 시 교체·제거, 가중치에 따른 순서 변화와 weightOf 후보당 1회 호출, 가중치 0.0, 빈 후보, endTime <= startTime, 결정론(같은 입력 → equals 출력, AT-02), estimated 전달, 구간 누락 시 예외, stayMin/durationMin/기본값 우선순위. FakeRatingWeightProvider 는 항상 1.0 이므로 가중치 테스트는 람다 스텁을 쓴다.
- 커버리지: jacocoTestCoverageVerification 은 전체 합계라서 QA 는 jacocoTestReport.xml 에서 com/npjourney/pipeline/engine 패키지의 LINE·BRANCH 를 따로 뽑아 보고한다. 패키지 기준 80% 미만이면 FAIL. 변이 점검 1건 이상(마감 비교 연산자, 가중치 곱 등)을 기록한다.
- ADR: 순서 알고리즘(그리디 최근접 vs 전역 최적화)을 기록할 가치가 있으면 0040~0049 번호대로 오케스트레이터가 작성한다. README 색인은 고치지 않는다.
```

### condition (4.8) — session 통합 후 (orchestration 과 병렬)

```
[슬라이스: condition — TODO-01 4.8절 + docs/design/handoff/session.handoff.md(계약) + ports.handoff.md 의 ConditionExtraction]
- 범위: SES-02(대화 보정), USR-02 프로필 조회, USR-03 프로필 upsert, USR-04 프리필. 엔드포인트·필드명은 docs/api/api설계문서.md 의 SES-02·USR-02~04 정의 그대로. 인증은 CurrentUserProvider(본인 세션만, SES-03 과 같은 404 → 403 순서).
- ConditionMergePolicy(session/ 아래 순수 계산 클래스, 불변 record 입출력): merge(현재 조건, 추출 결과) → (applied, conflicts). 비어 있는 필드만 채우고 폼으로 이미 값이 있는 필드는 절대 덮어쓰지 않는다. 값이 다르면 conflicts 에 넣는다.
- SessionCondition 도메인 메서드 추가: applyQuickAnswers(칩 코드 → travelStyle·restLevel·foodPref), applyExtracted(병합 결과 반영). setter 금지. 기존 applyForm 은 바꾸지 않는다(applyForm 은 travelStyle·restLevel·refineText 를 건드리지 않는다).
- 칩 코드 매핑표는 ①과 아직 합의 전이면 가정으로 두고 Handoff 7번에 표로 적는다(한 클래스/enum 에 격리해 나중에 값만 바꾸게).
- SES-02 흐름: 칩 매핑 → userText 가 비어 있지 않을 때만 ConditionExtraction 호출 → 병합 → 저장. 충돌은 event_log(type condition_conflict)에 남긴다. record 패키지(EventLog, EventLogRepository)는 다른 팀원 소유이므로 기존 생성자·팩토리만 쓰고, 고쳐야 하면 통합 요청에 적는다.
- LLM 실패(ConditionExtraction 예외 또는 실패 결과): 칩·폼 반영분은 저장하고 응답은 성공으로 하되 추출 실패를 응답 필드로 알린다(필드 형태는 API 설계서 우선, 없으면 가정으로 기록). 외부 호출은 트랜잭션 밖에서 한다(읽기 → 호출 → 짧은 트랜잭션으로 저장).
- USR-02: 프로필 행이 없으면 404 가 아니라 null 필드 응답. USR-03: upsert(UserProfile 도메인 메서드, setter 금지). USR-04: profile + 최근 세션 1건(참고용, 수정 안 함).
- 병렬 경계: orchestration 슬라이스가 동시에 진행된다. journey/**, pipeline/orchestration/**, pipeline/engine/** 는 수정하지 않는다. SessionConditionService.getOwnedSession 과 SessionConditionResponseDto 의 기존 시그니처는 orchestration 이 쓰므로 바꾸지 않는다(추가만).
- 이 슬라이스에서 ConditionExtraction 을 주입받는 빈이 처음 생긴다. 기존 공용 @SpringBootTest 에는 fake 프로필이 이미 붙어 있다. 새 통합 테스트도 SessionIntegrationTestSupport 를 상속하거나 @ActiveProfiles("fake") 를 붙인다. LLM 호출 횟수 검증은 Fake 대신 Mockito mock/spy 를 쓴다.
- 필수 테스트: 폼 값 불변(병합 단위 테스트), userText 없으면 ConditionExtraction 호출 0회, LLM 실패여도 칩 반영분 저장 + 성공 응답, 충돌 시 event_log 1행, 남의 세션 403·없는 세션 404·토큰 없음 401, USR-02 프로필 없음 → null 필드, USR-03 두 번 호출 시 1행 유지, 계약 JSON 일치.
- 계약 JSON: docs/contracts/session.refine.json, user.profile.get.json, user.profile.put.json, user.prefill.json (요청·응답 쌍, ApiResultDto 래퍼). ①이 MSW 에 그대로 쓴다.
- Flyway 는 V20~V29(필요할 때만). 새 ErrorCode 가 필요하면 통합 요청. ADR 은 칩 매핑·병합 정책을 기록할 가치가 있으면 0010~0019.
```

### orchestration (4.10) — session·engine-1 통합 후 (condition 과 병렬)

```
[슬라이스: orchestration — TODO-01 4.10절 + docs/design/handoff/{engine-1,session,ports}.handoff.md(계약)]
- 범위: JRN-01 POST /api/v1/journeys 를 스텁에서 실제 생성 흐름으로 교체한다. StubJourneyService·StubJourneyFactory 와 그 단위 테스트는 삭제하고(RED 커밋에 삭제 이유를 적는다), JourneyController·journey DTO·엔드포인트·docs/contracts/journey.stub.json 의 키는 유지한다. 실제 흐름의 응답 예시는 docs/contracts/journey.create.json 으로 새로 만든다.
- 패키지: pipeline/orchestration(JourneyOrchestrator, PlanInputAssembler, JourneyAssembler, 엔진 빈 설정), journey/service(JourneyService.save), journey/entity(도메인 메서드 추가만).
- 엔진 빈 등록: pipeline/orchestration 의 @Configuration 에 @Bean JourneyEngine journeyEngine(RatingWeightProvider, StayTimePolicy). StayTimePolicy·StayTimeProperties 는 engine-1 이 이미 빈으로 등록했다(JourneyEngineConfig) — 다시 등록하지 않는다. 공용 @SpringBootTest 의 fake 프로필은 통합 때 이미 붙였다.
- JourneyOrchestrator.create(sessionId): 트랜잭션 없이 세션 확인(SessionConditionService.getOwnedSession 재사용, 404 → 403) → PlanInputDto 조립 → B CandidateSearch → C TravelTimeService 행렬 → D JourneyEngine.plan(input, matrix) → JourneyAssembler → JourneyService.save(짧은 트랜잭션). 지연 로딩 연관은 트랜잭션 밖에서 건드리지 않는다(필요한 값은 조회 시점에 DTO/record 로 꺼낸다).
- PlanInputDto 조립(Asia/Seoul): origin = 세션 출발 좌표 → 없으면 GeocodeClient(departurePoint) → empty 면 권역(region/park) 대표 좌표(상수 표, 가정으로 기록). startTime/endTime = date + availableTimeStart/End. returnPoint = origin(1차). transport·walkLevel 이 null 이면 기본값(ports Handoff 7.4 #3 을 여기서 결정, Handoff 7번에 기록). staminaLevel 은 UserProfile 을 읽기만 한다(없으면 null, AT-13 결정은 engine-2). restMin 은 rest_level 매핑(가정으로 표 기록).
- 엔진 호출 전 걸러야 할 것(engine-1 7.4 #6): 후보 0건, endTime <= startTime. 이때의 오류 응답(ErrorCode 이름·HTTP 상태)을 정하고 ErrorCode 추가는 통합 요청에 적는다. 엔진이 빈 타임라인을 돌려준 경우의 처리도 같이 정한다. (확정: 400 `INVALID_REQUEST` + 메시지 구분, 422 `NO_CANDIDATE_FOUND`는 신설하지 않는다.)
- 행렬: 엔진은 구간 누락 시 IllegalStateException(호출자 버그). 행렬이 origin·후보 전체를 덮는지 계약 테스트로 확인한다(Fake 기준). returnPoint ≠ origin 은 다루지 않는다(replan, ports 7.4 #1).
- JourneyAssembler: TimelineDto → Journey·JourneyItem(장소명·좌표·출처 스냅샷, 출발·귀가 헤더 값, estimated). 제목 생성 규칙은 CSD 우선, 없으면 가정으로 기록. 엔티티 상태 변경은 도메인 메서드로만.
- reasonStatus: 저장 시 PENDING(추천 이유 생성 Step E 는 journey-read 슬라이스, AFTER_COMMIT). THEME_FALLBACK 응답 형태(ports 7.4 #11)를 정한다.
- 병렬 경계: condition 슬라이스가 동시에 진행된다. session/**, user/** 는 읽기만 한다(SessionConditionService·SessionCondition·UserProfileRepository 를 호출만, 수정 금지). pipeline/engine/**·pipeline/port·pipeline/dto 도 수정하지 않는다.
- 필수 테스트: Fake 포트 + Testcontainers 로 JRN-01 전체 흐름 201(저장된 journey·journey_item 행 확인), 보행량·동반자를 바꾸면 결과가 달라짐(3주차 확인 사항), 후보 0건·시간 역전 오류 응답, 출발 좌표 없음 → Geocode → 대표 좌표 폴백, 남의 세션 403·없는 세션 404·토큰 없음 401, 외부 포트 호출이 트랜잭션 밖인지(TransactionSynchronizationManager.isActualTransactionActive() 로 확인), 응답 키가 계약 JSON 과 일치, 생성 소요시간을 로그로 1회 측정해 보고.
- Flyway 는 V30~V39(필요할 때만). ADR 은 0050~0059(예: 오케스트레이션의 트랜잭션 경계, 폴백 정책).
```

### journey-read (4.12) — orchestration 통합 후

```
[슬라이스: journey-read — TODO-01 4.12절 + docs/design/handoff/{orchestration,session,ports}.handoff.md(계약)]
- 범위: Step E 비동기 실행과 조회 API. JRN-02 GET /api/v1/journeys/{journeyId}, JRN-03 GET /api/v1/journeys, JRN-04 PATCH /api/v1/journeys/{journeyId}/status, JRN-05 PUT /api/v1/journeys/{id}/memo. JRN-06(live)은 이번 슬라이스 범위 밖이다. 엔드포인트·필드명은 docs/api/api설계문서.md 의 정의 그대로. 인증은 CurrentUserProvider(본인 Journey만, 없으면 404 → 남의 것이면 403).
- 패키지: journey/{controller,service,dto,entity,repository}, 이벤트·리스너 클래스는 journey/ 아래(예: journey/event). common/config/AsyncConfig 는 핫스팟이 아니지만 다른 팀 영역과 겹칠 수 있으므로 통합 요청에 적는다(만들 파일은 슬라이스에서 작성해도 되는지 Handoff 에서 먼저 정한다).
- Step E: JourneyService.save 커밋 직후 @TransactionalEventListener(phase = AFTER_COMMIT) + @Async 로 ReasonGeneration(pipeline.port)을 호출한다. 호출은 트랜잭션 밖, 결과 저장은 JourneyService.updateReasons 의 짧은 트랜잭션. 성공 → reasonStatus DONE, 실패·타임아웃 → FAILED + event_log. Step E 가 어떻게 실패해도 JRN-01 은 201 이다. 스레드풀 크기·타임아웃은 코드 기본값으로 두고 Handoff 7번에 가정으로 기록한다. orchestration 은 저장 시 reasonStatus=PENDING 으로만 남겨 두었다(JourneyService.save 의 시그니처는 save(Journey, userId, sessionId)).
- JRN-02 상세: JourneyResponseDto.from(Journey) 를 재사용하되, DB 에서 다시 읽은 시각은 hibernate.jdbc.time_zone=UTC 때문에 UTC 오프셋일 수 있다. 응답 시각을 +09:00 로 정규화할지 정하고(orchestration Handoff 7.5 #3) DB 값을 직접 읽는 테스트로 확인한다. origin, timing(returnArrivalTime 계산), segments(estimated), mapRoute(origin + items 좌표)는 기존 JRN-01 응답과 같은 키 집합이어야 한다(docs/contracts/journey.create.json 과 비교).
- JRN-03 목록: 토큰 사용자 + status 필터, itemCount. N+1 이 없음을 쿼리 수를 세는 테스트로 증명한다.
- JRN-04 상태 전이: 계획중 → 진행중 → 종료만 허용, 위반 시 409(필요하면 새 ErrorCode 를 통합 요청에 적는다. 임시로는 기존 코드 중 가장 가까운 것을 쓰고 교체 지점을 한 줄로 격리한다). 상태 변경은 Journey.changeStatus 도메인 메서드로만.
- JRN-05 메모: Journey.updateMemo 도메인 메서드, 길이 상한은 가정으로 기록.
- 이미 있는 엔티티 메서드(Journey.rename, updateMemo, changeStatus, JourneyItem.markCompleted/unmarkCompleted)는 orchestration 에서 테스트되지 않았다(journey/entity 라인 89.3%). 이 슬라이스가 쓰는 만큼 테스트로 덮는다.
- 병렬 경계: pipeline/orchestration/** 는 JourneyService.save 호출부 외에는 수정하지 않는다. 이벤트 발행이 필요하면 JourneyService.save 안에서 ApplicationEventPublisher 로 발행하되, 오케스트레이터의 외부 호출이 트랜잭션 밖이어야 한다는 orchestration 의 테스트(AC-T)가 계속 통과해야 한다. session/**, user/**, pipeline/engine/**, pipeline/port, pipeline/dto 는 읽기만 한다. 고쳐야 하면 통합 요청에 적는다.
- 필수 테스트: Step E 실패해도 JRN-01 201 + reasonStatus FAILED 로 바뀜, Step E 성공 시 DONE + 이유 저장, 커밋 전에는 Step E 가 실행되지 않음(롤백 시 이벤트 무발생), 남의 Journey 403·없는 Journey 404·토큰 없음 401, 상태 전이 위반 409, N+1 쿼리 수, 시각 오프셋 직접 읽기, 응답 키가 계약 JSON 과 일치. 비동기 검증은 Awaitility 대신 이미 build.gradle 에 있는 수단으로 하고, 새 의존성이 필요하면 정지하고 보고한다.
- 계약 JSON: docs/contracts/journey.get.json, journey.list.json, journey.status.json, journey.memo.json (요청·응답 쌍, ApiResultDto 래퍼, 시각은 ISO-8601 오프셋). ①이 MSW 에 그대로 쓴다. 기존 journey.create.json 의 키는 바꾸지 않는다.
- Flyway 는 V30~V39(필요할 때만). ADR 은 0052~0059(예: Step E 비동기 경계와 실패 처리).
```

### engine-2 (4.11) — engine-1·orchestration 통합 후

```
[슬라이스: engine-2 — TODO-01 4.11절 + docs/design/handoff/engine-1.handoff.md 2.1~2.6, 7.3~7.4 + orchestration.handoff.md 2.5]
- 패키지 com.npjourney.pipeline.engine 만 수정한다. 순수 Java·불변 record, jakarta.persistence/org.springframework.data import 금지. DB·Flyway·컨트롤러·계약 JSON 없음. 엔진 클래스를 이름이 dto 인 하위 패키지에 두지 않는다(build.gradle coverageExcludes 의 **/dto/** 에 걸려 측정에서 빠진다). engine-1 의 package-private 구조(JourneySequencer, TimeslotAssigner, ConstraintValidator, LegLookup)를 확장하고 새로 갈아엎지 않는다.
- 호환 경계(가장 중요): pipeline/orchestration 의 OrchestrationConfig 가 new JourneyEngine(RatingWeightProvider, StayTimePolicy) 로 호출한다. 이 2인자 생성자와 TimelineDto plan(PlanInputDto, TravelTimeMatrix) 시그니처를 바꾸지 않는다. 새 규칙의 설정은 코드 기본값을 가진 불변 record(StayTimeProperties 와 같은 방식, defaults() 제공)로 두고 2인자 생성자는 기본값으로 위임한다. 설정값을 바꿀 수 있는 오버로드를 추가하는 것은 허용하지만 빈 배선 변경(OrchestrationConfig, application.yml 키)은 수정하지 않고 통합 요청에 적는다.
- pipeline.dto(PlanInputDto, TimelineDto, TimelineSlotDto)와 pipeline.port 는 변경 금지다. TimelineSlotDto 는 placeType·placeRefId 가 필수라 "휴식" 전용 슬롯을 만들 수 없다. 휴식(restMin)은 슬롯을 추가하지 않고 슬롯 사이의 시간 간격(다음 장소 도착 = 이전 출발 + 이동 + 휴식)으로 표현하는 것을 기본안으로 하고, 이 결정과 orchestration 의 JourneyAssembler·segments 계산에 미치는 영향(휴식이 이동 구간 값에 섞이는지)을 Handoff 7번과 통합 요청에 적는다. DTO 변경 없이는 도저히 표현할 수 없다고 판단되면 정지하고 보고한다.
- 구현할 규칙(TODO-01 4.11):
  1. AT-13 체력 기본값: staminaLevel 이 null 일 때(게스트·프로필 없음)의 처리를 한 곳(예: StaminaPolicy.effectiveLevelOf)에 격리한다. 기본안은 '보통'. 동반자 추정안과 비교해 근거를 Handoff 7번에 적고, 결정권은 ② 팀(10/19)에 있으므로 "가정, 팀 확정 대기"로 표기한다. CSD 13장 갱신은 통합 요청으로만 남긴다.
  2. 체력 상한: staminaLevel 별 연속 이동 시간과 총 탐방 시간 상한. 초과하면 체류 축소(StayTimePolicy.minimumStayMinOf 가 하한) → 후보 교체 → 제외 순서. 상한 값은 코드 기본값이며 팀 확정 대기로 기록한다.
  3. 식사시간대: 점심(12시 전후)·저녁(18시 전후) 창에 FOOD 카테고리 방문이 걸리도록 한다. 창에 걸치는 FOOD 가 없으면 입력 후보 중 아직 쓰지 않은 FOOD 를 끼워 넣는다. engine-1 은 카테고리당 1곳이라 "같은 카테고리 2곳" 규칙이 이 슬라이스 몫이다(engine-1 7.3). 창 폭(예: 점심 11:30~13:30, 저녁 17:30~19:30)은 시작 가정이며 설정 record 로 분리하고 팀 확정 대기로 기록한다. 끼워 넣을 후보가 없으면 오류 없이 그대로 둔다. 가용 시간 안에 창이 없으면(예: 09:00~11:00) 규칙 적용 대상이 아니다.
  4. 휴식: input.restMin()(null 또는 0 이면 없음)을 위 표현 방식대로 반영한다. 귀가 마감(endTime) 검증에 포함되어야 한다.
  5. RatingWeightProvider 훅은 engine-1 에서 이미 후보당 1회 호출로 구현되어 있다. 새로 만들지 않고, 새 규칙(교체·끼워 넣기)이 weightOf 를 후보당 1회 이상 호출하지 않는지 회귀 테스트만 둔다.
- 규칙 간 우선순위와 상호작용(마감 초과 교체·제거 루프, 체력 상한, 식사 끼워 넣기, 휴식)을 하나의 순서로 정해 Handoff 에 표로 적는다. 결정론(같은 입력 → equals 출력, AT-02)과 시간대(입력 OffsetDateTime 오프셋 유지)는 유지한다.
- 계속 다루지 않는 것: lockedItems(6주차), returnPoint ≠ origin(replan, ports 7.4 #1), AT-12 낮은 평점 제외 기준(③ 협의, 엔진은 0.0 도 최하위로 유지).
- 기존 테스트 호환: engine-1 의 테스트(pipeline/engine)는 restMin·staminaLevel 이 null 이고 식사 창이 걸리지 않는 입력에서 결과가 달라지면 안 된다. 달라지는 기대는 "의도된 규칙 변경"인지 "회귀"인지 RED 단계에서 분류해 Conflicts 에 적는다. pipeline/orchestration·journey 의 통합 테스트는 이 슬라이스 소유가 아니다. 베이스라인 대비 실패가 생기면 수정하지 말고 어떤 규칙 때문인지와 필요한 기대값 변경을 통합 요청에 적고 정지 보고한다.
- 필수 테스트(Spring 없는 순수 JUnit): 규칙마다 케이스(체력별 상한 초과 시 체류 축소 → 교체 → 제외 순서, 점심·저녁 창 포함과 끼워 넣기, 끼울 후보 없음, 창 밖 일정, restMin 반영과 마감 초과 시 제거, 게스트 기본값), 규칙 간 상호작용, 결정론, estimated 전달 유지, 오프셋 유지, weightOf 후보당 1회, 기존 2인자 생성자 호환(OrchestrationConfig 와 같은 호출).
- 문서: docs/architecture/JourneyEngine규칙.md 를 오케스트레이터가 작성한다. 규칙마다 ID, 설명, 근거(TODO-01 4.11), 대응 테스트 클래스·메서드 링크를 표로 적고 "팀 확정 대기" 값은 따로 모은다.
- 커버리지: jacocoTestCoverageVerification 은 전체 합계라서 QA 는 jacocoTestReport.xml 에서 com/npjourney/pipeline/engine 패키지의 LINE·BRANCH 를 따로 뽑아 보고한다. 패키지 기준 80% 미만이면 FAIL. 변이 점검 1건 이상(체력 상한 비교 연산자, 식사 창 경계, 휴식 합산 등)을 기록한다.
- Flyway 없음. ADR 은 0041~0049(예: 규칙 우선순위·휴식 표현 방식). README 색인은 고치지 않는다.
```

### 이후 작업 (8주차~)

- 코드 슬라이스(TODO-01 4.x~7주차)는 모두 통합됐다. 8주차(11/16~20)는 배포·백업·부하·버그 수정 중심이라 새 기능 슬라이스가 아니다. 착수 전에 범위를 사용자와 정한 뒤 블록을 작성한다.
- 인계 목록(8주차 이후에 다룰 후보):
  - 실제 ③④ 구현체 연결 후 응답시간 실측(재계획의 귀가지·마지막 동결 항목 보조 지점 호출 형태 포함, replan.handoff 7.5 #3).
  - 재계획 시각 영속화(앵커 보정 완전 해결, manage ADR-0084: Flyway 컬럼 필요), 진행중 1개 제한의 DB 제약화, 운영 중 PENDING 정리(기동 시 1회뿐).
  - 인메모리 "최신 편집 우선" 레지스트리(다중 인스턴스에서 무효).
  - 생성자 2개 구조 정리(`JourneyEditOrchestrator`, `JourneyCreatedEventListener`: 기존 단위 테스트 호환용 보조 생성자)와 `EditPlanner` 복제 상수(18:00·15·30) 정리(`EditDependencyRulesTest` AC-ED-D4 허용 목록 변경 필요).
  - AT-12 낮은 평점 제외 기준·`RatingWeightProvider` 연결(③·팀 확정 대기), WEATHER 실내 판정 기준(④ 합의), THM·PLC·PHO·STY·EVT·ADM 컨트롤러 추가 시 권한 표(`EndpointPermissionTable`) 행 추가 필수.
