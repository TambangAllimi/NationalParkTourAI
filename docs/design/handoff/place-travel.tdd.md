# TDD Evidence: place-travel (PlaceResolver·TravelTimeService 실구현)

## RED (S3, 2026-11-16)

실행: `./gradlew test --tests` 로 새 테스트 5개 클래스 + SearchStructureTest + FakePortRegistrationTest 만 실행(전체 스위트 미실행). 테스트 소스 컴파일 성공.

| 인수 조건 | 테스트 | RED 증거 |
|---|---|---|
| AC-PT-R1 | DbPlaceResolverIntegrationTest#resolvesCourse | UnsupportedOperationException |
| AC-PT-R2 | DbPlaceResolverIntegrationTest#resolvesPoi | UnsupportedOperationException |
| AC-PT-R3 | DbPlaceResolverIntegrationTest#missingCourseIsNotFound, #missingPoiIsNotFound | BusinessException 기대, 실제 UOE |
| AC-PT-R4 | DbPlaceResolverIntegrationTest#courseWithoutCoordinatesIsNotFound, DbPlaceResolverTest#poiWithoutCoordinatesIsNotFound(3) | BusinessException 기대, 실제 UOE |
| AC-PT-R5 | DbPlaceResolverIntegrationTest#sameIdDifferentTypeResolvesDifferentPlaces | UnsupportedOperationException |
| AC-PT-R6 | DbPlaceResolverIntegrationTest#nullTypeThrowsNpe, #nullIdThrowsNpe | NPE 기대, 실제 UOE |
| AC-PT-T1 | TravelTimeEstimatorTest#samePointIsZero(2) | UnsupportedOperationException |
| AC-PT-T2 | TravelTimeEstimatorTest#privateCarUsesBandSpeed(6), #bandConstants | UOE(6) / 상수 테스트는 이미 통과 |
| AC-PT-T3 | TravelTimeEstimatorTest#publicTransportAddsWait(3) | UnsupportedOperationException |
| AC-PT-T4 | TravelTimeEstimatorTest#knownPairWithinRange | UnsupportedOperationException |
| AC-PT-T5 | TravelTimeEstimatorTest#symmetric(2) | UnsupportedOperationException |
| AC-PT-M1 | EstimatedTravelTimeServiceTest#legCountAndAllEstimated(3), #containsEveryLegWithEstimatorValue(2) | UnsupportedOperationException |
| AC-PT-M2 | EstimatedTravelTimeServiceTest#emptyCandidatesGiveEmptyMatrix, #nullOrigin, #nullCandidates, #nullTransport | UOE / NPE 기대, 실제 UOE |
| AC-PT-M3 | EstimatedTravelTimeServiceTest#doesNotMutateInput | UnsupportedOperationException |
| AC-PT-W1 | PlaceTravelRegistrationTest#defaultProfileRegistersRealImplementations, #fakeProfileRegistersFakesOnly | 이미 통과(S2 뼈대의 어노테이션으로 충족) |
| AC-PT-W2 | PlaceTravelRegistrationTest#estimatorIsPureJava, #noEngineImport(3) | 이미 통과(구조 규칙, 회귀 방지용) |
| AC-PT-W3 | 기존 테스트(FakePortRegistrationTest, SearchStructureTest, 엔진·편집) | 아래 "회귀" 참고 |

집계: 새 테스트 42개 중 35개 유효 RED(모두 S2 스텁의 UnsupportedOperationException 이 원인), 7개 이미 통과(W1 2, W2 4, T2 상수 1). 무효 RED 수정: DataSource 상수명 오타(PLAN_A_PARK → PLAN_A_OFFICIAL) 컴파일 오류 1건.

### 회귀 (AC-PT-W3)
- SearchStructureTest: S2 뼈대(DbPlaceResolver 가 place.repository 의존)로 AC-H3 3건이 실패했다. 오케스트레이터 결정(b 변형): DbPlaceResolver 는 search 에 두고 search 자체 읽기 전용 저장소(`CourseCandidateRepository`·`PoiCandidateRepository` 의 `findById`)만 쓴다. 테스트는 AC-H3 파일 목록만 9 → 10(DbPlaceResolver.java)으로 바꿨고 다른 규칙은 그대로다. 재실행 결과 16/16 통과. DbPlaceResolverTest·PlaceTravelRegistrationTest 의 모킹 대상도 두 search 저장소로 바꿨다.
- FakePortRegistrationTest 1건 실패(FakeWeatherClient 프로필이 `fake & !live-weather`) — develop 의 기존 커밋 4fe56f7 에서 온 것이며 이 슬라이스와 무관하다(지시대로 수정하지 않음).

### 메모 · 가정
- `local_poi.lat·lng` 는 스키마상 NOT NULL 이라 좌표 없는 POI 를 DB 에 넣을 수 없다. R4 의 POI 분기는 저장소를 모킹한 `DbPlaceResolverTest` 로 확인한다(point=null, GeoPoint(null,null), GeoPoint(lat,null)). 코스는 V6 에서 nullable 이 되어 통합 테스트로 확인한다. Hibernate 는 임베디드 컬럼이 모두 null 이면 `point` 자체를 null 로 읽으므로 구현은 둘 다 처리해야 한다.
- R5 는 `OVERRIDING SYSTEM VALUE` 로 코스·POI 에 같은 id(900001)를 넣는다.
- T2·T3 경계: 정확한 5km·20km 지점 대신 구간 안쪽(4.9·5.2·19.9·20.5km)으로 잡아 부동소수 경계를 피하고, ceil 결과가 정수 경계에서 떨어지도록 했다. 대중교통 78km 는 234.0분으로 정확히 정수라 30.5km 로 대체했다. 거리 허용 오차 ±5m(지구 반지름 6371.0 / 6371.0088km 차이 흡수).
- T4: 손계산 직선 55,243m → 도로 71,815m → 62분. Handoff 의 "직선 60km → 67분" 예시와 달리 실제 좌표 기준 직선은 하한(55km)에 가깝다.
- M1 은 각 구간 값이 `TravelTimeEstimator.estimate` 와 같은지도 본다(행렬이 공식을 그대로 쓴다는 해석).

## VERIFY (S7) — 2026-11-16, HEAD 2cc7037

- 전체 `./gradlew test`: 5046건, 실패 2, 건너뜀 11(환경 의존 opt-in). 실패 2건은 develop 기준선(④ 몫): EndpointPermissionIntegrationTest AC-MG-W1(장소·날씨 API 행 누락), FakePortRegistrationTest AC-E25(FakeWeatherClient `fake & !live-weather`)
- 이 슬라이스 테스트 전부 통과, 회귀(CandidateSearch 55건·SearchStructureTest 16건) 통과
- JaCoCo 게이트 BUILD SUCCESSFUL(전체 줄 95.6%, 분기 85.7%). DbPlaceResolver·TravelTimeEstimator·EstimatedTravelTimeService 줄·분기 100%
- S6 경계: 변경은 pipeline/search·pipeline/route·테스트·문서뿐(포트·엔진·Fake·핫스팟 변경 없음), 구현 커밋에 테스트 변경 없음. S5 는 S2 에 포함(search 저장소 findById 시그니처 2개)
- **Verdict: PASS**
