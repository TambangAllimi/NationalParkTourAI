# Journey Engine 규칙 (Step D)

- **대상:** `com.npjourney.pipeline.engine` (engine-1 순서·시각·귀가 마감, engine-2 체력 상한·식사시간대·휴식·AT-13)
- **작성일:** 2026-10-11 / **작성:** 오케스트레이터 (engine-2 슬라이스)
- **근거 문서:** `docs/progress/TODO-01-백엔드코어.plan.md` 4.9·4.11절·5장, `docs/design/handoff/engine-1.handoff.md`, `docs/design/handoff/engine-2.handoff.md`, ADR-0040~0043
- **증거:** `docs/design/handoff/engine-1.tdd.md`, `docs/design/handoff/engine-2.tdd.md`

엔진은 `plan(PlanInputDto, TravelTimeMatrix) → TimelineDto` 하나만 공개하며 DB·포트(`RatingWeightProvider` 제외)를 호출하지 않는 순수 계산이다. 같은 입력은 항상 같은 출력(AT-02)이고, 시각은 입력 `startTime` 의 오프셋을 유지한다.

## 1. 처리 순서 (규칙 간 우선순위)

| # | 단계 | 규칙 | 구현 위치 |
|---|---|---|---|
| 0 | 입력 정규화 | `staminaLevel` null → NORMAL, `restMin` null·≤0 → 0 | `StaminaPolicy`, `TimeslotAssigner` |
| 1 | 가중 점수·순위 | `score × weightOf` 후보당 1회, 카테고리 순서·점수 내림차순 | `JourneyEngine`, `JourneySequencer.rank` |
| 2 | 선택 | 카테고리당 1곳, 상위 3곳 중 직전 위치 최근접(연속 이동 상한 필터) | `JourneySequencer.selectRanked` |
| 3 | 시각 배정 | 휴식 간격 포함 도착·출발 계산 | `TimeslotAssigner.assign` |
| 4 | 보정 루프 | 연속 이동 → 총 탐방(체류 축소) → 귀가 마감. 실패 시 같은 카테고리 다음 순위로 교체, 소진되면 제거 | `ConstraintFitter.fit` |
| 5 | 식사 끼워 넣기 | 점심 → 저녁. 삽입 결과가 위 제약을 그대로 만족할 때만 수용 | `MealPlanner.insertMeals` |

각 단계는 앞 단계로 되돌아가지 않으므로 순환이 없고, 전체 `assign` 호출은 `N + 20` 이하다(후보 N ≤ 30). 마감 초과에는 체류 축소를 쓰지 않는다(ADR-0042).

## 2. 규칙 표

링크는 저장소 루트 기준 상대 경로다. 테스트 표기는 `클래스#메서드` 이며 AC 번호는 Handoff 6장과 같다. engine-2 의 AC-X1·X2·G1~G4 는 engine-1 번호와 겹치므로 `[engine-2]` 로 구분한다.

### 2.1 engine-1 기반 규칙 (참고)

| ID | 규칙 | 근거 | 대응 테스트 (클래스, AC 범위) |
|---|---|---|---|
| ENG-SEQ-01 | 카테고리 순서 TRAIL→FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING, 카테고리당 1곳, 상위 3곳 중 최근접 | TODO-01 4.9, ADR-0040 | [JourneyEngineSequencingTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineSequencingTest.java), [JourneySequencerTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneySequencerTest.java) (AC-S1~S8, W1~W5) |
| ENG-TIME-01 | 도착·출발·귀가 시각 연쇄, 오프셋 유지, estimated 전달 | TODO-01 4.9 | [JourneyEngineTimelineTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineTimelineTest.java), [TimeslotAssignerTest](../../server/src/test/java/com/npjourney/pipeline/engine/TimeslotAssignerTest.java) (AC-T1~T6, ES1~ES2) |
| ENG-DL-01 | 귀가 마감(`returnArrival <= endTime`), 초과 시 마지막 방문 교체 → 제거 | TODO-01 4.9 | [JourneyEngineDeadlineTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineDeadlineTest.java), [ConstraintValidatorTest](../../server/src/test/java/com/npjourney/pipeline/engine/ConstraintValidatorTest.java) (AC-D1~D9) |
| ENG-STAY-01 | 체류시간 stayMin → durationMin → 카테고리 기본값 | TODO-01 5장 | [StayTimePolicyTest](../../server/src/test/java/com/npjourney/pipeline/engine/StayTimePolicyTest.java), [StayTimePropertiesTest](../../server/src/test/java/com/npjourney/pipeline/engine/StayTimePropertiesTest.java) (AC-P1~P7) |

### 2.2 engine-2 규칙

| ID | 규칙 | 근거 | 대응 테스트 |
|---|---|---|---|
| ENG-AT-01 | **게스트 기본 체력:** `staminaLevel == null` → NORMAL. 변환은 `StaminaPolicy.effectiveLevelOf` 한 곳. 동반자 추정 안 함 | TODO-01 4.11 AT-13, ADR-0043 | [StaminaPolicyTest](../../server/src/test/java/com/npjourney/pipeline/engine/StaminaPolicyTest.java)#acAt1_nullBecomesNormal, #acAt2_nullLimitEqualsNormalLimit; [JourneyEngineStaminaTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineStaminaTest.java)#acAt3_nullEqualsNormalAndDiffersFromLight, #acAt4_companionIsNotUsedToGuessStamina |
| ENG-ST-01 | **연속 이동 상한:** 방문 간 구간 1개의 이동시간이 체력별 상한 이하(같으면 허용). 출발·귀가 구간은 대상 아님. 선택 단계에서 풀 밖 후보로 대체, 모두 초과면 그 카테고리 제외. 교체 후보도 같은 판정. 체류 축소로 해결하지 않음 | TODO-01 4.11 | JourneyEngineStaminaTest#acSt5_lightPicksCandidateOutsideOriginalPool, #acSt6_categoryDroppedAndInsertionRespectsLegLimit, #acSt7_originAndReturnLegsAreNotLimited, #acSt8_legEqualToLimitIsAllowed; [JourneyEngineInteractionTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineInteractionTest.java)#acPr4_lightSkipsReplacementOverLegLimitAndDropsVisit; ConstraintValidatorTest#acSt9_legTravelLimitBoundary |
| ENG-ST-02 | **총 탐방 상한:** 탐방 시간 = Σ체류 + Σ방문 간 이동(휴식·출발·귀가 제외)이 상한 이하. 초과 시 뒤→앞으로 하한(`minimumStayMinOf`)까지 필요한 만큼 **체류 축소 → 후보 교체 → 제외** | TODO-01 4.11 | JourneyEngineStaminaTest#acSt1_totalTourOverLimitReducesStaysBackToFront, #acSt3_replacesCandidateWhenReductionIsNotEnough, #acSt4_dropsVisitWhenNoReplacementExists, #acSt2_withinLimitKeepsStays; ConstraintValidatorTest#acSt9_tourMinutesSumsStayAndLegTravel, #acSt9_tourLimitBoundary |
| ENG-ME-01 | **식사 창 판정:** FOOD 슬롯의 체류 구간이 창과 1분 이상 겹치면 "걸린다"(경계 접촉은 아님). 창 ∩ [출발, 귀가 마감] ≥ FOOD 최소 체류(30분)이면 적용 대상 | TODO-01 4.11 | ConstraintValidatorTest#acMe10_touchingWindowStartIsNotCovered, #acMe10_oneMinuteOverlapAtStartIsCovered, #acMe10_touchingWindowEndIsNotCovered; [MealPlannerTest](../../server/src/test/java/com/npjourney/pipeline/engine/MealPlannerTest.java)#acMe11_applicableOnlyWhenOverlapReachesMinimumFoodStay; [JourneyEngineMealTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineMealTest.java)#acMe5_scheduleOutsideWindowsIsNotApplicable |
| ENG-ME-02 | **끼워 넣기:** 걸린 FOOD 가 없으면 쓰지 않은 FOOD(가중 순위·최근접)를 슬롯 중점이 창 중점에 가장 가까운 위치(동률 앞)에 삽입. 창당 최대 1곳, 점심→저녁, 후보 없으면 그대로. 기존 방문은 제거·교체·재배치하지 않음 | TODO-01 4.11, ADR-0042 | JourneyEngineMealTest#acMe2_insertsUnusedFoodAtBestPosition, #acMe3_dinnerInsertedAndLunchNotApplicable, #acMe4_noUnusedFoodMeansNoInsertion, #acMe6_atMostOneInsertionPerWindow, #acMe7_activeInsertsLunchThenDinner; JourneyEngineInteractionTest#acPr5_insertionKeepsBaseVisitsUntouchedForMeal |
| ENG-ME-03 | **수용 조건:** 삽입 결과가 귀가 마감·연속 이동·총 탐방 상한을 그대로 만족할 때만 수용, 아니면 폐기. 빈 일정에는 삽입하지 않음 | TODO-01 4.11, ADR-0042 | JourneyEngineMealTest#acMe8_insertionBeyondDeadlineIsDiscarded, #acMe9_insertionOverStaminaLimitIsDiscarded, #acMe13_emptyPlanGetsNoMealInsertion, #acMe14_insertionEndingExactlyAtDeadlineIsAccepted, #acMe14_insertionOneMinuteLateIsDiscarded |
| ENG-ME-04 | **식사 창 설정:** 기본 점심 11:30~13:30, 저녁 17:30~19:30. 빈 목록이면 규칙 끔, null 이면 기본, 창 1개만 지정 가능 | TODO-01 5장 | JourneyEngineMealTest#acMe12_emptyWindowsTurnMealRuleOff, #acCf5_singleConfiguredWindowIsApplied; [EngineRulePropertiesTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineRulePropertiesTest.java)#acCf5_emptyListMeansNoWindows, #acCf5_nullListMeansDefaultWindows |
| ENG-RE-01 | **휴식 간격:** `restMin`(null·0·음수는 없음)을 인접 방문 쌍 사이에만 1회씩. 다음 도착 = 이전 출발 + 이동 + restMin. 첫 방문 앞·귀가 구간 앞은 없음. `travelToNextMin`·`stayMin` 은 순수 값 | TODO-01 4.11, ADR-0041 | [JourneyEngineRestTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineRestTest.java)#acRe1_fifteenMinuteRestBetweenVisits, #acRe2_thirtyMinuteRest, #acRe3_missingOrNonPositiveRestMeansNoRest, #acRe4_noRestBeforeFirstOrAfterLast; [TimeslotAssignerTest](../../server/src/test/java/com/npjourney/pipeline/engine/TimeslotAssignerTest.java)#acRe9_threeArgAssignAppliesRestMin, #acRe9_fourArgAssignAppliesRestMin |
| ENG-RE-02 | **휴식과 제약:** 휴식은 귀가 마감에는 포함, 총 탐방 시간에는 미포함. 매우 큰 휴식도 예외 없이 방문 제거 | TODO-01 4.11 | JourneyEngineRestTest#acRe5_restPushesReturnPastDeadlineSoLastVisitIsDropped, #acRe5_returnEqualToDeadlineIsAllowedWithRest, #acRe6_restIsNotCountedInTourMinutes, #acRe8_hugeRestDropsEverythingButFirstVisit; JourneyEngineInteractionTest#acPr6_restShiftMakesFoodCoverLunchSoNoInsertion, #acPr7_insertedPlanIncludesRest |
| ENG-RE-03 | **estimated 전달:** 휴식·삽입이 있어도 구간의 estimated 는 행렬 값 그대로 | engine-1 2.4 | JourneyEngineRestTest#acRe7_estimatedFlagsAndPureTravelAreKept; [JourneyEngineRulesDeterminismTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineRulesDeterminismTest.java)#acDt5_estimatedFlagsFollowInsertedLegs |
| ENG-PR-01 | **우선순위·상호작용:** 마감 초과에는 체류 축소 없음(교체→제거), 총 탐방 축소가 마감을 구제하면 허용, 삽입은 보정 결과를 바꾸지 않음 | TODO-01 4.11, ADR-0042 | JourneyEngineInteractionTest#acPr1_deadlineOverrunDropsVisitsWithoutReducingStays, #acPr2_staminaReductionRescuesDeadline, #acPr3_reductionStillMissingDeadlineFallsBackToRemoval, #acPr8_stageOrderLunchAcceptedThenDinnerDiscarded |
| ENG-WG-01 | **가중치 훅:** `weightOf` 는 후보당 정확히 1회. 삽입·교체·축소·폐기가 있어도 증가하지 않음. 삽입 후보는 이미 계산한 가중 순위를 따름 | TODO-01 4.11 | [JourneyEngineWeightCallTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineWeightCallTest.java)#acWg1_insertionAddsNoWeightCalls, #acWg2_reductionAndReplacementAddNoWeightCalls, #acWg3_insertionFollowsWeightedRanking, #acWg4_discardedInsertionKeepsCallCountEqualToCandidates |
| ENG-CP-01 | **호환 경계:** 2인자 생성자·`plan` 시그니처 불변, 3인자는 기본 규칙과 동일, Spring 어노테이션 없음, DTO·포트 불변 | 슬라이스 지시, ADR-0041 | [JourneyEngineCompatibilityTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineCompatibilityTest.java)#acCp1_twoArgConstructorEqualsThreeArgWithDefaults, #acCp2_publicConstructorsAreExactlyTwo, #acCp3_fakeCandidatesPlanThreeSlotsWithTwoArgConstructor; [EngineDependencyRulesTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineDependencyRulesTest.java)#acG5_dtoAndPortFileCountsAreUnchanged |
| ENG-DT-01 | **결정론·오프셋:** 같은 입력 → `equals`, 카테고리 간 입력 순서 무관, 동점은 입력 순서, `+09:00`·`Z` 오프셋 유지 | AT-02 | JourneyEngineRulesDeterminismTest#acDt1_samePlanTwiceIsEqual, #acDt2_crossCategoryInputOrderDoesNotMatter, #acDt3_tieGoesToEarlierInputF2, #acDt4_offsetIsKeptAndWindowsUseStartWallClock; [JourneyEngineRegressionTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineRegressionTest.java)#acRg2_b0IsUnchangedAcrossStaminaAndZeroRest, #acRg3_fakeFixtureKeepsShapeForEveryStamina |
| ENG-CF-01 | **설정 record 검증:** 상한 ≤ 0·값 null·역전/같은 창·초/나노·비정렬·겹침은 `IllegalArgumentException`(엔진 입력 오류가 아니라 설정 오류). 부분 지정은 기본값과 키 단위 병합, 불변 | 슬라이스 지시 | EngineRulePropertiesTest#acCf1_defaultStaminaLimits, #acCf2_partialOverrideMergesPerKey, #acCf3_nonPositiveLimitIsRejected, #acCf4_reversedWindowIsRejected, #acCf4_overlappingWindowsAreRejected |
| ENG-ERR-01 | **행렬 누락:** 필요한 구간이 없으면(삽입 단계 포함) `IllegalStateException`, 메시지에 좌표 없음 | engine-1 2.6 | [JourneyEngineContractTest](../../server/src/test/java/com/npjourney/pipeline/engine/JourneyEngineContractTest.java)#acX1e2_insertionPhaseMissingLegFailsWithoutCoordinates |
| ENG-ED-01 | **수동 편집 시각 배정(`JourneyEngine.FixedOrderScheduler`, 추가 전용 진입점):** 입력 방문 순서를 그대로 두고 앵커(출발지 또는 마지막 완료 항목)에서 이동·체류·휴식 간격으로 시각만 배정. 앵커가 방문이면 첫 방문 앞에 `restMin`. 귀가 마감은 판정만 하고 방문을 지우지 않음. 순서 결정·교체·식사 삽입·체력 상한은 적용하지 않음 | edit.handoff 2.5, ADR-0060 | [FixedOrderSchedulerTest](../../server/src/test/java/com/npjourney/pipeline/engine/FixedOrderSchedulerTest.java) (AC-ED-E1~E9: #keepsInputOrder, #assignsTimesFromAnchor, #restGoesBetweenVisitsOnly, #anchorVisitAddsRestBeforeFirstVisit, #deadlineBoundary, #overDeadlineKeepsEverySlot, #emptyVisitsReturnsDirectLegHome) |
| ENG-LK-01 | **고정 슬롯이 없으면 기존과 동일(재계획 `lockedItems`):** 유효 고정 슬롯이 없으면(`null`·`[]`·전부 무효) 결과는 `lockedItems` 미지정과 `equals`. 기존 경로를 그대로 탄다 | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L1: #emptyOrInvalidLockedItemsEqualUnspecified) |
| ENG-LK-02 | **후보 제외:** 고정 슬롯과 같은 `(placeType, placeRefId)` 후보는 점수화 전에 제외한다(`weightOf` 미호출). 식사 삽입 후보에서도 빠진다 | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L2: #lockedPlaceIsExcludedBeforeScoring, #lockedFoodPlaceIsNotReinsertedByMealPlanner) |
| ENG-LK-03 | **카테고리 건너뜀:** 고정 슬롯이 채운 카테고리는 카테고리 틀(선택·보정)에서 건너뛴다. 식사 삽입용 FOOD 순위는 유지 | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L3: #lockedTrailCategoryIsSkipped, #lockedSightseeingCategoryIsSkipped, #remainingCategoriesKeepCategoryOrder) |
| ENG-LK-04 | **식사 중복 없음:** 고정 FOOD 슬롯이 식사 창과 겹치면 그 창에 FOOD 를 삽입하지 않는다. 다른 창은 새 구간에서 삽입 가능 | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L4: #fixedFoodOverlappingLunchWindowPreventsInsertion, #fixedFoodOutsideLunchWindowStillAllowsInsertion, #dinnerWindowCanStillBeInsertedAfterFixedLunch) |
| ENG-LK-05 | **총 탐방 상한:** 고정 슬롯의 체류 합 + 고정 슬롯 사이 이동 합을 상한에서 뺀다(0 미만은 0, 마지막 고정 슬롯의 이동은 제외). 연속 이동 상한은 불변 | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L5: #tourLimitSubtractsFixedStayAndBetweenFixedTravel, #fixedStayAtOrAboveLimitLeavesNoNewSlots) |
| ENG-LK-06 | **출력 형태:** 출력은 새 슬롯만(고정 슬롯 미포함), `seqNo` 1부터, 시작은 `origin`·`startTime` | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L6: #outputContainsOnlyNewSlots) |
| ENG-LK-07 | **결정론:** 같은 입력 → `equals`, `lockedItems` 의 순서는 결과에 영향이 없다(`seqNo` 순으로 정렬해 사용) | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L7: #deterministicAndIndependentOfLockedOrder) |
| ENG-LK-08 | **유효 고정 슬롯 경계:** `departure ≤ startTime` 인 슬롯만 고정으로 인정한다(같으면 유효, 1분 늦으면 무효) | replan.handoff 2.5, ADR-0070 | [EngineLockedItemsTest](../../server/src/test/java/com/npjourney/pipeline/engine/EngineLockedItemsTest.java) (AC-RP-L8: #slotDepartingExactlyAtStartIsFixed, #slotDepartingOneMinuteAfterStartIsIgnored, #onlyValidSlotsAreFixedWhenMixed) |

## 3. 팀 확정 대기 값

아래 값은 코드 기본값이며 팀이 확정하기 전까지 **가정**이다. 바꾸는 위치만 수정하면 되고, 값을 바꾼 뒤에는 engine-1 AC-S3~S6 회귀(AC-RG1)를 다시 확인한다.

| # | 항목 | 현재 기본값 | 결정권·기한 | 바꾸는 위치 | 영향 규칙 |
|---|---|---|---|---|---|
| 1 | 연속 이동 상한(방문 간 구간) LIGHT / NORMAL / ACTIVE | 30 / 60 / 90 분 | ② 팀 | `EngineRuleProperties` 상수 | ENG-ST-01 |
| 2 | 총 탐방 시간 상한 | 300 / 480 / 600 분 | ② 팀 | `EngineRuleProperties` 상수 | ENG-ST-02, ENG-ME-03 |
| 3 | 총 탐방 시간 정의, 연속 이동 단위 | 체류 합 + 방문 간 이동(휴식·출발·귀가 제외) / 구간 1개 | ② 팀 | `ConstraintValidator` | ENG-ST-01·02 |
| 4 | 식사 창 폭 | 점심 11:30~13:30, 저녁 17:30~19:30 | ②① (10/12) | `EngineRuleProperties` 상수 | ENG-ME-01·04 |
| 5 | "걸린다" 판정, 적용 대상 임계 | 1분 이상 겹침 / `minimumStayMinOf(FOOD)` 30분 | ② 팀 | `ConstraintValidator.coversMeal`, `MealPlanner.isApplicable` | ENG-ME-01 |
| 6 | 삽입 위치 규칙 | 창 중점 최근접, 동률 앞 위치 | ② 팀 | `MealPlanner` | ENG-ME-02 |
| 7 | 휴식 배치·크기 | 모든 방문 쌍 사이 `restMin`(BASIC 15 / OFTEN 30). `RestLevel` 이 빈도 의미라 완전히 맞지 않음 | ② 팀 | `TimeslotAssigner`, `PlanInputAssembler` | ENG-RE-01 |
| 8 | **AT-13 게스트 기본 체력** | NORMAL | ② 팀 (**10/19**) | `StaminaPolicy.effectiveLevelOf` | ENG-AT-01 |
| 9 | 체류 축소 하한·순서 | `StayTimeProperties.minimumMinutes` / 뒤→앞, 필요한 만큼 | ②① | `ConstraintFitter` | ENG-ST-02 |
| 10 | 마감 초과에도 체류 축소를 쓸지 | 쓰지 않음(교체→제거) | ② 팀 | `ConstraintFitter.tryFit` | ENG-PR-01 |
| 11 | 최근접 풀 크기 | 3 | ② 팀 | `JourneySequencer.NEAREST_POOL_SIZE` | ENG-SEQ-01 |

## 4. 알려진 한계

- 휴식은 슬롯이 아니라 시간 간격이라 화면은 `arrivalTime(n+1) − departureTime(n) − travelTimeToNextMin(n)` 으로 휴식 분을 계산해야 한다(ADR-0041). 휴식 카드가 필요하면 DTO·DB 변경이 필요하다.
- 창 직전에 끝나는 FOOD 가 있으면 두 번째 FOOD 가 붙어 연속 두 끼가 될 수 있다(허용 오차·재배치는 새 수치가 필요해 미도입).
- 일정이 틈 없이 이어지므로 하루가 이르게 끝나는 일정에서는 저녁 창이 의미 없다. 대기 시간을 넣어 창에 맞추지 않는다.
- Fake 후보는 권역당 FOOD 1곳이라 데모 일정에서는 식사 끼워 넣기가 보이지 않는다.
- 수동 편집(`FixedOrderScheduler`)은 체력 상한·식사 창을 적용하지 않는다. 사용자가 정한 순서를 그대로 두고 마감 초과만 `overAvailableTime` 으로 알린다(ENG-ED-01).
- 재계획(`lockedItems`)에서 연속 이동 상한은 "마지막 동결 항목 → 새 첫 항목" 구간에 적용하지 않고, 총 탐방 상한에서도 이 연결 구간의 이동은 빼지 않는다(엔진이 연결 항목의 위치를 모르는 소폭 허용 오차, ENG-LK-05).
- `returnPoint ≠ origin`(재계획의 귀가지)과 AT-12 낮은 평점 제외는 이 문서 범위 밖이다. 엔진은 가중 점수 0.0 도 최하위로 유지한다. 재계획은 귀가지를 엔진이 아니라 호출자(보조 지점)가 처리한다.

## 5. 정리 후보 (이번 슬라이스에서 하지 않음)

| 대상 | 내용 | 하지 않은 이유 | 다시 볼 시점 |
|---|---|---|---|
| `JourneySequencer.select(origin, rankings, matrix)` | 호출처가 main·test 어디에도 없는 코드(`selectRanked` 로 대체됨) | 지우면 engine-1 테스트 수정이 필요해 "기존 115건 수정 없이 통과" 합의가 깨진다 | 6주차 `lockedItems` 작업에서도 하지 않음. 다음에 engine 테스트를 건드릴 때 |
| journey 통합 테스트의 `@DisplayName` | AC-A2·AC-JR-T4 문구가 `arrival_{k+1} = departure_k + travelToNext_k` 로 남아 있어 `+ rest` 를 담지 못한다(단언은 수정됨) | 수정 허용 범위가 단언 1줄이었다 | journey 계열 테스트를 다음에 건드릴 때 |
| 응답의 휴식 필드(`restAfterMin` 등) | 프런트가 `arrivalTime(n+1) − departureTime(n) − travelTimeToNextMin(n)` 으로 계산 | 계약 JSON 변경이 필요하다 | 프런트 반응 확인 후 |

## 6. 소비자가 알아야 할 것 (휴식 계산법)

`restMin > 0` 인 일정에서 인접한 두 방문 사이의 휴식 분은 응답 값으로 아래처럼 계산한다. 첫 방문 앞과 귀가 구간 앞에는 휴식이 없다.

```
restMin(n → n+1) = arrivalTime(n+1) − departureTime(n) − travelTimeToNextMin(n)
```

`travelTimeToNextMin`(= `segments[].durationMin`)과 `durationMin` 은 휴식을 포함하지 않는 순수 이동·체류 값이다. `returnArrivalTime` 은 마지막 방문의 출발 시각 + 귀가 이동 분이다(휴식 무관).
