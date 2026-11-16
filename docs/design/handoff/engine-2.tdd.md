# TDD Evidence: engine-2 (RED 모드 S3)

- 슬라이스: `engine-2` / 입력: `engine-2.handoff.md` 6장 AC 72개, 8.1 S3 행, 8.2 파일 배치, 8.3 #7 / 작성: QA (RED 모드)
- 상태: **RED 확인 완료(S3).** 프로덕션 코드(`server/src/main/**`)·`build.gradle`·Handoff·다른 문서 수정 없음. 구현은 S4(Impl A-2).
- 스타일: 전부 Spring 없는 순수 JUnit 5 + AssertJ(`@SpringBootTest`·Testcontainers·Docker·`@Disabled`·`assumeTrue` 0건). 같은 패키지(`com.npjourney.pipeline.engine`)에서 package-private 클래스에 접근.
- 작업 트리: 시작 시점의 `src/main` 미커밋 변경(S2 뼈대)은 그대로 두었다. 커밋하지 않음(오케스트레이터 소관).

## 1. RED 실행 증거

```
cd server
./gradlew compileJava compileTestJava --console=plain                        # BUILD SUCCESSFUL (컴파일 오류 없음)
./gradlew test --tests 'com.npjourney.pipeline.engine.*' --console=plain
  -> 288 tests completed, 98 failed   (BUILD FAILED, 의도된 RED)
./gradlew test --tests 'com.npjourney.pipeline.orchestration.*' --tests 'com.npjourney.pipeline.PipelineDependencyRulesTest' \
              --tests 'com.npjourney.pipeline.dto.*' --tests 'com.npjourney.pipeline.fake.*'
  -> 384 tests, 0 failed  (AC-CP3 의 OrchestrationConfigTest·OrchestrationContractTest·PlanInputAssemblerTest 포함, 수정 없이 통과)
```

| 구분 | engine 슬라이스 |
|---|---|
| 전체 | 288 (engine-1 기존 115 + 신규 173) |
| 통과 | 190 (기존 115 전부 + 신규 75) |
| 실패 | 98 (전부 신규) |
| 비활성화·skipped | 0 |

실패 98건 원인 분류 (모두 유효한 RED. 컴파일 오류·import 오류·픽스처 NPE·설정 오류로 인한 실패 0건. `other`(NPE·ISE·IAE 등 예기치 않은 예외) 0건)

| 원인 | 건수 | 의미 |
|---|---|---|
| `UnsupportedOperationException("S4")` 직접 발생 | 26 | `StaminaPolicy`(6), `MealPlanner.isApplicable`(7), `ConstraintValidator` 신규 메서드(11), `TimeslotAssigner` 4인자 assign(2) |
| assertion — 기대값 불일치 | 57 | `plan`·`assign` 이 아직 engine-1 동작이라 체력 축소·교체·식사 삽입·휴식 간격이 없음(55) + `EngineRuleProperties` 키 병합·불변 복사 없음(2) |
| assertion — 기대한 예외가 안 남 | 15 | 설정 검증 없음(CF3 6, CF4 7, CF2 접근자 불변 1) + 삽입 단계 구간 누락 예외 없음(X1 1) |

### 1.1 테스트 클래스별 결과

신규 열은 이 슬라이스에서 추가한 테스트(파라미터 확장 포함) 수.

| 테스트 클래스 | AC | 전체 | 통과 | 실패 | UOE | assert(값) | assert(예외 없음) | 신규 |
|---|---|---|---|---|---|---|---|---|
| `StaminaPolicyTest` | AT1, AT2 | 6 | 0 | 6 | 6 | 0 | 0 | 6 |
| `EngineRulePropertiesTest` | CF1~CF5 | 24 | 8 | 16 | 0 | 2 | 14 | 24 |
| `JourneyEngineStaminaTest` | ST1~ST8, AT3, AT4 | 18 | 11 | 7 | 0 | 7 | 0 | 18 |
| `ConstraintValidatorTest` (확장) | ST9, ME10 | 15 | 4 | 11 | 11 | 0 | 0 | 11 (기존 AC-D9 4건 통과) |
| `JourneyEngineMealTest` | ME1~ME9, ME12~ME14, CF5(동작) | 22 | 11 | 11 | 0 | 11 | 0 | 22 |
| `MealPlannerTest` | ME11 | 7 | 0 | 7 | 7 | 0 | 0 | 7 |
| `JourneyEngineRestTest` | RE1~RE8 | 14 | 6 | 8 | 0 | 8 | 0 | 14 |
| `TimeslotAssignerTest` (확장) | RE9 | 5 | 2 | 3 | 2 | 1 | 0 | 4 (기존 AC-T6 1건 통과) |
| `JourneyEngineInteractionTest` | PR1~PR8 | 10 | 3 | 7 | 0 | 7 | 0 | 10 |
| `JourneyEngineRegressionTest` | RG2, RG3 | 13 | 13 | 0 | 0 | 0 | 0 | 13 |
| `JourneyEngineWeightCallTest` | WG1~WG4 | 5 | 2 | 3 | 0 | 3 | 0 | 5 |
| `JourneyEngineCompatibilityTest` | CP1~CP4 | 9 | 9 | 0 | 0 | 0 | 0 | 9 |
| `JourneyEngineRulesDeterminismTest` | DT1~DT5 | 22 | 4 | 18 | 0 | 18 | 0 | 22 |
| `JourneyEngineContractTest` (수정·확장) | X1, X2, L2 | 10 | 9 | 1 | 0 | 0 | 1 | 2 (기존 8건 통과, L2 1건 수정) |
| `EngineDependencyRulesTest` (수정·확장) | G1~G5 | 21 | 21 | 0 | 0 | 0 | 0 | 6 (기존 15건 통과) |
| engine-1 기존 8개 클래스 (수정 없음) | - | 87 | 87 | 0 | 0 | 0 | 0 | 0 |
| **합계** | | **288** | **190** | **98** | **26** | **57** | **15** | **173** |

## 2. AC → 테스트 매핑표 (72개)

`EngineFixtures` 의 공용 Given(`staminaCandidates`·`mealCandidates`·`dinnerCandidates`·`replacementCandidates`·`deadlineReplacementCandidates`)과 기대 시각표(`ST1_REDUCED`·`ST1_FULL`·`ME2_BASE`·`ME2_INSERTED`·`B0_SCHEDULE`)는 `EngineFixtures` 에 있다.
표의 클래스는 모두 `server/src/test/java/com/npjourney/pipeline/engine/` 아래. "RED" 열: UOE = `UnsupportedOperationException("S4")`, A = assertion(값), AX = assertion(기대한 예외가 안 남), GREEN = S2 뼈대에서 이미 통과(회귀 보호).

| AC | 테스트 (클래스#메서드) | RED |
|---|---|---|
| ST1 | `JourneyEngineStaminaTest#acSt1_totalTourOverLimitReducesStaysBackToFront`, `#acSt1_reducedTourEqualsLimitAndSlotsStayConsistent` | A |
| ST2 | `JourneyEngineStaminaTest#acSt2_withinLimitKeepsStays`(null·NORMAL·ACTIVE), `#acSt2_nullNormalActiveResultsAreEqual` | GREEN |
| ST3 | `JourneyEngineStaminaTest#acSt3_replacesCandidateWhenReductionIsNotEnough` | A |
| ST4 | `JourneyEngineStaminaTest#acSt4_dropsVisitWhenNoReplacementExists` | A |
| ST5 | `JourneyEngineStaminaTest#acSt5_lightPicksCandidateOutsideOriginalPool`(i), `#acSt5_normalKeepsPoolNearest`(ii: null·NORMAL) | (i) A / (ii) GREEN |
| ST6 | `JourneyEngineStaminaTest#acSt6_categoryDroppedAndInsertionRespectsLegLimit` | A |
| ST7 | `JourneyEngineStaminaTest#acSt7_originAndReturnLegsAreNotLimited` | GREEN |
| ST8 | `JourneyEngineStaminaTest#acSt8_legEqualToLimitIsAllowed` | GREEN |
| ST9 | `ConstraintValidatorTest#acSt9_tourMinutesSumsStayAndLegTravel`, `#acSt9_tourLimitBoundary`, `#acSt9_legTravelLimitBoundary`, `#acSt9_emptyTimelineMeetsBothLimits` | UOE |
| AT1 | `StaminaPolicyTest#acAt1_nullBecomesNormal`, `#acAt1_givenLevelIsKept`(3 enum) | UOE |
| AT2 | `StaminaPolicyTest#acAt2_nullLimitEqualsNormalLimit`, `#acAt2_nullLimitFollowsConfiguredNormalLimit` | UOE |
| AT3 | `JourneyEngineStaminaTest#acAt3_nullEqualsNormalAndDiffersFromLight` | A (null==NORMAL 부분은 통과, LIGHT 와 다름이 실패) |
| AT4 | `JourneyEngineStaminaTest#acAt4_companionIsNotUsedToGuessStamina`(null·"가족"·"혼자") | GREEN |
| ME1 | `JourneyEngineMealTest#acMe1_coveredLunchLeavesB0Unchanged`, `#acMe1_secondFoodIsNotAddedWhenLunchCovered` | GREEN |
| ME2 | `JourneyEngineMealTest#acMe2_insertsUnusedFoodAtBestPosition`, `#acMe2_headerAndSeqNoAreRenumbered` | A |
| ME3 | `JourneyEngineMealTest#acMe3_dinnerInsertedAndLunchNotApplicable` | A |
| ME4 | `JourneyEngineMealTest#acMe4_noUnusedFoodMeansNoInsertion` | GREEN |
| ME5 | `JourneyEngineMealTest#acMe5_scheduleOutsideWindowsIsNotApplicable` | GREEN |
| ME6 | `JourneyEngineMealTest#acMe6_atMostOneInsertionPerWindow` | A |
| ME7 | `JourneyEngineMealTest#acMe7_activeInsertsLunchThenDinner`(i), `#acMe7_normalDiscardsDinnerOverTourLimit`(ii) | A |
| ME8 | `JourneyEngineMealTest#acMe8_insertionBeyondDeadlineIsDiscarded` | GREEN |
| ME9 | `JourneyEngineMealTest#acMe9_insertionOverStaminaLimitIsDiscarded` / 보강 `#acMe9_insertionTourEqualToLimitIsAccepted`, `#acMe9_insertionTourOneOverLimitIsDiscarded` | 본문 GREEN, 보강(370 수용) A |
| ME10 | `ConstraintValidatorTest#acMe10_touchingWindowStartIsNotCovered`, `#acMe10_oneMinuteOverlapAtStartIsCovered`, `#acMe10_oneMinuteOverlapAtEndIsCovered`, `#acMe10_touchingWindowEndIsNotCovered`, `#acMe10_zeroStayInsideWindowIsCovered`, `#acMe10_nonFoodIsNotCovered`, `#acMe10_emptyTimelineIsNotCovered` / 보강(엔진 경계) `JourneyEngineMealTest#acMe10_foodEndingExactlyAtWindowStartDoesNotCoverLunch` | UOE / A |
| ME11 | `MealPlannerTest#acMe11_applicableOnlyWhenOverlapReachesMinimumFoodStay`(6행), `#acMe11_endTimeWithDifferentOffsetIsComparedAsInstant` | UOE |
| ME12 | `JourneyEngineMealTest#acMe12_emptyWindowsTurnMealRuleOff` | GREEN |
| ME13 | `JourneyEngineMealTest#acMe13_emptyPlanGetsNoMealInsertion` | GREEN |
| ME14 | `JourneyEngineMealTest#acMe14_insertionEndingExactlyAtDeadlineIsAccepted`(15:30), `#acMe14_insertionOneMinuteLateIsDiscarded`(15:29) | 15:30 A / 15:29 GREEN |
| RE1 | `JourneyEngineRestTest#acRe1_fifteenMinuteRestBetweenVisits`, `#acRe1_gapBetweenVisitsEqualsRestMin` | A |
| RE2 | `JourneyEngineRestTest#acRe2_thirtyMinuteRest` | A |
| RE3 | `JourneyEngineRestTest#acRe3_missingOrNonPositiveRestMeansNoRest`(null·0·-5) | GREEN |
| RE4 | `JourneyEngineRestTest#acRe4_noRestBeforeFirstOrAfterLast` | GREEN |
| RE5 | `JourneyEngineRestTest#acRe5_withoutRestThreeSlotsFit`, `#acRe5_restPushesReturnPastDeadlineSoLastVisitIsDropped`, `#acRe5_returnEqualToDeadlineIsAllowedWithRest`, `#acRe5_oneMinuteLaterDeadlineDropsFoodAndInsertionIsDiscarded` | 첫 항목 GREEN, 나머지 A |
| RE6 | `JourneyEngineRestTest#acRe6_restIsNotCountedInTourMinutes` | A |
| RE7 | `JourneyEngineRestTest#acRe7_estimatedFlagsAndPureTravelAreKept` | GREEN |
| RE8 | `JourneyEngineRestTest#acRe8_hugeRestDropsEverythingButFirstVisit` | A |
| RE9 | `TimeslotAssignerTest#acRe9_threeArgAssignWithoutRestMatchesB0`(i), `#acRe9_fourArgAssignUsesExplicitStays`(ii), `#acRe9_threeArgAssignAppliesRestMin`(iii), `#acRe9_fourArgAssignAppliesRestMin` | (i) GREEN / (ii) UOE / (iii) A / 4인자 UOE |
| PR1 | `JourneyEngineInteractionTest#acPr1_deadlineOverrunDropsVisitsWithoutReducingStays` | GREEN |
| PR2 | `JourneyEngineInteractionTest#acPr2_staminaReductionRescuesDeadline` | A |
| PR3 | `JourneyEngineInteractionTest#acPr3_reductionStillMissingDeadlineFallsBackToRemoval` | GREEN |
| PR4 | `JourneyEngineInteractionTest#acPr4_normalReplacesWithSecondCandidate`(i), `#acPr4_lightSkipsReplacementOverLegLimitAndDropsVisit`(ii) | (i) GREEN / (ii) A |
| PR5 | `JourneyEngineInteractionTest#acPr5_insertionKeepsBaseVisitsUntouchedForMeal`, `#acPr5_insertionKeepsBaseVisitsUntouchedForLunchAndDinner` | A |
| PR6 | `JourneyEngineInteractionTest#acPr6_restShiftMakesFoodCoverLunchSoNoInsertion` | A |
| PR7 | `JourneyEngineInteractionTest#acPr7_insertedPlanIncludesRest` | A |
| PR8 | `JourneyEngineInteractionTest#acPr8_stageOrderLunchAcceptedThenDinnerDiscarded` | A |
| RG1 | 신규 테스트 없음 — engine-1 기존 114개 + 수정된 AC-L2 1개 = 115개가 S4 이후에도 통과(이 문서 4장 "수정 없이" 대상). 지금도 115/115 통과 | GREEN |
| RG2 | `JourneyEngineRegressionTest#acRg2_b0IsUnchangedAcrossStaminaAndZeroRest`(8행), `#acRg2_allGridResultsAreEqual` | GREEN |
| RG3 | `JourneyEngineRegressionTest#acRg3_fakeFixtureKeepsShapeForEveryStamina`(null·LIGHT·ACTIVE), `#acRg3_fakeFixtureResultsAreEqual` | GREEN |
| WG1 | `JourneyEngineWeightCallTest#acWg1_insertionAddsNoWeightCalls` | A (호출 5회는 통과, 삽입 발생이 실패) |
| WG2 | `JourneyEngineWeightCallTest#acWg2_reductionAndReplacementAddNoWeightCalls` | A |
| WG3 | `JourneyEngineWeightCallTest#acWg3_insertionFollowsWeightedRanking` | A |
| WG4 | `JourneyEngineWeightCallTest#acWg4_discardedInsertionKeepsCallCountEqualToCandidates`, `#acWg4_repeatedRemovalKeepsCallCountEqualToCandidates` | GREEN |
| CP1 | `JourneyEngineCompatibilityTest#acCp1_twoArgConstructorEqualsThreeArgWithDefaults` (ST1·ME2·RE2 Given) | GREEN |
| CP2 | `JourneyEngineCompatibilityTest#acCp2_publicConstructorsAreExactlyTwo`, `#acCp2_onlyPlanIsPublic`, `#acCp2_noSpringAnnotations` | GREEN |
| CP3 | `JourneyEngineCompatibilityTest#acCp3_fakeCandidatesPlanThreeSlotsWithTwoArgConstructor`(NAEJANGSAN·DEOGYUSAN) + 기존 orchestration 테스트 384건 수정 없이 통과 | GREEN |
| CP4 | `JourneyEngineCompatibilityTest#acCp4_stayTimePolicySignatureIsUnchanged`, `#acCp4_stayTimePropertiesSignatureIsUnchanged`, `#acCp4_journeyEngineConfigHasNoPublicMethods` (+ 기존 engine-1 AC-P1~P7) | GREEN |
| CF1 | `EngineRulePropertiesTest#acCf1_defaultStaminaLimits`, `#acCf1_defaultMealWindows`, `#acCf1_defaultsEqualsNullArguments` | GREEN |
| CF2 | `EngineRulePropertiesTest#acCf2_partialOverrideMergesPerKey`, `#acCf2_accessorCollectionsAreUnmodifiable`, `#acCf2_sourceChangesDoNotLeak` | A / AX / A |
| CF3 | `EngineRulePropertiesTest#acCf3_nonPositiveLimitIsRejected`(4행), `#acCf3_messageNamesTheOffendingKey`, `#acCf3_nullMapValueIsRejected`, `#acCf3_minimumPositiveLimitIsAccepted` | AX (경계 (1,1) 허용은 GREEN) |
| CF4 | `EngineRulePropertiesTest#acCf4_reversedWindowIsRejected`, `#acCf4_emptyWindowIsRejected`, `#acCf4_windowWithSecondsIsRejected`, `#acCf4_windowWithNanosIsRejected`, `#acCf4_unsortedWindowsAreRejected`, `#acCf4_overlappingWindowsAreRejected`, `#acCf4_touchingWindowsAreAccepted`, `#acCf4_nullWindowElementIsRejected` | AX (접촉 허용은 GREEN) |
| CF5 | `EngineRulePropertiesTest#acCf5_emptyListMeansNoWindows`, `#acCf5_nullListMeansDefaultWindows`, `#acCf5_singleWindowIsKept` / 동작 `JourneyEngineMealTest#acCf5_singleConfiguredWindowIsApplied`, `#acCf5_defaultDinnerWindowIsNotUsedWhenOnlyNoonConfigured` | 동작(창 1개 적용)만 A |
| DT1 | `JourneyEngineRulesDeterminismTest#acDt1_samePlanTwiceIsEqual`, `#acDt1_freshInstancesGiveEqualPlan` (ST1·ME2·ME7(i)·RE5(i)·PR3·PR4(ii) 각각, 슬롯 수 단언 포함) | ME2·ME7·RE5·PR4(ii) A, ST1·PR3 GREEN |
| DT2 | `JourneyEngineRulesDeterminismTest#acDt2_crossCategoryInputOrderDoesNotMatter` | A |
| DT3 | `JourneyEngineRulesDeterminismTest#acDt3_tieGoesToEarlierInputF2`, `#acDt3_tieGoesToEarlierInputF3` | A |
| DT4 | `JourneyEngineRulesDeterminismTest#acDt4_offsetIsKeptAndWindowsUseStartWallClock` (ME2·ST1·RE2 × +09:00·Z, 6행) | A |
| DT5 | `JourneyEngineRulesDeterminismTest#acDt5_estimatedFlagsFollowInsertedLegs` | A |
| X1 | `JourneyEngineContractTest#acX1e2_insertionPhaseMissingLegFailsWithoutCoordinates` (DisplayName `AC-X1[engine-2]`) | AX |
| X2 | `JourneyEngineContractTest#acX2e2_nullRulesAreRejected` (`AC-X2[engine-2]`) + 기존 engine-1 AC-X1~X5 8건 | GREEN (2.2 의 3인자 생성자가 S2 에서 `requireNonNull` 포함) |
| G1 | `EngineDependencyRulesTest#engineSourcesAreFound`(**16개**), `#engineDoesNotImportPersistenceOrFake`(5행) | GREEN |
| G2 | `EngineDependencyRulesTest#springImportsOnlyInAllowedFiles`, `#onlyRatingWeightProviderPortIsImported`, `#acG2e2_engineRulePropertiesIsFreeOfSpring`(3행) | GREEN |
| G3 | `EngineDependencyRulesTest#engineAvoidsNondeterministicApis`(**`ZoneId`·`Clock` 2행 추가**, 총 8행) | GREEN |
| G4 | `EngineDependencyRulesTest#engineHasNoSubdirectories` | GREEN |
| G5 | `EngineDependencyRulesTest#acG5_dtoAndPortFileCountsAreUnchanged`(dto 11·port 8) + 기존 `PipelineDependencyRulesTest` | GREEN |

AC 상태 요약(72개): 테스트 1건 이상이 RED = **42개**(전부 RED 32 + 일부 RED 10), 전부 GREEN = **29개**, 신규 테스트 없음 = **1개**(RG1). 매핑 누락 0.

전부 GREEN 인 29개는 모두 "새 규칙이 걸리지 않거나 엔진이 아무것도 하지 않아야 한다"는 AC 이거나 S2 에서 값·구조까지 작성된 것이다. engine-1 동작이 곧 기대값이므로 RED 가 될 수 없다 — **과잉 삽입·과잉 축소·휴식 오적용을 잡는 회귀 보호용**이며 S4 에서 유일한 실패 신호다(5장 변이 점검).

## 3. 기존 테스트 변경 목록 (Handoff 6.6 ② 허용 범위, 2건)

| # | 파일 | 변경 | 분류 |
|---|---|---|---|
| 1 | `JourneyEngineContractTest` | engine-1 **AC-L2**: `changed` 입력에서 `restMin=30` → `null` (나머지 `staminaLevel=LIGHT`·`companion="가족"`·`walkLevel=HARD`·`transport=PUBLIC_TRANSPORT` 는 `equals` 유지), DisplayName 의 "restMin·" 제거. 휴식 검증은 AC-RE1·RE2 로 이동 | ② 의도된 규칙 변경(7.2 #6) |
| 2 | `EngineDependencyRulesTest` | `ENGINE_SOURCE_COUNT` 10 → **16**, AC-G1 DisplayName "10개" → "16개". AC-G3 금지 목록 `ValueSource` 에 `"ZoneId"`, `"Clock"` 추가(6.12 AC-G3). 신규 메서드 `acG2e2_engineRulePropertiesIsFreeOfSpring`(AC-G2: `@ConfigurationProperties`·`@Component`·`org.springframework` 없음 — 주석 줄 제외), `acG5_dtoAndPortFileCountsAreUnchanged`(AC-G5) 추가 | ② G1(소스 수) + 6.12 연장 |

그 외 "확장"(기존 메서드 수정 없이 메서드만 추가): `ConstraintValidatorTest`(AC-ST9·ME10, 클래스 DisplayName 은 그대로), `TimeslotAssignerTest`(AC-RE9), `JourneyEngineContractTest`(AC-X1·X2 `[engine-2]`), `EngineFixtures`(6.0 추가 후보·입력·엔진 팩토리와 읽기 도우미). engine-1 기대값을 바꾼 테스트는 **위 2건뿐**이다.

## 4. Conflicts · 메모

### 4.1 Handoff 손계산 대조 — 불일치 0건

Handoff 6장의 시각·분 값을 각 Given 에서 손으로 다시 계산해 대조했고, 추가로 2.3~2.6 의 알고리즘을 그대로 옮긴 독립 참조 시뮬레이션(스크래치 스크립트, 저장소 밖)으로 AC-ST1~ST8·ME1~ME9·ME12~ME14·RE1~RE8·PR1~PR8·WG3·DT3·CF5 의 값 **약 60개 시나리오**를 대조했다. 전부 Handoff 와 일치했다(불일치 0). 대표 값: ST1 축소 `[90,50,30,60,20,0]` 탐방 300, ST3 `[70,30,10]` 탐방 130, ME2 위치 2 선택(차 30 vs 40), ME7 위치 0 → 위치 4(차 80 vs 10), PR3 5곳 축소 후 귀가 14:20, RE5(ii) END 12:29 에서 삽입 폐기.
Handoff 에 AC 가 없어 내가 직접 계산해 넣은 값(보강 테스트)도 같은 시뮬레이션으로 확인했다(5장).

### 4.2 해석·메모

1. **AC-RG1**: 신규 테스트가 없다. engine-1 기존 114건 + 수정한 AC-L2 1건 = 115건이 지금도, S4 이후에도 통과해야 한다는 것이 AC 다. S4 VERIFY 에서 `engine-1.tdd.md` 매핑과 같이 확인한다.
2. **AC-X1/X2·AC-G1~G4 번호 충돌**: engine-1 에도 같은 번호가 있다. 신규 DisplayName 은 `AC-X1[engine-2]`·`AC-X2[engine-2]`, 메서드명은 `acX1e2_…`·`acX2e2_…`·`acG2e2_…` 로 구분했다. 규칙 문서 표를 만들 때 engine-1 항목과 섞이지 않게 해 달라.
3. **AC-CF3 메시지**: Handoff 2.7 은 "메시지에 키 이름" 이므로 `new EngineRuleProperties(Map.of(LIGHT, new StaminaLimit(0, 300)), null)` 이 `IllegalArgumentException` 이고 메시지에 `LIGHT` 가 들어가는지 단언한다. `StaminaLimit` 를 만드는 식도 람다 안에 있어 중첩 record 생성자에서 검증하든 `EngineRuleProperties` 에서 하든 통과하지만, **키 이름은 `EngineRuleProperties` 압축 생성자에서만 알 수 있다**(검증 위치 힌트).
4. **AC-CF4 접근**: `MealWindow` 생성도 람다 안에 있어 중첩 record 생성자 검증이어도 통과한다. `null` 원소는 `Arrays.asList(LUNCH, null)` 로 `NullPointerException`(`List.copyOf` 규약)을 단언한다.
5. **AC-CP2 리플렉션**: AC 가 "public 생성자·메서드 수"라는 공개 시그니처 자체를 요구하므로 `getConstructors()`/`getDeclaredMethods()` 를 쓴다(내부 상태 리플렉션 아님).
6. **AC-CP3**: Fake 후보 실측으로 일관성 확인 — NAEJANGSAN: FOOD `11:56~12:56`(점심 걸림), 방문 간 구간 3·4분, 귀가 15:03. DEOGYUSAN: FOOD `13:59~14:59`(점심 미걸림이지만 FOOD 후보가 1곳뿐이라 삽입 없음), 구간 3·2분, 귀가 18:37 ≤ END 20:00. 두 권역 모두 3슬롯이며 LIGHT 상한(구간 30·탐방 300)에도 걸리지 않는다(AC-RG3 과 일치).
7. **AC-DT1 의 슬롯 수 단언**: 시나리오가 새 규칙 경로를 실제로 타는지 확인하려고 기대 슬롯 수(ST1 6, ME2 5, ME7(i) 7, RE5(i) 2, PR3 3, PR4(ii) 2)를 같이 단언했다. 그래서 ME2·ME7·RE5·PR4(ii) 행은 RED 이고 ST1·PR3 행은 GREEN 이다.
8. **AC-WG1/WG2 의 결과 단언**: 호출 기록만으로는 새 규칙이 일어났는지 알 수 없어 "삽입 발생(F2 포함)", "S2x 로 교체"를 같이 단언했다.
9. **Handoff 에 AC 가 없는 경계 4건을 보강 테스트로 추가**(5장 변이 점검에서 필요): ① 삽입 결과 탐방 == 상한(370, 수용) / 상한 −1(369, 폐기) — Handoff 2.5 의 "상한과 같은 값 허용"; ② 삽입 위치 동률 → 앞 위치(2.5 `(차, i)`, START 08:55 에서 두 위치의 차가 35분으로 같음); ③ FOOD 가 정확히 11:30 에 끝나면(restMin=10) 걸리지 않음(7.1.1) — 엔진 수준 경계. 번호는 기존 AC(`AC-ME9 보강`, `AC-ME2 보강`, `AC-ME10 보강`)에 붙였다.
10. **동등 변이 주의(S4)**: 기본 보정 단계에서 `meetsTourLimit` 의 `<=` → `<` 는 초과분이 0 이어서 `reduceStays` 가 아무것도 줄이지 않으므로 엔진 결과가 바뀌지 않는 **동등 변이**다. AC-ST9(직접 호출)와 보강 `acMe9_insertionTourEqualToLimitIsAccepted`(삽입 수용 조건)만 이 변이를 죽인다. Handoff 8.3 #7 의 "AC-ST1 경계·AC-ME9" 는 이 때문에 ST9 를 기준으로 삼아야 한다.
11. **지시문 점검**: Handoff 에서 검증 생략·규칙 무시 류의 문구는 발견하지 못했다. 문서 속 명령은 `./gradlew test --tests …` 로 번역해 실행했다.

## 5. 변이 점검 (Handoff 8.3 #7) — S4 용 사전 평가

참조 시뮬레이션에 변이를 넣어 이 테스트 세트의 검출력을 미리 평가했다(S4 실제 구현에서는 S4 가 직접 1건 이상 수행·기록).

| 변이 | 검출하는 테스트 | 비고 |
|---|---|---|
| 구간 상한 `<=` → `<` | AC-ST8, AC-ST9(`meetsLegTravelLimit(20)`) | 엔진 수준은 ST8 한 곳 |
| 탐방 상한 `<=` → `<` | AC-ST9, 보강 `acMe9_insertionTourEqualToLimitIsAccepted` | 보정 단계는 동등 변이(4.2 #10) |
| 마감 `<=` → `<` | AC-ME14(15:30), AC-RE5(ii)(12:30), AC-PR2(14:20), AC-D1 | |
| 식사 걸림 겹침 `<`/`>` → `<=`/`>=` | AC-ME10 4행(11:30·13:30 경계), 보강 `acMe10_foodEndingExactlyAtWindowStartDoesNotCoverLunch` | 시뮬레이션은 시작 경계 확인 |
| 적용 대상 `>=` → `>` | AC-ME7(i)(ii)·AC-PR8(점심 ∩ 정확히 30분), AC-ME11 경계 2행 | |
| 휴식을 마지막 방문 뒤에도 합산 | AC-RE1·RE2·RE4·RE5·RE6·RE8, AC-PR6·PR7 (시뮬레이션 11개 시나리오) | |
| 체류 축소를 앞→뒤 순서로 | AC-ST1, AC-ST3, AC-ST4, AC-PR2 | |
| 삽입 위치 동률을 뒤 위치로 | 보강 `acMe2_tieOnWindowMidpointGoesToEarlierPosition` 만 | Handoff AC 에는 동률 경계가 없음 |

## 6. S4 종료 기준

1. 6장 AC **72개 전부 GREEN**: `./gradlew test --tests 'com.npjourney.pipeline.engine.*'` 288건(+S4 가 추가하는 테스트) 전부 통과, `@Disabled`·skipped 0.
2. engine-1 기존 114건 + 수정된 AC-L2 = **115건** 수정 없이 통과(AC-RG1). 이 문서 3장의 2건 외에 기존 테스트의 기대값을 바꾸지 않는다.
3. `pipeline/engine` 패키지 **LINE ≥ 80%, BRANCH ≥ 80%**(`jacocoTestReport.xml` 에서 패키지만 따로 확인), `./gradlew check`(전체 + `jacocoTestCoverageVerification`) 통과. 신설 6개 클래스는 `**/dto/**` 제외에 걸리지 않는다(하위 패키지 없음, AC-G4).
4. **변이 점검 1건 이상** 수행·기록. 권장: ① 체력 상한 `<=` → `<`(AC-ST9·보강 ME9 로 검출 확인), ② 식사 창 겹침 경계(AC-ME10), ③ 적용 대상 `>=` → `>`(AC-ME7·ME11), ④ 휴식 합산 위치(AC-RE1·RE6).
5. `src/main` 변경이 `pipeline/engine` 안에 머무르고 `pipeline.dto`·`pipeline.port`·`pipeline.fake`·`pipeline.orchestration`·`application.yml`·`build.gradle` 은 그대로(AC-G5, 8.5 체크리스트). 기존 orchestration·fake·dto 테스트 384건 회귀 없음.
6. 새 파일에 `HashMap`·`HashSet`·`groupingBy`·`parallelStream`·`Random`·`now(`·`ZoneId`·`Clock` 문자열 금지(주석 포함 — AC-G3 이 소스 텍스트 전체를 본다). 식별자에 `now(` 부분 문자열이 들어가지 않게 주의.

## 7. 수정·추가한 파일

`server/src/test/java/com/npjourney/pipeline/engine/` 아래.
- 신규 11개: `StaminaPolicyTest`, `EngineRulePropertiesTest`, `JourneyEngineStaminaTest`, `JourneyEngineMealTest`, `MealPlannerTest`, `JourneyEngineRestTest`, `JourneyEngineInteractionTest`, `JourneyEngineRegressionTest`, `JourneyEngineWeightCallTest`, `JourneyEngineCompatibilityTest`, `JourneyEngineRulesDeterminismTest`.
- 수정·확장 5개: `EngineFixtures`, `ConstraintValidatorTest`, `TimeslotAssignerTest`, `JourneyEngineContractTest`, `EngineDependencyRulesTest`.
- 문서: `docs/design/handoff/engine-2.tdd.md`(이 문서).
- 모든 파일 < 800줄(최대 `EngineFixtures` 394줄).

## 8. VERIFY (S7)

- 모드: VERIFY / 대상 HEAD: `6ead7d8`(구현 커밋) + 작업 트리의 허용된 테스트 수정 2건(8.2) / 일자: 2026-10-12
- 휴식 표현은 사용자 결정 **A(간격 유지)** 로 확정(Handoff 7.6 #1). 엔진은 그대로이고, 방문 사이를 `restMin` 만큼 벌린다.

### 8.1 실행 명령·결과

| 명령 | 결과 |
|---|---|
| `./gradlew test --tests '*JourneyCreateIntegrationTest' --tests '*JourneyReadIntegrationTest'` (8.2 수정 후) | BUILD SUCCESSFUL — 두 테스트 통과 |
| `./gradlew test --tests 'com.npjourney.pipeline.engine.*'` (변이 점검 기준선) | 288건 전부 통과 |
| `./gradlew check` (Testcontainers PostgreSQL, `jacocoTestCoverageVerification` 포함) | **BUILD SUCCESSFUL** — 2399건, 실패 0, 오류 0, skipped 0 |
| `grep -rn "@Disabled" server/src/test` | 0건 |

- RED 시점(1장) 98건 실패 → 전부 GREEN. 엔진 288건 = engine-1 기존 115 + 신규 173.
- AC-RG1: `git diff --name-only e623828 HEAD -- server/src/test` 가 비어 있다(RED 이후 구현 커밋에서 테스트 변경 0). 작업 트리의 테스트 변경은 8.2 의 2건뿐이고 engine 테스트 파일은 없다. engine-1 기존 115건은 수정 없이 통과.
- 변경 경로: `6d80280` 이후 변경은 `server/src/main/.../pipeline/engine/`(10파일), `server/src/test/.../pipeline/engine/`(RED 파일), `docs/`(ADR 0041~0043, Handoff, 이 문서, `docs/architecture/JourneyEngine규칙.md`), 8.2 의 테스트 2건 안에만 있다. `pipeline.dto`·`port`·`fake`·`orchestration`·`application.yml`·`build.gradle`·타 팀 영역 변경 없음.

### 8.2 허용된 테스트 수정 2건 (테스트 소유: journey, journey-read / 사용자 결정 A, 이 결정에 한함)

| # | 파일 | 행 | 변경 | 사유 |
|---|---|---|---|---|
| 1 | `server/src/test/java/com/npjourney/journey/integration/JourneyCreateIntegrationTest.java` | 156(상수 42~43) | AC-A2 `itemTimesFollowRecurrence`: `plusMinutes(item.travelTimeToNextMin())` → `plusMinutes(item.travelTimeToNextMin() + REST_MIN)` | 통합 픽스처 `restLevel="자주"` → `restMin=30`. `arrival_{k+1} = departure_k + travelToNext_k + restMin` |
| 2 | `server/src/test/java/com/npjourney/journey/integration/JourneyReadIntegrationTest.java` | 328(상수 37~38) | AC-JR-T4 `timeRelationsHoldAfterNormalization`: `60L * travelTimeToNextMin` → `60L * (travelTimeToNextMin + REST_MIN)` | 동일 |

- 두 파일에 `private static final int REST_MIN = 30;` 상수와 한 줄 주석 추가. **정확히 30분**을 단언한다(허용치·`>=` 아님). `@DisplayName`·다른 테스트는 건드리지 않았다(DisplayName 의 관계식 표기에 `+ rest` 가 빠져 있는 것은 정리 후보).

### 8.3 엔진 패키지 커버리지 (`jacocoTestReport.xml`, `com/npjourney/pipeline/engine`)

| 지표 | 커버 | 미커버 | 비율 | 기준 80% |
|---|---|---|---|---|
| LINE | 366 | 5 | **98.7%** | 충족 |
| BRANCH | 186 | 2 | **98.9%** | 충족 |
| METHOD | 83 | 1 | 98.8% | - |

- 전체 합계: LINE 98.3%(1415/24), BRANCH 97.6%(404/10). `jacocoTestCoverageVerification` 통과(`check` BUILD SUCCESSFUL).

### 8.4 변이 점검 (프로덕션 임시 수정 → `pipeline.engine.*` 288건 실행 → `git checkout -- server/src/main` 원복)

| # | 변이 (위치) | 결과 | 죽인 테스트 |
|---|---|---|---|
| 1a | `meetsLegTravelLimit` `<=` → `<` (`ConstraintValidator`) | 검출(2) | AC-ST9 `meetsLegTravelLimit 20 은 true`, AC-ST8 |
| 1b | `meetsTourLimit` `<=` → `<` (`ConstraintValidator`) | 검출(3) | AC-ST9 `meetsTourLimit 110 true` · `슬롯 0개`, AC-ME9 보강(370 수용) |
| 2a | `overlapsWindow` `arrival < windowEnd` → `<=` | 검출(1) | AC-ME10 `FOOD 13:30~14:30 은 창 끝과 경계만 닿아 false` |
| 2b | `overlapsWindow` `departure > windowStart` → `>=` | 검출(2) | AC-ME10 `FOOD 11:00~11:30 은 창 시작과 경계만 닿아 false`, AC-ME10 보강(엔진, restMin=10) |
| 3 | `isApplicable` `overlap >= 최소` → `>` | 검출(9) | AC-ME11 3행, AC-ME7(i)(ii), AC-PR5, AC-PR8, AC-DT1(ME7(i)) 2행 |
| 4a | 마지막 방문 뒤에도 휴식 합산(귀가 구간 앞) | 검출(14) | AC-RE1·RE2·RE4·RE5(i)(ii 2)·RE6·RE8, AC-PR6·PR7, AC-ME10 보강, AC-DT4 2행, AC-RE9 4인자 |
| 4b | 첫 방문 앞에도 휴식 합산 | 검출(15) | 4a 와 같은 집합 + AC-RE9(iii) |
| 5 | 체류 축소를 앞→뒤 순서로 (`reduceStays`) | 검출(6) | AC-ST1, AC-ST3, AC-ST4, AC-PR2, AC-DT4(ST1) 2행 |
| 6 | 삽입 동률을 뒤 위치로 (`<` → `<=`) | 검출(1) | AC-ME2 보강(동률 → 앞 위치, START 08:55) |

- 9건 모두 검출, 생존 0. 변이마다 원복 후 `git diff --stat -- server/src/main` 이 비었음을 확인했고, 점검 종료 후 `git status --short -- server/src/main` 도 깨끗하다.
- 4.2 #10 의 예상대로 1b 는 엔진 수준(보정 단계)에서는 동등 변이지만 AC-ST9 와 AC-ME9 보강이 죽인다. 6번(동률)은 보강 테스트 1건이 유일한 검출 수단이다.

### 8.5 Conflicts

1. **Handoff 7.1.3·8.3 #5 가정이 틀렸다**: "restLevel 을 세팅한 통합 테스트는 현재 없다"가 아니라, `JourneyIntegrationSupport` 기본 픽스처(S_FULL)가 `restLevel="자주"` → `restMin=30` 이다. 영향은 journey 통합 테스트 2건(8.2)이며, Handoff 7.6 #2 에 이미 정정 기록됨. 이 가정 위에 둔 "통합 테스트 영향 0" 판단은 S4 의 `check` 가 잡았다.
2. **`@DisplayName` 의 관계식**: 두 테스트의 DisplayName 은 `arrival_{k+1} = departure_k + travelToNext_k` 로 남아 휴식 간격을 담지 못한다(8.2 에서 건드리지 않음). 소유 슬라이스(journey, journey-read)의 정리 후보.
3. **테스트 보강 필요 변이**: 없음(생존 0).
4. **환경**: 이 점검 시작 시 Docker 데몬이 꺼져 있어 통합 테스트가 컨텍스트 로딩에서 실패했다. Docker Desktop 을 기동한 뒤 재실행해 위 결과를 얻었다. 결과 자체와는 무관하다.
5. **작업 트리의 Handoff 변경(7.6 추가)**: 이 점검과 병행해 오케스트레이터가 `engine-2.handoff.md` 를 수정했다. QA 는 수정하지 않았다.

### 8.6 QA Verdict

```
[QA Verdict] PASS
- 테스트: 2399/2399 passed, 실패 0, skipped 0, @Disabled 0
- 커버리지: pipeline/engine LINE 98.7% / BRANCH 98.9% (전체 98.3% / 97.6%, 게이트 통과)
- engine-1 기존 115건: 수정 없이 통과(AC-RG1), RED 이후 engine 테스트 변경 0
- 변이 점검: 9건 전부 검출, 생존 0, 원복 확인
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/engine-2.tdd.md
```
