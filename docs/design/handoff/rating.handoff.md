# Handoff Spec: rating (RatingWeightProvider 실구현 — 평점 → 추천 가중치, AT-12)

- 슬라이스 담당: ③ AI·기록 백엔드. 브랜치 `feature/ai-rating-weight`, 기반 `origin/feature/server-init`(60536f7)
- 포트: `pipeline/port/RatingWeightProvider.weightOf(PlaceType, Long) → double`(② 정의, 구현 ③). 호출자 `JourneyEngine.score` — 후보당 1회, `score × weight`.
- 사용자 결정(2026-11-12, AT-12): ① 보정 평균 공식, ② 실제 방문한 장소에만 반영. 방향(제외가 아니라 가중치로 하향)은 기업 자문으로 이미 정해짐(API 설계서 부록 #4).

## 1. 범위

| 포함 | 제외 |
|---|---|
| `@Profile("!fake")` 실구현, 평점 집계 쿼리, 가중치 공식, 집계 캐시 | 포트·엔진·Fake 변경, 사용자별(개인화) 가중치(포트에 사용자 정보 없음), reuseIntent·event_log 반영, 후보 제외 |

## 2. 규칙

### 2.1 집계 대상
- `travel_story.rating IS NOT NULL` 인 여행의 `journey_item` 중 **방문이 확인된 항목**: `is_completed = true` 이거나, `match_status IN ('auto','manual')` 인 사진이 연결된 항목(Step F 의 '다녀온 곳' 기준과 같음).
- 같은 여행에 같은 장소가 두 번 있어도 그 여행의 평점은 그 장소에 **1번**만 센다(`DISTINCT journey, place`).
- 결과: `(place_type, place_ref_id) → (ratingSum, ratingCount)`.

### 2.2 공식 (`RatingWeightPolicy`, 순수 Java)
```
보정 평균 = (ratingSum + PRIOR_MEAN × PRIOR_COUNT) ÷ (ratingCount + PRIOR_COUNT)   PRIOR_MEAN = 3.0, PRIOR_COUNT = 3
가중치   = 보정 평균 ÷ NEUTRAL_RATING                                               NEUTRAL_RATING = 3.0
```
- 이력 없음(count 0) → 1.0. 범위는 (1/3, 5/3) 안이다.
- 예: 1점×1건 0.833, 1점×10건 0.487, 2점×5건 0.792, 4점×5건 1.208, 5점×10건 1.513.

### 2.3 캐시 (`RatingWeightService`)
- 전체 집계를 한 번에 읽어 불변 `Map<PlaceKey, Double>` 스냅샷으로 들고, `CACHE_TTL = 10분` 이 지나면 다음 `weightOf` 호출 때 다시 읽는다(`Clock` 빈 사용).
- 후보마다 DB 를 부르지 않는다: TTL 안에서는 쿼리 0회.
- 집계 실패(예외) → 직전 스냅샷을 유지하고(처음이면 빈 맵), 실패 시각부터 TTL 동안 재시도하지 않는다. 경고 로그 1줄(예외 메시지 없이 클래스명만). `weightOf` 는 예외를 던지지 않는다.
- 스냅샷에 없는 장소 → 1.0. `placeType`·`placeRefId` 가 null → 1.0(예외 금지 — 포트 계약 "알 수 없는 장소는 1.0").
- 동시성: 스냅샷은 `volatile` 불변 레코드로 교체한다. 새로고침이 겹쳐도 결과는 같으므로 잠금 없이 허용(중복 쿼리 1~2회는 감수).

## 3. 클래스

| 클래스 | 위치 | 시그니처 |
|---|---|---|
| `RatingWeightPolicy` | `pipeline/rating` (신규, 순수) | `static double weightOf(long ratingSum, long ratingCount)`, 상수 `PRIOR_MEAN`, `PRIOR_COUNT`, `NEUTRAL_RATING`, `NEUTRAL_WEIGHT = 1.0` |
| `RatingWeightService` | `pipeline/rating` (신규) | `@Component @Profile("!fake") implements RatingWeightProvider`. 생성자 `(PlaceRatingRepository, Clock)`. `CACHE_TTL = Duration.ofMinutes(10)` |
| `PlaceRatingRepository` | `record/repository` (신규) | `extends Repository<TravelStory, Long>`, `@Query(nativeQuery = true) List<PlaceRatingRow> aggregateVisitedPlaceRatings()` |
| `PlaceRatingRow` | `record/repository` (신규, 인터페이스 프로젝션) | `String getPlaceType()`(DB 값 `park_course`·`local_poi`), `Long getPlaceRefId()`, `Long getRatingSum()`, `Long getRatingCount()` |

`TravelStoryRepository` 는 PR #14 와 충돌하지 않게 건드리지 않는다. DB 값 → `PlaceType` 변환은 기존 `DbValueEnum` 방식을 따른다(알 수 없는 값의 행은 건너뜀).

## 3. 스키마
변경 없음(V1 `travel_story.rating`, `journey_item.place_type/place_ref_id/is_completed`, `photo.journey_item_id/match_status`).

## 6. 인수 조건

### P. 공식 (단위, `RatingWeightPolicyTest`)
- **AC-RW-P1:** count 0 → 1.0. **P2:** 2.2 의 예 5개(오차 1e-3). **P3:** 평점 3점만 있으면 항상 1.0. **P4:** 항상 (1/3, 5/3) 범위.

### C. 캐시·실패 (단위, `RatingWeightServiceTest`, repository mock + 고정·이동 Clock)
- **AC-RW-C1:** 같은 TTL 안에서 `weightOf` 여러 번(서로 다른 장소 포함) → 쿼리 1회.
- **AC-RW-C2:** TTL(10분) 지난 뒤 호출 → 쿼리 1회 더, 새 값 반영. 정확히 10분 경계 규칙: `now − loadedAt ≥ TTL` 이면 새로고침.
- **AC-RW-C3:** 스냅샷에 없는 장소 → 1.0. null 인자 → 1.0, 예외 없음.
- **AC-RW-C4:** 첫 집계가 예외 → 1.0, 예외 전파 없음. TTL 안 재호출 시 재시도 안 함(쿼리 1회). TTL 뒤 재시도 성공 → 새 값.
- **AC-RW-C5:** 성공 후 다음 새로고침이 실패 → 직전 값 유지.
- **AC-RW-C6:** 알 수 없는 place_type 행은 건너뛰고 나머지는 반영.

### Q. 집계 쿼리 (통합, Testcontainers, `PlaceRatingRepositoryIntegrationTest`)
- **AC-RW-Q1:** 평점 있는 여행의 완료 항목만 집계(미완료·사진 없음 항목 제외).
- **AC-RW-Q2:** 미완료여도 AUTO·MANUAL 사진이 연결된 항목은 포함, UNMATCHED 사진만 있으면 제외.
- **AC-RW-Q3:** rating null 인 여행은 제외.
- **AC-RW-Q4:** 여러 여행의 같은 장소 → sum·count 합산. 같은 여행에 같은 장소 두 항목 → 1번만.
- **AC-RW-Q5:** park_course·local_poi 가 같은 ref id 여도 따로 집계.

### W. 연결 (통합)
- **AC-RW-W1:** 프로필 없음(실구현 컨텍스트)에서 `RatingWeightProvider` 빈이 `RatingWeightService` 하나, `fake` 프로필에서는 `FakeRatingWeightProvider` 하나.
- **AC-RW-W2:** 실제 DB 데이터(평점 1점 여행 1건의 방문 장소) → `weightOf` ≈ 0.833, 다른 장소 1.0.

### S. 구조
- **AC-RW-S1:** `RatingWeightPolicy` 는 `org.springframework`·`jakarta` import 없음. `RatingWeightService` 는 `pipeline.engine` import 없음.
- **AC-RW-S2:** 기존 `FakePortRegistrationTest` 등 포트 등록 규칙을 깨지 않는다(실구현 `@Profile("!fake")`).

**합계 19개.**

## 7. 근거 및 가정
1. 포트 시그니처에 사용자가 없어 가중치는 전체 사용자 공통이다. 개인화는 포트 변경(② 소유)이 필요해 범위 밖.
2. 평점 원천은 `travel_story.rating`(STY-04, 수정 시 최신 값). `event_log` 의 `story_rated` 는 중복 기록이라 쓰지 않는다. `reuseIntent` 는 공식에 넣지 않는다(KISS, 파일럿 후 검토).
3. TTL 10분: 파일럿 규모에서 평점이 바로 반영될 필요가 없고, 생성 요청마다 집계 쿼리를 피한다.
4. 사용자 결정 질문의 미리보기 예시 중 1점×10건(0.46 → 실제 0.487), 5점×10건(1.46 → 실제 1.513)은 계산 실수였고 공식은 그대로다.
