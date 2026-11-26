# TODO-01 ② 백엔드 코어(김채현) 상세 체크리스트·계획

- **작성일:** 2026-10-05 (2주차 월)
- **기준 문서:** `docs/progress/개발계획정리.md`, `docs/progress/weekly-plan.md`, `docs/architecture/CSD_클래스설계서v3.md`, `docs/api/api설계문서.md`(API v1.2), `docs/database/db_schema_v5.sql`, `docs/architecture/RAG구현방안.md`, `docs/design/기능정의서.md`(IA v1.4), `docs/requirements/요구사항충족도.md`
- **표기:** 각 항목 끝에 `[API-ID / F-ID]`를 달고, 완료 기준은 `→ 검증:`으로 적었다. 체크는 PR이 develop에 머지된 시점에 한다.

---

## 1. ② 담당 범위

**한 줄 정의:** 계정과 Journey의 뼈대, 그리고 일정을 실제로 계산하는 엔진을 맡는다.

| 구분 | 내용 |
| --- | --- |
| 서버 기반 | `server/` 프로젝트, DB 스키마(v6), 공통 계층(응답 래퍼·예외·enum·설정), 인증 |
| 계정·프로필 | 게스트·회원가입·로그인(JWT), 프로필 조회·수정, 재방문 프리필 |
| 조건 | 조건 폼 저장·조회, D-4 보완 입력 병합(ConditionMergePolicy), 칩→코드 매핑 |
| Journey | 생성(오케스트레이션)·조회·목록·상태 전이·진행 화면 |
| Journey Engine | 카테고리 순서, 최근접 정렬, 타임슬롯, 귀가 마감·체력·식사시간 검증, 체류시간 정책 |
| 관리 | M-2·B-3 편집 미리보기/적용, 대체 후보 연결, 완료 처리, 여행 중 재계획 |
| 개인화 | 평점 가중치 반영(③ 집계값 사용), 프로필 갱신 규칙 |
| 운영 | 응답시간 측정, 파일럿 배포·백업·모니터링, 보고서 |
| 시나리오 | **계획형 E2E 책임자**(조건 입력 → Journey 생성) |

**소유 패키지(`com.npjourney`):** `common/`, `auth/`, `user/`, `session/`, `journey/`, `pipeline/engine/`, `pipeline/orchestration/`(Orchestrator·Assembler·ReplanIntentResolver)
**남의 영역(리뷰 받기):** ③ `pipeline/llm`·`search`·`record/`, ④ `place/`·`theme/`·`pipeline/client`(external)

**② 소유 API (24개 + 신규 3개)**

| 도메인 | API-ID |
| --- | --- |
| Auth (신규) | AUTH-01 회원가입·게스트 승격, AUTH-02 로그인, AUTH-03 내 정보 |
| User | USR-01 게스트 발급, USR-02 프로필 조회, USR-03 프로필 수정, USR-04 프리필 |
| Session | SES-01 폼 저장, SES-02 보완 입력(③ Step A 연결), SES-03 조회 |
| Journey | JRN-01 생성, JRN-02 상세, JRN-03 목록, JRN-04 상태, JRN-05 메모, JRN-06 진행 화면 |
| JourneyEdit | EDT-01 미리보기, EDT-02 적용, EDT-03 대체 후보, EDT-04 완료, EDT-05 재계획 제안, EDT-06 재계획 확정, EDT-07 완료 해제 |

---

## 2. 확정 결정 (2026-10-05)

| # | 결정 | 근거 | 후속 조치 |
| --- | --- | --- | --- |
| D1 | **Journey Engine은 ②가 구현하고 ③은 후보 점수화만 맡는다** | README 패키지 담당표, weekly-plan 1주차 "점수화 분담·인터페이스(카테고리별 순위 후보 목록)" | 개발계획정리.md 3.3(엔진 본체 ③ 안)을 정정하고 팀에 공지 |
| D2 | **스키마 v6: 예산·숙박 입력·단체 기능을 DDL에서 삭제한 뒤 구현** | 10/3 팀 결정(예산 제거, 단체 제거, 숙박은 조회·링크까지) | DB설계문서·CSD·API 설계서 갱신, ③(Step A 스키마)·④(시드 CSV)·①(D-3a·D-3b·D-3c 화면)에 공지 |
| D3 | **아이디/비밀번호 + JWT. 게스트에게도 토큰을 발급한다** | 기업 자문(9/30) "로그인 추가, 사용자 key", AT-14·AT-16 | `app_user`에 로그인 컬럼 추가, Spring Security 적용, 401·403 확정 |

### D2 스키마 v6 변경 목록 (v5 대비)

| 대상 | 변경 |
| --- | --- |
| `app_user` | `login_id TEXT UNIQUE`(NULL 허용, 게스트는 NULL), `password_hash TEXT` 추가 |
| `session_condition` | `budget`, `accommodation_needed`, `accommodation_type` 삭제. `transport` CHECK에서 `'단체버스'` 제거 |
| `user_profile` | `mobility_pref` CHECK에서 `'단체버스'` 제거 |
| `journey` | `transport` CHECK에서 `'단체버스'` 제거 |
| `group_meta` | 테이블 삭제 |
| 코드 | `TransportType.GROUP_BUS`, `ReplanReason.KEEP_GROUP_BUS`·`SWITCH_INDIVIDUAL`, `GroupMeta` 엔티티, `GroupMeta*Dto`, `PlanInputDto.groupMeta`, `ExtractedConditionDto.budget`(9→8필드) 삭제 |
| 유지 | 숙박은 `local_poi.category='숙박'` 조회로만 다룬다. 예약 링크 필드는 ④가 설계한다(②는 관여하지 않음) |

---

## 3. 협업 인터페이스 계약

②가 포트(인터페이스)를 먼저 정의하고 Fake 구현으로 개발한다. 실제 구현체가 들어오면 같은 계약 테스트로 확인한다. **합의 기한: 10/7(수)**

| 포트 | 실제 구현 | 입력 → 출력 | ②의 Fake |
| --- | --- | --- | --- |
| `CandidateSearch` (Step B + 점수화) | ③ | `SessionCondition` → `CandidateSetDto`(카테고리별로 score 순 정렬된 후보, `stage`) | 시드 데이터에서 권역 필터만 적용한 고정 점수 |
| `RatingWeightProvider` | ③ | `(placeType, placeRefId)` → `double`(기본 1.0) | 항상 1.0 |
| `ConditionExtraction` (Step A / A′) | ③ | `userText`+기입력 필드 → `ExtractedConditionDto`(8필드) / `List<ReplanReason>` | 빈 DTO 반환 |
| `ReasonGeneration` (Step E) | ③ | `TimelineDto`+후보 → `List<ReasonResultDto>` | 템플릿 문장 반환 |
| `TravelTimeService` (Step C) | ④ | origin+후보+transport → `TravelTimeMatrix`(구간마다 `estimated`) | Haversine 거리 ÷ 수단별 평균속도, `estimated=true` |
| `PlaceResolver` | ④ | `PlaceRef` → `PlaceCandidateDto`(스냅샷 값) | Repository 직접 조회 |
| `WeatherClient` | ④ | `(lat, lng)` → `WeatherForecastDto` | null(날씨 없음) |
| `GeocodeClient` | ④ | 주소 → 좌표 | null(좌표 없이 진행) |
| 계약 JSON 샘플 | ①과 합의 | AUTH·SES-01·JRN-01/02 요청·응답 | `docs/contracts/*.json`에 저장 |

> MSW 목업(`web/src/mocks/handlers.js`)은 `journeyId:101`, `itemOrder`, `startTime`을 쓰고 응답 래퍼가 없다. API v1.2는 UUID, `seqNo`, `arrivalTime`, `ApiResultDto`를 쓴다. 계약 회의에서 v1.2 기준으로 맞춘다.

---

## 4. 주차별 체크리스트

### 2주차 · 10/5(월) ~ 10/8(목) — 기반과 계약 (10/9 한글날)

**목표:** 목요일에 화면에서 "로그인 → 조건 입력 → 스텁 일정 표시"가 한 번 연결된다.

#### 4.1 결정 공지와 문서 정리
- [ ] D1~D3 결정을 단톡·보드에 공지(③ Step A 8필드, ④ 시드 CSV 컬럼, ① D-3a/b/c 제외) → 검증: ①③④ 확인 회신
- [ ] `개발계획정리.md` 3.3 엔진 분담 정정, README에 JDK·Spring Boot 버전 기입
- [ ] `docs/database/db_schema_v6.sql`과 v5→v6 변경표 작성(2장 표 기준)
- [ ] DB설계문서·CSD·API 설계서의 예산·단체·숙박 입력·로그인 관련 부분 갱신 PR(문서 PR은 서버 PR과 분리)

#### 4.2 프로젝트 셋업 `feature/server-init`
- [ ] 버전 확정: JDK 21, Spring Boot는 Spring AI 호환 버전을 ③과 확인해 결정 → 검증: README 기입
- [ ] `server/` Gradle 프로젝트(Web, Validation, Data JPA, Security, PostgreSQL, Flyway, Lombok, Testcontainers, jjwt 등)
- [ ] 패키지 뼈대: `common/ auth/ user/ session/ journey/ pipeline/{engine,orchestration,llm,search,client}/ place/ theme/ record/`
- [ ] `application.yml`(공통), `application-local.example.yml`(DB·JWT secret 자리), `application-local.yml`은 gitignore
- [ ] 저장소 루트 `docker-compose.yml` + `.env.example`: PostgreSQL 16(포트·볼륨·초기 DB `npjourney`), 비밀번호 기본값 없음
- [ ] Flyway `V1__init_schema_v6.sql`, `spring.jpa.hibernate.ddl-auto=validate` → 검증: 빈 DB에 마이그레이션 성공, 앱 기동
- [ ] 첫 PR(`server-init`) 머지

#### 4.3 공통 계층 `common/`
- [ ] `DbValueEnum` 인터페이스 + `AbstractDbValueConverter<E>` + enum별 Converter(v6 기준: ParkName, RegionName, StaminaLevel, TransportType, DurationType, WalkLevel, Difficulty, SlopeType, PoiCategory, PlaceCategory, PlaceType, JourneyStatus, DataSource, AddedVia, EditType, MatchStatus, RestLevel, ReasonStatus) → 검증: enum↔DB 값 왕복 단위 테스트
- [ ] 비저장 enum: `RelaxationStage`, `ReplanReason`(v6: REDUCE_WALK, ADD_REST, PREFER_TRANSIT, DELAY, WEATHER, UNAVAILABLE), `EditOperationType`
- [ ] 임베더블: `GeoPoint`, `SourceInfo`, `ExternalRef`, `PlaceRef`, `ThemeCardCourseId`
- [ ] `BaseCreatedEntity`, `BaseTimeEntity`, `JpaAuditingConfig`
- [ ] `ApiResultDto<T>`, `ErrorResponseDto`, `GeoPointDto`
- [ ] `ErrorCode`: 설계서 11.2 목록 + `UNAUTHORIZED`(401), `FORBIDDEN`(403), `THEME_NOT_FOUND`, `PHOTO_NOT_FOUND`, `TRAVEL_STORY_NOT_FOUND`, `DUPLICATE_LOGIN_ID`(409), `INVALID_CREDENTIALS`(401)
- [ ] `BusinessException`, `GlobalExceptionHandler`(검증 실패 400, 미처리 500 로그) → 검증: 에러 응답이 `{success:false, error:{code,message}}` 형식
- [ ] `JacksonConfig`: OffsetDateTime ISO-8601, 타임존 `Asia/Seoul`, null 필드 유지

#### 4.4 엔티티와 Repository
- [ ] ② 소유 엔티티: `AppUser`(+loginId, passwordHash), `UserProfile`, `SessionCondition`, `Journey`, `JourneyItem`, `JourneyEditLog`
- [ ] ③④ 소유 엔티티 뼈대(필드 매핑까지만): `NationalParkCourse`, `LocalPoi`, `ThemeCard`, `ThemeCardCourse`, `Photo`, `TravelStory`, `EventLog` → 소유자에게 리뷰 요청
- [ ] Repository: `AppUserRepository`(+`findByLoginId`), `UserProfileRepository`, `SessionConditionRepository`(`findByUser_UserIdOrderByCreatedAtDesc`), `JourneyRepository`(`findWithItemsByJourneyId` @EntityGraph, `findByUser_UserIdAndStatusOrderByUpdatedAtDesc`), `JourneyItemRepository`, `JourneyEditLogRepository`
- [ ] Testcontainers 매핑 테스트 → 검증: CHECK 위반 시 예외, `(journey_id, seq_no)` 순서 교환이 한 트랜잭션에서 성공(DEFERRABLE), `search_vector` 미매핑 상태에서 insert 성공

#### 4.5 인증 `auth/` (D3)
- [ ] `JwtTokenProvider`(HS256, 만료시간 설정값, `sub=userId`, `guest` 클레임)
- [ ] `JwtAuthenticationFilter`, `SecurityConfig`(공개: USR-01, AUTH-01/02, THM-*, PLC-02 / 나머지 인증 필요), 401·403 응답을 `ApiResultDto` 형식으로
- [ ] USR-01 게스트 발급: `AppUser.createGuest(uuid)` 저장 후 `{userId, guest:true, accessToken}` `[USR-01 / F12]`
- [ ] AUTH-01 회원가입: 토큰이 게스트이면 같은 user_id에 loginId·BCrypt 해시를 넣고 `guest=false`로 승격, 토큰이 없으면 새 회원 생성 `[F12]` → 검증: 승격 후에도 기존 Journey가 조회됨
- [ ] AUTH-02 로그인, AUTH-03 내 정보 → 검증: 잘못된 비밀번호 401, 중복 loginId 409
- [ ] `CurrentUser` 리졸버와 소유권 검사 유틸(`assertOwner(resourceUserId)`) → 검증: 남의 Journey 조회 시 403
- [ ] 인증 규약을 API 설계서 01 공통규약에 반영(AT-16 해소): path·query의 `userId`는 토큰과 같아야 하며, 신규 API는 `/me` 형태로 둔다

#### 4.6 조건 저장과 스텁
- [ ] `SessionConditionRequestDto`(v6 필드), `SessionConditionResponseDto`
- [ ] SES-01: 서버가 sessionId(UUID)를 발급하고 토큰 사용자와 연결, `themeId` 존재 확인 `[SES-01 / F01]` → 검증: enum 허용값 밖이면 400
- [ ] SES-03 조회(본인 세션만) `[SES-03 / F01]`
- [ ] JRN-01 스텁: 계약 JSON과 같은 모양의 고정 `JourneyResponseDto`(reasonStatus=DONE) `[JRN-01]` → 검증: ①의 화면에서 표시
- [ ] 계약 JSON 샘플을 `docs/contracts/`에 저장(AUTH, SES-01, JRN-01/02)

#### 4.7 포트와 Fake
- [ ] 3장의 포트 8개 인터페이스와 DTO(`CandidateSetDto`, `PlaceCandidateDto`, `TravelTimeMatrix`, `RouteResultDto`, `PlanInputDto`, `TimelineDto`, `TimelineSlotDto`, `ReasonResultDto`, `ExtractedConditionDto`) 정의
- [ ] Fake 구현(`@Profile("fake")` 또는 `@ConditionalOnMissingBean`) → 검증: 실제 구현체가 없어도 앱 기동
- [ ] 10/7까지 ③④와 시그니처 합의

**2주차 확인 사항**
- [ ] 스텁 응답이 계약 JSON과 같은지
- [ ] ④의 시드 데이터(20~30곳)가 v6 테이블에 문제없이 들어가는지

---

### 3주차 · 10/12 ~ 10/16 — 조건 병합과 엔진 1차

**목표:** 조건을 입력하면 실제 DB 장소로 만든 일정이 나온다(스텁 제거).

#### 4.8 조건·프로필
- [x] `ConditionMergePolicy.merge(session, extracted)`: 비어 있는 필드만 채우고 `(applied, conflicts)` 반환 → 검증: 폼 값이 있는 필드는 절대 덮어쓰지 않는 단위 테스트
- [x] `SessionCondition.applyQuickAnswers`: 칩 코드 → travelStyle·restLevel·foodPref 매핑표(①과 칩 코드 합의) — 구현 완료, **칩 코드는 가정이며 ① 합의 대기**(`session/policy/QuickAnswer` 한 곳)
- [x] SES-02: 칩 매핑 → `userText`가 있을 때만 `ConditionExtraction` 호출 → 병합 → 충돌은 `event_log(condition_conflict)` `[SES-02 / F01·F02]` → 검증: 텍스트 없으면 LLM 호출 0회
- [x] USR-02 프로필 조회(없으면 null 필드 응답), USR-03 upsert `[USR-02·03 / F02]`
- [x] USR-04 프리필: profile + 최근 세션(참고용) `[USR-04 / F02]`

#### 4.9 Journey Engine 1차 `pipeline/engine/` (TDD)
- [x] `StayTimeProperties`·`StayTimePolicy`: 카테고리별 기본·최소 체류시간, 코스는 `durationMin` → 값은 코드 기본값으로 두고 팀 확정 대기(docs/architecture/JourneyEngine규칙.md 3장)
- [x] `JourneySequencer`: 카테고리 순서(탐방→식음→관광→체험→숙박) 큰 틀 + 같은 카테고리 안에서 그리디 최근접. 같은 카테고리에서는 ③ 점수 상위 후보를 먼저 고려 → 검증: 고정 후보·매트릭스로 기대 순서 테스트
- [x] `TimeslotAssigner`: 출발 시각 + 이동시간 + 체류시간으로 도착·출발 배정, 출발지→첫 장소·마지막 장소→귀가 구간 포함
- [x] `ConstraintValidator` 1차: 귀가 도착 마감(`endTime`) 검증. 실패하면 다음 순위 후보로 교체하고, 그래도 넘으면 마지막 장소를 뺀다
- [x] `JourneyEngine.plan(PlanInputDto) → TimelineDto` 조합, `lockedItems`는 입력만 받아 두고 6주차에 사용
- [x] 결정론 테스트: 같은 입력이면 같은 출력(미리보기=적용 전제, AT-02)

#### 4.10 생성 흐름 `pipeline/orchestration/`, `journey/`
- [x] `PlanInputDto` 조립: 세션 → origin(출발지 좌표, 없으면 Geocode → 실패 시 권역 대표 좌표), start/endTime(날짜+가용시간, Asia/Seoul), walkLevel, staminaLevel(프로필), companion, restMin(rest_level 매핑)
- [x] `JourneyOrchestrator.create(sessionId)`: 트랜잭션 없이 B → C → D → 조립 → `JourneyService.save` `[JRN-01 / F04·F05·F07·F08]` — PlanInputDto가 candidates를 포함하므로 실제 순서는 B → 조립 → C → D
- [x] `JourneyAssembler`: Timeline → `Journey`·`JourneyItem`(장소명·좌표·출처 스냅샷, 출발·귀가 헤더 값), 제목 생성 규칙
- [x] `JourneyService.save`(짧은 트랜잭션)
- [x] JRN-01을 스텁에서 실제 흐름으로 교체(Fake 포트 + 시드 데이터)

**3주차 확인 사항**
- [ ] 금요일: 계획형 시나리오를 가짜 데이터 없이 1회 통과
- [ ] 보행량·동반자를 바꾸면 결과 Journey가 실제로 달라지는지 — **Fake 한계로 부분 확인**(transport 변경에 따른 변화만 확인. Fake `CandidateSearch`와 engine-1이 `walkLevel`·`companion`을 무시하므로 AC-B4 회귀 테스트로 고정. 실제 ③ 구현 합류 후 재확인)
- [ ] ③ 후보 목록과 ④ 이동시간 연결 지점이 계약대로인지(계약 테스트)
- [ ] Journey 생성 전체 응답시간 첫 측정

---

### 4주차 · 10/19 ~ 10/23 — 엔진 완성과 v0.1

**목표:** 목적지 없이 시작해 일정표와 추천 이유까지 보는 흐름 완성, `v0.1` 태그.

#### 4.11 엔진 검증 규칙 추가
- [x] AT-13 결정: 체력 없는 게스트 기본값(동반자 추정 vs '보통') → CSD 13장에 기록 — 임시 결정 NORMAL(ADR-0043), 팀 확정 10/19, CSD 반영은 문서 PR
- [x] 체력 상한: staminaLevel별 연속 이동·총 탐방 시간 상한, 초과 시 체류 축소 → 교체 → 제외 순서
- [x] 식사시간대 규칙: 12시·18시 전후 창에 식음 카테고리 1곳 포함, 없으면 후보에서 끼워 넣음
- [x] 휴식(restMin): 슬롯 대신 방문 사이 간격으로 반영(ADR-0041)
- [x] `RatingWeightProvider` 훅: 후보 선택 점수에 가중치 곱(처음엔 Fake 1.0)
- [x] 엔진 검증 규칙 문서 `docs/architecture/JourneyEngine규칙.md` 작성(자문: 규칙 기반 검증) → 검증: 규칙마다 테스트 케이스 링크

#### 4.12 Step E 비동기와 조회 API
- [x] `AsyncConfig`(스레드풀 크기는 로컬 LLM 동시 처리 한도)
- [x] 저장 직후 `reasonStatus=PENDING`, 트랜잭션 커밋 후 Step E 실행(`@TransactionalEventListener(AFTER_COMMIT)` + `@Async`)
- [x] `JourneyService.updateReasons`(짧은 트랜잭션) → DONE, 실패·타임아웃 시 FAILED + event_log → 검증: Step E 실패해도 JRN-01은 201
- [x] JRN-02 상세: origin, timing(`returnArrivalTime` 계산), segments(estimated), mapRoute(origin + items 좌표) `[JRN-02 / F04·F08·F11]`
- [x] JRN-03 목록: 토큰 사용자 + status 필터, itemCount, N+1 없음 `[JRN-03 / F12]` → 검증: 쿼리 수 확인 테스트
- [x] JRN-04 상태 전이: 계획중→진행중→종료만 허용, 위반 시 409 `[JRN-04 / F12]`
- [x] JRN-05 메모 저장 `[JRN-05 / F13·F14]`

#### 4.13 측정
- [ ] 응답시간 로그 2종: `journey.create.display_ms`(일정 표시까지), `journey.create.reason_ms`(추천이유 완료까지), MDC에 journeyId
- [ ] Journey 1회당 외부 API 호출 수 집계(로그 또는 event_log)

**4주차 확인 사항 (v0.1, 목요일 기능 동결)**
- [ ] 계획형 E2E를 내장산·덕유산 두 권역 모두 통과
- [ ] Journey 생성 응답시간 10초 이내(일정 표시 기준)
- [ ] 10/23 develop → main PR, `v0.1` 태그

---

### 5주차 · 10/26 ~ 10/30 — 수정과 진행

**목표:** 만든 일정을 여행 전에 고치고 여행 중 진행 상황을 볼 수 있다.

- [x] `JourneyEditRequestDto`·`JourneyEditOperationDto`(REMOVE/REPLACE/REORDER/ADD) 검증(type별 필수 필드)
- [x] 연산 적용기: 기존 items에 operations를 순서대로 적용한 가상 목록을 만들고 순서 보존 시각 배정(`FixedOrderScheduler`, ADR-0060)으로 영향 구간을 재계산(완료 항목은 고정, ADR-0063)
- [x] EDT-01 미리보기: readOnly, LLM 미호출, `deltaReturnMin`, `overAvailableTime`, 초과 시 `alternatives` `[EDT-01 / F09·F06]` → 검증: 몇 번 호출해도 DB 변화 없음
- [x] EDT-02 적용: 변경 + `journey_edit_log`(manual_edit / local_add, before/after 스냅샷) 한 트랜잭션, 변경 항목만 Step E 후속, REMOVE는 `journey_item_removed` 이벤트 `[EDT-02 / F09·F06]`
- [x] EDT-03 대체 후보: 같은 카테고리 최대 4곳(`CandidateSearch` 포트 사용. 시간대 조건은 `PlaceCandidateDto`에 영업시간이 없어 미적용 — edit.handoff 7.3 A3) `[EDT-03 / F09]`
- [x] EDT-04 완료 / EDT-07 해제 `[EDT-04·07 / F10]`
- [x] JRN-06 진행 화면: 서버 시각 기준 현재·다음 항목, 날씨(④ WeatherClient, 없으면 null) `[JRN-06 / F10]`

**5주차 확인 사항**
- [x] 미리보기 결과와 적용 결과가 같은지(같은 입력 → 같은 출력 테스트)
- [x] B-3 지역 콘텐츠 추가(ADD)도 같은 부분 재계산 로직을 쓰는지

---

### 6주차 · 11/2 ~ 11/6 — 재계획과 평점 가중치

**목표:** 여행 중 상황이 바뀌면 남은 일정을 다시 짠다.

- [x] `ReplanIntentResolver`: REDUCE_WALK(walkLevel 한 단계 하향 + 후보 난이도 필터 — 엔진이 walkLevel을 읽지 않아 필터로 효과를 냄, ADR-0071), ADD_REST(restMin), PREFER_TRANSIT(transport 변경), DELAY(현재 시각 반영), WEATHER(실내 우선 — 기준은 ④와 합의 전이라 임시: TRAIL·SIGHTSEEING 제외, 0건이면 미적용)
- [x] 엔진 `lockedItems` 처리: 완료 구간 고정, 현재 위치·시각에서 재시작 (ENG-LK-01~08, ADR-0070)
- [x] EDT-05 제안: 자유 텍스트는 Step A′(③) 호출, 저장 없음, 변경 이유는 코드값 템플릿 `[EDT-05 / F10]` (해석된 reasonCodes를 응답에 포함, ADR-0072)
- [x] EDT-06 확정: 같은 입력으로 재계산(AT-02), 남은 구간 교체(`JourneyEditService.commit` 재사용, ADR-0073), `journey_edit_log(replan, reason_codes)`, 변경 항목 Step E 후속 `[EDT-06 / F10]`
- [ ] AT-12 기준 확정(제외 vs 하향, 기준 점수)과 ③ 집계값으로 `RatingWeightProvider` 실제 연결 `[F15→F02]`
- [ ] 관리형 시나리오(①책임) 서버 측 지원

**6주차 확인 사항**
- [x] 재계획 상황(지연·피로·날씨·휴식 추가) 모두 테스트 통과
- [x] 이미 완료한 장소가 재계획 결과에 다시 나오지 않는지
- [x] 재계획 응답시간 10초 이내 (Fake 포트 기준. 실제 포트 실측은 9주차)

---

### 7주차 · 11/9 ~ 11/13 — 상태·프로필과 v0.2

- [x] 여행 상태 관리 마무리(종료 시 `journey_completed` 이벤트, 진행중 Journey 1개 제한 — 제한함, 409 `INVALID_STATUS_TRANSITION`, ADR-0080·0081)
- [x] 프로필 갱신 규칙: 반복 선택된 travelStyle·이동수단을 user_profile로 승격하는 규칙(기준 3회, 종료 커밋 이후, 기존 값 덮어쓰지 않음, ADR-0082) `[F02]`
- [x] 전 API 권한 테스트: 남의 여행·세션 접근 시 403 (엔드포인트 열거 가드 + 표 주도 테스트, ADR-0085)
- [ ] 쌓인 버그 처리
- [x] F01~F15 체크표 중 ② 담당 API 행 작성 (manage.handoff 부록)
- [ ] 낮은 평점 장소가 다음 추천에서 실제로 뒤로 밀리는지 확인(③과 함께)
- [ ] 11/13 `v0.2` 태그

---

### 8주차 · 11/16 ~ 11/20 — 통합과 Alpha

- [ ] 전체 흐름 응답시간 점검과 느린 구간 개선(쿼리 계획, 외부 호출 캐시)
- [ ] 파일럿 서버 배포: Dockerfile, docker-compose(서버+DB), 프로필별 설정, 비밀값 환경변수
- [ ] DB 백업: `pg_dump` 일 1회 스크립트와 복구 리허설
- [ ] 파일럿 인원 기준 동시 사용 점검(간단 부하 테스트)
- [ ] 다른 사람의 시나리오를 돌려 버그 찾기(월~수), 목요일 버그 수정 마감
- [ ] 11/20 `alpha` 태그

### 9주차 · 11/23 ~ 11/27 — 파일럿

- [ ] 서버 상태 모니터링(로그·오류 알림), 긴급 수정은 `fix/` → main → develop
- [ ] Journey 생성·재계획 응답시간 실측 정리, 10초 초과 사례와 원인 기록

### 10주차 · 11/30 ~ 12/4 — 최종 결과

- [ ] 보고서: 시스템 구조, Journey Engine 규칙, 응답시간 결과
- [ ] 실행 방법 문서(README) 최종 점검

---

## 5. 리스크와 미결정

| 항목 | 영향 | 대응 | 담당·기한 |
| --- | --- | --- | --- |
| 엔진 입력 품질(③ 점수화, ④ 이동시간) | 일정 품질 | Fake로 먼저 개발하고 계약 테스트로 고정 | ②③④ · 10/7 합의 |
| 지도 API 미확정 | 이동시간 정확도 | Haversine 근사(`estimated=true`)로 진행 | ④ · 10/9 |
| v6 변경 파급 | ③ Step A, ④ 시드, ① 화면 | 10/6까지 공지, 문서 PR | ② · 10/6 |
| AT-13 게스트 체력 기본값 | 체력 검증 | 동반자 추정 vs '보통' 결정 | ② · 10/19 |
| AT-12 평점 반영 기준 | 재사용형 시나리오 | 가중치 방식, 기준 점수 결정 | ②③ · 11/2 |
| AT-02 재계획 제안 보관 | 제안·확정 결과 불일치 | 같은 입력 재계산 가정, 엔진 결정론 테스트 | ② · 10/26 |
| 체류시간·칩 코드·식사시간 창 값 | 엔진 결과 | 설정값으로 분리, 팀 합의 | ②① · 10/12 |
| 로컬 LLM 지연 | Journey 10초 | Step E 비동기, 일정 표시 시간만 10초 기준 | ②③ · 10/23 |

---

## 6. 완료 정의 (DoD)

- [ ] 단위 테스트(엔진·병합 정책·상태 전이)와 Testcontainers 통합 테스트(API)가 통과한다
- [ ] 응답이 계약 JSON(`docs/contracts/`)과 일치한다
- [ ] 입력 검증(400), 대상 없음(404), 권한(401·403), 상태 충돌(409)을 처리한다
- [ ] 외부 호출(LLM·지도)은 트랜잭션 밖에서 한다
- [ ] PR 리뷰 1명 승인, 남의 폴더를 건드렸다면 그 담당자가 리뷰한다
