# Handoff Spec: engine-2 (Journey Engine 2차 — 체력 상한·식사시간대·휴식·AT-13)

- **슬라이스:** `engine-2` (TODO-01 4.11절) / **작성일:** 2026-10-11 / **작성:** Architect (S1 DESIGN)
- **근거 문서:** `engine-1.handoff.md` 2.1~2.6·6장·7.3~7.4(계약, 수정 금지), `orchestration.handoff.md` 2.5·2.8·7.3 A3, TODO-01 2장·4.11절·5장, CSD v3 10.2 `ConstraintValidator` 행(723행)·13장 #14(849행)·`StaminaLevel`/`RestLevel` 표, 현재 코드 `pipeline/{engine,dto,orchestration}`·`journey/dto/JourneyResponseDto`·`journey/event/ReasonGenerationRunner`, 기존 엔진 테스트 `pipeline/engine/*`
- **충돌 우선순위:** v6 결정(TODO-01 2장) > 오케스트레이터 확정안 > 최신 문서 > 이전 문서. 충돌 처리는 7.2.
- **범위:** `com.npjourney.pipeline.engine` 의 순수 계산 클래스. DB·Flyway·엔티티·컨트롤러·HTTP API·계약 JSON·`application.yml`·`pipeline.dto`·`pipeline.port` 수정 **없음**. 새 Spring 빈·`@ConfigurationProperties` **없음**.
- **범위 밖:** `lockedItems`(6주차), `returnPoint ≠ origin`(replan, ports 7.4 #1), AT-12 낮은 평점 제외 기준(엔진은 0.0 도 최하위로 유지), 체류 축소를 마감 초과 해결에 쓰는 것(7.1.6·7.4 #5), 기존 FOOD 재배치.
- **정지 요청:** 없음(DTO·포트 변경 없이 휴식을 표현할 수 있음, 7.4).

---

## 1. 도메인 용어집

- **체력 단계(effective level):** `staminaLevel` 이 null 이면 `NORMAL`, 아니면 그 값. 변환은 `StaminaPolicy.effectiveLevelOf` 한 곳(AT-13, 7.1.5).
- **연속 이동 상한(`maxLegTravelMin`):** **방문 간 구간 하나**(`slot.travelToNextMin`)의 상한. 출발 구간(origin→첫 장소)과 귀가 구간은 적용하지 않는다(사용자 출발지에 좌우되고 엔진이 줄일 수 없음). 체류 축소로 해결되지 않는다.
- **탐방 시간(tourMin):** `Σ slot.stayMin + Σ slot.travelToNextMin(null 제외)`. 첫 도착~마지막 출발에서 **휴식 간격을 뺀 값**(활동 시간). 출발·귀가 구간과 휴식은 넣지 않는다(7.1.4).
- **총 탐방 시간 상한(`maxTourMin`):** `tourMin` 의 상한. 초과하면 체류 축소로 해결할 수 있다.
- **체류 축소(stay reduction):** `stayMinOf` 결과를 `min(현재 체류, minimumStayMinOf(category))` 까지 **뒤 방문부터 앞으로, 필요한 만큼만** 줄이는 것. 이미 하한 이하인 체류는 늘리지 않는다.
- **휴식 간격(rest gap):** 인접한 두 방문 사이에서 `다음 도착 = 이전 출발 + 이동 + restMin`. 슬롯을 만들지 않는다. 첫 방문 앞·마지막 방문 뒤(귀가 구간)에는 두지 않는다.
- **식사 창(MealWindow):** 하루 중 `[start, end)` 벽시계 구간(기본 점심 11:30~13:30, 저녁 17:30~19:30). 날짜는 `startTime` 의 로컬 날짜, 오프셋은 `startTime` 의 오프셋.
- **창에 걸린다(covered):** FOOD 슬롯 `s` 가 `s.arrival < window.end && s.departure > window.start`(체류 구간과 창이 1분 이상 겹침. 경계에 닿기만 하면 아님).
- **적용 대상(applicable):** `|window ∩ [startTime, endTime]| ≥ minimumStayMinOf(FOOD)`(기본 30분).
- **끼워 넣기(meal insertion):** 걸린 FOOD 가 없는 적용 대상 창에 아직 쓰지 않은 FOOD 를 방문 목록 사이에 추가하는 것. 기존 방문을 제거·교체·재배치하지 않는다.
- **보정 루프(fit):** 마지막 위치부터 현재 후보 → 같은 카테고리 다음 순위 후보 → 방문 제거 순으로 제약을 만족하는 첫 결과를 찾는 engine-1 루프의 확장.
- **RankedVisit:** `(CategoryRanking, 선택된 후보)` 짝. 카테고리가 선택에서 제외되어도 방문↔순위 대응이 깨지지 않게 한다.

---

## 2. API (클래스·시그니처) — HTTP API 없음

### 2.1 진입점·호환 경계 (확정)

```java
public final class JourneyEngine {
    public JourneyEngine(RatingWeightProvider w, StayTimePolicy s);                          // 불변. 기본 규칙으로 위임
    public JourneyEngine(RatingWeightProvider w, StayTimePolicy s, EngineRuleProperties r);  // 신설 오버로드
    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix);                    // 불변
}
```

- 2인자 생성자는 `this(w, s, EngineRuleProperties.defaults())` 로 위임한다. `OrchestrationConfig` 는 수정하지 않는다.
- `EngineRuleProperties` 는 **Spring 비의존 public record**(`@ConfigurationProperties` 없음). 새 빈·설정 바인딩을 만들지 않으므로 기존 `@SpringBootTest` 컨텍스트에 영향이 없다. YAML 로 값을 조정해야 하면 후속 통합 작업에서 래퍼를 둔다(8.3 #2).

### 2.2 클래스별 책임·시그니처 표 (패키지 `com.npjourney.pipeline.engine`, 하위 패키지 없음)

**신설 (6개)**

| 클래스 | 종류·가시성 | 시그니처 | 책임 |
|---|---|---|---|
| `EngineRuleProperties` | `public record` | `EngineRuleProperties(Map<StaminaLevel, StaminaLimit> staminaLimits, List<MealWindow> mealWindows)`, 중첩 `public record StaminaLimit(int maxLegTravelMin, int maxTourMin)`, 중첩 `public record MealWindow(LocalTime start, LocalTime end)`, `public static EngineRuleProperties defaults()` | 체력 상한·식사 창 설정. compact 생성자가 코드 기본값과 **키 단위 병합**(`EnumMap` → `Map.copyOf`, 3키 모두 보유)하고 검증한다(2.7). `mealWindows`: null=기본 2개, **빈 목록=식사 규칙 끔** |
| `StaminaPolicy` | package-private `final class` | `StaminaPolicy(EngineRuleProperties rules)`, `static StaminaLevel effectiveLevelOf(StaminaLevel level)`, `StaminaLimit limitOf(StaminaLevel level)` | AT-13 격리: null→`NORMAL`. `limitOf` 는 `effectiveLevelOf` 를 거쳐 상한을 돌려준다 |
| `RankedVisit` | package-private `record` | `RankedVisit(CategoryRanking ranking, PlaceCandidateDto candidate)` | 선택된 방문과 그 카테고리 순위의 짝(필수값 NPE) |
| `FittedPlan` | package-private `record` | `FittedPlan(List<PlaceCandidateDto> visits, List<Integer> stayMinutes, TimelineDto timeline)` | 보정·삽입 단계가 주고받는 결과. 두 목록은 `List.copyOf`, 크기 불일치 시 `IllegalArgumentException`(엔진 내부 불변식) |
| `ConstraintFitter` | package-private `final class` | `ConstraintFitter(TimeslotAssigner a, ConstraintValidator v, StayTimePolicy s)`, `FittedPlan fit(PlanInputDto input, List<RankedVisit> selected, TravelTimeMatrix matrix, StaminaLimit limit)` | 보정 루프(2.3 단계 4). engine-1 `JourneyEngine.fitToReturnDeadline` 의 이동·확장. 방문이 모두 제거되면 빈 타임라인 |
| `MealPlanner` | package-private `final class` | `MealPlanner(TimeslotAssigner a, ConstraintValidator v, StayTimePolicy s, EngineRuleProperties r)`, `FittedPlan insertMeals(PlanInputDto input, List<CategoryRanking> rankings, FittedPlan plan, TravelTimeMatrix matrix, StaminaLimit limit)`, `static boolean isApplicable(MealWindow w, OffsetDateTime startTime, OffsetDateTime endTime, int minimumFoodStayMin)` | 식사 끼워 넣기(2.5). 이미 계산된 `rankings` 만 쓴다(재점수화 없음) |

**변경 (4개)** — 기존 시그니처는 모두 유지하고 추가만 한다.

| 클래스 | 변경 |
|---|---|
| `JourneyEngine` | 3인자 생성자 추가, `plan` 본문을 2.3 흐름으로 교체(`fitToReturnDeadline`·`tryOrder`·`append` 는 `ConstraintFitter` 로 이동). 내부 협력 객체는 생성자에서 `new`(빈 아님). **`@Component` 없음 유지** |
| `JourneySequencer` | `List<RankedVisit> selectRanked(GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix, int maxLegTravelMin)` 추가. 기존 `select(origin, rankings, matrix)` 는 `selectRanked(..., Integer.MAX_VALUE)` 의 후보만 돌려주는 형태로 유지. `nearestInPool` 을 package-private 공유 메서드 `Optional<PlaceCandidateDto> nearestWithinCap(GeoPointDto from, String fromLabel, List<PlaceCandidateDto> ranked, TravelTimeMatrix matrix, int maxLegTravelMin)` 로 확장(식사 삽입과 공유, DRY). `rank`·`CATEGORY_ORDER`·`NEAREST_POOL_SIZE` 불변 |
| `TimeslotAssigner` | `assign(input, visits, stayMinutes, matrix)` 오버로드 추가(체류 명시). 기존 3인자 `assign(input, visits, matrix)` 는 정책 체류로 4인자에 위임. **휴식 간격을 두 오버로드 모두에서** `input.restMin()` 으로 적용(2.6) |
| `ConstraintValidator` | 추가: `boolean meetsLegTravelLimit(TimelineDto t, int maxLegTravelMin)`, `int tourMinutesOf(TimelineDto t)`, `boolean meetsTourLimit(TimelineDto t, int maxTourMin)`, `boolean coversMeal(TimelineDto t, OffsetDateTime windowStart, OffsetDateTime windowEnd)`. `meetsReturnDeadline` 불변 |

**불변:** `StayTimePolicy`(`minimumStayMinOf` 를 그대로 하한으로 사용), `StayTimeProperties`, `JourneyEngineConfig`, `LegLookup`, `ScoredCandidate`, `CategoryRanking`.

- 파일 수는 10 → **16개**. 모든 파일 < 800줄, 함수 < 50줄(예상: `JourneyEngine` ~90, `ConstraintFitter` ~120, `MealPlanner` ~170, `EngineRuleProperties` ~130줄). `MealPlanner.insertMeals` 는 `insertFor(window)`·`bestInsertion`·`isAcceptable` 로 나눈다.
- Spring import 는 engine-1 의 3개 파일에만 허용된다(변경 없음). 새 6개 파일에 Spring import 없음. 포트 import 는 `JourneyEngine` 의 `RatingWeightProvider` 하나뿐.

### 2.3 처리 순서 (규칙 간 우선순위 — 단일 순서)

`plan(input, matrix)` 는 아래 순서를 **한 번씩** 따른다. 앞 단계의 결과는 뒤 단계가 깨지 않는다(근거 열).

| # | 단계 | 규칙 | 앞 단계를 깨지 않는 근거 |
|---|---|---|---|
| 0 | 입력 정규화 | `limit = StaminaPolicy.limitOf(input.staminaLevel())`(null→NORMAL). `restMin` null·≤0 → 0 | 입력 변환뿐, 결과 없음 |
| 1 | 가중 점수·순위 | engine-1 그대로. `weightOf` 후보당 정확히 1회, `rank` | 이후 단계는 이 `rankings` 만 읽는다(재호출·재정렬 없음) |
| 2 | 선택 | 카테고리당 1곳, 풀 3 최근접(engine-1). **연속 이동 필터 추가**: 직전 방문이 있으면 직전→후보 구간이 `maxLegTravelMin` 이하인 후보만, 순위 순으로 풀 3 구성. 풀이 비면 그 카테고리 제외 | 상한을 넘지 않는 입력에서는 engine-1 선택과 동일(필터가 아무것도 거르지 않음) |
| 3 | 시각 배정 | `assign`(휴식 간격 포함). 이후 모든 검증은 휴식이 들어간 타임라인에 대해 수행 | 휴식은 시각 계산의 일부라 별도 후처리가 없다 |
| 4 | 보정 루프 | 마지막 위치부터: 시도마다 **① 연속 이동 상한 → ② 총 탐방 상한(체류 축소) → ③ 귀가 마감**을 검사. 실패하면 같은 위치의 다음 순위 후보, 소진되면 그 방문 제거 후 앞 위치 | 마감·상한을 만족하는 첫 결과를 고르므로 이후 단계의 수용 조건이 이 결과를 기준으로 한다 |
| 5 | 식사 끼워 넣기 | 창을 시간순으로 한 번씩(점심→저녁). 적용 대상이고 걸린 FOOD 가 없고 쓰지 않은 FOOD 가 있으면 위치·후보를 골라 **삽입 결과가 ①②③ 을 모두 "그대로" 만족할 때만 수용**, 아니면 폐기 | 기존 방문을 제거·교체·재배치하지 않고(부분수열 유지) 수용 조건이 4단계와 같으므로 4단계 결과를 악화시키지 않는다 |
| 6 | 반환 | `FittedPlan.timeline()` | - |

**종료성(최대 반복 수):** 단계 4 의 시도(= `assign` 호출)는 위치마다 그 카테고리의 서로 다른 후보를 한 번씩이므로 합계가 **후보 수 N 이하**이고 방문 제거는 ≤ 6회다. 단계 5 는 창 ≤ 설정 개수(기본 2) × 위치 ≤ 방문 수 + 1(≤ 7)회다. 전체 `assign` ≤ `N + 6 + 14` 수준(N ≤ 30). 어떤 단계도 앞 단계로 되돌아가지 않으므로 순환이 없다.

**단계 4 의사코드 (`ConstraintFitter.fit`)**

```
for position = selected.size()-1 downTo 0:
    prefix  = selected[0..position)                       // 앞쪽 방문은 후보·순서 고정
    current = selected[position]
    for cand in [current.candidate] + (current.ranking.ranked 중 current 제외, 순위 순):   // 풀 제한 없음
        trial = prefix + RankedVisit(current.ranking, cand)
        plan  = tryFit(input, trial, matrix, limit)
        if plan != empty: return plan
return emptyPlan(input)                                   // 방문 0개 = 빈 타임라인(engine-1 1장)

tryFit(input, trial, matrix, limit):
    stays = trial.map(stayMinOf)
    t = assign(input, visits, stays, matrix)
    if !meetsLegTravelLimit(t, limit.maxLegTravelMin): return empty      // 체류 축소로 해결 안 됨 → 교체/제거로
    if !meetsTourLimit(t, limit.maxTourMin):
        stays' = reduceStays(visits, stays, tourMinutesOf(t) - limit.maxTourMin)   // 뒤→앞, 하한까지, 필요한 만큼
        if stays' == empty: return empty                                  // 하한까지 줄여도 부족 → 교체/제거로
        stays = stays'; t = assign(input, visits, stays, matrix)
    if !meetsReturnDeadline(t, input.endTime): return empty               // 마감 초과는 축소 대상이 아님(engine-1 AC-D 유지)
    return FittedPlan(visits, stays, t)
```

- 체력 상한 위반의 단계 순서 **"체류 축소 → 후보 교체 → 제외"** 는 위 루프의 한 위치에서 ① 현재 후보를 축소해 시도 → ② 다음 순위 후보(역시 축소 허용) → ③ 모두 실패하면 제거 순이다.
- 마감 초과는 engine-1 과 같이 "교체 → 제거"(체류 축소 없음). 단, **총 탐방 상한 때문에 이미 축소된 결과**가 마감을 만족하게 되는 것은 허용한다(PR2).
- `reduceStays`: 방문을 뒤에서 앞으로 돌며 `cut = min(excess, stay - min(stay, minimumStayMinOf(category)))` 를 뺀다. 합계가 `excess` 에 못 미치면 empty. 결과 체류는 `TimelineSlotDto.stayMin` 에 그대로 들어가며 `departure = arrival + stayMin` 이 유지된다.

### 2.4 체력 상한 (값은 코드 기본값, 팀 확정 대기)

| staminaLevel | `maxLegTravelMin`(방문 간 구간, 이하 허용) | `maxTourMin`(탐방 시간, 이하 허용) |
|---|---|---|
| `LIGHT` | 30 | 300 (5시간) |
| `NORMAL` (null 포함) | 60 | 480 (8시간) |
| `ACTIVE` | 90 | 600 (10시간) |

- 값은 engine-1 테스트 입력과 참고 최대 시나리오(AC-S1: 탐방 시간 390 = 340 + 방문 간 이동 50, 방문 간 구간 10)에서 **NORMAL 결과가 바뀌지 않도록** 정한 임시값이다(7.1.4). 상한과 같은 값은 허용한다(`<=`).
- 위반 판정 단위: 연속 이동은 **시도한 타임라인의 모든 방문 간 구간**, 총 탐방은 **타임라인 전체**.
- 도보 거리·걸음 수 상한(CSD 723행 "도보 상한")은 입력 DTO 에 데이터가 없어 구현하지 않는다(7.2 #3).

### 2.5 식사시간대 (`MealPlanner`)

```
insertMeals(input, rankings, plan, matrix, limit):
    if plan.visits 가 비었거나 rankings 에 FOOD 가 없으면 return plan
    for window in rules.mealWindows (시간순):
        (ws, we) = window 를 startTime 날짜·오프셋으로 구체화
        if !isApplicable(window, startTime, endTime, minimumStayMinOf(FOOD)): continue
        if coversMeal(plan.timeline, ws, we): continue
        unused = FOOD 순위 목록 중 plan.visits 에 없는 것 (순위 순)
        if unused 비었음: continue
        best = none
        for i in 0..plan.visits.size():                       // i 번째 방문 앞에 삽입(i=size 는 맨 끝)
            from = i==0 ? origin : visits[i-1].point
            c = nearestWithinCap(from, unused, matrix, i==0 ? MAX : limit.maxLegTravelMin)   // 풀 3·최근접·동률 순위
            if c 없음: continue
            trial = visits 의 i 위치에 c 삽입 (stay = stayMinOf(c), 기존 체류 유지)
            t = assign(input, trial.visits, trial.stays, matrix)
            if t.slots[i] 가 창과 겹치고 && meetsReturnDeadline && meetsLegTravelLimit && meetsTourLimit:
                key = (|삽입 슬롯 중점 - 창 중점| 분, i)    // 작을수록 좋음
                best = min(best, key)
        if best 있음: plan = best 의 결과
    return plan
```

- 중점: 슬롯 `arrival + stayMin/2`(정수 나눗셈), 창 `ws + (we - ws)/2`. 차이는 `ChronoUnit.MINUTES.between` 절대값.
- 수용 조건은 **그대로(체류 축소·교체 없이)** 만족해야 한다. 만족하는 위치가 없으면 오류 없이 폐기.
- 창당 최대 1곳. 점심 삽입 결과가 저녁 판정의 입력이 된다(삽입으로 이미 걸린 창은 계속 걸린다 — 7.1.2 근거).
- 구간 조회는 `LegLookup.require` 를 쓰므로 필요한 구간이 행렬에 없으면 `IllegalStateException`(삽입 단계도 삼키지 않음).

### 2.6 휴식 (`TimeslotAssigner`)

| 값 | 계산 (`rest = max(0, restMin ?? 0)`, 방문 n개) |
|---|---|
| `slot_1.arrival` | `startTime + leg(origin→p1)` (휴식 없음) |
| `slot_i.arrival` (i>1) | `slot_{i-1}.departure + leg(p_{i-1}→p_i) + rest` |
| `slot_i.travelToNextMin` | 순수 이동분(`leg` 의 `durationMin`). **휴식을 합산하지 않는다** |
| `slot_i.stayMin` | 체류 분. 휴식을 합산하지 않는다 |
| `returnArrival` | `slot_n.departure + returnTravelMin` (마지막 방문 뒤 휴식 없음) |

- 휴식은 `arrival(n+1) - departure(n) - travelToNextMin(n)` 으로만 드러난다. `TimelineSlotDto`·`TimelineDto` 는 변경하지 않는다.
- 휴식은 귀가 마감 검증(`returnArrival`)에 포함되고 `tourMin` 에는 포함되지 않는다.
- engine-1 불변식 `arrival_i == departure_{i-1} + travelToNextMin_{i-1}` 은 **`rest > 0` 이면 `+ rest` 가 붙는다**(AC-L2 의 restMin 부분만 의도된 변경, 6.6).

### 2.7 오류 규약

| 상황 | 동작 | 이유 |
|---|---|---|
| `staminaLevel` null | `NORMAL` 로 처리, 오류 아님 | AT-13 기본안 |
| `restMin` null·0·음수 | 휴식 없음 | 외부 값 방어(오류 아님) |
| 체력 상한으로 모든 방문 제거 | 빈 타임라인, 예외 없음 | 빈 일정 처리는 호출자(orchestration 2.9) |
| 끼울 FOOD 없음·삽입 폐기 | 오류 없이 4단계 결과 유지 | 규칙 미충족은 오류가 아님 |
| 필요한 구간이 행렬에 없음(삽입 단계 포함) | `IllegalStateException`(engine-1 2.6 메시지 규칙, 좌표 미포함) | ports 2.4 #4 행렬 완전성 위반은 호출자 버그 |
| `input`·`matrix`·`rules` null | `NullPointerException` | 호출자 버그 |
| **설정 record**(`EngineRuleProperties`) 값 오류: 상한 ≤ 0, `start >= end`, 초·나노 ≠ 0, 정렬·비중첩 위반, 맵 값 null | `IllegalArgumentException` | **엔진 입력 오류가 아니라 설정 오류**(기동·생성 시점에 실패). `BusinessException` 아님 |
| 설정 목록의 null 원소 | `NullPointerException` | `List.copyOf` 규약 |

### 2.8 빈 등록

변경 없음. `JourneyEngine` 은 `OrchestrationConfig` 가 2인자 생성자로 등록한다. `EngineRuleProperties` 는 빈이 아니다. 새 `@Component`·`@Configuration` 없음.

---

## 3. ERD / 스키마

해당 없음. 테이블·Flyway·엔티티를 만들거나 바꾸지 않는다. 휴식이 간격이라 `journey_item` 에 새 컬럼이 필요 없다(`arrival_time`·`departure_time`·`travel_time_to_next_min` 만 사용).

## 4. Repository 요구사항

해당 없음. 성능 요구만 적는다.

- 후보 N ≤ 30. `weightOf` 호출은 `plan()` 1회당 **정확히 N번**(삽입·교체·축소가 발생해도 증가하지 않음).
- 계산량: `assign` 호출 ≤ N + 20 회 × 방문 수 ≤ 7. 행렬 조회는 `Map` 조회 O(1). 별도 최적화 불필요.

## 5. 보안 / 입력 검증 / 결정론

- **인증·인가:** 해당 없음(engine-1 5장과 같음). 엔진은 서비스 계층 내부에서만 호출된다.
- **입력 검증 경계:** 사용자 입력성 검증(`endTime > startTime` 등)은 호출자 몫이다. 엔진은 `BusinessException` 을 던지지 않는다. `restMin`·`staminaLevel` 은 위 2.7 규칙으로 방어한다(오류가 아니라 기본값 처리).
- **설정 검증:** `EngineRuleProperties` 가 생성 시점에 검증한다(2.7). 잘못된 값이 엔진 실행 중에 도달하지 않는다.
- **민감 정보:** 출발지·귀가지 좌표를 예외 메시지·로그에 남기지 않는다(engine-1 2.6). 엔진은 로그를 남기지 않는다.
- **결정론(AT-02) 금지 목록 — engine-1 5번 그대로 + 연장:**
  - `HashMap`·`HashSet`·`groupingBy`·`parallelStream`·`Random`·`UUID.randomUUID`·`now(`·`Clock`·`ZoneId` 금지. 식사 창은 `startTime.truncatedTo(DAYS).plusMinutes(분)` 으로 구체화한다(오프셋 유지, `ZoneId` 불필요).
  - 정렬은 안정 정렬만. 삽입 후보·위치의 동률은 **순위(=입력 순서) → 앞 위치** 로 정해 비교자에 숨기지 않는다.
  - `EngineRuleProperties` 의 맵은 `get` 조회만 하고 순회하지 않는다(`Map.copyOf` 순서 비결정). 창 목록은 `List` 순서가 곧 처리 순서다.
  - `TravelTimeMatrix.legs()` 를 순회하지 않는다.
  - 식별자 이름에 `now(` 가 부분 문자열로 들어가면 AC-G3 가 걸린다(예: `isKnow(`·`acknow(` 금지).
- **오프셋:** 모든 시각은 `plusMinutes` 만 쓴다. 식사 창은 `startTime` 의 오프셋 벽시계 기준이다(7.3 #7).
- **의존 경계:** engine-1 5번 목록(`jakarta.persistence`, `org.springframework.data`, `.entity.`, `common.embeddable`, `pipeline.fake`)을 새 파일에도 적용한다. 추가 import 허용: `common.enums.StaminaLevel`, `java.time.LocalTime`, `java.time.temporal.ChronoUnit`.

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). **전부 Spring 없는 순수 JUnit.** 엔진 생성: 기본 `new JourneyEngine(weights, new StayTimePolicy(StayTimeProperties.defaults()))`, 설정 지정 시 3인자.

### 6.0 공통 픽스처 (engine-1 6.0 `EngineFixtures` 확장)

- 재사용: `O`, `START=2026-10-10T09:00+09:00`, `at("HH:mm")`, `uniformMatrix(O, candidates, 10, false)`, `withLeg`, `without`, `RecordingWeights`, 후보 `T90=t1()`(TRAIL durationMin 90, 0.9), `F1=f1()`(id 11, FOOD stay 60, 0.8), `food(id, score)`(stay 60), `S1=s1()`(0.7, stay null→60), `E1`(0.6, →90), `C1`(0.5, →40), `L1`(0.4, →0), `sightseeing(id, score)`.
- 추가: `T60 = trail(T1_ID, 0.9, 60)`, `S2x = poi(S2_ID, SIGHTSEEING, 0.6, 10)`(stay 10 < 하한 30), `F2 = food(F2_ID, 0.7)`, `F3 = food(F3_ID, 0.6)`, `inputWith(candidates, start, end, staminaLevel, restMin)`, `engine(EngineRuleProperties)`.
- 하한(기본): TRAIL 60, FOOD 30, SIGHTSEEING 30, EXPERIENCE 60, COMMERCIAL 20, LODGING 0. 별도 표기가 없으면 uniform 10분, `START` 09:00, END 23:59(`END_LATE`), `staminaLevel=null`, `restMin=null`. 시각은 모두 2026-10-10 +09:00.
- 규칙 기본값: 점심 `[11:30, 13:30)`, 저녁 `[17:30, 19:30)`, 체력 표 2.4.

### 6.1 체력 상한 (ST) — 여행자로서, 나는 내 체력에 맞는 일정을 받고 싶다. 그 이유는 무리한 하루가 되지 않게 하기 위해서다.

- **AC-ST1(정상, 총 탐방 초과 → 체류 축소):** Given 후보 `[L1, C1, E1, S1, F1, T90]`, `LIGHT`(상한 30/300). 기본 체류 `[90,60,60,90,40,0]` + 방문 간 이동 50 = 탐방 390, 초과 90. Then 방문 6곳(`T1,F1,S1,E1,C1,L1`) 유지, 뒤→앞 축소로 `C1 40→20`, `E1 90→60`, `S1 60→30`, `F1 60→50`, `T1`·`L1` 불변 → `stayMin = [90,50,30,60,20,0]`. 시각: T1 `09:10~10:40`, F1 `10:50~11:40`, S1 `11:50~12:20`, E1 `12:30~13:30`, C1 `13:40~14:00`, L1 `14:10~14:10`, `returnArrival=14:20`. 탐방 시간 = 300(상한과 같음, 허용). 모든 슬롯 `departure == arrival + stayMin`.
- **AC-ST2(정상, 상한 안 — 불변):** 같은 Given 을 `null`·`NORMAL`·`ACTIVE` 로 → 셋 다 축소 없음. `stayMin=[90,60,60,90,40,0]`, 도착 `09:10,10:50,12:00,13:10,14:50,15:40`, 출발 `10:40,11:50,13:00,14:40,15:30,15:40`, `returnArrival=15:50`. 셋의 결과가 서로 `equals`(engine-1 AC-S1 값).
- **AC-ST3(정상, 축소 부족 → 후보 교체):** Given 설정 `LIGHT=StaminaLimit(30,130)`(나머지 기본), `LIGHT`, 후보 `[T90, F1, S1, S2x]`, END_LATE. S1 로는 탐방 230, 초과 100 > 축소 가능 90(T1 30+F1 30+S1 30) → 실패. 다음 순위 `S2x`(stay 10, 축소 0): 탐방 180, 초과 50 ≤ 가능 60 → 성공. Then 방문 `[T1, F1, S2x]`, `stayMin=[70,30,10]`(뒤→앞: S2x 0, F1 −30, T1 −20), T1 `09:10~10:20`, F1 `10:30~11:00`, S2x `11:10~11:20`, `returnArrival=11:30`, 탐방 130.
- **AC-ST4(정상, 교체 후보 없음 → 제외):** AC-ST3 와 같은 설정·`LIGHT`, 후보 `[T90, F1, S1]`. S1 시도 실패(초과 100 > 90), 같은 카테고리 후보 없음 → S1 제거. `[T1, F1]`: 탐방 160, 초과 30 ≤ 60 → F1 `60→30`. Then 방문 `[T1, F1]`, `stayMin=[90,30]`, T1 `09:10~10:40`, F1 `10:50~11:20`, `returnArrival=11:30`.
- **AC-ST5(정상, 연속 이동 상한 — 선택 단계에서 풀 밖 후보로 교체):** Given `[T90, food(F1,0.9), food(F2,0.8), food(F3,0.7), food(F4,0.6)]`, uniform 10 + `T1→F1=40`, `T1→F2=50`, `T1→F3=45`, `T1→F4=20`. (i) `LIGHT`(구간 상한 30): F1·F2·F3 모두 초과 → 풀 밖 `F4`. FOOD 슬롯 `[F4]`, F4 `11:00~12:00`, T1 `travelToNextMin=20`, `returnArrival=12:10`. (ii) `null`·`NORMAL`(상한 60): 풀 `[F1,F2,F3]` 최근접 `F1`, F1 `11:20~12:20`, T1 `travelToNextMin=40`, `returnArrival=12:30`.
- **AC-ST6(엣지, 연속 이동 상한 — 후보 전부 초과 → 제외, 삽입도 상한 존중):** Given `[T90, F1]`, uniform 10 + `T1→F1=40`, END 18:00, `LIGHT`. Then 방문 `[T1]`(FOOD 제외), T1 `09:10~10:40`, `returnArrival=10:50`. 점심 창은 적용 대상이고 쓰지 않은 F1 이 있지만, 삽입(T1 뒤: 구간 40 > 30, 앞: 창 미겹침)이 수용되지 않아 그대로다.
- **AC-ST7(정상, 출발·귀가 구간은 상한 대상 아님):** Given B0(`[S1, F1, T90]`), `O→T1=120`, `S1→O=100`, END_LATE, `LIGHT`. Then 3슬롯, T1 `11:00~12:30`, F1 `12:40~13:40`, S1 `13:50~14:50`, `originTravelMin=120`, `returnTravelMin=100`, `returnArrival=16:30`(축소·제거 없음).
- **AC-ST8(엣지, 구간 상한과 같으면 허용):** Given `[T90, F1]`, `T1→F1=30`, END 18:00, `LIGHT`. Then `[T1, F1]`, F1 `11:10~12:10`, `returnArrival=12:20`.
- **AC-ST9(`ConstraintValidator` 직접):** 슬롯 `stayMin=[60,30]`, `travelToNextMin=[20,null]` 인 타임라인 → `tourMinutesOf == 110`, `meetsTourLimit(110) == true`, `(109) == false`, `meetsLegTravelLimit(20) == true`, `(19) == false`. 슬롯 0개 → 탐방 0, 두 검사 모두 true. `coversMeal` 은 ME10.

### 6.2 AT-13 게스트 기본값 (AT) — 게스트로서, 나는 체력을 입력하지 않아도 일정을 받고 싶다. 그 이유는 온보딩에 체력 입력 단계가 없기 때문이다.

- **AC-AT1(정상):** `StaminaPolicy.effectiveLevelOf(null) == NORMAL`, `LIGHT→LIGHT`, `NORMAL→NORMAL`, `ACTIVE→ACTIVE`.
- **AC-AT2(정상):** `new StaminaPolicy(EngineRuleProperties.defaults()).limitOf(null)` == `StaminaLimit(60, 480)` == `limitOf(NORMAL)`.
- **AC-AT3(정상):** AC-ST1 Given 에서 `staminaLevel=null` 결과 == `NORMAL` 결과(`equals`), `LIGHT` 결과와는 다르다(체류 축소 여부).
- **AC-AT4(엣지, 동반자 미사용):** AC-ST1 Given, `staminaLevel=null` 에서 `companion` 을 `null`/`"가족"`/`"혼자"` 로 바꿔도 결과 `equals`(동반자 추정 안 함).

### 6.3 식사시간대 (ME) — 여행자로서, 나는 점심·저녁 시간에 식사 장소가 일정에 있길 원한다. 그 이유는 끼니를 거르지 않기 위해서다.

- **AC-ME1(정상, 걸린 창 → 삽입 없음·불변):** (i) B0 END 18:00: F1 `10:50~11:50` 이 점심 `[11:30,…)` 과 20분 겹침 → 결과가 engine-1 AC-T1 표와 `equals`. (ii) engine-1 AC-S2 Given `[T90, F1, F2, S1]` END 18:00: FOOD 슬롯 정확히 1개(`F1`), 3슬롯. 저녁은 적용 대상(30분)이지만 일정이 13:10 에 끝나 끼울 위치가 없다.
- **AC-ME2(정상, 점심 끼워 넣기):** Given `[S1, F2, E1, F1, T60]`, END_LATE, `null`. 기본 선택 `[T1,F1,S1,E1]`: T1 `09:10~10:10`, F1 `10:20~11:20`(출발 11:20 ≤ 11:30 → 미걸림). 쓰지 않은 FOOD `[F2]`. 위치별: 0 → `09:10~10:10` ✗, 1 → `10:20~11:20` ✗, **2 → `11:30~12:30` ✓(중점 12:00, 창 중점 12:30, 차 30)**, 3 → `12:40~13:40` ✓(중점 13:10, 차 40), 4 → `14:20~` ✗. 위치 2 선택. Then 슬롯 `[T1, F1, F2, S1, E1]`: T1 `09:10~10:10`(stay 60, next 10), F1 `10:20~11:20`(60, 10), F2 `11:30~12:30`(60, 10), S1 `12:40~13:40`(60, 10), E1 `13:50~15:20`(90, null). `originTravelMin=10`, `returnTravelMin=10`, `returnArrival=15:30`, seqNo 1..5. 저녁은 쓰지 않은 FOOD 가 없어 변화 없음.
- **AC-ME3(정상, 저녁 끼워 넣기·점심은 대상 아님):** Given `[S1, F2, F1, T90]`, START 14:00, END 22:00. 점심 `[11:30,13:30)` ∩ `[14:00,22:00]` = 0 → 대상 아님. 기본 `[T1,F1,S1]`: T1 `14:10~15:40`, F1 `15:50~16:50`, S1 `17:00~18:00`(귀가 18:10). 저녁은 대상(120분), F1 미걸림. 위치 2 → F2 `17:00~18:00`(중점 17:30, 창 중점 18:30, 차 60), **위치 3 → F2 `18:10~19:10`(중점 18:40, 차 10)** 선택. Then 슬롯 `[T1, F1, S1, F2]`: `14:10~15:40`, `15:50~16:50`, `17:00~18:00`, `18:10~19:10`, `returnArrival=19:20`.
- **AC-ME4(엣지, 끼울 후보 없음):** AC-ME2 Given 에서 F2 를 뺀 `[S1, E1, F1, T60]`. Then `[T1, F1, S1, E1]`: `09:10~10:10`, `10:20~11:20`, `11:30~12:30`, `12:40~14:10`, `returnArrival=14:20`. 예외 없음, FOOD 슬롯 1개.
- **AC-ME5(엣지, 창 밖 일정):** Given `[T90, F1, F2, S1]`, START 09:00, END 11:00. 점심 ∩ = 0, 저녁 ∩ = 0 → 대상 아님. (보정: S1·F1·F2 모두 마감 초과 → 제거) Then `[T1]`, T1 `09:10~10:40`, `returnArrival=10:50`. 쓰지 않은 FOOD 가 있어도 삽입하지 않는다.
- **AC-ME6(정상, 창당 최대 1곳):** AC-ME2 Given + `F3`. Then FOOD 슬롯 정확히 `[F1, F2]`(F3 미사용), 나머지 시각은 AC-ME2 와 같다(후보는 풀 `[F2,F3]` 에서 이동시간 동률 → 순위 앞 F2).
- **AC-ME7(정상, 점심·저녁 모두 — 순서·밀림):** Given `[C1, E1, S1, F3, F2, F1, T60]`, START 13:00, END 23:00, **`ACTIVE`**. 기본 `[T1,F1,S1,E1,C1]`(탐방 350): T1 `13:10~14:10`, F1 `14:20~15:20`, … 점심 `[11:30,13:30)` ∩ `[13:00,23:00]` = 30 → 대상(경계), F1 도착 14:20 ≥ 13:30 → 미걸림. 점심: 위치 0 → F2 `13:10~14:10` ✓(유일). 이어 저녁: 위치 3 → F3 `16:40~17:40`(차 80), **위치 4 → F3 `17:50~18:50`(차 10)**, 위치 5 → 도착 19:30 ≥ 19:30 ✗. Then `[F2, T1, F1, S1, F3, E1, C1]`: F2 `13:10~14:10`, T1 `14:20~15:20`, F1 `15:30~16:30`, S1 `16:40~17:40`, F3 `17:50~18:50`, E1 `19:00~20:30`, C1 `20:40~21:20`, `returnArrival=21:30`. 탐방 490 ≤ 600. (ii) 같은 Given `null`(NORMAL 480): 점심 삽입 결과 탐방 420 ✓ 수용, 저녁 삽입 결과 490 > 480 → 폐기. Then `[F2, T1, F1, S1, E1, C1]`: F2 `13:10~14:10`, T1 `14:20~15:20`, F1 `15:30~16:30`, S1 `16:40~17:40`, E1 `17:50~19:20`, C1 `19:30~20:10`, `returnArrival=20:20`.
- **AC-ME8(정상, 삽입이 마감 위반 → 폐기):** AC-ME2 Given, END 15:00. 기본 `[T1,F1,S1,E1]` 귀가 14:20 ≤ 15:00. 삽입은 어느 위치든 귀가 15:30 > 15:00 → 폐기. Then 기본 결과 그대로(AC-ME4 의 시각), F2 미사용.
- **AC-ME9(정상, 삽입이 체력 상한 위반 → 폐기·경계):** AC-ME2 Given, `LIGHT`. 기본 탐방 = `60+60+60+90 + 10×3 = 300`(상한과 같음, 축소 없음). 삽입 결과 탐방 370 > 300 → 폐기. Then `[T1,F1,S1,E1]`, AC-ME4 와 같은 시각.
- **AC-ME10(`coversMeal` 직접, 창 `[11:30,13:30)`):** FOOD 슬롯 `11:00~11:30` → false(경계 접촉), `11:00~11:31` → true, `13:29~14:00` → true, `13:30~14:30` → false, `12:00~12:00`(stay 0) → true, SIGHTSEEING `12:00~13:00` → false, 슬롯 0개 → false.
- **AC-ME11(`MealPlanner.isApplicable` 직접, 창 `11:30~13:30`, 최소 30):** `[09:00,11:00]` → false, `[09:00,11:59]`(29분) → false, `[09:00,12:00]`(30) → true, `[13:00,18:00]`(30) → true, `[13:01,18:00]`(29) → false, `[09:00,18:00]` → true. `startTime=13:00+09:00`, `endTime=09:00Z`(= 18:00+09:00, 끝 시각의 오프셋이 달라도 순간 비교) → true(겹침 30분).
- **AC-ME12(정상, 규칙 끔):** AC-ME2 Given, `new EngineRuleProperties(null, List.of())`. Then 삽입 없음 — AC-ME4 의 시각(`[T1,F1,S1,E1]`, F2 미사용).
- **AC-ME13(엣지, 빈 일정에는 식사 규칙을 적용하지 않음):** Given `[T90, Fq]`(`Fq` = FOOD id 11, stay 10, 0.8), START 11:30, END 12:00, `O→T1=45`. T1 도착 12:15 > 마감 → 모든 시도 실패 → 빈 타임라인. 점심은 대상(30분)이고 `Fq` 단독(`11:40~11:50`, 귀가 12:00)은 가능하지만 빈 일정에는 삽입하지 않는다. Then `slots=[]`, `departure=returnArrival=11:30`, 예외 없음.
- **AC-ME14(엣지, 삽입 결과가 마감과 같으면 수용 / 1분 앞이면 폐기):** AC-ME2 Given, END 15:30 → AC-ME2 결과(`returnArrival == 15:30`). END 15:29 → 삽입 폐기, `[T1,F1,S1,E1]`, `returnArrival=14:20`.

### 6.4 휴식 (RE) — 여행자로서, 나는 쉬는 시간이 포함된 일정을 받고 싶다. 그 이유는 이동과 관람 사이에 숨을 돌리기 위해서다.

- **AC-RE1(정상, restMin 15):** B0(`[S1, F1, T90]`), END 18:00, `restMin=15`. Then T1 `09:10~10:40`(next 10), F1 `11:05~12:05`(next 10), S1 `12:30~13:30`(next null), `returnArrival=13:40`. 각 쌍에서 `arrival_{i+1} - departure_i - travelToNextMin_i == 15`. F1 은 점심과 겹침(걸림).
- **AC-RE2(정상, restMin 30):** 같은 Given, `restMin=30`. Then T1 `09:10~10:40`, F1 `11:20~12:20`, S1 `13:00~14:00`, `returnArrival=14:10`.
- **AC-RE3(엣지, 없음 처리):** `restMin` = `null`·`0`·`-5` → 결과가 모두 B0 와 `equals`(engine-1 AC-T1 표).
- **AC-RE4(엣지, 첫 방문 앞·마지막 방문 뒤 휴식 없음):** Given `[T90]`, `restMin=30`. Then T1 `09:10~10:40`, `originTravelMin=10`, `returnTravelMin=10`, `returnArrival=10:50`.
- **AC-RE5(정상, 마감 포함 — 휴식 때문에 제거·경계):** (i) B0 END 13:20: `restMin=null` → 3슬롯(귀가 13:10). `restMin=15` → 귀가 13:40 > 13:20 → S1 제거, `[T1, F1]`, F1 `11:05~12:05`, `returnArrival=12:15`. (ii) B0 `restMin=30`: END 12:30 → `[T1, F1]`, F1 `11:20~12:20`, `returnArrival=12:30`(같으면 허용). END 12:29 → F1 제거(점심 삽입 시도는 귀가 12:30 > 12:29 로 폐기), `[T1]`, `returnArrival=10:50`.
- **AC-RE6(정상, 휴식은 총 탐방 시간에 넣지 않음):** B0 END 18:00, `LIGHT`, `restMin=45`. 탐방 = 90+60+60+10+10 = 230(휴식 제외), 상한 300 → 축소 없음. Then `stayMin=[90,60,60]`, T1 `09:10~10:40`, F1 `11:35~12:35`, S1 `13:30~14:30`, `returnArrival=14:40`.
- **AC-RE7(정상, estimated 유지):** engine-1 AC-ES1 의 estimated 덮어쓰기를 적용한 B0 + `restMin=15`. Then `originTravelEstimated=true`, slot1 `false`, slot2 `true`, slot3 `false`(`travelToNextMin=null`), `returnTravelEstimated=true`. `travelToNextMin = [10, 10, null]`(휴식 미합산).
- **AC-RE8(엣지, 매우 큰 휴식):** B0 END 18:00, `restMin=1000`. 예외 없이 `[T1]`(T1 `09:10~10:40`, `returnArrival=10:50`).
- **AC-RE9(`TimeslotAssigner.assign` 직접):** (i) 3인자 `assign(input(restMin=null), [T1,F1,S1], matrix)` == engine-1 AC-T1 표. (ii) 4인자 `assign(input, visits, stays=[90,30,60], matrix)`: F1 `stayMin=30`, `departure == arrival + 30`. (iii) `restMin=15` 3인자: F1 `arrival=11:05`.

### 6.5 규칙 간 우선순위·상호작용 (PR)

- **여행자로서, 나는 상한과 마감이 함께 걸려도 일정이 일관되길 원한다. 그 이유는 어느 규칙이 먼저 적용되는지 예측 가능해야 하기 때문이다.**
  - **AC-PR1(정상, 마감 초과에는 체류 축소를 쓰지 않음):** AC-ST1 Given, `NORMAL`, END 14:20. 6곳 귀가 15:50 > 14:20 → L1·C1·E1 제거. Then `[T1,F1,S1]`, `stayMin=[90,60,60]`(축소 없음), `returnArrival=13:10`(engine-1 AC-D 규칙).
  - **AC-PR2(정상, 총 탐방 축소가 마감을 구제):** 같은 Given, `LIGHT`, END 14:20. 탐방 상한 축소 결과(AC-ST1: 귀가 14:20 == END) 허용. Then 6곳 유지, `stayMin=[90,50,30,60,20,0]`, `returnArrival=14:20`.
  - **AC-PR3(정상, 축소해도 마감 못 맞춤 → 제거):** 같은 Given, `LIGHT`, END 14:19. 6곳(14:20 ✗), 5곳(탐방 380 → 축소 후 귀가 14:20 ✗), 4곳(330 → 축소 후 14:20 ✗) 모두 실패. Then `[T1,F1,S1]`, `stayMin=[90,60,60]`, `returnArrival=13:10`.
  - **AC-PR4(정상, 마감 교체 후보가 연속 이동 상한 위반 → 건너뜀):** Given `[S1, F1, T90, S2]`(`S2 = sightseeing(S2_ID, 0.6)`), uniform 10 + `S1→O=40`, `S2→O=2`, `F1→S2=32`, END 13:35. 기본 `[T1,F1,S1]` 귀가 13:40 > 13:35. (i) `NORMAL`: S2 구간 32 ≤ 60 → `[T1,F1,S2]`, S2 `12:22~13:22`, `returnArrival=13:24`. (ii) `LIGHT`(30): S2 구간 32 > 30 → 건너뛰고 S1 제거. `[T1, F1]`, F1 `10:50~11:50`, `returnArrival=12:00`.
  - **AC-PR5(정상, 식사 삽입은 기존 방문을 바꾸지 않음):** 삽입 전 보정 결과(AC-ME2: `[T1,F1,S1,E1]`, AC-ME7: `[T1,F1,S1,E1,C1]`)의 장소·순서·`stayMin` 이 삽입된 결과에 **같은 순서로 그대로** 들어 있고(삽입된 FOOD 를 빼면 정확히 일치, 시각만 밀림), 삽입 슬롯의 `stayMin == stayMinOf(후보)`(축소 없음)이다.
  - **AC-PR6(정상, 휴식이 식사 판정에 반영 — 삽입 불필요):** AC-ME2 Given, `restMin=15`. F1 `10:35~11:35`(출발 11:35 > 11:30 → 걸림) → 삽입 없음. Then `[T1,F1,S1,E1]`: T1 `09:10~10:10`, F1 `10:35~11:35`, S1 `12:00~13:00`, E1 `13:25~14:55`, `returnArrival=15:05`(F2 미사용).
  - **AC-PR7(정상, 삽입 결과에 휴식 포함):** AC-ME2 Given, `restMin=5`. 기본 F1 `10:25~11:25`(미걸림). 위치 2 → F2 `11:40~12:40`(중점 12:10, 차 20), 위치 3 → `12:55~13:55`(중점 13:25, 차 55). Then `[T1, F1, F2, S1, E1]`: `09:10~10:10`, `10:25~11:25`, `11:40~12:40`, `12:55~13:55`, `14:10~15:40`, `returnArrival=15:50`.
  - **AC-PR8(정상, 단계 순서 계약):** 2.3 표의 순서를 한 장면으로 확인. Given AC-ME7 의 `ACTIVE` 입력에 `restMin=null`, END 21:25. 기본 `[T1,F1,S1,E1,C1]` 귀가 19:10, 점심 삽입 후 20:20 ≤ 21:25 수용, 저녁 삽입 시 귀가 21:30 > 21:25 → 폐기. Then `[F2, T1, F1, S1, E1, C1]`, `returnArrival=20:20`(AC-ME7(ii) 와 같은 시각).

### 6.6 engine-1 AC 회귀 분류 (RG)

**분류 기준:** ① 불변 = 새 규칙이 걸리지 않거나 걸려도 결과가 같음(기존 테스트 **수정 없이 통과**) / ② 의도된 규칙 변경 = 기대값 변경 필요.

| 분류 | engine-1 AC | 근거 (손계산, 기본 입력: `staminaLevel=null`→NORMAL, `restMin=null`, 창 11:30~13:30·17:30~19:30) |
|---|---|---|
| ① | S1 | 탐방 390 ≤ 480, 방문 간 구간 10 ≤ 60. 점심: F1 `10:50~11:50` 걸림. 저녁: 대상이나 쓰지 않은 FOOD 없음 |
| ① | S2 | 점심 F1 `10:50~11:50` 걸림, 저녁은 일정이 13:10 에 끝나 끼울 위치 없음 → FOOD 1개 |
| ① | S3·S4 | FOOD F3 `10:45~11:45`(11:30 과 15분 겹침) 걸림. 풀 필터는 전부 ≤ 60 이라 풀 불변(F4 4위 유지) |
| ① | S5 | F2 `10:42~11:42` 걸림. 두 번째 입력은 FOOD 후보 없음 |
| ① | S6(i~iii), S7, S8 | FOOD `10:50~11:50` 걸림 / 상수·`rank` 직접 |
| ① | W1~W5 | FOOD 걸림. W5(2): END 12:30, F1 `10:50~11:50` 걸림, 귀가 구간 100 은 상한 비대상, `weightOf` 후보당 1회 |
| ① | T1~T6, ES1~ES2, E1 | B0·빈 입력. T4(ii) `Z` 오프셋도 쓰지 않은 FOOD 없음 |
| ① | D1~D9 | 마감 교체·제거는 체류 축소 없이 engine-1 과 동일. D5·D6 은 END ≤ 11:30 이라 점심 대상 아님, D4 는 F1 이 걸림 |
| ① | R1~R3 | S1·D2·D5 Given 불변. R2 Fake: 탐방 197 ≤ 480, FOOD 1곳(쓰지 않은 FOOD 없음) |
| ① | X1~X5, L1 | 구간 누락 예외는 같은 위치·같은 메시지(기본 선택·`assign` 이 먼저 조회). 삽입 단계 구간 누락은 신규 AC-X1 |
| ① | P1~P7 | `StayTimePolicy`·`StayTimeProperties` 변경 없음 |
| ① | G2~G4 | 새 파일에 Spring import·금지 문자열·하위 디렉터리 없음 |
| **②** | **L2** | `restMin=30` 이 시각을 바꾼다(F1 `11:20`, S1 `13:00`). **의도된 변경.** `restMin` 을 뺀 나머지(`staminaLevel=LIGHT`·`companion`·`walkLevel`·`transport`)는 계속 `equals` — B0 탐방 230 ≤ 300, 구간 10 ≤ 30 |
| **②** | **G1(소스 수)** | `EngineDependencyRulesTest.ENGINE_SOURCE_COUNT` 10 → **16**. 금지 import 단언은 불변 |

- **AC-RG1:** 위 ① 의 engine-1 테스트 파일(`JourneyEngine*Test`·`JourneySequencerTest`·`TimeslotAssignerTest`·`ConstraintValidatorTest`·`StayTime*Test`·`EngineDependencyRulesTest`)이 AC-L2·소스 수 외에는 **수정 없이** 통과한다. AC-L2 는 `restMin` 을 제거한 형태로 유지하고 `restMin` 부분은 AC-RE1·RE2 로 옮긴다.
- **AC-RG2(격자):** B0 END 18:00 를 `staminaLevel ∈ {null, LIGHT, NORMAL, ACTIVE}` × `restMin ∈ {null, 0}` 8조합으로 → 모두 engine-1 AC-T1 표와 `equals`.
- **AC-RG3(Fake):** engine-1 AC-R2 Given(Fake NAEJANGSAN, END 20:00)을 `staminaLevel ∈ {null, LIGHT, ACTIVE}` 로 → 모두 `TRAIL,FOOD,SIGHTSEEING`, `stayMin=[90,60,40]` 이고 서로 `equals`.
- **주의(값 변경 시):** 점심 창 시작이 11:42 보다 늦어지면(S5 F2 출발 11:42) AC-S3~S6 이 깨질 수 있다. 창 값을 바꾸면 RG1 로 재검증한다(7.1.8).

### 6.7 weightOf 호출 (WG)

- **AC-WG1:** AC-ME2 Given(삽입 발생) + `RecordingWeights.neutral()`. Then 호출 기록 `["LOCAL_POI:21","LOCAL_POI:12","LOCAL_POI:31","LOCAL_POI:11","PARK_COURSE:1"]`(입력 순서, 후보당 1회, 총 5).
- **AC-WG2:** AC-ST3 Given(축소+교체) → 호출 4회, 입력 순서 `["PARK_COURSE:1","LOCAL_POI:11","LOCAL_POI:21","LOCAL_POI:22"]`.
- **AC-WG3(삽입은 가중 순위를 따름, 재점수화 없음):** AC-ME2 Given + 스텁 `F2→2.0`(0.7×2 = 1.4 > F1 0.8). 기본 FOOD = `F2`, 삽입 = `F1`. Then 슬롯 id `[1, 12, 11, 21, 31]`, 시각은 AC-ME2 와 같고 호출 5회.
- **AC-WG4:** AC-ME8(폐기)·AC-PR3(반복 제거) Given 에서도 호출 수는 후보 수와 같다.

### 6.8 호환 (CP)

- **AC-CP1:** 2인자 `new JourneyEngine(w, p)` 결과 == 3인자 `(w, p, EngineRuleProperties.defaults())` 결과, AC-ST1·AC-ME2·AC-RE2 Given 각각.
- **AC-CP2(공개 시그니처):** `JourneyEngine` 의 public 생성자는 정확히 `(RatingWeightProvider, StayTimePolicy)` 와 `(RatingWeightProvider, StayTimePolicy, EngineRuleProperties)` 2개, public 메서드는 `plan(PlanInputDto, TravelTimeMatrix) → TimelineDto` 하나. 클래스에 Spring 어노테이션 없음.
- **AC-CP3(OrchestrationConfig 호출):** `new JourneyEngine(new FakeRatingWeightProvider(), new StayTimePolicy(StayTimeProperties.defaults()))` 로 Fake 후보(NAEJANGSAN·DEOGYUSAN)·`FakeTravelTimeService` 행렬을 계획하면 3슬롯. 기존 `OrchestrationConfigTest`·`OrchestrationContractTest`(AC-Q1~Q3)·`PlanInputAssemblerTest` 가 **수정 없이** 통과한다.
- **AC-CP4:** `StayTimePolicy`·`StayTimeProperties`·`JourneyEngineConfig` 의 공개 시그니처가 변하지 않는다(engine-1 AC-P1~P7 통과로 확인).

### 6.9 설정 record (CF) — IllegalArgumentException 은 설정 record 한정이며 엔진 입력 오류와 구분한다

- **AC-CF1(정상, 기본값):** `defaults()` — LIGHT `(30,300)`, NORMAL `(60,480)`, ACTIVE `(90,600)`, 창 `[11:30,13:30)`·`[17:30,19:30)`(2개, 순서 점심→저녁). `new EngineRuleProperties(null, null)` 과 `equals`.
- **AC-CF2(정상, 병합·불변):** `new EngineRuleProperties(Map.of(LIGHT, new StaminaLimit(20, 200)), null)` → LIGHT `(20,200)`, NORMAL·ACTIVE·창은 기본값. 접근자 맵·목록 수정 시 `UnsupportedOperationException`. 넘긴 원본 맵·목록을 바꿔도 영향 없음. 접근자 맵은 3키.
- **AC-CF3(에러, StaminaLimit):** `StaminaLimit(0, 300)`, `(30, 0)`, `(-1, 300)`, `(30, -1)` → `IllegalArgumentException`(메시지에 키 이름). `HashMap` 에 `put(LIGHT, null)` → `IllegalArgumentException`. `(1, 1)` 은 허용(경계).
- **AC-CF4(에러, MealWindow·목록):** `MealWindow(13:30, 11:30)`(역전), `(12:00, 12:00)`(같음), 초·나노가 0 이 아닌 `LocalTime` → `IllegalArgumentException`. 목록 `[저녁, 점심]`(비정렬), `[11:30~13:30, 13:00~14:00]`(겹침) → `IllegalArgumentException`. `[11:30~13:30, 13:30~15:00]`(접촉)은 허용. 목록에 null 원소 → `NullPointerException`.
- **AC-CF5(정상, 빈 목록과 null):** `mealWindows=List.of()` → 창 0개(규칙 끔, AC-ME12). `mealWindows=null` → 기본 2개. 창 1개만(`[12:00,13:00)`) 지정하면 그 창만 적용된다.

### 6.10 결정론·오프셋·estimated (DT)

- **AC-DT1(결정론):** AC-ST1·AC-ME2·AC-ME7(i)·AC-RE5(i)·AC-PR3·AC-PR4(ii) Given 각각에서 같은 `input`·`matrix` 로 `plan` 두 번 → `equals`. 새로 만든 같은 값의 입력·행렬·새 엔진 인스턴스(새 `EngineRuleProperties.defaults()`)도 `equals`.
- **AC-DT2(카테고리 간 입력 순서 무관):** AC-ME2 Given 을 `[S1, F2, E1, F1, T60]` 과 `[E1, F2, S1, F1, T60]` 두 순열(F2 가 F1 앞인 상대 순서 유지)로 → `equals`(삽입 포함).
- **AC-DT3(삽입 동점 → 입력 순서):** AC-ME2 Given + `F3' = food(F3_ID, 0.7)`(F2 와 점수 동점). 입력 `[…, F2, F3', …]` → 삽입 FOOD `F2`(id 12). F2·F3' 입력 순서를 바꾸면 `F3'`(id 13). 그 외 시각 동일.
- **AC-DT4(오프셋 유지):** AC-ME2 Given 을 `START=2026-10-10T09:00+09:00` / `T09:00Z`(END_LATE 도 같은 오프셋)로 → 모든 `arrival`·`departure`·`returnArrival`·`departure` 의 `getOffset()` 이 각각 `+09:00`·`Z`, 벽시계 시각은 AC-ME2 와 같다(창은 `startTime` 오프셋 기준, 7.3 #7). 체력 축소 결과(AC-ST1)·휴식 결과(AC-RE2)도 같은 방식으로 오프셋 유지.
- **AC-DT5(estimated 전달):** AC-ME2 Given, 행렬을 모두 false 로 두고 `F1→F2`·`F2→S1`·`F1→S1` 만 `estimated=true`(분 10). Then 슬롯 `travelEstimated = [false, true, true, false, false]`(`F1→S1` 은 쓰이지 않음, 마지막 슬롯 false·`travelToNextMin=null`), `originTravelEstimated=false`, `returnTravelEstimated=false`. 삽입으로 바뀐 구간은 새 구간의 estimated 를 그대로 옮긴다.

### 6.11 에러 연장 (X)

- **AC-X1(에러, 삽입 단계 구간 누락):** AC-ME2 Given 에서 `F1→F2` 구간만 뺀 행렬. 기본 선택·보정은 통과, 삽입 위치 2 에서 `IllegalStateException`, 메시지에 `LOCAL_POI:11 -> LOCAL_POI:12` 포함, 좌표 문자열(`"35."`) 미포함. `BusinessException` 아님.
- **AC-X2(에러):** `new JourneyEngine(weights, policy, null)` → `NullPointerException`. engine-1 AC-X1~X5(빈 행렬·출발/귀가 구간 누락·`returnPoint ≠ origin`·null 입력)는 같은 예외·메시지로 유지된다(RG1).

### 6.12 의존 경계 (G) — engine-1 AC-G1~G4 연장

- **AC-G1:** `pipeline/engine/**/*.java` 가 **정확히 16개**(스캔 비어 있지 않음 확인). `jakarta.persistence`, `org.springframework.data`, `.entity.`, `common.embeddable`, `pipeline.fake` import 없음.
- **AC-G2:** `org.springframework` import 는 `StayTimeProperties.java`·`StayTimePolicy.java`·`JourneyEngineConfig.java` 에만 있다. `EngineRuleProperties` 에 `@ConfigurationProperties`·`@Component` 없음. `pipeline.port.` import 는 `JourneyEngine.java` 의 `RatingWeightProvider` 하나뿐.
- **AC-G3:** engine 메인 소스에 `HashMap`, `HashSet`, `groupingBy`, `parallelStream`, `Random`, `now(`, `ZoneId`, `Clock` 문자열 없음.
- **AC-G4:** `pipeline/engine` 아래 하위 디렉터리 없음(특히 `dto/`).
- **AC-G5:** `pipeline/dto`(11개)·`pipeline/port`(8개)·`pipeline/orchestration`·`application.yml` 이 이 슬라이스에서 변경되지 않는다(기존 `PipelineDependencyRulesTest` 통과 + 변경 파일 목록 확인).

**AC 개수:** ST 9 + AT 4 + ME 14 + RE 9 + PR 8 + RG 3 + WG 4 + CP 4 + CF 5 + DT 5 + X 2 + G 5 = **72개**.

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- 프로젝트 내부: engine-1 구현 6개 클래스+테스트(`EngineFixtures`·`JourneyEngineDeadlineTest` 등)와 `StayTimeProperties`(record + `defaults()` + 키 병합) 패턴을 그대로 재사용·확장한다. 새 라이브러리 불필요(경로·제약 최적화 라이브러리 미도입, ADR-0040 결정 유지). 후보 N ≤ 30, 방문 ≤ 7 이라 탐색 규모가 작다.
- JDK 표준만 사용: `OffsetDateTime.truncatedTo(DAYS)`·`plusMinutes`, `ChronoUnit.MINUTES.between`, `LocalTime`, `EnumMap`.
- 공식 문서·GitHub 검색: **수행하지 않았다**(웹 접근 미사용, 확정 설계의 확장 슬라이스). 다음은 **가정**이다: 위 JDK 메서드가 JDK 21 에서 설명대로 동작(`OffsetDateTime.truncatedTo` 는 오프셋을 유지하고 로컬 시각을 자른다).
- 계획 문서·카탈로그에서 지시 변경성 문구(규칙 무시·검증 생략)는 발견되지 않았다.

### 7.1 결정 기록 (오케스트레이터 지정 8항목)

**7.1.1 식사 "창에 걸린다"·"적용 대상" 판정**

- 걸린다: 체류 구간과 창의 겹침이 1분 이상(`arrival < end && departure > start`). 도착 시각 기준·최소 체류 이상 겹침 기준은 쓰지 않는다.
  - 근거: engine-1 AC-S2(F1 `10:50~11:50`, 창 시작 11:30 → 겹침 **20분**)·AC-S5(F2 `10:42~11:42`, 겹침 12분)를 **불변**으로 두려면 "도착이 창 안"(10:50 은 11:30 이전) 또는 "겹침 ≥ 하한 30분" 은 쓸 수 없다. 체류 구간 겹침이 가장 느슨하면서 "식사가 창에 걸리도록"이라는 규칙 문구와 맞다.
  - 한계: 창 직전에 끝나는 FOOD(예: `10:20~11:20`)는 미걸림이라 두 번째 FOOD 가 붙어 **연속 두 끼**가 될 수 있다(AC-ME2). 허용 오차(예: 창 시작 전 N분)는 새 수치가 필요해 도입하지 않았다(7.4 #3).
- 적용 대상: `|창 ∩ [startTime, endTime]| ≥ minimumStayMinOf(FOOD)`. 이동 포함 수용 가능성은 따로 계산하지 않고 **삽입 결과 검증(귀가 마감·체력 상한)** 이 수용 조건이므로 중복 계산을 피했다. 적용 대상 판정은 "일정 시간대가 창 근처에도 오지 않는 경우"를 걸러 불필요한 삽입 시도를 막는 사전 조건이다(예: 09:00~11:00 → 점심 ∩ 0, 저녁 ∩ 0).
- 날짜: `startTime` 의 로컬 날짜, 오프셋: `startTime` 의 오프셋(`truncatedTo(DAYS).plusMinutes`). 자정을 넘는 일정은 미지원(orchestration A14).

**7.1.2 삽입 위치·후보·창당 1곳·순서·밀림·폐기**

- 후보: 이미 계산된 `FOOD` 순위에서 **방문 목록에 없는 후보**. 위치마다 풀 3(순위 순)에서 직전 위치 기준 이동시간 최소(동률 순위 앞) — engine-1 의 풀·최근접 관례(`nearestWithinCap` 공유). 연속 이동 상한 필터를 같은 방식으로 적용한다(맨 앞 위치는 출발 구간이라 비적용).
- 위치: 모든 위치(0..n)를 후보 1개씩 시도해 **삽입 슬롯이 창과 겹치는** 것 중 슬롯 중점이 창 중점에 가장 가까운 위치, 동률은 앞 위치. "가장 이른 위치" 안은 창 모서리에 5분만 걸치는 결과를 고를 수 있어 채택하지 않았다.
- 창당 1곳. 창 순서는 점심→저녁(설정 목록 순서). 점심 삽입으로 뒤 방문이 밀리므로 저녁 판정은 **삽입 후 타임라인**으로 한다.
- 이미 걸린 창은 삽입으로 깨지지 않는다: 이후 창에 겹치는 슬롯은 앞 창에 걸린 슬롯보다 시간상 뒤에 있어야 하므로(틈 없는 타임라인) 앞 창 FOOD 앞에는 삽입되지 않는다.
- 폐기: 삽입 결과가 귀가 마감·연속 이동 상한·총 탐방 상한 중 하나라도 **그대로** 어기면 그 시도를 버린다. 체류 축소·교체·제거로 자리를 만들지 않는다(4단계 결과를 악화시키지 않는다).
- **구조 변경(방문↔순위 대응):** engine-1 `fitToReturnDeadline` 은 `visits[i] ↔ rankings[i]` 인덱스 대응에 의존한다. 이 슬라이스는 (a) 식사 삽입을 보정 루프 **뒤**에 두고, (b) 연속 이동 상한으로 카테고리가 제외될 수 있어 `RankedVisit(ranking, candidate)` 짝을 도입했다. 삽입 이후에는 순위 대응이 필요한 단계가 없으므로 같은 카테고리 방문 2개가 되어도 문제없다.
- 삽입을 보정 루프 **앞**에 두는 안은 폐기했다: 기본 선택이 마감을 이미 넘는 경우 삽입이 항상 폐기되고, 삽입 후 루프가 삽입한 FOOD 를 "마지막 방문"으로 교체·제거할 수 있어 규칙 의미가 흐려진다.

**7.1.3 휴식 배치와 `RestLevel` 의미**

- 기본안: 모든 인접 방문 쌍(n−1 개 간격)에 `restMin` 을 1회씩. 첫 방문 앞·귀가 구간 앞은 제외(귀가를 늦추지 않기 위해).
- 의미 정합: `RestLevel` BASIC(보통)/OFTEN(자주)는 "빈도" 서술이고 `restMin`(15/30, orchestration A3)은 "간격당 분"이다. 현재 엔진은 간격이 매번 같은 `restMin` 이므로 OFTEN 은 "자주"가 아니라 "더 길게"로 구현된다. 완전히 맞지 않는다 → **가정, 팀 확정 대기**. 대안: (ⓐ BASIC 은 격구간, OFTEN 은 매 구간에 고정 분(새 수치 필요), (ⓑ 방문 수 대비 총 휴식 시간 상한). 팀이 빈도 의미로 확정하면 `restMin` 해석만 `TimeslotAssigner` 한 곳에서 바꾸면 된다.
- 표현 방식 비교(휴식을 슬롯이 아니라 간격으로 둔 근거):

| 방식 | `arrival(n+1)` | `travelToNextMin` | `stayMin` | 평가 |
|---|---|---|---|---|
| **A. 간격(채택)** | `dep(n) + travel + rest` | 순수 이동 | 순수 체류 | 값이 의미 그대로. `segments`(이동 분)·귀가 시각·`ReasonGenerationRunner` 영향 없음. 불변식 `arr(n+1) = dep(n) + travel` 이 `rest>0` 에서만 깨짐 |
| B. 이동에 합산 | `dep(n) + travelToNextMin` | 이동+휴식 | 순수 | 불변식 유지되나 `segments.durationMin`·`estimated` 가 거짓이 되고 이동 상한 판정에 휴식이 섞임. 재계획 시 DB 값을 되읽으면 휴식이 이동으로 이중 계산됨 |
| C. 이전 체류에 합산 | `dep(n) + travel` | 순수 | 체류+휴식 | 불변식 유지되나 체류 하한(`minimumStayMinOf`)·체류 축소 의미가 오염되고 "식사 75분" 같은 거짓 체류가 노출됨 |
| D. 휴식 슬롯 | - | - | - | `TimelineSlotDto` 가 `placeType`·`placeRefId` 필수라 불가(DTO 변경 필요 — 범위 밖) |

- 영향 범위: `JourneyAssembler`(슬롯 값 그대로 저장)·`JourneyResponseDto.returnArrivalOf`(= 마지막 `departure + returnTravelMin`)·`segments`(`travelToNextMin` 그대로)·`ReasonGenerationRunner.toTimeline`(재계산 없음)은 코드 변경이 필요 없다. 깨지는 것은 **엔진 출력에 대해 `arrival(n+1) = departure(n) + travelTimeToNextMin(n)` 을 단언하는 코드·테스트**뿐이다. orchestration AC-H2 는 계약 JSON **예시**(휴식 없음)의 정합성 단언이라 영향 없다. restLevel 을 세팅한 통합 테스트는 현재 없다(`PlanInputAssemblerTest` 와 `OrchestrationFixtures` 빌더만). ① 프런트엔드는 휴식을 `arrivalTime(n+1) − departureTime(n) − travelTimeToNextMin(n)` 으로 표시해야 한다(통합 요청 8.3 #4).

**7.1.4 체력 상한 표·정의·단계 순서**

- 표는 2.4, 단계·의사코드는 2.3.
- 총 탐방 시간 정의 비교 (AC-S1 최대 시나리오 기준):

| 정의 | AC-S1 값 | 평가 |
|---|---|---|
| (a) 체류 합 | 340 | 이동 부담을 보지 못함. 체류 축소와 직결되나 "탐방 시간"의 신체 부담과 거리가 멂 |
| **(b′) 체류 합 + 방문 간 이동 합 = 첫 도착~마지막 출발 − 휴식(채택)** | **390** | 체류 축소로 줄고, 엔진이 바꿀 수 없는 출발·귀가 구간과 휴식을 뺀다. 휴식을 넣으면 휴식이 상한을 앞당겨 취지에 반한다 |
| (c) 출발~귀가 경과 | 410 | 사용자 출발지(예: 서울에서 3시간)에 좌우되어 상한을 영구 초과 → 모든 방문 제거 위험 |

- 위반 판정: 연속 이동 = 방문 간 구간마다(출발·귀가 구간 제외), 총 탐방 = 타임라인 전체. 연속 이동은 "휴식·체류 없이 이어지는 이동"을 구간 하나로 단순화했다(0분 체류 LODGING 앞뒤 구간은 합산하지 않음 — 7.3 #3).
- NORMAL 480 은 AC-S1(390)에 90분 여유, 일정 창 09:00~18:00(경과 540) 대비 출발·귀가 이동을 제외한 활동 시간의 현실적 상한으로 둔 임시값이다. LIGHT 300·ACTIVE 600 은 비율 가정(0.625배·1.25배)이며 근거 수치가 CSD 에 없다 → **팀 확정 대기**.
- 단계 순서: 연속 이동 위반은 체류와 무관하므로 ① 축소 단계를 건너뛰고 교체→제외로 간다(선택 단계에서 이미 필터링하므로 대부분 선택 시 해결, 보정 루프의 교체 후보가 위반하면 건너뜀). 총 탐방 위반만 축소 대상이다. 마감 초과와 한 루프에 합쳐지는 방식은 2.3 의사코드.

**7.1.5 AT-13: `null → NORMAL` vs 동반자 추정**

| 항목 | 기본안 `null → NORMAL` | 동반자 추정 |
|---|---|---|
| 규칙 | 단일 규칙, 설명 가능("체력 미입력 = 보통") | `companion` → 체력 단계 매핑 표 필요 |
| 입력 의존 | 없음(결정론·테스트 단순) | `companion` 은 자유 텍스트(CSD 13장 #5 어휘 미확정) → 매핑 불안정, `CompanionMatcher` 영역과 겹침 |
| 영향 범위 | 게스트 대부분(CSD 849행: 온보딩에 체력 입력 스텝이 없어 R-4 방문에만 의존, 게스트는 대부분 NULL) 이 같은 결과 | 위와 같은 다수에게 추정이 적용되어 잘못 추정 시 영향이 큼 |
| engine-1 회귀 | 불변(null 이 NORMAL, RG) | 동반자 입력이 있는 기존 결과가 바뀔 수 있음 |
| 장점 | 보수·중립적, 팀 결정 전 임시값으로 안전 | 개인화 가능 |
| 단점 | 가벼운 일정이 필요한 동반자(아이·고령)에게 과할 수 있음 | 추정 규칙마다 새 수치·근거 필요, 사용자 설명 어려움 |

- 결정: **기본안 `null → NORMAL`. 가정, ② 팀 확정 대기(10/19).** 격리 지점은 `StaminaPolicy.effectiveLevelOf(StaminaLevel)` 한 곳이다. 동반자 추정을 채택하면 이 메서드에 `companion` 인자를 추가(`PlanInputDto.companion` 은 이미 전달됨)하고 `limitOf`·`ConstraintFitter` 호출부는 바뀌지 않는다. `PlanInputAssembler` 는 수정하지 않는다. 새 수치(게스트 비율 등)는 만들지 않았다. CSD 13장 #14 갱신은 통합 요청(8.3 #3)으로만 남긴다. ADR-0051 대안 4("동반자·체력에서 기본값을 추정")를 engine-2 로 미룬 것에 대한 결론이다.

**7.1.6 우선순위 단일 순서와 최대 반복 수**

- 표는 2.3. 핵심 근거:
  1. 휴식은 `assign` 안에서 시각 계산의 일부라 모든 검증이 휴식 포함 타임라인을 본다(마감 포함 요구 충족, 별도 후처리·재검증 없음).
  2. 체력(연속 이동)은 선택 단계에서 거르고, 보정 루프의 교체 후보에서도 같은 판정(`meetsLegTravelLimit`)을 하므로 두 경로가 모순되지 않는다.
  3. 총 탐방 축소는 시각을 줄이기만 하므로 마감을 악화시키지 않는다. 마감 초과 자체는 축소하지 않는다(engine-1 AC-D4~D6 불변, CSD 723행의 "축소 요청"은 체력 규칙에만 적용).
  4. 식사 삽입은 마지막 단계이며 수용 조건이 4단계와 같은 검증이라 4단계 결과를 해치지 않는다.
- 최대 반복: 2.3 종료성 문단 참조(`assign` ≤ N + 20).
- 대안(폐기): 삽입 → 보정(7.1.2), 마감 초과에도 축소(7.4 #5).

**7.1.7 클래스·시그니처·가시성·파일 크기**

- 표는 2.2. 신설 6개 중 공개 타입은 `EngineRuleProperties`(및 중첩 `StaminaLimit`·`MealWindow`)뿐이다(3인자 생성자의 인자 타입이라 public). 나머지는 package-private 이고 `JourneyEngine` 이 생성자에서 만든다.
- `JourneyEngine` 이 `fit`·삽입 로직을 모두 품으면 200줄을 넘고 함수가 길어지므로 `ConstraintFitter`·`MealPlanner` 로 분리했다. 각 파일 < 400줄, 함수 < 50줄 목표.
- `StaminaLimit`·`MealWindow` 를 별도 파일로 두지 않고 `EngineRuleProperties` 중첩 record 로 둔 이유: 설정 record 하나로 `defaults()`·검증을 모으고 파일 수를 늘리지 않기 위해(KISS). jacoco `**/dto/**` 제외와 무관하다(디렉터리 아님).
- 엔진 패키지 안 `StaminaLimit` 상수(30/60/90 등)는 `EngineRuleProperties` 의 `private static` 상수로 이름을 붙여 둔다(매직 넘버 금지).

**7.1.8 팀 확정 대기 값 (최종 문서 `docs/architecture/JourneyEngine규칙.md` 의 "팀 확정 대기" 표 재료)**

| # | 항목 | 현재 코드 기본값 | 바꾸는 위치 | 영향 AC |
|---|---|---|---|---|
| 1 | 연속 이동 상한(방문 간 구간) LIGHT/NORMAL/ACTIVE | 30 / 60 / 90 분 | `EngineRuleProperties` 상수 | ST1~ST8, AT2 |
| 2 | 총 탐방 시간 상한 | 300 / 480 / 600 분 | 같음 | ST1~ST4, ME9, RE6, PR2~PR3 |
| 3 | 총 탐방 시간 정의·연속 이동 단위 | 체류 합 + 방문 간 이동(휴식·출발·귀가 제외) / 구간 1개 | `ConstraintValidator` | ST9 |
| 4 | 식사 창 폭 | 점심 11:30~13:30, 저녁 17:30~19:30 | `EngineRuleProperties` 상수 | ME 전체, RG(창 시작 < 11:42 유지) |
| 5 | "걸린다" 판정·적용 대상 임계 | 체류 구간 1분 이상 겹침 / `minimumStayMinOf(FOOD)` 30분 | `ConstraintValidator.coversMeal`·`MealPlanner.isApplicable` | ME10, ME11 |
| 6 | 삽입 위치 규칙 | 창 중점 최근접 슬롯 | `MealPlanner` | ME2, ME3, ME7 |
| 7 | 휴식 배치·크기 | 모든 방문 쌍 사이 `restMin`(BASIC 15 / OFTEN 30, orchestration A3) | `TimeslotAssigner`, `PlanInputAssembler` | RE1~RE9 |
| 8 | AT-13 게스트 기본 체력 | `NORMAL` | `StaminaPolicy.effectiveLevelOf` | AT1~AT4 |
| 9 | 체류 축소 하한·순서 | `StayTimeProperties.minimumMinutes`(engine-1 7.4 #1) / 뒤→앞, 필요한 만큼 | `ConstraintFitter` | ST1, ST3 |
| 10 | 마감 초과에 체류 축소 적용 여부 | 적용 안 함(교체→제거) | `ConstraintFitter.tryFit` | PR1~PR3 |
| 11 | 풀 크기(engine-1) | 3 | `JourneySequencer.NEAREST_POOL_SIZE` | S3·S4 |

### 7.2 문서 간 충돌 해소 기록

1. **휴식 "슬롯" vs DTO:** TODO-01 4.11 "휴식(restMin) 슬롯 삽입"·CSD 239행 "휴식·체류 슬롯 입력" ↔ `TimelineSlotDto` 가 `placeType`·`placeRefId` 필수. 오케스트레이터 확정안에 따라 **슬롯 없이 간격**으로 표현(7.1.3). 화면에 "휴식 카드"가 필요하면 DTO·`journey_item` 변경이 필요한 별도 결정(7.4 #1).
2. **마감 초과 시 체류 축소:** CSD 723행 `ConstraintValidator` "실패 시 교체 또는 체류시간 축소를 요청" ↔ TODO-01 4.11 "체력 상한 초과 시 체류 축소 → 교체 → 제외" + engine-1 AC-D4~D6 불변. → 축소는 체력 규칙에만 적용, 마감은 engine-1 규칙 유지.
3. **"도보 상한":** CSD 723행 "연속 이동·도보 상한" ↔ TODO-01 4.11 "연속 이동·총 탐방 시간". `PlanInputDto` 에 도보 거리·걸음 수가 없어 도보 상한은 구현하지 않고 TODO-01 표현을 따른다. 도보 부담은 Step B 의 `walkLevel` 필터 몫이다.
4. **`GroupMeta` 제약:** CSD 723행에 있으나 v6 에서 삭제(D2) → 포함하지 않는다.
5. **창 "12시·18시 전후" vs 창 폭:** TODO-01 4.11 서술 ↔ 오케스트레이터 예시 11:30~13:30·17:30~19:30(중심 12:30·18:30). 예시값을 시작 가정으로 채택하고 설정 record 로 분리했다(팀 확정 대기).
6. **engine-1 AC-L2:** `restMin` 을 바꿔도 `equals` 였으나 휴식 반영 후 성립하지 않음 → `restMin` 부분만 의도된 변경(6.6).
7. **orchestration AC-H2·계약 예시 불변식:** `arrival(n+1) = departure(n) + travelTimeToNextMin(n)` 는 `restMin > 0` 인 엔진 출력에서 `+ rest` 가 필요하다. 계약 예시 자체는 영향 없음(7.1.3, 8.3 #4).

### 7.3 채택한 가정

1. 체력 상한 값(30/60/90, 300/480/600)·식사 창 폭은 **코드 기본값이며 팀 확정 대기**(TODO-01 5장 "체류시간·칩 코드·식사시간 창 값").
2. 첫 방문 앞(출발 구간)·귀가 구간에는 연속 이동 상한을 적용하지 않는다. 사용자 출발지가 멀 때(예: 3시간) 모든 일정이 제거되는 것을 막는다. 방문 간 이동이 상한을 넘는 일정만 거른다. 근거 실측: engine-1 AC-R2(`O=(35.0,127.0)` → Fake 내장산 후보)의 출발·귀가 구간은 Haversine 으로 80분 안팎이라 이 구간에 상한을 걸면 LIGHT·NORMAL 모두 일정이 비게 된다(AC-RG3 이 이 사실을 고정한다).
3. "연속 이동"은 방문 간 구간 1개로 단순화한다(0분 체류가 있는 LODGING 앞뒤 구간은 합산하지 않음).
4. 체류 축소는 뒤 방문부터, 필요한 만큼만(하한까지). 이미 하한 이하인 체류(예 `stayMin=10`)는 늘리지 않는다.
5. 식사 삽입은 보정 루프 이후 1회만 수행하며 삽입을 위해 기존 방문·체류를 바꾸지 않는다.
6. 후보 FOOD 가 하나뿐이거나 기본 FOOD 가 창에 걸리면 규칙이 아무 일도 하지 않는다. Fake 후보는 권역당 FOOD 1곳이라 데모 일정에서는 식사 삽입이 보이지 않는다(실데이터에서만 발생).
7. 식사 창은 `startTime` 의 **오프셋 벽시계** 기준이다. 서로 다른 오프셋으로 같은 순간을 주면 창 위치가 달라진다(입력은 항상 Asia/Seoul `+09:00` 이므로 영향 없음, replan 에서 재검토).
8. 휴식은 모든 인접 방문 쌍에 매번 `restMin`. 첫 방문 앞·귀가 구간 앞은 없음(7.1.3).
9. 일정이 틈 없이 이어지는 구조(대기 시간 없음)라 하루가 15~16시에 끝나는 일정이 많고 저녁 창은 늦게 시작하는 일정(예 14:00 출발)에서만 의미가 있다. 대기 시간을 넣어 창에 맞추는 일은 하지 않는다.
10. 가중 점수 0.0 후보를 삽입 후보로도 배제하지 않는다(순위 최하위, AT-12 미정).

### 7.4 미해결 · 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ② 팀·① | 휴식을 화면의 "휴식 카드"로 보여야 하는가 | 간격 표현이면 ① 이 `arrival − departure − travel` 로 그린다. 카드가 필요하면 `TimelineSlotDto` 에 슬롯 유형 도입 + `journey_item.place_type` 허용 변경(ports·DB 계약 변경)이 필요 → 별도 슬라이스. **정지 요청 아님**(기본안으로 구현 가능) |
| 2 | ② 팀 | 체력 상한 값(1·2번)·식사 창·휴식 빈도(`RestLevel`) | 7.1.8 표. 확정되면 상수만 변경, RG1 재검증 |
| 3 | ② 팀 | 창 직전에 끝나는 FOOD 의 연속 두 끼, 기존 FOOD 재배치·창 허용 오차 | 허용 오차·재배치는 새 수치·순서 변경(engine-1 AC 영향)이 필요해 이번에는 하지 않음. 파일럿에서 불만이 나오면 별도 결정 |
| 4 | ② 팀 | AT-13 최종 결정(10/19) | `null → NORMAL` 가정(7.1.5). 확정 후 CSD 13장 #14 갱신 |
| 5 | ② 팀 | 마감 초과에도 체류 축소를 쓸지(CSD 723행) | 이번에는 쓰지 않음. 채택하면 engine-1 AC-D4~D6 의 기대값이 바뀐다(교체·제거 → 축소로 6곳 유지 가능) |
| 6 | ②③ | AT-12 낮은 평점 제외 | 엔진은 0.0 도 유지(삽입 후보 포함) |
| 7 | ②④ | `returnPoint ≠ origin`(replan) | 범위 밖, `IllegalStateException`(engine-1 AC-X4) |
| 8 | ② 통합 | 설정을 YAML 로 조정할지 | 이번에는 코드 기본값만. 필요하면 `@ConfigurationProperties` 래퍼를 별도 슬라이스에서 `OrchestrationConfig` 근처에 추가 |

범위가 바뀌는 충돌(`pipeline.dto`·`pipeline.port` 변경 필요)은 **발견하지 못했다. 정지 요청 없음.**

### 7.5 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호대 0041~0049)

#### ADR-0041

```markdown
# ADR-0041: 휴식(restMin)은 슬롯을 만들지 않고 방문 사이 시간 간격으로 표현한다

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

TODO-01 4.11 은 휴식 슬롯 삽입을, CSD 는 "휴식·체류 슬롯 입력"을 말한다. 그러나 TimelineSlotDto 는 placeType·placeRefId 가 필수라 장소 없는 슬롯을 만들 수 없고, 이 DTO 와 포트는 ③④·orchestration·journey-read 가 이미 사용한다. 휴식은 이동·체류와 별개로 일정 시각과 귀가 마감에 영향을 준다.

## 결정 (Decision)

휴식은 슬롯을 추가하지 않고 인접한 방문 사이 간격으로 둔다(다음 도착 = 이전 출발 + 이동 + restMin). travelToNextMin 과 stayMin 은 순수 값으로 유지한다. 첫 방문 앞과 귀가 구간 앞에는 두지 않는다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 이동 시간에 합산
- **장점**: arrival(n+1) = departure(n) + travelToNextMin 불변식 유지.
- **단점**: segments 의 이동 분과 estimated 가 사실과 달라지고 연속 이동 상한 판정에 휴식이 섞인다. 재계획에서 값을 되읽으면 이중 계산된다.
- **채택하지 않은 이유**: 값의 의미를 훼손한다.

### 대안 2: 이전 방문 체류에 합산
- **장점**: 불변식이 모두 유지된다.
- **단점**: 체류 하한·체류 축소 규칙이 오염되고 사용자에게 거짓 체류시간이 노출된다.
- **채택하지 않은 이유**: 체류 규칙과 충돌한다.

### 대안 3: 휴식 전용 슬롯(DTO 변경)
- **장점**: 화면이 휴식을 카드로 그릴 수 있다.
- **단점**: TimelineSlotDto·journey_item·응답 계약 변경이 필요하고 모든 소비자(journey-read, Step E)에 영향.
- **채택하지 않은 이유**: 파급 범위가 4주차 슬라이스를 넘는다. 필요해지면 별도 결정.

## 결과 (Consequences)

### 긍정적 효과
- DTO·포트·DB·응답 계약 변경이 없다. 기존 소비자 코드는 수정이 필요 없다.
- 이동·체류 값이 의미 그대로라 상한 판정과 재계획 입력이 정확하다.

### 부정적 효과
- arrival(n+1) = departure(n) + travelToNextMin(n) 가 restMin > 0 이면 성립하지 않는다. 프런트가 간격으로 휴식을 계산해야 한다.

### 리스크
- 화면에서 휴식 카드가 필요해지면 DTO·DB 변경이 필요하다. 이때 이 ADR 을 대체한다.
```

#### ADR-0042

```markdown
# ADR-0042: 규칙 적용은 선택 → 보정(체류 축소·교체·제거) → 식사 끼워 넣기의 단일 순서로 하고, 마감 초과에는 체류 축소를 쓰지 않는다

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

engine-2 는 체력 상한(연속 이동·총 탐방), 식사시간대, 휴식을 추가하며 이들은 서로의 결과에 영향을 준다. engine-1 의 마감 보정은 "마지막 방문 교체 → 제거"이고 기존 AC-D1~D9 가 불변이어야 한다. 식사 끼워 넣기는 같은 카테고리 방문을 2개로 만들어 방문↔순위 인덱스 대응을 깬다.

## 결정 (Decision)

선택(연속 이동 필터 포함) → 보정 루프(연속 이동 → 총 탐방 체류 축소 → 귀가 마감, 실패 시 교체 후 제거) → 식사 끼워 넣기(삽입 결과가 위 제약을 그대로 만족할 때만 수용)의 단일 순서로 적용한다. 체류 축소는 체력 규칙에만 쓰고 마감 초과에는 쓰지 않는다. 방문과 순위의 대응은 RankedVisit 짝으로 든다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 식사 삽입을 보정 루프 앞에 두기
- **장점**: 식사를 우선 확보한다.
- **단점**: 기본 선택이 마감을 이미 넘으면 삽입이 폐기되고, 루프가 삽입한 FOOD 를 마지막 방문으로 교체·제거해 의미가 흐려진다.
- **채택하지 않은 이유**: 수용 조건이 불명확하다.

### 대안 2: 마감 초과에도 체류 축소
- **장점**: 더 많은 장소를 남긴다(CSD 723행).
- **단점**: engine-1 AC-D4~D6 의 결과가 바뀌고 체류가 하한까지 줄어 일정 품질이 불명확하다.
- **채택하지 않은 이유**: 4.11 은 체력 규칙의 순서만 규정하고, 마감 규칙 변경은 팀 결정이 필요하다.

## 결과 (Consequences)

### 긍정적 효과
- 앞 단계 결과를 뒤 단계가 깨지지 않아 규칙 간 상호작용이 예측 가능하고 종료성이 증명된다.
- 기본 입력에서 engine-1 결과가 불변이다.

### 부정적 효과
- 일정이 빡빡하면 식사가 들어가지 못한다. 기존 FOOD 가 창 직전에 끝나면 연속 두 끼가 될 수 있다.

### 리스크
- 파일럿에서 식사 누락·연속 식사 불만이 나오면 허용 오차·재배치를 별도 ADR 로 검토한다.
```

#### ADR-0043

```markdown
# ADR-0043: 체력 입력이 없는 게스트는 NORMAL 로 처리한다 (AT-13 임시 결정)

**날짜**: 2026-10-11
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect (최종 확정은 ② 팀 10/19)

## 맥락 (Context)

온보딩에 체력 입력 스텝이 없어 게스트는 대부분 staminaLevel 이 NULL 이다(CSD 13장 #14). 체력 상한을 적용하려면 기본값이 필요하다. 동반자(companion)는 자유 텍스트이고 어휘가 확정되지 않았다. orchestration 은 값을 null 로 전달하고 판단을 engine-2 로 미뤘다(ADR-0051 대안 4).

## 결정 (Decision)

staminaLevel 이 null 이면 NORMAL 로 처리한다. 변환은 StaminaPolicy.effectiveLevelOf 한 곳에서만 한다. 동반자 추정은 하지 않는다. 팀 확정(10/19)까지 가정으로 표기한다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 동반자 유형으로 체력 추정
- **장점**: 개인화된 기본값.
- **단점**: companion 이 자유 텍스트라 매핑이 불안정하고 새 수치·규칙이 필요하며 다수 게스트에게 영향이 크다. 설명이 어렵다.
- **채택하지 않은 이유**: 근거 데이터 없이 추정 규칙을 만들 수 없다.

### 대안 2: 체력 상한을 적용하지 않음(null = 상한 없음)
- **장점**: 가장 단순하다.
- **단점**: 체력 상한이 게스트에게 전혀 동작하지 않아 규칙 효과가 없다.
- **채택하지 않은 이유**: 4.11 의 목적에 반한다.

## 결과 (Consequences)

### 긍정적 효과
- 규칙이 하나이고 결과가 결정적이며, 기존(engine-1) 결과가 바뀌지 않는다.
- 추정안으로 바꿀 때 수정 지점이 한 곳이다.

### 부정적 효과
- 가벼운 일정이 필요한 게스트(아이·고령 동반)에게 일정이 과할 수 있다.

### 리스크
- 팀이 동반자 추정을 채택하면 effectiveLevelOf 에 companion 인자를 추가하고 AC-AT 를 갱신한다.
```

### 7.6 구현·검증 단계 결정 기록 (오케스트레이터, 2026-10-12)

S4(구현) 결과 발생한 계약 외 사항과 사용자 결정을 기록한다. 위 1~7.5 의 설계 결정은 바꾸지 않는다.

| # | 항목 | 결정 | 근거·영향 |
|---|---|---|---|
| 1 | **휴식 표현 확정** | **A(간격 유지)**. 엔진 불변. 7.1.3 의 비교안 B(이동 합산)·C(체류 합산)·D(슬롯)는 기각 유지 | S4 후 `check` 가 journey 통합 테스트 2건 실패(아래 #2)로 정지 조건 충족 → 사용자 검토 후 A 확정. 화면에 나가는 `travelTimeToNextMin`·`durationMin` 이 실제 이동·체류와 같고 `segments`·`returnArrival` 계산이 그대로 정확하다 |
| 2 | **7.1.3·8.3 #5 가정 정정** | "restLevel 을 세팅한 통합 테스트는 현재 없다"는 **틀렸다**. `JourneyIntegrationSupport` 의 기본 픽스처(S_FULL)는 `restLevel="자주"` → `restMin=30`(orchestration A3). 이 픽스처로 만든 Journey 는 방문 사이가 정확히 30분 벌어진다 | 영향 테스트: `JourneyCreateIntegrationTest` AC-A2 `itemTimesFollowRecurrence`(154행), `JourneyReadIntegrationTest` AC-JR-T4 `timeRelationsHoldAfterNormalization`(326행). 소유 슬라이스는 journey·journey-read(engine-2 소유 아님) |
| 3 | **테스트 기대값 수정(허용 범위 한정)** | 위 두 테스트의 `arrival_{k+1}` 단언 각 1줄만 `+ REST_MIN(30)` 으로 **정확히** 수정(허용치·`>=` 금지). 상수 선언 각 1줄 추가. 구현 커밋과 **별도 커밋** | 사용자 명시 허용(이 결정에 한함). `@DisplayName` 문구는 건드리지 않아 관계식 표기가 `+ rest` 를 담지 못한다(정리 후보) |
| 4 | **설정 검증 위치** | 7.2 표(2.7)의 "`EngineRuleProperties` compact 생성자에서 검증" 중 **`MealWindow` 단일 창 검증**(null, `start >= end`, 초·나노 ≠ 0)은 중첩 record `MealWindow` 의 compact 생성자에서 수행한다. 체력 상한 병합·값 검증(키 이름 포함 메시지)과 창 목록의 비정렬·겹침 검증은 `EngineRuleProperties` compact 생성자에서 수행한다 | 단일 값의 불변식은 값 객체가 보장하는 편이 DRY. 메시지 규약(키·값 포함)과 예외 타입(`IllegalArgumentException`, null 원소는 NPE)은 2.7 과 동일. AC-CF3·CF4 전부 통과 |
| 5 | **`JourneySequencer.select` 유지** | 호출처가 없지만(main·test 모두) 이번 슬라이스에서 **지우지 않는다**. `nearestInPool` 은 `nearestWithinCap` 으로 통합해 제거됨 | 지우면 engine-1 테스트 수정이 필요해 "115건 수정 없이 통과" 합의가 깨진다. 6주차 `lockedItems` 작업에서 재사용 여부를 판단한다. 정리 후보로 `JourneyEngine규칙.md` 4장에 기록 |
| 6 | **응답 필드 보류** | 휴식 분을 별도 필드(`restAfterMin` 등)로 내려주지 않는다 | 계약 JSON 변경이 필요하다. 프런트가 `arrival(n+1) − departure(n) − travelToNextMin(n)` 으로 계산하게 하고, 프런트 반응을 본 뒤 결정(7.4 #1) |
| 7 | **식사 창 값 확정 연동** | 팀이 창 값(예: 시작 > 11:42)을 바꾸면 engine-1 AC-S3~S6 기대값과 engine-2 ME 계열 기대값을 함께 바꿔야 한다 | 6.6 "주의". 값 확정 시 이 슬라이스 담당 세션에 알린다 |



---

## 8. S2~S5 작업 분배 · 통합 요청 · 체크리스트

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 2.2 의 신설 6개 **뼈대**와 변경 4개의 **시그니처만** 추가. 신설 클래스 메서드 본문은 `UnsupportedOperationException("S4")`. **`JourneyEngine.plan` 은 engine-1 동작을 그대로 유지**(새 협력 객체를 호출하지 않음). 3인자 생성자·`EngineRuleProperties.defaults()`·record 필드는 값까지 작성하되 **생성자는 예외를 던지지 않는다**(2인자가 `defaults()` 를 부르므로, 던지면 기존 테스트가 깨짐). `TimeslotAssigner` 의 4인자 오버로드·`ConstraintValidator` 신규 메서드 본문은 UOE | `compileJava` 성공, **engine-1 테스트 115개 회귀 없음** |
| S3 (QA RED) | QA | 6장 AC 를 8.2 파일로 작성 + `EngineFixtures` 확장. 기존 테스트 중 AC-L2(`restMin` 제거)·`ENGINE_SOURCE_COUNT` 16 갱신은 이 단계에서 분류해 Conflicts 에 기록 | `compileTestJava` 성공, 신규 행동 AC 가 assertion 또는 UOE 로 실패(컴파일 오류 아님). 이미 통과해야 하는 것: RG2·RG3·ST2·AT 중 `null` 경로·CP1·CP2·G2~G4 일부 |
| S4 (Impl A-2) | 구현 | 2.3~2.7 로직 전부 | 6장 AC 전부 GREEN, `pipeline/engine` 패키지 LINE·BRANCH ≥ 80%(jacocoTestReport.xml 에서 패키지만 따로 확인), `check` 통과 |
| S5 (Impl B) | - | **해당 없음**(DB 없음) | - |

### 8.2 파일 경로

메인 `server/src/main/java/com/npjourney/pipeline/engine/` (하위 패키지 없음): 신설 `EngineRuleProperties`, `StaminaPolicy`, `RankedVisit`, `FittedPlan`, `ConstraintFitter`, `MealPlanner` / 변경 `JourneyEngine`, `JourneySequencer`, `TimeslotAssigner`, `ConstraintValidator`.

테스트 `server/src/test/java/com/npjourney/pipeline/engine/`:

| 파일 | AC |
|---|---|
| `EngineFixtures` (확장) | 6.0 |
| `StaminaPolicyTest` | AT1, AT2 |
| `EngineRulePropertiesTest` | CF1~CF5 |
| `JourneyEngineStaminaTest` | ST1~ST8, AT3, AT4 |
| `ConstraintValidatorTest` (확장) | ST9, ME10(`coversMeal`) |
| `JourneyEngineMealTest` | ME1~ME9, ME12~ME14 |
| `MealPlannerTest` | ME11(`isApplicable`) |
| `JourneyEngineRestTest` | RE1~RE8 |
| `TimeslotAssignerTest` (확장) | RE9 |
| `JourneyEngineInteractionTest` | PR1~PR8 |
| `JourneyEngineRegressionTest` | RG2, RG3 |
| `JourneyEngineWeightCallTest` | WG1~WG4 |
| `JourneyEngineCompatibilityTest` | CP1~CP4 |
| `JourneyEngineRulesDeterminismTest` | DT1~DT5 |
| `JourneyEngineContractTest` (수정·확장) | X1, X2, AC-L2(`restMin` 제거) |
| `EngineDependencyRulesTest` (수정) | G1(수 16), G2~G5 |

### 8.3 통합 요청 (이 슬라이스는 수정하지 않음 — 통합 담당·오케스트레이터가 처리)

1. **`OrchestrationConfig`:** 변경 없음(2인자 생성자 사용). 팀이 값을 확정해 설정 주입이 필요해지면 3인자 `@Bean` 으로 교체(`EngineRuleProperties` 를 빈으로 제공).
2. **`application.yml`:** 키 추가 없음(이번에는 Spring 비의존 코드 기본값). YAML 조정이 필요하면 별도 슬라이스에서 `@ConfigurationProperties` 래퍼 record 를 추가한다(`JourneyEngineConfig` 와 같은 방식, 컨텍스트 테스트 영향 확인 필요).
3. **문서 갱신(후속 문서 PR):** CSD 13장 #14(AT-13: `null → NORMAL` 가정, 팀 확정 대기), CSD 10.2 `ConstraintValidator` 행(체력 상한 = 연속 이동·총 탐방, 도보 상한·`GroupMeta` 삭제, 식사시간대는 끼워 넣기, 마감 초과는 교체→제거), CSD 10.5(설정 record), TODO-01 4.11 체크(AT-13, 체력 상한, 식사시간대, 휴식, 가중치 훅은 engine-1 에서 완료), `docs/architecture/JourneyEngine규칙.md`(규칙 ID ↔ AC prefix: AT-13=AT, 체력=ST, 식사=ME, 휴식=RE, 우선순위=PR, 회귀=RG).
4. **① 프런트엔드·API 설계서 JRN-01/02 필드 설명:** `restMin > 0` 이면 `arrivalTime(n+1) − departureTime(n) − travelTimeToNextMin(n)` 이 휴식 분이다. 계약 JSON 예시의 불변식은 휴식이 없는 예시에서만 성립한다. 응답 필드·형식은 변하지 않으므로 계약 파일 변경은 없다.
5. **orchestration·journey 테스트:** 현재 베이스라인에서 `restLevel`·`staminaLevel` 을 세팅한 통합 테스트가 없고 Fake 후보는 권역당 FOOD 1곳이라 기대값 변경이 필요 없을 것으로 본다. 베이스라인 대비 실패가 생기면 수정하지 말고 어떤 규칙 때문인지와 필요한 기대값 변경을 통합 요청에 적고 정지 보고한다(journey-read 와 병렬이라 같은 테스트 파일 충돌 방지).
6. **ADR-0041·0042·0043:** 7.5 초안을 `docs/adr/0041-rest-as-time-gap.md`, `0042-rule-order-and-meal-insertion.md`, `0043-guest-stamina-default-normal.md` 로 작성하고 `docs/adr/README.md` 색인에 추가.
7. **변이 점검 제안(QA):** 체력 상한 `<=` → `<`(AC-ST1 경계·AC-ME9), 식사 창 겹침 `<`/`>` → `<=`/`>=`(AC-ME10), 적용 대상 `>=` → `>`(AC-ME7 경계 30분·AC-ME11), 휴식 합산 위치(AC-RE1·RE6), 축소 순서 뒤→앞(AC-ST1·ST3) 중 1건 이상을 기록.

### 8.4 검증 명령 (`server/` 에서 실행)

```
cd server
./gradlew compileJava compileTestJava
./gradlew test --tests 'com.npjourney.pipeline.engine.*'     # Docker 불필요
./gradlew check                                              # 전체 + jacoco, engine 패키지 LINE·BRANCH 따로 확인
```

(PowerShell 은 `.\gradlew.bat`.)

### 8.5 리뷰 체크리스트 (Review/Security 용)

- [ ] `pipeline.dto`·`pipeline.port`·`pipeline.fake`·`pipeline.orchestration`·`common/**`·`build.gradle`·`application.yml` 변경 없음.
- [ ] `JourneyEngine` 에 `@Component` 없음, 2인자 생성자·`plan` 시그니처 불변, 포트 import 는 `RatingWeightProvider` 하나.
- [ ] 새 파일에 Spring import 없음, `EngineRuleProperties` 에 어노테이션 없음, engine 소스 16개·하위 디렉터리 없음.
- [ ] `weightOf` 후보당 1회(삽입·교체 후에도), 새 규칙이 `rank` 를 다시 호출하지 않음.
- [ ] `HashMap`/`HashSet`/`groupingBy`/`now(`/`Random`/`ZoneId`/`Clock` 없음, `Map` 순회 없음.
- [ ] 휴식이 `travelToNextMin`·`stayMin` 에 합산되지 않음, 마지막 방문 뒤·첫 방문 앞 휴식 없음.
- [ ] 마감 초과에 체류 축소를 쓰지 않음, 체력 상한 위반 단계 순서(축소→교체→제거).
- [ ] 식사 삽입이 기존 방문을 제거·교체·재배치하지 않고, 수용 조건을 그대로 검사함.
- [ ] 구간 누락은 `IllegalStateException`(삽입 단계 포함), 메시지에 좌표 없음.
- [ ] 파일 < 800줄, 함수 < 50줄, 중첩 ≤ 4단계, 상수에 이름.
