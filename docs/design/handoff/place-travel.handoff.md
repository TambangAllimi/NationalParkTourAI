# Handoff Spec: place-travel (PlaceResolver·TravelTimeService 실구현)

- 담당: ③(원래 포트 소유 ④, 사용자 결정으로 ③가 맡음 2026-11-16). 브랜치 `feature/ai-place-travel-ports`, 기반 `origin/develop`.
- 포트 계약: `pipeline/port/PlaceResolver`, `pipeline/port/TravelTimeService`(계약 그대로, 포트·엔진·Fake 변경 없음).
- 배경: 11/16 실화면 점검에서 편집·대체 후보가 샘플 6곳만 쓰고, 이동시간이 고정 속도 직선거리라 비현실적이었다. 출발지 1분 문제의 원인은 지오코딩(GeocodeClient) Fake 이며 이 슬라이스 범위 밖이다.

## 1. 범위

| 포함 | 제외 |
|---|---|
| `DbPlaceResolver`(DB 조회), `EstimatedTravelTimeService`(API 없는 추정), 추정 공식 | 지오코딩, 길찾기 API 연동(Alpha 이후), 프로필 활성화 방식(`live-*` 제안은 별도 PR), 기존 Fake·FakeTravelTimeService·PhotoMatcher 의 Haversine 공용화 |

## 2. PlaceResolver 실구현 — `pipeline/search/DbPlaceResolver`

- `@Component @Profile("!fake") implements PlaceResolver`, `@Transactional(readOnly = true)`. 생성자 `(CourseCandidateRepository, PoiCandidateRepository)` — search 패키지의 읽기 전용 저장소(SearchStructureTest AC-H3: `place.repository` import 금지, `Repository` 상속)에 `Optional<…> findById(Long)` 을 추가해 쓴다(S3 정정).
- `resolve(placeType, placeRefId)`:
  - null 인자 → `NullPointerException`(Fake 와 같음, `Objects.requireNonNull`).
  - `PARK_COURSE` → `courseRepository.findById` → `PlaceCandidateMapper.fromCourse(course, 0.0)`.
  - `LOCAL_POI` → `poiRepository.findById` → `PlaceCandidateMapper.fromPoi(poi, 0.0)`.
  - 없거나, **좌표(lat·lng)가 없으면** `BusinessException(ErrorCode.PLACE_NOT_FOUND)`(좌표 없는 장소는 일정에 넣을 수 없다. 후보 검색과 같은 기준).
- `PlaceCandidateMapper` 를 같은 패키지에서 재사용한다(DRY). 엔티티를 밖으로 내보내지 않는다.

## 3. TravelTimeService 실구현 — `pipeline/route/EstimatedTravelTimeService`

- `@Component @Profile("!fake") implements TravelTimeService`. 외부 호출 없음. 모든 구간 `estimated = true`.
- 행렬 구성은 포트 계약 그대로: origin→각 후보, 각 후보→origin, 후보i→후보j(i≠j). 후보 빈 목록 → `TravelTimeMatrix.empty()`. null 인자 → NPE.
- 공식(`TravelTimeEstimator`, 순수 Java, 상수는 이름 있는 상수):
  - `straightM` = Haversine(m). `roadM = round(straightM × DETOUR_FACTOR)`, `DETOUR_FACTOR = 1.3`(산간·하천 우회 반영).
  - **자차(PRIVATE_CAR):** 도로 거리 구간별 평균속도 — `roadM ≤ 5km` 30km/h, `≤ 20km` 50km/h, 그 이상 70km/h(국도·고속도로 혼합). `durationMin = ceil(roadKm / speed × 60)`.
  - **대중교통(PUBLIC_TRANSPORT):** 평균 20km/h + 대기·환승 `TRANSIT_WAIT_MIN = 10`분. `durationMin = ceil(roadKm / 20 × 60) + 10`.
  - 같은 좌표(straightM = 0) → `durationMin = 0`, `distanceM = 0`(대중교통도 0, 대기 없음).
  - `distanceM` 은 `roadM`(도로 추정 거리)이다.
- 예(자차): 직선 3km → 도로 3.9km → 30km/h → 8분. 직선 60km(전주→무주) → 도로 78km → 70km/h → 67분.

## 6. 인수 조건

### R. DbPlaceResolver (통합, Testcontainers, 실제 적재 데이터 또는 픽스처)
- **AC-PT-R1:** 존재하는 코스 → placeType·refId·name·category=TRAIL·point·source·difficulty·durationMin 이 DB 와 같고 score 0.0.
- **AC-PT-R2:** 존재하는 POI → category 가 `PlaceCategory.from(poi.category)`, tags 일치, score 0.0.
- **AC-PT-R3:** 없는 id → 404 `PLACE_NOT_FOUND`(코스·POI 각각).
- **AC-PT-R4:** 좌표 없는 코스·POI → `PLACE_NOT_FOUND`.
- **AC-PT-R5:** 같은 id 라도 placeType 이 다르면 다른 장소를 돌려준다.
- **AC-PT-R6:** null 인자 → NPE.

### T. 추정 공식 (단위, `TravelTimeEstimatorTest`)
- **AC-PT-T1:** 같은 좌표 → 0분·0m(자차·대중교통).
- **AC-PT-T2:** 자차 구간 경계: 도로 5km(30km/h → 10분), 5km 초과·20km(50km/h → 24분), 20km 초과(70km/h).
- **AC-PT-T3:** 대중교통 = ceil(도로km/20×60) + 10.
- **AC-PT-T4:** distanceM = round(Haversine × 1.3). 알려진 두 점(예: 전주 ↔ 무주 덕유산)의 결과가 허용 범위 안(직선 약 55~65km).
- **AC-PT-T5:** 방향 대칭(A→B = B→A).

### M. 행렬 (단위, `EstimatedTravelTimeServiceTest`)
- **AC-PT-M1:** 후보 n개 → 구간 수 = 2n + n(n−1), 전부 estimated=true.
- **AC-PT-M2:** 빈 목록 → empty. null 인자 → NPE.
- **AC-PT-M3:** 입력 목록을 바꾸지 않는다.

### W. 등록·구조
- **AC-PT-W1:** 프로필 없음 → `PlaceResolver` 빈은 `DbPlaceResolver`, `TravelTimeService` 빈은 `EstimatedTravelTimeService` 하나. `fake` → 기존 Fake 하나(ApplicationContextRunner 로 해당 패키지만).
- **AC-PT-W2:** `TravelTimeEstimator` 는 Spring·JPA import 없음. 두 실구현은 `pipeline.engine` import 없음.
- **AC-PT-W3:** SearchStructureTest 파일 목록 9 → 10(DbPlaceResolver) 외 규칙 변경 없음. 기존 테스트(FakePortRegistrationTest 등 포트 등록 규칙, 엔진·편집 테스트) 회귀 없음.

**합계 17개.**

## 7. 가정
1. 길찾기 API 를 붙이기 전까지 실구현도 추정치다(`estimated = true`). 포트 계약이 장애·미사용 시 근사를 허용한다. API 연동 시 이 추정은 실패 대체값으로 남는다.
2. 속도·우회 계수는 국내 산간 국도 기준 경험값이다. 파일럿에서 실제 소요와 비교해 조정한다.
3. 프로필 활성화(이 실구현을 fake 와 함께 쓰는 방법)는 별도 PR(`live-*` 프로필 제안)에서 다룬다.
4. 포트 원래 소유는 ④ 이며 ③가 사용자 결정으로 구현한다(PR 에 명시, ④ 리뷰 요청).
