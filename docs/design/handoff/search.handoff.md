# Handoff Spec: search (Step B 후보 검색 — `CandidateSearch` 실제 구현)

- **슬라이스:** `search` / **브랜치:** `feature/ai-candidate-search` / **작성일:** 2026-10-12 / **작성:** Architect (S1 DESIGN)
- **소유:** ③ AI·기록 백엔드. 프로덕션 수정 허용 `server/src/main/java/com/npjourney/pipeline/search/**`(신규), 테스트 `server/src/test/java/com/npjourney/pipeline/search/**`(신규).
- **근거 문서:** `pipeline/port/CandidateSearch.java` Javadoc(계약 원문), `pipeline/dto/{CandidateSetDto,PlaceCandidateDto}`, `common/enums/RelaxationStage`, `pipeline/fake/FakeCandidateSearch`, RAG구현방안 3.1·3.2·3.3·4.3(Step B/B-1/B-2)·11·12.2, CSD v3 5.1·7(Query 저장소 행)·8.5(`CandidateSearchCriteriaDto`·`BoundingBox`)·10.2(`CandidateSearchService`·`CompanionMatcher`·`PlaceCandidateMapper`), `db_schema_v6.sql` 4·5절, TODO-01 2장(D1·D2)·3장, weekly-plan 3주차 ③, `ports.handoff.md` 2.1·2.4 #1·7.1 #1, `engine-1.handoff.md` 2.5·7.2 #2·354행("일정에 넣지 않아야 하면 ③ 검색이 후보로 내지 않는다"), `orchestration.handoff.md` 2.3·2.5·6.2·7.3 A1·A6·7.4 #3, ADR-0051, 현재 코드(`place/**`, `theme/**`, `session/entity/SessionCondition`, `session/policy/QuickAnswer`, `pipeline/{engine,orchestration}`, `common/{enums,converter,embeddable}`), 시드 `feature/data-place-seed:data/seed/public`(local_poi 20행).
- **충돌 우선순위:** 포트 계약(`CandidateSearch` Javadoc, `pipeline/dto`) > 사용자 확정 결정(오케스트레이터 전달: 검색 쿼리는 `pipeline/search`, 단순 점수 규칙) > 머지된 Handoff(ports·engine-1·orchestration) > CSD v3 > RAG구현방안. 충돌 처리는 7.2.
- **범위:** `CandidateSearch` 실제 구현(`@Profile("!fake")`) — 코스 검색, 기준 좌표 반경 POI 검색(B-1), 단계 완화(B-2), 점수화·카테고리 내 정렬, 테마 폴백 ID 조회.
- **범위 밖:** 낮은 평점 제외·`RatingWeightProvider` 실구현(7주차), 시드 적재(④), 오케스트레이터·포트·DTO 수정(②), Step A/E, FTS(`search_vector`) 사용, 1박2일 숙박 일정.
- **금지(읽기 전용):** `place/**`, `theme/**`(엔티티는 JPQL 대상·getter 사용 가능, 기존 `ThemeCardRepository` 메서드 호출만 허용, 새 메서드 추가 금지), `pipeline/{port,dto,fake,orchestration,engine}/**`, `session/**`, `build.gradle`, `ErrorCode`, `SecurityConfig`, `application*.yml`, `db/migration/V1__*`. Flyway 마이그레이션 **불필요**(3장).

---

## 1. 도메인 용어집

- **CandidateSearchService:** `CandidateSearch` 의 실제 구현. `@Service @Profile("!fake")`. 세션 조건으로 코스·POI 후보를 찾아 점수를 매기고 완화 단계를 진행한다.
- **검색 단계(stage):** `RelaxationStage` 의 앞 3개(`ALL_CONDITIONS` → `WITHOUT_WALK_LEVEL` → `WITHOUT_COMPANION`)는 실제 DB 검색을 하는 단계, 4번째 `THEME_FALLBACK` 은 후보 없음 + 테마 카드 ID 를 돌려주는 단계다.
- **전체 0건:** 한 단계에서 코스와 POI 를 합친 후보가 0건인 것. **완화의 유일한 트리거**(2.4, 7.3 A1). 코스만 0건이거나 POI 만 0건이면 완화하지 않는다.
- **기준 좌표(anchor):** POI 반경 검색의 중심. 그 단계에서 점수 1위 코스의 좌표, 코스가 0건이면 권역 대표 좌표(`SearchAnchors`).
- **권역 대표 좌표(SearchAnchors):** 내장산 `(35.4880, 126.8860)`, 덕유산 `(35.8640, 127.7420)`. `pipeline/orchestration/RegionAnchors` 와 **같은 값**(그 클래스는 package-private 이라 import 불가 → 복제, 8.5 #1).
- **반경 상자(BoundingBox):** 기준 좌표 ±`RADIUS_DEGREES`(0.045, 약 5km) 의 위경도 사각형. 경계 포함(JPQL `between`).
- **출처 점수(sourceScore):** `DataSource` 우선순위를 점수로 바꾼 값. `PLAN_A_공단` 3.0 > `PLAN_B_공공` 2.0 > `PLAN_B_팀조사` 1.0.
- **근접도(proximity):** 기준 좌표와 POI 사이 위경도 차의 최댓값을 `RADIUS_DEGREES` 로 나눠 0~1 로 만든 뒤 `1 - 비율`. 중심 1.0, 상자 가장자리 0.0.
- **취향 태그(preference tokens):** 세션 `foodPref`·`travelStyle` 을 콤마로 나눠 `strip()` 한 비어 있지 않은 토큰의 중복 없는 집합(입력 순서 유지).
- **태그 일치 수:** 취향 토큰 중 POI `tags` 토큰(콤마 분리·`strip()`)과 **정확히 같은** 것의 개수. 부분 문자열은 일치가 아니다.
- **동반자 적합(CompanionMatcher):** POI `suitable_for` 토큰이 세션 `companion`(또는 그 별칭)을 포함하는지. `suitable_for` 가 비어 있으면 "정보 없음"으로 보고 **통과**(7.3 A3).
- **검색 대상 POI 카테고리:** `FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL`. `LODGING` 은 후보로 내지 않는다(7.3 A2).

---

## 2. API · 클래스 시그니처

### 2.1 엔드포인트

**없음.** 이 슬라이스는 HTTP 엔드포인트·DTO·에러 코드를 추가하지 않는다. 호출자는 ② `JourneyOrchestrator.create`(JRN-01)와 이후 `JourneyEditService`(EDT-01/02)이며, 인증·인가·에러 응답(401·403·404·400 후보 없음)은 그쪽 Handoff(`orchestration.handoff.md` 2.1·2.2·2.9)가 이미 정했다. 후보 0건은 이 포트에서 **예외가 아니라** `THEME_FALLBACK` 결과이고, 400 변환은 오케스트레이터 몫이다(ADR-0051, 400 `INVALID_REQUEST` 유지 확정).

### 2.2 포트 계약 (원문 요약, 변경 없음)

| 항목 | 계약 |
|---|---|
| 시그니처 | `CandidateSetDto search(SessionCondition condition)` |
| 읽는 입력 | `region`, `maxWalkLevel`, `companion`, `foodPref`, `travelStyle` 만(이 슬라이스가 쓰는 전부). **`getUser()`·`getTheme()` 호출 금지**(LAZY, 트랜잭션 밖 호출) |
| 출력 | `candidates` 평탄 목록, 같은 `category` 안에서 `score` 내림차순 / `stage` = 후보가 나온 단계 / `fallbackThemeIds` 는 `THEME_FALLBACK` 일 때만 |
| 후보 0건 | 예외 아님. `candidates=[]`, `stage=THEME_FALLBACK`, `fallbackThemeIds`=테마 카드 ID |
| `region == null` | 처음부터 `THEME_FALLBACK`(코스·POI 쿼리 없음) |
| DB 오류 | 잡지 않고 그대로 전파 |
| 빈 등록 | 구현체 `@Profile("!fake")` |

### 2.3 클래스 · 시그니처 (`com.npjourney.pipeline.search`, 하위 패키지 없음)

| 클래스 | 종류 · 가시성 | 시그니처 · 책임 |
|---|---|---|
| `CandidateSearchService` | `public class`, `@Service @Profile("!fake")`, `implements CandidateSearch` | 생성자 주입(`@RequiredArgsConstructor` 허용): `CourseCandidateRepository`, `PoiCandidateRepository`, `ThemeCardRepository`. `@Override @Transactional(readOnly = true) public CandidateSetDto search(SessionCondition condition)`. 상수 `static final int COURSE_LIMIT = 3`, `static final int POI_LIMIT_PER_CATEGORY = 3`, `static final List<RelaxationStage> SEARCH_STAGES = List.of(ALL_CONDITIONS, WITHOUT_WALK_LEVEL, WITHOUT_COMPANION)`, `static final List<PoiCategory> POI_CATEGORIES = List.of(FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL)`(모두 package-private). 단계별 검색은 private 메서드(2.4) |
| `CourseCandidateRepository` | `public interface extends org.springframework.data.repository.Repository<NationalParkCourse, Long>` | 읽기 전용(쓰기 메서드 없음). 2.6 쿼리 1개 |
| `PoiCandidateRepository` | `public interface extends Repository<LocalPoi, Long>` | 읽기 전용. 2.6 쿼리 1개 |
| `CandidateScorer` | package-private `final class`(static 메서드만, 인스턴스화 금지) | `static double courseScore(DataSource source)` / `static double poiScore(DataSource source, double proximity, int matchedTags)` / `static double proximity(GeoPointDto anchor, GeoPointDto point)` / `static int matchedTagCount(Set<String> preferenceTokens, String poiTags)`. 상수는 2.5 |
| `CompanionMatcher` | package-private `final class`(static) | `static boolean matches(String companion, String suitableFor)`. 어휘 처리(별칭)를 이 클래스에만 둔다(CSD 10.2). 상수 `COMPANION_ALIASES`(2.7) |
| `TagTokens` | package-private `final class`(static) | `static List<String> split(String raw)`: `null`·공백이면 빈 목록, 아니면 `","` 로 나눠 `strip()` 후 빈 토큰 제거, 중복 제거(첫 등장 순서 유지). `static Set<String> preferenceTokens(String foodPref, String travelStyle)`: 두 값의 `split` 을 이어 붙인 `LinkedHashSet`(불변 사본 반환) |
| `PlaceCandidateMapper` | package-private `final class`(static) | `static PlaceCandidateDto fromCourse(NationalParkCourse course, double score)` / `static PlaceCandidateDto fromPoi(LocalPoi poi, double score)`. 필드 매핑은 2.8 |
| `BoundingBox` | package-private `record BoundingBox(double minLat, double maxLat, double minLng, double maxLng)` | `static BoundingBox around(GeoPointDto center)`: 중심 ±`CandidateScorer.RADIUS_DEGREES`(상수는 `CandidateScorer` 한 곳에만 정의). compact 생성자 검증 없음(내부 생성만) |
| `SearchAnchors` | package-private `final class`(static) | `static GeoPointDto pointOf(ParkName park)`. 값은 1장. `ParkName` 전체를 덮는다 |

- 파일은 **정확히 9개**다(AC-H3). 구현 중 파일이 늘면 AC-H3 의 수를 함께 갱신한다.
- `CandidateSearchCriteriaDto`(CSD 8.5)는 **만들지 않는다**(ports 7.1 #1 에서 포트 입력이 `SessionCondition` 으로 확정됨, `pipeline/dto` 는 11개 고정). 단계별 조건은 서비스 내부 지역 변수로 충분하다.
- `StayTimePolicy` 를 쓰지 않는다. `stayMin` 은 `null` 로 두고 엔진이 `stayMin → durationMin → 카테고리 기본값` 으로 채운다(`StayTimePolicy.stayMinOf`, engine-1 2.5). CSD 10.2 의 "PlaceCandidateMapper 가 StayTimePolicy 로 체류시간 채움"과의 차이는 7.2 #4.
- 의존 방향: `pipeline.search` → `pipeline.port.CandidateSearch`, `pipeline.dto.{CandidateSetDto,PlaceCandidateDto}`, `common.{enums,dto.GeoPointDto}`, `place.entity.{NationalParkCourse,LocalPoi}`, `theme.repository.ThemeCardRepository`, `session.entity.SessionCondition`. **금지:** `pipeline.fake`, `pipeline.orchestration`, `pipeline.engine`, `place.repository`, `theme.entity`(ID 는 `ThemeCard::getThemeId` 메서드 참조로 꺼내므로 import 불필요 — 필요하면 `theme.entity.ThemeCard` 하나만 허용), `journey.*`, `user.*`.

### 2.4 `search(condition)` 흐름

```
requireNonNull(condition)
park = condition.getRegion()
if park == null → return fallback(null)                       // 코스·POI 쿼리 0회
for stage in SEARCH_STAGES:                                   // ALL → WITHOUT_WALK_LEVEL → WITHOUT_COMPANION
    candidates = searchAt(condition, park, stage)
    if !candidates.isEmpty() → return new CandidateSetDto(candidates, stage, List.of())
return fallback(park)
```

**`searchAt(condition, park, stage)` — 한 단계의 검색**

| # | 처리 | 규칙 |
|---|---|---|
| 1 | 난이도 집합 | `stage == ALL_CONDITIONS && maxWalkLevel != null` → `maxWalkLevel.allowedDifficulties()`(EASY→[쉬움], NORMAL→[쉬움,보통], HARD→전체). 그 외 → `List.of(Difficulty.values())` |
| 2 | 코스 조회 | `courseRepository.findCandidates(park, difficulties)` |
| 3 | 코스 점수·정렬·자르기 | `score = CandidateScorer.courseScore(source)`. 정렬: score 내림차순 → `durationMin` 오름차순(`null` 은 마지막) → `courseId` 오름차순. 상위 `COURSE_LIMIT`(3) |
| 4 | 기준 좌표 | 코스가 있으면 정렬 1위 코스의 `(lat, lng)`, 없으면 `SearchAnchors.pointOf(park)` |
| 5 | POI 조회 | `poiRepository.findInBoundingBox(park.region(), POI_CATEGORIES, box.minLat(), box.maxLat(), box.minLng(), box.maxLng())`, `box = BoundingBox.around(anchor)`. `ParkName.region()`: 내장산→정읍, 덕유산→무주(기존 enum 메서드 재사용) |
| 6 | 동반자 필터 | `stage != WITHOUT_COMPANION` 이고 `companion` 이 null·공백이 아니면 `CompanionMatcher.matches(companion, poi.suitableFor)` 가 true 인 POI 만 남긴다. `companion` 이 비면 필터 없음 |
| 7 | POI 점수 | `CandidateScorer.poiScore(source, proximity(anchor, poiPoint), matchedTagCount(preferenceTokens, poi.tags))`. `preferenceTokens = TagTokens.preferenceTokens(foodPref, travelStyle)`(검색 시작 시 1회 계산) |
| 8 | 카테고리별 정렬·자르기 | `PlaceCategory.from(poi.category)` 로 묶고, 각 묶음을 score 내림차순 → `poiId` 오름차순으로 정렬, 상위 `POI_LIMIT_PER_CATEGORY`(3) |
| 9 | 결과 순서 | `TRAIL`(코스) → `FOOD` → `SIGHTSEEING` → `EXPERIENCE` → `COMMERCIAL`. 카테고리 간 순서는 계약이 아니지만 결정론을 위해 고정한다(엔진 `CATEGORY_ORDER` 와 같은 순서) |

- **walkLevel 은 코스에만, companion 은 POI 에만** 적용된다(코스 테이블에 `suitable_for` 가 없고 POI 에 난이도가 없음 — 스키마 v6).
- 조건이 같아 결과가 같은 단계(예: `maxWalkLevel == null` 또는 `HARD` 일 때 1·2단계)도 **건너뛰지 않고** 순서대로 실행한다(단순성, 쿼리 비용 무시 가능). 따라서 결과가 나온 첫 단계가 `stage` 다.
- `fallback(park)`: `park == null` → `themeCardRepository.findAllByOrderBySortOrderAsc()`, 아니면 `themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(park)`. 결과를 `ThemeCard::getThemeId` 로 매핑한 목록(정렬 순서 유지)을 `fallbackThemeIds` 로 하여 `new CandidateSetDto(List.of(), THEME_FALLBACK, ids)`. 테마가 0건이면 빈 목록(예외 아님). `ThemeCard.courseLinks`(LAZY)는 접근하지 않는다.
- **예외 처리:** `try/catch` 를 두지 않는다. `DataAccessException`, 컨버터의 `IllegalArgumentException`(DB 에 enum 밖 값) 등은 그대로 전파된다.
- **트랜잭션:** `search` 에 `@Transactional(readOnly = true)`(Spring). 단계 최대 3회 × 쿼리 2개 + 테마 1개를 하나의 읽기 트랜잭션·커넥션에서 처리하고 끝나면 반납한다. 외부 호출(지도·LLM)이 없으므로 오케스트레이터의 "외부 호출 중 커넥션 점유 금지"(orchestration AC-T1)와 충돌하지 않는다. 엔티티는 메서드 안에서 DTO 로 바꾸고 밖으로 내보내지 않는다.

### 2.5 점수 공식과 상수 (`CandidateScorer`)

```
courseScore = sourceScore(source)
poiScore    = sourceScore(source) + DISTANCE_WEIGHT × proximity + TAG_MATCH_BONUS × min(matchedTags, MAX_TAG_MATCHES)
sourceScore(source) = (DataSource.values().length − source.priority()) × SOURCE_STEP      // 3.0 / 2.0 / 1.0
proximity(anchor, p) = 1 − min(1, max(|p.lat − anchor.lat|, |p.lng − anchor.lng|) / RADIUS_DEGREES)
```

| 상수 | 값 | 의미 |
|---|---|---|
| `SOURCE_STEP` | `1.0` | 출처 한 단계 차이 |
| `DISTANCE_WEIGHT` | `0.5` | 근접도 최대 가산 |
| `TAG_MATCH_BONUS` | `0.2` | 취향 토큰 1개 일치 가산 |
| `MAX_TAG_MATCHES` | `2` | 가산 상한(일치 수) |
| `RADIUS_DEGREES` | `0.045` | 반경 상자 반폭(위경도, 약 5km, RAG Step B-1) |

- **불변식(F05 "공식 데이터 무조건 우선"):** `DISTANCE_WEIGHT + TAG_MATCH_BONUS × MAX_TAG_MATCHES < SOURCE_STEP`(0.9 < 1.0). 그래서 거리·태그가 아무리 좋아도 **출처 순위를 뒤집지 못한다.** 가중치를 조정할 때 이 불변식을 지키는 테스트(AC-G2)가 깨지면 F05 위반이다.
- 점수는 항상 `≥ 1.0` 인 유한한 양수다 → 엔진의 `sanitize`(≤0·NaN → 0)에 걸리지 않는다.
- 취향 토큰이 비면 `matchedTags = 0` → 출처·거리만으로 정렬된다(사용자 확정 결정).
- 근접도는 Haversine 이 아닌 **위경도 차 최댓값(체비셰프)** 근사다. 상자 필터와 같은 기준이고 삼각함수가 없어 테스트 값이 정확하다. 경도 0.045° 는 위도 35.5° 에서 약 4.1km 라 동서 방향이 약간 좁다(순위용이므로 허용, 7.3 A6).
- 코스에는 거리·태그 가산이 없다(코스 테이블에 `tags` 없음). 같은 출처 코스의 순서는 `durationMin` 오름차순(RAG Step B 의 `ORDER BY source, duration_min`)이고 점수가 같아 엔진도 입력 순서를 유지한다(안정 정렬, ports 2.4 #1).

### 2.6 쿼리 (JPQL, 파라미터 바인딩만 — 문자열 결합 금지)

```java
public interface CourseCandidateRepository extends Repository<NationalParkCourse, Long> {

    @Query("""
            select c from NationalParkCourse c
            where c.parkName = :parkName
              and c.difficulty in :difficulties
            order by c.courseId
            """)
    List<NationalParkCourse> findCandidates(@Param("parkName") ParkName parkName,
                                            @Param("difficulties") Collection<Difficulty> difficulties);
}

public interface PoiCandidateRepository extends Repository<LocalPoi, Long> {

    @Query("""
            select p from LocalPoi p
            where p.region = :region
              and p.category in :categories
              and p.point.lat between :minLat and :maxLat
              and p.point.lng between :minLng and :maxLng
            order by p.poiId
            """)
    List<LocalPoi> findInBoundingBox(@Param("region") RegionName region,
                                     @Param("categories") Collection<PoiCategory> categories,
                                     @Param("minLat") double minLat, @Param("maxLat") double maxLat,
                                     @Param("minLng") double minLng, @Param("maxLng") double maxLng);
}
```

- enum 파라미터는 `autoApply` 컨버터(`ParkNameConverter`, `DifficultyConverter`, `RegionNameConverter`, `PoiCategoryConverter`)가 DB 문자열(`'내장산'`, `'쉬움'`…)로 바꾼다. 7.0 가정 ②.
- **SQL 에서는 출처 정렬·LIMIT 을 하지 않는다.** 정렬·자르기는 2.4 #3·#8 에서 Java 로 한다. 이유: POI 순서는 거리·태그가 섞인 점수라 SQL `CASE` 로 표현할 수 없고, 코스와 POI 를 같은 규칙(점수)으로 다루는 편이 단순하다. 권역당 코스는 수십 건, 반경 상자 안 POI 는 수십~수백 건 수준이라 전부 읽어도 부담이 없다(7.2 #2, 7.3 A7).
- `order by id` 는 결정론(같은 입력 같은 결과, AT-02)을 위한 것이다.
- 이름을 CSD 의 `NationalParkCourseQueryRepository`/`LocalPoiQueryRepository` 로 하지 않는 이유: ④ 가 F06(`PlaceService`)용으로 `place.repository.LocalPoiQueryRepository` 를 만들면 Spring Data 빈 이름(`localPoiQueryRepository`)이 겹쳐 기동이 실패한다(7.2 #3).
- `search_vector`(FTS)는 쓰지 않는다(RAG 12.1, 5주차 전 결정 사항).

### 2.7 동반자 매칭 (`CompanionMatcher.matches(companion, suitableFor)`)

| 경우 | 결과 |
|---|---|
| `companion` 이 null·공백 | `true`(필터 없음 — 호출 전에 서비스가 걸러도 같은 결과) |
| `suitableFor` 가 null·공백 | `true`(정보 없음은 부적합이 아님, 7.3 A3) |
| `TagTokens.split(suitableFor)` 에 `companion.strip()` 이 있음 | `true` |
| 위 토큰에 `COMPANION_ALIASES.get(companion.strip())` 가 있음 | `true` |
| 그 밖 | `false` |

- `COMPANION_ALIASES = Map.of("부모님", "고령자", "유아가족", "유아")`. 근거: 세션 동반자 예시 `혼자/친구연인/부모님/단체/유아가족`(API 설계서 SES-01 행), `suitable_for` 예시 `'고령자, 유아, 단체'`(RAG 3.1, DB v6). 두 어휘가 다른 곳만 잇는다. 어휘는 AT-05 미결이므로 팀 확정 시 이 상수만 바꾼다(7.4 #1).
- 비교는 정확 일치(대소문자·부분 문자열 없음). `"유아"` 는 `"유아동반"` 과 일치하지 않는다.

### 2.8 `PlaceCandidateDto` 필드 매핑 (`PlaceCandidateMapper`)

| 필드 | 코스(`NationalParkCourse`) | POI(`LocalPoi`) |
|---|---|---|
| `placeType` | `PlaceType.PARK_COURSE` | `PlaceType.LOCAL_POI` |
| `placeRefId` | `courseId` | `poiId` |
| `name` | `courseName` | `name` |
| `category` | `PlaceCategory.TRAIL` | `PlaceCategory.from(category)` |
| `point` | `new GeoPointDto(point.lat, point.lng)` | 같음 |
| `source` | `sourceInfo.source` | 같음 |
| `sourceUrl` | `sourceInfo.sourceUrl`(null 가능) | 같음 |
| `stayMin` | `null` | `null` |
| `difficulty` | `difficulty` | `null` |
| `durationMin` | `durationMin`(null 가능) | `null` |
| `tags` | `null` | `tags` 원문 그대로(null 가능, 가공하지 않음) |
| `score` | 2.5 `courseScore` | 2.5 `poiScore` |

- `lat`·`lng`·`source` 는 DB `NOT NULL` 이라 null 이 될 수 없다. 방어 코드를 두지 않는다(불가능한 시나리오).
- `GeoPointDto` 변환 시 `Double` 언박싱이 일어난다.

### 2.9 로깅

- `search` 끝에서 INFO 1줄: `candidate.search region={} stage={} count={}`(`region` 은 `ParkName` 또는 `null`, `count` 는 후보 수, `THEME_FALLBACK` 이면 `fallbackThemeIds` **개수**를 `themes={}` 로 추가).
- `companion`, `foodPref`, `travelStyle`, `sessionId`, 좌표, 장소 이름은 로그·예외 메시지에 남기지 않는다(session.handoff 5장 — 개인 상황 정보).

---

## 3. ERD / 스키마

**변경 없음.** Flyway 마이그레이션을 추가하지 않는다(V50~ 미사용). 사용하는 테이블과 기존 인덱스:

| 테이블 | 사용 컬럼 | 쿼리 조건 | 기존 인덱스 |
|---|---|---|---|
| `national_park_course` | `course_id, park_name, course_name, difficulty, duration_min, lat, lng, source, source_url` | `park_name = ? and difficulty in (?)` | `idx_npc_filter(park_name, difficulty, slope_type)` — 앞 두 컬럼 사용 |
| `local_poi` | `poi_id, region, category, name, tags, lat, lng, suitable_for, source, source_url` | `region = ? and category in (?) and lat between and lng between` | `idx_local_poi_region_category(region, category)`, `idx_local_poi_coords(lat, lng)` |
| `theme_card` | `theme_id, region, sort_order` | `region = ? or region is null order by sort_order` / 전체 `order by sort_order` | 없음(행 수 소수) |

- CHECK 제약(`park_name ∈ {내장산,덕유산}`, `region ∈ {정읍,무주}`, `difficulty ∈ {쉬움,보통,어려움}`, `category ∈ {식음,관광,체험,숙박,상권}`, `source ∈ 3종`)이 enum 컨버터 값과 1:1 이다.
- `suitable_for`·`tags` 는 콤마 구분 자유 텍스트(허용 어휘 미정, RAG 12.2). 현재 시드 20행은 둘 다 **전부 공란**, `national_park_course` 시드는 **없음**(8.5 #3).
- 현재 시드로 계산한 결과(참고, AC-A16 이 고정): 내장산 대표 좌표 상자 안 → `내장사(정읍)`(관광), `내장산 케이블카`(체험), `내장산국민여가캠핑장`(숙박, 제외). **식음 0건**(국화회관·녹원전통찻집은 상자 밖). 덕유산 대표 좌표 상자 안 → `별미가든`(식음), `무주덕유산리조트 스키장`(체험), 숙박 2건(제외).

---

## 4. Repository 요구사항

| 시그니처 | 위치 | 용도 |
|---|---|---|
| `List<NationalParkCourse> findCandidates(ParkName parkName, Collection<Difficulty> difficulties)` | `pipeline/search/CourseCandidateRepository`(신규) | 단계별 코스 후보. `difficulties` 는 비어 있지 않다(항상 1개 이상) |
| `List<LocalPoi> findInBoundingBox(RegionName region, Collection<PoiCategory> categories, double minLat, double maxLat, double minLng, double maxLng)` | `pipeline/search/PoiCandidateRepository`(신규) | 기준 좌표 반경 POI(B-1) |
| `List<ThemeCard> findByRegionOrRegionIsNullOrderBySortOrderAsc(ParkName region)` | `theme/repository/ThemeCardRepository`(기존, 호출만) | 권역 있는 4차 폴백 |
| `List<ThemeCard> findAllByOrderBySortOrderAsc()` | 같음(기존, 호출만) | `region == null` 폴백 |

- 두 신규 저장소는 `Repository` 를 상속해 `save`/`delete` 가 **노출되지 않는다**(AC-H4).
- 성능: 한 번의 `search` 는 최대 쿼리 7개(3단계 × 2 + 테마 1). 캐시하지 않는다(데이터 적재가 진행 중이고 요구 없음 — YAGNI).
- JPQL 은 애플리케이션 기동 시 검증된다. 오타가 있으면 **모든 JPA 컨텍스트**(`SchemaMappingTest`, 모든 `@SpringBootTest`)가 기동에 실패한다 → AC-X2.

---

## 5. 보안 / 입력 검증

- **인증·인가:** 이 슬라이스는 엔드포인트가 없어 직접 다루지 않는다. 호출자(JRN-01)가 JWT 인증과 세션 소유권(404→403)을 확인한 **뒤에만** `search` 를 부른다(orchestration 2.2 ①~④). 따라서 401·403 인수 조건은 "기존 JRN-01 보안 테스트가 변경 없이 통과"하는 회귀(AC-X4)로 대신한다.
- **입력 경계:** 입력은 이미 DB 에 저장된 세션 값이다. enum 필드(`region`, `maxWalkLevel`)는 타입이 보장한다. 자유 문자열(`companion`, `foodPref`, `travelStyle`)은 LLM 이 채울 수 있어 신뢰하지 않는다(condition.handoff 리스크 #4) → **SQL 에 넣지 않고** 메모리에서 토큰 정확 일치에만 쓴다. 길이 제한이 없으므로 토큰화는 선형 시간 `split` 만 사용(정규식 백트래킹 없음).
- **SQL 주입:** JPQL 명명 파라미터만 사용. 문자열 결합·`LIKE`·네이티브 쿼리 없음(AC-H3 소스 스캔).
- **민감 정보:** 결과는 공개 장소 데이터뿐이다. 로그 규칙은 2.9. 예외 메시지에 세션 값을 넣지 않는다.
- **null 입력:** `condition == null` → `NullPointerException`(`Objects.requireNonNull(condition, "condition")`, Fake 와 같음). 호출자 버그이므로 500.
- **LAZY:** `getUser()`·`getTheme()` 호출 금지. tripwire 세션 테스트(AC-F1)와 소스 스캔(AC-H3)으로 이중 확인.

---

## 6. 인수 조건 (사용자 여정)

> 테스트 이름에 AC 번호를 넣는다. "통합" = `@DataJpaTest` + `@AutoConfigureTestDatabase(replace = NONE)` + `@Import({TestcontainersConfiguration.class, CandidateSearchService.class})`(PostgreSQL 16 컨테이너, Docker 필요). "단위" = Spring 없음(Mockito 허용).

### 6.0 공통 픽스처 · 테스트 규칙

- **Testcontainers 설정 재사용:** `server/src/test/java/com/npjourney/TestcontainersConfiguration.java`(`postgres:16`, `@ServiceConnection`). 수정 금지. `@DataJpaTest` 패턴은 `server/src/test/java/com/npjourney/SchemaMappingTest.java`(Boot 4 import 경로: `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`, `org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase`).
- **프로필:** 통합 테스트는 `@ActiveProfiles` 를 붙이지 않는다(활성 프로필 없음 → `!fake` 참 → `@Import` 한 `CandidateSearchService` 가 등록된다).
- **데이터 적재:** 엔티티 팩토리(`NationalParkCourse.create`, `LocalPoi.create`)는 `durationMin`·`tags`·`suitable_for` 를 설정할 수 없고 `place/**` 는 수정 금지이므로, **`JdbcTemplate` INSERT … RETURNING id** 로 넣는다. 지원 클래스 `pipeline/search/SearchFixtures`(테스트):
  - `long insertCourse(jdbc, ParkName park, String name, Difficulty difficulty, Integer durationMin, double lat, double lng, DataSource source)` — `region` 은 `park.region()`, `source_url` 은 `"https://example.test/" + name`.
  - `long insertPoi(jdbc, RegionName region, PoiCategory category, String name, String tags, String suitableFor, double lat, double lng, DataSource source)`.
  - `long insertTheme(jdbc, String name, ParkName regionOrNull, int sortOrder)`.
  - DB 값은 컨버터의 `dbValue()` 를 쓴다(하드코딩 한글 금지 — 오타 방지).
  - `@BeforeEach` 에서 테스트 트랜잭션 안에 `delete from theme_card_course; delete from theme_card; delete from local_poi; delete from national_park_course;` 실행(롤백되므로 다른 테스트에 영향 없음). 공유 컨테이너에 남은 행이 있어도 기대값이 흔들리지 않게 한다.
- **세션:** `SessionCondition.create(id, null)` + `applyForm(new SessionConditionRequestDto(...14필드...), null)`, `travelStyle` 은 `applyExtracted(new ExtractedConditionDto(null, null, null, null, null, null, travelStyle, null))`. 리플렉션 금지. 빌더 `SearchFixtures.session(ParkName region, WalkLevel walk, String companion, String foodPref, String travelStyle)`.
- **tripwire:** `com.npjourney.pipeline.orchestration.OrchestrationFixtures.tripwire(SessionCondition)`(public, 읽기 전용 재사용 — `getUser()`/`getTheme()` 호출 시 `AssertionError`). 단위·통합 모두 기본으로 tripwire 를 감싼 세션을 넘긴다.
- **계약 단언:** 모든 결과에 `PortContractAssertions.assertScoreDescendingWithinCategory(set)`, `assertStageConsistent(set)`(`server/src/test/java/com/npjourney/pipeline/contract/PortContractAssertions.java`, 수정 금지)를 호출한다.
- **좌표 상수:** `NAEJANG_ANCHOR = (35.4880, 126.8860)`, `DEOGYU_ANCHOR = (35.8640, 127.7420)`. "상자 안" 은 기준 좌표에서 위경도 각각 ±0.03 이내, "상자 밖" 은 +0.06.

### 6.1 A. 정상 검색 · 정렬 — 여행자로서, 나는 조건에 맞는 공식 정보 우선의 후보로 일정이 만들어지길 원한다. 그 이유는 믿을 수 있는 정보로 여행하기 위해서다. (통합)

- **AC-A1 (코스 출처 우선, 필수):** 내장산 코스 3건 — `팀조사·30분`, `공공·60분`, `공단·240분`, `maxWalkLevel=HARD`. → `TRAIL` 순서가 `공단, 공공, 팀조사`, score 가 `3.0, 2.0, 1.0`. `stage=ALL_CONDITIONS`.
- **AC-A2 (같은 출처는 소요시간 짧은 순):** 공단 코스 `120분`, `60분`, `null` → 순서 `60, 120, null`. 점수는 모두 3.0.
- **AC-A3 (코스 상한):** 공단 코스 5건 → `TRAIL` 은 `COURSE_LIMIT`(3)건, 소요시간 짧은 3건.
- **AC-A4 (POI 출처가 거리·태그를 이김, 필수):** 코스 없음, 같은 `FOOD` 에 `팀조사·기준 좌표와 같은 위치·tags "한식, 카페"` 와 `공공·상자 가장자리(+0.045)·tags 없음`, `foodPref="한식"`, `travelStyle="카페"`. → `공공` 이 먼저(2.0 > 1.0 + 0.5 + 0.4).
- **AC-A5 (같은 출처는 가까운 순):** 공공 `FOOD` 2건, 기준 좌표에서 `+0.009`, `+0.036` → 가까운 쪽 먼저, score `2.4`, `2.1`(오차 1e-9).
- **AC-A6 (태그 가산):** 같은 출처·같은 거리 `FOOD` 2건, 하나만 `tags "한식, 가족식당"`, `foodPref="한식"` → 태그 일치 쪽 먼저, 점수 차 `0.2`.
- **AC-A7 (취향 없음):** `foodPref`·`travelStyle` 모두 null → A6 의 두 POI 는 점수 같음, 순서는 `poiId` 오름차순.
- **AC-A8 (카테고리 상한):** `SIGHTSEEING` 5건 → 3건(점수 상위).
- **AC-A9 (숙박 제외, 필수):** 상자 안 `LODGING` 1건 + `FOOD` 1건 → 결과에 `LODGING` 없음. `durationType=ONE_NIGHT` 여도 같다.
- **AC-A10 (권역 매핑):** 내장산 세션, 내장산 대표 상자 안에 `region=무주` POI 1건 + `region=정읍` POI 1건 → 정읍 POI 만. 덕유산 세션은 반대로 무주 POI 만(덕유산 상자 안에 정읍 POI 를 넣어 확인).
- **AC-A11 (공원 필터):** 내장산 세션에 덕유산 코스는 나오지 않는다.
- **AC-A12 (상자 경계):** 코스 없음, 기준 좌표에서 위도 `+0.045`(경계) POI 는 포함, `+0.046` 은 제외. 경도도 같다. 경계 좌표는 테스트에서 `anchor.lat() + 0.045` 처럼 **구현과 같은 식**으로 계산해 넣는다(부동소수 표기 차이로 경계가 흔들리지 않게).
- **AC-A13 (기준 좌표 = 1위 코스, 필수):** 내장산에 공단 코스 1건 `(35.60, 126.95)`(대표 좌표 상자 밖). POI P1 은 그 코스에서 `+0.01`, P2 는 대표 좌표에서 `+0.01`. → 결과에 P1 있음, P2 없음. 코스가 2건이면 1위(출처 우선) 코스 좌표 기준.
- **AC-A14 (기준 좌표 = 대표 좌표):** 코스 0건이면 대표 좌표 상자 안 POI 가 나온다. 단위(`SearchAnchorsTest`): `pointOf(NAEJANGSAN) = (35.4880, 126.8860)`, `pointOf(DEOGYUSAN) = (35.8640, 127.7420)`, `ParkName.values()` 전부 non-null.
- **AC-A15 (필드 매핑, 필수):** 코스 → `PARK_COURSE`, `placeRefId=course_id`, `name=course_name`, `TRAIL`, 좌표, `source`, `sourceUrl`, `difficulty`, `durationMin`, `stayMin=null`, `tags=null`. POI → `LOCAL_POI`, `poi_id`, `PlaceCategory.from`, `tags` 원문(앞뒤 공백 포함 그대로), `difficulty=null`, `durationMin=null`, `stayMin=null`. `sourceUrl` 이 NULL 인 행은 `null`.
- **AC-A16 (현재 시드 재현, 데이터 부족 기록):** 시드 CSV 20행 값을 `SearchFixtures.SEED_POIS` 상수로 넣고(코스 없음, tags·suitable_for 공란) 조건 없는 세션으로 검색:
  - 내장산 → `stage=ALL_CONDITIONS`, 후보 이름 정확히 `[내장사(정읍), 내장산 케이블카]`(SIGHTSEEING, EXPERIENCE), FOOD 없음.
  - 덕유산 → `[별미가든, 무주덕유산리조트 스키장]`(FOOD, EXPERIENCE).
  - 이 테스트는 데이터 적재(④)가 바뀌면 기대값을 갱신한다(데이터 부족 구간 기록용, weekly-plan 3주차 확인 사항).
- **AC-A17 (출력 순서·계약):** 모든 카테고리가 있을 때 카테고리 순서 `TRAIL, FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL`, `(placeType, placeRefId)` 중복 없음, 6.0 계약 단언 통과, `fallbackThemeIds` 빈 목록.

### 6.2 B. 보행량 · 완화 — 고령 동반 여행자로서, 나는 걷기 부담이 큰 코스를 받지 않길 원한다. 그 이유는 안전 때문이다. 단, 아무것도 없으면 조건을 풀어서라도 받고 싶다.

- **AC-B1 (난이도 필터, 필수, 통합·파라미터화):** 내장산 코스 `쉬움/보통/어려움` 각 1건(모두 공단). `EASY`→`[쉬움]`, `NORMAL`→`[쉬움, 보통]`, `HARD`→3건, `null`→3건. 모두 `stage=ALL_CONDITIONS`.
- **AC-B2 (WITHOUT_WALK_LEVEL, 필수, 통합):** `EASY`, 코스는 `어려움` 1건 `(35.60, 126.95)` 뿐, POI 는 그 코스 근처에만 1건(대표 좌표 상자 밖). → 1단계 전체 0건 → `stage=WITHOUT_WALK_LEVEL`, 후보에 `어려움` 코스와 그 POI.
- **AC-B3 (전체 0건만 완화, 필수, 통합):** `EASY`, 코스는 `어려움` 1건, 대표 좌표 상자 안 POI 1건. → `stage=ALL_CONDITIONS`, 후보는 POI 1건뿐(TRAIL 없음). 코스 0건만으로는 완화하지 않는다(7.3 A1).
- **AC-B4 (단계 순서, 단위 Mockito):** 저장소 mock 이 모두 빈 목록 → `findCandidates` 의 `difficulties` 인자가 `InOrder` 로 `[EASY]`(세션 `EASY`), `Difficulty 전체`, `Difficulty 전체` 순서로 3회, `findInBoundingBox` 3회, 이후 `findByRegionOrRegionIsNullOrderBySortOrderAsc(park)` 1회.
- **AC-B5 (결과가 나오면 멈춤, 단위):** 1단계에서 코스 1건 → `findCandidates` 1회, `findInBoundingBox` 1회, 테마 저장소 호출 0회.

### 6.3 C. 동반자 — 아이와 함께하는 여행자로서, 나는 동반 유형에 맞는 장소를 받길 원한다.

- **AC-C1 (매칭 표, 필수, 단위 `CompanionMatcherTest` 파라미터화):**

  | companion | suitableFor | 결과 |
  |---|---|---|
  | `null` / `""` / `"  "` | `"단체"` | true |
  | `"유아"` | `null` / `""` | true |
  | `"유아"` | `"고령자, 유아, 단체"` | true |
  | `" 유아 "` | `"고령자,유아"` | true |
  | `"부모님"` | `"고령자, 단체"` | true(별칭) |
  | `"유아가족"` | `"유아"` | true(별칭) |
  | `"커플"` | `"고령자, 유아"` | false |
  | `"유아"` | `"유아동반"` | false(부분 문자열 아님) |
  | `"부모님"` | `"부모님"` | true(원문 일치) |

- **AC-C2 (필터 적용, 통합):** 코스 없음, 상자 안 FOOD 3건 `suitable_for` = `"고령자, 유아"`, `"단체"`, `NULL`. `companion="부모님"` → `"고령자, 유아"` 와 `NULL` 2건, `stage=ALL_CONDITIONS`.
- **AC-C3 (WITHOUT_COMPANION, 필수, 통합):** 코스 없음, 상자 안 POI 모두 `suitable_for="단체"`, `companion="커플"` → `stage=WITHOUT_COMPANION`, 그 POI 들.
- **AC-C4 (코스에는 동반자 미적용):** `companion="커플"`, 코스 1건(쉬움), POI 없음 → `stage=ALL_CONDITIONS`, 코스 1건.
- **AC-C5 (companion 없음):** `companion=null` → `suitable_for="단체"` POI 도 1단계에서 나온다.

### 6.4 D. 폴백 — 목적지를 정하지 못한 사용자로서, 나는 후보가 없을 때 테마 카드라도 받고 싶다. 그 이유는 여행을 이어서 고르기 위해서다.

- **AC-D1 (region null, 필수):** 통합: 테마 3건(내장산 sort 2, 덕유산 sort 1, 권역 없음 sort 0) → `candidates=[]`, `stage=THEME_FALLBACK`, `fallbackThemeIds` = sort 순서 `[권역없음, 덕유산, 내장산]` ID. 단위: 코스·POI 저장소 호출 0회, `findAllByOrderBySortOrderAsc` 1회.
- **AC-D2 (전 단계 0건, 필수, 통합):** 내장산 세션, 코스·POI 없음, 테마 위 3건 → `stage=THEME_FALLBACK`, `fallbackThemeIds = [권역없음, 내장산]`(덕유산 제외, sort 순서). 예외 없음.
- **AC-D3 (테마도 없음):** 코스·POI·테마 모두 없음 → `candidates=[]`, `THEME_FALLBACK`, `fallbackThemeIds=[]`, 예외 없음.
- **AC-D4 (폴백 아니면 테마 미조회, 단위):** 후보가 나온 경우 `ThemeCardRepository` 의 어떤 메서드도 호출되지 않는다(`verifyNoInteractions`).

### 6.5 E. 오류 — 운영자로서, 나는 DB 장애가 "후보 없음"으로 숨겨지지 않길 원한다. 그 이유는 장애를 바로 알아채기 위해서다. (단위 Mockito)

- **AC-E1 (코스 쿼리 오류 전파, 필수):** `findCandidates` 가 `DataAccessResourceFailureException` → 같은 인스턴스가 그대로 던져진다(`isSameAs`). POI·테마 저장소 호출 0회.
- **AC-E2 (POI 쿼리 오류 전파):** `findInBoundingBox` 예외 → 그대로 전파, 테마 호출 0회.
- **AC-E3 (테마 쿼리 오류 전파):** 모든 단계 0건 후 테마 저장소 예외 → 그대로 전파(빈 폴백으로 바꾸지 않음).
- **AC-E4 (null 입력):** `search(null)` → `NullPointerException`, 저장소 호출 0회.

### 6.6 F. 계약 · 결정론 · LAZY

- **AC-F1 (LAZY 미접근, 필수):** tripwire 세션으로 (a) 정상, (b) `WITHOUT_WALK_LEVEL`, (c) `WITHOUT_COMPANION`, (d) 전 단계 0건, (e) `region=null` 다섯 경로 모두 `AssertionError` 없이 끝난다(단위 + 통합 A1·B2·C3·D1·D2 에 이미 포함).
- **AC-F2 (결정론):** 같은 세션으로 2회 → 두 `CandidateSetDto` 가 `equals`(통합 A17 데이터).
- **AC-F3 (점수 범위):** 모든 후보 score 가 유한하고 `>= 1.0`, POI 는 `< 원래 sourceScore + 1.0`.
- **AC-F4 (트랜잭션 밖 호출 가능, 통합):** 테스트 메서드에 `@Transactional(propagation = NOT_SUPPORTED)` 를 붙이고 테마만 있는 상태(JdbcTemplate 자동 커밋 → `@AfterEach` 에서 삭제)에서 `region=null` 검색이 `LazyInitializationException` 없이 ID 를 돌려준다. 실행 환경 문제로 불안정하면 생략하고 보고(구조 AC-H2 로 대체).

### 6.7 G. 점수 · 토큰 단위 (`CandidateScorerTest`, `TagTokensTest`, `BoundingBoxTest`)

- **AC-G1:** `courseScore(PLAN_A_OFFICIAL)=3.0`, `PLAN_B_PUBLIC=2.0`, `PLAN_B_TEAM=1.0`.
- **AC-G2 (F05 불변식, 필수):** `DISTANCE_WEIGHT + TAG_MATCH_BONUS * MAX_TAG_MATCHES < SOURCE_STEP`. 그리고 `poiScore(PUBLIC, 0.0, 0) > poiScore(TEAM, 1.0, MAX_TAG_MATCHES + 5)`.
- **AC-G3 (근접도):** 중심 → 1.0, `(+0.045, 0)` → 0.0, `(0, -0.0225)` → 0.5, `(+0.009, +0.018)` → 0.6(최댓값 기준), 상자 밖 `(+0.09, 0)` → 0.0(음수 아님).
- **AC-G4 (태그 수 상한):** 취향 3개 모두 일치 → `poiScore` 가 2개 일치와 같다.
- **AC-G5 (토큰화):** `split(null)`·`split("  ")` → 빈 목록. `split(" 한식 ,가족식당,, 한식")` → `[한식, 가족식당]`. `preferenceTokens("한식", "사진 위주,경치는 한적")` → `[한식, 사진 위주, 경치는 한적]`(순서 유지, 불변). `matchedTagCount({한식}, "한식당, 카페")` → 0(정확 일치만). `matchedTagCount({}, "한식")` → 0. `matchedTagCount({한식}, null)` → 0.
- **AC-G6 (상자):** `BoundingBox.around((35.0, 127.0))` → `(34.955, 35.045, 126.955, 127.045)`(오차 1e-9).
- **AC-G7 (매퍼 단위, `PlaceCandidateMapperTest`):** `NationalParkCourse`·`LocalPoi` 를 Mockito mock 으로 만들어(엔티티 팩토리가 `tags`·`durationMin` 을 설정하지 못함) 2.8 표의 모든 필드를 확인. `sourceInfo.sourceUrl=null` 이면 `sourceUrl=null`.

### 6.8 H. 구조 · 빈 등록 — 리뷰어로서, 나는 실구현이 Fake 구성과 다른 슬라이스를 흔들지 않길 원한다. (`SearchStructureTest`: 리플렉션 + 소스 텍스트 스캔, 작업 디렉터리 `server/`)

- **AC-H1 (프로필, 필수):** `CandidateSearchService` 에 `@Service` 와 `@Profile` 이 있고 `@Profile.value() == {"!fake"}`, `CandidateSearch` 를 구현한다.
- **AC-H2 (트랜잭션):** `search` 메서드에 `org.springframework.transaction.annotation.Transactional` 이 있고 `readOnly() == true`. 클래스 레벨 `@Transactional` 없음.
- **AC-H3 (의존 경계):** `pipeline/search/*.java` 가 정확히 9개(2.3)이고 하위 디렉터리 없음. import 에 `pipeline.fake`, `pipeline.orchestration`, `pipeline.engine`, `place.repository`, `journey.`, `user.` 없음. `.repository.` import 는 `theme.repository.ThemeCardRepository` 하나뿐. `.entity.` import 는 `place.entity.NationalParkCourse`, `place.entity.LocalPoi`, `session.entity.SessionCondition`(필요 시 `theme.entity.ThemeCard`)만. 소스 텍스트에 `getUser()`·`getTheme()`·`nativeQuery`·`createQuery(` 가 없고, 두 저장소 파일의 `@Query` 문자열에 `like`(대소문자 무시)와 `+` 결합이 없다.
- **AC-H4 (읽기 전용 저장소):** `CourseCandidateRepository`·`PoiCandidateRepository` 가 `org.springframework.data.repository.Repository` 를 상속하고 `CrudRepository` 의 하위 타입이 아니다.
- **AC-H5 (포트·DTO 불변):** 기존 `PipelineDependencyRulesTest`(dto 11개, port 8개)가 변경 없이 통과한다.

### 6.9 X. 회귀 · 보안

- **AC-X1 (Fake 구성 불변, 필수):** 기존 `NationalParkTourAiApplicationTests`(`@ActiveProfiles("fake")`)가 통과하고, 그 컨텍스트의 `CandidateSearch` 빈은 정확히 1개(`FakeCandidateSearch`)이며 `CandidateSearchService` 빈은 없다. (이 단언은 `pipeline/search` 의 새 테스트 `SearchProfileRegistrationTest` 에서 같은 설정 `@SpringBootTest @ActiveProfiles("fake") @Import(TestcontainersConfiguration.class)` 로 확인 — 기존 파일은 수정하지 않는다.)
- **AC-X2 (JPQL 기동 검증):** `SchemaMappingTest` 와 모든 `@SpringBootTest` 가 통과한다(신규 저장소가 모든 JPA 컨텍스트에 등록되어 쿼리가 기동 시 검증됨).
- **AC-X3:** `./gradlew check` 전체 GREEN, JaCoCo LINE·BRANCH ≥ 80% 유지(`pipeline/search` 는 제외 목록에 해당하지 않아 측정됨).
- **AC-X4 (401·403 불변):** JRN-01 의 인증·소유권 테스트(`JourneyControllerWebMvcTest`, `journey.integration.*` 의 401/403/404 케이스)가 변경 없이 통과한다. 이 슬라이스는 엔드포인트·보안 설정을 추가하지 않는다.

### 6.10 L. 로그 — 사용자로서, 나는 동반자·취향 같은 개인 정보가 서버 로그에 남지 않길 원한다.

- **AC-L1:** 로그 캡처(Logback `ListAppender`, `pipeline/orchestration/LogCapture` 와 같은 방식 — 그 클래스를 재사용하거나 search 테스트에 같은 내용의 지원 클래스를 둔다)로 `companion="부모님"`, `foodPref="한식"`, `travelStyle="사진 위주"` 세션을 검색 → INFO 1줄에 `stage=` 가 있고, 모든 로그 메시지에 `부모님`·`한식`·`사진 위주` 가 없다. `THEME_FALLBACK` 이면 `themes=<개수>` 가 있고 ID 값은 없다.

**인수 조건 합계: 56개** (A17, B5, C5, D4, E4, F4, G7, H5, X4, L1. C1 표는 1개로 계산).

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- **프로젝트 내부(재사용):** `WalkLevel.allowedDifficulties()`(난이도 매핑이 이미 enum 에 있음 — RAG `CASE` 와 같은 표), `ParkName.region()`(내장산→정읍·덕유산→무주가 이미 있음), `DataSource.priority()`(F05 정렬 기준), `PlaceCategory.from(PoiCategory)`, autoApply 컨버터 전부, `ThemeCardRepository` 기존 메서드 2개, `StayTimePolicy`(엔진이 stayMin 을 채움 → 검색은 null), `TestcontainersConfiguration`, `SchemaMappingTest` 의 `@DataJpaTest` 패턴, `OrchestrationFixtures.tripwire`, `PortContractAssertions`. 모두 수정하지 않는다.
- **재사용 불가:** `pipeline/orchestration/RegionAnchors` 는 package-private 이고 읽기 전용 → 값 복제 `SearchAnchors`(8.5 #1). `FakeTravelTimeService.haversineMeters` 는 private·fake 패키지 → 쓰지 않고 체비셰프 근사(2.5).
- **코드 확인:** 모든 `@SpringBootTest`(`NationalParkTourAiApplicationTests`, `SessionIntegrationTestSupport`, `AuthIntegrationTestSupport`)에 `@ActiveProfiles("fake")` 가 있다. `JwtTestSecretConfigTest` 는 `ApplicationContextRunner` 로 빈을 만들지 않는다. WebMvc 슬라이스는 `@Service` 를 스캔하지 않는다. → `!fake` 구현을 추가해도 기존 컨텍스트의 `CandidateSearch` 빈은 Fake 1개 그대로. 다른 포트(`ConditionExtraction` 등)는 아직 `!fake` 구현이 없으므로 **fake 없이 앱을 띄우면 기존과 마찬가지로 기동 실패**한다(이 슬라이스가 바꾸는 것 아님, 8.5 #2).
- **데이터 확인:** `feature/data-place-seed:data/seed/public`(CSV 1개)은 local_poi 20행, 코스 0행, `tags`·`business_hours`·`price_level`·`suitable_for` 전부 공란, 모두 `PLAN_B_공공`. 3장 끝의 상자 계산은 이 값으로 했다.
- **GitHub 검색·공식 문서 조회:** 수행하지 않았다(새 라이브러리 없음, 표준 Spring Data JPA `@Query` 만 사용). 다음은 **가정**이며 S5 통합 테스트가 확인한다: ① Spring Boot 4.1.1(Hibernate 7.x)에서 `org.springframework.data.repository.Repository` 상속 인터페이스에 `@Query` 를 쓸 수 있다. ② autoApply `AttributeConverter` 가 붙은 enum 속성에 대해 enum 파라미터·`in :collection` 바인딩이 컨버터를 거친다. ③ 임베디드 경로 `p.point.lat` 가 JPQL 에서 동작한다. ④ `@DataJpaTest` 에서 `@Import` 한 `@Profile("!fake")` 컴포넌트가 활성 프로필 없이 등록된다. ②가 실패하면 대안: 파라미터를 `Collection<String>` 이 아닌 그대로 두고 `@Query` 를 Spring Data 파생 쿼리(`findByParkNameAndDifficultyIn`)로 바꾼다 — 저장소 파일 안에서만 바뀌므로 계약 영향 없음.
- 계획 문서(TODO-01·weekly-plan)에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 사용자 확정 결정의 구체화

| # | 확정 결정 | 이 문서의 구체화 |
|---|---|---|
| 1 | 검색 쿼리는 `pipeline/search` 안의 읽기 전용 저장소 | 2.3·2.6 `CourseCandidateRepository`, `PoiCandidateRepository`(`Repository` 상속, 이름 충돌 회피) |
| 2 | score = 출처 우선 + POI 거리 + 취향 태그 가산, 가중치는 이름 있는 상수 | 2.5 공식·상수·F05 불변식, AC-G1~G4 |
| 3 | 태그가 비면 출처·거리만 | 2.5, AC-A7 |

### 7.2 문서 간 충돌 해소 기록

1. **CSD 8.5 `CandidateSetDto.fallbackThemes: List<ThemeCardResponseDto>` ↔ 코드 `fallbackThemeIds: List<Long>`.** 포트 계약(코드) 채택. ID 만 반환한다.
2. **RAG Step B · CSD 7 "SQL `ORDER BY CASE source` + `LIMIT`/`Pageable`" ↔ 사용자 확정 "score 단순 규칙(거리·태그 포함)".** 정렬·자르기를 Java 점수로 옮긴다. 코스는 점수가 출처만이라 결과 순서가 RAG SQL(`source → duration_min`, LIMIT)과 같다. RAG `LIMIT 5` ↔ 상수 `COURSE_LIMIT=3`: RAG 11장 E2E "탐방코스 후보 3건"과 엔진 `NEAREST_POOL_SIZE=3` 에 맞췄다(Step C 행렬 크기 억제). 상수 하나로 조정 가능.
3. **CSD 7 저장소 이름 `NationalParkCourseQueryRepository`/`LocalPoiQueryRepository`(place 패키지 의도) ↔ 사용자 확정 "pipeline/search 안".** 위치는 확정안, 이름은 `CourseCandidateRepository`/`PoiCandidateRepository` 로 바꿔 ④ 의 향후 F06 저장소와 빈 이름이 겹치지 않게 한다.
4. **CSD 10.2 "`PlaceCandidateMapper` 가 `StayTimePolicy` 로 기본 체류시간 채움" ↔ engine-1 `StayTimePolicy.stayMinOf`(stayMin → durationMin → 기본값).** 엔진이 이미 채우므로 검색은 `stayMin=null`. 두 곳에서 채우면 설정 변경이 한쪽에만 반영되는 문제가 생긴다. `pipeline.engine` 의존도 없앤다.
5. **RAG B-2 4차 "테마카드 후보로 폴백"(테마의 코스를 후보로) ↔ 포트 계약 "candidates 빈 목록 + fallbackThemeIds".** 포트 계약 채택(ADR-0051: 후보 없음은 저장하지 않고 400).
6. **CSD 10.2 "`ThemeCardService` 폴백" ↔ 현재 코드에 `ThemeCardService` 없음, `theme/**` 수정 금지.** `ThemeCardRepository` 기존 메서드를 직접 호출한다.
7. **CSD 10.2 "낮은 평점 제외" ↔ 범위 밖(7주차).** 넣지 않는다. 평점은 엔진이 `RatingWeightProvider` 가중치로 곱한다(engine-1).
8. **CSD 8.5 `CandidateSearchCriteriaDto`** — ports 7.1 #1 에서 미채택 확정. 만들지 않는다.
9. **RAG B-2 "1차: region+max_walk_level+companion 적용 → 0건" 의 "0건" 대상 미정.** 코스·POI 합계로 해석(7.3 A1).

범위를 바꾸는 충돌(포트·`pipeline/dto` 변경 필요)은 **발견하지 못했다. 정지 요청 없음.**

### 7.3 채택한 가정

| # | 가정 | 근거 · 영향 |
|---|---|---|
| A1 | **완화 트리거는 "코스+POI 전체 0건"** | 포트 Javadoc "1차 0건이면 완화"의 대상이 `candidates` 이고 4차 결과도 `candidates` 빈 목록이다. 현재 시드에 코스가 없어 "코스 0건이면 완화"로 하면 **모든 일정 생성이 THEME_FALLBACK→400** 이 된다. 결과: `EASY` 인데 쉬운 코스가 없으면 탐방 없이 POI 만으로 일정이 나간다(더 어려운 코스를 주지 않는 쪽이 안전). 팀 확인 7.4 #2 |
| A2 | **`LODGING` 은 후보로 내지 않는다** | engine-1 354행이 ③에 위임. 엔진은 당일 일정만 만들고(orchestration A6) 숙박은 "조회·링크까지"(TODO-01 D2). 숙박을 넣으면 체류 0분의 캠핑장을 들렀다 귀가하는 일정이 된다. 다일 일정 도입 시 `POI_CATEGORIES` 상수만 바꾼다 |
| A3 | **`suitable_for` 공란은 동반자 필터 통과** | 시드 전부 공란. 공란을 부적합으로 보면 동반자가 있는 모든 세션이 POI 0건이 되어 단계가 무의미하게 `WITHOUT_COMPANION` 으로 표시된다. 결과: 데이터가 채워지기 전까지 동반자 조건은 사실상 효과가 없다(8.5 #3) |
| A4 | 동반자 별칭 `부모님→고령자`, `유아가족→유아` | 2.7. AT-05 미결. 문서 예시의 두 어휘를 잇는 최소 매핑 |
| A5 | 취향 태그는 콤마 토큰 **정확 일치** | `SessionCondition.addTravelStyleTag` 와 같은 규칙(strip 정확 일치). 부분 일치는 오탐("한식"↔"중한식")이 있고 어휘가 미정(RAG 12.2). 어휘 확정 후 조정 |
| A6 | 근접도는 체비셰프 위경도 근사 | 2.5. 순위용이고 실제 이동시간은 Step C 가 계산한다(RAG B-1) |
| A7 | DB 필터 후 전부 읽어 Java 정렬 | 2.6. 권역·상자 단위 행 수가 작다. 적재 규모가 수천 건이 되면 SQL 상한을 추가(8.5 #3) |
| A8 | 상수 `COURSE_LIMIT=3`, `POI_LIMIT_PER_CATEGORY=3` | 7.2 #2. 최대 후보 3+4×3=15 → Step C 행렬 구간 수 억제 |
| A9 | 기준 좌표는 1위 코스 1곳 | 엔진이 어느 코스를 고를지 Step B 시점엔 모른다. 1위 코스가 가장 유력(점수 1위). 코스 여러 곳 기준 합집합은 YAGNI |
| A10 | `region` 이외 세션 필드(`purpose`, `durationType`, `transport`, `restLevel`, 시간)는 검색에 쓰지 않는다 | 계약·RAG Step B 가 요구하지 않음. `transport` 는 Step C, `restLevel` 은 엔진 몫 |
| A11 | 같은 조건 단계도 건너뛰지 않는다 | 2.4. 결과 `stage` 의 의미가 단순해진다(조건이 같은 단계는 같은 결과) |

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | 팀(③④) | **AT-05 동반자·`suitable_for` 어휘**, `tags` 허용 어휘(RAG 12.2) | A4·A5. 확정 시 `COMPANION_ALIASES` 와 시드 값만 바꾼다 |
| 2 | 팀·사용자 | **완화 트리거(A1)**: 보행량에 맞는 코스가 없을 때 "코스 없이 POI 만" vs "조건 완화로 더 어려운 코스" | A1(전체 0건). 바꾸려면 2.4 루프 조건 한 줄 + AC-B3 기대값 |
| 3 | 팀 | **숙박 제외(A2)** | 1박2일 일정 지원 시 재검토 |
| 4 | ④·팀 | 권역 대표 좌표·반경 0.045 로 내장산 식음 0건(3장) | 시드 보강 또는 대표 좌표 조정 요청(8.5 #3). 반경을 넓히는 것은 RAG B-1 변경이라 이 슬라이스가 하지 않음 |
| 5 | ③(7주차) | 낮은 평점 제외/하향(CSD 13 #14, AT-12) | `RatingWeightProvider` 실구현에서 처리. 검색은 손대지 않음 |
| 6 | ② | 실제 `CandidateSearchService` 가 JRN-01 전체 흐름에서 쓰이는 통합 테스트가 없다(모든 `@SpringBootTest` 가 fake) | orchestration 7.4 #3 / AC-B3 재확인은 이 슬라이스 AC-B1~B3·C2~C3 로 Step B 단위까지만. 전체 흐름 확인은 다른 포트 실구현 합류 후 ②가 결정(8.5 #2) |

### 7.5 다음 슬라이스·담당 인계

1. **③ RatingWeightProvider(7주차):** 점수는 가중치 곱 전 값이며 항상 ≥1.0. 가중치 0 이면 엔진이 0점으로 정규화한다(engine-1). 검색 쪽 변경 불필요.
2. **② JourneyEditService(EDT-01/02):** 같은 `search(SessionCondition)` 를 호출한다. 결과의 `stage` 는 사용자 노출 여부 미정(②·① 결정).
3. **④ F06 PlaceService:** `BoundingBox`(package-private)를 공유하려면 `common` 으로 옮기는 별도 리팩터링이 필요하다. 지금은 공유하지 않는다.

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호대 0300~0309, ③ 전용 0300~0399)

#### ADR-0300

```markdown
# ADR-0300: Step B 후보 검색은 DB 조건 필터 + Java 점수 정렬로 하고, 출처 점수가 항상 우선하도록 가중치를 제한한다

**날짜**: 2026-10-12
**상태**: proposed
**결정자**: ③ AI·기록 백엔드, Architect

## 맥락 (Context)

RAG 구현방안은 Step B 를 `ORDER BY CASE source … , duration_min LIMIT 5` SQL 로 설명하지만, 사용자 확정 결정은 POI 점수에 기준 좌표와의 거리와 취향 태그 일치를 더하도록 했다. 거리·태그 가산은 SQL CASE 로 표현하기 어렵고, 포트 계약은 "같은 카테고리 안 score 내림차순"만 요구한다. 동시에 F05 는 공단 공식 데이터를 무조건 우선하라고 한다. 완화(B-2)의 "0건" 기준과 숙박 후보 여부도 문서에 없다.

## 결정 (Decision)

SQL 은 공원·난이도·권역·카테고리·반경 상자 필터만 하고, 점수·정렬·상한은 Java 에서 한다. score = 출처 점수(1.0 간격) + 근접도×0.5 + 태그 일치×0.2(최대 2개)로 하며, 비출처 가산의 최댓값(0.9)이 출처 한 단계(1.0)보다 작다는 불변식을 테스트로 고정한다. 완화는 코스와 POI 를 합친 후보가 0건일 때만 진행하고, 숙박(LODGING)은 후보로 내지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: RAG SQL 그대로(ORDER BY CASE + LIMIT), 거리·태그 미반영
- **장점**: 문서와 1:1, DB 가 정렬
- **단점**: 사용자 확정 결정(거리·태그 가산)을 반영하지 못함, enum 컨버터와 JPQL CASE 리터럴 조합의 동작이 불확실
- **채택하지 않은 이유**: 확정 결정 위반

### 대안 2: 가중 합산 점수(출처도 가중치 하나)
- **장점**: 조정 자유도가 큼
- **단점**: 가까운 팀조사 장소가 먼 공단 장소를 이길 수 있어 F05 "무조건 우선" 위반
- **채택하지 않은 이유**: F05

### 대안 3: 코스 0건이면 완화
- **장점**: 탐방 코스가 있는 일정을 더 자주 만든다
- **단점**: 현재 시드에 코스가 없어 모든 일정이 폴백(400)이 되고, 보행 약자에게 더 어려운 코스를 줄 수 있다
- **채택하지 않은 이유**: 데이터 현실과 안전

## 결과 (Consequences)

### 긍정적 효과
- 가중치는 이름 있는 상수 5개로 조정 가능하고, F05 위반은 테스트가 막는다
- 코스·POI 를 같은 점수 규칙으로 다뤄 엔진(카테고리별 점수 순위)과 자연스럽게 맞물린다

### 부정적 효과
- 필터 결과를 모두 읽어 메모리에서 정렬한다(현재 데이터 규모에서는 무시 가능)
- 보행량에 맞는 코스가 없으면 탐방 없이 POI 만으로 일정이 나간다

### 리스크
- 적재 규모가 커지면 읽는 행이 늘어난다 → SQL 상한을 추가하는 것으로 저장소 파일 안에서 해결
- 태그·동반자 어휘가 미정이라 가산·필터 효과가 작다 → 어휘 확정 시 상수만 갱신
```

---

## 8. S2~S5 작업 분배 · 검증 명령

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.3 의 9개 타입 뼈대. 상수(2.5 표, `COURSE_LIMIT`, `POI_LIMIT_PER_CATEGORY`, `SEARCH_STAGES`, `POI_CATEGORIES`, `COMPANION_ALIASES`, `SearchAnchors` 값)와 저장소 `@Query`(2.6)는 **완성**한다(쿼리는 기동 시 검증되므로 뼈대 단계에서도 올바라야 함). 메서드 본문은 `throw new UnsupportedOperationException("S4")`. 어노테이션(`@Service @Profile("!fake")`, `@Transactional(readOnly = true)`)은 작성 | `compileJava` 성공, `SchemaMappingTest`·`NationalParkTourAiApplicationTests` 통과 |
| S3 (QA RED) | QA | 6장 테스트 전부 + `SearchFixtures`. 8.2 경로 | `compileTestJava` 성공, 행동 테스트가 assertion/UOE 로 실패. **이미 통과해야 하는 것:** AC-A14(상수), AC-G2(상수 불변식 부분), AC-H1~H5, AC-X1, AC-X2 |
| S4 (Impl A-2) | 구현 | 순수 로직: `CandidateScorer`, `CompanionMatcher`, `TagTokens`, `PlaceCandidateMapper`, `BoundingBox`, `CandidateSearchService.search` 전체(저장소는 mock 으로 검증) | 단위 AC(B4·B5, C1, D1 단위·D4, E, F1 단위, G, L1) GREEN |
| S5 (Impl B) | 구현 | 통합 AC 를 통과시키는 수정(쿼리·매핑 버그) | 모든 AC GREEN, `./gradlew check` 통과(커버리지 80%) |

### 8.2 파일 경로

메인 `server/src/main/java/com/npjourney/pipeline/search/`: `CandidateSearchService`, `CourseCandidateRepository`, `PoiCandidateRepository`, `CandidateScorer`, `CompanionMatcher`, `TagTokens`, `PlaceCandidateMapper`, `BoundingBox`, `SearchAnchors` (9개, 하위 패키지 없음).

테스트 `server/src/test/java/com/npjourney/pipeline/search/`:

| 파일 | AC |
|---|---|
| `SearchFixtures` (지원) | 6.0 |
| `CandidateSearchIntegrationTest` (`@DataJpaTest` + Testcontainers) | A1~A13, A15~A17, B1~B3, C2~C5, D1~D3(통합), F1(통합 경로), F2, F3, F4 |
| `CandidateSearchServiceTest` (Mockito) | B4, B5, D1(단위), D4, E1~E4, F1(단위 5경로), L1 |
| `CandidateScorerTest` | G1~G4 |
| `TagTokensTest` | G5 |
| `BoundingBoxTest`, `SearchAnchorsTest` | G6, A14 |
| `CompanionMatcherTest` | C1 |
| `PlaceCandidateMapperTest` | G7 |
| `SearchStructureTest` | H1~H4 |
| `SearchProfileRegistrationTest` (`@SpringBootTest @ActiveProfiles("fake")`) | X1 |
| 기존(수정 금지) `PipelineDependencyRulesTest`, `SchemaMappingTest`, `NationalParkTourAiApplicationTests`, journey 보안 테스트 | H5, X2, X4 |

### 8.3 커버리지

- `pipeline/search/**` 는 JaCoCo 제외 목록(`**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`)에 해당하지 않아 측정된다. `dto/` 하위 패키지를 만들지 않는다.
- 분기 체크: region null / 단계 3개 × 결과 유무 / walkLevel null·EASY·NORMAL·HARD / companion 공백·매칭·별칭·불일치 / suitable_for 공백 / 코스 유무에 따른 기준 좌표 / 카테고리 상한 / 테마 region null·있음 / durationMin null 정렬. AC 로 모두 덮인다.

### 8.4 검증 명령

```
export JAVA_HOME="/c/Program Files/Eclipse Adoptium/jdk-21.0.12.101-hotspot"
export PATH="$JAVA_HOME/bin:/c/Users/gch02/AppData/Local/Programs/DockerDesktop/resources/bin:$PATH"
cd /e/dev/NationalParkTourAI-search/server
./gradlew compileJava compileTestJava                                       # S2, S3
./gradlew test --tests "com.npjourney.pipeline.search.*"                    # S3(RED)·S4·S5 (통합은 Docker 필요)
./gradlew test --tests "com.npjourney.pipeline.*" --tests "com.npjourney.SchemaMappingTest" --tests "com.npjourney.NationalParkTourAiApplicationTests"   # 회귀
./gradlew check                                                             # 최종
```

### 8.5 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **② 권역 대표 좌표 중복:** `pipeline/orchestration/RegionAnchors`(package-private)와 `pipeline/search/SearchAnchors` 가 같은 좌표를 갖는다. 한 곳으로 모으려면 ②가 좌표를 `common`(예: `ParkName` 의 메서드 또는 `common` 상수 클래스)으로 옮기고 두 클래스가 그것을 쓰게 한다. 그 전까지 값이 바뀌면 **두 곳을 함께** 바꾼다(각각 AC-D7(orchestration)·AC-A14(search)가 값을 고정).
2. **② 전체 흐름 검증:** 실제 `CandidateSearchService` 로 JRN-01 을 도는 테스트는 다른 포트의 `!fake` 구현이 없어 지금 만들 수 없다. 필요하면 ②가 "fake 프로필 + `@Import(CandidateSearchService)` + `@Primary`" 구성을 검토한다. 이 슬라이스는 하지 않는다. 오케스트레이션 AC-B4(Fake 한계 고정)는 fake 프로필 기준이라 그대로 유효하다.
3. **④ 시드·데이터:** (a) `national_park_course` 시드가 없음 — 탐방 슬롯이 생기지 않는다. (b) `tags`·`suitable_for` 전부 공란 — 취향 가산·동반자 필터가 효과 없음. (c) 내장산 대표 좌표 5km 안에 식음 POI 0건(국화회관·녹원전통찻집은 약 10km 떨어짐). (d) 코스 대표 좌표 = 탐방 시작점(입구) 확정(DB v6 주석) — 기준 좌표로 쓰인다. (e) `tags`·`suitable_for` 허용 어휘 목록(RAG 12.2)을 ③과 합의.
4. **ADR:** 7.6 초안을 `docs/adr/0300-candidate-search-scoring-and-relaxation.md` 로 작성하고 README 색인에 추가.
5. **문서 갱신 PR(서버 PR 과 분리):** CSD v3 7장(저장소 이름·위치), 8.5(`CandidateSetDto.fallbackThemeIds`, `CandidateSearchCriteriaDto` 삭제), 10.2(`CandidateSearchService` 흐름: 전체 0건 트리거·LODGING 제외·StayTimePolicy 미사용·ThemeCardRepository 직접 호출). RAG 4.3 Step B-2 에 "0건 = 코스+POI 합계", B-1 기준 좌표(1위 코스, 없으면 권역 대표 좌표) 명시. API 설계서 Step B 행 갱신.
6. **변경 불필요 확인:** `build.gradle`(새 의존성 없음), `application*.yml`, `SecurityConfig`, `ErrorCode`, Flyway, 기존 `@ActiveProfiles("fake")`.
7. **weekly-plan 3주차 ③ 확인 사항:** "조건별 후보 건수 표"는 AC-A16 결과와 함께 수동으로 기록한다(시드 기준 내장산 2건·덕유산 2건, 코스 0건).

### 8.6 리뷰 체크리스트 (Review/Security 용)

- [ ] `pipeline/search/**` 밖의 프로덕션 파일 변경 없음(`place/**`, `theme/**`, `pipeline/{port,dto,fake,orchestration,engine}/**`, `session/**`, 핫스팟).
- [ ] `CandidateSearchService` 가 `@Profile("!fake")`, `search` 만 `@Transactional(readOnly = true)`.
- [ ] `getUser()`·`getTheme()` 호출 없음. `ThemeCard.courseLinks` 접근 없음.
- [ ] JPQL 명명 파라미터만, 문자열 결합·LIKE·네이티브 쿼리 없음.
- [ ] 저장소가 `Repository` 상속(쓰기 메서드 없음).
- [ ] 점수 상수 5개가 이름 있는 상수이고 F05 불변식 테스트 존재. 매직 넘버 없음.
- [ ] 후보 0건을 예외로 던지지 않음. DB 예외를 잡지 않음.
- [ ] 로그에 동반자·취향·세션 ID·좌표·장소 이름·테마 ID 값 없음.
- [ ] `LODGING` 후보 없음. `stayMin=null`.
- [ ] 하위 패키지 없음, 파일 9개, 커버리지 80% 이상.
