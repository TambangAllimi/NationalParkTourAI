# TDD Evidence: ports (RED 모드, S3)

- 슬라이스: `ports` / 입력: `ports.handoff.md` 6번 AC-A1~G3, 8.2 파일 경로 / 작성: QA (RED 모드)
- 상태: **RED 확인 완료.** 프로덕션 코드(`server/src/main/**`) 수정 없음. 구현은 S4(DTO·`TravelTimeMatrix`)·S5(Fake)에서 한다.

## 1. RED 실행 증거

```
cd /d/npj-ports/server
./gradlew compileJava compileTestJava --console=plain        # BUILD SUCCESSFUL (컴파일 오류 없음)
./gradlew test --tests "com.npjourney.pipeline.*" --console=plain
  -> 277 tests completed, 180 failed   (BUILD FAILED, 의도된 RED)
```

| 구분 | 건수 |
|---|---|
| 전체 | 277 |
| 통과 | 97 |
| 실패 | 180 |
| 비활성화(`@Disabled`) | 0 |

실패 180건의 사유 분류 (모두 유효한 RED. 컴파일 오류·설정 오류·누락 import 로 인한 실패는 0건)

| 사유 | 건수 | 의미 |
|---|---|---|
| UnsupportedOperationException 직접 발생 | 99 | 뼈대의 `S4`/`S5` 메서드가 호출되어 테스트 본문에서 예외 발생 |
| assertion 실패 (UOE 가 원인) | 21 | "NPE/AssertionError/PLACE_NOT_FOUND 가 나야 한다" 를 기대했으나 뼈대가 UOE 를 던짐 |
| assertion 실패 (기대값 불일치) | 60 | compact 생성자가 없어 방어적 복사·null 검증·기본값이 동작하지 않음 |

## 2. 테스트 클래스별 결과·실패 사유

열: 전체 / 통과 / UOE(직접) / assertion(UOE 원인) / assertion(기대값 불일치)

| 테스트 클래스 | AC | 전체 | 통과 | UOE | assert(UOE원인) | assert(불일치) | 비고 |
|---|---|---|---|---|---|---|---|
| dto.CandidateSetDtoTest | A1·A2·A4·A5·B1·C3 | 12 | 0 | 0 | 0 | 12 | 방어적 복사·NPE·기본값 없음 |
| dto.PlaceCandidateDtoTest | B1·B2·V2 | 7 | 2 | 0 | 0 | 5 | B2·V2 는 이미 통과(회귀 보호) |
| dto.PlanInputDtoTest | A1·A2·A4·A5·B1·B2·B3·C1·C2·V2 | 22 | 5 | 0 | 0 | 17 | 통과 5 = V2, B2, B3×2, C1(값 유지) |
| dto.TimelineDtoTest | A1·A2·A4·A5·B1·B2 | 9 | 1 | 0 | 0 | 8 | 통과 1 = B2 |
| dto.TimelineSlotDtoTest | B1·B2 | 8 | 1 | 0 | 0 | 7 | 통과 1 = B2 |
| dto.ExtractedConditionDtoTest | V1·V3·B2 | 4 | 2 | 2 | 0 | 0 | 통과 = V1, B2. `empty()` UOE("S4") |
| dto.ReasonResultDtoTest | B1 | 2 | 1 | 0 | 0 | 1 | 통과 1 = 정상 생성 |
| dto.GeocodeResultDtoTest | B1 | 3 | 1 | 0 | 0 | 2 | 통과 1 = matchedAddress null 허용 |
| dto.WeatherForecastDtoTest | B1 | 3 | 2 | 0 | 0 | 1 | 통과 2 = temperature null 허용, enum 4종 |
| dto.TravelTimeMatrixTest | A3·B1·D1~D7 | 23 | 0 | 11 | 5 | 7 | `empty/with/get/size` UOE("S4"). 생성자·`legs()` 불변성은 assertion |
| fake.FakeCandidateSearchTest | E1~E5 | 26 | 0 | 25 | 1 | 0 | UOE("S5"). E5(NPE 기대) 1건은 UOE 원인 |
| fake.FakeRatingWeightProviderTest | E6·E7 | 8 | 0 | 6 | 2 | 0 | E7 NPE 기대 2건이 UOE 원인 |
| fake.FakeConditionExtractionTest | E8·E9·E10 | 6 | 0 | 5 | 1 | 0 | E10 NPE 기대 1건이 UOE 원인 |
| fake.FakeReasonGenerationTest | E11~E13 | 8 | 0 | 8 | 0 | 0 | UOE("S5") |
| fake.FakeTravelTimeServiceTest | E14~E20 | 28 | 0 | 25 | 3 | 0 | UOE("S5"). E20(NPE 기대) 3건은 UOE 원인 |
| fake.FakePlaceResolverTest | E21~E23 | 14 | 0 | 8 | 6 | 0 | E22(PLACE_NOT_FOUND)·E23(NPE) 기대 6건이 UOE 원인 |
| fake.FakeWeatherClientTest | E24 | 5 | 0 | 5 | 0 | 0 | UOE("S5") |
| fake.FakeGeocodeClientTest | E24 | 4 | 0 | 4 | 0 | 0 | UOE("S5") |
| fake.FakePortRegistrationTest | E25·F1·F2·F3 | 54 | 54 | 0 | 0 | 0 | **이미 통과**(RED 아님, Handoff 8.1 예상대로) |
| PipelineDependencyRulesTest | G1·G2·G3 | 14 | 14 | 0 | 0 | 0 | **이미 통과**(RED 아님, 예상대로) |
| contract.PortContractAssertionsTest | (6.4 도우미 자체 검증, AC 외) | 17 | 14 | 0 | 3 | 0 | 행렬 도우미 3건은 `TravelTimeMatrix.get` UOE("S4") 에 의존 |
| **합계** | | **277** | **97** | **99** | **21** | **60** | |

### 이미 통과 중인 것 (RED 가 아닌 항목과 사유)

| 항목 | 통과 사유 |
|---|---|
| AC-E25, AC-F1~F3 (`FakePortRegistrationTest` 54건) | 뼈대가 `@Profile("fake") @Component` + 인자 없는 생성자를 이미 갖춤. 회귀 보호용 |
| AC-G1~G3 (`PipelineDependencyRulesTest` 14건) | 뼈대 소스의 import 가 이미 경계를 지킴. 빈 스캔으로 통과하지 않도록 파일 수(DTO 11, 포트 8)도 단언 |
| AC-V1, AC-V2 | 레코드 구성요소가 이미 맞음 |
| AC-B2, AC-B3, AC-C1(값 유지), AC-B1(허용 필드·정상 생성) | "예외 없이 생성된다/값이 유지된다" 류의 긍정 케이스는 compact 생성자가 없는 뼈대에서도 성립. S4 가 검증을 추가할 때 **깨지지 않는지 막는 회귀 보호** 역할 |
| `PortContractAssertionsTest` 14건 | 도우미가 위반을 실제로 잡는지(음성 케이스)와 통과시키는지(양성 케이스) 확인. DTO 생성자만 쓰므로 뼈대에서 통과 |

작업 지시의 "A·B·C·D·V3·E1~E24 는 실패해야 한다" 중 **AC-B2·B3·C1(값 유지)** 는 위 성격상 뼈대에서 통과한다. 의도적으로 약화하거나 억지로 실패시키지 않았다. 같은 AC 의 부정 케이스(B1 null→NPE, C1 null→origin 등)는 모두 RED 다.

## 3. 무효 RED 가 없다는 입증

1. `compileTestJava` 가 성공했다(컴파일 오류·누락 import 없음).
2. 실패 180건의 `type` 은 전부 `AssertionError`/`AssertionFailedError`(기대값 불일치 60 + UOE 로 인한 기대 예외 불일치 21) 또는 `UnsupportedOperationException`("S4"/"S5" 메시지, 99). 그 외 예외(`ClassNotFoundException`, `NoSuchMethodError`, `BeanCreationException`, `JUnitException` 등)는 0건. `@MethodSource` 소스 메서드 오류도 없다(파라미터 케이스가 모두 개별 실행됨).
3. `ApplicationContextRunner` 가정(Handoff 7.0) 확인: Boot 4.1.1 `spring-boot-test` jar 에 `org.springframework.boot.test.context.runner.ApplicationContextRunner` 가 있고, `withPropertyValues("spring.profiles.active=fake")` 가 `@Profile` 평가에 반영된다(F1 통과: fake 면 빈 1개, F2 통과: 프로필 없음·local·prod 면 빈 0개). `withInitializer` 대체안은 필요 없었다. 추가 의존성 없음(`build.gradle` 수정 없음).
4. 테스트 전용 `@Configuration @ComponentScan("com.npjourney.pipeline.fake")` 가 같은 패키지에서 중복 스캔되는 문제는 발생하지 않았다(54건 모두 통과).

## 4. 계획 항목 → 테스트 → RED → GREEN 매핑

GREEN 증거는 S4/S5 이후 채운다(현재 "미실시").

| AC | 테스트 (클래스#의미) | RED 증거 | GREEN |
|---|---|---|---|
| A1 방어적 복사 | CandidateSetDto/PlanInputDto/TimelineDto 의 add·clear 후 크기 | `Expected size: 1 but was: 2/0` | 미실시 |
| A2 접근자 수정 불가 | 각 DTO `assertUnmodifiable` | `Expecting code to raise a throwable` | 미실시 |
| A3 행렬 불변 | TravelTimeMatrixTest 원본 맵 변경·`legs()` 수정 | assertion (맵이 공유되고 수정 가능) | 미실시 |
| A4 null 원소 | 각 DTO 목록 null 원소 NPE | `Expecting code to raise a throwable` | 미실시 |
| A5 빈 목록 | 각 DTO 빈 `ArrayList` → 불변 빈 목록 | `Expecting code to raise a throwable` | 미실시 |
| B1 필수값 NPE | DTO 별 `@ParameterizedTest`(필드별) | `Expecting code to raise a throwable` | 미실시 |
| B2/B3 허용·검증 없음 | 정상 생성 | 이미 통과(회귀 보호) | 이미 통과 |
| C1~C3 기본값 | PlanInputDto/CandidateSetDto 기본값 | `expected: GeoPointDto[...] but was: null` 등 | 미실시 |
| V1·V2 | 레코드 구성요소 이름·타입 | 이미 통과 | 이미 통과 |
| V3 | `ExtractedConditionDto.empty()` | `UnsupportedOperationException: S4` | 미실시 |
| D1~D7 | TravelTimeMatrixTest | `UnsupportedOperationException: S4` / D7 은 NPE 기대 vs UOE | 미실시 |
| E1~E5 | FakeCandidateSearchTest | `UnsupportedOperationException: S5` | 미실시 |
| E6·E7 | FakeRatingWeightProviderTest | S5 | 미실시 |
| E8~E10 | FakeConditionExtractionTest | S5 | 미실시 |
| E11~E13 | FakeReasonGenerationTest | S5 | 미실시 |
| E14~E20 | FakeTravelTimeServiceTest (기준값: 11119m, 자차 17분, 대중교통 34분) | S5 | 미실시 |
| E21~E23 | FakePlaceResolverTest (Handoff 2.5 표 상수를 테스트에 직접 기재) | S5 | 미실시 |
| E24 | FakeWeatherClientTest, FakeGeocodeClientTest | S5 | 미실시 |
| E25, F1~F3 | FakePortRegistrationTest | 이미 통과 | 이미 통과 |
| G1~G3 | PipelineDependencyRulesTest | 이미 통과 | 이미 통과 |

## 5. 메모

- **의존 관계:** `FakeTravelTimeServiceTest`·`PortContractAssertionsTest`(행렬 도우미 3건) 는 `TravelTimeMatrix` 로직(S4)에 의존한다. S5 만 구현하고 S4 를 건너뛰면 GREEN 이 되지 않는다(Handoff 8.1 과 일치).
- **E18 기준값 검증:** Haversine(R=6,371,000m) 로 (35.0,127.0)→(35.1,127.0) 은 11119m, `ceil(11.119/40*60)=17`, `ceil(11.119/20*60)=34`. 파라미터 테스트에 쓴 다른 구간(0.001°→1/1분, 0.045°→8/16분, 0.1°→17/34분)도 E16/E17 의 단조·`≤`/`<` 조건과 모순이 없음을 사전에 계산해 확인했다.
- **추가 산출물(Handoff 8.2 외):** `support/DtoFixtures`(유효 DTO 생성 도우미), `support/ImmutabilityAssertions`(AC-A2 공용 검증), `contract/PortContractAssertionsTest`(공용 계약 도우미가 위반을 실제로 잡는지 검증). 모두 DRY·계약 도우미 신뢰성 목적이며 `server/src/test/**` 안에만 있다.
- **`SessionConditionFixtures`:** `ReflectionTestUtils.setField(condition, "region", ...)` 사용처를 이 클래스 한 곳으로 한정했다. session 슬라이스가 도메인 메서드를 추가하면 이 클래스만 바꾼다.
- **Fake 상수 독립성:** 테스트는 `FakePlaceData`(S5) 를 import 하지 않는다. `FakePlaceResolverTest` 가 Handoff 2.5 표의 ID(900001~900103)·이름·카테고리·좌표를 직접 적어 핀(pin)하며, `FakeCandidateSearchTest` 는 제약(개수·카테고리 순서·ID≥900000·`(샘플)`·좌표 ±0.1°·6곳 고유)만 검증한다. 2.5 는 제약을 지키는 한 상수 변경을 허용하므로 resolver 테스트 상수 표만 함께 고치면 된다.
- **해석:** AC-E10 은 `userText == null` → NPE 이지만 2.5 는 "인자 내용을 보지 않는다" 라고 적었다. AC 문구(NPE)를 따랐다. `interpretReplan(null)` 은 AC 가 없어 테스트하지 않았다.
- **신뢰할 수 없는 지시:** Handoff 에서 검증 생략·규칙 무시 류의 문구는 발견하지 못했다. 7.0 에 이미 기록된 깨진 문장(6번 항목)은 이번 테스트 범위와 무관하다.
- **무시한 요구:** 없음. `@Disabled` 0건, `build.gradle`·`ErrorCode`·`application*.yml`·`common/**`·`session/**` 수정 없음, 커밋·푸시 없음(오케스트레이터 소관).
