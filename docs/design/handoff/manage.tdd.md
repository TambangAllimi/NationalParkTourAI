# TDD Evidence: manage — S3 RED 1차 (R1: 진행중 제한 L · 종료 이벤트 E · PENDING 정리 S · 앵커 A)

- **작성:** QA (RED 모드, R1) / **BASE:** `154a684` + S2 뼈대(프로덕션 계약 타입만, 새 로직은 UnsupportedOperationException 또는 no-op) / **대상 Handoff:** `docs/design/handoff/manage.handoff.md` 5.1·5.2·5.4·5.5, 6장
- **범위:** L·E·S·A 인수 조건. 프로필 승격(P), 권한 표(W), 시각·회귀(T)·구조(D)의 나머지는 **R2**.
- **프로덕션 코드(`src/main`)·Handoff·ADR 수정 없음, 커밋 없음.** 기존 테스트 수정은 승인된 2건뿐(2절).

## 1. 실행 결과 요약

```
cd server
./gradlew test --tests "com.npjourney.journey.*"        # 신규 RED 때문에 task 는 FAIL 이 정상. 결과 XML 로 분류
```

| 항목 | 값 |
|---|---|
| `com.npjourney.journey.*` 에서 실행된 테스트 | 1785건 (기존 1673건 + 신규 112건) |
| **기존 1673건** (승인된 수정 2건 포함, 73개 클래스) | **전부 통과 — 실패·오류·건너뜀 0건** |
| 신규 112건 중 RED | **68건** (단언 불일치 41 + `UnsupportedOperationException` 27) |
| 신규 112건 중 GREEN | 44건 (현재 동작을 고정하는 회귀 보호막, 6절) |
| **무효 RED** (컴파일·의존성·픽스처·설정 오류) | **0건** |

RED 분류 기준(`build/test-results/test/*.xml`): `UnsupportedOperationException` = S2 뼈대의 미구현 본문(`JourneyLifecycleRecords.journeyCompleted`, `StalePendingReasonSweeper.sweep`, `JourneyService.findStalePendingReasons`)이 직접 터지거나 그 예외가 `assertThatCode(...).doesNotThrowAnyException()` 에 걸린 것. 단언 불일치 = 기대 값과 현재 동작이 다름(응답 200 vs 409, 이벤트 행 0개 vs 1개, `lockByUserId`/`existsBy…` 미호출, 도착 시각 10:35 vs 11:10 등).

## 2. 기존 테스트 변경 2건 (승인 완료)

둘 다 "한 사용자가 이미 진행중인 상태에서 다른 Journey 를 API 로 시작"하던 케이스라 새 규칙(진행중 1개)과 충돌하는 **의도된 변경**이다. 변경 후 두 테스트는 **현재 코드(changeStatus 불변)에서 GREEN**을 확인했고(위 1785건 실행에 포함), 구현 후에도 통과해야 한다.

### 2.1 `JourneyListIntegrationTest#statusChangeMovesJourneyBetweenTabs` (AC-JR-L8)

```diff
+		ApiJson.successData(patchStatusTo(token, s.inProgress().toString(), "COMPLETED"), 200);
 		ApiJson.successData(patchStatusTo(token, target, "IN_PROGRESS"), 200);
 
 		JsonNode planning = ApiJson.successData(listJourneys(token, null, "PLANNING"), 200);
 		JsonNode inProgress = ApiJson.successData(listJourneys(token, null, "IN_PROGRESS"), 200);
+		JsonNode completed = ApiJson.successData(listJourneys(token, null, "COMPLETED"), 200);
 		assertThat(idsOf(planning)).doesNotContain(target);
-		assertThat(idsOf(inProgress)).containsExactly(target, s.inProgress().toString());
+		assertThat(idsOf(inProgress)).containsExactly(target);
+		assertThat(idsOf(completed)).containsExactly(s.inProgress().toString());
```

이유: 시작 전에 `s.inProgress()` 를 API 로 종료하지 않으면 새 규칙으로 409. 의도("PLANNING 탭에서 사라지고 IN_PROGRESS 탭 맨 앞에 나온다")는 유지되고(이제 IN_PROGRESS 탭에는 대상 하나뿐), 종료한 Journey 가 COMPLETED 탭으로 간다는 단언이 더해진다.

### 2.2 `JourneyReadIntegrationTest#actualResponsesMatchContractShapes` (AC-JR-C4)

```diff
-		fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(JourneyDbFixtures.STATUS_IN_PROGRESS), 5);
+		fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(JourneyDbFixtures.STATUS_PLANNING), 5);
 		fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withStatus(JourneyDbFixtures.STATUS_COMPLETED), 4);
 
 		JsonNode detail = ApiJson.successData(getJourney(owner.token(), created.journeyId()), 200);
-		JsonNode list = ApiJson.successData(listJourneys(owner.token(), null, null), 200);
 		JsonNode status = ApiJson.successData(patchStatusTo(owner.token(), created.journeyId(), "IN_PROGRESS"), 200);
 		JsonNode memo = ApiJson.successData(putMemoText(owner.token(), created.journeyId(), "계약 확인"), 200);
+		JsonNode list = ApiJson.successData(listJourneys(owner.token(), null, null), 200);
```

방식: 방해되는 JDBC 진행중 픽스처를 **계획중으로 바꾸고**, **목록 호출을 시작 전이 뒤로 옮겨** 목록에 진행중 항목이 여전히 나오게 했다(그 항목은 이제 API 로 시작한 `created`). 이유: `assertSameShape` 는 배열 **길이**까지 계약 예시(3개)와 비교하므로 사용자의 Journey 를 3개로 유지해야 하고, 목록은 계약 예시처럼 3가지 상태가 모두 보여야 의미가 있다.

**수정 전/후 이 테스트가 단언하는 상태별 응답 모양 비교** (`ContractAssertions.assertSameShape` 는 객체 키 집합·배열 길이를 비교한다):

| 응답(계약 파일) | 단언 | 수정 전 | 수정 후 |
|---|---|---|---|
| `GET /journeys/{id}` (`journey.get.json`) | 키 집합 일치 | `created` = PLANNING | 같음 (`created` = PLANNING, 시작 전 호출) |
| `GET /journeys` (`journey.list.json`) | 6키 요약 × **3개** | PLANNING(`created`) · **IN_PROGRESS(JDBC, 5항목)** · COMPLETED(JDBC, 4항목) | **IN_PROGRESS(`created`, API 로 시작)** · PLANNING(JDBC, 5항목) · COMPLETED(JDBC, 4항목) — 상태 3종·개수 3 동일 |
| `PATCH …/status` → IN_PROGRESS (`journey.status.json`) | 요약 6키 | `created` PLANNING→IN_PROGRESS 200 | 같음 (진행중이 없으므로 200) |
| `PUT …/memo` (`journey.memo.json` + `journey.create.json`) | 17키 | PATCH 뒤라서 IN_PROGRESS 상태의 `created` | 같음 |

IN_PROGRESS 응답 모양은 **PATCH 응답과 목록의 진행중 항목 양쪽에서 그대로 검증**된다. 차이는 목록의 진행중 항목이 JDBC 픽스처에서 API 로 시작한 `created` 로 바뀐 것뿐이며, 모양(키 집합)은 같다.

## 3. 기존 edit·replan 테스트 GREEN 기록 (AC-MG-A8 전반부)

```
./gradlew test --tests "com.npjourney.journey.edit.*" --tests "*Replan*"
```

- **신규 테스트를 추가하기 전(BASE + S2 뼈대) 기록:** 28개 클래스 / **541건 통과 / 실패 0 / 건너뜀 0** (BUILD SUCCESSFUL).
- 이 기록은 `EditPlanner` 구현 변경(F1·F2) 전의 기준선이다. **S7 에서 같은 명령을 다시 돌려 수정 없이 통과**함을 확인한다(AC-MG-A8). 주의: 이제 `com.npjourney.journey.edit.*` 필터에는 신규 `EditPlannerAnchorTest` 도 들어간다(구현 후 GREEN 이어야 하는 신규 테스트). 기존 클래스만 따로 보려면 `--tests "com.npjourney.journey.edit.Edit{OperationApplier,OperationValidator,Planner}Test"` 처럼 클래스를 지정한다.
- 이후 `com.npjourney.journey.*` 전체 실행(1절)에서도 `edit`·`replan`·`integration` 의 기존 `Replan*`·`Edit*` 클래스는 모두 통과했다.

## 4. 새/수정 테스트 파일

| 구분 | 파일 (`server/src/test/java/com/npjourney/journey/…`) | 건수 | 종류 |
|---|---|---|---|
| 수정 | `integration/JourneyListIntegrationTest.java` | (기존 1건 수정) | 통합 |
| 수정 | `integration/JourneyReadIntegrationTest.java` | (기존 1건 수정) | 통합 |
| 신규 지원 | `integration/ManageIntegrationSupport.java` | - | `ReplanIntegrationSupport` 상속: Journey 직접 삽입(`insertJourney`), 종료 이벤트 조회, 사용자 행 `FOR UPDATE` 잠금(`lockUserRow`), 블록 확인(`assertBlocked`). 한 Spring 컨텍스트 공유 |
| 신규 | `integration/JourneyStartLimitIntegrationTest.java` | 19 | 통합 (L1·L2·L3·L7·L8·L9) |
| 신규 | `integration/JourneyStartConcurrencyIntegrationTest.java` | 7 | 통합 (L4·L5·L6·E10, 2스레드 20라운드 + 락 대기 결정론) |
| 신규 | `integration/JourneyCompletedEventIntegrationTest.java` | 10 | 통합 (E1~E4·E6·E7, T1 전이 부분) |
| 신규 | `integration/JourneyCompletedRollbackIntegrationTest.java` | 2 | 통합 (E5, BEFORE_COMMIT 실패 주입 + `@MockitoBean ProfilePromotionService`) |
| 신규 | `integration/StalePendingSweepIntegrationTest.java` | 9 | 통합 (S1~S5·S9, `Clock.fixed` 로 `sweep()` 직접 호출) |
| 신규 | `integration/StalePendingSweepStartupIntegrationTest.java` | 3 | 통합 (S6·S8, `@MockitoSpyBean` + `ApplicationReadyEvent` 발행) |
| 신규 | `integration/EditAnchorAfterReplanIntegrationTest.java` | 4 | 통합 (A1·A6·T2, 실제 재계획 확정 → EDT-02) |
| 신규 | `integration/ManageRegressionIntegrationTest.java` | 5 | 통합 (L11, E3 의 편집·재계획·완료 토글) |
| 신규 | `service/JourneyStatusLifecycleServiceTest.java` | 19 | 단위 (L1·L8·L10·E9, Mockito) |
| 신규 | `service/JourneyLifecycleRecordsTest.java` | 8 | 단위 (E8, 패키지 가시성) |
| 신규 | `recovery/StalePendingReasonSweeperTest.java` | 13 | 단위 (S1·S6~S10, `Clock.fixed`) |
| 신규 | `recovery/RecoveryDependencyRulesTest.java` | 2 | 구조 (S11, 소스 스캔) |
| 신규 | `edit/EditPlannerAnchorTest.java` | 11 | 단위 (A1~A5·A7·A8, Spring 없음) |

기존 `EditFixtures`·`ScriptableTravelTimeService`·`ScriptablePlaceResolver`·`JourneyDbFixtures`·`JourneyIntegrationSupport`·`ReplanIntegrationSupport`·`LogCapture`·`ApiJson` 를 수정 없이 재사용했다.

## 5. AC → 테스트 매핑

표기: 상태 R = RED(현재 실패), G = GREEN(현재 통과하는 회귀 보호막), `JSL`=JourneyStartLimitIntegrationTest, `JSC`=JourneyStartConcurrencyIntegrationTest, `JCE`=JourneyCompletedEventIntegrationTest, `JCR`=JourneyCompletedRollbackIntegrationTest, `SPS`=StalePendingSweepIntegrationTest, `SSU`=StalePendingSweepStartupIntegrationTest, `SW`=StalePendingReasonSweeperTest, `RDR`=RecoveryDependencyRulesTest, `JSS`=JourneyStatusLifecycleServiceTest, `JLR`=JourneyLifecycleRecordsTest, `EPA`=EditPlannerAnchorTest, `EAR`=EditAnchorAfterReplanIntegrationTest, `MRI`=ManageRegressionIntegrationTest.

| AC | 테스트 (클래스#메서드) | 상태 |
|---|---|---|
| L1 | JSL#secondStartIsRejectedWhileAnotherIsInProgress; JSS#startIsRejectedWhenAnotherJourneyIsInProgress | R |
| L2 | JSL#finishingTheRunningJourneyReleasesTheLimit, #sequentialStartCompleteStartThroughApiOnly | R (첫 409 단계) |
| L3 | JSL#otherUsersInProgressDoesNotMatter, #otherUsersRunningJourneyDoesNotBlockMyStart | R (자기 진행중 때문에 막히는 단계) |
| L4 | JSC#exactlyOneOfTwoConcurrentStartsWins (20라운드, 라운드마다 새 사용자) | R (라운드 1 에서 [200, 200]) |
| L5 | JSC#startBlocksOnTheUserRowAndChecksAfterAcquiringTheLock, #blockedStartProceedsWhenTheLockIsReleased | R (블록 단언) |
| L6 | JSC#sameJourneyStartedTwiceGivesOneSuccessAndOneDefaultConflict (락 결정론), #sameJourneyRaceHasExactlyOneWinner (20라운드) | R |
| L7 | JSL#existingMultipleInProgressDataIsLeftAloneAndStillBlocksStarts | R (남은 진행중 때문에 409 단계) |
| L8 | JSL#existingViolationsKeepTheDefaultMessage ×7, #restartingTheRunningJourneyItselfIsADefaultMessageConflict; JSS#existingViolationsKeepTheDefaultMessageAndNeverCheckTheLimit ×7 | G (기존 규칙 유지 고정) |
| L9 | JSL#unauthorizedComesFirst, #badRequestComesBeforeTheLimit, #notFoundComesBeforeTheLimit, #forbiddenComesBeforeTheLimitEvenWhenRequesterIsRunning, #ownerlessJourneyIsForbiddenEvenWhenRequesterIsRunning | G |
| L10 | JSS#startCallsFollowTheContractOrder, #emptyLockResultDoesNotChangeTheOutcome, #notFoundLocksFirstThenStopsBeforeTheLimitCheck, #forbiddenLocksTokenUserThenStops (R); #ownerlessJourneyIsForbiddenBeforeTheLimitCheck, #completionDoesNotCheckTheLimit (G) | R / G |
| L11 | MRI#listShowsBothRunningJourneys, #memoWorksOnBothRunningJourneys, #editAndItemToggleWorkWithTwoRunningJourneys, #replanWorksWithTwoRunningJourneys, #liveWorksForBothRunningJourneys | G (구현 후에도 유지) |
| E1 | JCE#completingWritesExactlyOneEvent | R |
| E2 | JCE#countsFollowCompletedItems, #journeyWithoutItemsIsZeroOverZero, #uncompletedItemsAreNotCounted | R |
| E3 | JCE#nonCompletingOperationsWriteNoCompletedEvent; MRI#editAndItemToggleWorkWithTwoRunningJourneys, #replanWorksWithTwoRunningJourneys; JSS#startSucceedsWithoutEventWhenNothingElseIsRunning (R, 호출 순서 쪽) | G (+R) |
| E4 | JCE#completingAgainConflictsWithoutAnotherEvent (R), #skippingStartConflictsWithoutEvent (G) | R / G |
| E5 | JCR#failedCommitLeavesNeitherStatusChangeNorEventRow (R: 500 기대, 현재 200), #startTransitionDoesNotPublishTheCompletedEvent (G) | R / G |
| E6 | JCE#journeyWithoutSessionWritesNullSessionColumn | R |
| E7 | JCE#strangerCannotCompleteAndPayloadHasNoIdentifiers | R (payload 확인 단계) |
| E8 | JLR#fillsColumnsFromArguments, #payloadStringIsExact, #allowsNullSessionId, #countsAreWrittenAsPlainNumbers ×4, #payloadHasNoUserOrSessionIdentifiers | R (UOE "S4") |
| E9 | JSS#completionSavesTheEventRowThenPublishesTheEvent, #savedRowCarriesColumnsAndItemCounts, #emptyJourneyAndMissingSessionAreHandled, #noCompletedItemsIsZeroOverTotal; 시작·실패 전이의 0회는 JSS#startSucceedsWithoutEventWhenNothingElseIsRunning, #existingViolations…×7 | R / G |
| E10 | JSC#doubleCompleteWritesExactlyOneEvent (락 결정론), #doubleCompleteRaceWritesExactlyOneEvent (20라운드) | R |
| S1 | SPS#stalePendingBecomesFailedWithOneEvent, #severalStaleJourneysAreAllSwept; SW#failsEveryStaleJourneyOnceWithTheStalePendingCause, #nothingToSweepReturnsZero | R (UOE) |
| S2 | SPS#recentPendingIsLeftAlone, #boundaryIsExclusive | R (UOE) |
| S3 | SPS#oldDoneAndFailedAreUntouched | R (UOE) |
| S4 | SPS#itemReasonsAreNotTouched | R (UOE) |
| S5 | SPS#editedStalePendingIsAlsoSwept (R), #failReasonsGuardIsUnchanged (G, `failReasons` 가드 유지) | R / G |
| S6 | SSU#applicationReadyEventRunsSweepExactlyOnce (R), #otherEventsDoNotTriggerTheSweep (G); SW#applicationReadyRunsSweepOnce (R), #listenerIsAPlainEventListenerOnApplicationReady (G) | R / G |
| S7 | SW#oneFailureDoesNotStopTheOthers, #lookupFailureDoesNotBlockStartup | R (UOE) |
| S8 | SW#cutoffIsFiveMinutesBeforeTheClock, #cutoffFollowsTheInjectedClock (R); SSU#contextHasASingleClockBean (G) | R / G |
| S9 | SPS#ownerlessAndSessionlessStaleJourneyIsSwept (R); SW#passesNullOwnerAndSessionThrough (R) | R (UOE) |
| S10 | SW#logsPerJourneyWarnAndSummaryInfo, #logsSummaryEvenWhenNothingWasSwept, #failureLogsHaveNoMessageOrIdentifiers, #successLogsHaveNoIdentifiers | R (UOE) |
| S11 | RDR#noPersistenceOrPipelineImports, #noOwnTransactionAndNoStepERunnerReference | G |
| S12 | 기존 `JourneyReadServiceTest` 의 `@EnumSource(ReasonFailureCause.class)` 파라미터화 테스트가 `STALE_PENDING` 을 이미 포함해 통과(신규 테스트 없음). S1 통합 테스트가 payload `{journeyId, cause=STALE_PENDING}` 도 확인 | G (기존) |
| A1 | EPA#replacingTheFirstReassignedItemKeepsTheStoredArrival, #removingTheFirstReassignedItemKeepsTheStoredArrivalMinusOldTravelPlusNewTravel, #addingRightAfterTheAnchorKeepsTheStoredArrival; EAR#replacingTheFirstReplannedItemKeepsTheWaitUntilTheCurrentTime, #removingTheFirstReplannedItemDoesNotPullTheNextItemBeforeTheCurrentTime | R |
| A2 | EPA#restBetweenReassignedItemsIsFifteenAndTheBoundaryWaitIsKept, #addingAfterTheLastItemUsesRestFifteenNotTheBoundaryGap, #replacingInTheThreeItemJourneyKeepsLaterRestAtFifteen | R |
| A3 | EPA#consistentScheduleKeepsTheStoredDepartureAsAnchor (+ 기존 `EditPlannerTest` 전체) | G |
| A4 | EPA#waitShorterThanRestLeavesTheAnchorUntouched | G |
| A5 | EPA#onlyTheBoundaryPairLeftFallsBackToTheFirstPairRule | G |
| A6 | EAR#firstItemEditAfterFullReplanKeepsUsingTheOriginAnchor | G |
| A7 | EPA#waitInsideTheReassignedRangeIsNormalizedToRest | G |
| A8 | EPA#plannerDoesNotUseTheServerClock (G); 기존 edit·replan 테스트 무수정 통과는 3절 | G |
| T1 (전이 부분) | JCE#timestampsStayInKoreanOffsetAfterTransitions | G |
| T2 | EAR#everyTimestampStaysInKoreanOffset | G |

## 6. RED 증거

### 6.1 클래스별 집계 (신규 112건)

| 클래스 | 전체 | RED | 실패 사유 분류 |
|---|---|---|---|
| JourneyStartLimitIntegrationTest | 19 | 6 | 단언 불일치 6 — 기대 409(신규 메시지), 실제 200 (L1·L2×2·L3×2·L7) |
| JourneyStartConcurrencyIntegrationTest | 7 | 7 | 단언 불일치 7 — 라운드 1 상태코드 [200, 200] (L4·L6 경쟁·E10 경쟁), "Expecting code to raise a throwable" = 사용자 행 잠금에도 블록되지 않음 (L5×2·L6·E10 결정론) |
| JourneyCompletedEventIntegrationTest | 10 | 7 | 단언 불일치 7 — `journey_completed` 행 기대 1, 실제 0 (E1·E2×3·E4 재종료·E6·E7) |
| JourneyCompletedRollbackIntegrationTest | 2 | 1 | 단언 불일치 1 — 커밋 실패 주입 기대 500, 실제 200 (종료 이벤트가 발행되지 않아 BEFORE_COMMIT 리스너가 불리지 않음) |
| StalePendingSweepIntegrationTest | 9 | 8 | `UnsupportedOperationException: not implemented` 8 (`sweep()` 뼈대) |
| StalePendingSweepStartupIntegrationTest | 3 | 1 | 단언 불일치 1 — `WantedButNotInvoked: sweep()` (`onApplicationReady` 가 no-op) |
| StalePendingReasonSweeperTest | 13 | 12 | `UnsupportedOperationException` 11 (S7 두 건은 `doesNotThrowAnyException` 단언이 UOE 를 잡음 포함), 단언 불일치 1 — `WantedButNotInvoked: sweep()` |
| JourneyLifecycleRecordsTest | 8 | 8 | `UnsupportedOperationException: S4` 8 |
| JourneyStatusLifecycleServiceTest | 19 | 10 | 단언 불일치 10 — `WantedButNotInvoked: lockByUserId`/`existsBy…`/`eventLogRepository.save`, 제한 미적용(L1) |
| EditPlannerAnchorTest | 11 | 6 | 단언 불일치 6 — 도착 10:35 (기대 11:10), 10:29 (기대 11:04), 휴식 50 (기대 15), 경계 쌍 15 (기대 50) |
| EditAnchorAfterReplanIntegrationTest | 4 | 2 | 단언 불일치 2 — 11:04 (기대 11:19, 현재 시각 11:10 이전), 11:02 (< 11:10) |
| ManageRegressionIntegrationTest | 5 | 0 | G |
| RecoveryDependencyRulesTest | 2 | 0 | G |
| **합계** | **112** | **68** | **단언 불일치 41 + UnsupportedOperationException 27, 기타 0** |

### 6.2 무효 RED 0건 확인

실패한 68건 모두 실패 메시지를 직접 읽어 단언 불일치 또는 S2 뼈대의 `UnsupportedOperationException` 임을 확인했다. 컴파일 오류·의존성·Testcontainers·픽스처 삽입 오류·Spring 컨텍스트 기동 실패로 인한 실패는 없다(통합 클래스의 GREEN 보호막이 같은 컨텍스트·픽스처로 통과하는 것이 그 증거).

### 6.3 결정론/확률성

- **결정론 RED:** L5·L6·E10 의 "사용자 행 잠금 동안 블록" 테스트(별도 커넥션 `FOR UPDATE`) — 잠금이 없으면 요청이 바로 끝나 항상 실패한다.
- **확률적으로 RED 인 경쟁 테스트:** L4·L6·E10 의 2스레드 래치 20라운드. 현재 코드에서 라운드 1 에서 바로 [200, 200] 이 나왔지만 경쟁이라 100% 보장은 아니다. 구현 후 이 테스트들이 안정적으로 통과해야 하며, 결정론 테스트가 락 순서를 보증한다.
- **뮤테이션 점검(6.3 Handoff):** 구현 후 S7 에서 `lockByUserId` 호출을 한 번 제거해 JSC 클래스가 실패하는지 확인하고 되돌린다(결과는 S7 검증 단계에서 이 문서에 추가).

## 7. 계약 상 문제·유의 사항

1. **AC-MG-A1 수치 예의 "수정 전 10:35" 는 Handoff 의 3개 일정(동결 1)에서는 재현되지 않는다.** 동결 1 + 저장 3개에서는 첫 쌍 (f, r1) 이 경계 쌍이라 수정 전 `restMinOf` 가 50 을 돌려주고, REPLACE r1 의 새 첫 도착은 10:00 + 50 + 20 = **11:10**(우연히 정답)이다. 같은 일정에서 틀리는 것은 **이후 쌍의 휴식 50 (AC-MG-A2)** 이다. 10:35 재현에는 첫 쌍이 일관된 휴식 15 인 일정(동결 2: 앞 항목 f0 추가)이 필요해 `EditPlannerAnchorTest` 는 4개 일정(f0·f·r1·r2, 동결 2)으로 A1 을 재현하고, 3개 일정 정확 수치 예는 A2 와 "A1 첫 도착 11:10 + 뒤 쌍 휴식 15" 로 검증한다. Handoff 5.5 의 A1 문구 정정을 권한다(구현 계약 F1·F2 는 영향 없음).
2. **AC-MG-A1 통합 "현재 시각보다 이르지 않다" 는 일반 보장이 아니다.** 재계획 확정이 경계 이동값을 `min(leg(f→r1), 간격)` 으로 클램프하므로, 현재 위치가 동결 항목에서 멀어 클램프가 걸리면 대기 W=0 이라 보정이 없고 편집 뒤 도착이 현재 시각 이전일 수 있다(수정 전후 동일). 통합 테스트는 현재 위치를 동결 항목 좌표로 두어 W=15 가 생기는 시나리오로 한정했고, 단언은 `저장된 첫 새 항목 도착 − 경계 이동 + 새 이동`(F1 식)과 `≥ 현재 시각` 두 가지다. 한계 7.4 #1 에 "클램프로 W=0 이면 보정 없음" 을 한 줄 더하는 것을 권한다.
3. **AC-MG-S1 "처리(FAILED 로 바꾼) 건수":** 한 건이 실패하면 그 건은 제외한 값(3건 중 1건 실패 → 2)으로 해석해 `SW#oneFailureDoesNotStopTheOthers` 가 단언한다. 시도 건수를 세는 구현이면 이 단언이 깨지므로 S4 에서 해석을 맞춰야 한다.
4. **AC-MG-L6·E10 통합은 두 형태로 썼다:** 락 대기 결정론(RED 보장)과 래치 경쟁 20라운드(구현 후 안정성). 락 보유 중 요청 2건이 모두 블록돼야 하므로 구현이 요청 진입 시 사용자 행 잠금을 먼저 잡아야 통과한다(Handoff 3.2 호출 순서와 같다).
5. **기동 시 정리의 테스트 컨텍스트 부작용(관찰):** S4 구현 후에는 모든 `@SpringBootTest` 컨텍스트가 기동할 때 시스템 `Clock` 으로 실제 `sweep()` 을 한 번 돌려, 공유 Testcontainers DB 에 앞선 테스트 클래스가 남긴 오래된 PENDING 행을 FAILED 로 바꾼다. 클래스는 순차 실행되고 각 테스트가 자기 행만 단언하므로 기존 테스트에는 영향이 없을 것으로 본다(S7 전체 실행에서 확인). 새 정리 테스트(`StalePendingSweepIntegrationTest`)는 `Clock.fixed(2025-06-01)` 를 써서 다른 테스트의 행(2026년 이후)을 건드리지 않는다.
6. 테스트 불가능한 AC 는 없다. T1 의 "승격 후" 부분, T3·T4, P·W·D 는 R2 범위다. `JourneyListIntegrationTest` 의 `@DisplayName` 문구("IN_PROGRESS 목록 맨 앞")는 변경 줄을 최소로 하려고 그대로 두었다.

## 8. 구현(S4)에 전달할 동작 요약

- `changeStatus`: 모든 호출 시작에서 `lockByUserId(토큰 사용자)` → 로드(404→403) → 시작 전이면 `existsBy…`(있으면 신규 메시지 409) → `journey.changeStatus` → 종료면 `eventLogRepository.save(journeyCompleted(…))` → `publishEvent(JourneyCompletedEvent)`. 커밋 실패 시 행·승격 없음.
- `JourneyLifecycleRecords.journeyCompleted`: payload 정확히 `{"journeyId":"…","completedItemCount":n,"totalItemCount":m}`.
- `findStalePendingReasons(cutoff)` + `StalePendingReasonSweeper.sweep()`: `Clock` 기준 `now − 5분`, 건별 `failEditedReasons(…, STALE_PENDING)` try/catch, 요약 INFO(0건도), `onApplicationReady()` → `sweep()` 1회, 예외 없음.
- `EditPlanner`: F1(초과 간격 보존)·F2(`restMinOf` 경계 쌍 제외, 건너뛴 뒤 쌍이 없으면 기존 규칙).

## 9. R2 로 넘긴 AC

P1~P23(프로필 승격 정책·`applyPromotion`·서비스·prefill), W1~W9(권한 표), T1(승격 후)·T3·T4, D1~D5 (구조), 그리고 구현 후 `lockByUserId` 뮤테이션 점검 결과.


---

# TDD Evidence: manage — S3 RED 2차 (R2: 프로필 승격 P · 전 API 권한 표 W · 시각 T · 구조 D)

- **작성:** QA (RED 모드, R2) / **BASE:** `154a684` + S2 뼈대 + R1 / **대상 Handoff:** `docs/design/handoff/manage.handoff.md` 5.3(P)·5.6(W)·5.7(T, D)·3.4·6.5·부록 B
- **범위:** R1 이월분(위 9절) 전부 — P1~P23, W1~W9, T1(승격 후)·T3·T4, D1~D5. L·E·S·A 는 건드리지 않았다.
- **프로덕션 코드(`src/main`)·Handoff·ADR 수정 없음, 커밋 없음. 기존 테스트 수정 없음**(R1 에서 승인된 2건 외 변경 0건 — `git status` 의 `M` 테스트 파일은 그 2건뿐).

## 10. R2 실행 결과 요약

```
cd server
./gradlew test --tests "<새 테스트 클래스들>" ...     # 신규 RED 때문에 task 는 FAIL 이 정상. 결과 XML 로 분류
./gradlew test                                        # 전체 회귀 확인
```

| 항목 | 값 |
|---|---|
| R2 신규 테스트 | **411건 / 13개 클래스** (지원 클래스 2개: `ProfilePromotionIntegrationSupport`, `PermissionScenarioSupport`. 표·가드 보조 클래스 2개: `EndpointPermissionTable`, `EndpointGuard`) |
| 그 중 RED | **97건** (`UnsupportedOperationException` 73 = S2 뼈대, 단언 불일치 23, `WantedButNotInvoked` 1) |
| 그 중 GREEN 보호막 | 314건 (권한 표 275 + 구조 25 + 현재 동작·계약 고정 14) |
| **무효 RED** (컴파일·의존성·픽스처·설정 오류) | **0건** |
| 전체 실행 `./gradlew test` | 3998건 중 실패 165건 = **R1 RED 68 + R2 RED 97**, 신규 클래스 20개 밖의 실패 **0건**, 건너뜀 0건 |
| 기존 테스트 | 신규 클래스를 뺀 3475건 전부 통과(`user.*`·`auth.*`·`common.*`·`session.*`·기존 DependencyRules 6종 포함) |

(전체 3998 = 신규 523(R1 112 + R2 411) + 기존 3475. Handoff 의 기준선 "3474" 와 1건 차이는 기준선 집계 이후 합류분으로 추정하며 원인은 확인하지 않았다.)

## 11. 새 테스트 파일 (`server/src/test/java/com/npjourney/…`)

| 구분 | 파일 | 건수 | 종류 |
|---|---|---|---|
| 신규 | `user/policy/ProfilePromotionPolicyTest.java` | 43 | 단위(순수) — P1~P8 |
| 신규 | `user/policy/PromotionPolicyStructureTest.java` | 4 | 구조 — P9 |
| 신규 | `user/entity/UserProfilePromotionTest.java` | 18 | 단위(엔티티 도메인 메서드) — P10~P12 |
| 신규 | `journey/service/ProfilePromotionServiceTest.java` | 10 | 단위(Mockito) — P22 |
| 신규 | `journey/event/JourneyCompletedListenerTest.java` | 11 | 단위(Mockito) — P21, P18 단위 부분 |
| 신규 지원 | `journey/integration/ProfilePromotionIntegrationSupport.java` | - | `ManageIntegrationSupport` 상속: 세션(travel_style·transport) 삽입, 종료 Journey 삽입, API 종료, `user_profile` 읽기, USR-02/03/04 호출 |
| 신규 | `journey/integration/ProfilePromotionIntegrationTest.java` | 13 | 통합 — P13~P17·P20·P23, T1(승격 후), T3 |
| 신규 | `journey/integration/ProfilePromotionServiceIntegrationTest.java` | 7 | 통합(서비스 직접 호출) — P16·P19·P22 DB 부분 |
| 신규 | `journey/integration/ProfilePromotionFailureIntegrationTest.java` | 4 | 통합(`@MockitoBean ProfilePromotionService`) — P18, P21 |
| 신규 | `journey/integration/ProfilePromotionRollbackIntegrationTest.java` | 2 | 통합(`@MockitoSpyBean UserProfileRepository` 저장 실패 주입) — P19 |
| 신규 | `journey/integration/SessionLocalTimeIntegrationTest.java` | 3 | 통합 — T4 |
| 신규 | `journey/ManageStructureRulesTest.java` | 21 | 구조 — D2~D5 |
| 신규 지원 | `journey/integration/PermissionScenarioSupport.java` | - | `ManageIntegrationSupport` 상속. 패키지 비공개 픽스처(`SessionRow.full()` 등)를 감싸 `World`(소유자·타인(게스트/회원)·유령 토큰·세션·Journey·항목·남의 Journey/항목)로 내보낸다. 기존 클래스 수정 없음 |
| 신규 | `common/security/EndpointPermissionTable.java` | - | **권한 표 단일 출처**: 23행(공개 3 + 보호 20), 행마다 무토큰/위조/타인/대상 없음/항목 없음/본인 정상 기대와 요청 팩토리 |
| 신규 | `common/security/EndpointGuard.java` | - | `RequestMappingHandlerMapping` 열거(`com.npjourney..controller` 만) + 양방향 비교 |
| 신규 | `common/security/EndpointPermissionTableTest.java` | 100 | 단위 — W8 표 무결성, W1 가드 비교 로직(행 23개 각각 제거 시 검출) |
| 신규 | `common/security/EndpointPermissionIntegrationTest.java` | 175 | 통합 — W1~W7 |

기존 `EditFixtures`·`JourneyDbFixtures`·`ManageIntegrationSupport`·`ReplanIntegrationSupport`·`LogCapture`·`ApiJson`·`ContractAssertions`·`SessionFixtures`·`JwtTestSupport` 를 수정 없이 재사용했다. 권한 표 테스트의 공용 빌더는 `journey.integration.PermissionScenarioSupport` 에 두었다(패키지 비공개 멤버 접근 때문이며, 기존 클래스는 이동·수정하지 않고 위임만 한다).

## 12. AC → 테스트 매핑 (R2)

표기: R = RED(현재 실패), G = GREEN 보호막. `PPT`=ProfilePromotionPolicyTest, `UPT`=UserProfilePromotionTest, `PST`=ProfilePromotionServiceTest, `JCL`=JourneyCompletedListenerTest, `PPI`=ProfilePromotionIntegrationTest, `PSI`=ProfilePromotionServiceIntegrationTest, `PFI`=ProfilePromotionFailureIntegrationTest, `PRI`=ProfilePromotionRollbackIntegrationTest, `SLT`=SessionLocalTimeIntegrationTest, `MSR`=ManageStructureRulesTest, `EPT`=EndpointPermissionTableTest, `EPI`=EndpointPermissionIntegrationTest.

| AC | 테스트 (클래스#메서드) | 상태 |
|---|---|---|
| P1 | PPT#belowThresholdPromotesNothing | R |
| P2 | PPT#thresholdConstantIsThree (G); #reachingTheThresholdPromotesBoth, #boundaryAtThree×4 (R) | G / R |
| P3 | PPT#repeatedTagInOneJourneyCountsOnce, #threeJourneysAreNeededEvenWithRepeatedTags, #differentTagsInOneJourneyAreCountedEach | R |
| P4 | PPT#tagsAreStripped, #differentlyPaddedTagsAreTheSameTag, #blankPiecesAreIgnored×6, #nullTravelStyleIsIgnored, #tagsAreCaseSensitive | R |
| P5 | PPT#nullTransportIsNotCounted, #manyNullsDoNotReachTheThreshold | R |
| P6 | PPT#tieDoesNotPromoteTransport×3, #uniqueMaximumWins×4, #tieIsStableAcrossOrders, #maximumBelowThresholdDoesNotPromote | R |
| P7 | PPT#tagsAreOrderedByCountDescendingThenText, #equalCountsAreOrderedByStringCompareTo, #sameInputGivesEqualResults, #shuffledInputGivesEqualResults(30 시드) | R |
| P8 | PPT#nullListIsNone, #emptyListIsNone, #nullElementsAreIgnored, #onlyNullElementsIsNone, #inputIsNotModified, #resultTagsAreImmutable, #isEmptyIsFalseWhenEitherSideIsPromoted (R); #noneIsEmptyAndImmutable (G) | R / G |
| P9 | PromotionPolicyStructureTest 4건(import 금지, final·private 생성자·`decide` static, 상수 3, record 구성요소) | G |
| P10 | UPT#startsFromBlankStyle×4, #appendsMissingTagsAfterExistingOnes, #existingTagsWithPaddingAreNotDuplicated, #onlyMissingTagsAreAppendedAndExistingTextIsPreserved, #tagComparisonIsCaseSensitive, #applyingTwiceIsIdempotent, #nullOrEmptyTagsLeaveStyleUntouched | R |
| P11 | UPT#fillsEmptyMobilityPref, #doesNotOverwriteADifferentValue, #sameValueIsUnchanged, #nullArgumentLeavesMobilityUntouched | R |
| P12 | UPT#otherFieldsAreUntouched, #returnsTrueOnlyWhenSomethingChanged, #updateStillReplacesEverything (R); #hasNoPublicSetters (G) | R / G |
| P13 | PPI#thirdCompletionCreatesTheProfile, #tiedTransportPromotesOnlyTheTag, #onlyTheTransportIsPromotedWhenNoTagRepeats | R (2회 뒤 "행 없음" 단계는 통과하고 3회 단계에서 실패) |
| P14 | PPI#existingValuesAreNotOverwritten | R |
| P15 | PPI#existingTagIsNeverDuplicated; PSI#createsTheRowOnlyAtTheThresholdAndIsIdempotent; PSI#doesNotRewriteAnUpToDateProfile | R |
| P16 | PPI#onlyOwnCompletedJourneysWithASessionAreCounted (R, 중간 "승격 없음" 단계는 통과); PSI#signalQueryReturnsOnlyOwnCompletedJourneysWithASession (G, 조회 쿼리는 S2 에 이미 있음) | R / G |
| P17 | PPI#justCompletedJourneyIsIncludedInTheCount | R |
| P18 | PFI#completionSucceedsWhenPromotionThrows, #everyCompletionStaysSuccessful; JCL#promotionFailureIsSwallowedWithAWarning×3 (IllegalState·DataIntegrityViolation·NullPointer) | R |
| P19 | PRI#promotionRollbackDoesNotUndoTheCompletion, #nextCompletionRecoversAfterAFailedPromotion; PSI#promotionCommitsInItsOwnTransaction (바깥 트랜잭션 `setRollbackOnly` 에도 승격 커밋) | R |
| P20 | PPI#prefillReflectsThePromotion, #prefillChangesFromEmptyToPromoted | R |
| P21 | JCL#callsPromoteOnceWithTheOwner, #doesNotTouchTheStepERunnerOrJourneyService, #createdEventDoesNotPromote, #listensToTheCompletedEventOnly, #hasTheAutowiredThreeArgumentAndTheLegacyTwoArgumentConstructors, #staysQuietWhenNothingChanged (G); JCL#legacyTwoArgumentPathDoesNotThrow, #logsInfoOnlyWhenTheProfileChanged (R); PFI#promotionRunsOnlyAfterTheCompletionIsCommitted (R); PFI#nonCompletingOrRejectedRequestsNeverPromote (G); 롤백·시작 전이 0회는 R1 JCR(E5)·JSS(E9) | G / R |
| P22 | PST 10건(락 비면 false, 신호 조회 COMPLETED, 비어 있으면 프로필·save 0회, 생성, 기존 값 보존, 멱등, 순서, REQUIRES_NEW 어노테이션) — 어노테이션 1건 G, 9건 R; PSI#doesNotCreateARowBelowTheThreshold, #tieDoesNotPromoteTheTransport, #missingUserIsFalseWithoutWarning R | R / G |
| P23 | PPI#putReplacesPromotedValuesCompletely, #promotedProfileIsStillOwnerOnly | R |
| T1 (승격 후) | PPI#journeyTimestampsStayKoreanAfterPromotion (R: "승격이 일어났다" 단계); 전이 부분은 R1 JCE | R |
| T3 | PPI#promotedProfileUpdatedAtHasTheSameFormat (USR-03 PUT 으로 만든 프로필의 `updatedAt` 과 모양·오프셋 표기 비교) | R |
| T4 | SLT#sessionConditionKeepsTheLocalTimeJdbcType, #sessionTimesAreWallClockInTheDatabaseAndTheResponse (G); #completionAndPromotionDoNotShiftSessionTimes (R: 승격 단계) | G / R |
| W1 | EPI#tableKeysEqualTheEnumeratedControllerEndpoints, #enumerationContainsOnlyApplicationApiEndpoints; EPT#removingAnyRowIsDetected×23, #extraTableRowIsDetected, #newEndpointInCodeIsDetected, #sameLabelWithAnotherMethodIsADifferentKey, #identicalSetsHaveNoDifference | G |
| W2 | EPI#publicFlagsMatchPublicEndpoints | G |
| W3 | EPI#withoutTokenIsUnauthorized×20, #unauthorizedComesBeforeBadRequest×20, #publicEndpointsWorkWithoutToken×3, #everyPublicEndpointIsReachableWithoutToken | G |
| W4 | EPI#forgedAndExpiredTokens×23 (토큰 8종: 만료·다른 키·alg=none·HS512·sub 변조·서명 변조·깨진 형식·가짜 JWT) | G |
| W5 | EPI#otherUsersAreForbidden×19, #userIdHeaderIsIgnored×18 | G |
| W6 | EPI#missingTargetsAreNotFound×20, #notFoundComesBeforeForbidden×17, #missingItemsAreNotFound×3, #itemOfSomeoneElsesJourneyIsNotFoundAndUntouched×3, #listWithAnUnknownUserIdIsForbidden, #sessionCreationWithADeletedTokenUserIsUserNotFound | G |
| W7 | EPI#ownersGetTheNormalResponse×23 | G |
| W8 | EPT#keysAreUnique, #everyCellIsFilled×23, #errorCellsUseErrorCodeConstants×23, #publicRowsAreExactlyTheThreeAuthEntryPoints, #forgedTokenRulesForPublicRows, #requestFactoryMatchesTheKey×23, #keysFollowTheMethodAndPathFormat | G |
| W9 | 기존 `SecurityRulesIntegrationTest`·`JourneyEditSecurityIntegrationTest`·`ReplanSecurityIntegrationTest`·`SessionRefineSecurityIntegrationTest` 무수정 통과(전체 실행에 포함) | G |
| D1 | 기존 규칙 테스트 6종(`JourneyReadDependencyRulesTest` 36, `EditDependencyRulesTest` 21, `ReplanDependencyRulesTest` 20, `ConditionStructureRulesTest` 20, `PipelineDependencyRulesTest` 14, `EngineDependencyRulesTest` 21) 무수정 통과. 신규 테스트 없음 | G |
| D2 | MSR#manageControllerKeepsItsShape, #manageControllerDoesNotKnowTheNewMechanisms×6 | G |
| D3 | MSR#noPipelineImports×4 (journey/service·entity·dto·user/policy), #stalePendingDtoIsAPlainRecord, #completedEventIsASimpleRecord | G |
| D4 | MSR#serviceKeepsItsSixArgumentConstructor, #saveIsNotOverloaded, #noNewWriteTransactionMethods (쓰기 메서드 7개 고정), #changeStatusIsRequiredAndStaleLookupIsReadOnly | G |
| D5 | MSR#transactionalEventListenerFileIsUnique, #completedListenerRunsAfterCommitOnly, #asyncFileIsUnique, #eventPackageStillHasTwoFiles | G |

## 13. RED 증거

### 13.1 클래스별 집계 (R2 신규 411건)

| 클래스 | 전체 | RED | 실패 사유 분류 |
|---|---|---|---|
| ProfilePromotionPolicyTest | 43 | 41 | `UnsupportedOperationException` 40 (`decide` 뼈대), 단언 1 (`assertThatCode(…).doesNotThrowAnyException()` 이 UOE 를 잡음) |
| PromotionPolicyStructureTest | 4 | 0 | G |
| UserProfilePromotionTest | 18 | 17 | `UnsupportedOperationException` 17 (`applyPromotion` 뼈대) |
| ProfilePromotionServiceTest | 10 | 9 | `UnsupportedOperationException` 9 (`promote` 뼈대) |
| JourneyCompletedListenerTest | 11 | 5 | 단언 5 — 예외가 리스너 밖으로 새어 `doesNotThrowAnyException` 실패 4 (IllegalState·DataIntegrity·NPE·2인자 경로 NPE), INFO `applied` 로그 0건 1 |
| ProfilePromotionIntegrationTest | 13 | 13 | 단언 13 — 프로필 행/값이 없음 (`Expecting actual not to be null`, `expected "사진 위주" but was null` 등). 종료 이벤트가 아직 발행되지 않아 승격 호출이 없다 |
| ProfilePromotionServiceIntegrationTest | 7 | 6 | `UnsupportedOperationException` 6 |
| ProfilePromotionFailureIntegrationTest | 4 | 3 | 단언 2 (`journey_completed` 행 기대 1, 실제 0), `WantedButNotInvoked` 1 (`promote` 미호출) |
| ProfilePromotionRollbackIntegrationTest | 2 | 2 | 단언 2 (`journey_completed` 행 0, 프로필 미승격) |
| SessionLocalTimeIntegrationTest | 3 | 1 | 단언 1 ("승격이 일어났다" 단계) |
| ManageStructureRulesTest | 21 | 0 | G |
| EndpointPermissionTableTest | 100 | 0 | G |
| EndpointPermissionIntegrationTest | 175 | 0 | G |
| **합계** | **411** | **97** | **`UnsupportedOperationException` 73 (직접 72 + 단언에 잡힌 1) + 단언 불일치 23 + `WantedButNotInvoked` 1 = 97, 기타 0** |

실패 메시지를 모두 읽어 분류했다. 컴파일 오류·의존성 누락·Testcontainers·픽스처 삽입 오류·컨텍스트 기동 실패로 인한 실패는 없다. 같은 클래스의 GREEN 테스트가 같은 컨텍스트·픽스처로 통과하는 것이 그 증거다(예: PSI#signalQuery…, SLT 2건, PFI#nonCompleting…).

### 13.2 "중간 단계는 통과하고 결정적 단계에서 실패" 설계

P13·P16·P17 은 "기준 미만에서는 프로필이 없다"는 단계(현재도 참)와 "기준 도달에서 생긴다"는 단계(현재 거짓)를 한 테스트 안에 순서대로 넣었다. 구현이 너무 일찍(2회째, 계획중·진행중·세션 없는 Journey·다른 사용자를 세어) 승격하는 결함도 구현 후 이 테스트가 잡는다.

### 13.3 확률성

P 항목은 모두 결정론이다(동시성 없음). 순수 함수의 "입력 순서를 섞어도 같다"는 고정 시드 30개(`Random(seed)`)를 쓴다.

## 14. 권한 표 테스트 결과 (W)

### 14.1 GREEN 보호막 (결함 없음)

권한 표 275건(통합 175 + 단위 100)은 **현재 구현에서 전부 GREEN** 이다. 열거한 엔드포인트 23개(공개 3 + 보호 20)가 표(Handoff 부록 B)와 일치하고, 아래 칸이 모두 기대대로 동작했다.

| 칸 | 검증한 행 수 | 결과 |
|---|---|---|
| 무토큰 401 + `WWW-Authenticate: Bearer` + 계약 본문(`auth.error.json`) + DB 불변 | 보호 20 | G |
| 형식 오류(경로 `abc`·본문 검증 실패)여도 무토큰이면 401 | 보호 20 | G |
| 공개 3개 무토큰 정상, `PublicEndpoints.PERMIT_ALL` 8개 항목(themes·places·health 포함) 무토큰 비-401/403 | 공개 3 + PERMIT_ALL 전부 | G |
| 위조·만료 토큰 8종: 보호 20 + signup 은 401, login·guest 는 정상 | 23 | G |
| 타인 토큰(게스트·회원 모두) 403·`data=null`·본문에 소유자 userId/토큰/title/장소명/세션 id 없음·DB 불변 | 소유권 19 (signup 은 회원 토큰만) | G |
| `X-User-Id` 헤더 무시 (타인 토큰+헤더 403, 헤더만 401) | 보호 소유권 18 | G |
| 존재하지 않는 대상 404 (`USER_/SESSION_/JOURNEY_/THEME_NOT_FOUND`) + 존재→소유권 순서(타인 토큰이 없는 대상을 불러도 404) + DB 불변 | 20 / 17 | G |
| 존재하지 않는 항목, 그리고 **남의 Journey 의 항목 id 를 내 경로에 끼운 경우** `JOURNEY_ITEM_NOT_FOUND` 404, 남의 Journey 불변 | 3 + 3 | G |
| 관찰: `GET /journeys?userId=없는값` → 소유권 403, 삭제된 토큰 사용자로 SES-01 → `USER_NOT_FOUND` 404 | 2 | G |
| 본인 정상(200/201) + 성공 봉투 | 23 | G |
| 공개 플래그가 `PublicEndpoints` 와 일치 (토큰 선택/무시 구분까지) | 23 | G |

**발견된 결함: 0건.** 본인 영역(auth/user/session/journey) 수정·핫스팟/타 팀 통합 요청이 필요한 항목 없음. Handoff 6.5 의 "계약상 관찰 2건"(USR-02·03·04 는 없는 userId 404 / 존재하는 타인 403 으로 userId 존재 여부가 드러난다, JRN-03 은 없는 userId 도 403)은 표에 그대로 고정했고 결함으로 보지 않는다.

### 14.2 가드 뮤테이션 점검 (임시 수정 후 복구)

| # | 뮤테이션 (`EndpointPermissionTable.java` 임시 수정) | 실행 | 결과 |
|---|---|---|---|
| 1 | 표에서 `GET /api/v1/journeys/{journeyId}/live` 행 삭제 | `EPI#tableKeysEqualTheEnumeratedControllerEndpoints` | **FAIL** — `[표에 없는 엔드포인트 — EndpointPermissionTable 에 행을 추가하세요] Expecting empty but was: ["GET /api/v1/journeys/{journeyId}/live"]` |
| 2 | 표에 코드에 없는 행 `GET /api/v1/ghost` 추가 | 같은 테스트 | **FAIL** — `[코드에 없는 표 행 — 사라진 엔드포인트의 행을 지우세요] Expecting empty but was: ["GET /api/v1/ghost"]` |
| 3 | 기대값 변조: `GET /users/{userId}/profile` 의 대상 없음을 `SESSION_NOT_FOUND` 로, `POST /sessions/extract` 의 본인 정상을 201 로 | `EPI` 전체 | **FAIL 3건** — `대상 없음 — expected "SESSION_NOT_FOUND" but was "USER_NOT_FOUND"`, `타인 토큰+대상 없음 — …`, `POST /api/v1/sessions/extract 본인 정상 — [HTTP 상태 …]` (변조한 행에서만 실패) |

세 뮤테이션 모두 백업과 `diff` 로 복구를 확인했다(복구 후 `EPI`·`EPT` 전부 통과). 또한 `EPT#removingAnyRowIsDetected` 가 **23개 행 각각을 빼는 뮤테이션을 자동으로** 수행해, 가드 비교 로직이 매번 그 키를 "표에 없는 엔드포인트"로 보고함을 CI 에서도 증명한다.

## 15. 계약 상 문제 · 테스트 불가능한 AC · 해석

테스트 불가능한 AC 는 없다. 아래는 모호했던 부분과 채택한 해석이다.

1. **AC-MG-P10: 입력 태그 안의 중복(`applyPromotion(["야경","야경"], …)`)은 규칙이 말하지 않는다.** "기존 태그 집합에 없는 태그만 순서대로 덧붙인다"를 문자 그대로 읽으면 입력 안의 중복은 두 번 붙을 수 있다. 정책 함수는 중복 없는 목록만 만들므로 테스트하지 않았다. Handoff 3.4 에 "입력 중복도 한 번만"을 한 줄 더하는 것을 권한다.
2. **AC-MG-P22: "바뀌었으면 save" 는 기존(영속) 프로필에도 `save` 를 요구한다.** JPA 변경 감지만으로도 반영되지만, `ProfilePromotionServiceTest#updatesAnExistingProfileWithoutOverwriting` 은 문서대로 `save(existing)` 1회를 고정했다. 변경 감지에만 맡기는 구현이면 이 단언을 같이 정정해야 한다.
3. **AC-MG-P19: "중복 PK 유도"는 실제로 만들 수 없다.** 승격은 사용자 행 잠금으로 직렬화되어 PK 중복이 나지 않는다. 대신 (a) `UserProfileRepository` 저장을 `DataIntegrityViolationException` 으로 실패시켜(`@MockitoSpyBean`) 승격 트랜잭션만 롤백되게 하고 종료 200·`종료` 상태·이벤트 1행·WARN 을 확인, (b) 바깥 트랜잭션을 `setRollbackOnly` 로 롤백해도 `promote` 결과가 커밋됨(REQUIRES_NEW)을 확인했다. `PRI#nextCompletionRecoversAfterAFailedPromotion` 은 `Mockito.reset(spy)` 뒤 스파이가 실제 메서드를 부른다는 Spring 의 스파이 재사용 규약에 기댄다.
4. **AC-MG-T3: "승격 전과 같은 형식"의 기준.** 승격 전에는 프로필 행이 없어 `updatedAt` 이 null 이므로 직접 비교할 수 없다. USR-03 PUT 으로 만든 프로필의 `updatedAt` 문자열과 숫자를 가린 모양·오프셋 표기를 비교하도록 해석했다(승격이 시각 변환을 더하지 않았다는 요지는 유지).
5. **AC-MG-T4: `SessionCondition` 이 수정되지 않았음을 직접 증명할 수는 없다.** `@JdbcType(LocalTimeJdbcType.class)` 가 두 필드에 남아 있고 DB 직접 읽기(`to_char`)·SES-03·prefill 이 08:00/18:00 임을 확인하는 것으로 갈음했다(수정 여부 자체는 `git diff`).
6. **AC-MG-D1 은 별도 테스트가 아니다.** 기존 규칙 테스트 6종이 수정 없이 통과하는 것으로 확인한다(전체 실행). 신규 `ManageStructureRulesTest` 는 D2~D5 만 맡는다.
7. **AC-MG-W1 의 "현재 23개"는 하드코딩하지 않았다.** 개수가 아니라 키 집합의 양방향 일치를 단언한다(엔드포인트가 늘면 표에 행을 추가하면 된다). 공개 3행의 정체는 `EPT#publicRowsAreExactlyTheThreeAuthEntryPoints` 가 고정한다.
8. **AC-MG-P21: "3인자 생성자가 `@Autowired` 하나이고 기존 2인자도 남아 있다"** 는 `getConstructors()`(public) 기준이다. 둘 다 public 이라는 Handoff 3.4 시그니처를 따른 것이다.
9. **Handoff 6.5 의 스텁 예상보다 적게 필요했다.** 표의 본인 정상 칸에서 JRN-01 은 기본 포트로 201, 편집 계열은 `newFullCase` 의 Fake 이동시간으로 충분했고 재계획 두 엔드포인트만 `usePool(richPool())` 이 필요했다.

## 16. 구현(S4)에 전달할 동작 요약 (R2 분)

- `ProfilePromotionPolicy.decide`: null/빈/null 원소 → `none()`; 태그는 `,` 분리→`strip()`→빈 조각 제외, **Journey 당 1회**로 세어 ≥3 이면 후보, 횟수 내림차순→`compareTo` 오름차순의 **불변** 목록; 이동수단은 null 제외, 최댓값 ≥3 이고 **유일**할 때만; 입력 미수정·순서 무관.
- `UserProfile.applyPromotion`: 태그는 기존 문자열을 **그대로 두고** 정확 일치(strip 후, 대소문자 구분)로 없는 것만 `,`+태그 로 뒤에 붙임(기존이 null/공백이면 `,` 로 이은 문자열로 시작), 이동수단은 현재 null 일 때만, 나머지 필드·`update` 는 불변, 바뀐 때만 `true`, `set*` 없음.
- `ProfilePromotionService.promote`: `lockByUserId`(비면 `false`, 이후 접근 없음) → `findSessionSignalsByUserIdAndStatus(userId, COMPLETED)` → `decide`(비면 `false`, 프로필 조회·`save` 0회) → 프로필 없으면 `UserProfile.create(lockedUser)` → `applyPromotion` → 바뀐 때만 `save`; `@Transactional(REQUIRES_NEW)`.
- `onJourneyCompleted`: `promote(event.userId())` 1회; `RuntimeException` 은 삼키고 WARN 한 줄 `journey.profile_promotion.failed journeyId={} errorType={예외 클래스 단순명}` (메시지·userId 없음); `true` 일 때만 INFO `journey.profile_promotion.applied journeyId={}`; 2인자 생성자 경로(서비스 null)도 예외를 던지지 않고 WARN (`errorType=IllegalStateException`).
- `changeStatus` 가 종료 시 `JourneyCompletedEvent` 를 발행해야 위 통합 테스트가 통과한다(R1 8절과 같음).

## 17. R1 + R2 합계

| 구분 | 신규 테스트 | RED | GREEN 보호막 | 무효 RED |
|---|---|---|---|---|
| R1 (L·E·S·A) | 112 | 68 | 44 | 0 |
| R2 (P·W·T·D) | 411 | 97 | 314 | 0 |
| **합계** | **523** | **165** | **358** | **0** |

기존 테스트는 R1 승인 수정 2건 외 변경 없음, 전체 실행에서 신규 클래스 밖의 실패 0건.


---

# TDD Evidence: manage — S7 VERIFY (GREEN · 커버리지 · 뮤테이션 · AC 커버리지 · QA Verdict)

- **작성:** QA (VERIFY 모드) / **대상:** `154a684` 이후 S2~S5 구현(미커밋 변경 포함) / 프로덕션 코드는 뮤테이션 점검 때만 임시 수정하고 전부 원복(`git diff -- server/src/main` 해시가 점검 전·후 동일), 커밋 없음.

## 18. 테스트 결함 수정 (시간대 의존) — 신규 테스트 1건

직전 전체 실행 3998건 중 1건 실패: `ProfilePromotionIntegrationTest#promotedProfileUpdatedAtHasTheSameFormat` (AC-MG-T3).

- **원인(테스트 결함):** 기준(reference)을 USR-03 PUT 응답의 `updatedAt` 으로 잡았는데, PUT 응답은 메모리의 `@UpdateTimestamp` 값이라 **JVM 기본 시간대**(KST → `+09:00`)로 나오고, 승격 후 GET/prefill 응답은 DB 에서 읽은 값이라 `hibernate.jdbc.time_zone=UTC` 때문에 `Z` 로 나와 오프셋 표기가 달랐다. UTC JVM 에서는 둘 다 `Z` 라 통과했다. 프로덕션 변경(KST 변환 추가)은 Handoff 5.7 T3 "이번 변경이 시각 변환을 추가하지 않는다"에 어긋나므로 하지 않았다.
- **수정:** 기준을 'PUT 후 GET(DB 에서 읽은 값)' 으로 바꿔 비교 양쪽이 같은 읽기 경로(DB)가 되게 했다. 의도(승격 후 프로필 `updatedAt` 의 모양·오프셋 표기가 USR-03 으로 만든 프로필과 같다)와 단언 3개는 그대로다.

```diff
-		String reference = ApiJson.successData(putProfile(viaPut.token(), viaPut.userId(), "{\"foodPref\":\"한식\"}"), 200)
+		ApiJson.successData(putProfile(viaPut.token(), viaPut.userId(), "{\"foodPref\":\"한식\"}"), 200);
+		// PUT 응답은 메모리의 @UpdateTimestamp 값(JVM 시간대 오프셋)이라 기준으로 쓰지 않고, 승격 쪽과 같은 DB 읽기 경로(GET)로 잡는다.
+		String reference = ApiJson.successData(getProfile(viaPut.token(), viaPut.userId()), 200)
 				.get("updatedAt").stringValue();
```

| 실행 | JVM 시간대 | 결과 |
|---|---|---|
| `ProfilePromotionIntegrationTest` (13건) | 기본(KST, 로그 `+09:00`) | 13/13 통과 |
| 같은 클래스, `JAVA_TOOL_OPTIONS=-Duser.timezone=UTC` (`--rerun-tasks`) | UTC (로그 `Z`) | 13/13 통과 |
| 추가: 신규 테스트가 모인 패키지 전체(`journey.integration.*`, `common.security.*`, `journey.edit.EditPlannerAnchorTest`, `journey.recovery.*`, `journey.event.*`, `journey.service.*`, `user.*`), UTC | UTC | BUILD SUCCESSFUL, 실패 0 |

같은 유형(시간대 의존) 점검: 신규 테스트의 `updatedAt`/`createdAt`/`OffsetDateTime`/`ZoneOffset`/`+09:00`/`"Z"` 사용처를 grep 했다. T1·T2 의 `+09:00` 단언은 `ResponseTimes` 가 KST 로 변환한 Journey 응답이라 JVM 시간대와 무관하고, `StalePendingSweep*`·`StalePendingReasonSweeperTest`·`EditPlannerAnchorTest` 는 `Clock.fixed(…, UTC)`/명시 오프셋을 쓰므로 영향이 없다(위 UTC 추가 실행으로 확인). 같은 결함은 이 1건뿐이다. 이 문서 12절의 T3 행("USR-03 PUT 으로 만든 프로필의 `updatedAt`")은 **PUT 후 GET 으로 읽은 `updatedAt`** 으로 읽는다. 기존 테스트 기대값은 수정하지 않았다.

## 19. 전체 `./gradlew check` (테스트 + jacoco 검증)

```
cd server
./gradlew check --console=plain        # JVM 기본 시간대(KST), BUILD SUCCESSFUL in 4m 15s
```

| 항목 | 값 |
|---|---|
| 총 테스트 | **3998** (기존 3475 + 신규 523) / 219개 결과 파일 |
| 실패 · 오류 · 건너뜀 | **0 · 0 · 0** |
| `@Disabled` / `@Ignore` | **없음** (`src/test` grep 결과 0건). `assumeTrue` 는 기존 `JourneyCreateTransactionIntegrationTest` 1곳(이번 슬라이스 변경 아님, 건너뜀 0 이라 실제로 실행됨) |
| `jacocoTestCoverageVerification` (라인 ≥ 80%, 분기 ≥ 80%, BUNDLE 규칙) | **통과** (`check` 에 포함, 위반 없음) |

**측정 대상 판정:** `build.gradle` jacoco 블록은 제외 목록 4개(`**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`)만 뺀 나머지 전체를 측정한다(include 필터 없음, 규칙은 번들 전체에 라인·분기 각 0.80). 따라서 이 슬라이스의 `journey.service`·`journey.event`·`journey.edit`·`journey.recovery`·`user.policy`·`user.entity` 는 **측정 대상**이다. 예외는 `journey/dto/**`(`StalePendingJourneyDto`)뿐이며 record 라 제외 기준에 맞다(`JourneyCompletedEvent`·`ProfilePromotion`·`SessionSignal` 은 dto 패키지가 아니므로 측정된다). 임계는 번들 전체에만 걸리고 클래스별 규칙은 없으며, 아래 클래스별 값은 참고 수치다.

| 대상 | 라인 (cov/total) | 분기 (cov/total) |
|---|---|---|
| **전체 번들** | **99.11%** (2569/2592) | **95.89%** (980/1022) |
| JourneyService | 100% (92/92) | 100% (40/40) |
| JourneyLifecycleRecords | 100% (7/7) | 분기 없음 |
| ProfilePromotionService | 100% (14/14) | 100% (6/6) |
| ProfilePromotionPolicy | 100% (39/39) | 100% (30/30) |
| UserProfile | 100% (35/35) | 95.8% (23/24) |
| StalePendingReasonSweeper | 92.6% (25/27) | 100% (4/4) |
| JourneyCreatedEventListener | 100% (48/48) | 100% (4/4) |
| EditPlanner | 100% (130/130) | 89.4% (84/94) |
| 패키지 `journey.service` / `journey.event` / `journey.edit` / `journey.recovery` | 99.3 / 97.6 / 99.0 / 92.6% | 92.5 / 95.7 / 93.4 / 100% |
| 패키지 `user.policy` / `user.entity` | 100 / 100% | 97.2 / 95.8% |

놓친 부분(전부 80% 위, 조치 불필요): `StalePendingReasonSweeper` 31~32행(`onApplicationReady` 의 `catch (RuntimeException)` — `sweep()` 자체가 예외를 던지지 않는 설계라 도달 불가한 방어 코드), `EditPlanner` 분기 10개(109~112·167·220·232·237·258행 근처의 일부 null·경계 조합), `UserProfile` 92행 분기 1개(`.filter(Objects::nonNull)` 의 null 원소 분기).

## 20. 뮤테이션 점검 (프로덕션 임시 수정 → 관련 테스트만 실행 → 원복)

각 뮤테이션 뒤 원본 파일과 바이트 비교(`cmp`)로 원복을 확인했고, 마지막에 `git diff -- server/src/main` 해시가 점검 전과 같음을 확인했다(작업 트리가 미커밋이라 "diff 가 비어 있음" 대신 해시 동일로 판정). 원복 후 관련 클래스(285건, 이 표의 모든 대상 클래스)를 다시 돌려 **전부 GREEN**.

| # | 뮤테이션 | 실행한 클래스 | 결과 | 실패한 테스트(요약) |
|---|---|---|---|---|
| a | `JourneyService.changeStatus` 의 `appUserRepository.lockByUserId(tokenUserId);` 제거 | JourneyStartConcurrencyIntegrationTest, JourneyStatusLifecycleServiceTest (26건) | **검출 — 11건 실패** | 통합 7: L4 동시 시작 20라운드, L5 잠금 대기 2건, L6 락 결정론·20라운드, E10 락 결정론·20라운드 / 단위 4: L10 호출 순서, L10 403, L10 404, L10 `Optional.empty()` 진행 |
| b | 시작 전이의 `requireNoOtherInProgress(ownerId, journeyId)` 호출 제거(`existsBy…` 검사 제거) | JourneyStartLimitIntegrationTest, JourneyStatusLifecycleServiceTest (38건) | **검출 — 9건 실패** | 통합 6: L1, L2×2, L3×2, L7 / 단위 3: L1(409 신규 메시지), L10 호출 순서, L1·E9 시작 시 이벤트 0회 |
| c | 종료 이벤트 `eventLogRepository.save(JourneyLifecycleRecords.journeyCompleted(…))` 제거 | JourneyCompletedEventIntegrationTest, JourneyCompletedRollbackIntegrationTest, JourneyStatusLifecycleServiceTest (31건) | **검출 — 11건 실패** | 통합 7: E1, E2×3, E4 재종료, E6, E7 / 단위 4: E9×4 (save→publish 순서, 컬럼·카운트, 0/3, 0/0·세션 null) |
| d1 | `EditPlanner` F1 제거(`anchorTimeOf` → `anchorItem.departureTime()`) | EditPlannerAnchorTest, EditAnchorAfterReplanIntegrationTest, EditPlannerTest (51건) | **검출 — 7건 실패** | 단위 5: A1×3(REPLACE 11:10·REMOVE 11:04·ADD), A2×2 / 통합 2: A1×2 (REPLACE·REMOVE). 기존 `EditPlannerTest` 는 계속 통과 |
| d2 | `EditPlanner` F2 제거(`restMinOf(stored, frozenCount, …)` → 기존 `restMinFromFirstPairOrSession`) | 같은 3개 클래스 (51건) | **검출 — 2건 실패** | 단위 2: A2 "3개 일정 ADD 휴식 15", A2 "3개 일정 REPLACE 뒤 쌍 휴식 15". 기존 `EditPlannerTest` 는 계속 통과 |
| e | `ProfilePromotionPolicy.PROMOTION_MIN_COUNT` 3 → 2 | `user.policy.*`, ProfilePromotionIntegrationTest, ProfilePromotionServiceIntegrationTest (67건) | **검출 — 13건 실패** | 단위 8: P1, P2 상수 3, P3×2, P4 대소문자, P5, P6 최댓값 미만, 파라미터화 경계 `[2]→false` / 구조 1: P9 상수 3 / 통합 4: P13(2개 종료 뒤 행 없음), P16, P22×2(기준 미만 행 없음) |

6건 모두 검출됐다. 참고: c 에서 E5 롤백 테스트는 실패하지 않는데, E5 는 "롤백 시 행이 **없다**" 를 단언하므로 save 를 없애도 참인 것이 정상이다(save 존재는 E1·E9 가 지킨다).

## 21. AC 커버리지 (Handoff 5장, AC-MG-* 82개)

Handoff 5장의 AC 82개 전부를 `@DisplayName` 의 `AC-MG-{ID}` 표기 기준으로 신규 테스트 소스와 대조했다(스크립트로 ID별 매칭, `L1`≠`L10` 구분). 12·5절 매핑과 일치하며 **누락 0건**, 전체 실행 3998건이 GREEN 이므로 매핑된 테스트가 모두 GREEN 이다.

- 신규 테스트에 `AC-MG-*` 표기가 직접 있는 AC: 79개 (L1~L11, E1~E10, P1~P23, S1~S11, A1~A8, W1~W8, T1~T4, D2~D5 — 클래스별 건수는 5·12절).
- 표기가 없는 3개는 **기존 테스트로 갈음하도록 Handoff 가 정한 AC** 이며 모두 존재하고 전체 실행에서 GREEN:
  - **AC-MG-S12:** 기존 `JourneyReadServiceTest` 의 `@EnumSource(ReasonFailureCause.class)`(`STALE_PENDING` 포함) + 신규 `StalePendingSweepIntegrationTest` S1 의 payload `{journeyId, cause}` 단언.
  - **AC-MG-W9:** 기존 `SecurityRulesIntegrationTest`, `JourneyEditSecurityIntegrationTest`, `ReplanSecurityIntegrationTest`, `SessionRefineSecurityIntegrationTest` (수정 없음).
  - **AC-MG-D1:** 기존 규칙 테스트 6종(`JourneyReadDependencyRulesTest`, `EditDependencyRulesTest`, `ReplanDependencyRulesTest`, `ConditionStructureRulesTest`, `PipelineDependencyRulesTest`, `EngineDependencyRulesTest`) 수정 없음.
- AC-MG-A8 "기존 edit·replan 테스트 무수정 통과": 전체 실행 + 뮤테이션 원복 후 `journey.edit.*` 재실행 모두 GREEN, 기존 파일 diff 없음(22절).

## 22. 기존 계약 보호

```
git diff 154a684618e82fd2ded9f1a31d788aa8ba641e84 --name-status -- server/src/test | grep -v "^A"
M  server/src/test/java/com/npjourney/journey/integration/JourneyListIntegrationTest.java
M  server/src/test/java/com/npjourney/journey/integration/JourneyReadIntegrationTest.java
```

기준 커밋 대비 기존 테스트 파일 변경은 **2절의 승인된 2건뿐**이고 나머지는 전부 추가(A, 31개 파일)다. 시간대 수정은 신규 파일(`ProfilePromotionIntegrationTest`)에만 했다. edit·replan·journey-read·session·auth 기존 테스트는 수정 없이 전체 실행(3998건)에서 GREEN.

## 23. QA Verdict

```
[QA Verdict] PASS
- 테스트: 3998/3998 통과, 실패 0, 건너뜀 0, @Disabled/@Ignore 0
- 커버리지: 라인 99.11% / 분기 95.89% (jacocoTestCoverageVerification 통과, 슬라이스 패키지 측정 대상 확인, 클래스별 최저 라인 92.6%·분기 89.4%)
- 뮤테이션: 6/6 검출 (lockByUserId 제거, 시작 제한 검사 제거, 종료 이벤트 save 제거, EditPlanner F1 제거, F2 제거, PROMOTION_MIN_COUNT 3→2), 전부 원복·재GREEN 확인
- 누락 AC: 0 (82개 중 79개 직접 표기, S12·W9·D1 은 기존 테스트로 갈음, 모두 GREEN)
- 기존 테스트: 승인된 2건 외 변경 0건
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/manage.tdd.md (1~17절 RED, 18~23절 VERIFY)
```

**메모(결함 아님, Handoff 7번 후속 후보):** (1) PUT 응답의 `updatedAt` 은 JVM 기본 시간대 오프셋, GET 응답은 UTC `Z` 로 직렬화 형식이 다르다 — 이번 슬라이스가 만든 차이가 아니며(USR-03 기존 동작) Handoff T3 대로 변환을 추가하지 않았다. 형식 통일이 필요하면 별도 슬라이스에서 USR 응답의 시각 변환 규칙을 정해야 한다. (2) `StalePendingReasonSweeper.onApplicationReady` 의 `catch` 는 도달 불가한 방어 코드라 미커버다.
