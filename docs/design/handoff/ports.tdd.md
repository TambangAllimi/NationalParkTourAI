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

---

# S7 VERIFY (QA, 2026-10-06)

- 대상: HEAD `5f9a8de` (브랜치 `feature/server-ports`), RED 커밋 `e022814` / GREEN 커밋 `5f9a8de`
- 위 1~5절은 S3(RED) 시점의 기록이다. 4절 표의 GREEN 열 "미실시" 는 이 절의 6번 표로 대체된다.
- 프로덕션 코드(`server/src/main/**`) 영구 수정 없음. `build.gradle`·`ErrorCode`·`application*.yml` 수정 없음. 커밋·푸시 없음.

## 1. 실행 명령과 결과

```
cd /d/npj-ports/server
./gradlew clean check --console=plain
```

| 실행 | 결과 | 원인 분류 |
|---|---|---|
| 1차 | BUILD FAILED (339건 중 19건 실패) | **환경성.** Docker 데몬 미가동(`Could not find a valid Docker environment`, `npipe:////./pipe/dockerDesktopLinuxEngine` 없음). 실패는 `SchemaMappingTest` 18건 + `NationalParkTourAiApplicationTests` 1건뿐이며 Testcontainers 기동에서 막힘. 슬라이스 277건은 전부 통과 |
| 2차(재실행 1회) | 동일 실패 | 같은 원인. Docker Desktop 프로세스 자체가 없었다(`tasklist` 확인) |
| 조치 | Docker Desktop 을 기동(약 10초 후 `docker ps` 응답) | 코드·테스트·설정 변경 없음 |
| 3차 | **BUILD SUCCESSFUL** (47s) | `test` + `jacocoTestReport` + `jacocoTestCoverageVerification` + `check` 모두 통과 |

참고: 1·2차 실패 상태에서 `jacocoTestCoverageVerification -x test` 로 측정하면 LINE 61% / BRANCH 73% 로 게이트 위반이었다. 엔티티·컨텍스트를 검증하는 Docker 의존 테스트 19건이 실행되지 않은 탓이며 슬라이스와 무관하다(3차에서 해소).

## 2. 테스트 건수 (3차, `build/test-results/test/*.xml` 합계)

| 구분 | 전체 | 통과 | 실패 | 오류 | 스킵 |
|---|---|---|---|---|---|
| 슬라이스 `com.npjourney.pipeline.*` | 277 | 277 | 0 | 0 | 0 |
| 기존 테스트 | 62 | 62 | 0 | 0 | 0 |
| **합계** | **339** | **339** | **0** | **0** | **0** |

기존 테스트 내역: `NationalParkTourAiApplicationTests` 1, `SchemaMappingTest` 18(Testcontainers), `DbValueEnumConverterTest` 27, `GlobalExceptionHandlerTest` 10, `StubCurrentUserProviderTest` 6.
슬라이스 277건 = 테스트 클래스 21개, 테스트 메서드 156개(`@ParameterizedTest` 가 개별 케이스로 펼쳐짐). RED 시점과 같은 277건이며 RED 커밋 이후 `server/src/test/**` 변경은 없다(`git log e022814..HEAD -- server/src/test` 결과 없음).

## 3. 커버리지 (`build/reports/jacoco/test/jacocoTestReport.xml`)

| 지표 | 미커버 | 커버 | 비율 | 게이트(80%) |
|---|---|---|---|---|
| LINE | 30 | 404 | **93.09%** | 통과 |
| BRANCH | 7 | 31 | **81.58%** | 통과 |
| INSTRUCTION | 122 | 1590 | 92.87% | - |
| METHOD | 11 | 130 | 92.20% | - |

**이 80% 게이트는 이 슬라이스를 측정하지 않는다(Handoff 8.3).**
- `build.gradle` 의 `coverageExcludes` 가 `**/dto/**`(DTO 11개와 `TravelTimeMatrix` 로직 포함)와 `**/pipeline/fake/**`(Fake 8개)를 제외한다.
- 포트 8개는 인터페이스라 실행 코드가 없다. 리포트에 `com/npjourney/pipeline/port` 패키지가 나타나지만 클래스 8개 모두 counter 가 0개다.
- 위 93.09% / 81.58% 는 전부 기존 코드(`common/**`, 엔티티, 리포지토리, 보안 스텁)의 수치다. 이 슬라이스 코드는 점수에 기여하지 않으므로 "슬라이스 커버리지 달성" 근거로 쓰지 않는다.
- 대신 품질 근거는 아래 6번의 AC 매핑표(AC 전부에 대응 테스트가 있고 전부 통과)다. jacoco 제외 설정 자체는 바꾸지 않았다.

## 4. 금지 항목 점검

| 점검 | 방법 | 결과 |
|---|---|---|
| `@Disabled`·`@Ignore`·`@EnabledIf`·`@DisabledIf`·`assumeTrue/False` | `Grep`(`server/src/test` 전체) | 0건 |
| 스킵된 테스트 | XML `skipped` 합계 | 0 |
| 빈 테스트·assertion 없는 테스트(슬라이스) | 테스트 메서드 156개 본문에서 `assert`/`verify`/`isThrownBy`/`Assertions` 등 검색 | 0건 |
| assertion 키워드가 없는 파일 | 슬라이스는 `support/DtoFixtures`, `support/SessionConditionFixtures`(도우미)뿐. 기존 `GlobalExceptionHandlerTest`·`NationalParkTourAiApplicationTests`·`Testcontainers*` 는 MockMvc matcher / `contextLoads` 방식(이 슬라이스 범위 밖) | 문제 없음 |

## 5. 변이 점검 (1건)

- 대상: `server/src/main/java/com/npjourney/pipeline/dto/PlanInputDto.java` 33행 `returnPoint = returnPoint == null ? origin : returnPoint;` 를 임시로 주석 처리.
- 실행: `./gradlew test --tests "com.npjourney.pipeline.dto.PlanInputDtoTest"`
- 결과: **22건 중 1건 실패.** 실패한 것은 `AC-C1: returnPoint 가 null 이면 origin 과 같다` 뿐이다(같은 AC 의 "값을 주면 유지" 테스트는 의도대로 통과). 변이가 AC-C1 테스트에 의해 검출(kill)되었다.
- **원복 확인(허용 영역 밖 임시 수정이므로 기록):** 백업 파일로 바이트 단위 복원 후 `git diff --quiet -- server/src/main` 이 성공했고(main 변경 없음), `git status --short` 에 `server/` 항목이 없다. 복원 후 `./gradlew test --tests "com.npjourney.pipeline.*"` 가 BUILD SUCCESSFUL.

## 6. AC → 테스트 매핑 (3차 실행의 실제 통과 건수: 통과/전체)

테스트 위치는 `server/src/test/java/com/npjourney/pipeline/` 기준. 모든 AC 에 대응 테스트가 있고 전부 통과한다(AC 미매핑 0).

| AC | 검증 내용 | 테스트 클래스 | 통과/전체 |
|---|---|---|---|
| A1 | 원본 컬렉션 변경에 DTO 불변 | `dto.CandidateSetDtoTest`, `dto.PlanInputDtoTest`, `dto.TimelineDtoTest` | 3/3, 3/3, 2/2 |
| A2 | 접근자 목록 수정 시 UOE | 위 3개 | 2/2, 2/2, 1/1 |
| A3 | `TravelTimeMatrix` 원본 맵·`legs()` 불변 | `dto.TravelTimeMatrixTest` | 2/2 |
| A4 | null 원소 NPE | CandidateSet/PlanInput/Timeline | 2/2, 2/2, 1/1 |
| A5 | 빈 목록 허용·불변 | CandidateSet/PlanInput/Timeline | 1/1, 1/1, 1/1 |
| B1 | 필수 필드 null NPE(필드별) | PlaceCandidate 5, CandidateSet 2, PlanInput 6, Timeline 3, TimelineSlot 7, ReasonResult 2, GeocodeResult 3, WeatherForecast 2, TravelTimeMatrix(Leg) 5 | 35/35 |
| B2 | 허용 필드 null 생성 | PlaceCandidate/PlanInput/Timeline/TimelineSlot/ExtractedCondition | 5/5 |
| B3 | `endTime <= startTime` 예외 없음 | `dto.PlanInputDtoTest` | 2/2 |
| C1 | `returnPoint` null → origin, 값 유지 | `dto.PlanInputDtoTest` | 2/2 (변이 점검으로 검출력 확인) |
| C2 | `lockedItems` null → 빈 목록 | `dto.PlanInputDtoTest` | 2/2 |
| C3 | `fallbackThemeIds` null → 빈 목록 | `dto.CandidateSetDtoTest` | 2/2 |
| V1 | `ExtractedConditionDto` 8구성요소, `budget` 없음 | `dto.ExtractedConditionDtoTest` | 1/1 |
| V2 | `PlanInputDto` 11구성요소·`groupMeta` 없음, `score(double)` | `dto.PlanInputDtoTest`, `dto.PlaceCandidateDtoTest` | 1/1, 1/1 |
| V3 | `ExtractedConditionDto.empty()` 8필드 null | `dto.ExtractedConditionDtoTest` | 2/2 |
| D1 | `empty().size()==0` | `dto.TravelTimeMatrixTest` | 1/1 |
| D2 | `with` 후 `get`, `size()==1` | 〃 | 2/2 |
| D3 | `with` 새 인스턴스, 원본 불변 | 〃 | 3/3 |
| D4 | 없는 구간·역방향 empty | 〃 | 2/2 |
| D5 | 같은 구간 덮어쓰기, `size` 불변 | 〃 | 2/2 |
| D6 | 같은 좌표 값은 같은 노드 | 〃 | 1/1 |
| D7 | `with`/`get`/`Leg` null NPE | 〃 | 5/5 |
| E1 | 권역별 샘플 3곳·제약 | `fake.FakeCandidateSearchTest` | 14/14 |
| E2 | 카테고리 내 score 내림차순 | 〃 | 4/4 |
| E3 | 결정론(equals) | 〃 | 4/4 |
| E4 | `region==null` → 빈 후보·`THEME_FALLBACK` | 〃 | 3/3 |
| E5 | `condition==null` NPE | 〃 | 1/1 |
| E6 | 가중치 항상 1.0 | `fake.FakeRatingWeightProviderTest` | 6/6 |
| E7 | 인자 null NPE | 〃 | 2/2 |
| E8 | `extract` → 8필드 null | `fake.FakeConditionExtractionTest` | 3/3 |
| E9 | `interpretReplan` → 빈 불변 목록 | 〃 | 2/2 |
| E10 | `userText==null` NPE | 〃 | 1/1 |
| E11 | 슬롯 N → 결과 N, seqNo 순서, reason 에 placeName | `fake.FakeReasonGenerationTest` | 5/5 |
| E12 | 슬롯 0개·candidates 빈 목록 | 〃 | 2/2 |
| E13 | 결정론 | 〃 | 1/1 |
| E14 | 구간 수 n(n-1)+2n·`estimated=true`·완전성 | `fake.FakeTravelTimeServiceTest` | 9/9 |
| E15 | 빈 후보 `size 0`, 동일 좌표 거리 0 | 〃 | 2/2 |
| E16 | 거리·시간 단조 | 〃 | 2/2 |
| E17 | 자차 ≤ 대중교통, ≥5km 에서 `<` | 〃 | 8/8 |
| E18 | 기준값 11119m·17분·34분 | 〃 | 3/3 |
| E19 | 결정론 | 〃 | 1/1 |
| E20 | 인자 null NPE | 〃 | 3/3 |
| E21 | 6곳 resolve 일치 + 검색 결과와 5필드 일치 | `fake.FakePlaceResolverTest` | 8/8 |
| E22 | 알 수 없는 ID·다른 타입 → `PLACE_NOT_FOUND` | 〃 | 4/4 |
| E23 | 인자 null NPE | 〃 | 2/2 |
| E24 | Weather/Geocode 항상 empty | `fake.FakeWeatherClientTest`, `fake.FakeGeocodeClientTest` | 5/5, 4/4 |
| E25 | 8 Fake `@Profile("fake")`·`@Component`·인자 없는 생성자 | `fake.FakePortRegistrationTest` | 32/32 |
| F1 | `fake` 프로필에서 8포트 빈 1개 | 〃 | 8/8 |
| F2 | `fake` 아니면 빈 0개(없음·local·prod) | 〃 | 6/6 |
| F3 | `fake`+`local` 에서 빈 1개 | 〃 | 8/8 |
| G1 | `pipeline/dto` 금지 import 없음 | `PipelineDependencyRulesTest` | 5/5 |
| G2 | `pipeline/port` 금지 import 없음, `CandidateSearch` 만 예외 | 〃 | 7/7 |
| G3 | 포트 시그니처에 `PlaceRef` 없음 | 〃 | 2/2 |
| (AC 외) | `PortContractAssertions` 도우미 자체 검증 | `contract.PortContractAssertionsTest` | 17/17 |
| (AC 외) | `WeatherCondition` 4종(Handoff 2.3 잠정 정의) | `dto.WeatherForecastDtoTest` | 1/1 |

`@DisplayName` 에 AC 번호가 붙은 테스트는 259건, 번호가 없는 AC 외 테스트는 18건(17+1)이며 합계가 277건과 일치한다.

## 7. 알려진 한계

1. **슬라이스는 jacoco 로 측정되지 않는다(3절).** 품질 근거는 AC 매핑표와 변이 점검 1건이다. 변이 점검은 AC-C1 한 곳만 수행했다(범위 제한). 나머지 DTO 불변식·Fake 동작의 검출력은 RED 증거(S3 시점 실패 180건이 구현 후 모두 GREEN)로 간접 입증한다.
2. **전체 `check` 는 Docker 에 의존한다.** `SchemaMappingTest`·`NationalParkTourAiApplicationTests` 는 Testcontainers PostgreSQL 이 필요하다. Docker 가 내려가 있으면 `check` 가 실패하고 jacoco 게이트도 61%/73% 로 떨어진다(슬라이스 결함 아님). 슬라이스만 검증할 때는 `--tests "com.npjourney.pipeline.*"` 를 쓴다(Docker 불필요). 다른 워크트리 세션과 Docker 를 공유하므로 동시 실행 시 느려지거나 일시 실패할 수 있다.
3. **Boot 4.1.1 `ApplicationContextRunner` 정상 동작을 확인했다.** `org.springframework.boot.test.context.runner.ApplicationContextRunner` 가 존재하고 `withPropertyValues("spring.profiles.active=fake")` 가 `@Profile` 에 반영된다(F1·F2·F3 22건 통과). Handoff 7.0 의 가정이 확인되었고 `withInitializer` 대체안은 필요 없었다.
4. **Fake 상수는 테스트에 직접 핀되어 있다.** `FakePlaceResolverTest` 가 Handoff 2.5 표의 ID·이름·좌표를 직접 적어 두므로, Fake 상수를 바꾸면 이 테스트의 상수 표만 함께 바꾸면 된다.
5. **`SessionConditionFixtures` 는 `ReflectionTestUtils.setField` 를 한 곳에서만 쓴다.** `SessionCondition` 에 값을 채우는 도메인 메서드가 생기면(session 슬라이스) 이 클래스만 교체한다.
6. 이 슬라이스에는 HTTP 엔드포인트가 없어 `ApiResultDto`·401·403 케이스는 해당 없음.

## 8. QA Verdict

```
[QA Verdict] PASS
- 테스트: 339/339 통과 (슬라이스 277/277, 기존 62/62), 비활성화·스킵 0
- 커버리지: 라인 93.09% / 브랜치 81.58%, jacocoTestCoverageVerification 통과
  (단, 이 슬라이스의 dto·fake·port 는 jacoco 제외/실행코드 없음이라 측정되지 않음 -> AC 매핑표로 대체)
- AC 매핑: A1~G3 전부 대응 테스트 있음, 전부 통과 (미매핑 0)
- 변이 점검: PlanInputDto.returnPoint 기본값 줄 주석 처리 -> AC-C1 1건 실패(검출), 원복 확인(server/src/main 변경 없음)
- 실패 항목: 없음 (1·2차 실행 실패는 Docker 미가동 환경성 문제, 3차에서 해소)
- 증거 보고서: docs/design/handoff/ports.tdd.md
```
