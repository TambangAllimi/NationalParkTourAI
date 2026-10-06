# 슬라이스 목록 (② 백엔드 코어, TODO-01 기준)

다음 슬라이스는 **"의존" 열의 슬라이스가 모두 통합된 것** 중에서 고른다. 일정(주차)이 같으면 의존이 적은 것부터. 상태는 통합할 때마다 갱신한다.

## 1. 목록

| 슬라이스 | TODO-01 | 주차 | 의존 | 상태 | 수정 경로 (server/src/main/java/com/npjourney/…) | Flyway | ADR |
|---|---|---|---|---|---|---|---|
| ports | 4.7 | 2 | — | 완료(5ed6a5c) | `pipeline/{port,dto,fake}` | 없음 | 0020~0029 |
| auth | 4.5 | 2 | — | 완료(c059477) | `auth/**`, `user/{controller,service,dto}`, `common/config/SecurityConfig`(예외) | V10~V19 | 0001~0009 |
| session | 4.6 | 2 | auth | 진행 | `session/**`, `journey/{controller,dto}`(JRN-01 스텁) | V20~V29 | 0010~0019 |
| engine-1 | 4.9 | 3 | ports | 대기 | `pipeline/engine/**` | 없음 | 0040~0049 |
| condition | 4.8 | 3 | session, ports | 대기 | `session/**`(병합 정책·SES-02), `user/**`(USR-02~04) | V20~V29 | 0010~0019 |
| orchestration | 4.10 | 3 | session, engine-1 | 대기 | `pipeline/orchestration/**`, `journey/**` | V30~V39 | 0050~0059 |
| engine-2 | 4.11 | 4 | engine-1 | 대기 | `pipeline/engine/**` | 없음 | 0040~0049 |
| journey-read | 4.12 | 4 | orchestration | 대기 | `journey/**`, `common/config/AsyncConfig`(통합 요청) | V30~V39 | 0050~0059 |
| edit | 5주차 | 5 | journey-read | 대기 | `journey/**`(편집), `pipeline/orchestration/**` | V30~V39 | 0060~0069 |
| replan | 6주차 | 6 | edit | 대기 | `pipeline/engine/**`(lockedItems), `journey/**` | V30~V39 | 0060~0069 |

번호대: 통합 담당 ADR `0030~0039`, engine Flyway `V40~`. 새 슬라이스가 생기면 비어 있는 10단위 번호대를 배정하고 이 표에 적는다.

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
[슬라이스: engine-1 — TODO-01 4.9절 + docs/design/handoff/ports.handoff.md 2.3~2.4]
- 패키지 com.npjourney.pipeline.engine. 순수 Java·불변 record, jakarta.persistence/org.springframework.data import 금지. Spring 의존은 StayTimeProperties 바인딩(@ConfigurationProperties)과 빈 등록에 한정한다. DB·Flyway·컨트롤러 없음.
- 입력·출력은 pipeline.dto 의 PlanInputDto → TimelineDto 를 그대로 쓴다. ports 계약(pipeline.port, pipeline.dto)은 수정 금지 — 바꿔야 하면 정지하고 보고한다.
- 클래스: StayTimeProperties·StayTimePolicy(카테고리별 기본·최소 체류. 후보 stayMin 이 있으면 우선, 코스는 durationMin), JourneySequencer, TimeslotAssigner, ConstraintValidator(1차: 귀가 도착 마감만), JourneyEngine.plan(PlanInputDto) → TimelineDto. 이동시간이 필요하므로 plan 은 TravelTimeMatrix 를 인자로 받거나(권장: plan(PlanInputDto, TravelTimeMatrix)) 생성 시 주입받는다 — 어느 쪽인지 Handoff 2번에서 확정한다. 엔진은 포트를 직접 호출하지 않되 RatingWeightProvider 만은 주입받아 쓴다.
- 순서 규칙: 카테고리 큰 틀 TRAIL→FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING(COMMERCIAL 위치는 가정, Handoff 7번). 같은 카테고리 안에서는 (score × RatingWeightProvider.weightOf) 상위 후보를 먼저 고려하고, 직전 위치에서 그리디 최근접으로 고른다. 가중치는 엔진에서 한 번만 곱한다(ports 2.4 #2). 동점은 입력 순서 유지.
- 시간: startTime 출발 → origin→첫 장소 → 체류 → … → 마지막 장소→returnPoint. 이동시간은 TravelTimeMatrix 에서만 가져오고, 구간 누락은 계약 위반(IllegalStateException, 호출자 버그)으로 본다. estimated 플래그를 슬롯·출발·귀가 구간에 그대로 전달한다. 시간대는 입력 OffsetDateTime 의 오프셋을 유지한다.
- 마감 초과(returnArrival > endTime): 다음 순위 후보로 교체 → 그래도 넘으면 마지막 장소 제거 → 반복. 빈 후보면 빈 slots + returnArrival=startTime.
- lockedItems 는 입력으로만 받고 사용하지 않는다(6주차). staminaLevel·식사시간·restMin 규칙은 engine-2(4.11) 범위라 넣지 않는다.
- StayTimeProperties 기본값은 코드 기본값으로 둔다(예시: FOOD 60, SIGHTSEEING 60, EXPERIENCE 90, COMMERCIAL 40, LODGING 0, TRAIL 은 durationMin). 값 확정은 팀 결정 대기로 Handoff 7번에 기록하고, application.yml 키 추가는 통합 요청으로 적는다.
- 필수 테스트(Spring 없는 순수 JUnit): 고정 후보·행렬로 기대 순서, 시각 배정(출발·귀가 구간 포함), 마감 초과 시 교체·제거, 가중치에 따른 순서 변화, 빈 후보, 결정론(같은 입력 → equals 출력, AT-02), estimated 전달, 구간 누락 시 예외. ports 의 FakeTravelTimeService·FakeCandidateSearch 를 테스트 픽스처로 써도 된다.
- 커버리지: engine 패키지는 jacoco 제외 대상이 아니므로 이 슬라이스가 실제로 측정된다. 패키지 기준 라인·분기 80% 미만이면 FAIL.
- ADR: 순서 알고리즘(그리디 최근접 vs 전역 최적화)을 기록할 가치가 있으면 0040~0049 번호대로 오케스트레이터가 작성한다. 계약 JSON 은 필요 없다.
```

### 이후 슬라이스 — 블록 작성 시 반드시 넣을 것

- **condition (4.8):** ConditionMergePolicy 는 순수 계산(빈 필드만 채움, 폼 값 불변 테스트), `userText`가 없으면 ConditionExtraction 호출 0회, LLM 실패(LLM_CALL_FAILED)여도 세션 저장은 성공, 칩 코드 매핑은 ①과 합의된 값만.
- **orchestration (4.10):** PlanInputDto 필수 필드(transport·walkLevel) 기본값 정책(ports Handoff 7.4 #3), Geocode empty 시 권역 대표 좌표, 외부 호출은 트랜잭션 밖, THEME_FALLBACK 응답 형태(7.4 #11) 결정, JRN-01 스텁 교체 시 계약 JSON 유지, `@ActiveProfiles("fake")`.
- **journey-read (4.12):** AFTER_COMMIT + @Async, Step E 실패해도 201, N+1 쿼리 수 테스트, 상태 전이 409.
