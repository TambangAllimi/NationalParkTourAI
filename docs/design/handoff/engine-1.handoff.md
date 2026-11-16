# Handoff Spec: engine-1 (Journey Engine 1차 — 순서·시각·귀가 마감)

- **슬라이스:** `engine-1` (TODO-01 4.9절) / **작성일:** 2026-10-08 / **작성:** Architect (S1 DESIGN)
- **근거 문서:** TODO-01 2장(D1~D3)·3장·4.9절·4.11절(범위 밖 확인), `ports.handoff.md` 2.3·2.4·2.5·7.3·7.4(계약, 수정 금지), CSD v3 8.5·10.2(Step D 표)·10.5(`StayTimeProperties`), DB v5 `journey`·`journey_item` 주석(estimated 의미), 현재 코드(`pipeline/{dto,port,fake}`, `common/enums/PlaceCategory`, `common/dto/GeoPointDto`, `server/build.gradle` jacoco 블록, `auth/security/JwtProperties` 설정 패턴)
- **충돌 우선순위:** v6 결정(TODO-01 2장) > 오케스트레이터 확정안 > 최신 문서 > 이전 문서. 충돌 처리는 7.2.
- **범위:** `com.npjourney.pipeline.engine` 의 순수 계산 클래스와 체류시간 설정 바인딩. DB·Flyway·엔티티·컨트롤러·HTTP API·`application.yml` 수정·포트/DTO 수정 **없음**.
- **범위 밖(engine-2, 4.11):** `staminaLevel` 체력 상한, 식사시간대, `restMin` 휴식 슬롯, 체류 축소. **범위 밖(replan, 6주차):** `lockedItems` 처리, `returnPoint ≠ origin` 행렬.

---

## 1. 도메인 용어집

- **엔진(JourneyEngine):** `PlanInputDto` + `TravelTimeMatrix` → `TimelineDto` 를 계산하는 순수 함수형 컴포넌트(Step D). 포트를 호출하지 않는다(예외: `RatingWeightProvider`).
- **가중 점수(weightedScore):** `candidate.score() × ratingWeightProvider.weightOf(placeType, placeRefId)`. 엔진이 **한 번만** 곱한다(ports 2.4 #2). 음수·NaN·무한대는 0.0 으로 정규화(2.6 (d)).
- **카테고리 순서(CATEGORY_ORDER):** `TRAIL → FOOD → SIGHTSEEING → EXPERIENCE → COMMERCIAL → LODGING`. `PlaceCategory` enum 선언 순서(`…EXPERIENCE, LODGING, COMMERCIAL`)와 **다르므로** `ordinal()`/`compareTo` 를 쓰지 않고 명시적 상수 목록을 쓴다.
- **카테고리 순위(CategoryRanking):** 한 카테고리의 후보를 가중 점수 내림차순으로 **안정 정렬**한 목록. 동점은 입력 순서.
- **최근접 풀(NEAREST_POOL_SIZE = 3):** 카테고리 순위 상위 3곳. 이 안에서만 직전 위치로부터 이동시간이 가장 짧은 곳을 고른다.
- **방문 목록(visits):** 선택된 장소 목록(`List<PlaceCandidateDto>`). 카테고리당 최대 1곳이며 `CATEGORY_ORDER` 순서다. i번째 방문은 i번째 `CategoryRanking` 에 속한다.
- **구간(leg):** `TravelTimeMatrix` 의 `from→to`. 출발 구간 = `origin→첫 장소`, 귀가 구간 = `마지막 장소→returnPoint`.
- **귀가 마감(endTime):** 귀가 도착 마감. `returnArrival <= endTime` 이면 만족(같으면 허용).
- **교체(replace):** 마감 초과 시 **마지막 방문**을 같은 카테고리의 아직 시도하지 않은 후보 중 순위가 가장 높은 후보로 바꾸는 것.
- **제거(drop):** 마지막 카테고리의 후보를 모두 시도해도 초과하면 마지막 방문을 빼는 것.
- **빈 타임라인:** `slots=[]`, `departure=startTime`, `returnArrival=startTime`, `originTravelMin=null`, `returnTravelMin=null`, 두 estimated=false.
- **estimated:** 구간 이동시간이 지도 API 값이 아니라 근사치라는 표시. 엔진은 행렬 값을 **그대로** 옮긴다.

---

## 2. API (클래스·시그니처) — HTTP API 없음

이 슬라이스에는 HTTP 엔드포인트가 없다. "API" 는 `pipeline.engine` 의 공개 시그니처와 내부 계산 규약이다. 호출자는 후속 `orchestration`(JRN-01), 이후 `edit`(EDT-01/02), `replan`(EDT-06) 슬라이스다.

### 2.1 진입점 시그니처 (확정)

```java
public final class JourneyEngine {
    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy);
    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix);
}
```

**`plan(PlanInputDto, TravelTimeMatrix)` 로 확정한 근거:**
1. 행렬은 호출마다 다른 **데이터**다(Step C 가 이번 후보로 만든다). 생성자 주입이나 setter 는 엔진을 상태 있는 객체로 만들고 싱글턴 빈에서 동시성 문제를 만든다.
2. `PlanInputDto` 에 행렬 필드를 추가하면 ports 계약 변경이다(금지). 두 번째 인자로 받으면 계약을 유지한다.
3. 순수 JUnit 에서 행렬을 직접 만들어 넣을 수 있어 기대 순서·시각을 정확한 숫자로 검증할 수 있다.
4. CSD 10.2·TODO-01 4.9 의 `plan(PlanInputDto)` 와 다르다. 이 차이는 7.2 #1 에 기록했다(문서 갱신 대상, 계약 변경 아님).

### 2.2 클래스별 책임·시그니처 표 (패키지 `com.npjourney.pipeline.engine`, 하위 패키지 없음)

| 클래스 | 종류·가시성 | Spring | 시그니처 | 책임 |
|---|---|---|---|---|
| `StayTimeProperties` | `public record` | `@ConfigurationProperties("app.engine.stay-time")` | `StayTimeProperties(Map<PlaceCategory, Integer> defaultMinutes, Map<PlaceCategory, Integer> minimumMinutes)`, `public static StayTimeProperties defaults()` | 카테고리별 기본·최소 체류(분). compact 생성자가 코드 기본값(2.5)과 **키 단위로 병합**하고, 6개 카테고리 키를 모두 가진 불변 맵을 만든다(`EnumMap` 으로 병합 → `Map.copyOf`). 검증 실패 시 `IllegalArgumentException`(기동 실패, 2.5) |
| `JourneyEngineConfig` | `public class` | `@Configuration @EnableConfigurationProperties(StayTimeProperties.class)` | 본문 없음 | `StayTimeProperties` 바인딩 활성화. **`JourneyEngine` 빈은 만들지 않는다**(2.7) |
| `StayTimePolicy` | `public final class` | `@Component` | `public StayTimePolicy(StayTimeProperties properties)`, `public int stayMinOf(PlaceCandidateDto candidate)`, `public int minimumStayMinOf(PlaceCategory category)` | 체류시간 결정(2.5). `minimumStayMinOf` 는 engine-1 계산에는 쓰지 않으며 engine-2(체류 축소)용으로 노출한다 |
| `ScoredCandidate` | package-private `record` | - | `ScoredCandidate(PlaceCandidateDto candidate, double weightedScore)` | 가중 점수를 붙인 후보. `candidate` 필수(NPE) |
| `CategoryRanking` | package-private `record` | - | `CategoryRanking(PlaceCategory category, List<PlaceCandidateDto> ranked)` | 한 카테고리의 순위 목록. `ranked` 는 `List.copyOf`, 비어 있지 않음(엔진 내부 불변식) |
| `JourneySequencer` | package-private `final class` | 없음 | `static final List<PlaceCategory> CATEGORY_ORDER`, `static final int NEAREST_POOL_SIZE = 3`, `List<CategoryRanking> rank(List<ScoredCandidate> scored)`, `List<PlaceCandidateDto> select(GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix)` | `rank`: 후보가 있는 카테고리만 `CATEGORY_ORDER` 순서로, 각 카테고리 안은 가중 점수 내림차순 안정 정렬. `select`: 카테고리마다 1곳 그리디 선택(2.3) |
| `TimeslotAssigner` | package-private `final class` | 없음 | `TimeslotAssigner(StayTimePolicy stayTimePolicy)`, `TimelineDto assign(PlanInputDto input, List<PlaceCandidateDto> visits, TravelTimeMatrix matrix)` | 방문 목록에 시각을 배정해 `TimelineDto` 를 만든다(2.4). 방문이 비면 빈 타임라인 |
| `ConstraintValidator` | package-private `final class` | 없음 | `boolean meetsReturnDeadline(TimelineDto timeline, OffsetDateTime endTime)` | `!timeline.returnArrival().isAfter(endTime)`. 1차는 귀가 마감만 |
| `LegLookup` | package-private `final class`(정적 메서드만) | 없음 | `static RouteResultDto require(TravelTimeMatrix matrix, GeoPointDto from, GeoPointDto to, String fromLabel, String toLabel)` | 구간 조회. 없으면 `IllegalStateException`(2.6). `JourneySequencer`·`TimeslotAssigner` 가 공유(DRY) |
| `JourneyEngine` | `public final class` | **없음**(2.7) | 2.1 | 가중 점수 계산 → `rank` → `select` → `assign` → 마감 검증·교체·제거 루프(2.3) |

- 엔진 내부 클래스(`ScoredCandidate`·`CategoryRanking`·`JourneySequencer`·`TimeslotAssigner`·`ConstraintValidator`·`LegLookup`)는 package-private 로 둔다. 테스트는 같은 패키지(`src/test/java/com/npjourney/pipeline/engine`)에서 접근한다.
- 엔진 내부 record 는 **`engine` 패키지 바로 아래**에 둔다. `engine/dto/` 같은 하위 패키지를 만들면 jacoco 의 `**/dto/**` 제외 패턴에 걸려 커버리지 측정에서 빠진다(8.3).
- `JourneyEngine` 은 생성자에서 `new JourneySequencer()`, `new TimeslotAssigner(stayTimePolicy)`, `new ConstraintValidator()` 를 만든다. 상태 없는 내부 협력 객체라 빈으로 등록하지 않는다(교체 지점이 필요해지면 그때 바꾼다, YAGNI).
- 엔진은 `RatingWeightProvider` 외 어떤 포트도 import 하지 않는다. `pipeline.fake` 도 import 하지 않는다.

### 2.3 순서·선택 알고리즘 (모호점 (a)(b)(c) 확정)

`plan(input, matrix)`:

1. `Objects.requireNonNull(input)`, `Objects.requireNonNull(matrix)`.
2. **가중 점수:** 입력 순서대로 각 후보에 `weightOf(placeType, placeRefId)` 를 **정확히 1회** 호출하고 `ScoredCandidate(c, sanitize(c.score() × w))` 를 만든다.
3. **순위(`rank`):** `CATEGORY_ORDER` 를 돌며 해당 카테고리 후보를 입력 순서로 모아, `weightedScore` 내림차순 **안정 정렬**(`List.sort` + `Comparator.comparingDouble(ScoredCandidate::weightedScore).reversed()`). 후보 없는 카테고리는 건너뛴다.
4. **선택(`select`) — 카테고리당 1곳 (a):** `current = origin`. 각 `CategoryRanking` 에 대해 `ranked` 상위 `min(3, size)` 곳 중 `LegLookup.require(matrix, current, c.point())` 의 `durationMin` 이 가장 작은 곳을 고른다. **동률이면 순위가 앞선 곳.** 고른 곳의 좌표가 다음 `current` 가 된다.
   - 최근접 기준은 **이동시간(`RouteResultDto.durationMin`)** 이다(b). 거리(`distanceM`)·좌표 직접 계산은 쓰지 않는다(이동시간은 행렬에서만).
   - "상위 후보를 먼저 고려" = 풀 밖(4위 이하)은 아무리 가까워도 고르지 않는다. "그리디 최근접" = 풀 안에서는 점수보다 이동시간이 우선한다. 둘 다 6.1 AC 로 관찰 가능하다.
5. **시각 배정(`assign`):** 2.4.
6. **마감 검증·수정 루프 (c):**
   ```
   pos = visits.size() - 1;  tried(pos) = { 현재 visits[pos] }
   반복:
     timeline = assign(input, visits, matrix)
     visits 가 비었거나 meetsReturnDeadline(timeline, endTime) → timeline 반환
     next = rankings[pos].ranked 중 tried(pos)에 없는 첫 후보(순위 순)
     next 있음  → visits[pos] = next (새 목록), tried(pos) 에 추가
     next 없음  → visits 에서 마지막 제거, pos--, tried(pos) = { visits[pos] } (pos >= 0 일 때)
   ```
   - **교체 대상은 항상 마지막 방문**이다(초과를 "유발한" 장소를 찾지 않는다). 교체 후보는 최근접이 아니라 **순위 순**이다("다음 순위 후보").
   - 교체 후보는 풀(상위 3)에 제한되지 않고 그 카테고리 전체를 순위 순으로 시도한다.
   - 앞쪽 방문은 교체·재선택하지 않는다(순서·선택 고정). 제거된 방문 뒤로는 다시 붙이지 않는다.
   - 종료성: 매 반복은 시도 집합을 1 늘리거나 방문을 1 줄이므로 최대 `후보 수 + 카테고리 수` 회 안에 끝난다.
   - 방문이 모두 제거되면 빈 타임라인을 반환한다(빈 타임라인은 마감 검사 대상이 아님 — `endTime <= startTime` 같은 잘못된 입력에서도 예외 없이 빈 결과).
7. 결과는 새 `TimelineDto` 다. 입력 객체·목록을 변경하지 않는다(불변 목록이므로 변경 시도 자체가 불가).

### 2.4 시각 배정 규칙 (`TimeslotAssigner.assign`)

방문이 n(≥1)개일 때(`v1..vn`, `p_i = vi.point()`, `R = input.returnPoint()`):

| 값 | 계산 |
|---|---|
| `departure` | `input.startTime()` |
| `originTravelMin` / `originTravelEstimated` | `leg(origin → p1)` 의 `durationMin` / `estimated` |
| `slot_i.arrival` | i=1: `startTime + leg(origin→p1)`, i>1: `slot_{i-1}.departure + leg(p_{i-1}→p_i)` |
| `slot_i.departure` | `slot_i.arrival + stayMinOf(vi)` |
| `slot_i.travelToNextMin` / `travelEstimated` | i<n: `leg(p_i→p_{i+1})` 의 `durationMin` / `estimated`. **i=n: `null` / `false`**(DB `journey_item.travel_estimated` 는 "다음 장소까지" 의미이고 귀가 구간은 `journey.return_*`) |
| `returnTravelMin` / `returnTravelEstimated` | `leg(p_n → R)` 의 `durationMin` / `estimated` |
| `returnArrival` | `slot_n.departure + returnTravelMin` |

- 시각 연산은 `OffsetDateTime.plusMinutes` 만 쓴다 → **입력 `startTime` 의 오프셋이 모든 출력 시각에 그대로 유지**된다. `endTime` 비교는 `isAfter`(순간 비교)이므로 `endTime` 오프셋이 달라도 올바르다. `ZoneId`·`Clock`·`now()` 는 쓰지 않는다.
- 방문 0개: 빈 타임라인(1장 용어집).

**TimelineSlotDto 필드 매핑 (e)**

| 슬롯 필드 | 값 |
|---|---|
| `seqNo` | 1부터 연속(제거·교체 후에도 다시 1..n) |
| `placeType`, `placeRefId`, `category`, `point`, `source`, `sourceUrl` | 후보 값 그대로(`source`·`sourceUrl` null 허용 그대로) |
| `placeName` | `candidate.name()` |
| `arrival`, `departure` | 위 표 |
| `stayMin` | `StayTimePolicy.stayMinOf(candidate)` |
| `travelToNextMin`, `travelEstimated` | 위 표 |

### 2.5 체류시간 정책 (`StayTimePolicy`, `StayTimeProperties`)

`stayMinOf(candidate)` 우선순위(첫 번째로 유효한 값):
1. `candidate.stayMin()` — non-null 이고 `>= 0`
2. `candidate.durationMin()` — non-null 이고 `>= 0` (코스만 값이 있다는 ports 2.3 규약. 타입 분기 없이 값 유무로 판단)
3. `defaultMinutes.get(candidate.category())`

- 음수 값은 잘못된 외부 데이터로 보고 **무시하고 다음 단계로** 넘어간다(예외 없음). `0` 은 유효하다.
- 최소 체류(`minimumMinutes`)는 engine-1 결과에 **적용하지 않는다**(실제 코스 소요시간을 왜곡하지 않기 위해). engine-2 체류 축소의 하한으로 쓴다.

**코드 기본값 (팀 확정 대기, 7.3)**

| 카테고리 | defaultMinutes | minimumMinutes | 비고 |
|---|---|---|---|
| TRAIL | 120 | 60 | default 는 `durationMin` 이 없을 때의 폴백 |
| FOOD | 60 | 30 | CSD 10.5 예시값 |
| SIGHTSEEING | 60 | 30 | CSD 10.5 예시값 |
| EXPERIENCE | 90 | 60 | CSD 10.5 예시값 |
| COMMERCIAL | 40 | 20 | CSD 10.5 예시값 |
| LODGING | 0 | 0 | 오케스트레이터 지시 |

**`StayTimeProperties` 바인딩·검증**
- prefix `app.engine.stay-time`(기존 `app.jwt` 관례). 키: `app.engine.stay-time.default-minutes.{CATEGORY}`, `app.engine.stay-time.minimum-minutes.{CATEGORY}` (`{CATEGORY}` = enum 이름, 예 `FOOD`).
- 맵이 null(설정 없음)이면 코드 기본값 전체. 일부 키만 있으면 그 키만 덮어쓴다.
- `IllegalArgumentException`(기동 실패): 값이 null 또는 음수, 또는 어떤 카테고리에서 `minimum > default`. 메시지에 키 이름과 값을 담는다(비밀값 아님).
- 접근자 `defaultMinutes()`/`minimumMinutes()` 는 6개 키를 모두 가진 불변 맵을 돌려준다(수정 시 `UnsupportedOperationException`).

### 2.6 오류 규약 (모호점 (d) 포함)

| 상황 | 동작 | 이유 |
|---|---|---|
| `input` 또는 `matrix` null | `NullPointerException` | 호출자 버그(ports 2.1 관례) |
| 필요한 구간이 행렬에 없음(후보 있는데 `empty()` 행렬 포함) | `IllegalStateException`. 메시지 예: `"TravelTimeMatrix 구간 누락: 출발지 -> LOCAL_POI:900002"`. 라벨은 `출발지`/`귀가지`/`{placeType}:{placeRefId}` 이며 **좌표를 넣지 않는다**(출발지·귀가지는 사용자 위치일 수 있음) | ports 2.4 #4 행렬 완전성 위반 = 호출자·④ 버그. 사용자 입력 오류가 아니므로 `BusinessException` 이 아니다(→ `GlobalExceptionHandler` 가 500) |
| 가중 점수 0.0 | 후보에서 **제외하지 않음**. 순위 최하위 그룹(동점은 입력 순서) | 제외 여부는 AT-12 미정(ports 7.4 #2). 제외가 필요하면 ③ 검색 단계에서 한다 |
| 가중 점수가 음수·NaN·무한대 | `sanitize` 로 **0.0 처리**, 예외 없음 | 포트는 0 이상 유한값을 보장하지만, 가중치 오류 하나로 Journey 생성이 실패하지 않게 한다. NaN 비교로 정렬이 흔들리는 것도 막는다 |
| 후보 stayMin/durationMin 음수 | 무시하고 다음 단계(2.5) | 외부 데이터 불신 |
| `endTime <= startTime` 등 사용자 입력성 오류 | 엔진은 검증하지 않음 → 결과적으로 빈 타임라인 | ports 5번: 호출자(`JourneyOrchestrator`)가 `INVALID_REQUEST` 로 걸러야 한다 |
| `returnPoint ≠ origin` 이고 행렬에 `c→returnPoint` 없음 | `IllegalStateException`(위 규칙) | ports 7.4 #1 미결. engine-1 은 최초 생성(`returnPoint = origin`)만 지원 |

### 2.7 빈 등록 결정

- 등록: `JourneyEngineConfig`(설정 바인딩), `StayTimePolicy`(`@Component`). 둘 다 포트에 의존하지 않으므로 기존 컨텍스트 테스트에 영향이 없다.
- **`JourneyEngine` 에는 `@Component` 를 붙이지 않는다.** 이유: `RatingWeightProvider` 의 빈은 현재 `fake` 프로필에만 있다(ports 2.6). 엔진을 빈으로 등록하면 `fake` 없이 기동하는 기존 `@SpringBootTest`(`NationalParkTourAiApplicationTests`, `auth/integration/AuthIntegrationTestSupport`)가 `NoSuchBeanDefinitionException` 으로 깨진다. 이 테스트들은 이 슬라이스의 수정 허용 경로 밖이다.
- 첫 소비자인 `orchestration` 슬라이스(4.10)가 자기 패키지 설정에서 `@Bean JourneyEngine journeyEngine(RatingWeightProvider p, StayTimePolicy s) { return new JourneyEngine(p, s); }` 로 등록하고, 같은 시점에 컨텍스트 테스트에 `@ActiveProfiles("fake")` 를 붙인다(통합 요청 8.5 #2). 이는 ports 2.6 의 "포트를 주입받는 후속 슬라이스의 `@SpringBootTest` 는 `@ActiveProfiles("fake")`" 규칙을 따르는 것이다.

---

## 3. ERD / 스키마

해당 없음. 테이블·Flyway·엔티티를 만들거나 바꾸지 않는다. 출력 의미는 기존 `journey.origin_travel_*`·`return_travel_*`, `journey_item.travel_time_to_next_min`·`travel_estimated` 주석(db_schema_v5)과 맞췄다(2.4).

## 4. Repository 요구사항

해당 없음(Repository 사용 없음). 성능 요구만 적는다.

- 후보 수 N ≤ 30(ports 7.3). `weightOf` 호출은 `plan()` 1회당 정확히 N번(캐시는 ③ 책임).
- 계산량: 선택 O(카테고리 수 × 3), 수정 루프 최대 N + 6회 × `assign` O(방문 수 ≤ 6). 행렬 조회는 `Map` 조회 O(1). 별도 최적화 불필요.

## 5. 보안 / 입력 검증

- **인증·인가:** 해당 없음. 엔진은 컨트롤러가 401·403 검사를 끝낸 뒤 서비스 계층에서만 호출되며, 사용자 식별 정보를 받지 않는다.
- **입력 검증 경계:**
  - 사용자 입력성 검증(`endTime > startTime`, 후보 0건 처리, 필수값 기본값)은 호출자(`JourneyOrchestrator`) 몫이다. 엔진은 `BusinessException` 을 던지지 않는다.
  - 구조 불변식(필수 필드 non-null, 컬렉션 불변)은 `pipeline.dto` 생성자가 이미 보장한다. 엔진은 다시 검사하지 않는다(`input`·`matrix` null 만 확인).
  - 외부 데이터(③ 점수·가중치, ④ 이동시간, 후보 체류값)는 2.6 규칙으로 방어한다(정규화·무시·`IllegalStateException`).
- **민감 정보:** 출발지·귀가지 좌표는 사용자 위치일 수 있으므로 예외 메시지·로그에 남기지 않는다. 엔진은 로그를 남기지 않는다(필요하면 호출자가 남긴다).
- **결정론(AT-02) 규칙 — 금지 목록:**
  - `HashMap`·`HashSet` 사용 금지(순회 순서 비결정. 조회 전용이라도 이 패키지에서는 쓰지 않는다 — `List`, `EnumMap`, `boolean[]` 로 충분). `Collectors.groupingBy`(기본 `HashMap`) 금지.
  - `parallelStream`, `Random`, `UUID.randomUUID`, `OffsetDateTime.now()`/`Clock`/`System.currentTimeMillis` 금지.
  - 정렬은 안정 정렬(`List.sort`/`Stream.sorted`)만. 동점 처리를 비교자에 숨기지 않는다(입력 순서 유지가 규칙).
  - `TravelTimeMatrix.legs()` 를 순회하지 않는다(`Map.copyOf` 순서 비결정). `get` 조회만.
- **의존 경계:** `pipeline.engine` 은 `jakarta.persistence`, `org.springframework.data`, `*.entity.*`, `common.embeddable`, `pipeline.fake` 를 import 하지 않는다. Spring import 는 `StayTimeProperties`(`org.springframework.boot.context.properties`), `JourneyEngineConfig`(`context.annotation`, `boot.context.properties`), `StayTimePolicy`(`stereotype`) 3개 파일에만 허용한다. 포트 import 는 `JourneyEngine` 의 `RatingWeightProvider` 하나뿐이다.

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). **AC-P7 만 `ApplicationContextRunner`, 나머지는 Spring 없는 순수 JUnit.** 엔진 생성: `new JourneyEngine(weights, new StayTimePolicy(StayTimeProperties.defaults()))`.

### 6.0 공통 픽스처

테스트 지원 클래스 `EngineFixtures`(테스트 소스, 8.2)에 둔다.

- `O = new GeoPointDto(35.0, 127.0)`(출발지=귀가지), `START = 2026-10-10T09:00+09:00`, 기본 `END = 2026-10-10T18:00+09:00`, transport `PRIVATE_CAR`, walkLevel 아무 값, `returnPoint=null`(→ O), `lockedItems=null`.
- 후보(좌표는 모두 서로 다르게, 예 `DtoFixtures.pointOf(id)`):
  - `T1` = `PARK_COURSE` 1, TRAIL, `stayMin=null`, `durationMin=90`, score 0.9
  - `F1` = `LOCAL_POI` 11, FOOD, `stayMin=60`, score 0.8 / 필요 시 `F2`(12)·`F3`(13)·`F4`(14)
  - `S1` = `LOCAL_POI` 21, SIGHTSEEING, `stayMin=null`(→ 기본 60), score 0.7 / 필요 시 `S2`(22)·`S3`(23)·`S4`(24)
- **행렬 빌더:** `uniformMatrix(origin, candidates, minutes, estimated)` = `origin→c`, `c→origin`, `ci→cj(i≠j)` 를 모두 같은 값으로 채운 완전 행렬. 개별 구간은 `TravelTimeMatrix.with(...)` 로 덮어쓴다. 기본은 `uniform 10분, estimated=false`.
- **가중치 스텁:** `Map<Long, Double>` 기반(없으면 1.0) + 호출 기록 리스트. 또는 `FakeRatingWeightProvider`(항상 1.0).
- **기준 시나리오 B0:** 입력 순서 `[S1, F1, T1]`, uniform 10분, END 18:00. 기대 결과:

| seq | 장소 | arrival | departure | stayMin | travelToNextMin |
|---|---|---|---|---|---|
| 1 | T1 | 09:10 | 10:40 | 90 | 10 |
| 2 | F1 | 10:50 | 11:50 | 60 | 10 |
| 3 | S1 | 12:00 | 13:00 | 60 | null |

`departure=09:00`, `originTravelMin=10`, `returnTravelMin=10`, `returnArrival=13:10`(모두 +09:00).

- ports 의 `FakeCandidateSearch`(+`SessionConditionFixtures`)·`FakeTravelTimeService`·`FakeRatingWeightProvider` 는 테스트에서 `new` 로 만들어 **픽스처로 써도 된다**(AC-R2). 단, 정확한 시각 기대값이 필요한 AC 는 손으로 만든 행렬을 쓴다(Fake 행렬은 Haversine 근사라 숫자를 손으로 맞추기 어렵다).

### 6.1 순서·선택 — JourneySequencer / JourneyEngine

- **여행자로서, 나는 탐방 → 식사 → 관광 순으로 자연스러운 하루 동선을 받고 싶다. 그 이유는 체력과 식사 시점에 맞춰 움직이기 위해서다.**
  - **AC-S1(정상, 카테고리 순서):** Given 입력 순서 `[L1(LODGING), C1(COMMERCIAL), E1(EXPERIENCE), S1, F1, T1]`, uniform 10분, END 23:59. When `plan`. Then 슬롯 카테고리가 `TRAIL, FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL, LODGING` 순서, seqNo 1..6.
  - **AC-S2(정상, 카테고리당 1곳·없는 카테고리 생략):** Given `[T1, F1, F2, S1]`(EXPERIENCE·COMMERCIAL·LODGING 없음). Then 슬롯 3개, FOOD 슬롯은 정확히 1개.
  - **AC-S3(정상, 그리디 최근접):** Given `[T1, F1(0.9), F2(0.8), F3(0.7)]`, uniform 10분에 `T1→F1=30, T1→F2=20, T1→F3=5`. Then FOOD 슬롯은 `F3`(점수 3위지만 풀 안 최근접).
  - **AC-S4(엣지, 상위 후보 먼저 = 풀 상한 3):** Given AC-S3 + `F4(0.6)`, `T1→F4=1`. Then FOOD 슬롯은 `F3`(F4 는 4위라 풀 밖).
  - **AC-S5(정상, 직전 위치 기준):** Given `[T1, F2(0.8), F3(0.7)]`, `O→F3=1`, `T1→F2=2`, `T1→F3=30`. Then FOOD 슬롯은 `F2`(출발지가 아니라 직전 장소 T1 기준). 그리고 첫 카테고리는 출발지 기준: Given `[T1(0.9), T2(0.8)]`(T2=`PARK_COURSE` 2, TRAIL, durationMin 60), `O→T1=20`, `O→T2=5` → 첫 슬롯 `T2`.
  - **AC-S6(엣지, 동률 처리):** (i) 이동시간 동률 → 순위 앞선 후보: `F1(0.9)`, `F2(0.8)` 같은 이동시간 → `F1`. (ii) 가중 점수 동점 → 입력 순서: 입력 `[T1, F2(0.8), F1(0.8)]`, 같은 이동시간 → `F2`. (iii) (ii) 의 입력 순서를 `[T1, F1, F2]` 로 바꾸면 `F1`.
  - **AC-S7(엣지, CATEGORY_ORDER 완전성):** `JourneySequencer.CATEGORY_ORDER` 는 `PlaceCategory.values()` 의 모든 값을 정확히 한 번씩 담고, 순서는 `TRAIL, FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL, LODGING`(enum 값이 추가되면 이 테스트가 깨져 누락을 알린다).
  - **AC-S8(정상, `rank` 직접):** `rank` 결과는 후보가 있는 카테고리만 `CATEGORY_ORDER` 순서로 담고, 각 `ranked` 는 가중 점수 내림차순(동점은 입력 순서). 입력이 빈 목록이면 빈 목록.
- **재방문 사용자로서, 나는 높게 평가한 장소가 우선 추천되길 원한다. 그 이유는 지난 평점이 다음 일정에 반영되어야 하기 때문이다.**
  - **AC-W1(정상, 가중치로 순서 변화):** Given `[T1, F1(score 0.5), F2(score 0.4)]`, `T1→F1 = T1→F2 = 10`. (i) `FakeRatingWeightProvider` → `F1`. (ii) 스텁 `F2→1.5` → `F2`(0.6 > 0.5).
  - **AC-W2(정상, 한 번만 곱함):** 같은 Given, 스텁 `F2→1.2`. Then `F1`(0.48 < 0.5. 가중치를 두 번 곱하면 0.576 으로 F2 가 된다).
  - **AC-W3(정상, 호출 횟수):** 후보 N개 입력 → `weightOf` 호출 정확히 N회, 각 후보의 `(placeType, placeRefId)` 로 1회씩(입력 순서). 후보 0개 → 0회.
  - **AC-W4(엣지, 0점 유지):** Given FOOD 후보가 `F1` 하나이고 score 0.0(또는 스텁 가중치 0.0). Then FOOD 슬롯에 `F1` 이 있다(제외하지 않음).
  - **AC-W5(엣지, 비정상 가중치):** 스텁이 `F1→-1.0`, `F2→Double.NaN`, `F3→1.0`(score 모두 0.5, 같은 이동시간), 입력 `[T1, F1, F2, F3]`. Then 예외 없음, FOOD 슬롯은 `F3`. `rank` 의 FOOD 순서는 `[F3, F1, F2]`(F1·F2 는 0.0 동점이라 입력 순서).

### 6.2 시각 배정 — TimeslotAssigner / JourneyEngine

- **여행자로서, 나는 각 장소의 도착·출발 시각과 귀가 시각을 알고 싶다. 그 이유는 하루 일정을 실제로 따라가기 위해서다.**
  - **AC-T1(정상, B0 시각):** B0 의 표 그대로. `departure == START`, `originTravelMin == 10`, `returnTravelMin == 10`, `returnArrival == 13:10+09:00`, 마지막 슬롯 `travelToNextMin == null`.
  - **AC-T2(정상, 연쇄 규칙):** 모든 슬롯에서 `departure == arrival + stayMin`, i>1 에서 `arrival_i == departure_{i-1} + travelToNextMin_{i-1}`, `returnArrival == 마지막 departure + returnTravelMin`.
  - **AC-T3(정상, 필드 매핑):** 각 슬롯의 `placeType, placeRefId, category, point, source, sourceUrl` 이 후보와 같고 `placeName == candidate.name()`. `source=null`, `sourceUrl=null` 후보도 그대로 null.
  - **AC-T4(정상, 오프셋 유지):** (i) START `+09:00` → 모든 slot `arrival/departure`, `departure`, `returnArrival` 의 `getOffset() == +09:00`. (ii) 같은 순간을 `Z`(00:00Z) 로 주면 모든 출력 오프셋이 `Z` 이고, 각 시각은 (i) 과 `isEqual`.
  - **AC-T5(엣지, 0분):** LODGING 후보(`stayMin=null` → 0)와 0분 구간 → `arrival == departure`, 예외 없음.
  - **AC-T6(엣지, assign 직접):** `assign(input, List.of(), matrix)` → 빈 타임라인(6.5 AC-E1 과 같은 값).

### 6.3 estimated 전달

- **여행자로서, 나는 어떤 이동시간이 근사치인지 알고 싶다. 그 이유는 근사 구간(점선)을 보고 여유 시간을 두기 위해서다.**
  - **AC-ES1(정상):** B0 에서 `O→T1`=true, `T1→F1`=false, `F1→S1`=true, `S1→O`=true 로 덮어쓴다(분은 그대로). Then `originTravelEstimated=true`, slot1 `travelEstimated=false`, slot2 `true`, slot3(마지막) `false` 이고 `travelToNextMin=null`, `returnTravelEstimated=true`.
  - **AC-ES2(정상):** 모든 구간 estimated=false → 출력의 모든 estimated 가 false.

### 6.4 귀가 마감 — ConstraintValidator / 교체·제거

- **여행자로서, 나는 정해 둔 시각까지 집에 돌아오는 일정을 받고 싶다. 그 이유는 귀가 마감을 넘기는 일정은 실제로 쓸 수 없기 때문이다.**
  - **AC-D1(엣지, 같으면 허용):** B0 + END 13:10. Then B0 결과와 동일(3슬롯, `returnArrival == END`).
  - **AC-D2(정상, 다음 순위 후보로 교체):** B0 + `S2`(score 0.6, stayMin null), `S2→O=2`, END 13:05. Then 슬롯 `[T1, F1, S2]`, S2 `arrival 12:00`, `departure 13:00`, `returnTravelMin=2`, `returnArrival=13:02`.
  - **AC-D3(정상, 교체는 순위 순):** B0 + `S2(0.6), S3(0.5), S4(0.4)`, `S2→O=8`, `S3→O=3`, `S4→O=1`, END 13:05. Then 마지막 슬롯은 `S3`(S2 는 13:08 로 초과, S3 이 처음으로 만족. S4 가 더 가까워도 순위가 낮아 시도 전).
  - **AC-D4(정상, 마지막 장소 제거):** B0(SIGHTSEEING 은 S1 뿐) + END 12:30. Then 슬롯 `[T1, F1]`, F1 `travelToNextMin=null`, `travelEstimated=false`, `returnTravelMin=10`(F1→O), `returnArrival=12:00`.
  - **AC-D5(정상, 반복: 제거 후 새 마지막 장소 교체):** B0 + `F2`(score 0.5, `stayMin=30`), END 11:30. Then 슬롯 `[T1, F2]`, `returnArrival=11:30`(S1 제거 → F1 경로 12:00 초과 → F2 교체 10:50~11:20, 귀가 11:30 == END 허용).
  - **AC-D6(정상, 반복: 카테고리 소진 후 다시 제거):** AC-D5 와 같은 Given, END 11:00. Then 슬롯 `[T1]`, `returnArrival=10:50`.
  - **AC-D7(엣지, 모두 제거):** B0 + END = START(09:00). Then 빈 타임라인(`slots=[]`, `departure=returnArrival=09:00+09:00`, `originTravelMin=null`, `returnTravelMin=null`, 두 estimated=false), 예외 없음. END < START 도 같은 결과.
  - **AC-D8(정상, 앞쪽 고정):** AC-D2·D4·D6 에서 남은 슬롯의 앞부분 순서·장소는 마감이 넉넉할 때(B0)의 앞부분과 같다(교체·제거는 마지막 위치에서만).
  - **AC-D9(`meetsReturnDeadline` 직접):** `returnArrival` 이 END 보다 1분 앞 → true, 같음 → true, 1분 뒤 → false. 오프셋이 다른 같은 순간(`13:10+09:00` vs `04:10Z`) → true.

### 6.5 빈 후보

- **오케스트레이터로서, 나는 후보가 없을 때도 엔진이 예외 없이 빈 결과를 주길 원한다. 그 이유는 방어적으로 호출해도 흐름이 깨지지 않게 하기 위해서다.**
  - **AC-E1(엣지):** `candidates=[]`, `TravelTimeMatrix.empty()`. Then `slots=[]`, `departure=START`, `returnArrival=START`, `originTravelMin=null`, `returnTravelMin=null`, `originTravelEstimated=false`, `returnTravelEstimated=false`. `weightOf` 호출 0회.

### 6.6 결정론 (AT-02)

- **여행자로서, 나는 미리보기와 적용 결과가 같길 원한다. 그 이유는 확인한 일정과 저장된 일정이 달라지면 안 되기 때문이다.**
  - **AC-R1(정상):** 같은 `input`·`matrix` 로 `plan` 두 번 → `equals`. 서로 다른 인스턴스로 새로 만든 같은 값의 입력·행렬, 새 엔진 인스턴스 → `equals`. AC-S1·D2·D5 Given 에서 각각 확인.
  - **AC-R2(정상, Fake 픽스처):** `FakeCandidateSearch`(NAEJANGSAN) 후보 + `FakeTravelTimeService.buildMatrix(O, 후보, PRIVATE_CAR)` + `FakeRatingWeightProvider`, START 09:00, END 20:00. Then 슬롯 카테고리 `TRAIL, FOOD, SIGHTSEEING`, stayMin `90, 60, 40`, 모든 estimated true(`originTravelEstimated`, 앞 두 슬롯 `travelEstimated`, `returnTravelEstimated`), 두 번 호출 `equals`.
  - **AC-R3(정상, 카테고리 간 입력 순서 무관):** 점수가 서로 다른 후보 목록을 카테고리 간에 섞은 두 순열(같은 카테고리 안 상대 순서는 유지) → 결과 `equals`.

### 6.7 계약 위반·입력 무시 항목

- **개발자로서, 나는 행렬이 불완전하면 즉시 실패를 보고 싶다. 그 이유는 잘못된 이동시간으로 조용히 일정이 만들어지는 것을 막기 위해서다.**
  - **AC-X1(에러):** 후보가 있는데 `TravelTimeMatrix.empty()` → `IllegalStateException`(`BusinessException` 아님).
  - **AC-X2(에러, 출발 구간 누락):** B0 행렬에서 `O→T1` 만 뺀 행렬(완전 행렬을 `Map` 으로 복사해 키 삭제 후 생성) → `IllegalStateException`, 메시지에 `출발지` 포함, **출발지 좌표 문자열(`"35.0"`, `"127.0"`)은 미포함**.
  - **AC-X3(에러, 귀가 구간 누락):** `S1→O` 만 뺀 행렬 → `IllegalStateException`, 메시지에 `귀가지` 포함.
  - **AC-X4(에러, returnPoint ≠ origin):** `returnPoint = (36.0, 128.0)`, 행렬은 origin 기준 완전 행렬 → `IllegalStateException`(ports 7.4 #1 한계 기록).
  - **AC-X5(에러):** `plan(null, m)`, `plan(input, null)` → `NullPointerException`.
- **엔진 개발자로서, 나는 1차 범위 밖 입력이 결과에 영향을 주지 않길 원한다. 그 이유는 engine-2·replan 에서 규칙을 추가할 때 회귀를 구분하기 위해서다.**
  - **AC-L1(정상):** B0 에 `lockedItems` 로 슬롯 1개를 넣어도 결과가 `lockedItems=[]` 일 때와 `equals`.
  - **AC-L2(정상):** B0 에서 `staminaLevel`·`restMin`·`companion`·`walkLevel`·`transport` 를 바꿔도 결과 `equals`.

### 6.8 체류시간 정책 — StayTimePolicy / StayTimeProperties

- **운영자로서, 나는 카테고리별 체류시간을 코드 수정 없이 설정으로 바꾸고 싶다. 그 이유는 팀 합의값이 정해지면 바로 반영하기 위해서다.**
  - **AC-P1(정상, stayMin 우선):** `PARK_COURSE`, `stayMin=45`, `durationMin=90` → 45. FOOD `stayMin=50` → 50.
  - **AC-P2(정상, durationMin):** `stayMin=null`, `durationMin=90` → 90.
  - **AC-P3(정상, 기본값):** 둘 다 null → 2.5 표의 default(카테고리 6개 모두: TRAIL 120, FOOD 60, SIGHTSEEING 60, EXPERIENCE 90, COMMERCIAL 40, LODGING 0).
  - **AC-P4(엣지, 음수 무시·0 유효):** `stayMin=-5, durationMin=70` → 70. `stayMin=-5, durationMin=-1` → 카테고리 기본값. `stayMin=0` → 0.
  - **AC-P5(정상, 최소값·부분 덮어쓰기):** `defaults()` 의 `minimumStayMinOf` 가 2.5 표와 같다. `new StayTimeProperties(Map.of(FOOD, 45), null)` → FOOD 기본 45, 나머지 기본값과 최소값은 코드 기본값. 접근자 맵은 6키, 수정 시 `UnsupportedOperationException`. 넘긴 원본 맵을 바꿔도 영향 없음.
  - **AC-P6(에러, 잘못된 설정):** 음수 값, `Map` 값 null(`HashMap` 에 `put(FOOD, null)`), `minimum > default`(예 `minimumMinutes FOOD=70` + 기본 60) → `IllegalArgumentException`, 메시지에 카테고리 이름 포함.
  - **AC-P7(정상·에러, 바인딩 — `ApplicationContextRunner`):** `withUserConfiguration(JourneyEngineConfig.class, StayTimePolicy.class)`. (i) 속성 없음 → `StayTimePolicy` 빈 1개, 기본값 적용. (ii) `app.engine.stay-time.default-minutes.FOOD=45` → FOOD 후보(stayMin·durationMin null)의 `stayMinOf == 45`. (iii) `app.engine.stay-time.default-minutes.FOOD=-1` → 컨텍스트 기동 실패(`hasFailed()`). DB·Docker 불필요.

### 6.9 의존 경계

- **설계자로서, 나는 엔진이 영속 계층·Fake·다른 포트에 묶이지 않길 원한다. 그 이유는 엔진을 순수 계산으로 유지해 빠르고 결정적인 단위 테스트를 하기 위해서다.**
  - **AC-G1:** `server/src/main/java/com/npjourney/pipeline/engine/**/*.java` 소스 텍스트에 `jakarta.persistence`, `org.springframework.data`, `.entity.`, `common.embeddable`, `pipeline.fake` import 가 없다.
  - **AC-G2:** `org.springframework` import 는 `StayTimeProperties.java`, `StayTimePolicy.java`, `JourneyEngineConfig.java` 에만 있다. `pipeline.port.` import 는 `JourneyEngine.java` 의 `RatingWeightProvider` 하나뿐이다.
  - **AC-G3:** engine 메인 소스에 `HashMap`, `HashSet`, `groupingBy`, `parallelStream`, `Random`, `now(` 문자열이 없다(5번 결정론 금지 목록).
  - **AC-G4:** `pipeline/engine` 아래에 하위 디렉터리가 없다(특히 `dto/` — jacoco 제외 회피, 8.3).

**AC 개수:** S 8 + W 5 + T 6 + ES 2 + D 9 + E 1 + R 3 + X 5 + L 2 + P 7 + G 4 = **52개**.

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- 프로젝트 내부: `pipeline/engine` 은 아직 없다. 재사용: `pipeline.dto`(`PlanInputDto`, `TimelineDto`, `TimelineSlotDto`, `PlaceCandidateDto`, `TravelTimeMatrix`, `RouteResultDto`), `pipeline.port.RatingWeightProvider`, `common.enums.PlaceCategory`, `common.dto.GeoPointDto`, 테스트 지원 `pipeline/support/{DtoFixtures, SessionConditionFixtures}`, Fake 3종. 설정 바인딩은 `auth/security/JwtProperties`(record + `@ConfigurationProperties("app.jwt")` + compact 생성자에서 `IllegalArgumentException`) + `JwtConfig`(`@EnableConfigurationProperties`) 패턴을 따른다. 모두 수정하지 않는다.
- 빌드: JDK 21, Spring Boot 4.1.1, JaCoCo 제외 `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`, LINE·BRANCH 80%. → `pipeline/engine/**` 는 측정 대상. 새 라이브러리 불필요(경로 최적화 라이브러리 미도입, 7.5 ADR 참고).
- 공식 문서·GitHub 검색: 수행하지 않았다(웹 접근 미사용, 설계 확정 슬라이스, 표준 JDK·Spring 기능만 사용). 따라서 다음은 **가정**이다: Boot 4.1.1 에서 record `@ConfigurationProperties` 생성자 바인딩이 동작하고, 속성이 없으면 null 인자로 생성되며, `Map<PlaceCategory, Integer>` 키가 `FOOD` 문자열에서 enum 으로 변환된다. AC-P7 이 S3/S4 에서 확인한다. 실패하면 키 타입을 `Map<String, Integer>` 로 바꾸고 compact 생성자에서 `PlaceCategory.valueOf` 로 변환한다(공개 시그니처 변경 → 이 문서 개정).
- 계획 문서(TODO-01)·카탈로그에서 지시 변경성 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 모호점 결정 요약 (오케스트레이터 (a)~(g))

| # | 모호점 | 결정 | 근거 |
|---|---|---|---|
| (a) | 몇 곳을 선택하는가 | **카테고리당 1곳**(입력에 있는 카테고리만). 가중 점수 내림차순 안정 정렬 상위 3곳(`NEAREST_POOL_SIZE`) 안에서 직전 위치로부터 이동시간 최소, 동률은 순위 앞. 교체 = 마지막 방문을 같은 카테고리의 미시도 후보 중 최상위로, 소진 시 제거, 반복 | 권장 기본안 채택. 더 단순한 안(카테고리 1위만 선택 / 카테고리 전체 최근접)은 각각 "그리디 최근접" / "상위 후보 먼저" 요구를 만족하지 못한다. 상수 3은 팀 조정 가능(설정화는 YAGNI) |
| (b) | 최근접 기준 | 이동시간 `durationMin` | "이동시간은 행렬에서만". 거리는 교통수단·도로를 반영하지 못함 |
| (c) | 교체 대상 | 항상 마지막 방문 | 가장 단순하고 결정적. 앞 구간 고정으로 사용자가 본 앞부분이 흔들리지 않음 |
| (d) | 가중 점수 0·음수·NaN | 0은 유지(제외 안 함), 음수·NaN·무한대는 0.0 으로 정규화, 예외 없음 | 2.6. AT-12(제외 vs 하향) 미정이라 엔진은 제외하지 않음 |
| (e) | 필드 매핑 | 2.4 표. 마지막 슬롯 `travelToNextMin=null`, `travelEstimated=false`. 빈 타임라인 값 확정(1장) | DB v5 주석(`travel_estimated` = 다음 장소까지, 기본 FALSE) |
| (f) | 클래스·시그니처 | 2.2 표. 내부 record `ScoredCandidate`, `CategoryRanking`; 보조 `LegLookup`; 설정 `JourneyEngineConfig` | 내부 클래스는 package-private, 엔진 패키지 바로 아래 |
| (g) | ADR-0040 | 기록 가치 있음. 초안 7.5 | 일정 품질·응답시간·결정론에 직결되는 핵심 알고리즘 선택 |

### 7.2 문서 간 충돌 해소 기록

1. **`plan` 시그니처:** CSD 10.2·TODO-01 4.9 `plan(PlanInputDto)` vs 오케스트레이터 권장 `plan(PlanInputDto, TravelTimeMatrix)` → 후자 채택(2.1). `pipeline.dto`·`pipeline.port` 계약은 바뀌지 않는다. CSD 10.2 문서 갱신 대상.
2. **카테고리 순서:** CSD 10.2 "탐방→식음→관광→숙박", TODO-01 4.9 "탐방→식음→관광→체험→숙박", ports 2.4 #1 "탐방→식음→관광→체험→숙박" 모두 상권(COMMERCIAL)이 없다. → 오케스트레이터 확정안 `…EXPERIENCE → COMMERCIAL → LODGING` 채택. **COMMERCIAL 을 숙박 바로 앞에 둔 것은 가정**(상권은 귀갓길 쇼핑 성격, 숙박은 하루의 끝). 팀 확인 필요(7.4 #2).
3. **RatingWeightProvider 반영 시점:** TODO-01 4.11(4주차 engine-2)에 "가중치 훅" 이 있으나 오케스트레이터가 engine-1 에 포함하도록 확정 → engine-1 에서 곱한다(Fake 1.0 이면 결과 영향 없음). 4.11 체크 항목은 engine-1 머지 시 함께 완료 처리 요청.
4. **ConstraintValidator 범위:** CSD 10.2 는 체력·식사·`GroupMeta` 검증까지 포함. v6 에서 `GroupMeta` 삭제(D2), 체력·식사는 engine-2(4.11) → engine-1 은 귀가 마감만.
5. **ports 7.3 "returnArrival 필수는 S4 진입 전 ②가 재확인":** 빈 결과의 `returnArrival = startTime` 으로 확정(DTO 계약 유지).
6. **체류시간 책임:** CSD 10.2 `PlaceCandidateMapper` 가 `StayTimePolicy` 로 채운다 vs ports 7.2 #7 "null 이면 엔진이 결정" → ports 를 따른다(엔진이 `stayMinOf` 로 결정, ③ 값이 있으면 우선).

### 7.3 채택한 가정

- 체류시간 값(2.5 표)은 **코드 기본값이며 팀 확정 대기**(TODO-01 5장 "체류시간·칩 코드·식사시간 창 값", ②① 10/12). TRAIL default 120·각 minimum 값은 CSD 에 없어 이 문서가 정한 임시값이다.
- 최소 체류는 engine-1 결과에 적용하지 않는다(engine-2 체류 축소의 하한).
- 하루 일정은 카테고리당 1곳(최대 6곳)이면 충분하다고 본다. 점심·저녁 두 끼처럼 같은 카테고리 2곳이 필요한 규칙은 engine-2 식사시간대 규칙에서 다룬다.
- LODGING 후보가 입력에 있으면 마지막 방문으로 넣는다(체류 0). 일정에 넣지 않아야 하면 ③ 검색이 후보로 내지 않는다.
- `NEAREST_POOL_SIZE = 3` 은 상수(설정값 아님). 조정이 필요해지면 `StayTimeProperties` 와 별개의 설정으로 분리한다.
- 같은 좌표의 두 후보는 행렬에서 같은 노드다(ports 2.3 한계). 엔진은 같은 좌표 구간도 행렬 값을 그대로 쓴다(특수 처리 없음).
- engine-1 은 `returnPoint = origin` 인 최초 생성만 지원한다(행렬 계약 한계, ports 7.4 #1).
- 프로퍼티 prefix 는 기존 관례(`app.jwt`)에 맞춰 `app.engine.stay-time`(오케스트레이터 예시 `npj.engine.stay-time` 대신). 키 이름 `default-minutes`, `minimum-minutes`.

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ②① 팀 | 체류시간 기본·최소값 확정 | 2.5 표 코드 기본값. 확정 시 `application.yml` 또는 코드 상수만 바꾼다 |
| 2 | ② 팀 | COMMERCIAL 위치(LODGING 앞) | 7.2 #2 |
| 3 | ②④ | `returnPoint ≠ origin` 행렬(재계획) | ports 7.4 #1 오버로드 합의 후 replan 슬라이스에서 처리. 지금은 `IllegalStateException`(AC-X4) |
| 4 | ②③ | AT-12 낮은 평점 "제외" 확정 시 | 엔진은 0.0 도 유지. 제외는 ③ 검색 단계 또는 별도 규칙으로(엔진 변경 시 이 문서 개정) |
| 5 | ② orchestration | `JourneyEngine` 빈 등록과 기존 `@SpringBootTest` 의 `@ActiveProfiles("fake")` | 2.7, 8.5 #2. 범위 변경은 아니므로 **정지 요청 없음** |
| 6 | ② orchestration | 후보 0건·`endTime <= startTime` 은 엔진 호출 전 걸러야 함 | 엔진은 빈 타임라인을 돌려줄 뿐 오류를 알리지 않는다 |

범위가 바뀌는 충돌(ports 계약 변경 필요)은 **발견하지 못했다. 정지 요청 없음.**

### 7.5 ADR-0040 초안 (파일은 오케스트레이터가 `docs/adr/0040-greedy-nearest-sequencing.md` 로 작성)

```markdown
# ADR-0040: Journey Engine 순서 결정은 카테고리 틀 + 상위 3곳 그리디 최근접으로 한다

**날짜**: 2026-10-08
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

Journey Engine(Step D)은 후보(N ≤ 30)와 이동시간 행렬로 하루 일정을 만든다. 일정 생성 전체가 10초 안에 끝나야 하고(TODO-01 4주차), 미리보기와 적용이 같아야 하며(AT-02 결정론), 3주차 안에 TDD로 검증 가능해야 한다. 제품 요구는 "탐방→식음→관광… 큰 틀"과 "같은 카테고리에서는 ③ 점수 상위 후보를 먼저 고려하되 가까운 곳"이다.

## 결정 (Decision)

카테고리 순서(TRAIL→FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING)로 카테고리당 1곳을 고른다. 각 카테고리는 (score × 평점 가중치) 내림차순 안정 정렬 후 상위 3곳 중 직전 위치에서 이동시간이 가장 짧은 곳을 그리디로 고른다. 귀가 마감을 넘으면 마지막 장소를 다음 순위 후보로 교체하고, 소진되면 제거하기를 반복한다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 전역 최적화(순열 탐색·TSP·OR-Tools 등)
- **장점**: 총 이동시간이 최소에 가깝다.
- **단점**: 카테고리 순서가 고정이라 이득이 작다(카테고리당 1곳이면 선택 조합 문제만 남음). 라이브러리 의존 추가, 시간 제한 탐색은 결과가 실행 환경에 따라 달라질 수 있어 결정론 보장이 어렵다. 규칙 설명(자문: 규칙 기반 검증)이 어렵다.
- **채택하지 않은 이유**: 요구사항(큰 틀 + 최근접) 대비 과도하고 AT-02 위험.

### 대안 2: 카테고리별 점수 1위만 선택
- **장점**: 가장 단순.
- **단점**: 동선(거리)을 전혀 반영하지 않는다. 마감 교체 외에는 이동시간이 결과에 영향이 없다.
- **채택하지 않은 이유**: "최근접 정렬" 요구 미충족.

### 대안 3: 카테고리 전체에서 최근접
- **장점**: 이동시간 최소화에 유리.
- **단점**: 점수가 낮은 후보가 가깝다는 이유만으로 뽑힌다(③ 점수화·평점 가중치 무력화).
- **채택하지 않은 이유**: "점수 상위 후보 먼저 고려" 요구 미충족.

## 결과 (Consequences)

### 긍정적 효과
- O(N) 수준 계산으로 응답시간 영향이 없다. 같은 입력이면 같은 출력(안정 정렬, 해시 순회 없음).
- 규칙이 짧아 문서(JourneyEngine규칙.md)와 테스트로 그대로 설명할 수 있다.

### 부정적 효과
- 전역 최적이 아니다(그리디라 뒤 카테고리에서 먼 곳이 남을 수 있다).
- 같은 카테고리 2곳(점심·저녁)은 다루지 않는다(engine-2 식사 규칙 몫).
- 상위 3곳이라는 상수는 경험값이다.

### 리스크
- 파일럿에서 동선 불만이 나오면 풀 크기 조정 또는 카테고리 내 2-opt 같은 국소 개선을 별도 ADR로 검토한다.
```

---

## 8. S2~S5 작업 분배 · 검증 명령

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.2 의 10개 타입 **뼈대**. record 는 필드만(compact 생성자 로직 없음). `StayTimeProperties.defaults()` 와 모든 메서드 본문 `throw new UnsupportedOperationException("S4")`. **생성자는 예외를 던지지 않는다**(필드 저장만) — `JourneyEngineConfig`·`StayTimePolicy` 가 기존 `@SpringBootTest` 컨텍스트에서 생성되므로 생성자가 던지면 기존 테스트가 깨진다. `JourneySequencer.CATEGORY_ORDER`·`NEAREST_POOL_SIZE` 상수는 값까지 작성(상수는 로직 아님). Javadoc 에 책임 한 줄 | `compileJava` 성공, 기존 테스트 회귀 없음 |
| S3 (QA RED) | QA | 6번 AC 를 8.2 테스트 파일로 작성 + `EngineFixtures` | `compileTestJava` 성공 + 행동 테스트가 assertion/UOE 로 실패(컴파일 오류 아님). **이미 통과해야 하는 것:** AC-G1~G4, AC-S7 |
| S4 (Impl A-2) | 구현 | 2.3~2.6 로직 전부(가중 점수·`rank`·`select`·`assign`·마감 루프·`LegLookup`·`StayTimePolicy`·`StayTimeProperties` 병합·검증) | 6번 AC 전부 GREEN, engine 패키지 LINE·BRANCH ≥ 80%, `check` 통과 |
| S5 (Impl B) | - | **해당 없음** — DB·Flyway·엔티티·Repository 가 없어 Phase B 대상이 없다 | - |

### 8.2 파일 경로

메인 `server/src/main/java/com/npjourney/pipeline/engine/` (하위 패키지 없음):
`StayTimeProperties`, `JourneyEngineConfig`, `StayTimePolicy`, `ScoredCandidate`, `CategoryRanking`, `JourneySequencer`, `TimeslotAssigner`, `ConstraintValidator`, `LegLookup`, `JourneyEngine`

테스트 `server/src/test/java/com/npjourney/pipeline/engine/`:

| 파일 | AC |
|---|---|
| `EngineFixtures` (지원 클래스) | 6.0 |
| `JourneySequencerTest` | S7, S8, W5(rank 부분) |
| `JourneyEngineSequencingTest` | S1~S6, W1~W5 |
| `TimeslotAssignerTest` | T6 |
| `JourneyEngineTimelineTest` | T1~T5, ES1~ES2, E1 |
| `ConstraintValidatorTest` | D9 |
| `JourneyEngineDeadlineTest` | D1~D8 |
| `JourneyEngineDeterminismTest` | R1~R3 (Fake 픽스처 사용) |
| `JourneyEngineContractTest` | X1~X5, L1~L2 |
| `StayTimePolicyTest` | P1~P4 |
| `StayTimePropertiesTest` | P5~P6 |
| `StayTimePropertiesBindingTest` | P7 (`ApplicationContextRunner`) |
| `EngineDependencyRulesTest` | G1~G4 (소스 텍스트 스캔, 작업 디렉터리 `server/`) |

### 8.3 커버리지

- `pipeline/engine/**` 는 jacoco 제외 패턴에 해당하지 않으므로 **실제로 측정된다**(LINE·BRANCH 80%, `check` 가 강제). `build.gradle` 은 수정하지 않는다(QA 소유 블록).
- 제외 패턴 `**/dto/**` 는 경로 어디에든 `dto` 디렉터리가 있으면 걸린다. 엔진 내부 record 를 `engine/dto/` 에 두면 측정에서 빠져 게이트를 우회하게 되므로 금지(AC-G4).
- 분기 커버 체크: `sanitize`(정상/0/음수/NaN), `stayMinOf` 3단계 + 음수, 풀 크기 `min(3, size)`, 동률, 교체 성공/소진→제거/전부 제거, 빈 입력, 구간 누락 2종, 설정 검증 3종 — 6번 AC 로 모두 덮인다.

### 8.4 검증 명령 (저장소 루트 `D:\npj-engine`, `server/` 에서 실행)

```
cd server
./gradlew compileJava compileTestJava                              # S2, S3
./gradlew test --tests 'com.npjourney.pipeline.engine.*'           # S3(RED) · S4 : 슬라이스 테스트(Docker 불필요)
./gradlew check                                                    # S4 최종: 전체 테스트 + jacocoTestCoverageVerification
```

(PowerShell 은 `.\gradlew.bat`.) `check` 의 기존 `@SpringBootTest`(컨텍스트·auth 통합·`SchemaMappingTest`)는 Testcontainers(Docker)가 필요하다. engine-1 은 포트 의존 빈을 추가하지 않으므로(2.7) 이 테스트들에 영향이 없어야 한다 — 회귀 확인 항목.

### 8.5 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당이 머지 시 처리)

1. **`application.yml`(핫스팟):** 아래 블록 추가 요청. 값은 코드 기본값과 같으므로 넣지 않아도 동작은 같다(가시성·팀 조정 편의 목적).
   ```yaml
   app:
     engine:
       stay-time:                 # 체류시간(분). 팀 확정 대기(engine-1 Handoff 7.4 #1)
         default-minutes:
           TRAIL: 120             # 코스 durationMin 이 없을 때만
           FOOD: 60
           SIGHTSEEING: 60
           EXPERIENCE: 90
           COMMERCIAL: 40
           LODGING: 0
         minimum-minutes:
           TRAIL: 60
           FOOD: 30
           SIGHTSEEING: 30
           EXPERIENCE: 60
           COMMERCIAL: 20
           LODGING: 0
   ```
2. **orchestration 슬라이스 블록에 추가:** `JourneyEngine` 빈 등록(`@Bean`, 2.7)과, 그 시점에 `NationalParkTourAiApplicationTests`·`AuthIntegrationTestSupport` 에 `@ActiveProfiles("fake")` 부여(또는 테스트 공통 프로필 설정). 이 작업 없이 엔진을 빈으로 등록하면 두 테스트가 기동 실패한다.
3. **ADR-0040:** 7.5 초안을 `docs/adr/0040-greedy-nearest-sequencing.md` 로 작성하고 `docs/adr/README.md` 색인에 추가.
4. **문서 갱신(후속 문서 PR):** CSD 10.2 Step D(`plan` 시그니처, 카테고리 순서에 체험·상권, `ConstraintValidator` 1차 범위), CSD 10.5 `StayTimeProperties` 키·기본값, TODO-01 4.9 체크 및 4.11 "RatingWeightProvider 훅" 이 engine-1 에서 완료되었음을 표시.

### 8.6 리뷰 체크리스트 (Review/Security 용)

- [ ] `pipeline.dto`·`pipeline.port`·`pipeline.fake`·`common/**`·`build.gradle`·`application.yml` 변경 없음.
- [ ] `JourneyEngine` 에 `@Component` 없음, 포트 import 는 `RatingWeightProvider` 하나.
- [ ] `weightOf` 는 후보당 1회, 가중치 곱은 1회.
- [ ] `HashMap`/`HashSet`/`groupingBy`/`now()`/`Random` 없음, `TravelTimeMatrix.legs()` 순회 없음.
- [ ] 구간 누락은 `IllegalStateException`, 메시지에 출발지·귀가지 좌표 없음. `BusinessException` 사용 없음.
- [ ] 출력 시각 오프셋 = 입력 `startTime` 오프셋.
- [ ] `engine` 하위 패키지 없음, 커버리지 80% 이상.
