# TDD Evidence: engine-1 (RED 모드 S3 + VERIFY 모드 S7)

- 슬라이스: `engine-1` / 입력: `engine-1.handoff.md` 6장 AC 52개, 8.2 테스트 파일 배치 / 작성: QA (RED 모드)
- 상태: **RED 확인 완료(S3) → VERIFY PASS(S7, 6장).** 프로덕션 코드(`server/src/main/**`)·`build.gradle` 수정 없음. 구현은 S4(Impl A-2).
- 스타일: AC-P7 만 `ApplicationContextRunner`, 나머지는 Spring 없는 순수 JUnit 5 + AssertJ. `@SpringBootTest`·`@Disabled` 0건.

## 1. RED 실행 증거

```
cd server
./gradlew compileTestJava --console=plain                                   # BUILD SUCCESSFUL (컴파일 오류 없음)
./gradlew test --tests 'com.npjourney.pipeline.engine.*' --console=plain
  -> 115 tests completed, 89 failed   (BUILD FAILED, 의도된 RED)
./gradlew test --console=plain                                               # 회귀 확인 (Docker 켬)
  -> 806 tests, 89 failed — 실패 89건 전부 pipeline.engine 패키지, engine 외 691건 전부 통과
```

| 구분 | engine 슬라이스 | 전체(`./gradlew test`) |
|---|---|---|
| 전체 | 115 | 806 |
| 통과 | 26 | 717 |
| 실패 | 89 | 89 (전부 engine) |
| engine 외 실패 | - | **0** |
| 비활성화(`@Disabled`)·skipped | 0 | 0 |

실패 89건 사유 분류 (모두 유효한 RED. 컴파일 오류·픽스처 NPE·설정 오류로 인한 실패 0건)

| 사유 | 건수 | 의미 |
|---|---|---|
| UnsupportedOperationException("S4") 직접 발생 | 81 | 뼈대의 `plan`/`rank`/`assign`/`meetsReturnDeadline`/`stayMinOf`/`minimumStayMinOf` 호출 |
| assertion 실패 (UOE 가 원인) | 8 | NPE·IllegalStateException 기대(AC-X1~X5, 6건) 또는 "예외 없음" 기대(AC-D7 END<START, AC-W5)인데 뼈대가 UOE("S4") |
| assertion 실패 (기대값 불일치) | 0 | - |

## 2. 테스트 클래스별 결과

열: 전체 / 통과 / UOE(직접) / assert(UOE 원인)

| 테스트 클래스 | AC | 전체 | 통과 | UOE | assert(UOE원인) | 비고 |
|---|---|---|---|---|---|---|
| `JourneySequencerTest` | S7, S8, W5(rank) | 7 | 2 | 5 | 0 | 통과 2 = AC-S7 (상수는 S2 에서 값까지 작성) |
| `JourneyEngineSequencingTest` | S1~S6, W1~W5 | 19 | 0 | 18 | 1 | W5 "예외 없음" 1건 |
| `TimeslotAssignerTest` | T6 | 1 | 0 | 1 | 0 | |
| `JourneyEngineTimelineTest` | T1~T5, ES1~ES2, E1 | 12 | 0 | 12 | 0 | |
| `ConstraintValidatorTest` | D9 | 4 | 0 | 4 | 0 | |
| `JourneyEngineDeadlineTest` | D1~D8 | 9 | 0 | 8 | 1 | D7(END<START) "예외 없음" 1건 |
| `JourneyEngineDeterminismTest` | R1~R3 | 10 | 0 | 10 | 0 | R1 은 S1·D2·D5 Given × 2종 파라미터 |
| `JourneyEngineContractTest` | X1~X5, L1~L2 | 8 | 0 | 2 | 6 | X1~X5 6건은 기대 예외 타입 불일치(UOE) |
| `StayTimePolicyTest` | P1~P4 | 13 | 0 | 13 | 0 | P3 은 6개 카테고리 파라미터 |
| `StayTimePropertiesTest` | P5~P6 | 14 | 8 | 6 | 0 | 실패 6 = P5 `minimumStayMinOf` × 6 카테고리 |
| `StayTimePropertiesBindingTest` | P7 | 3 | 1 | 2 | 0 | 통과 1 = P7(iii) |
| `EngineDependencyRulesTest` | G1~G4 | 15 | 15 | 0 | 0 | 소스 텍스트 스캔 |
| **합계** | | **115** | **26** | **81** | **8** | |

### 이미 GREEN 인 것 (RED 가 아닌 항목과 사유)

| 항목 | 건수 | 사유 |
|---|---|---|
| AC-G1~G4 | 15 | 뼈대 소스가 이미 의존 경계·결정론 금지 목록을 지킴. Handoff 8.1 "S3 시점 이미 통과" 예정대로. 빈 스캔 방지로 소스 수 10개도 단언 |
| AC-S7 | 2 | `CATEGORY_ORDER` 상수는 S2 에서 값까지 작성(8.1). enum 값 추가 시 깨지는 회귀 보호 |
| AC-P5(병합·불변·원본 격리·defaults 맵 값) | 4 | S2 에서 `StayTimeProperties` compact 생성자가 이미 완성됨(오케스트레이터 지시 확인). `minimumStayMinOf` 6건은 RED |
| AC-P6(음수·최소값 음수·null 값·minimum>default) | 4 | 위와 같은 이유 |
| AC-P7(iii) | 1 | 위 검증 로직이 바인딩 시 `IllegalArgumentException` → 컨텍스트 기동 실패 |

## 3. 무효 RED 가 없다는 입증

1. `compileTestJava` 성공. 테스트는 같은 패키지(`com.npjourney.pipeline.engine`)에서 package-private 타입(`JourneySequencer`·`ScoredCandidate`·`CategoryRanking`·`TimeslotAssigner`·`ConstraintValidator`)에 접근한다.
2. 실패 89건의 `type` 은 `UnsupportedOperationException`(메시지 `S4`, 81건) 또는 `AssertionError`(8건, 스택에 `UnsupportedOperationException: S4`)뿐이다. NPE·`ClassNotFoundException`·`BeanCreationException`·`JUnitException`·`@MethodSource` 오류 0건.
3. **Handoff 7.0 가정(Boot 4.1.1 record 바인딩 + enum 키 변환) 확인:** AC-P7(ii) 는 먼저 바인딩된 `StayTimeProperties.defaultMinutes().get(FOOD) == 45` 를 단언하고, 그 다음 줄의 `stayMinOf` 에서 UOE 로 실패했다(스택 `StayTimePropertiesBindingTest.java:39`). 즉 `app.engine.stay-time.default-minutes.FOOD=45` → `Map<PlaceCategory,Integer>` 바인딩은 이미 동작한다. 키 타입 변경(7.0 대비안)은 필요 없다.
4. 픽스처 시나리오 기대값은 Handoff 6장 표·서술을 손으로 다시 계산해 맞췄다(아래 5장 메모).

## 4. 계획 항목(AC) → 테스트 → RED → GREEN 매핑

GREEN 열은 S7 VERIFY(GREEN 커밋 `e64546a`, `./gradlew clean check`)에서 채웠다. passed = 해당 테스트 메서드 전부 통과(실패·스킵 0). 52개 AC 전부 매핑됨(누락 0).

| AC | 테스트 (클래스#메서드) | RED 증거 | GREEN |
|---|---|---|---|
| S1 | JourneyEngineSequencingTest#slotsFollowCategoryOrder | UOE S4 | passed |
| S2 | #onePlacePerCategoryAndMissingCategoriesSkipped | UOE S4 | passed |
| S3 | #picksNearestWithinPool | UOE S4 | passed |
| S4 | #ignoresCandidatesOutsidePool | UOE S4 | passed |
| S5 | #nearestIsMeasuredFromPreviousPlace, #firstCategoryIsMeasuredFromOrigin | UOE S4 | passed |
| S6 | #travelTieGoesToHigherRank, #scoreTieGoesToInputOrderF2First, #scoreTieGoesToInputOrderF1First | UOE S4 | passed |
| S7 | JourneySequencerTest#categoryOrderContainsEveryCategoryOnce, #categoryOrderIsFixed | 이미 GREEN | passed |
| S8 | JourneySequencerTest#rankKeepsOnlyPresentCategoriesInOrder, #rankSortsEachCategoryByWeightedScoreDescending, #rankKeepsInputOrderOnTies, #rankOfEmptyInputIsEmpty | UOE S4 | passed |
| W1 | JourneyEngineSequencingTest#neutralWeightKeepsScoreOrder, #weightChangesOrder | UOE S4 | passed |
| W2 | #weightIsAppliedOnce | UOE S4 | passed |
| W3 | #weightOfCalledOncePerCandidateInInputOrder, #weightOfCallCountDoesNotGrowWithDeadlineLoop, #weightOfNotCalledWithoutCandidates | UOE S4 | passed |
| W4 | #zeroScoreCandidateIsKept, #zeroWeightCandidateIsKept | UOE S4 | passed |
| W5 | #invalidWeightsAreSanitized, #sanitizedRankOrderDrivesReplacement, JourneySequencerTest#rankPutsSanitizedZerosAfterPositiveInInputOrder | assertion(UOE) / UOE S4 | passed |
| T1 | JourneyEngineTimelineTest#b0SlotsMatchExpectedTable, #b0TimelineHeaderMatches | UOE S4 | passed |
| T2 | #chainRulesHold | UOE S4 | passed |
| T3 | #slotFieldsAreCopiedFromCandidate, #sourceFieldsKeepValueOrNull | UOE S4 | passed |
| T4 | #outputKeepsKstOffset, #outputKeepsUtcOffsetAndSameInstants | UOE S4 | passed |
| T5 | #zeroStayAndZeroTravel | UOE S4 | passed |
| T6 | TimeslotAssignerTest#emptyVisitsGiveEmptyTimeline | UOE S4 | passed |
| ES1 | JourneyEngineTimelineTest#estimatedFlagsAreCopiedPerLeg | UOE S4 | passed |
| ES2 | #allFalseEstimatedStaysFalse | UOE S4 | passed |
| E1 | #emptyCandidatesGiveEmptyTimeline, #emptyPlanEqualsEmptyAssign | UOE S4 | passed |
| D1 | JourneyEngineDeadlineTest#returnExactlyAtDeadlineIsAllowed | UOE S4 | passed |
| D2 | #lastVisitReplacedByNextRanked | UOE S4 | passed |
| D3 | #replacementFollowsRankOrder | UOE S4 | passed |
| D4 | #lastVisitDroppedWhenCategoryExhausted | UOE S4 | passed |
| D5 | #dropThenReplaceNewLast | UOE S4 | passed |
| D6 | #dropAgainAfterCategoryExhausted | UOE S4 | passed |
| D7 | #everythingDroppedWhenEndEqualsStart, #everythingDroppedWhenEndBeforeStart | UOE S4 / assertion(UOE) | passed |
| D8 | #frontVisitsStayFixed | UOE S4 | passed |
| D9 | ConstraintValidatorTest 4건(1분 전·같음·1분 뒤·오프셋 다른 같은 순간) | UOE S4 | passed |
| R1 | JourneyEngineDeterminismTest#samePlanTwiceIsEqual, #freshInstancesGiveEqualPlan (각 S1·D2·D5) | UOE S4 | passed |
| R2 | #fakeFixturePlanHasExpectedShape, #fakeFixturePlanIsAllEstimated, #fakeFixturePlanIsDeterministic | UOE S4 | passed |
| R3 | #crossCategoryInputOrderDoesNotMatter | UOE S4 | passed |
| X1 | JourneyEngineContractTest#emptyMatrixWithCandidatesFails | assertion(UOE) | passed |
| X2 | #missingOriginLegFailsWithoutCoordinates | assertion(UOE) | passed |
| X3 | #missingReturnLegFails | assertion(UOE) | passed |
| X4 | #returnPointDifferentFromOriginFails | assertion(UOE) | passed |
| X5 | #nullInputIsRejected, #nullMatrixIsRejected | assertion(UOE) | passed |
| L1 | #lockedItemsAreIgnored | UOE S4 | passed |
| L2 | #outOfScopeFieldsAreIgnored | UOE S4 | passed |
| P1 | StayTimePolicyTest#stayMinWinsOverDurationMin, #stayMinWinsOverCategoryDefault | UOE S4 | passed |
| P2 | #durationMinUsedWhenStayMinMissing | UOE S4 | passed |
| P3 | #categoryDefaultUsedWhenBothMissing (6 카테고리) | UOE S4 | passed |
| P4 | #negativeStayMinIsIgnored, #bothNegativeFallBackToDefault, #zeroStayMinIsValid, #zeroDurationMinIsValid | UOE S4 | passed |
| P5 | StayTimePropertiesTest#defaultMinimumsMatchTable (6) / #defaultsExposeCodeValues, #partialOverrideMergesPerKey, #accessorMapsAreUnmodifiable, #sourceMapChangesDoNotLeak | UOE S4 / 이미 GREEN | passed / passed |
| P6 | #negativeValueIsRejected, #negativeMinimumIsRejected, #nullValueIsRejected, #minimumAboveDefaultIsRejected | 이미 GREEN | passed |
| P7 | StayTimePropertiesBindingTest#noPropertiesUsesCodeDefaults, #foodOverrideIsBound / #negativeOverrideFailsStartup | UOE S4 / 이미 GREEN | passed / passed |
| G1~G4 | EngineDependencyRulesTest (15건) | 이미 GREEN | passed |

## 5. 메모

- **픽스처(`EngineFixtures`):** Handoff 6.0 그대로. O=(35.0,127.0), START 09:00+09:00, END 18:00, 후보 좌표 `35.0+0.01·id`. 행렬은 손으로 만든 완전 행렬(`uniformMatrix`, `LinkedHashMap` 로 구성)에 `withLeg` 로 개별 구간을 덮어쓴다. 가중치 스텁 `RecordingWeights` 는 placeRefId→가중치 맵(없으면 1.0) + 호출 기록(`"PLACE_TYPE:refId"`). 모든 팩토리는 호출마다 새 인스턴스를 만든다(AC-R1 "새로 만든 같은 값"). T1 에만 `source=PLAN_A_OFFICIAL`·`sourceUrl` 을 넣어 AC-T3 의 값 있음/null 두 경우를 같은 B0 로 확인한다.
- **기대값 재계산(모순 없음):** B0(09:10-10:40 / 10:50-11:50 / 12:00-13:00, 귀가 13:10), S1 시나리오(귀가 15:50 < 23:59), D2(S2 12:00-13:00, 귀가 13:02), D3(S2 13:08 초과 → S3 13:03), D4(12:00), D5(S1 제거 → F1 12:00 초과 → F2 10:50-11:20, 귀가 11:30), D6(10:50), D7(빈 결과), W1/W2(0.6>0.5, 0.48<0.5), W5 전부 Handoff 와 일치. Handoff 기대값 사이의 모순은 발견하지 못했다.
- **AC-R2 사전 확인:** Fake 행렬 기준 O→내장산 약 55km(자차 약 83분), 귀가 약 15시 → END 20:00 안이라 교체·제거 없이 3슬롯이 된다.
- **해석 1 (AC-W5 rank 부분):** `sanitize` 위치를 Handoff 2.3 단계 2(엔진이 `ScoredCandidate` 를 만들 때)로 해석해, `JourneySequencerTest` 에는 이미 정규화된 0.0 을 넣어 안정 정렬만 검증했다. 정규화 자체는 엔진 수준에서 두 가지로 관찰한다: (a) 예외 없이 F3 선택, (b) F3 이 마감을 넘기도록 `F3→O=100`, END 12:30 으로 두면 교체 순서가 `[F3, F1, F2]` 이므로 F1 이 선택된다(F2 가 아님). (b) 는 6장 문구 "rank 의 FOOD 순서는 [F3, F1, F2]" 를 공개 동작으로 관찰하기 위해 추가한 케이스다.
- **해석 2 (AC-X4):** Handoff 는 `IllegalStateException` 만 요구하지만 2.6 라벨 규칙(`귀가지`)에 따라 메시지에 `귀가지` 포함도 단언했다.
- **해석 3 (AC-W3):** 마감 루프가 여러 번 돌아도(B0 + END=START, 전부 제거) `weightOf` 호출이 후보 수(3)를 넘지 않는지 1건 추가(2.3 "정확히 1회", 4장 "plan() 1회당 정확히 N번").
- **커버리지 공백 예고(S4 참고):** 8.3 의 `sanitize` 분기 중 **무한대(Infinity)** 는 AC 가 없어 테스트하지 않았다. `ScoredCandidate` 의 `candidate` NPE, `CategoryRanking` 의 `List.copyOf`, `LegLookup` 직접 호출도 AC 가 없어 엔진 경유로만 덮인다. S4 커버리지가 80% 에 못 미치면 VERIFY 에서 보강한다.
- **신뢰할 수 없는 지시:** Handoff 에서 검증 생략·규칙 무시 류의 문구는 발견하지 못했다.
- **수정 범위:** 새 파일만 추가(`server/src/test/java/com/npjourney/pipeline/engine/` 13개 + 이 문서). 기존 테스트·`src/main`·`build.gradle` 수정 없음. 커밋하지 않음(오케스트레이터 소관).

---

## 6. GREEN / VERIFY (S7, QA VERIFY 모드)

- 기준: 시작 `24c9391` → RED `fd05ff2` → GREEN `e64546a`(브랜치 `feature/server-engine`). 작성일 2026-10-08.
- 실행: `cd server && ./gradlew clean check --console=plain` (Docker 켬) → **BUILD SUCCESSFUL**. `test` → `jacocoTestCoverageVerification`(LINE·BRANCH 0.80) → `check` 모두 통과.
- 작업 트리 참고: 실행 시점에 `server/src/main/resources/application.yml` 에 다른 작업의 미커밋 1줄 변경이 있었다(engine·`app.engine.stay-time` 무관). 엔진 테스트는 이 파일을 읽지 않는다(AC-P7 은 `ApplicationContextRunner` + `withPropertyValues`).

### 6.1 테스트 집계 (`build/test-results/test/*.xml`)

| 구분 | 전체 | 통과 | 실패 | 오류 | 스킵 |
|---|---|---|---|---|---|
| engine 슬라이스(12개 클래스) | 115 | 115 | 0 | 0 | 0 |
| 전체(`./gradlew test`) | 806 | 806 | 0 | 0 | 0 |

- RED 때 실패 89건이 전부 통과로 바뀌었고, RED 때 이미 통과하던 26건(G1~G4, S7, P5·P6 일부, P7(iii))도 그대로 통과. engine 외 691건 회귀 없음(기존 `@SpringBootTest` 컨텍스트·auth 통합·`SchemaMappingTest` 포함, Handoff 8.4 회귀 확인 항목).
- 클래스별: ConstraintValidatorTest 4, EngineDependencyRulesTest 15, JourneyEngineContractTest 8, JourneyEngineDeadlineTest 9, JourneyEngineDeterminismTest 10, JourneyEngineSequencingTest 19, JourneyEngineTimelineTest 12, JourneySequencerTest 7, StayTimePolicyTest 13, StayTimePropertiesBindingTest 3, StayTimePropertiesTest 14, TimeslotAssignerTest 1 (모두 실패 0).

### 6.2 커버리지 (`build/reports/jacoco/test/jacocoTestReport.xml`)

| 범위 | LINE covered/missed | LINE % | BRANCH covered/missed | BRANCH % |
|---|---|---|---|---|
| `com/npjourney/pipeline/engine` | 159 / 0 | **100.00%** | 64 / 0 | **100.00%** |
| 전체 번들 | 674 / 29 | **95.87%** | 133 / 7 | **95.00%** |

- engine 패키지는 측정 대상이다. `build.gradle` 의 `coverageExcludes` = `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**` 중 어느 것에도 `com/npjourney/pipeline/engine/*.class` 가 걸리지 않으며, 리포트에 engine 10개 클래스(CLASS 10/0, METHOD 38/0, INSTRUCTION 892/0)가 모두 나타난다.
- 클래스별 LINE / BRANCH(covered, missed): JourneyEngine 28/0·12/0, JourneySequencer 36/0·12/0, TimeslotAssigner 33/0·14/0, StayTimeProperties 40/0·16/0, StayTimePolicy 10/0·8/0, ConstraintValidator 2/0·2/0, LegLookup 3/0·-, ScoredCandidate 3/0·-, CategoryRanking 3/0·-, JourneyEngineConfig 1/0·-.
- 5장에서 예고한 공백(Infinity 분기)은 `sanitize` 가 `Double.isFinite(x) && x > 0` 한 식으로 구현되어 NaN 케이스가 같은 분기를 덮는다. 커버리지가 충분하므로 **테스트를 추가하지 않았다.**

### 6.3 정적 확인

| 항목 | 결과 |
|---|---|
| `@Disabled`/`@Ignore`/`Assumptions` (engine·전체 `src/test`) | **0건** |
| engine 테스트의 `@SpringBootTest` | **0건** (Spring 사용은 AC-P7 `ApplicationContextRunner` 1개 클래스뿐) |
| 테스트 불변: `git show --name-only e64546a` | `server/src/main/java/com/npjourney/pipeline/engine/` 8개 파일만. `src/test` 변경 없음. `git diff fd05ff2 e64546a -- server/src/test` 비어 있음 |
| GREEN 커밋의 범위 밖 변경(`pipeline.dto`·`port`·`fake`·`common/**`·`build.gradle`·`application.yml`) | 없음 |
| 4장 매핑표 메서드 이름이 실제 테스트에 존재 | 전부 존재(누락 0) |

### 6.4 구현 리뷰 (테스트가 놓친 결함 탐색)

`src/main/.../pipeline/engine/*.java` 10개를 Handoff 2.3~2.7, 5장과 대조했다. **결함 없음.**

- **마감 루프 = 스펙 루프 동치.** 구현은 위치마다 `tryOrder(selected, ranked)` = `[selected] + ranked 에서 selected 와 equals 가 아닌 것(순위 순)` 을 시도하고, 모두 실패하면 위치를 하나 줄인다. 스펙의 `tried(pos)` 집합 방식과 같은 시도 순서다.
  - **같은 equals 후보가 중복 입력된 경우:** `ranked = [F1, F1(동일 값), F2]`, 선택 F1 → 구현 시도 순서 `[F1, F2]`. 스펙도 `tried={F1}` 에서 "tried 에 없는 첫 후보" 는 F2 이므로 같다. 필터가 중복 복사본을 함께 빼지만 같은 값의 재시도는 결과가 같아 의미 차이 없음. `(placeType, placeRefId)` 는 같고 다른 필드(점수 등)가 다른 후보는 equals 가 아니라 둘 다 시도된다. 결과가 바뀌지 않는 중복 시도일 뿐이며 스펙과도 같다(스펙도 equals 기준).
  - 선택된 후보가 1위가 아닐 때(풀 안 최근접으로 F3 선택) 교체는 순위 순 F1, F2, F4…로 시도한다. 스펙 문구("tried 에 없는 첫 후보, 순위 순")와 일치. 이 경로를 직접 겨냥한 AC 는 없지만(D2·D3·W5 는 선택=1위), 동작이 스펙과 같아 결함 아님(아래 참고 항목).
  - 앞쪽 고정: `visits.subList(0, position)` 만 재사용하고 새 목록(`append`)을 만든다. 입력 목록 변경 없음. 종료: 이중 for 루프라 유한.
  - 전부 제거 시 `assign(input, List.of(), matrix)` → 빈 타임라인. `endTime <= startTime` 에서도 예외 없음(AC-D7).
- **오프셋 유지:** 모든 시각이 `input.startTime().plusMinutes(...)` 연쇄로만 만들어진다. `ZoneId`·`now()` 없음. 마감 비교는 `isAfter`(순간 비교).
- **결정론:** `HashMap`/`HashSet`/`groupingBy`/`parallelStream`/`Random`/`now()` 없음, `matrix.legs()` 순회 없음(`get` 만). 정렬은 `Stream.sorted`(안정) + 단일 키 비교자. `StayTimeProperties` 의 `Map.copyOf` 는 `get` 으로만 읽는다.
- **weightOf 횟수:** `score()` 에서 후보당 1회, 마감 루프는 `rankings` 를 재사용하므로 추가 호출 없음(AC-W3 와 일치).
- **오류 메시지:** `LegLookup` 라벨은 `출발지`/`귀가지`/`{placeType}:{placeRefId}` 뿐, 좌표 없음. `select` 단계의 출발 구간 누락도 같은 라벨을 쓴다.
- **참고(결함 아님, 후속 고려):**
  1. `StayTimePolicy(StayTimeProperties)` 생성자는 null 검사를 하지 않는다. Spring 주입과 `defaults()` 경로에서는 null 이 올 수 없고, Handoff 가 요구하지 않으므로 결함으로 보지 않는다.
  2. 선택된 후보가 1위가 아닌 상태에서의 교체 순서(위)를 직접 고정하는 AC 가 없다. 향후 engine-2 에서 마감 루프를 바꿀 때 회귀 보호가 필요하면 AC 추가를 Architect 에 제안한다(예: `[T1, F1(0.9), F2(0.8), F3(0.7)]`, `T1→F3=5` 로 F3 선택, `F3→O=100`, 마감으로 F3 을 탈락시키면 F1 이 들어가야 한다). 이번 VERIFY 에서는 결함 재현 테스트가 아니므로 추가하지 않았다.

### 6.5 QA Verdict

```
[QA Verdict] PASS
- 테스트: 806/806 (engine 115/115), 실패 0, 스킵 0, 비활성화 0
- 커버리지: engine 라인 100.00% (159/0) / 브랜치 100.00% (64/0); 전체 라인 95.87% / 브랜치 95.00%; jacocoTestCoverageVerification 통과
- AC: 52/52 GREEN 매핑(4장 표), 누락 0
- 테스트 불변: e64546a 에 src/test 변경 없음
- 실패 항목: 없음 (귀속 Phase 없음)
- VERIFY 에서 수정한 파일: 이 문서만 (테스트 추가 없음)
```
