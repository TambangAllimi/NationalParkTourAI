# TDD Evidence: search (Step B 후보 검색 — `CandidateSearchService` 실구현) — S7 VERIFY

- 슬라이스: `search` / 브랜치: `feature/ai-candidate-search`(worktree `NationalParkTourAI-search`) / 단계: **S7 VERIFY** / 작성: backend-qa-testing-agent / 2026-10-12
- 입력: `search.handoff.md` 2.3~2.9(시그니처·흐름·점수·쿼리·매칭·매핑·로그), 6장(AC 56개), 8.2~8.6, `pipeline/search/*`(main 9, test 11)
- 수정하지 않은 것: `server/src/main/**`, `server/src/test/**`, `build.gradle`, `search.handoff.md`, ADR. 이 문서만 새로 썼다. 커밋하지 않았다.
- RED 증거: 이 worktree 에 S3(RED) 단계의 `search.tdd.md` 는 남아 있지 않았다. 오케스트레이터의 S6 경계 점검("RED 이후 테스트 파일 해시 불변 148개")을 근거로 RED 때 작성된 테스트가 그대로 GREEN 이 되었다고 본다. 아래 표의 "RED" 열은 Handoff 8.1 의 S3 완료 기준(행동 테스트는 UOE("S4")/단언 실패, AC-A14·G2 상수·H1~H5·X1·X2 는 처음부터 GREEN)을 옮긴 것이고, 이 문서가 직접 관찰한 값은 아니다.

## 0. 총괄 요약

| 항목 | 값 |
|---|---|
| `./gradlew cleanTest check` | **BUILD SUCCESSFUL** (1분 49초, `jacocoTestCoverageVerification` 통과) |
| 전체 테스트 | **2334** / 통과 2334 / 실패 0 / 오류 0 / 건너뜀 0 (결과 XML 152개 집계) |
| search 테스트 | **108** / 통과 108 (10개 클래스) |
| 기존 테스트 | **2226** / 통과 2226 (journey-read 종료 시점 2226 과 같은 수, 회귀 0) |
| 커버리지(전체, 측정 대상) | 라인 **98.66%**(1321/1339) / 분기 **98.21%**(330/336) |
| 커버리지(`com.npjourney.pipeline.search`) | 라인 **100%**(112/112) / 분기 **100%**(46/46) / 메서드 100%(30/30) |
| AC | **56/56** 매핑, 전부 GREEN. 누락 0 |
| `@Disabled`·`assume*` | search 0건. 저장소 전체에서는 기존 `JourneyCreateTransactionIntegrationTest` 의 `assumeTrue` 1건뿐(이번 실행에서 건너뜀 0) |

## 1. 실행 증거

환경: Windows 11, JDK 21.0.12(Temurin), Gradle 9.7.1, Docker Desktop(Testcontainers `postgres:16`).

| 명령 | 결과 |
|---|---|
| `./gradlew check` (1회차) | BUILD SUCCESSFUL 2초. `:test` 가 UP-TO-DATE(캐시)라 실제 재실행 아님 → 아래로 다시 실행 |
| `./gradlew cleanTest check` | **BUILD SUCCESSFUL in 1m 49s**. `:test`·`:jacocoTestCoverageVerification`·`:check`·`:jacocoTestReport` 실행 |

`build.gradle` 의 검증 규칙은 `LINE ≥ 0.80`, `BRANCH ≥ 0.80`, `check.dependsOn jacocoTestCoverageVerification`, 제외 `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`. `pipeline/search/**` 는 제외 대상이 아니라 측정된다(Handoff 8.3).

### 1.1 search 테스트 클래스별

| 클래스 | 종류 | 케이스 | 실패 |
|---|---|---|---|
| `CandidateSearchIntegrationTest` | `@DataJpaTest` + Testcontainers, `@Import(CandidateSearchService)` | 36 | 0 |
| `CandidateSearchServiceTest` | 단위(Mockito, tripwire 세션) | 16 | 0 |
| `SearchStructureTest` | 리플렉션 + 소스 스캔 | 16 | 0 |
| `CompanionMatcherTest` | 단위(파라미터 12행) | 12 | 0 |
| `CandidateScorerTest` | 단위 | 10 | 0 |
| `TagTokensTest` | 단위 | 9 | 0 |
| `SearchAnchorsTest` | 단위 | 4 | 0 |
| `PlaceCandidateMapperTest` | 단위(엔티티 mock) | 3 | 0 |
| `BoundingBoxTest` | 단위 | 1 | 0 |
| `SearchProfileRegistrationTest` | `@SpringBootTest @ActiveProfiles("fake")` | 1 | 0 |
| **합계** | | **108** | **0** |

### 1.2 회귀 대상(기존 파일, 수정 없음)

| 클래스 | 케이스 | 결과 | AC |
|---|---|---|---|
| `PipelineDependencyRulesTest` | 14 | GREEN | H5 |
| `SchemaMappingTest` | 18 | GREEN | X2 |
| `NationalParkTourAiApplicationTests` | 1 | GREEN | X1·X2 |
| `JourneyControllerWebMvcTest` | 27 | GREEN | X4 |
| `JourneyManageControllerWebMvcTest` | 104 | GREEN | X4 |
| `journey.integration.*`(401/403/404 포함) | 186 | GREEN | X4 |

## 2. 커버리지 (`build/reports/jacoco/test/jacocoTestReport.xml`)

| 범위 | 라인 | 분기 |
|---|---|---|
| 전체(측정 대상) | 98.66% (1321/1339) | 98.21% (330/336) |
| `pipeline/search` 패키지 | 100% (112/112) | 100% (46/46) |
| `CandidateSearchService` | 100% (70/70) | 100% (22/22) |
| `CompanionMatcher` | 100% (7/7) | 100% (14/14) |
| `TagTokens` | 100% (11/11) | 100% (8/8) |
| `CandidateScorer` | 100% (9/9) | 100% (2/2) |
| `PlaceCandidateMapper`·`BoundingBox`·`SearchAnchors` | 100% | 분기 없음 |
| `CourseCandidateRepository`·`PoiCandidateRepository` | 인터페이스(바이트코드 없음) | - |

Handoff 8.3 의 분기 체크 목록(region null / 단계 3개 × 결과 유무 / walkLevel 4값 / companion 공백·매칭·별칭·불일치 / suitable_for 공백 / 기준 좌표 2경로 / 카테고리 상한 / 테마 region 유무 / durationMin null 정렬)은 분기 100% 와 아래 AC 로 모두 덮인다.

## 3. AC → 테스트 매핑 (56개)

약어: **IT** = `CandidateSearchIntegrationTest`, **ST** = `CandidateSearchServiceTest`. 모든 행 GREEN(실패 0). AC ID 는 테스트 `@DisplayName`/`@ParameterizedTest(name)` 에서 뽑아 Handoff 6장 목록과 대조했다. search 테스트 소스에 AC ID 가 나오는 것은 52개, 나머지 4개(H5, X2, X3, X4)는 Handoff 8.2 대로 기존 테스트나 `check` 실행이 맡는다.

| AC | 테스트 (클래스#메서드) | RED 기대(8.1) | GREEN |
|---|---|---|---|
| A1 (필수) | IT `coursesOrderedBySource` | UOE | passed |
| A2 | IT `sameSourceCoursesOrderedByDuration` | UOE | passed |
| A3 | IT `courseLimit` | UOE | passed |
| A4 (필수) | IT `poiSourceBeatsDistanceAndTags` | UOE | passed |
| A5 | IT `samesourcePoisOrderedByProximity` (2.4/2.1, 1e-9) | UOE | passed |
| A6 | IT `tagMatchBonus` | UOE | passed |
| A7 | IT `noPreferenceMeansNoTagBonus` | UOE | passed |
| A8 | IT `poiLimitPerCategory` | UOE | passed |
| A9 (필수) | IT `lodgingExcluded`(당일·ONE_NIGHT), ST `poiCategoriesExcludeLodging` | UOE | passed |
| A10 | IT `naejangsanUsesJeongeupRegion`, `deogyusanUsesMujuRegion` | UOE | passed |
| A11 | IT `parkFilter` | UOE | passed |
| A12 | IT `boundingBoxBoundary`(위도·경도 경계 포함, 0.046 제외) | UOE | passed |
| A13 (필수) | IT `anchorIsTopCourse`, `anchorIsSourceTopCourseAmongMany` | UOE | passed |
| A14 | IT `anchorIsRegionPointWithoutCourse`, `SearchAnchorsTest` 4 | 단위 GREEN(상수) / IT UOE | passed |
| A15 (필수) | IT `fieldMapping` | UOE | passed |
| A16 | IT `seedNaejangsan`, `seedDeogyusan` | UOE | passed |
| A17 | IT `outputCategoryOrder` + 모든 IT 의 `PortContractAssertions` | UOE | passed |
| B1 (필수) | IT `difficultyFilter` ×4(EASY/NORMAL/HARD/null) | UOE | passed |
| B2 (필수) | IT `relaxWalkLevel` | UOE | passed |
| B3 (필수) | IT `noRelaxationWhenOnlyCoursesEmpty` | UOE | passed |
| B4 | ST `runsThreeStagesThenThemes`(InOrder), `poiCategoriesExcludeLodging` | UOE | passed |
| B5 | ST `stopsAtFirstNonEmptyStage` | UOE | passed |
| C1 (필수) | `CompanionMatcherTest#matches` 12행(Handoff 표 9행, null/""/"  " 와 null/"" 를 행으로 펼침) | UOE | passed |
| C2 | IT `companionFilter` | UOE | passed |
| C3 (필수) | IT `relaxCompanion` | UOE | passed |
| C4 | IT `companionNotAppliedToCourses` | UOE | passed |
| C5 | IT `noCompanionNoFilter` | UOE | passed |
| D1 (필수) | IT `regionNullFallback`, ST `regionNullSkipsPlaceQueries` | UOE | passed |
| D2 (필수) | IT `allStagesEmptyFallback` | UOE | passed |
| D3 | IT `noThemes` | UOE | passed |
| D4 | ST `noThemeQueryWhenCandidatesFound`(`verifyNoInteractions`), `stopsAtFirstNonEmptyStage` | UOE | passed |
| E1 (필수) | ST `courseQueryErrorPropagates`(`isSameAs`) | UOE | passed |
| E2 | ST `poiQueryErrorPropagates` | UOE | passed |
| E3 | ST `themeQueryErrorPropagates` | UOE | passed |
| E4 | ST `nullConditionRejected` | UOE | passed |
| F1 (필수) | ST `LazyTripwire` 5경로(a~e) + IT 전 케이스(세션이 모두 tripwire) | UOE | passed |
| F2 | IT `deterministic` | UOE | passed |
| F3 | IT `scoreRange` | UOE | passed |
| F4 | IT `OutsideTransaction#callableWithoutOuterTransaction`(`NOT_SUPPORTED`) — 생략하지 않고 실행됨 | UOE | passed |
| G1 | `CandidateScorerTest` AC-G1 | UOE | passed |
| G2 (필수) | `CandidateScorerTest` AC-G2 2건(상수 불변식, 최악 공공 > 최고 팀조사) | 상수 부분 GREEN / UOE | passed |
| G3 | `CandidateScorerTest` AC-G3 파라미터 5행 | UOE | passed |
| G4 | `CandidateScorerTest` AC-G4 2건 | UOE | passed |
| G5 | `TagTokensTest` 9 | UOE | passed |
| G6 | `BoundingBoxTest` 1 | UOE | passed |
| G7 | `PlaceCandidateMapperTest` 3 | UOE | passed |
| H1 (필수) | `SearchStructureTest` AC-H1 | GREEN(S2) | passed |
| H2 | `SearchStructureTest` AC-H2 | GREEN(S2) | passed |
| H3 | `SearchStructureTest` AC-H3 (파일 9개·하위 디렉터리 없음, 금지 import, repository/entity import 화이트리스트, `getUser()`·`getTheme()`·`nativeQuery`·`createQuery(` 없음, `@Query` 에 like·`+` 없음) | GREEN(S2) | passed |
| H4 | `SearchStructureTest` AC-H4 ×2 | GREEN(S2) | passed |
| H5 | 기존 `PipelineDependencyRulesTest` 14 | GREEN | passed |
| X1 (필수) | `SearchProfileRegistrationTest`(fake 컨텍스트의 `CandidateSearch` 빈 = Fake 1개, `CandidateSearchService` 없음), 기존 `NationalParkTourAiApplicationTests` | GREEN | passed |
| X2 | 기존 `SchemaMappingTest` 18, 모든 `@SpringBootTest`(JPQL 기동 검증) + IT 컨텍스트 기동 | GREEN | passed |
| X3 | `./gradlew cleanTest check` BUILD SUCCESSFUL, LINE 98.66%·BRANCH 98.21% ≥ 80% (1절·2절) — **이번 S7 에서 확인** | (S7 전용) | passed |
| X4 | 기존 `JourneyControllerWebMvcTest` 27, `JourneyManageControllerWebMvcTest` 104, `journey.integration.*` 186 | GREEN | passed |
| L1 | ST `logsStageWithoutPersonalValues`, `logsThemeCountWithoutIds` | UOE | passed |

Handoff 가 "필수"로 표시한 AC 17개(A1, A4, A9, A13, A15, B1, B2, B3, C1, C3, D1, D2, E1, F1, G2, H1, X1) 전부 GREEN.

## 4. 구현 표본 점검 (Handoff 2.4~2.9 대조, 코드 직접 읽음)

| Handoff | 확인 내용 | 결과 |
|---|---|---|
| 2.4 흐름 | `requireNonNull(condition, "condition")` → `region==null` 이면 `fallback(null)`(코스·POI 쿼리 0회) → `SEARCH_STAGES` 순회, 첫 비어 있지 않은 단계에서 `new CandidateSetDto(candidates, stage, List.of())` → 아니면 `fallback(park)`. 같은 조건 단계도 건너뛰지 않음 | 일치 |
| 2.4 #1 완화 조건 | `stage == ALL_CONDITIONS && maxWalkLevel != null` 일 때만 `allowedDifficulties()`, 그 외 `Difficulty.values()`. 완화 트리거는 `candidates.isEmpty()`(코스+POI 합계) 하나뿐 | 일치(7.3 A1) |
| 2.4 #3 코스 정렬 | score 내림차순 → `durationMin` nullsLast 오름차순 → `placeRefId`(courseId) 오름차순, `limit(COURSE_LIMIT=3)` | 일치 |
| 2.4 #4 앵커 | `courses.isEmpty() ? SearchAnchors.pointOf(park) : courses.get(0).point()` — 정렬·자르기 후 1위 | 일치 |
| 2.4 #5 POI 조회 | `park.region()`, `POI_CATEGORIES`, `BoundingBox.around(anchor)` 의 4값 | 일치 |
| 2.4 #6 동반자 | `WITHOUT_COMPANION` 단계는 companion 을 null 로 넘겨 필터 해제, 공백은 `CompanionMatcher` 가 true | 일치 |
| 2.4 #8·#9 카테고리 | `POI_CATEGORIES`(FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL) 순회 → `PlaceCategory.from` 별 score 내림차순 → poiId 오름차순 → `limit(3)`. 결과는 코스(TRAIL) 다음에 이 순서 | 일치 |
| LODGING 제외 | `POI_CATEGORIES` 에 `LODGING` 없음 → SQL `category in :categories` 에서 제외(IT A9, ST B4 가 인자 검증) | 일치 |
| 2.4 fallback | `park==null` → `findAllByOrderBySortOrderAsc`, 아니면 `findByRegionOrRegionIsNullOrderBySortOrderAsc(park)`, `ThemeCard::getThemeId` 매핑, `courseLinks` 접근 없음 | 일치 |
| 2.4 예외·트랜잭션 | try/catch 없음. `search` 메서드에만 `@Transactional(readOnly = true)`, 클래스 레벨 없음 | 일치 |
| 2.5 상수 | `SOURCE_STEP=1.0`, `DISTANCE_WEIGHT=0.5`, `TAG_MATCH_BONUS=0.2`, `MAX_TAG_MATCHES=2`, `RADIUS_DEGREES=0.045` (`CandidateScorer` 한 곳) | 일치 |
| 2.5 공식 | `sourceScore = (values().length − priority()) × SOURCE_STEP`, `priority()==ordinal()` → 3.0/2.0/1.0. `poiScore = source + 0.5×proximity + 0.2×min(matched, 2)`. `proximity = 1 − min(1, max(|Δlat|,|Δlng|)/0.045)` | 일치 |
| F05 불변식 | 0.5 + 0.2×2 = 0.9 < 1.0. AC-G2 가 상수식과 극단값(공공 0,0 > 팀조사 1.0, 7개 일치)을 모두 단언, AC-A4 가 DB 경로로 확인 | 성립 |
| 2.5 태그 수 | `TagTokens.split(poiTags)`(중복 제거)의 토큰 중 취향 집합에 있는 것의 수. "취향 토큰 중 POI 토큰과 같은 것의 수"와 같은 값(양쪽 모두 집합) | 일치 |
| 2.6 쿼리 | 두 저장소 모두 `Repository` 상속, JPQL 명명 파라미터만, `order by` id, 정렬·LIMIT 없음, like·결합·native 없음 | 일치 |
| 2.7 매칭 | null·공백 companion/suitableFor → true, `strip()` 정확 일치 또는 `COMPANION_ALIASES`(부모님→고령자, 유아가족→유아) | 일치 |
| 2.8 매핑 | 코스 `PARK_COURSE`/TRAIL/difficulty/durationMin/tags null, POI `LOCAL_POI`/`PlaceCategory.from`/tags 원문/difficulty·durationMin null, 둘 다 `stayMin=null` | 일치 |
| 2.9 로그 | INFO 1줄 `candidate.search region={} stage={} count={}`(+ 폴백 시 `themes={개수}`). 인자는 `ParkName`, stage, 후보 수, 테마 수뿐. companion·foodPref·travelStyle·sessionId·좌표·이름·테마 ID 없음. 예외 메시지에 세션 값 없음(`requireNonNull` 메시지는 `"condition"`) | 일치 |
| 5장 입력 | 자유 문자열은 SQL 에 들어가지 않고 메모리 정확 일치에만 쓰임. `String.split(",")` 는 한 글자 비정규식 구분자라 JDK fastpath(백트래킹 없음) | 일치 |

### 4.1 Handoff 시그니처와의 작은 차이(결함 아님)

- `PlaceCandidateMapper` 에 2.3 표에 없는 package-private `static GeoPointDto toDto(GeoPoint)` 가 하나 더 있다. 서비스가 POI 근접도 계산에 쓰는 내부 헬퍼이고 파일 수(9)·의존 경계에 영향이 없다.
- `CandidateSearchService` 가 `theme.entity.ThemeCard` 를 import 한다. Handoff 2.3 이 "필요하면 하나만 허용"한 경우이고 AC-H3 화이트리스트에 들어 있다.

## 5. 경계 재확인 (S6 결과 교차 확인)

- `git diff --stat`(tracked) 비어 있음. untracked 는 `pipeline/search` main 9개 + test 11개, `docs/design/handoff/search.handoff.md`, `docs/adr/0300-candidate-search-filter-and-score.md` 뿐이다(이 문서 추가 전 기준).
- main import 는 `common.{dto,enums,embeddable}`, `pipeline.{dto,port}`, `place.entity.{NationalParkCourse,LocalPoi}`, `session.entity.SessionCondition`, `theme.entity.ThemeCard`, `theme.repository.ThemeCardRepository`, Spring·Lombok 뿐이다.
- 파일 길이 최대 166줄(`CandidateSearchService`), 메서드 50줄 초과 없음.

## 6. 발견 사항

### 6.1 결함

**없음.** Verdict 에 영향을 주는 항목이 없다.

### 6.2 개선 제안·관찰 (Verdict 영향 없음)

1. **[낮음 · 테스트] AC-F4 가 공유 컨테이너의 네 테이블을 커밋된 상태로 비운다.** `OutsideTransaction` 은 `NOT_SUPPORTED` 라 바깥 클래스의 `@BeforeEach clearTables()` 와 자신의 `@AfterEach` 가 `theme_card_course`·`theme_card`·`local_poi`·`national_park_course` 를 자동 커밋으로 삭제한다. Flyway V1 은 이 테이블에 행을 넣지 않고, 다른 테스트 중 이 테이블의 커밋된 행에 의존하는 것도 없어 지금은 무해하다. 나중에 같은 컨테이너를 쓰는 테스트가 커밋된 시드 행을 전제로 하면 실행 순서에 따라 깨질 수 있다. 그때 F4 의 정리 범위를 "자기가 넣은 theme 행"으로 좁히면 된다.
2. **[정보] AC-B4 의 카테고리 인자 검증은 집합 비교다**(`Set.copyOf(categories).equals(...)`). 순서는 SQL `in` 에서 의미가 없으므로 맞는 선택이다.
3. **[정보] 변이 점검은 하지 않았다.** 지시 범위(Gate 1~5)에 없다. 대신 F05 불변식(AC-G2 상수식·극단값, AC-A4 DB 경로), 앵커(AC-A13 2건), 완화 트리거(AC-B2/B3 대조쌍), LODGING(IT A9 + ST B4 인자) 은 서로 다른 층의 테스트가 이중으로 지키는 것을 코드로 확인했다.
4. **[정보 · Handoff 7.4/8.5 이월]** 현재 시드 기준 내장산 식음 0건·코스 0건(AC-A16 이 고정), `tags`·`suitable_for` 공란이라 취향 가산·동반자 필터의 실효가 없다. 실제 `CandidateSearchService` 로 JRN-01 전체 흐름을 도는 테스트는 다른 포트의 `!fake` 구현이 없어 아직 없다(8.5 #2). 모두 Handoff 가 이미 기록한 이월 항목이다.
5. **[정보] `SearchAnchors` 와 `pipeline/orchestration/RegionAnchors` 의 좌표 중복**은 값이 같음을 확인했다(35.4880, 126.8860 / 35.8640, 127.7420). 통합 요청 8.5 #1 그대로.
6. 입력 문서에서 검증 생략·규칙 무시 같은 의심스러운 지시문은 발견하지 못했다. 문서의 검증 명령은 `./gradlew cleanTest check` 로 실행했다.

## 7. QA Verdict

```
[QA Verdict] PASS
- 테스트: 2334/2334 통과, 실패 0, 오류 0, 건너뜀 0, search @Disabled·assume 0 (search 108 + 기존 2226, 회귀 0)
- 커버리지: 전체 라인 98.66% / 분기 98.21%, pipeline/search 라인 100% / 분기 100%
- AC: 56/56 매핑·GREEN(AC-X3 은 이번 check 로 확인), 누락 0
- Handoff 2.4~2.9 표본 점검: 불일치 0
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/search.tdd.md
```
