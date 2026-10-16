# TDD Evidence: replan (EDT-05·06) — S3 RED 1차 (Docker 불필요 범위)

- **작성:** QA (RED 모드) / **BASE:** `63841b7` + A-1 뼈대 / **대상 Handoff:** `docs/design/handoff/replan.handoff.md` 6장
- **범위:** 단위·WebMvc·계약·구조 테스트. `journey/integration` 의 Testcontainers 통합 테스트는 **2차**(아래 "2차로 넘긴 AC").
- **프로덕션 코드(`src/main`) 수정 없음, 기존 테스트 수정 0건, 커밋 없음.**

## 1. 실행 명령과 결과

```
cd server
./gradlew test --tests "com.npjourney.pipeline.engine.*" --tests "com.npjourney.journey.replan.*" \
  --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" \
  --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.dto.*" \
  --tests "com.npjourney.journey.*DependencyRulesTest"
```

| 항목 | 값 |
|---|---|
| 위 필터에서 실행된 테스트 | 1261건 (기존 957건 + 신규 304건) |
| 실패 | **161건 — 전부 신규 테스트** (기존 테스트 회귀 0건) |
| 신규 304건 중 GREEN | 143건 |
| 신규 304건 중 RED(행동 미구현) | 157건 |
| 신규 304건 중 계약 JSON 값 불일치(문서 쪽 결함) | 4건 (5절) |

실패 분류(`build/test-results/test/*.xml`):

| 분류 | 건수 | 유효 RED 여부 |
|---|---|---|
| `UnsupportedOperationException("S4")` — 뼈대의 resolver·validator·reasonText·planner·orchestrator 본문 | 124 (ReplanIntentResolverTest 19, ReplanReasonTextTest 7, ReplanRequestValidatorTest 21, ReplanPlannerTest 24 + WithScriptedEngine 22, ReplanOrchestratorTest 31) | 유효 (단언이 UOE 를 감싼 `assertBusiness` 실패 포함) |
| 기대값 불일치(assertion) — 엔진 `lockedItems` 미처리 | 14 (EngineLockedItemsTest) | 유효 |
| 기대값 불일치 — `commit` 확장 전(`reasonText`·`reasonCodes`·`departureTime`·`reasonCodesOf` 부재) | 6 (JourneyEditServiceReplanTest) | 유효 (`reasonCodesOf` 는 리플렉션으로 조회해 "아직 없다" assertion 으로 실패, 컴파일 오류 아님) |
| 오케스트레이터가 UOE → HTTP 500 (컨트롤러 흐름) | 13 (JourneyEditControllerReplanFlowWebMvcTest) | 유효 |
| 계약 JSON 값 불일치 | 4 (JourneyReplanContractFilesTest) | 유효하지만 **구현이 아니라 `docs/contracts` 수정이 필요** (5절) |
| 컴파일·문법·의존성·설정 오류로 인한 실패 | **0** | — |

**테스트 충족 가능성 검증:** `src/main` 을 건드리지 않고 스크래치 복사본(저장소 밖)에 Handoff 2.5·2.6·2.8·2.11 의사코드를 그대로 옮긴 참조 구현을 넣어 같은 명령을 돌렸다. 신규 304건 중 300건이 통과했고 실패는 위 계약 JSON 4건뿐이었다. 즉 RED 테스트가 구현으로 만족 가능하다(이 과정에서 테스트 자체 결함 7건을 고쳤다: 재스텁 `given().willThrow` 순서, Long/Integer 비교, Jackson 이 오프셋을 UTC 로 바꾸는 `equals`).

## 2. 공용 지원 클래스 (2차 통합 테스트도 쓴다)

| 클래스 | 위치 | 용도 |
|---|---|---|
| `ScriptableConditionExtraction` | `server/src/test/java/com/npjourney/journey/replan/` | `interpretReplan` 결과·예외·호출 수·호출 시점 트랜잭션 여부 기록, 호출 순서(`Sequence`). Spring 없음. 2차에서 `@Primary` 빈으로 감싼다 |
| `ReplanPortStubs` (`StubCandidateSearch`, `StubTravelTimeService`, `Sequence`) | 같은 패키지 | 후보 검색·이동시간 스텁(구간 기본 10분, 구간 덮어쓰기·누락·예외, PUBLIC_TRANSPORT 가산, 호출 인자·트랜잭션 기록). 2차에서 `@TestConfiguration` 빈 메서드를 같은 파일에 더하면 된다 |
| `ReplanFixtures` | 같은 패키지 | 규범 문자열 리터럴(Handoff 2.2·2.10), 후보 표(TRAIL_N/TRAIL_E/FOOD/SIGHT/EXPERIENCE), 세션·컨텍스트·엔진 팩토리, 스크립트 타임라인 |
| `ReplanContractDtos` | `server/src/test/java/com/npjourney/journey/contract/` | `replan.propose.json` data → `ReplanProposalResponseDto` |

기존 `EditFixtures`·`ScriptableTravelTimeService`·`OrchestrationFixtures`·`LogCapture`·`ApiJson`·`ContractAssertions`·`EngineFixtures` 를 재사용했다(수정 없음).

## 3. AC → 테스트 매핑

표기: 클래스는 약칭(`ELI`=EngineLockedItemsTest, `RIR`=ReplanIntentResolverTest, `RRT`=ReplanReasonTextTest, `RRV`=ReplanRequestValidatorTest, `RPT`=ReplanPlannerTest(WSE=중첩 WithScriptedEngine), `ROT`=ReplanOrchestratorTest, `JESR`=JourneyEditServiceReplanTest, `ECC`=EditCommitCompatibilityTest, `WM`=JourneyEditControllerReplanWebMvcTest, `FLOW`=JourneyEditControllerReplanFlowWebMvcTest, `CF`=JourneyReplanContractFilesTest, `DEP`=ReplanDependencyRulesTest). **R**=RED 확인, **G**=GREEN(회귀·구조·계약 가드).

| AC | 테스트 (클래스#메서드) | 상태 |
|---|---|---|
| L1 | ELI#emptyOrInvalidLockedItemsEqualUnspecified | G (b0·ME2·ST1) |
| L2 | ELI#lockedPlaceIsExcludedBeforeScoring, #lockedFoodPlaceIsNotReinsertedByMealPlanner | R |
| L3 | ELI#lockedTrailCategoryIsSkipped, #lockedSightseeingCategoryIsSkipped, #remainingCategoriesKeepCategoryOrder | R |
| L4 | ELI#fixedFoodOverlappingLunchWindowPreventsInsertion, #dinnerWindowCanStillBeInsertedAfterFixedLunch (대조 #fixedFoodOutsideLunchWindowStillAllowsInsertion 은 G) | R |
| L5 | ELI#tourLimitSubtractsFixedStayAndBetweenFixedTravel, #fixedStayAtOrAboveLimitLeavesNoNewSlots | R |
| L6 | ELI#outputContainsOnlyNewSlots | R |
| L7 | ELI#deterministicAndIndependentOfLockedOrder | R (구현은 고정 슬롯을 `seqNo` 순으로 정렬해야 함) |
| L8 | ELI#slotDepartingExactlyAtStartIsFixed, #onlyValidSlotsAreFixedWhenMixed (R) / #slotDepartingOneMinuteAfterStartIsIgnored (G) | R/G |
| L9 | ELI#engineSurfaceIsUnchanged + 기존 `EngineDependencyRulesTest`·`JourneyEngineCompatibilityTest` 통과 | G |
| L10 | ELI#fiveArgInsertMealsDelegatesWithEmptyFixedSlots, #mealPlannerKeepsBothOverloads (G) / #sixArgInsertMealsSkipsWindowCoveredByFixedFood (R) | R/G |
| I1~I7 | RIR 전체(19건: reduceWalkFromHard/Normal/EasyStaysEasy, addRest…(CSV 5), preferTransit…, delayAloneChangesNothing, weather…(3), 합성·순서(3), resolveIsPure…, unavailableIsIgnored) | R |
| I8 | RRT 전체(7건) | R |
| V1·V2·V3·V9 (단위) | RRV 전체(21건, 제안·확정 DTO 동일 케이스) | R |
| V1·V4~V7·W4·W7 (WebMvc, 형식) | WM#delegatesValidShapes, #unknownReasonCodesAreRejected, #latitudeAndLongitudeRange, #latitudeAndLongitudeAreRequired, #badCurrentTimeIsRejected, #utcOffsetsAreAccepted, #reasonTextLength, #reasonCodesCount, #targetItemIdMustBePositive, #badJourneyIdIsBadRequest | G (A-1 컨트롤러·DTO 가 이미 구현) |
| V2·V3·V8 (HTTP, 실제 오케스트레이터) | FLOW#noReasonIsRejectedWithoutAnyCall, #unavailableIsRejectedWithoutAnyCall, #validationPrecedesLookup, #lookupFailuresMapToStatusCodes | R |
| V8 (서비스 mock) | ROT#shapeFailuresHappenBeforeAnyRead | R |
| F1 | RPT#completedPlacesNeverReappear, WSE#engineInputIsAssembledFromContext | R |
| F2 | RPT#frozenPrefixSurvivesRealEngine, WSE#frozenItemsStayAndOnlyBoundaryTravelChanges, #newItemsComeFromEngineSlots, JESR#remainingSegmentIsReplacedAndFrozenItemsAreUntouched | R (RPT·WSE) / G (JESR) |
| F3 | WSE#boundaryTravelIsClampedToTheGap, #boundaryTravelKeepsLegWhenWithinGap | R |
| F4·F5 | WSE#fullReplanReplacesEverythingAndUpdatesDeparture, JESR#departureTimeUpdatesHeaderOnFullReplan, #fullReplanReplacesAllRows | R / R·G |
| F6 | WSE#frozenReplanKeepsDepartureAndOriginTravel, #commitForFrozenReplan, JESR#nullDepartureTimeKeepsHeader | R / G |
| F7·F8 | ROT#currentTimeBeforeFrozenDepartureIsRejected, #fullReplanHasNoFrozenTimeCheck, #otherDateIsRejected, #dateIsJudgedInSeoulTime, #windowCheckPrecedesSessionLookup | R |
| F9 | RPT#restRelationHoldsInsideNewSegmentWithFrozenPrefix, #restRelationHoldsForFullReplan | R |
| F10 | WSE#matrixIsBuiltOnceWithAuxiliaryPoints, #auxiliaryPointsDependOnFrozenAndReturnPoint, #fullReplanAuxiliaryPoints, RPT#returnLegGoesToTheJourneyOrigin | R |
| F11·F12 | WSE#allCompletedAppendsNewSegment, #skippedItemIsLockedAndExcluded, RPT#allCompletedWithoutNewCandidatesIsRejected, #skippedItemIsNotRecommendedAgain | R |
| U1·U1c | RPT#reduceWalkReplacesTheTrail, #reduceWalkRemovesTheTrailWhenOnlyNormalCourseExists, #reduceWalkDoesNotChangeEasySession (ReplanPlanner 단위; 통합은 2차) | R |
| U2·U3·U4·U5·U6 | RPT#addRestInsertsThirtyMinutes, #addRestIsNoopForOftenSession, #preferTransitChangesTransportAndTimes, #delayStartsFromCurrentTimeAndPlace, #weatherRemovesOutdoorSlots, #weatherKeepsOutdoorCandidatesWhenNothingElseExists, #combinedReasonsApplyAllAdjustments | R |
| U7 | DEP#replanDoesNotUseServerClockOrWeather | G |
| P2·P8·P9 | ROT#proposeWith*(4), #emptyInterpretationIsRejected, #unavailableOnlyInterpretationIsRejected, #interpretationIsSanitized, #llmFailureIsPropagated, FLOW#proposeWithCodes, #proposeWithTextOnlyInterpretsOnce, #llmFailureIsBadGateway | R |
| P3 | ROT#confirmCommitsTheSameCalculation, #contextIsAssembledForThePlanner (단위; DB 비교 통합은 2차) | R |
| P4 | ROT#confirmWithTextOnlyInterpretsAgain | R |
| P5 | ROT#externalCallsRunOutsideTransactions (스텁 기록; 실제 트랜잭션은 2차) | R |
| P6 | RPT#planningIsDeterministic | R |
| P7 | WM#proposalShape, #responseEqualsContractExample(3) | G |
| A1·A2·A3·A4 (단위 부분) | JESR#replanCommitWritesReasonTextAndCodes, #nullableReasonColumns, #textOnlyReplanCommit, #editCommitKeepsNullReasonColumns, #snapshotCoversOnlyTheReplacedSegment, #replanWritesNoEventLogRows, #remainingSegmentIsReplaced…, FLOW#confirmCommitsPlan | R(Y2 4건)·G |
| A5·A6·A10 (단위) | JESR#staleFingerprintIsConflict, #completionToggleBetweenReadAndWriteIsConflict, #completedJourneyIsRejected, #planningAndInProgressAreAccepted, #foreignOrOrphanJourneyIsForbidden, ROT#editConflictIsPropagatedWithoutRetry, #loadFailuresArePropagated, FLOW#editConflictMapsTo409 | G / R(ROT·FLOW) |
| S1·S2 (대상 계산 단위) | JESR#stepETargetsOnlyNewItems | G |
| K1·K2·K3·K4·K6·K7 | WSE#emptySearchResultIsRejected, #onlyFrozenPlacesLeftIsRejected, #reduceWalkEmptyingThePoolIsRejected, #emptyTimelineIsRejectedEvenWithFrozenItems, #missingTimingIsRejectedBeforeAnyPort, #routeFailureIsPropagated, RPT#nothingFitsBeforeAvailableEnd, #deadlineBoundary, #missingLegIsIllegalStateWithoutCoordinates, #routeFailurePropagatesWithRealEngine, ROT#failuresBeforeWriteNeverCommit | R |
| K5 | ROT#journeyWithoutSessionIsNotFound, #sessionLookupFailuresArePropagated | R |
| W1 | WM#withoutTokenIsUnauthorized, #badTokensAreUnauthorized, #unauthorizedTakesPrecedenceOverValidation | G |
| W3·W7·W8 (단위) | WM#mapsBusinessExceptions(14), #mapsUnexpectedExceptionTo500, #forbiddenBodyDoesNotLeak, #wrongMethodIsRejected, ROT#logsDoNotContainSensitiveValues | G / R(ROT) |
| T3 | RPT#timesAreWholeMinuteArithmetic | R |
| C1·C2·C4 | CF 22건 (파싱·키 집합·동결/연결/새 구간·휴식 관계식·afterTiming·시각·reasonCodes 정규화·EDT-06 = EDT-05 after·오류 예시) | G 18 / R 4 (5절) |
| D1~D7 | DEP 20건 | G |
| D8 | DEP#beanAnnotations (어노테이션만) | G |
| Y1 | ECC 5건 | G |
| Y2 | JESR#replanCommitWritesReasonTextAndCodes, #nullableReasonColumns, #textOnlyReplanCommit, #departureTimeUpdatesHeaderOnFullReplan (R) / #editCommitKeepsNullReasonColumns, #nullDepartureTimeKeepsHeader (G) | R/G |
| Y3 | JESR#reasonCodesOfEmptyAndSingle, #reasonCodesOfMultiple | R |
| X1·X2 | 필터 내 기존 957건 수정 없이 통과(회귀 0). 전체 3050건은 `./gradlew check` (2차 이후) | G (부분) |

## 4. 2차로 넘긴 AC (Testcontainers `journey/integration`, `ReplanIntegrationSupport` 등)

DB·트랜잭션·타이밍·실제 컨텍스트가 필요한 것만 남겼다. 단위에서 다룬 부분은 위 표에 있다.

- **U1·U1c·U2~U7:** `fake` 컨텍스트에서 실제 `JourneyEngine`·Fake 포트로 재현(Fake 권역 `DEOGYUSAN`/`NAEJANGSAN` 시나리오, `TravelTimeService` 호출 인자 단언).
- **P1·P3·P5·P6·P7:** 제안 전후 `journey`·`journey_item`·`journey_edit_log`·`event_log`·`updated_at` 불변, 제안 = 확정 결과 비교, 실제 트랜잭션 비활성 확인, 응답 형태.
- **A1~A4 DB 부분, A5(동시 변경 실제), A7(로그 저장 예외 시 전체 롤백), A8(동시 확정 직렬화), A9, A10, A11(`QueryCounter`):** `uq_journey_item_seq` DEFERRABLE, 사진 `journey_item_id` NULL, `journey_edit_log` 1행·스냅샷 JSON, UPDATE 건수(F2 바이트 비교).
- **F2·F4·F5·F6 DB 행 비교, K5·K6·K8:** 세션 NULL·출발 정보 NULL 픽스처, 프로필 없음(LIGHT 대조).
- **S1~S7:** Step E(새 항목만 재생성, 이벤트 1회, 실패해도 200, seqNo 경합, 최신 편집 우선, 호출 환경).
- **W2·W5·W6, W8(DB·로그 부분):** 남의 Journey 403 본문 비노출, `X-User-Id` 사칭, 승격 연속성.
- **T1·T2:** DB UTC 에서 읽은 시각의 `+09:00`.
- **Q1:** `@Timeout(10)` 응답시간. **C3:** 실제 응답 = 계약 예시. **D8:** `ReplanOrchestrator`·`ReplanPlanner`·`JourneyEditOrchestrator`·`JourneyEngine`·`Clock` 빈 각 1개.
- **X3·X4:** 기존 계약 키 집합·`./gradlew check`(JaCoCo) — 전체 실행 시.

## 5. 오케스트레이터에 알릴 사항 (S4 전에 해결 필요)

1. **계약 JSON 결함 2건 — `docs/contracts/replan.*.json` (에이전트 수정 금지 영역, 오케스트레이터가 수정):**
   - `responses.200`(propose·confirm)과 `variants.fullReplan.response` 에 **`"error": null` 키가 없다.** 기존 계약(`edit.*`·`journey.*`)과 실제 `ApiResultDto` 는 `{success, data, error}` 이다. 테스트 `CF#successResponseUsesTheEnvelope`(2), `#fullReplanVariantUsesTheEnvelope` 가 잡는다.
   - **`reasonText` 예시가 Handoff 2.10 템플릿과 다르다.** `ADD_REST` 예시는 `충분히 쉬어 갈 수 있도록 휴식 시간을 늘려 남은 일정을 다시 짰어요.`(규범: `휴식 시간을 넉넉히 넣었어요.`), `REDUCE_WALK` 예시는 `걷는 양을 줄이도록 부담이 적은 장소 위주로 남은 일정을 다시 짰어요.`(규범: `걷는 거리를 줄이도록 쉬운 코스 위주로 바꿨어요.`). 프론트가 MSW 로 보는 문구라 규범과 맞춰야 한다. 테스트 `CF#reasonTextExamplesMatchTemplates`. (규범 쪽을 바꾸려면 Handoff 2.10·`ReplanFixtures.TEXT_*` 도 같이 바꾼다.)
2. **구현이 지켜야 하는 해석(테스트가 가정한 것, Handoff 가 명시하지 않은 부분):**
   - `currentTime` 검증(V-1·V-2)은 `ReplanOrchestrator` 에서 한다(상수가 거기 있다). 테스트는 실제 `ReplanPlanner`+스텁 포트로 오케스트레이터를 호출하므로 검증 위치가 planner 여도 통과한다. 단 에러 순서 ⑦(날짜·동결)이 ⑧(세션 조회)보다 앞이어야 한다(`windowCheckPrecedesSessionLookup`).
   - 엔진은 고정 슬롯을 `seqNo` 순으로 다뤄야 한다(L7: 목록 순서를 바꿔도 결과 동일, 마지막 고정 슬롯의 `travelToNextMin` 제외 규칙 때문에 정렬이 필요).
   - `Journey.sessionId == null` 이면 `SESSION_NOT_FOUND`(404) 로 처리한다(K5).
   - 해석 결과의 null 원소·중복·`UNAVAILABLE` 제거, 빈 목록 → `MSG_NOT_UNDERSTOOD`, `UNAVAILABLE` 뿐 → `MSG_UNAVAILABLE`(P9).
   - 로그: 제안·확정 성공 시 INFO 한 줄 이상(Handoff 2.13)을 남기고, 현재 위치·자유 텍스트·출발지 좌표·userId·sessionId 를 포함하지 않는다(`ROT#logsDoNotContainSensitiveValues`, 루트 로거 캡처).
   - `JourneyEditRecords.reasonCodesOf(List<ReplanReason>)` 는 package-private static 이어도 된다(테스트는 리플렉션으로 조회).
3. **WebMvc 에서 Jackson 이 `OffsetDateTime` 을 UTC 오프셋으로 바꾼다**(요청 `+09:00` → 컨트롤러 인자 `Z`). 구현은 반드시 `Asia/Seoul` 로 재정규화해야 한다(F8·T1). 테스트는 순간(instant) 비교만 한다.

## 6. 기존 테스트 호환 확인

- 필터에 포함된 기존 테스트 957건(`pipeline.engine.*` 기존 파일, `journey.edit`·`journey.event`·`journey.entity` 등 `journey.*` 중 필터 대상, `JourneyEditControllerWebMvcTest`, `EditDependencyRulesTest` 등) 전부 통과. 회귀 0건.
- `JourneyEngineContractTest.lockedItemsAreIgnored`(AC-L1)는 "유효 고정 슬롯 = `departure ≤ startTime`" 규칙으로 수정 없이 통과해야 한다(ELI#emptyOrInvalidLockedItemsEqualUnspecified 가 같은 형태를 고정).
- 기존 테스트 파일 수정 0건, 신규 파일만 추가했다:
  `pipeline/engine/EngineLockedItemsTest`, `journey/replan/{ReplanIntentResolverTest, ReplanReasonTextTest, ReplanRequestValidatorTest, ReplanPlannerTest, ReplanOrchestratorTest, ReplanFixtures, ReplanPortStubs, ScriptableConditionExtraction}`, `journey/service/JourneyEditServiceReplanTest`, `journey/dto/EditCommitCompatibilityTest`, `journey/controller/{JourneyEditControllerReplanWebMvcTest, JourneyEditControllerReplanFlowWebMvcTest}`, `journey/contract/{JourneyReplanContractFilesTest, ReplanContractDtos}`, `journey/ReplanDependencyRulesTest`.
- `ReplanPlannerTest` 는 1000줄을 넘는다(테스트 파일은 코드 스타일상 800줄 초과 허용).

## 7. 메모

- 무효 RED 수정 내역: 참조 구현 검증 중 발견한 테스트 결함 7건(위 1절)을 수정했다. 최종 RED 실행에서 컴파일·설정 오류로 인한 실패는 없다.
- 계획·Handoff 문서에서 검증 생략·규칙 무시를 요구하는 문구는 없었다.

---

# 2차 — Testcontainers 통합 테스트 (S3 RED 2차)

- **작성:** QA (RED 모드, 2차) / **BASE:** `63841b7` + A-1 뼈대 + 1차 테스트 / **범위:** 위 4절 "2차로 넘긴 AC" 전부(13절 "미커버" 제외)
- **프로덕션 코드(`src/main`)·기존 테스트 수정 0건, 커밋 없음.** 1차 새 파일(`ReplanPortStubs`·`ScriptableConditionExtraction`·`ReplanFixtures`)도 수정하지 않고 그대로 재사용했다.

## 8. 실행 결과

```
cd server
./gradlew test --tests "com.npjourney.journey.integration.Replan*"      # 신규 통합 114건
./gradlew test                                                           # 전체(회귀 확인)
```

| 항목 | 값 |
|---|---|
| 신규 통합 테스트 | 11개 클래스(지원 2 + 테스트 9), **114건** (파라미터화 포함) |
| GREEN(이미 통과해야 하는 가드) | **8건** — Bean Validation 400(위도·경도 2건, 허용값 밖 코드·오프셋 없는 시각·본문 누락 1건), 401(토큰 없음·만료·위조 1건, 401 > 400 우선순위 1건), 경로 UUID 형식 400 1건, 빈 구성 단일성 2건 |
| RED | **106건** — 전부 오케스트레이터 뼈대의 `UnsupportedOperationException("S4")` → `GlobalExceptionHandler` 500 → 상태 코드 단언 실패(P2·A8 은 상태 코드 목록 단언 실패) |
| 컨텍스트 로드·컴파일·설정 오류로 인한 실패(무효 RED) | **0건** |
| 기존 테스트(3050건) 회귀 | **1건 — `ConditionStructureRulesTest` AC-M5** (12절 1번) |

전체 실행(`./gradlew test`, 통합 113건 시점 실측): 3467건(기존 3050 + 신규 417) 중 실패 263건 = 신규 RED 262(1차 157 + 2차 105) + 기존 회귀 1. 이후 통합 1건(`CF#confirmationPortsRunOutsideTransactions`)을 더해 신규는 418건·2차 RED 106건이 되었다(그 1건은 통합 클래스만 재실행해 확인).
1차에서 4건이던 계약 JSON 값 불일치는 계약 파일 수정 후 해소되어 0건이다(`JourneyReplanContractFilesTest` 전부 GREEN).

**테스트 충족 가능성 검증:** 1차와 같은 방법(저장소 밖 스크래치 복사본에 Handoff 2.5·2.6·2.8·2.11 의사코드의 참조 구현 + 이 테스트 파일)으로 `integration.Replan*` 114건을 돌려 **114건 전부 통과**했다. 이 과정에서 잡은 테스트 결함 2건: (1) 텍스트만 확정의 `reason_codes` 기대값을 `DELAY,PREFER_TRANSIT` 로 썼으나 `ReplanReason` 선언 순서는 `PREFER_TRANSIT,DELAY` 다(수정). (2) F11 을 "5곳 전부 완료 + 같은 카테고리 후보"로 썼으나 엔진 규칙 L3(고정 슬롯이 채운 카테고리는 건너뜀)상 새 슬롯이 0개라 `MSG_NO_FIT` 400 이 된다(12절 2번, 시나리오를 `spots(1,2)` 전부 완료로 바꿈). 참조 구현은 저장소에 남기지 않았다.

## 9. 새 파일과 구성

`server/src/test/java/com/npjourney/journey/integration/` (모두 새 파일):

| 파일 | 역할 | 건수 |
|---|---|---|
| `ReplanIntegrationStubs` | `@TestConfiguration`: `@Primary ReplanConditionExtraction`(1차 `ScriptableConditionExtraction` 을 교체 가능하게 감싼다 — 컨텍스트 공유 때문에 `reset()` 이 새 인스턴스로 바꿈). 후보 검색·이동시간·Step E 는 기존 `JourneyPortStubs` 빈을 그대로 쓴다 | - |
| `ReplanIntegrationSupport` | `JourneyEditIntegrationSupport` 확장: `Req` 요청 빌더, `newReplanCase`(Fake 이동시간), `usePool`(후보 풀 스크립트), 현재 위치 근처 후보 표(`near`), 제안=확정 비교(`assertConfirmEqualsProposal`), Fake 구간 기대값(`fakeLegMin`) | - |
| `ReplanProposeIntegrationTest` | EDT-05: P1·P2·P5~P9, V2~V9, F1·F7·F8·F10, K1~K8, T1·T2, A6(제안), Q1 | 42 |
| `ReplanEffectIntegrationTest` | U1·U1c·U2~U7, F3·F9·F11 (기준선 = DELAY 단독과 비교) | 16 |
| `ReplanConfirmIntegrationTest` | EDT-06: P3·P4·P5, A1~A6·A8·A9·A11, F2·F4~F6, T2, 오류 시 DB 불변, Q1 | 26 |
| `ReplanCommitBoundaryIntegrationTest` | `@MockitoBean ReasonGenerationRunner`: S2, A7(트리거로 로그 INSERT 실패 주입) | 4 |
| `ReplanStepEIntegrationTest` | S1·S3(LLM/PORT)·S4·S5(양방향)·S6·S7 | 8 |
| `ReplanStepETimeoutIntegrationTest` | S3 TIMEOUT(`app.journey.reason-timeout=PT0.5S`, 별도 컨텍스트) | 1 |
| `ReplanStepESaturationIntegrationTest` | S3 EXECUTOR_REJECTED(풀 1·대기열 0, 별도 컨텍스트) | 1 |
| `ReplanSecurityIntegrationTest` | W1~W6·W8, A10, D8 | 11 |
| `ReplanContractIntegrationTest` | C3: 실제 200 data = 계약 예시, 오류 예시 code·message(제안·확정 각 16종) | 5 |

환경: Testcontainers PostgreSQL + `@ActiveProfiles("fake")`, 이동시간은 Fake(Haversine, 자차 40·대중교통 20km/h)라 PREFER_TRANSIT 가 이동시간을 실제로 바꾼다. 후보는 `candidateSearch.respondWith` 로 스크립트하거나 Fake 권역(`덕유산` NORMAL 코스 / `내장산` EASY 코스)을 쓴다. `@Transactional` 없음, `Clock` 덮어쓰기 없음, Step E 스텁은 기본 게이트 닫힘(결과를 보는 테스트만 `release`).

## 10. AC → 통합 테스트 매핑

표기: **PR**=ReplanProposeIntegrationTest, **EF**=ReplanEffectIntegrationTest, **CF**=ReplanConfirmIntegrationTest, **CB**=ReplanCommitBoundaryIntegrationTest, **SE**=ReplanStepEIntegrationTest(+Timeout·Saturation), **SC**=ReplanSecurityIntegrationTest, **CT**=ReplanContractIntegrationTest. R=RED, G=GREEN(가드).

| AC | 테스트 (클래스#메서드) | 상태 |
|---|---|---|
| U1 (교체) | EF#reduceWalkReplacesTheTrail — 기준선 TRAIL=T_N, REDUCE_WALK TRAIL=T_E, 이동시간 후보 수 6→5 | R |
| U1 (제거) | EF#reduceWalkRemovesNormalCourseInDeogyusan — Fake 권역 덕유산에서 TRAIL 슬롯 소멸·슬롯 수 -1 | R |
| U1c | EF#reduceWalkDoesNotChangeEasyCourses — Fake 내장산·세션 쉬움: `after`·`afterTiming` equals, 200 | R |
| U2 | EF#addRestInsertsThirtyMinutes, #addRestIsNoOpForOftenSession | R |
| U3 | EF#preferTransitChangesTransportAndTimes — 호출 인자 PRIVATE_CAR→PUBLIC_TRANSPORT, `journey.transport` 불변, 출발 이동시간 = Fake 구간 값 | R |
| U4 | EF#delayStartsFromCurrentTimeAndPlace | R |
| U5 | EF#weatherPrefersIndoor, #weatherKeepsOutdoorWhenNothingElseExists | R |
| U6 | EF#combinedReasons (입력 순서 뒤섞임, 3문장, 선언 순서) | R |
| U7 | EF#serverDoesNotCallWeather (제안·확정), SC#replanBeansDoNotDependOnWeatherOrClock | R/G |
| P1 | PR#proposalNeverWrites(사유 5종 × 동결 있음·없음 × 3회), #combinedAndTextProposalsNeverWrite | R |
| P2 | PR#codesSkipInterpretation, #textOnlyInterpretsExactlyOnce, #rejectedRequestsNeverReachPorts | R |
| P3 | CF#confirmEqualsProposal(5종 × 2), #combinedConfirmEqualsProposal, #proposalCodesMakeConfirmationIndependentOfInterpretation | R |
| P4 | CF#confirmWithTextOnlyInterpretsAgain | R |
| P5 | PR#portsRunOutsideTransactionsAndNothingIsCommitted, CF#confirmationPortsRunOutsideTransactions | R |
| P6 | PR#proposalIsDeterministic | R |
| P7 | PR#responseShape, #fullReplanShape | R |
| P8 | PR#llmFailureIsBadGateway, CF#rejectedConfirmationsDoNotWrite | R |
| P9 | PR#unusableInterpretationIsRejected, #interpretationIsSanitized | R |
| V2·V3·V5 (통합) | PR#invalidRequestsAreRejectedBeforeAnyCall(6건): 위도·경도 2건은 G(A-1 DTO), 나머지 R | R/G |
| V4·V6 | PR#malformedBodiesAreRejected | G |
| V8 | PR#validationPrecedesLookup (제안·확정) | R |
| V9 | PR#codesAreNormalized | R |
| F1·F12 | PR#completedAndSkippedPlacesNeverReappear (1·2 완료, 1·3 완료) | R |
| F2 | CF#frozenRowsAreUntouched — 1번 행 전 컬럼(updated_at 포함) 동일, 2번은 travel 2컬럼·updated_at 만 변경 | R |
| F3 | EF#boundaryTravelIsClampedToTheGap, #boundaryTravelKeepsLegWithinGap | R |
| F4·F5 | CF#fullReplanReplacesEverythingAndUpdatesDeparture (Z 오프셋 요청, PLANNING) | R |
| F6·A9 | CF#frozenReplanKeepsDepartureAndUpdatesReturn | R |
| F7 | PR#currentTimeBeforeFrozenDeparture (10:54 400 / 10:55 200 / 완료 없음 07:00 200) | R |
| F8 | PR#otherDateIsRejectedInSeoulTime (+09:00 다음날, Z 다음날 새벽, Z 전날 UTC 지만 Seoul 같은 날) | R |
| F9 | EF#restRelationWithFrozenPrefix, #restRelationForFullReplan | R |
| F10 | PR#travelMatrixIsBuiltOnceWithAuxiliaryPoints (호출 1회·origin=현재 위치·후보 수 = 풀+보조 지점 4가지 조합) | R |
| F11 | EF#allItemsCompleted (12절 2번) | R |
| K1·K2 | PR#emptySearchResult, #poolEmptiedByFrozenOrReduceWalk | R |
| K3·K4 | PR#nothingFitsBeforeDeadline, #deadlineBoundary (귀가 도착 == 가용 종료 10:00 → 200, 09:59 → NO_FIT) | R |
| K5 | PR#journeyWithoutSession | R |
| K6 | PR#journeyWithoutDepartureInformation | R |
| K7 | PR#portFailures (502 / 행렬 누락 500 기본 메시지·좌표 없음), CF#rejectedConfirmationsDoNotWrite | R |
| K8 | PR#staminaProfileApplies (프로필 없음 NORMAL > 300분, LIGHT ≤ 300분) | R |
| T1 | PR#timestampsAreSeoulOffsetWhateverTheRequestOffset (+09:00·Z·-05:00 같은 응답) | R |
| T2 | PR#utcStoredJourneyIsServedInSeoulOffset, CF#utcStoredJourneyIsServedInSeoulOffsetAfterConfirm | R |
| A1 | CF#responseEqualsDatabase | R |
| A2 | CF#editLogRowAndSnapshots, #editLogForCodesOnlyAndTextOnly | R |
| A3 | CF#remainingSegmentIsReplacedWithNewRows (사진 `journey_item_id` NULL 포함) | R |
| A4 | CF#noRemovedEventsForReplacedSegment | R |
| A5 | CF#concurrentCompletionToggleIsConflict, #concurrentItemChangeIsConflict (읽기 뒤 쓰기 전에 JDBC 로 변경 주입) | R |
| A6 | CF#closedJourneyCannotBeConfirmed, PR#closedJourneyCannotBeProposed | R |
| A7 | CB#editLogFailureRollsEverythingBack (DB 트리거로 `journey_edit_log` INSERT 실패 주입) | R |
| A8 | CF#concurrentConfirmsAreSerialized (CyclicBarrier 로 둘 다 읽은 뒤 쓰기, 200+409, edit_log 1행) | R |
| A10 | SC#ownerlessJourneyIsForbidden, #otherUsersJourneyIsForbidden | R |
| A11 | CF#statementCountIsIndependentOfItemCount (2곳 vs 8곳, SELECT·지연 컬렉션 로딩 수 동일) | R |
| S1 | SE#regeneratesOnlyNewItems | R |
| S2 | CB#handsOverExactlyOnceAfterCommit, #nullReasonFrozenItemsAreBackfilledWhenPreviousStatusWasNotDone, #proposalsAndRejectionsNeverHandOver | R |
| S3 | SE#llmFailureIsRecorded, #portErrorIsRecorded, ReplanStepETimeoutIntegrationTest, ReplanStepESaturationIntegrationTest | R |
| S4 | SE#creationRunCannotOverwriteAfterReplan (JRN-01 Step E 대기 중 전체 재계획) | R |
| S5 | SE#latestEditWinsOverEarlierReplan, #latestReplanWinsOverEarlierEdit (`trackedEditRevisionCount` 0) | R |
| S6 | SE#repeatedReplansEndDone | R |
| S7 | SE#generateCallEnvironment | R |
| W1 | SC#unauthenticatedRequestsAreRejected, #unauthorizedBeatsValidation | G |
| W2 | SC#otherUsersJourneyIsForbidden (본문 비노출·확정 DB 불변·LLM 0) | R |
| W3·W4 | SC#missingJourneyIsNotFound (R), #malformedJourneyIdIsBadRequest (G) | R/G |
| W5 | SC#userIdHeaderIsIgnored | R |
| W6 | SC#upgradeKeepsAccess | R |
| W8 | SC#responsesLogsAndStoredRowsDoNotLeak (루트 로거 캡처, event_log·스냅샷 검사) | R |
| Q1 | PR#frozenProposalFinishesWithinTenSeconds, #fullProposalFinishesWithinTenSeconds, CF#frozenConfirmationFinishesWithinTenSeconds, #fullConfirmationFinishesWithinTenSeconds (`@Timeout(10)`) | R |
| C3 | CT#proposalMatchesContract, #confirmationMatchesContract, #errorsMatchContract(제안·확정), #concurrentEditMatchesContract | R |
| D8 | SC#contextHasSingleBeans | G |

## 11. 테스트가 가정한 구현 해석 (Handoff 에 명시되지 않은 것)

1. **읽기→쓰기 사이의 변경 감지 지점.** A5·C3 는 `CandidateSearch.search` 가 불리는 시점(= 읽기 단계 이후, `commit` 이전)에 JDBC 로 `is_completed` 토글·항목 DELETE 를 주입한다. 구현은 `loadEditable` 로 읽은 지문을 `commit` 에 넘기고 `commit` 이 잠금 후 지문을 다시 비교해야 한다(`ReplanPlanner` 가 후보 검색 전에 DB 를 다시 읽어 지문을 갱신하면 이 테스트가 깨진다).
2. **행 잠금.** 제안은 `JourneyRepository.lockByJourneyId` 를 부르지 않고(P5), 확정은 정확히 1회·트랜잭션 안에서 부른다(CF#confirmationPortsRunOutsideTransactions).
3. **로그.** 제안·확정 성공 시 로거 이름에 `replan` 이 들어가는 INFO 한 줄 이상. `com.npjourney.journey*` 로거에는 현재 위치(`35.8123`·`127.1456`)·자유 텍스트 원문이, 로거 이름에 `.replan.` 이 들어가는 로거에는 userId·sessionId 도 없어야 한다(W8). `event_log` 페이로드·스냅샷 JSON 에도 현재 위치·텍스트가 없다.
4. **확정 응답의 헤더.** 전체 재계획의 `journey.departure_time` 은 요청 `currentTime`(Z 로 보내도 같은 순간)이고 응답 문자열은 `2026-10-17T09:30:00+09:00` 형태다. `origin_travel_min` = Fake 구간(현재 위치→첫 새 항목), `return_travel_min` = Fake 구간(마지막 새 항목→`journey.origin`)이고 `return_travel_estimated` 는 Fake 값(true).
5. **`reason_text` 컬럼.** 요청의 `reasonText`(trim) 그대로, 코드만 보낸 요청은 NULL. `reason_codes` 는 정규화된 상수 이름 콤마(선언 순서 `REDUCE_WALK,ADD_REST,PREFER_TRANSIT,DELAY,WEATHER`). 텍스트만 보낸 확정은 확정 때 다시 해석한 결과를 저장한다.
6. **스냅샷 키.** `journey_edit_log` 스냅샷의 키는 편집(EDT-02)과 같은 6개(`fromSeqNo`·`departureTime`·`originTravelMin`·`returnTravelMin`·`returnArrivalTime`·`items`)다(같은 `snapshotOf` 재사용 가정). 전체 재계획이면 `fromSeqNo=1`, 동결 2곳이면 3.
7. **동결 행의 `updated_at`.** 연결 항목이 아닌 동결 행은 UPDATE 가 나가지 않아 `updated_at` 이 변하지 않는다. 연결 항목은 값이 바뀌면(Fake 구간은 `estimated=true`, 저장값은 false) UPDATE 된다(테스트는 연결 항목의 `updated_at` 변화는 단언하지 않는다).
8. **Step E 입력.** `generate` 의 `TimelineDto` 는 동결 + 새 구간 전체 슬롯(seqNo 1..n), 후보 목록은 빈 목록이고 호출은 트랜잭션 밖·가상 스레드다. 재계획 직후 `reasonStatus=PENDING`, 이전 `DONE` 이면 새 항목만, `FAILED` 였으면 이유 NULL 인 동결 항목도 대상이다.
9. **검증 순서.** 출발·귀가 정보 없음(MSG_NO_TIMING)과 종료된 Journey(409)는 `interpretReplan`·`CandidateSearch`·`TravelTimeService` 호출 전에 판정한다(포트 0회 단언).
10. **응답 형태 보강.** 제안 `after[*].seqNo` 는 1..n 연속, 새 항목 `completed=false`·`recommendReason=null`·`addedVia=REPLAN`, 확정 응답의 새 항목은 `itemId` 가 채워진다.

## 12. 오케스트레이터에 알릴 사항 (S4 전에 결정 필요)

1. **기존 테스트 회귀 1건 — `com.npjourney.session.ConditionStructureRulesTest#AC-M5`.** "`ConditionExtraction` 을 필드·생성자 인자로 받는 main 클래스는 `SessionRefineService` 하나뿐이다"(정규식 `\bConditionExtraction\s+\w+\s*[;,)]`)가 A-1 뼈대의 `ReplanOrchestrator`(`private final ConditionExtraction conditionExtraction;`) 때문에 실패한다. Handoff 2.4·7.2 의 호환 위험 목록에 없다(1차 필터가 `session` 패키지를 포함하지 않아 1차에서 드러나지 않았다). 선택지: (a) AC-M5 기대값을 `["ReplanOrchestrator.java", "SessionRefineService.java"]` 로 바꾸는 의도된 변경(통합 요청에 기록), (b) `ReplanOrchestrator` 가 필드 타입을 직접 선언하지 않고 다른 경로로 해석을 받도록 바꾸기(session 은 읽기 전용 영역이라 `SessionRefineService` 에 메서드를 더하는 것은 금지, journey 쪽 별도 주입 클래스는 같은 정규식에 걸린다). 기존 테스트를 이 단계에서 고치지 않았다.
2. **F11 "모든 항목 완료"와 엔진 규칙 L3 의 상호작용.** 기본 시나리오(TRAIL·FOOD·SIGHTSEEING×2·EXPERIENCE 5곳)를 전부 완료한 뒤 재계획하면 모든 카테고리가 고정 슬롯으로 채워져 엔진이 새 슬롯을 0개 돌려주고 응답은 400 `MSG_NO_FIT` 이다(후보가 있어도). Handoff 6.5 F11("새 후보가 있으면 새 구간이 뒤에 이어진다")은 목 엔진 단위 테스트(1차 `WSE#allCompletedAppendsNewSegment`)에서만 성립한다. 이 동작을 의도로 볼지(계약 `description`·Handoff 에 명시) 규칙 (2)를 완화할지 결정이 필요하다. 2차 테스트는 이 경우를 단언하지 않고, 일부 카테고리만 채운 전부 완료(`spots(1,2)`)로 "이어붙임"을 확인한다.
3. **참조 구현이 통과시킨 의미 있는 가정**: 확정 `departure_time` 갱신(F5)은 `Journey.recordDeparture` 에 `commit.departureTime()` 을 넘기는 3줄 확장으로 충분했고, 행 잠금 `lockByJourneyId` 는 `commit` 첫 줄에서 1회다.

## 13. 아직 커버하지 못한 AC 와 이유

| AC | 이유 |
|---|---|
| X3·X4 (기존 계약 JSON 키 집합·`./gradlew check` JaCoCo 80%) | 전체 실행·커버리지는 S4(구현 후) 단계에서만 의미가 있다. 기존 계약 키 집합은 기존 테스트가 이미 지킨다 |
| A8 의 "재계획 vs EDT-02 편집" 진짜 동시 실행 | 재계획 2건의 동시 확정(A8)과 JDBC 변경 주입(A5)으로 대체했다. 편집 API 와의 실제 병렬 실행은 스레드 타이밍 의존이라 결정적으로 만들기 어렵다 |
| F10 의 보조 지점 순서(후보 목록 끝) | 통합에서는 호출 후보 수만 본다(`ScriptableTravelTimeService` 가 후보 목록을 기록하지 않음). 순서는 1차 `WSE#matrixIsBuiltOnceWithAuxiliaryPoints` 가 본다 |
| K6 의 항목 시각 NULL 변형 | 헤더 NULL(출발 시각·출발지 좌표)만 다뤘다. 항목 시각 NULL 은 1차 단위 테스트(`WSE#missingTimingIsRejectedBeforeAnyPort`) |
| Q1 실제 포트 실측 | 9주차(Handoff 6.12) |
| S5 러너 단위(`noteEditRevision` 레지스트리) | 기존 `EditedRunnerTest`·`EditedListenerTest` 가 이미 고정. 통합에서는 `trackedEditRevisionCount == 0` 으로 확인 |

---

# S7 VERIFY (QA, VERIFY 모드)

- **작성:** QA (VERIFY 모드) / **대상:** 브랜치 `feature/server-replan`, HEAD `31e3f31` / **BASE:** `63841b7`
- **프로덕션 코드(`src/main`)·기존 테스트 수정 0건, 커밋 없음.** 새 테스트 파일 2개만 추가했다(S7-8).
- **Verdict: PASS**

## S7-1. 실행 명령과 결과

```
cd server
./gradlew clean check --console=plain        # 1회차: HEAD 31e3f31 그대로
./gradlew check --console=plain              # 2회차: QA 추가 테스트 2개 파일(6건) 포함
```

| 항목 | 1회차 (HEAD 그대로) | 2회차 (QA 추가분 포함) |
|---|---|---|
| BUILD | SUCCESSFUL (3m 17s) | SUCCESSFUL (2m 57s) |
| 전체 테스트 | **3468** (기존 3050 + 신규 418) | **3474** (신규 424) |
| 실패 / 오류 / 스킵 | 0 / 0 / 0 | 0 / 0 / 0 |
| `jacocoTestCoverageVerification` (LINE·BRANCH ≥ 0.80) | 통과 | 통과 |
| 전체 커버리지(측정 대상 전체) | LINE 99.13% (2397/2418) / BRANCH 95.36% (883/926) | LINE 99.13% / BRANCH 95.90% (888/926) |

- 베이스라인 3050건 → 3468건: 신규 418건은 S3 RED 1차 304 + 2차 114 와 일치한다. 기존 3050건은 전부 통과(회귀 0).
- RED 단계에서 실패하던 신규 262건(1차 157 + 2차 105)과 기존 회귀 1건(AC-M5)이 모두 GREEN 이다. 스킵 0건.

## S7-2. 인수 조건 추적 매트릭스

Handoff 6장의 AC 113개(V1~V9, I1~I8, U1·U1c·U2~U7, L1~L10, F1~F12, P1~P9, A1~A11, S1~S7, K1~K8, W1~W8, T1~T3, Q1, D1~D8, C1~C4, Y1~Y3, X1~X4)를 테스트 소스에서 AC 번호로 추적했다. **필수 AC 중 대응 테스트가 없는 것은 0건**이다(X1~X4 는 전체 `check` 실행 자체가 증거). 위 3·10절의 상세 매핑에서 인용한 `#이름` 223개 중 219개가 실제 메서드로 존재함을 확인했다(나머지는 아래 정오표 3건과 "#AC" 문자열 오탐 1건).

| 그룹 | 대응 테스트(대표) | 상태 |
|---|---|---|
| V1~V9 | `ReplanRequestValidatorTest`(21), `JourneyEditControllerReplanWebMvcTest`(80), `JourneyEditControllerReplanFlowWebMvcTest`(14), `ReplanProposeIntegrationTest#invalidRequestsAreRejectedBeforeAnyCall`·`#validationPrecedesLookup`·`#codesAreNormalized` | GREEN |
| I1~I8 | `ReplanIntentResolverTest`(19), `ReplanReasonTextTest`(7) | GREEN |
| U1~U7 | `ReplanEffectIntegrationTest`(16: U1 교체·제거, U1c, U2~U7), `ReplanPlannerTest#reduceWalk*`·`addRest*`·`preferTransit*`·`weather*`·`combinedReasonsApplyAllAdjustments`, U7 은 `ReplanDependencyRulesTest#replanDoesNotUseServerClockOrWeather` | GREEN |
| L1~L10 | `EngineLockedItemsTest`(20) + 기존 `EngineDependencyRulesTest`·`JourneyEngineCompatibilityTest`·`JourneyEngineContractTest#lockedItemsAreIgnored`·`MealPlannerTest` | GREEN |
| F1~F12 | `ReplanPlannerTest`(24 + WithScriptedEngine 22), `ReplanOrchestratorTest`(31), `ReplanProposeIntegrationTest`, `ReplanConfirmIntegrationTest`(F2·F4~F6), `ReplanEffectIntegrationTest`(F3·F9·F11), **`ReplanAllCategoriesFrozenRealEngineTest`(추가, F11 실제 엔진)** | GREEN |
| P1~P9 | `ReplanProposeIntegrationTest`(42), `ReplanConfirmIntegrationTest#confirmEqualsProposal`·`#confirmationPortsRunOutsideTransactions`, `ReplanOrchestratorTest` | GREEN |
| A1~A11 | `ReplanConfirmIntegrationTest`(26), `ReplanCommitBoundaryIntegrationTest`(4: A7), `JourneyEditServiceReplanTest`(19), `ReplanSecurityIntegrationTest#ownerlessJourneyIsForbidden`(A10) | GREEN |
| S1~S7 | `ReplanStepEIntegrationTest`(8), `ReplanStepETimeoutIntegrationTest`(1), `ReplanStepESaturationIntegrationTest`(1), `ReplanCommitBoundaryIntegrationTest`(S2) | GREEN |
| K1~K8 | `ReplanProposeIntegrationTest`(K1~K8), `ReplanPlannerTest`, `ReplanOrchestratorTest#failuresBeforeWriteNeverCommit`, **`ReplanPlannerMissingInfoTest`(추가, K6·K7 변형)** | GREEN |
| W1~W8 | `ReplanSecurityIntegrationTest`(11), `JourneyEditControllerReplanWebMvcTest`, `ReplanOrchestratorTest#logsDoNotContainSensitiveValues` | GREEN |
| T1~T3 | `ReplanProposeIntegrationTest#timestampsAreSeoulOffsetWhateverTheRequestOffset`·`#utcStoredJourneyIsServedInSeoulOffset`, `ReplanConfirmIntegrationTest#utcStoredJourneyIsServedInSeoulOffsetAfterConfirm`, `ReplanPlannerTest#timesAreWholeMinuteArithmetic` | GREEN |
| Q1 | `ReplanProposeIntegrationTest`(2)·`ReplanConfirmIntegrationTest`(2) `@Timeout(10)` | GREEN (Fake 포트, 실측은 9주차) |
| D1~D8 | `ReplanDependencyRulesTest`(20), `ReplanSecurityIntegrationTest#contextHasSingleBeans`, 기존 `EditDependencyRulesTest`·`JourneyReadDependencyRulesTest`·`OrchestrationDependencyRulesTest` | GREEN |
| C1~C4 | `JourneyReplanContractFilesTest`(22), `ReplanContractIntegrationTest`(5) | GREEN |
| Y1~Y3 | `EditCommitCompatibilityTest`(5), `JourneyEditServiceReplanTest#reasonCodesOf*`·`#replanCommitWritesReasonTextAndCodes` 등 | GREEN |
| X1·X2 | 기존 3050건 전부 통과(수정 1건은 S7-5) | GREEN |
| X3 | 기존 계약 JSON 키 집합 테스트 통과, `docs/contracts` 변경은 `replan.*.json` 새 파일 2개뿐 | GREEN |
| X4 | `check` 의 JaCoCo LINE·BRANCH ≥ 80% 통과 | GREEN |

정오표(테스트 동작에는 영향 없음): 3절의 `WSE#skippedItemIsLockedAndExcluded` 는 실제 메서드명이 아니다. 건너뜀 항목(F12)은 `ReplanPlannerTest#skippedItemIsNotRecommendedAgain`·`ReplanProposeIntegrationTest#completedAndSkippedPlacesNeverReappear` 가 검증한다. `remainingSegmentIsReplaced…` 의 실제 이름은 `ReplanConfirmIntegrationTest#remainingSegmentIsReplacedWithNewRows`, `proposeWith…` 는 `ReplanOrchestratorTest#proposeWith*` 와 `JourneyEditControllerReplanFlowWebMvcTest#proposeWithCodes`·`#proposeWithTextOnlyInterpretsOnce` 다.

## S7-3. 커버리지 (JaCoCo XML, 2회차)

**측정 대상 여부(`server/build.gradle` jacoco 블록):** 제외 패턴은 `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**` 뿐이다. 아래 패키지는 제외 패턴에 걸리지 않아 **측정 대상**이다. `journey/dto`(`ReplanRequestDto`·`ReplanConfirmRequestDto`·`ReplanProposalResponseDto`·`EditCommit`)는 `**/dto/**` 로 **제외**되어 JaCoCo 리포트에 나타나지 않는다(별도 표기: AC-RP-D2·C2·T1·Y1 의 구조·계약·단위 테스트가 대신 보호한다).

| 패키지 | LINE | BRANCH | 비고 |
|---|---|---|---|
| `journey/replan` | 100% (226/226) | 98.2% (110/112) | 측정 대상 |
| `pipeline/engine` | 98.9% (437/442) | 99.1% (218/220) | 측정 대상 (`JourneyEngine` 100/100, `MealPlanner` 100/98.3) |
| `journey/service` | 99.2% (257/259) | 91.1% (82/90) | `JourneyEditService` 98.3/87.0, `JourneyEditRecords` 100/83.3 |
| `journey/edit` | 99.0% (394/398) | 93.8% (257/274) | `JourneyEditOrchestrator` 98.6/96.2 |
| `journey/controller` | 100% (19/19) | 100% (2/2) | `JourneyEditController` 100% |
| `journey/dto` | 측정 제외 | 측정 제외 | `**/dto/**` 제외 패턴 |

replan 클래스별: `ReplanPlanner` 100/98.1, `ReplanOrchestrator` 100/96.2, `ReplanRequestValidator` 100/100, `ReplanIntentResolver` 100/100, `ReplanReasonText`·`ReplanContext`·`ReplanPlan`·`ReplanInput` 100%.

1회차(추가 테스트 전)의 `ReplanPlanner` BRANCH 는 88.9%(미커버 6)였다. 미커버는 `requireReplannable` 의 부분 NULL 변형(출발지만·귀가 도착만·항목 시각만 NULL)이어서 `ReplanPlannerMissingInfoTest` 로 메웠다. 남은 미커버 분기는 `ReplanPlanner` 의 `stayMin != null ? … : NO_STAY_MIN`(완료 항목의 `durationMin` NULL) 1개다. 기준(80%)을 크게 웃돌아 FAIL 사유가 아니다.

## S7-4. 금지 항목 점검 (신규 파일)

| 점검 | 결과 |
|---|---|
| `@Disabled`·`@Ignore`·`@EnabledIf`·`@DisabledIf`·`assumeTrue`·`Assumptions` (src/test 전체 Grep) | **신규 파일 0건.** 전체에서 1건: `JourneyCreateTransactionIntegrationTest:94` 의 `assumeTrue`(DataSource 가 Hikari 가 아니면 측정 불가 표시) — BASE 부터 있던 기존 파일이며 이 슬라이스 diff 에 없다 |
| 빈 테스트 본문 | 0건 (신규 `@Test` 309개 메서드 스캔, 신규 파일 27개) |
| assertion 없는 테스트 | 0건. 스크립트 스캔에서 3건이 의심으로 잡혔으나 모두 `ApiJson.error*`/`ApiJson.successData` 헬퍼가 상태·본문을 단언한다(`editConflictMapsTo409`, `utcOffsetsAreAccepted`, `unauthorizedBeatsValidation`) |
| 테스트 스킵 | 0 (XML `skipped=0`) |

## S7-5. 기존 테스트 변경

`git diff --name-status 63841b7...HEAD -- server/src/test` 결과: **A 27개(지원 클래스 7개 포함), M 1개.** M 은 `session/ConditionStructureRulesTest.java` 하나뿐이다. diff 는 정확히 두 줄이다.

- `@DisplayName`: `…SessionRefineService 하나뿐이다` → `…SessionRefineService 와 ReplanOrchestrator 둘뿐이다`
- 기대값: `containsExactly("SessionRefineService.java")` → `containsExactly("ReplanOrchestrator.java", "SessionRefineService.java")`

Handoff 7.2 ④·AC-RP-X1 의 사용자 승인(2026-10-16) 변경과 일치한다. 정규식·같은 파일의 다른 테스트·`@Test` 수는 불변이며 약화·삭제·`@Disabled` 는 없다.

## S7-6. 약한 테스트 점검 (핵심 AC 샘플 5건)

| # | 테스트 | 잡아낼 수 있는 결함 | 평가 |
|---|---|---|---|
| 1 | P1 `ReplanProposeIntegrationTest#proposalNeverWrites` (제안 저장 없음) | 제안 경로가 `commit`·일부 UPDATE·`updated_at` 갱신·`journey_edit_log`/`event_log` INSERT·`reason_status` 변경을 하는 결함 | **강함.** `stateOf` 가 `select *`(journey 헤더·항목 전 컬럼, `updated_at` 포함)·`journey_edit_log` 전 행·`event_log` id 를 문자열로 비교하고, 사유 5종 × 동결 유무 × 3회 반복이다. 한계: 사진 등 다른 테이블 쓰기는 보지 않는다(현재 구현에 해당 쓰기가 없어 결함 시나리오 없음) |
| 2 | F2 `ReplanConfirmIntegrationTest#frozenRowsAreUntouched` (동결 구간 불변) | 동결 항목을 delete+insert 하거나 `arrival`/`departure`/`recommend_reason`/`completed` 를 건드리는 결함, 연결 항목 외 `updated_at` 변경 | **강함.** 1번 행은 전 컬럼 map 비교(`updated_at` 포함), 연결 항목은 허용 3컬럼 외 전부 비교하며 이동값이 `min(leg, gap)` 임을 Fake 구간식으로 다시 계산한다 |
| 3 | L7 `EngineLockedItemsTest#deterministicAndIndependentOfLockedOrder` (정렬 의존) | 엔진이 `lockedItems` 를 `seqNo` 순으로 정렬하지 않아 "마지막 고정 슬롯 이동 제외" 규칙이 입력 순서에 좌우되는 결함 | **강함.** 역순 입력에서 "마지막"이 바뀌면 총 탐방 상한이 달라지도록(고정 사이 이동 20 vs 25) 픽스처를 짰고 `hasSize(1)` 로 고정이 실제 반영됨을 먼저 단언해 공회전을 막는다 |
| 4 | P3 `confirmEqualsProposal`(5종×2)·`assertConfirmEqualsProposal` (제안=확정) + P5 `confirmationPortsRunOutsideTransactions` (트랜잭션 경계·호출 횟수) | 확정이 제안과 다른 입력을 조립하거나 시각·이동값·`reasonCodes` 가 달라지는 결함, 오케스트레이터에 `@Transactional` 이 붙는 결함, 포트를 2회 이상 부르는 결함 | **대체로 강함.** 비교는 14개 키 + 시각(instant) + 동결 항목 itemId·recommendReason + `afterTiming` 6값이다. 스텁이 호출 시점의 `isActualTransactionActive()` 와 호출 횟수를 기록하고 `lockByJourneyId` 는 트랜잭션 안 1회임을 확인한다. 한계: 포트가 결정적 Fake 라 "제안·확정이 우연히 같은 값"을 내는 이중 구현은 통합 비교만으로는 구분하지 못한다(현재는 `ReplanPlanner.plan` 하나를 공유하고 `ReplanOrchestratorTest#confirmCommitsTheSameCalculation` 이 `plan.commit()` 을 그대로 `commit` 에 넘김을 확인하므로 해당 없음) |
| 5 | A5 `concurrentCompletionToggleIsConflict`·`concurrentItemChangeIsConflict` (동시 변경) | `commit` 이 지문 재검증을 하지 않거나, 플래너가 후보 검색 후 DB 를 다시 읽어 지문을 갱신해 충돌을 놓치는 결함 | **강함.** `CandidateSearch.search` 시점(읽기 후·쓰기 전)에 JDBC 로 변경을 주입하고 409 `EDIT_CONFLICT`·DB 불변·edit_log 0 을 단언한다. A8 은 `CyclicBarrier` 로 둘 다 읽은 뒤 쓰기를 강제해 200+409·edit_log 1행을 본다 |

**약점(FAIL 사유 아님, 현 구현에서 구체적 결함 시나리오를 만들 수 없음):**

1. **Q1 응답시간**은 Fake 포트에서 `@Timeout(10)` 이므로 실제 포트·LLM 지연을 대표하지 않는다(Handoff 6.12 가 9주차 실측으로 이월).
2. **A8 "재계획 vs EDT-02 편집 동시 실행"**은 스레드 타이밍 의존이라 재계획 2건 동시 확정과 JDBC 변경 주입(A5)으로 대체되어 있다. 지문·잠금 경로는 같아 결함을 잡을 수 있으나 편집 API 와의 실병렬은 아니다.
3. **F10 보조 지점 순서**는 통합이 아닌 단위(`WSE#matrixIsBuiltOnceWithAuxiliaryPoints`)에서만 순서까지 본다(통합은 후보 수).
4. **K6 부분 NULL·K7 연결 구간 누락**은 S3 에서 단위·통합 어디에도 없었다(`requireReplannable` 분기 6개, `connectedBoundary` 의 `orElseThrow` 미실행). `ReplanPlannerMissingInfoTest` 로 보강했다.

## S7-7. 알려진 설계 쟁점 확인 (F11, 규칙 (2) 유지 — 사용자 확정 2026-10-16)

- **기존 상태:** 실제 엔진으로 "카테고리 틀이 모두 고정 슬롯으로 채워진 일정 → 400 `MSG_NO_FIT`"을 고정하는 테스트가 **없었다.** `ReplanPlannerTest#allCompletedAppendsNewSegment` 는 목 엔진(COMMERCIAL 후보 1개)이고, `ReplanEffectIntegrationTest#allItemsCompleted` 는 `spots(1,2)` 만 완료한 부분 동결이며, `ReplanPlannerTest#allCompletedWithoutNewCandidatesIsRejected` 는 후보 0건(NO_CANDIDATE)이다. S3 문서 12절 2번에서 "2차 테스트는 이 경우를 단언하지 않음"으로 남겨 두었다.
- **추가한 테스트(새 파일, 실제 `JourneyEngine`, Spring 없음):** `server/src/test/java/com/npjourney/journey/replan/ReplanAllCategoriesFrozenRealEngineTest.java`
  - `allCategoriesFrozenWithCandidatesLeftIsNoFit`: 5곳 전부 완료 + 후보 풀이 TRAIL·FOOD·SIGHTSEEING·EXPERIENCE 의 미방문 장소뿐 → `BusinessException(INVALID_REQUEST, MSG_NO_FIT)`, 후보 검색 1회·이동시간 1회(후보 0건이 아니라 엔진의 빈 타임라인임을 증명). 현 구현이 그대로 만족한다.
  - `emptyFrameCategoryWithCandidateAppendsNewSegment`: 같은 일정·같은 풀에 COMMERCIAL 후보 1개를 더하면 `firstChangedIndex=5`, 새 항목이 6번(`itemId=null`)으로 이어진다(대조).
- **권고(미적용):** 사용자 확정 동작이므로 계약 JSON `description`·API 설계서 EDT-05·06 에 "모든 카테고리 틀이 완료 항목으로 채워진 일정에서는 후보가 있어도 MSG_NO_FIT" 을 명시하면 프론트가 안내 문구를 분기할 수 있다. HTTP 수준 통합 테스트는 부분 동결 `allItemsCompleted` 와 같은 구조로 1건 더할 수 있으나 계산 경로가 위 단위 테스트와 같아 필수는 아니다.

## S7-8. 추가한 테스트 (새 파일 2개, 6건, 모두 GREEN, 현재 untracked)

| 파일 | 건수 | 내용 |
|---|---|---|
| `server/src/test/java/com/npjourney/journey/replan/ReplanAllCategoriesFrozenRealEngineTest.java` | 2 | S7-7 |
| `server/src/test/java/com/npjourney/journey/replan/ReplanPlannerMissingInfoTest.java` | 4 | K6 부분 NULL 변형 3(출발지·귀가 도착·항목 도착/출발), K7 연결 구간 누락 1 |

기존 테스트·`src/main` 은 수정하지 않았다. 오케스트레이터가 커밋에 포함해야 한다.

## S7-9. 결론

```
[QA Verdict] PASS
- 테스트: 3474/3474 (실패 0, 오류 0, 스킵 0, 비활성화 0) — HEAD 그대로 3468/3468
- 커버리지: 전체 LINE 99.1% / BRANCH 95.9% (≥ 80%, jacocoTestCoverageVerification 통과)
  journey/replan 100/98.2, pipeline/engine 98.9/99.1, journey/service 99.2/91.1, journey/edit 99.0/93.8 (journey/dto 는 제외 패턴)
- AC: 113개 중 대응 테스트 없는 필수 AC 0건
- 기존 테스트 수정: M 1건(ConditionStructureRulesTest AC-M5, 승인된 의도적 변경)
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/replan.tdd.md
```
