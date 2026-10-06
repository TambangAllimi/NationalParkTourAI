# Handoff Spec: ports (포트 인터페이스 8 + 파이프라인 DTO + Fake 8)

- **슬라이스:** `ports` (TODO-01 4.7절) / **작성일:** 2026-10-05 / **작성:** Architect (S1 DESIGN)
- **상태:** ② 초안. **③④와 합의(기한 10/7 수) 전까지 시그니처·DTO 필드 변경 금지.** 합의 후 변경은 이 문서 개정 + 3자 확인 후에만 한다.
- **근거 문서:** TODO-01 2장(D1~D3)·3장·4.7절, CSD v3 8.5·8.7·10.2·10.3·13장, API 설계서 v1.2 JRN-01·JRN-06·EDT-01·에러코드표·7장(Step B~E), 현재 코드(`common/**`, `session/entity/SessionCondition`)
- **충돌 우선순위:** v6 결정(TODO-01 2장) > 오케스트레이터 확정안 > 최신 문서 > 이전 문서. 충돌 처리 내역은 7번.
- **범위:** 포트 8, DTO 11(9 + `GeocodeResultDto`, `WeatherForecastDto`), Fake 8. DB·Flyway·엔티티·컨트롤러·서비스·ADR·계약 JSON 없음.

---

## 1. 도메인 용어집

- **포트(Port):** `com.npjourney.pipeline.port` 의 인터페이스. ②(코어)가 정의하고 ③(LLM·검색)·④(지도·장소·날씨)가 구현한다. ②는 포트만 보고 개발한다.
- **Fake:** `com.npjourney.pipeline.fake` 의 임시 구현. `@Profile("fake") @Component`, DB·네트워크 없이 코드 상수로만 동작한다.
- **실제 구현체:** ③④가 만드는 구현. **`@Profile("!fake")`** 로 등록한다(규칙은 2.6).
- **Step B / C / D / E / A / A′:** B=후보 검색+점수화(③), C=이동시간 행렬(④), D=Journey Engine(②, 포트 아님), E=추천 이유(③), A=자유 텍스트 → 조건 추출(③), A′=재계획 사유 텍스트 → `ReplanReason` 목록(③).
- **후보(PlaceCandidateDto):** 코스(`PARK_COURSE`)·POI(`LOCAL_POI`)를 같은 모양으로 다루는 스냅샷 값. `(placeType, placeRefId)` 가 식별자.
- **score:** ③이 매기는 후보 점수(클수록 좋음). **평점 가중치를 곱하기 전 값**이다(2.4).
- **권역:** `ParkName` (`NAEJANGSAN`, `DEOGYUSAN`). `SessionCondition.region` 이 null 이면 권역 미정.
- **완화 단계(RelaxationStage):** `ALL_CONDITIONS`(1차) → `WITHOUT_WALK_LEVEL` → `WITHOUT_COMPANION` → `THEME_FALLBACK`(4차, 후보 없음 + 테마 폴백).
- **estimated:** 구간 이동시간이 지도 API 값이 아니라 좌표 근사치(Haversine)라는 표시.
- **노드 키:** `TravelTimeMatrix` 의 구간 키. 장소 ID가 아니라 **좌표(`GeoPointDto` 값 동등)** 이다.
- **returnPoint:** 귀가 지점. `PlanInputDto` 에서 null 이면 `origin`.
- **lockedItems:** 재계획 시 고정되는 완료 구간(`TimelineSlotDto` 목록).
- **Fake 샘플 장소:** Fake 가 내놓는 상수 장소. `placeRefId >= 900000`, 이름 끝 `(샘플)`.

---

## 2. API (포트·메서드·입출력·소유자) — HTTP API 없음

이 슬라이스에는 HTTP 엔드포인트가 없다. "API" 는 서버 내부 포트 계약이다. 아래는 JRN-01(Step B~E), EDT-01(Step B~D 재계산), JRN-06(날씨), SES-02·EDT-05(Step A/A′)가 호출하는 지점이다.

### 2.1 포트 목록 (패키지 `com.npjourney.pipeline.port`)

| # | 포트 | 메서드 (시그니처 초안, 이름은 제안) | 구현 | 호출(②) | 상태 |
|---|---|---|---|---|---|
| 1 | `CandidateSearch` | `CandidateSetDto search(SessionCondition condition)` | ③ | `JourneyOrchestrator`(create·replan), `JourneyEditService`(EDT-01/02 재계산) | 합의 전 변경 금지 |
| 2 | `RatingWeightProvider` | `double weightOf(PlaceType placeType, Long placeRefId)` | ③ | `JourneyEngine`(`pipeline.engine`, 후보 선택 점수에 곱) | 합의 전 변경 금지 |
| 3 | `ConditionExtraction` | `ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput)` (Step A) / `List<ReplanReason> interpretReplan(String reasonText)` (Step A′) | ③ | `SessionService`(SES-02), `JourneyEditService`(EDT-05) | 합의 전 변경 금지 |
| 4 | `ReasonGeneration` | `List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates)` (Step E) | ③ | Step E 후속(비동기) 실행기 (JRN-01 후속, EDT-02/06 변경 항목) | 합의 전 변경 금지 |
| 5 | `TravelTimeService` | `TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport)` (Step C) | ④ | `JourneyOrchestrator`, `JourneyEditService` | 합의 전 변경 금지 (returnPoint 미결, 7.4 #1) |
| 6 | `PlaceResolver` | `PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId)` | ④ | `JourneyEditService`(ADD·REPLACE 대상 스냅샷·존재 검증) | 합의 전 변경 금지 |
| 7 | `WeatherClient` | `Optional<WeatherForecastDto> forecast(double lat, double lng)` | ④ | `JourneyService`(JRN-06), `ReplanIntentResolver`(WEATHER) | 합의 전 변경 금지 |
| 8 | `GeocodeClient` | `Optional<GeocodeResultDto> geocode(String address)` | ④ | `JourneyOrchestrator`(PlanInput 조립: 출발지 좌표 없을 때). ④ 자신의 적재도 사용 | 합의 전 변경 금지 |

- 입출력 형태는 TODO-01 3장 표 그대로다. 메서드명·인자 타입(`PlaceRef` → `(PlaceType, Long)`)만 제안이며 결정 근거는 7.1.
- 필수 인자는 모두 non-null 이다. 예외는 `extract` 의 `alreadyInput`(null 허용 = "기입력 없음"). 구현은 null 필수 인자에 `NullPointerException` 을 던져도 된다(호출자 버그).
- 모든 포트는 **트랜잭션 밖에서 호출**된다(TODO-01 DoD: 외부 호출은 트랜잭션 밖). DB를 읽는 구현(③ 검색·가중치, ④ 장소)은 각자 짧은 읽기 트랜잭션을 연다.

### 2.2 포트 Javadoc 필수 항목 (코드에 들어갈 내용)

각 포트 인터페이스 Javadoc 에 아래 6항목을 모두 쓴다. 문구는 구현자가 다듬되 **의미를 줄이지 않는다.**

| 포트 | 입력 | 출력 | 실패 시 동작 | 구현 소유자 | 호출자 |
|---|---|---|---|---|---|
| `CandidateSearch` | `SessionCondition`(region, maxWalkLevel, companion, foodPref, travelStyle 등 스칼라 필드·임베디드만 읽는다. `user`·`theme` 연관은 LAZY 이므로 접근 금지 — 트랜잭션 밖 호출이라 `LazyInitializationException`) | `CandidateSetDto`: 평탄한 후보 목록(같은 카테고리 안에서 score 내림차순), 후보가 나온 `stage`, 폴백 시 `fallbackThemeIds` | 1차 0건이면 `RelaxationStage` 순서로 완화하고 결과가 나온 단계를 `stage` 에 담는다. 4차까지 0건이거나 `region==null` 이면 `candidates` 빈 목록 + `stage=THEME_FALLBACK` + `fallbackThemeIds`(테마 카드 ID). **예외로 전달하지 않는다**(후보 0건은 정상 결과). DB 오류는 일반 예외로 전파 | ③ (`@Profile("!fake")`) | ② `JourneyOrchestrator`, `JourneyEditService` |
| `RatingWeightProvider` | `placeType`, `placeRefId` | `double` 가중치. **0.0 이상**, **1.0 = 중립(기본값)**. 값이 클수록 후보 선택 점수에 더 크게 곱해진다 | 이력 없음·집계 실패·알 수 없는 장소는 **1.0** 을 돌려준다(예외 금지). 후보 수만큼 반복 호출되므로 호출당 DB·네트워크 왕복을 만들지 않는다(집계 캐시) | ③ | ② `JourneyEngine` |
| `ConditionExtraction` | `extract`: 자유 텍스트(non-null, 공백 가능) + 기입력 필드(`ExtractedConditionDto`, non-null 필드=이미 입력됨, 다시 추출하지 않는다). `interpretReplan`: 재계획 자유 텍스트 | `extract`: `ExtractedConditionDto` 8필드(전부 nullable, 허용값 밖은 null). `interpretReplan`: `ReplanReason` 허용값만 담은 목록(해석 불가면 빈 목록) | LLM 호출 실패·타임아웃은 `BusinessException(ErrorCode.LLM_CALL_FAILED)`. 호출자(SES-02·EDT-05)는 세션·재계획 저장 자체는 성공시키고 경고만 노출한다(에러코드표). null 반환 금지 | ③ | ② `SessionService`(SES-02, **자유 텍스트가 있을 때만 호출**), `JourneyEditService`(EDT-05) |
| `ReasonGeneration` | `TimelineDto`(슬롯 목록) + 후보 목록(슬롯의 난이도·소요시간·출처를 `(placeType, placeRefId)` 로 찾는 용도. 후보에 없는 슬롯은 슬롯 값만으로 프롬프트 구성) | 슬롯별 `ReasonResultDto(seqNo, reason)`. 생성에 성공한 슬롯만 담아도 된다(없는 `seqNo` 는 호출자가 `recommendReason=null` 로 둔다) | LLM 실패·타임아웃은 `BusinessException(ErrorCode.LLM_CALL_FAILED)`. **호출자(비동기 실행기)가 잡아서** `reasonStatus=FAILED` + event_log 로 처리한다 — Journey 생성 응답(201)에는 영향이 없다. null 반환 금지 | ③ | ② Step E 후속 실행기 |
| `TravelTimeService` | `origin`, 후보 목록, `transport` | `TravelTimeMatrix`: ① `origin→각 후보` ② `후보i→후보j (i≠j)` ③ `각 후보→origin`(returnPoint 기본값=origin) 구간을 **빠짐없이** 담는다. 구간마다 `estimated` | 지도 API 장애·한도 초과·미사용은 **예외 없이** 해당 구간을 Haversine 근사치 `estimated=true` 로 채운다. 후보가 많아 먼 후보를 걸러낸 구간도 근사치로 채운다(누락 금지). 근사 계산조차 불가능한 극단적 경우만 `BusinessException(ErrorCode.ROUTE_CALL_FAILED)`. 후보 빈 목록이면 `TravelTimeMatrix.empty()` | ④ | ② `JourneyOrchestrator`, `JourneyEditService` |
| `PlaceResolver` | `placeType`, `placeRefId` | 해당 장소의 스냅샷 값 `PlaceCandidateDto`(엔티티를 노출하지 않는다). **`score` 는 의미 없는 값이므로 호출자는 읽지 않는다**(실제 구현은 0.0) | 존재하지 않으면 `BusinessException(ErrorCode.PLACE_NOT_FOUND)`(404). 읽기 전용 | ④ | ② `JourneyEditService` |
| `WeatherClient` | 위도·경도 | `Optional<WeatherForecastDto>` (잠정 정의, 2.3) | 날씨는 부가 정보다. 연동 실패·미설정·좌표 변환 실패는 **예외 없이 `Optional.empty()`**(로그만 남김) | ④ | ② `JourneyService`(JRN-06), `ReplanIntentResolver` |
| `GeocodeClient` | 주소 문자열 | `Optional<GeocodeResultDto>` | 결과 없음·연동 실패·미설정은 **예외 없이 `Optional.empty()`**. 호출자(② PlanInput 조립)는 empty 이면 권역 대표 좌표로 대체해 진행한다 | ④ | ② `JourneyOrchestrator` |

### 2.3 DTO 필드 표 (패키지 `com.npjourney.pipeline.dto`)

**공통 규칙:** 전부 Java `record`. 불변. 컬렉션 필드는 compact 생성자에서 `List.copyOf`(Map 은 `Map.copyOf`)로 방어적 복사하고 접근자는 불변 목록을 돌려준다(수정 시 `UnsupportedOperationException`). `jakarta.persistence`·`org.springframework.data` import 금지, `@Entity`·`@Embeddable` 타입을 필드로 쓰지 않는다(`GeoPointDto` 는 `common.dto` 의 record 라 허용). "필수" 필드가 null 이면 compact 생성자의 `Objects.requireNonNull` 이 `NullPointerException` 을 던진다. JSON 직렬화 대상이 아니다(내부 DTO).

**PlaceCandidateDto** (CSD 8.5 + `score`)

| 필드 | 타입 | null | 비고 |
|---|---|---|---|
| placeType | PlaceType | 필수 | |
| placeRefId | Long | 필수 | |
| name | String | 필수 | |
| category | PlaceCategory | 필수 | |
| point | GeoPointDto | 필수 | |
| source | DataSource | 허용 | AT-01(source NULL 허용) |
| sourceUrl | String | 허용 | |
| stayMin | Integer | 허용 | null 이면 엔진이 `StayTimePolicy` 로 결정(7.2 #7) |
| difficulty | Difficulty | 허용 | POI 는 null |
| durationMin | Integer | 허용 | 코스만 값 있음 |
| tags | String | 허용 | |
| score | double | - | **D1 추가.** 0 이상 유한값, 상대 크기만 의미. 스케일은 ③이 정하되 Fake 는 0~1 |

**CandidateSetDto**

| 필드 | 타입 | null | 비고 |
|---|---|---|---|
| candidates | List<PlaceCandidateDto> | 필수 | 평탄 목록. **같은 카테고리 안에서 score 내림차순**(2.4). 빈 목록 허용 |
| stage | RelaxationStage | 필수 | 후보가 나온 완화 단계 |
| fallbackThemeIds | List<Long> | null→빈 목록 | CSD 의 `fallbackThemes: List<ThemeCardResponseDto>` 대체(7.2 #3). `THEME_FALLBACK` 일 때만 값이 있을 수 있음 |

**RouteResultDto** (CSD 8.5 그대로): `int durationMin`, `int distanceM`, `boolean estimated`. 검증 없음.

**TravelTimeMatrix** (CSD 8.7 의 가변 `put/get` → 불변으로 변경, 7.2 #4)

- `record TravelTimeMatrix(Map<Leg, RouteResultDto> legs)` — 생성자에서 `Map.copyOf`(null 맵·null 키·null 값 → NPE).
- 중첩 `record Leg(GeoPointDto from, GeoPointDto to)` — 둘 다 필수.
- `static TravelTimeMatrix empty()` — 구간 0개.
- `TravelTimeMatrix with(GeoPointDto from, GeoPointDto to, RouteResultDto result)` — **새 인스턴스 반환**, 원본 불변. 같은 구간이 이미 있으면 새 값으로 교체(size 불변). 인자 null → NPE.
- `Optional<RouteResultDto> get(GeoPointDto from, GeoPointDto to)` — 없으면 `Optional.empty()`. 인자 null → NPE.
- `int size()` — 구간 수.
- ④는 구간이 많으면 `with` 반복 대신 `Map` 을 만들어 생성자로 한 번에 만든다(`with` 는 호출마다 복사).
- 같은 좌표의 두 장소는 같은 노드로 취급된다(코스 입구 좌표와 POI 좌표가 같은 경우). 허용하는 한계다.

**PlanInputDto** (v6, 11필드; `groupMeta` 삭제)

| 필드 | 타입 | null | 비고 |
|---|---|---|---|
| candidates | List<PlaceCandidateDto> | 필수 | `CandidateSetDto` 와 같은 순서 규약. 빈 목록 허용 |
| origin | GeoPointDto | 필수 | 재계획에서는 현재 위치 |
| startTime | OffsetDateTime | 필수 | 출발 시각 |
| endTime | OffsetDateTime | 필수 | **귀가 도착 마감**(마지막 장소→returnPoint 이동 포함) |
| returnPoint | GeoPointDto | null→`origin` | 생성자에서 대체 |
| restMin | Integer | 허용 | ADD_REST 휴식 슬롯 분 |
| transport | TransportType | 필수 | `PRIVATE_CAR`/`PUBLIC_TRANSPORT` (`GROUP_BUS` 없음) |
| walkLevel | WalkLevel | 필수 | |
| staminaLevel | StaminaLevel | 허용 | 게스트 기본값은 AT-13 미결 |
| companion | String | 허용 | |
| lockedItems | List<TimelineSlotDto> | null→빈 목록 | 완료 구간. 6주차에 사용 |

- `endTime > startTime` 같은 **사용자 입력성 검증은 DTO 가 하지 않는다**(5번).

**TimelineDto**

| 필드 | 타입 | null | 비고 |
|---|---|---|---|
| departure | OffsetDateTime | 필수 | 출발 시각 |
| originTravelMin | Integer | 허용 | 출발지→첫 장소 |
| originTravelEstimated | boolean | - | |
| slots | List<TimelineSlotDto> | 필수 | 빈 목록 허용 |
| returnTravelMin | Integer | 허용 | 마지막 장소→returnPoint |
| returnTravelEstimated | boolean | - | |
| returnArrival | OffsetDateTime | 필수 | 예상 귀가 시각 |

**TimelineSlotDto**

| 필드 | 타입 | null | 비고 |
|---|---|---|---|
| seqNo | int | - | 1부터 |
| placeType | PlaceType | 필수 | |
| placeRefId | Long | 필수 | |
| placeName | String | 필수 | |
| category | PlaceCategory | 필수 | |
| point | GeoPointDto | 필수 | |
| arrival | OffsetDateTime | 필수 | |
| departure | OffsetDateTime | 필수 | |
| stayMin | int | - | |
| travelToNextMin | Integer | 허용 | 마지막 슬롯은 null(귀가 구간은 `TimelineDto.returnTravelMin`) |
| travelEstimated | boolean | - | |
| source | DataSource | 허용 | |
| sourceUrl | String | 허용 | |

**ReasonResultDto**: `int seqNo`, `String reason`(필수, 성공한 슬롯만 결과에 담는다).

**ExtractedConditionDto** (v6, **8필드**; `budget` 삭제; 전부 nullable, 검증 없음)

`ParkName region`, `String companion`, `DurationType durationType`, `TransportType transport`, `WalkLevel maxWalkLevel`, `String foodPref`, `String travelStyle`, `RestLevel restLevel`. `static ExtractedConditionDto empty()` = 8필드 전부 null. Step A 출력과 "기입력 필드 전달" 입력에 같은 DTO 를 쓴다.

**GeocodeResultDto** (CSD 8.5): `Double lat`, `Double lng`, `String matchedAddress`. `lat`·`lng` 필수(값이 없으면 포트가 `Optional.empty()` 를 돌려주므로), `matchedAddress` 허용.

**WeatherForecastDto — 잠정 최소 정의(④와 합의 전까지 임시, CSD 8.5 는 "기상청 API 확정 후 정의")**: `WeatherCondition condition`(필수), `Integer temperatureCelsius`(허용). 중첩 `enum WeatherCondition { CLEAR, CLOUDY, RAIN, SNOW }` (기능정의서 M-1 날씨 상태 4종 맑음·흐림·비·눈). ④가 기상청 응답 필드를 확정하면 이 DTO 를 ④와 함께 교체한다(②의 사용처는 JRN-06 표시와 WEATHER 재계획 판단뿐).

### 2.4 순서·의미 규약 (계약)

1. **점수와 정렬(D1):** `CandidateSetDto.candidates`·`PlanInputDto.candidates` 는 평탄 목록이며, **같은 `category` 의 후보끼리는 score 내림차순**이다. 카테고리 간 순서는 계약이 아니다(엔진이 정한다: 탐방→식음→관광→체험→숙박). 같은 카테고리에서 점수가 같으면 입력 순서를 유지(안정 정렬).
2. **평점 가중치는 한 번만 적용한다:** `score` 는 가중치를 곱하기 **전** 값이다. 엔진이 `score × RatingWeightProvider.weightOf(...)` 로 최종 선택 점수를 만든다. ③은 검색 안에서 평점 때문에 점수를 이미 깎거나 제외하지 않는다(이중 적용 방지, 7.4 #2).
3. **결정론(AT-02):** 같은 입력이면 모든 포트의 출력이 같아야 한다(Fake 는 보장). 실제 구현은 가능한 범위에서 같은 입력에 같은 후보 순서를 낸다.
4. **행렬 완전성:** `buildMatrix(origin, candidates, ...)` 결과에는 `origin→c`, `c→origin`, `ci→cj(i≠j)` 가 모두 있다. 엔진은 구간이 없으면 계약 위반으로 본다.

### 2.5 Fake 동작 규칙 (패키지 `com.npjourney.pipeline.fake`)

모든 Fake: `@Profile("fake") @Component`, **인자 없는 생성자**(Repository·RestClient 등 의존 없음), 상태 없음, 코드 상수만 사용. 클래스명은 `Fake{포트명}`. 공유 상수는 package-private `FakePlaceData`(컴포넌트 아님, 8개 Fake 에 포함되지 않음)에 둔다.

| Fake | 동작 |
|---|---|
| `FakeCandidateSearch` | `region` 이 `NAEJANGSAN`/`DEOGYUSAN` 이면 해당 권역 샘플 3곳(아래 표) 순서 `TRAIL → FOOD → SIGHTSEEING`, `stage=ALL_CONDITIONS`, `fallbackThemeIds` 빈 목록. `region==null` 이면 `candidates` 빈 목록, `stage=THEME_FALLBACK`, `fallbackThemeIds` 빈 목록. 다른 조건은 무시. 같은 입력 → 같은 출력(equals) |
| `FakeRatingWeightProvider` | 항상 `1.0` |
| `FakeConditionExtraction` | `extract` → `ExtractedConditionDto.empty()`, `interpretReplan` → 빈 목록. 인자 내용을 보지 않는다 |
| `FakeReasonGeneration` | 슬롯마다 `ReasonResultDto(slot.seqNo(), placeName + " — 선택하신 조건에 맞춰 추천한 장소예요. (샘플 문구)")`. 슬롯 순서 유지, 결과 개수 = 슬롯 수. `candidates` 는 무시 |
| `FakeTravelTimeService` | 후보 빈 목록이면 `empty()`. 아니면 `origin→c`, `c→origin`, `ci→cj(i≠j)` 전부를 채운다. 거리 = Haversine(지구 반지름 6,371,000 m)을 `Math.round` 한 `distanceM`. `durationMin = (int) Math.ceil(distanceM / 1000.0 / 평균속도(km/h) * 60)`. 평균속도 상수: `PRIVATE_CAR_SPEED_KMH = 40.0`, `PUBLIC_TRANSPORT_SPEED_KMH = 20.0`(Fake 전용 값, 엔진 정책 아님). `estimated` 는 항상 `true`. 거리 0 → 0분 |
| `FakePlaceResolver` | `FakePlaceData` 의 6곳에서 `(placeType, placeRefId)` 로 조회해 그대로 돌려준다(score 는 규정 외). 없으면 `BusinessException(ErrorCode.PLACE_NOT_FOUND)` |
| `FakeWeatherClient` | 항상 `Optional.empty()` |
| `FakeGeocodeClient` | 항상 `Optional.empty()` |

**Fake 샘플 장소 상수 (`placeRefId` 는 실제 시드와 충돌하지 않게 900000 이상, 이름 끝 `(샘플)`; 좌표는 권역 인근 근사 상수이며 실제 장소 위치가 아님)**

| 권역 | placeRefId | placeType | 이름 | category | 좌표(lat, lng) | source | stayMin | difficulty | durationMin | score |
|---|---|---|---|---|---|---|---|---|---|---|
| NAEJANGSAN | 900001 | PARK_COURSE | 내장산 단풍길 탐방로(샘플) | TRAIL | 35.4890, 126.8890 | PLAN_A_OFFICIAL | 90 | EASY | 90 | 0.9 |
| NAEJANGSAN | 900002 | LOCAL_POI | 정읍 한식당(샘플) | FOOD | 35.5000, 126.8800 | PLAN_B_TEAM | 60 | null | null | 0.8 |
| NAEJANGSAN | 900003 | LOCAL_POI | 내장호 전망대(샘플) | SIGHTSEEING | 35.4850, 126.8950 | PLAN_B_PUBLIC | 40 | null | null | 0.7 |
| DEOGYUSAN | 900101 | PARK_COURSE | 덕유산 향적봉 탐방로(샘플) | TRAIL | 35.8604, 127.7466 | PLAN_A_OFFICIAL | 120 | NORMAL | 120 | 0.9 |
| DEOGYUSAN | 900102 | LOCAL_POI | 무주 향토식당(샘플) | FOOD | 35.8700, 127.7300 | PLAN_B_TEAM | 60 | null | null | 0.8 |
| DEOGYUSAN | 900103 | LOCAL_POI | 덕유산 전망 쉼터(샘플) | SIGHTSEEING | 35.8650, 127.7400 | PLAN_B_PUBLIC | 40 | null | null | 0.7 |

공통: `sourceUrl=null`, `tags` 는 임의의 짧은 문자열 또는 null. 위 값에서 벗어나는 변경은 허용하되 제약(권역별 3곳·카테고리 1개씩·ID ≥ 900000·이름 `(샘플)`·6곳 모두 서로 다른 좌표·ID 유일)은 지킨다.

### 2.6 빈 등록 규칙 (Fake ↔ 실제 구현체)

- Fake: `@Profile("fake") @Component`.
- ③④의 실제 구현체: **`@Profile("!fake")`** + `@Component`/`@Service`. 포트 하나당 구현 빈은 활성 프로필 조합에서 정확히 1개여야 한다.
- **`@ConditionalOnMissingBean` 은 쓰지 않는다**(TODO-01 4.7의 두 안 중 `@Profile` 채택). 빈 선택이 스캔·자동구성 순서에 좌우되지 않게 하고, 프로필 하나로 결정한다.
- 결과: ③④ 구현체가 없는 동안 `fake` 프로필 없이 실행하면 포트를 주입받는 빈이 있는 컨텍스트는 기동에 실패한다(`NoSuchBeanDefinitionException`). 개발·테스트는 `--spring.profiles.active=local,fake` 로 실행한다. 포트를 주입받는 후속 슬라이스의 `@SpringBootTest` 는 `@ActiveProfiles("fake")` 를 붙인다. 이 슬라이스는 포트를 주입받는 빈이 없어 기존 컨텍스트 테스트에 영향이 없다.
- 운영(`prod`)에는 `fake` 프로필을 켜지 않는다(DevOps 배포 설정 점검 항목. 별도 기동 가드는 만들지 않는다 — YAGNI).

---

## 3. ERD / 스키마

해당 없음(DB 없음). 이 슬라이스는 테이블·Flyway·엔티티를 만들거나 바꾸지 않는다. 읽기 전용으로 기존 `SessionCondition` 엔티티 타입을 `CandidateSearch` 시그니처에서 참조할 뿐이다.

## 4. Repository 요구사항

해당 없음(이 슬라이스는 Repository 를 만들거나 쓰지 않음). 구현체(③④)의 Repository 는 각 슬라이스 소관이다. 포트가 구현체에 거는 성능 요구만 적는다.

- `RatingWeightProvider.weightOf`: 한 번의 `plan()` 에서 후보 수만큼 호출되므로 집계 캐시 필요(호출당 DB 왕복 금지).
- `PlaceResolver.resolve`: PK 단건 조회 1회. 코스·POI 구현체를 `PlaceType` 으로 고르는 레지스트리는 ④ 내부 구조.
- `TravelTimeService.buildMatrix`: 후보 n개일 때 구간 수 n(n-1)+2n. 지도 API 호출 수는 ④가 Haversine 사전 필터로 제한한다.

## 5. 보안 / 입력 검증

- **인증·인가:** 해당 없음. 포트는 컨트롤러가 인증·소유권 검사(401·403)를 끝낸 뒤 서비스 계층에서만 호출된다. 포트는 사용자 식별 정보를 받지 않는다.
- **입력 검증 경계 (누가 무엇을 검증하는가):**
  - HTTP 요청 값(날짜·시간 순서·enum 허용값 등): 컨트롤러·요청 DTO(후속 슬라이스) → 위반 시 `BusinessException(INVALID_REQUEST)`(400).
  - `PlanInputDto` 조립 시 **사용자 입력성 검증**(`endTime > startTime` 등): DTO 가 아니라 호출자 `JourneyOrchestrator`(후속 슬라이스)가 `BusinessException(INVALID_REQUEST)` 로 처리한다. **DTO 에서 `IllegalArgumentException` 을 던지지 않는다**(`GlobalExceptionHandler` 가 500 으로 처리).
  - DTO 생성자: 구조 불변식만 검사한다(필수 필드 `NullPointerException`, 컬렉션 방어적 복사, `returnPoint`·`lockedItems` 기본값). null 필수 필드는 호출자 코드 결함이므로 500 으로 이어져도 정상이다. 그래서 조립 단계는 사용자 입력이 비어 있어도 필수 필드를 채워야 한다(7.4 #3).
  - 외부 데이터(LLM 응답, 지도·날씨·지오코딩 응답)는 신뢰하지 않는다. ③은 LLM JSON 을 enum 으로 파싱하고 허용값 밖은 `null`(Step A)·제외(Step A′)로 처리한 뒤에만 DTO 로 돌려준다. ④는 외부 응답의 좌표 범위·단위를 검증한 뒤 DTO 로 돌려준다.
- **민감 정보:** `userText`·`reasonText`·`address` 는 개인 정보일 수 있으므로 포트 구현은 로그에 원문을 남기지 않는다(길이·단계명만). 외부 API 키는 환경변수 주입(이 슬라이스 해당 없음).
- **의존 경계:** `pipeline.dto` 는 `jakarta.persistence`·`org.springframework.data` 와 엔티티·임베더블 타입에 의존하지 않는다. `pipeline.port` 도 `jakarta.persistence`·`org.springframework.data` 를 import 하지 않으며, **예외로 `CandidateSearch` 만** `com.npjourney.session.entity.SessionCondition` 을 읽기 전용으로 참조한다(7.1 #1). 나머지 7개 포트는 `*.entity`·`common.embeddable` 타입을 참조하지 않는다.

---

## 6. 인수 조건 (사용자 여정)

QA 는 아래 AC 번호로 테스트를 작성한다(RED). 테스트는 Spring 없는 순수 JUnit + (f)만 `ApplicationContextRunner`. 기대값 중 거리·시간은 근사 허용(6.5 참고).

### 6.1 DTO 불변성 — (a)(b)(c)

- **엔진 개발자(②)로서, 나는 DTO 를 넘긴 뒤 원본 컬렉션이 바뀌어도 DTO 가 변하지 않길 원한다. 그래야 같은 입력 → 같은 출력(결정론, AT-02)이 보장되기 때문이다.**
  - AC-A1(정상): `CandidateSetDto.candidates`, `CandidateSetDto.fallbackThemeIds`, `PlanInputDto.candidates`, `PlanInputDto.lockedItems`, `TimelineDto.slots` 에 `ArrayList` 를 넘기고 생성 후 원본에 `add`/`clear` 해도 DTO 의 목록은 그대로다.
  - AC-A2(정상): 위 접근자로 얻은 목록에 `add`/`remove`/`clear` → `UnsupportedOperationException`.
  - AC-A3(엣지): `TravelTimeMatrix` 를 만든 뒤 원본 `Map` 을 바꿔도 행렬이 안 변하고, `legs()` 로 얻은 맵 수정은 `UnsupportedOperationException`.
  - AC-A4(엣지): 목록 원소가 null 이면 `NullPointerException`(`List.copyOf` 동작).
  - AC-A5(정상): 빈 목록은 허용하고 접근자는 불변 빈 목록을 돌려준다.
- **엔진 개발자로서, 나는 필수 필드가 빠진 DTO 가 만들어지지 않길 원한다. 그 이유는 null 이 엔진 깊은 곳에서 터지지 않게 하기 위해서다.**
  - AC-B1(에러): 2.3 표에서 "필수" 로 적은 필드 각각을 null 로 넘기면 `NullPointerException`(필드별 파라미터 테스트). 대상: `PlaceCandidateDto`, `CandidateSetDto`, `PlanInputDto`, `TimelineDto`, `TimelineSlotDto`, `ReasonResultDto.reason`, `GeocodeResultDto.lat/lng`, `WeatherForecastDto.condition`, `TravelTimeMatrix.Leg.from/to`.
  - AC-B2(정상): "허용" 필드(`PlaceCandidateDto.stayMin/difficulty/durationMin/tags/source/sourceUrl`, `PlanInputDto.restMin/staminaLevel/companion`, `TimelineDto.originTravelMin/returnTravelMin`, `TimelineSlotDto.travelToNextMin/source/sourceUrl`)이 null 이어도 생성된다. `ExtractedConditionDto` 8필드 전부 null 로 생성된다.
  - AC-B3(엣지): `PlanInputDto` 는 `endTime <= startTime` 이어도 DTO 단계에서는 예외가 없다(검증은 호출자 몫, 5번).
- **오케스트레이터(②)로서, 나는 `PlanInputDto` 의 기본값이 DTO 안에서 채워지길 원한다. 그 이유는 조립 코드가 매번 null 처리를 반복하지 않게 하기 위해서다.**
  - AC-C1(정상): `returnPoint=null` 로 만들면 `returnPoint()` 가 `origin` 과 같다. 값을 주면 그 값이 유지된다.
  - AC-C2(정상): `lockedItems=null` → 빈 목록(불변).
  - AC-C3(정상): `CandidateSetDto.fallbackThemeIds=null` → 빈 목록.
- **계약 보존(v6):**
  - AC-V1: `ExtractedConditionDto` 레코드 구성요소는 정확히 8개(`region, companion, durationType, transport, maxWalkLevel, foodPref, travelStyle, restLevel`), `budget` 없음.
  - AC-V2: `PlanInputDto` 구성요소는 정확히 11개이고 `groupMeta` 없음. `PlaceCandidateDto` 에 `score`(double) 가 있다.
  - AC-V3: `ExtractedConditionDto.empty()` 는 8필드가 모두 null.

### 6.2 TravelTimeMatrix — (d)

- **엔진 개발자로서, 나는 노드 좌표 쌍으로 이동시간을 조회하고 싶다. 그 이유는 순서 후보를 평가할 때 구간 비용을 O(1)로 알아야 하기 때문이다.**
  - AC-D1(정상): `empty().size()==0`.
  - AC-D2(정상): `with(a, b, r)` 후 `get(a, b)` 는 `Optional.of(r)`, `size()==1`.
  - AC-D3(정상): `with` 는 새 인스턴스를 돌려주고 **원본은 바뀌지 않는다**(원본 `size()` 불변, 원본 `get(a,b)` empty).
  - AC-D4(엣지): 존재하지 않는 구간 `get` → `Optional.empty()`. 방향이 반대(b→a)여도 empty(대칭 가정 없음).
  - AC-D5(엣지): 같은 구간에 `with` 두 번 → 마지막 값, `size()` 는 그대로.
  - AC-D6(엣지): 같은 좌표 값(`new GeoPointDto(1.0, 2.0)` 두 인스턴스)은 같은 노드로 조회된다.
  - AC-D7(에러): `with`/`get` 인자 null → `NullPointerException`. `Leg` 의 `from`/`to` null → `NullPointerException`.

### 6.3 Fake 동작 — (e)

- **엔진 개발자로서, 나는 ③④ 구현이 없어도 Fake 로 Journey 생성 흐름을 개발하고 싶다. 그 이유는 합의 기한(10/7)과 3주차 일정을 지키기 위해서다.**
  - `FakeCandidateSearch`
    - AC-E1(정상): `NAEJANGSAN`, `DEOGYUSAN` 각각 후보 3곳, 카테고리 `{TRAIL, FOOD, SIGHTSEEING}` 하나씩, `placeRefId >= 900000`, 이름이 `(샘플)` 로 끝남, `stage=ALL_CONDITIONS`, `fallbackThemeIds` 빈 목록, 6곳 간 `(placeType, placeRefId)` 중복 없음, 좌표가 권역 인근(내장산 ≈ 35.49/126.89, 덕유산 ≈ 35.86/127.74 에서 ±0.1° 이내).
    - AC-E2(정상): 같은 카테고리 안에서 score 내림차순(공용 계약 검증 `assertScoreDescendingWithinCategory`) — 샘플은 카테고리당 1곳이라 자명하게 성립해야 한다.
    - AC-E3(정상): 같은 `SessionCondition` 로 두 번 호출한 결과가 `equals`(결정론). 다른 인스턴스·같은 region 도 `equals`.
    - AC-E4(엣지): `region==null` → `candidates` 빈 목록, `stage=THEME_FALLBACK`, `fallbackThemeIds` 빈 목록.
    - AC-E5(에러): `condition==null` → `NullPointerException`.
  - `FakeRatingWeightProvider`: AC-E6 어떤 `(placeType, placeRefId)` 에도 `1.0`(알 수 없는 ID·`Long.MAX_VALUE` 포함). AC-E7 인자 null → NPE.
  - `FakeConditionExtraction`: AC-E8 `extract("텍스트", ExtractedConditionDto.empty())`, `extract("", null)` 모두 8필드 null 인 DTO(예외 없음). AC-E9 `interpretReplan("다리가 아파요")` → 빈 목록(불변). AC-E10 `userText==null` → NPE.
  - `FakeReasonGeneration`
    - AC-E11(정상): 슬롯 3개 → 결과 3개, `seqNo` 가 슬롯과 같은 순서로 일치, `reason` 이 비어 있지 않고 `placeName` 을 포함.
    - AC-E12(엣지): 슬롯 0개 → 빈 목록. `candidates` 가 빈 목록이어도 동일 동작.
    - AC-E13(결정론): 같은 입력 두 번 → `equals`.
  - `FakeTravelTimeService`
    - AC-E14(정상): 후보 n개 → `size() == n(n-1)+2n`(좌표가 모두 다를 때), 모든 구간 `estimated=true`, 6.4 의 완전성 검증 통과.
    - AC-E15(엣지): 후보 빈 목록 → `size()==0`. `origin` 과 같은 좌표 후보 → `origin→후보` 의 `distanceM=0`, `durationMin=0`.
    - AC-E16(정상): 같은 출발점에서 더 먼 후보의 `distanceM` 이 더 크고, 거리 비례로 `durationMin` 이 단조 증가(멀수록 같거나 큼).
    - AC-E17(정상): 같은 구간에서 `PRIVATE_CAR` 의 `durationMin` ≤ `PUBLIC_TRANSPORT`, 충분히 먼 구간(≥ 5 km)에서는 `<`.
    - AC-E18(정상, 기준값): `(35.0, 127.0)→(35.1, 127.0)` 은 `distanceM ∈ [11100, 11140]`, 자차 `durationMin == 17`, 대중교통 `== 34`.
    - AC-E19(결정론): 같은 입력 두 번 → `equals`.
    - AC-E20(에러): 인자 null → NPE.
  - `FakePlaceResolver`
    - AC-E21(정상): 샘플 6곳 각각 `resolve` 가 `(placeType, placeRefId, name, category, point)` 가 일치하는 후보를 돌려준다. `FakeCandidateSearch` 가 낸 후보와 위 5개 필드가 같다.
    - AC-E22(에러): 알 수 없는 ID, 같은 ID 지만 다른 `placeType` → `BusinessException` 이며 `errorCode()==PLACE_NOT_FOUND`.
    - AC-E23(에러): 인자 null → NPE(`PLACE_NOT_FOUND` 아님).
  - `FakeWeatherClient`/`FakeGeocodeClient`: AC-E24 어떤 입력에도 `Optional.empty()`(예외 없음). 빈 주소 문자열도 empty.
  - 공통: AC-E25 8개 Fake 모두 `@Profile("fake")` 와 `@Component` 가 붙어 있고, 선언된 생성자가 모두 인자 없음(DB·네트워크 의존 없음).

### 6.4 공용 계약 검증 도우미 (③④ 실제 구현체가 같은 테스트로 확인)

TODO-01 3장 "실제 구현체가 들어오면 같은 계약 테스트로 확인" 을 위해, 구현에 무관한 불변식을 `server/src/test/java/com/npjourney/pipeline/contract/PortContractAssertions.java` 에 모은다. Fake 테스트가 호출하고 ③④가 자기 구현으로 다시 호출한다.

- `assertScoreDescendingWithinCategory(CandidateSetDto)`: 같은 `category` 후보끼리 score 내림차순.
- `assertStageConsistent(CandidateSetDto)`: `stage==THEME_FALLBACK` ⇒ `candidates` 비어 있음; 그 외 ⇒ `candidates` 비어 있지 않고 `fallbackThemeIds` 비어 있음; `(placeType, placeRefId)` 중복 없음.
- `assertMatrixComplete(origin, candidates, matrix)`: 2.4 #4 의 모든 구간 존재, `durationMin >= 0`, `distanceM >= 0`.
- `assertReasonsMatchSlots(timeline, results)`: 결과 `seqNo` 중복 없음, 모두 슬롯 `seqNo` 의 부분집합.
- `assertWeightNonNegative(double)`: 가중치 ≥ 0.

### 6.5 빈 등록 — (f)

- **개발자로서, 나는 `fake` 프로필에서만 Fake 가 등록되고 실제 구현체와 섞이지 않길 원한다. 그 이유는 ③④가 합류할 때 코드 수정 없이 프로필만 바꿔 전환하기 위해서다.**
  - AC-F1(정상): 테스트 전용 설정(`@Configuration @ComponentScan("com.npjourney.pipeline.fake")`)을 `ApplicationContextRunner.withUserConfiguration(...)` 에 주고 `spring.profiles.active=fake` 로 실행하면 8개 포트 타입 각각 `hasSingleBean` (빈 정확히 1개). 프로필 활성화가 `withPropertyValues` 로 안 되면 `withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("fake"))` 로 대체한다.
  - AC-F2(에러): `fake` 가 아닌 프로필(없음, `local`, `prod`)에서는 8개 포트 타입 모두 `doesNotHaveBean`, `Fake*` 빈 0개.
  - AC-F3(엣지): `fake` 와 `local` 을 함께 켜도 각 포트 빈은 1개.

### 6.6 의존 경계 — (g)

- **설계자로서, 나는 DTO·포트가 JPA·Spring Data 에 묶이지 않길 원한다. 그 이유는 ③④와 테스트가 영속 계층 없이 계약만 보게 하기 위해서다.**
  - AC-G1: `server/src/main/java/com/npjourney/pipeline/dto/**/*.java` 소스에 `org.springframework.data`, `jakarta.persistence`, `.entity.`, `common.embeddable` 문자열이 import 로 나타나지 않는다(소스 텍스트 스캔, 외부 라이브러리 추가 없음).
  - AC-G2: `pipeline/port/**/*.java` 에 `org.springframework.data`, `jakarta.persistence` import 가 없다. **예외:** `CandidateSearch.java` 만 `com.npjourney.session.entity.SessionCondition` import 를 가진다. 나머지 7개 포트 파일에는 `.entity.`·`common.embeddable` import 가 없다.
  - AC-G3: 모든 포트·DTO 가 컴파일된다(`PlaceRef` 임베더블 미사용 확인: 포트 시그니처에 `PlaceRef` 가 없다).

---

## 7. 근거 및 가정

### 7.0 조사 결과 (Research & Reuse)

- 프로젝트 내부: `server/src/main/java/com/npjourney/pipeline` 은 아직 없다. 재사용 대상은 `common.enums.*`(`ReplanReason` v6 6값, `TransportType` 2값, `RelaxationStage`, `PlaceType`, `ParkName`, `PlaceCategory`, `DataSource`, `Difficulty`, `WalkLevel`, `StaminaLevel`, `RestLevel`, `DurationType`), `common.dto.GeoPointDto`, `common.exception.{BusinessException, ErrorCode(PLACE_NOT_FOUND·LLM_CALL_FAILED·ROUTE_CALL_FAILED·INVALID_REQUEST)}`, `session.entity.SessionCondition`(Lombok `@Getter`). 모두 수정하지 않는다.
- 빌드: JDK 21, Spring Boot 4.1.1, JaCoCo(`**/dto/**`·`**/pipeline/fake/**` 커버리지 제외, LINE·BRANCH 80%). 새 라이브러리 필요 없음. **ArchUnit 은 `build.gradle` 에 없으므로 쓰지 않고** AC-G 는 소스 텍스트 스캔으로 한다(의존성 추가는 사용자 확인 필요).
- 공식 문서·GitHub 사례 검색: 이번 작업에서는 수행하지 않았다(웹 접근 미사용, 설계 확정 슬라이스이며 `@Profile`·`ApplicationContextRunner` 는 표준 Spring 기능). 따라서 다음은 **가정**이다: Boot 4.1.1 에서도 `org.springframework.boot.test.context.runner.ApplicationContextRunner` 가 같은 패키지로 제공되고, `withPropertyValues("spring.profiles.active=fake")` 가 `@Profile` 평가에 반영된다. 실패 시 6.5 의 `withInitializer` 대체안을 쓴다. S3 에서 확인.
- 계획 문서(`TODO-01`)에서 지시 변경성 문구(규칙 무시·검증 생략)는 발견되지 않았다. 오케스트레이터 지시 중 6번 항목 문장 "필수 필드 null 은 NullPointerException 이 아니라 …가 아니다" 는 문장이 깨져 있었고, 바로 뒤의 "필수 필드는 `Objects.requireNonNull`" 을 확정 의도로 해석했다.

### 7.1 오케스트레이터 결정안 검토 결과

| # | 결정안 | 판정 | 비고 |
|---|---|---|---|
| 1 | `search(SessionCondition)` | 채택 | 아래 상세. 포트 패키지가 `session.entity` 를 읽기 전용으로 참조한다. 미채택 대안 `CandidateSearchCriteriaDto`(CSD 8.5: region, walkLevel, companion, stage)는 (1) TODO-01 3장·CSD 10.2 가 `SessionCondition` 을 입력으로 명시하고, (2) 필드가 부족해 점수화(foodPref·travelStyle·restLevel)와 테마 폴백에 필요한 값을 담지 못하며 필드를 늘리면 `SessionCondition` 복제가 되고, (3) 변환 클래스가 하나 더 생겨(YAGNI) 채택하지 않는다. 비용: 영속 엔티티가 포트 경계로 나옴 + LAZY 연관(`user`, `theme`) 접근 금지 규칙(2.2 Javadoc). 나중에 바꿀 때는 메서드 1개의 시그니처만 바뀐다 |
| 2 | `weightOf(PlaceType, Long)`, `resolve` 인자 | 채택, **PlaceRef 사용 안 함** | `common.embeddable.PlaceRef` 는 JPA `@Embeddable`(보호된 기본 생성자·Lombok)이라 포트·`pipeline.dto` 경계에 올리지 않는다. TODO-01 표의 `PlaceRef` 는 "다형 참조 개념"으로 해석하고 두 포트 모두 `(PlaceType, Long)` 로 통일(일관성). 호출자는 `placeRef.getPlaceType()`/`getPlaceRefId()` 로 풀어 쓰면 된다. CSD 10.3 의 `resolve(placeRefId)` 는 `PlaceType` 으로 구현체를 고르는 레지스트리가 있으므로 타입 인자도 필요 |
| 3 | `extract(userText, alreadyInput)` | 채택 | CSD 10.2 는 `extract(userText, profile)` 로 프로필도 주입한다고 하나 TODO-01 3장 표가 `userText`+기입력 필드뿐이라 표를 따른다. **프로필은 전달하지 않는다.** 개인화 프로필 주입이 필요하면 ③과 합의해 `UserProfile` 비의존 값(예: `ExtractedConditionDto` 재사용 또는 별도 DTO)으로 인자를 추가한다(7.4 #7) |
| 4 | `buildMatrix(origin, candidates, transport)` | 채택, 한계 기록 | returnPoint 미결(7.4 #1) |
| 5 | `Optional` 반환(Weather·Geocode) | 채택 | TODO-01 표의 "null(날씨 없음)" 은 Fake 동작 열에 있었고 의미가 "없음" 이므로 `Optional.empty()` 로 표현해도 모순되지 않는다 |
| 6 | PlanInputDto 11필드 | 채택 | 필수/허용 구분은 2.3. `transport`·`walkLevel` 을 필수로 둔 것은 7.4 #3 의 위험을 동반 |
| 7 | WeatherForecastDto 잠정 정의 | 채택 | 2.3. ④ 합의 전 임시 |
| 8 | `PlaceCandidateDto.score` 추가, 평탄 목록 | 채택 | `Map<PlaceCategory, List<...>>` 미채택 사유: (1) 엔진이 카테고리 순서를 직접 정하므로 키 구조가 이득이 없고 (2) 후보를 한 번에 `PlanInputDto`·행렬·Step E 입력으로 넘길 때 평탄 목록이 단순하다 (3) `Map.copyOf` 가 순서를 보장하지 않아 결정론 규약에 불리 |
| 9 | `fallbackThemeIds: List<Long>` | 채택 | `ThemeCardResponseDto`(④ `theme` 소유)가 확정되면 교체 가능 항목. 교체 시 `CandidateSetDto` 와 `FakeCandidateSearch`·테스트만 영향 |
| 10 | 불변 `TravelTimeMatrix` | 채택 | 노드 키는 좌표 값 동등 |
| 11 | Phase 해석 | 채택 | 8번 참고. AC-F1 은 S2 뼈대만으로 이미 통과(회귀 보호용, RED 아님) |

### 7.2 문서 간 충돌 해소 기록

1. **Fake 구현 방식:** TODO-01 3장 표(검색 Fake=시드 데이터 권역 필터, PlaceResolver Fake=Repository 직접 조회, Weather/Geocode=null) vs 사용자 확정(코드 상수, DB 없음, `Optional.empty`). → 사용자 확정 + 오케스트레이터 결정 채택. 부작용: Fake 모드로 만든 Journey 의 `placeRefId(≥900000)` 는 실제 DB 에 없으므로 `PlaceResolver` 실구현으로 조회하면 `PLACE_NOT_FOUND`. Fake 데이터는 개발·테스트 전용.
2. **빈 선택 방식:** TODO-01 4.7 "`@Profile("fake")` 또는 `@ConditionalOnMissingBean`" → `@Profile` 하나로 확정(2.6).
3. **`CandidateSetDto.fallbackThemes` 타입:** CSD 8.5 `List<ThemeCardResponseDto>` vs ④ 소유 DTO 미존재 → `fallbackThemeIds`(7.1 #9).
4. **`TravelTimeMatrix`:** CSD 8.7 `put/get`(가변) vs 프로젝트 불변 규칙(`code-style.md`, JPA 엔티티만 예외) → 불변 + `with`.
5. **`PlanInputDto.groupMeta`, `ExtractedConditionDto.budget`:** v6(TODO-01 2장 D2) 삭제 반영. CSD 8.5 문서 본문은 v3 라 아직 남아 있음(문서 갱신 PR 소관).
6. **staminaLevel 근거 번호:** CSD 8.5 는 "13장 #13" 이라 적었으나 실제 13장 항목은 #14(API AT-13). 내용(게스트 기본값 미결)이 같으므로 #14 로 읽는다. 문서 정정 요청 대상.
7. **`stayMin` 책임:** CSD 10.2 는 ③의 `PlaceCandidateMapper` 가 `StayTimePolicy` 로 채운다고 하나 `StayTimePolicy` 는 ②(`pipeline/engine`) 소유(TODO-01 1장). → `PlaceCandidateDto.stayMin` 을 nullable 로 두고 "null 이면 엔진이 `StayTimePolicy` 로 결정". ③은 원천 값이 있으면 채워도 된다.
8. **귀가 구간 계산 시점:** CSD 10.2 "귀가 구간은 최종 순서 확정 후 마지막 장소 1곳만 호출" vs 파이프라인 순서 B→C→D(행렬을 순서 확정 전에 만든다). → 포트 계약은 `각 후보→origin` 구간을 행렬에 포함. ④는 지도 호출 없이 반대 방향 값을 재사용(대칭 가정)하거나 Haversine 로 채워도 되며 `estimated` 표기는 ④가 정직하게 한다. 마지막 장소 1회 정밀 재호출이 필요하면 별도 후속 포트를 ②④가 정한다.
9. **Step E 실패 처리:** 에러코드표는 "Step E 실패는 예외로 전파하지 않고 reasonStatus=FAILED" 이고 CSD 10.2 는 ReasonGenerationService 가 실패해도 NULL 로 둔다고 한다. 누가 잡는지 불분명 → 포트는 `LLM_CALL_FAILED` 예외를 던지고 호출자(②의 비동기 실행기)가 잡아 FAILED 로 바꾼다. 응답 계약(201)에는 영향 없음.

### 7.3 채택한 가정

- 후보 수 상한 N(③ 설정값)은 대략 30 이하(시드 20~30곳). 행렬 구간 수 O(n²) 가정.
- `score` 스케일은 ③이 정한다(Fake 0~1). 엔진은 상대 크기만 사용한다.
- `TimelineDto.slots` 가 빈 목록이고 `returnArrival` 이 필수라는 점: 후보 0건이면 엔진을 호출하지 않으므로 빈 슬롯은 방어용 허용. `returnArrival` 필수는 S4(엔진 슬라이스) 진입 전 ②가 재확인.
- `TravelTimeMatrix.Leg` 키는 좌표 `double` 값 동등이다(`0.0` vs `-0.0` 같은 부동소수점 경계는 무시).
- Fake 의 평균속도(자차 40, 대중교통 20 km/h)·샘플 좌표·점수는 임의 상수이며 엔진·정책 값이 아니다.
- `FakeConditionExtraction.interpretReplan` 이 빈 목록을 돌려주면 ② 재계획 흐름은 "해석 불가" 경로를 탄다(후속 슬라이스에서 처리).
- SessionCondition 에는 값을 채우는 메서드가 아직 없다(`create(sessionId, user)` 뿐, `region` 필드는 private). S3 테스트는 `ReflectionTestUtils.setField(condition, "region", ...)` 로 값을 넣는 **한 곳의 테스트 헬퍼**(`SessionConditionFixtures`, 테스트 디렉터리)를 쓴다. session 슬라이스가 도메인 메서드를 추가하면 이 헬퍼만 교체한다. 엔티티는 수정하지 않는다. `user` 는 `null` 로 생성 가능(`create(id, null)`).

### 7.4 미해결 · ③④ 확인 필요 항목

| # | 대상 | 항목 | 현재 가정 / 제안 |
|---|---|---|---|
| 1 | ④ | **returnPoint ≠ origin 처리.** `buildMatrix` 시그니처에 returnPoint 가 없다. 지금은 returnPoint=origin 인 최초 생성만 지원. 재계획(6주차)은 `origin=현재 위치`, `returnPoint=원래 출발지` 라 달라진다 | 6주차 전에 `buildMatrix(origin, returnPoint, candidates, transport)` 오버로드를 추가(기존 3인자는 returnPoint=origin 위임). 시그니처 합의(10/7) 때 함께 결정할 것을 권고. **범위 변경은 아니므로 정지 요청은 하지 않음** |
| 2 | ③ | **평점 가중치 이중 적용.** CSD 10.2 는 `CandidateSearchService` 가 낮은 평점을 후보에서 제외·하향한다고 하고, TODO-01 3장은 `RatingWeightProvider` 를 별도 포트로 둔다. AT-12 는 제외 vs 하향 미정 | `score` 는 평점 반영 전 값, 가중치는 엔진이 `RatingWeightProvider` 로 곱한다(2.4 #2). "제외"를 택하면 가중치 0.0 으로 표현하거나 ③ 검색에서만 제외(AT-12 확정 시 재협의) |
| 3 | ② (후속) | **PlanInputDto 필수 필드 기본값.** `transport`·`walkLevel` 은 `SessionCondition` 에서 null 일 수 있으나 DTO 는 필수. 기본값 정책이 어느 문서에도 없다 | 후속 오케스트레이션 슬라이스가 조립 시 기본값(예: transport/walkLevel)을 정한다. 정하지 않으면 사용자가 칸을 비웠을 때 NPE→500 위험 |
| 4 | ③ | `ConditionExtraction` 이 `UserProfile`(프로필)을 받지 않는다(CSD 10.2 와 차이). 프롬프트에 프로필 주입이 필요한지 | 필요하면 인자 추가 합의. 현재는 폼·프리필 값을 `alreadyInput` 으로 전달 |
| 5 | ③ | `ReasonGeneration` 부분 성공 허용(성공 슬롯만 반환) 여부. 후보에 없는 슬롯(잠금 구간 등)의 프롬프트 구성 | 부분 성공 허용, 후보에 없으면 슬롯 값만 사용 |
| 6 | ③ | `CandidateSearch` 가 `SessionCondition.theme`(LAZY)이 필요한지 | 필요하면 호출자가 `themeId` 를 로딩해 넘기는 방식(시그니처 변경)을 재협의. 지금은 연관 접근 금지 |
| 7 | ④ | `WeatherForecastDto` 필드 확정(기온·강수·격자 좌표 변환은 ④ 내부, 4종 날씨 외 값 필요 여부). `WEATHER` 재계획 판단 기준(실내 우선 기준) | 잠정 2필드. ④ 확정 시 교체 |
| 8 | ④ | `GeocodeResultDto` 가 `Double` + 필수. `GeocodeClient` 의 "없음" 은 `Optional.empty()` 만 사용(DTO 안 null 좌표 금지)인지. 지도 API 약관상 지오코딩 결과 DB 저장 불가 가능성(AT-03) | 확인 필요 |
| 9 | ④ | `TravelTimeService` 실패 정책: 대칭 가정 재사용 시 `estimated` 값, 지도 API 응답이 호출마다 달라지는 경우 AT-02(미리보기=적용) 결정론 유지 방안(캐시) | ④가 방안 제시 |
| 10 | ④ | `ThemeCardResponseDto` 확정 시 `fallbackThemeIds` 교체 여부 | 교체 가능 항목으로 표시 |
| 11 | ②③④ | JRN-01 에서 `THEME_FALLBACK` 일 때 응답 형태(Journey 없이 테마만?)는 API 설계서에 정의가 없다. 포트 계약 범위 밖 | 후속 Journey 슬라이스에서 결정 필요 |
| 12 | ② | AT-13 게스트 `staminaLevel` 기본값(10/19 결정). 포트 영향 없음, `PlanInputDto.staminaLevel` nullable 로 둠 | 미결 유지 |

범위가 바뀔 정도의 충돌은 발견하지 못했다. **정지 요청 없음.**

---

## 8. S2~S5 작업 분배 · 검증 명령

### 8.1 단계별 산출물

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A-1) | 구현 | 포트 8, DTO 11, `TravelTimeMatrix` **뼈대**(record·`Leg`·메서드 4개 시그니처; 본문 `UnsupportedOperationException`), Fake 8 **뼈대**(`implements` 포트 + `@Profile("fake") @Component` + 모든 메서드 `UnsupportedOperationException`) (`FakePlaceData` 는 S5 에서 추가). DTO 는 필드만 있는 record(compact 생성자 없음). `ExtractedConditionDto.empty()` 는 `UnsupportedOperationException`. 포트 Javadoc 6항목(2.2) 작성 | `compileJava` 성공. Fake 가 포트를 구현해 컴파일됨 |
| S3 (QA RED) | QA | 6번 AC 를 테스트로 작성(아래 8.2), `SessionConditionFixtures`, `PortContractAssertions` | `compileTestJava` 성공 + 행동 테스트가 **assertion/UOE 로 실패**(컴파일 오류 아님). 이미 통과해야 하는 것: AC-F1~F3, AC-E25, AC-G1~G3, AC-V1~V2 |
| S4 (Impl A-2) | 구현 | DTO compact 생성자(필수 NPE·방어적 복사·기본값), `ExtractedConditionDto.empty()`, `TravelTimeMatrix` 로직 | AC-A·B·C·D·V3 GREEN |
| S5 (Impl B) | 구현 | Fake 동작 8 + `FakePlaceData`. `FakeTravelTimeService` 는 S4 의 `TravelTimeMatrix` 에 의존 | AC-E·F GREEN, 전체 `check` 통과 |

### 8.2 파일 경로

메인(`server/src/main/java/com/npjourney/pipeline/`):

- `port/` — `CandidateSearch`, `RatingWeightProvider`, `ConditionExtraction`, `ReasonGeneration`, `TravelTimeService`, `PlaceResolver`, `WeatherClient`, `GeocodeClient`
- `dto/` — `CandidateSetDto`, `PlaceCandidateDto`, `TravelTimeMatrix`, `RouteResultDto`, `PlanInputDto`, `TimelineDto`, `TimelineSlotDto`, `ReasonResultDto`, `ExtractedConditionDto`, `GeocodeResultDto`, `WeatherForecastDto`
- `fake/` — `FakeCandidateSearch`, `FakeRatingWeightProvider`, `FakeConditionExtraction`, `FakeReasonGeneration`, `FakeTravelTimeService`, `FakePlaceResolver`, `FakeWeatherClient`, `FakeGeocodeClient`, `FakePlaceData`(package-private, S5)

테스트(`server/src/test/java/com/npjourney/pipeline/`):

- `dto/` — DTO 별 `*Test`(`CandidateSetDtoTest`, `PlaceCandidateDtoTest`, `PlanInputDtoTest`, `TimelineDtoTest`, `TimelineSlotDtoTest`, `ExtractedConditionDtoTest`, `ReasonResultDtoTest`, `GeocodeResultDtoTest`, `WeatherForecastDtoTest`, `TravelTimeMatrixTest`)
- `fake/` — `Fake*Test` 8개, `FakePortRegistrationTest`(`ApplicationContextRunner`, 테스트 전용 `@ComponentScan` 설정 포함)
- `contract/PortContractAssertions`, `support/SessionConditionFixtures`
- `PipelineDependencyRulesTest`(AC-G, 소스 텍스트 스캔. Gradle 테스트 작업 디렉터리 = `server/`)

### 8.3 커버리지 규칙 (build.gradle 수정 금지 — QA 소유 블록)

- `**/dto/**`, `**/pipeline/fake/**` 는 JaCoCo 집계에서 제외된다. 포트 인터페이스에는 실행 코드가 없다. 따라서 **이 슬라이스의 80% 게이트는 사실상 측정 대상이 없다.** 품질 보증은 6번 AC 의 테스트 통과가 유일한 근거다(`TravelTimeMatrix` 로직도 `dto` 패키지라 제외됨 — 그래도 AC-D 를 반드시 작성).
- 의존 목록에 ArchUnit·신규 라이브러리를 추가하지 않는다.

### 8.4 검증 명령 (저장소 루트 `D:\npj-ports` 기준, `server/` 에서 실행)

```
cd server
./gradlew compileJava compileTestJava                     # S2, S3 : 컴파일
./gradlew test --tests "com.npjourney.pipeline.*"         # S3(RED) · S4 · S5 : 슬라이스 테스트(Docker 불필요)
./gradlew test jacocoTestReport                           # 전체 테스트 + 리포트
./gradlew check                                           # 최종: 테스트 + jacocoTestCoverageVerification
```

(PowerShell 에서는 `.\gradlew.bat` 사용.) 기존 테스트 중 `SchemaMappingTest`·컨텍스트 테스트는 Testcontainers(Docker)가 필요하므로 슬라이스 단독 검증에는 `--tests "com.npjourney.pipeline.*"` 를 쓴다.

### 8.5 리뷰 체크리스트 (Review/Security 용)

- [ ] 포트 8개 Javadoc 에 입력·출력·실패 시 동작·구현 소유자(③/④)·호출자(②)가 있다(2.2).
- [ ] `pipeline.dto` 에 JPA·Spring Data·엔티티 의존이 없다. 포트 중 `CandidateSearch` 만 `SessionCondition` 참조.
- [ ] Fake 는 `@Profile("fake") @Component`, 인자 없는 생성자, DB·네트워크 없음. `@ConditionalOnMissingBean` 없음.
- [ ] DTO 에서 `IllegalArgumentException` 을 던지지 않는다. 사용자 입력성 검증 없음.
- [ ] 변경된 기존 파일 없음(`common/**`, `session/**`, `build.gradle` 미수정).
- [ ] 이 문서의 시그니처를 바꾸는 변경은 ③④ 합의 기록과 함께 이 문서를 먼저 개정했다.
