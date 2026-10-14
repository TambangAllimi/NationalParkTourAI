# TDD Evidence (RED): edit (EDT-01·02·03·04·07, JRN-06)

- **단계:** S3 RED / **작성:** QA / **기준:** `edit.handoff.md` 6장, HEAD 5be3c7f + S2 뼈대(미커밋)
- **결론:** 유효한 RED. 새 테스트 651건 중 382건이 `UnsupportedOperationException("edit: S4 에서 구현")`(직접 237건, HTTP 500 변환 143건) 또는 그 결과를 본 assertion(2건)으로 실패하고 269건은 이미 통과한다. 기존 2399건은 수정 없이 모두 통과한다.

## 1. 실행 결과

| 구분 | 통과 | 실패 | 비고 |
|---|---|---|---|
| 기존 테스트 | 2399 | 0 | 기존 파일을 한 글자도 수정하지 않았다 |
| 신규 테스트 | 269 | 382 | 아래 분류 |
| 합계 | 2668 | 382 | `./gradlew test` 2분 7초 |

**신규 실패 382건 분류**

| 분류 | 건수 | 설명 |
|---|---|---|
| UOE (직접) | 237 | 단위·서비스·러너·엔진 테스트에서 뼈대 메서드가 던진 `UnsupportedOperationException`(또는 `assertThatThrownBy(...isInstanceOf(BusinessException))` 가 UOE 를 받아 실패) |
| HTTP 500 (UOE → `INTERNAL_ERROR`) | 143 | 통합 테스트에서 컨트롤러가 호출한 뼈대가 UOE 를 던져 `GlobalExceptionHandler` 가 500 으로 변환 |
| assertion | 2 | `JourneyEditReasonGuardTest` S11(`updateReasons`·`failReasons` 가 아직 편집 이력 가드 없음 → 값이 바뀜) |
| 무효 RED(문법·설정·의존성 오류) | 0 | `compileTestJava` 성공, 컨텍스트 기동 실패 0 |

## 2. 이미 통과하는 269건과 이유

| 그룹 | 건수 | 이유 |
|---|---|---|
| `JourneyEditContractFilesTest` (F1·F2·F3 계약 쪽·F4·X3) | 79 | 오케스트레이터가 작성한 계약 JSON 만 읽는다. 예시 정합성(휴식 관계식·deltaReturnMin·+09:00·PENDING/DONE)이 모두 맞음을 확인 |
| `JourneyEditControllerWebMvcTest` (V1·V2·V4·V5·W1·W4·W7·W8·M6·L4·P7·F3·C4) | 155 | 컨트롤러 본문(위임·`@Valid`)이 S2 에서 완성돼 서비스를 mock 하면 통과한다 |
| `EditDependencyRulesTest` (D1~D9) | 21 | 구조 규칙. 뼈대가 이미 규칙을 지킨다(D4 의 `@Transactional` 없음, D6·D7 의 어노테이션 파일 수 등) |
| `JourneyEditEntityMethodsTest` Y4 | 4 | public setter·필드 0, `@DynamicUpdate` 유지(회귀) |
| `FixedOrderSchedulerTest` E9 | 2 | `JourneyEngine` public 표면·소스 16개·금지 문자열(중첩 클래스만 추가) |
| `EditedListenerTest` D6 | 1 | `onJourneyEdited` 어노테이션 |
| `JourneyEditSecurityIntegrationTest` W1(2건)·D10 | 3 | 401 은 필터가 컨트롤러 전에 처리, 빈은 이미 로드됨 |
| `JourneyEditReasonGuardTest` S10 어노테이션·S11 이력 없음 | 2 | `REQUIRES_NEW` 선언 완료, 이력이 없는 Journey 의 기존 동작(회귀) |
| `JourneyEditServiceTest` P5·D5 | 1 | 클래스·메서드 `@Transactional` 선언 완료 |
| `EditPlannerTest` R10 | 1 | `EditPlanner` 필드에 `JourneyEngine`·`RatingWeightProvider` 없음(회귀) |

Handoff 7.7 S3 행이 "이미 통과"로 지정한 D1~D3·D5~D9·Y4·E9·X1~X3 는 모두 이 목록에 있고 RED 인 것은 없다(문제 없음).

## 3. 기준 구현 검증 (테스트 자체의 정확성)

프로덕션 트리와 별개로 스크래치 사본에 S4·S5 상당의 참조 구현을 만들어 새 테스트 651건을 돌렸다(저장소에는 반영하지 않았다). 단위·WebMvc·통합 전부 GREEN 이었다. 이 과정에서 잡은 테스트 결함(Integer/long 비교, mock 재스텁, A10 의 UPDATE 수 의존, 오설계 단언)은 모두 수정했다. 따라서 S4 에서의 실패는 구현 결함일 가능성이 높다.

## 4. AC ↔ 테스트 매핑 (레벨: 단=단위, W=WebMvc, 통=통합, 구=구조)

| AC | 테스트 (클래스 `#`는 DisplayName 의 AC 번호로 식별) | 레벨 |
|---|---|---|
| V1 | `EditOperationValidatorTest`, `JourneyEditControllerWebMvcTest`(delegatesValidBodies) | 단·W |
| V2 | `EditOperationValidatorTest`(필수 누락·중복), WebMvc(invalidBodies, missingFieldMessagesNameTheField) | 단·W |
| V3 | `EditOperationValidatorTest`(금지 필드 11조합), `JourneyEditContractIntegrationTest`(typeFields) | 단·통 |
| V4 | WebMvc(operations 없음·[]·21건·20건 통과) | W |
| V5 | WebMvc(type 누락·MOVE·본문 없음·깨진 JSON·0·-1·null·중복 메시지 통과), W4 | W |
| V6 | `JourneyEditPreviewIntegrationTest`, `JourneyEditOrchestratorTest`(검증이 조회 앞) | 통·단 |
| O1~O5 | `EditOperationApplierTest`, `EditPlannerTest`, `JourneyEditPreviewIntegrationTest`(expectations), `JourneyEditApplyIntegrationTest`(removePersists 등) | 단·통 |
| O6 | `EditOperationApplierTest` | 단 |
| O7 | Applier, Preview 통합 | 단·통 |
| O8 | Applier, Preview 통합 | 단·통 |
| O9 | Applier, Preview·Apply 통합(404·PLACE_NOT_FOUND·afterSeqNo) | 단·통 |
| O10 | Applier, Preview 통합 | 단·통 |
| O11 | `EditPlannerTest`, Preview·Apply 통합 | 단·통 |
| O12 | `EditPlannerTest`, Preview 통합, Apply(A12) | 단·통 |
| O13 | `EditPlannerTest`, Preview(expectations) | 단·통 |
| O14 | Applier, Preview(expectations) | 단·통 |
| C1·C3·C4·C6 | Applier, Preview·Apply 통합 | 단·통 |
| C2·C5·C8 | `EditPlannerTest`, Preview(expectations·boundaryItemOnlyChangesTravel), Apply(completedPrefixRowsAreUntouched) | 단·통 |
| C7·M7 | `JourneyItemCompleteIntegrationTest`(completionInteractsWithEditing) | 통 |
| R1 | `EditPlannerTest`, Preview·Apply 통합 | 단·통 |
| R2·R3·R4 | `EditPlannerTest` | 단 |
| R5 | `EditPlannerTest`, Preview(expectations), Apply(overAvailableEditIsStillApplied) | 단·통 |
| R6 | `EditPlannerTest`, Preview(overAvailableTimeBoundary, defaultAvailableEnd) | 단·통 |
| R7 | `JourneyEditOrchestratorTest`, Preview 통합, Contract 통합 | 단·통 |
| R8 | Orchestrator(applyCommitsEvenWhenOver), Apply | 단·통 |
| R9 | Apply(headerTravelValuesAreUpdated) | 통 |
| R10 | `EditPlannerTest`(구조), `JourneyEditCommitBoundaryIntegrationTest`(weightOf 0) | 단·통 |
| R11 | `EditPlannerTest`, Preview 통합 | 단·통 |
| R12 | `EditPlannerTest`, Preview·Apply 통합 | 단·통 |
| R13 | Orchestrator, Preview·Apply·Candidates 통합 | 단·통 |
| P1·P2 | Preview(previewLeavesNoTrace), Orchestrator(previewNeverWrites) | 통·단 |
| P3 | Preview(previewEqualsApply), Orchestrator | 통·단 |
| P4 | `EditPlannerTest`, Orchestrator, Preview | 단·통 |
| P5 | `JourneyEditServiceTest`(리플렉션), Preview(previewReadsInsideTransactionOnly) | 단·통 |
| P6 | Preview(externalPortsAreCalledOutsideTransaction) | 통 |
| P7 | WebMvc(contractExamples), Preview(previewKeepsIdsAndMarksNewItems), Orchestrator | W·통·단 |
| A1 | Apply(responseEqualsDatabase, fullReverseReorderCommits), `JourneyEditServiceTest` | 통·단 |
| A2 | Apply(editLogRowTypes, snapshotsCoverAffectedRangeOnly), `JourneyEditServiceTest` | 통·단 |
| A3 | Apply(removeWritesEventLogRows, nonRemove…), `JourneyEditServiceTest` | 통·단 |
| A4 | `JourneyEditCommitBoundaryIntegrationTest`(DB 트리거로 INSERT 실패 주입) | 통 |
| A5 | Apply(removedItemsDetachPhotos) | 통 |
| A6 | `JourneyEditServiceTest`, Apply(commitDetectsConcurrentEdit·…Toggle·…PassesWhenNothingChanged) | 단·통 |
| A7 | `JourneyEditServiceTest`, Preview·Apply 통합 | 단·통 |
| A8 | Apply(untouchedHeaderFieldsStayTheSame), Service 단위 | 통·단 |
| A9 | `JourneyEditServiceTest`, Preview·Apply·Security 통합 | 단·통 |
| A10 | Apply(statementCountIsIndependentOfItemCount: prepared − 엔티티 쓰기 수) | 통 |
| A11 | Apply(concurrentAppliesAreSerialized: 해석 지점 CyclicBarrier) | 통 |
| A12 | Service 단위, Apply(unchangedApplyStillLogs) | 단·통 |
| S1·S2·S3 | `JourneyEditServiceTest`(대상 계산), `JourneyEditStepEIntegrationTest` | 단·통 |
| S4·S5·S6 | `JourneyEditStepEIntegrationTest`, `EditedRunnerTest`(S6), `JourneyEditReasonGuardTest`(S5) | 통·단 |
| S7 | StepE(LLM·PORT_ERROR), `…StepETimeoutIntegrationTest`, `…StepESaturationIntegrationTest`, `EditedRunnerTest` | 통·단 |
| S8 | `JourneyEditCommitBoundaryIntegrationTest` | 통 |
| S9 | StepE(generateCallEnvironment), `EditedRunnerTest` | 통·단 |
| S10·S11·S14 | `JourneyEditReasonGuardTest` | 단 |
| S12 | `EditedListenerTest`, `EditedRunnerTest` | 단 |
| S13 | `EditedRunnerTest` | 단 |
| S15 | StepE(repeatedEditsEndDone) | 통 |
| K1·K2·K4·K5·K6·K7 | `JourneyEditCandidatesIntegrationTest` | 통 |
| K3·K4 | `JourneyEditOrchestratorTest` | 단 |
| M1~M5 | `JourneyItemCompleteIntegrationTest`, `JourneyEditServiceTest` | 통·단 |
| M6 | WebMvc(patchIgnoresBody) | W |
| M8 | `JourneyEditServiceTest`(completeUsesFindItem) | 단 |
| L1 | `LiveItemSelectorTest`, `JourneyEditOrchestratorTest` | 단 |
| L2·L3·L7 | Orchestrator, `JourneyLiveIntegrationTest` | 단·통 |
| L4·L5·L6·L8 | `JourneyLiveIntegrationTest`, WebMvc(L4) | 통·W |
| W1 | WebMvc, `JourneyEditSecurityIntegrationTest` | W·통 |
| W2·W3·W5·W6·W8 | `JourneyEditSecurityIntegrationTest`, WebMvc(W8) | 통·W |
| W4·W7 | WebMvc | W |
| T1·T2 | Preview·Apply·Live·Complete 통합 | 통 |
| T3 | `EditPlannerTest` | 단 |
| E1~E8 | `FixedOrderSchedulerTest` | 단 |
| E9 | `FixedOrderSchedulerTest` | 구 |
| Y1~Y3 | `JourneyEditEntityMethodsTest` | 단 |
| Y4 | `JourneyEditEntityMethodsTest` | 구 |
| Y5 | M1·M2 통합이 다시 덮는다 | 통 |
| D1~D9 | `EditDependencyRulesTest`, `EditedListenerTest`(D6) | 구 |
| D10 | `JourneyEditSecurityIntegrationTest`(contextHasSingleBeans) | 통 |
| F1·F2·F4 | `JourneyEditContractFilesTest` | 단 |
| F3 | `JourneyEditContractIntegrationTest` | 통 |
| X1·X2 | 전체 `./gradlew test` 에서 기존 2399건 통과로 확인 | 회귀 |
| X3 | `JourneyEditContractFilesTest`(existingContractsKeepTheirKeys) | 단 |
| X4 | S5 에서 `./gradlew check` 로 확인(RED 단계에서는 측정 대상이 아님) | — |

## 5. 신규 파일 (모두 새 파일, 기존 테스트 수정 0)

- 단위: `pipeline/engine/FixedOrderSchedulerTest`, `journey/edit/{EditOperationValidatorTest, EditOperationApplierTest, EditPlannerTest, LiveItemSelectorTest, JourneyEditOrchestratorTest}`, `journey/entity/JourneyEditEntityMethodsTest`(Handoff 의 "JourneyMutationMethodsTest 확장" 대체), `journey/service/{JourneyEditServiceTest, JourneyEditReasonGuardTest}`, `journey/event/{EditedRunnerTest, EditedListenerTest}`
- 웹·계약·구조: `journey/controller/JourneyEditControllerWebMvcTest`, `journey/contract/{JourneyEditContractFilesTest, EditContractDtos}`, `journey/EditDependencyRulesTest`
- 통합: `journey/integration/{JourneyEditPreviewIntegrationTest, JourneyEditApplyIntegrationTest, JourneyEditStepEIntegrationTest, JourneyEditStepETimeoutIntegrationTest, JourneyEditStepESaturationIntegrationTest, JourneyEditCommitBoundaryIntegrationTest, JourneyEditCandidatesIntegrationTest, JourneyItemCompleteIntegrationTest, JourneyLiveIntegrationTest, JourneyEditSecurityIntegrationTest, JourneyEditContractIntegrationTest}`
- 지원: `journey/integration/{EditFixtures, JourneyEditIntegrationSupport, EditPortStubs, ScriptablePlaceResolver, ScriptableTravelTimeService, ScriptableWeatherClient}`

## 6. 미작성·변형한 AC 와 사유

| AC | 내용 |
|---|---|
| (없음) | 6장의 AC 를 모두 하나 이상의 테스트로 덮었다. 아래는 문구와 다르게 검증한 항목이다 |
| F2 | `assertSameShape` 는 배열 길이까지 같아야 해서 apply 예시(4항목)와 `journey.get.json`(3항목)이 비교되지 않는다. 키 집합·배열 원소 모양을 비교하는 `assertSameKeysDeep` 로 대체했다 |
| V3·V5 중복 id | WebMvc 는 오케스트레이터를 mock 하므로 교차 필드 검증이 돌지 않는다. 형상(교차 필드)은 `EditOperationValidatorTest`·통합에서, WebMvc 는 Bean Validation 이 잡는 400 과 위임 후 예외 매핑만 본다 |
| O5 후자 | "`[REMOVE, REORDER(제거된 id 포함)]` 는 순열 불일치 400" 이 규칙 1(404)과 충돌한다. 404·400 어느 쪽이든 거절이면 통과하게 했다 |
| P5 | `isCurrentTransactionReadOnly()` 를 직접 읽는 대신 서비스의 어노테이션(리플렉션)과 "읽기 호출이 모두 트랜잭션 안·쓰기 호출 0"으로 증명했다 |
| A10 | `QueryCounter` 의 전체 prepared 수는 UPDATE 수에 흔들려, Hibernate Statistics 로 "prepared − 엔티티 INSERT·UPDATE·DELETE 수"(SELECT 에 해당)를 비교한다 |
| S6 레지스트리 | 합의대로 `ReasonGenerationRunner.trackedEditRevisionCount()` 리플렉션 훅(S4 에서 추가) 호출 값 0 을 단언한다 |
| X4 | JaCoCo 80% 는 구현 후(S5)에만 의미가 있다. `build.gradle` 제외 목록에서 `journey/edit`·`journey/service`·`journey/event`·`pipeline/engine` 은 측정 대상이며 `**/dto/**` 만 제외돼 수정 요청은 없다 |

## 7. 메모

- 테스트 간 상태 공유·순서 의존·sleep 의존 없음. Step E 는 게이트 스텁과 `Eventually`/`awaitCalls`/`StepEExecutorProbe.awaitIdle()` 로 결정적이다. A11 은 `PlaceResolver` 스텁의 `beforeResolve` 훅과 `CyclicBarrier` 로 두 요청이 읽기 단계를 마친 뒤 만나게 했다. A4 는 DB 트리거를 만들고 `@AfterEach` 에서 항상 제거한다.
- 이동시간은 통합 테스트에서 `EditFixtures.fullMatrix()` 를 기존 `ScriptableTravelTimeService` 에 고정한다(구간 표: 출발지↔n `10+5n`분, 장소 a↔b `6+4|a-b|`분, `(a+b)` 짝수는 estimated). JRN-01 로 만든 Journey 는 Fake 이동시간을 그대로 쓴다.
- 신규 통합 컨텍스트: 기본 편집 컨텍스트 1개 + Step E 타임아웃·포화·러너 mock 각 1개(기존 방식, 컨테이너 컨텍스트별 1개). 전체 실행 시간 2분 7초.
- 정지 필요 사항·핫스팟 파일 수정 없음(`build.gradle`·프로덕션 코드 미변경, 커밋 없음).

## 8. 재현 명령 (`server/` 에서)

```
./gradlew compileTestJava
./gradlew test --tests "com.npjourney.pipeline.engine.FixedOrderSchedulerTest" --tests "com.npjourney.journey.edit.*" --tests "com.npjourney.journey.entity.JourneyEditEntityMethodsTest" --tests "com.npjourney.journey.service.JourneyEdit*" --tests "com.npjourney.journey.event.Edited*" --tests "com.npjourney.journey.controller.JourneyEditControllerWebMvcTest" --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.EditDependencyRulesTest"   # Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.JourneyEdit*" --tests "com.npjourney.journey.integration.JourneyItemComplete*" --tests "com.npjourney.journey.integration.JourneyLive*"   # Docker 필요
./gradlew test   # 전체: 기존 2399 통과 + 신규 269 통과·382 실패(RED)
```
