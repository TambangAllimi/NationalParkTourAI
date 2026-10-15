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

## 9. VERIFY 결과 (S7)

> 번호 안내: 위 8장이 이미 "재현 명령"이어서 이 절은 9장으로 붙인다(요청의 "8. VERIFY 결과"에 해당). 기존 1~8장은 수정하지 않았다.

- **모드:** VERIFY / **대상 HEAD:** `c2b86f8`(구현 GREEN 체크포인트, 작업 트리 깨끗) / **시작 HEAD:** `5be3c7f` / **일자:** 2026-10-15 / **환경:** Docker Desktop 29.3.1, Testcontainers PostgreSQL
- 프로덕션 코드·`build.gradle`·기존 테스트는 건드리지 않았다. 변이 점검은 저장소 밖 스크래치 복사본에서만 했고 `git status --short` 가 비어 있다.

### 9.1 실행 명령·결과

| # | 명령 (`server/` 에서) | 결과 |
|---|---|---|
| 1 | `./gradlew check` | BUILD SUCCESSFUL 1s. `:test` 가 UP-TO-DATE(직전 구현 실행 결과 재사용)여서 증거로 쓰지 않았다 |
| 2 | `./gradlew cleanTest check` (테스트 강제 재실행 + JaCoCo 게이트) | **BUILD SUCCESSFUL 2m 19s**, 169 클래스, **3050건 통과 / 실패 0 / 오류 0 / skipped 0** |
| 3 | `./gradlew cleanTest check` (마지막에 한 번 더) | **BUILD SUCCESSFUL 2m 12s**, 3050 / 0 / 0 / 0 (두 번 모두 같은 결과) |
| 4 | `./gradlew cleanTest test --tests "com.npjourney.journey.integration.JourneyEdit*" --tests "…JourneyItemComplete*" --tests "…JourneyLive*"` ×2 | 9.5 참조 |

- 3050 = 기존 2399 + 신규 651. 신규 651건은 25개 클래스(9.6)에서 전부 통과했다.
- `jacocoTestCoverageVerification`(LINE·BRANCH 0.80 규칙)이 `check` 에 포함돼 통과했다.

### 9.2 커버리지 (`build/reports/jacoco/test/jacocoTestReport.xml`)

**측정 대상 여부 (`server/build.gradle` 읽음, 수정 없음):** 제외 목록은 `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**` 4개뿐이다. 이 슬라이스의 `journey/edit`·`journey/service`·`journey/event`·`journey/controller`·`journey/entity`·`pipeline/engine` 은 모두 측정 대상이다. 새 DTO(`journey/dto/**`)만 제외되며 AC-ED-D2·F2·T1 이 보호한다. `FixedOrderScheduler` 는 별도 파일이 아니라 `JourneyEngine` 의 중첩 클래스(소스 16개 유지, E9)이며 측정 대상이다.

| 패키지 | LINE 커버/전체 | LINE % | BRANCH 커버/전체 | BRANCH % |
|---|---|---|---|---|
| `journey/edit` | 378 / 381 | **99.2** | 256 / 272 | **94.1** |
| `journey/service` | 250 / 252 | **99.2** | 78 / 86 | **90.7** |
| `journey/event` | 184 / 189 | **97.4** | 40 / 42 | **95.2** |
| `journey/controller` | 17 / 17 | **100.0** | 2 / 2 | **100.0** |
| `journey/entity` | 86 / 86 | 100.0 | 9 / 10 | 90.0 |
| `pipeline/engine` | 402 / 407 | **98.8** | 196 / 198 | **99.0** |
| 전체(제외 목록 적용) | 2103 / 2130 | 98.7 | 751 / 786 | 95.5 |

슬라이스 클래스별(LINE / BRANCH):

| 클래스 | LINE | BRANCH |
|---|---|---|
| `EditPlanner` | 114/114 100% | 74/82 90.2% |
| `EditOperationApplier` | 76/76 100% | 48/50 96.0% |
| `EditOperationValidator` | 34/36 94.4% | 62/67 92.5% |
| `LiveItemSelector` | 13/13 100% | 22/22 100% |
| `JourneyEditOrchestrator` | 129/130 99.2% | 50/51 98.0% |
| `JourneyEditService` | 110/112 98.2% | 45/52 86.5% |
| `JourneyEditRecords` | 41/41 100% | 3/4 **75.0%** (분기 4개짜리 클래스, 아래) |
| `JourneyService` | 74/74 100% | 30/30 100% |
| `JourneyEditController` | 6/6 100% | 0/0 |
| `ReasonGenerationRunner` | 147/152 96.7% | 40/42 95.2% |
| `JourneyCreatedEventListener` | 31/31 100% | 0/0 |
| `JourneyEngine` + `FixedOrderScheduler` | 26/26 + 31/31 100% | 4/4 + 10/10 100% |

**80% 미만 클래스는 `JourneyEditRecords` 의 BRANCH 한 건(75.0%, 3/4)뿐**이고 패키지 기준은 모두 충족한다(게이트는 집계 기준). 미커버 항목 전체:

| 위치 | 미커버 내용 | 평가 |
|---|---|---|
| `JourneyEditRecords.textOf` | `time == null` 분기(시각 null 스냅샷) | 정상 흐름에서는 시각이 항상 있다. 방어 코드 |
| `EditOperationValidator` L33~34·40~41·43 | `operations` null/빈/null 원소, `type == null` 의 던짐 | 컨트롤러 `@Valid` 가 먼저 막아 단위 테스트가 직접 부르지 않는 이중 방어. 단위 테스트 1~2건으로 닫을 수 있다 |
| `EditPlanner` L166 | `journey.transport() == null` → 기본 `PRIVATE_CAR` | DB `transport` 가 NOT NULL 이면 도달 불가. 확인 필요 |
| `EditPlanner` L216·223 | 저장된 첫 쌍의 `travelTimeToNextMin == null` 이면서 항목 ≥ 2, `restLevel == null` | 이행 데이터 방어 |
| `EditPlanner` L109~112 | `requireSchedulable` 의 개별 null 조합 일부 | R11 이 대표 조합(departure·origin NULL)만 본다 |
| `JourneyEditOrchestrator.findSession` | `SESSION_NOT_FOUND` 가 아닌 `BusinessException` 의 재던짐 | 미검증(낮은 위험) |
| `JourneyEditService` L227~236 | `hasSameSchedule`/`sameInstant` 의 null 쪽, `toMap` 병합 람다, `findItem.orElseThrow` 람다 | 도달 불가·방어 |
| `ReasonGenerationRunner.runEdited` 의 `catch (RuntimeException)` | 포트 예외는 `callPort` 가 `StepFailure` 로 감싸 이 catch 에 닿지 않는다 | 방어 코드. `run()` 쪽 같은 catch 도 기존부터 미커버 |

### 9.3 `@Disabled`·`assumeTrue`·`Thread.sleep` 의존 검사

| 검사 | 범위 | 결과 |
|---|---|---|
| `@Disabled`, `@Ignore`, `@EnabledIf/@DisabledIf` | `server/src/test` 전체 | **0건** |
| `assumeTrue/assumeFalse/Assumptions` | 새 테스트 31개 파일 | **0건** |
| `Thread.sleep`·`TimeUnit.*.sleep`·`parkNanos` | 새 테스트 31개 파일 | **0건** (주석 1줄에 "sleep 에 의존하지 않고"만 있음). 저장소의 `sleep` 은 기존 `Eventually` 폴링 유틸 안의 것뿐이다 |
| 시계 의존 | `JourneyLiveIntegrationTest` 만 `OffsetDateTime.now()` 로 상대 시각 픽스처를 만든다 | 과거 4h~3h 전·체류 ±90분·미래 3h~4h 후라 경계에서 멀어 안정적. 경계(`now == arrival` 등)는 `LiveItemSelectorTest` 가 명시적 `now` 로 본다 |

Step E 비동기 대기는 `Eventually`/`awaitCalls`/`StepEExecutorProbe.awaitIdle()`(조건 폴링, 타임아웃 있음)이고 A11 은 `CyclicBarrier` 로 결정적이다.

### 9.4 AC 커버 감사 (6장 141개 AC, 필수 80개)

`docs/design/handoff/edit.handoff.md` 6장의 AC 번호를 추출해 새 테스트 소스의 `AC-ED-xx` DisplayName 과 대조했다.

- **필수 80개 중 DisplayName 에서 직접 못 찾은 것 3개는 X1·X2·X4** 이며 회귀·게이트 항목이라 테스트 메서드가 없는 것이 맞다(9.1: 기존 2399건 통과, `check` 통과로 증명). 나머지 필수 77개는 모두 하나 이상의 테스트에 있고 전부 통과했다.
- 필수가 아닌 AC 중 C7·K3 는 `AC-ED-M7·C7`, `AC-ED-K1·K3` 처럼 묶음 DisplayName 에 있고, Y5 는 4장 매핑대로 M1·M2 통합이 덮는다. 테스트 소스에 있으나 Handoff 에 없는 AC 번호는 0개다.
- 9.1 의 신규 651건 모두 통과, `@Disabled` 0.
- **단언 강도 표본 검토:** `JourneyEditApplyIntegrationTest`(A1~A12·R·C·T2), `JourneyEditCommitBoundaryIntegrationTest`(A4·S8·R10), `JourneyEditPreviewIntegrationTest`(P1·P5·P6), `JourneyLiveIntegrationTest`, `JourneyEditStepEIntegrationTest`(S5·S6)를 읽었다. 대부분 상태 코드만이 아니라 응답 본문·DB 행(`itemRows`/`journeyRow`/`stateOf`)·edit_log·event_log 를 함께 단언한다. 약점은 아래 둘이다.

| # | 약점 | 영향 |
|---|---|---|
| W1 | **AC-ED-S6 통합 테스트(`latestEditWins`)는 "A 의 결과가 폐기됐다"를 구별하지 못한다.** A·B 가 같은 게이트에서 함께 풀리고 같은 스텁 문구를 쓰므로, A 의 결과가 저장돼도 최종 DB 상태(이유 값·DONE·FAILED 0·레지스트리 0)가 같다. 변이 ⑦ 은 통합 149건에서 **생존**했다. | 폐기 자체는 `EditedRunnerTest` 4건이 잡는다(변이 ⑦ 검출). 통합 수준 증명만 약하다. 권고: A 용 문구와 B 용 문구가 다른 스텁으로 "A 값이 어떤 행에도 남지 않는다"를 단언 |
| W2 | **AC-ED-A10 은 Handoff 문구(REORDER)와 달리 ADD 로 2개·8개 Journey 의 SELECT 수를 비교한다.** `prepared − 엔티티 쓰기 수` 라는 간접 지표이기도 하다. | REORDER 경로의 N+1 은 이 테스트가 직접 보지 못한다(UPDATE 는 변경 행에 비례해 허용). 낮은 위험 |

### 9.5 재현성 (flaky 검사)

`--rerun-tasks` 없이 같은 명령을 연속 두 번 실행하면 둘째가 UP-TO-DATE 로 건너뛰어 의미가 없다. 그래서 `cleanTest` 로 테스트 태스크만 강제 재실행했다(컴파일 캐시는 그대로).

| 회차 | 명령 | 결과 |
|---|---|---|
| 1 | `./gradlew cleanTest test --tests "com.npjourney.journey.integration.JourneyEdit*" --tests "…JourneyItemComplete*" --tests "…JourneyLive*"` | BUILD SUCCESSFUL 1m 3s |
| 2 | 같은 명령 | BUILD SUCCESSFUL 1m 2s, 11개 클래스 **149건 통과 / 실패 0 / 오류 0 / skipped 0** |

여기에 9.1 의 전체 실행 2회(3050건 모두 통과)까지 합쳐 같은 통합 테스트를 총 4회 돌렸고 결과가 모두 같다. flaky 없음.

### 9.6 신규 테스트 클래스별 결과 (651건, 전부 통과)

| 클래스 | 건수 | 클래스 | 건수 |
|---|---|---|---|
| `EditDependencyRulesTest` | 21 | `JourneyEditPreviewIntegrationTest` | 57 |
| `EditOperationApplierTest` | 26 | `JourneyEditApplyIntegrationTest` | 35 |
| `EditOperationValidatorTest` | 33 | `JourneyEditCandidatesIntegrationTest` | 7 |
| `EditPlannerTest` | 36 | `JourneyEditCommitBoundaryIntegrationTest` | 5 |
| `JourneyEditOrchestratorTest` | 31 | `JourneyEditContractIntegrationTest` | 7 |
| `LiveItemSelectorTest` | 14 | `JourneyEditSecurityIntegrationTest` | 10 |
| `FixedOrderSchedulerTest` | 19 | `JourneyEditStepEIntegrationTest` | 11 |
| `JourneyEditEntityMethodsTest` | 12 | `JourneyEditStepESaturationIntegrationTest` | 1 |
| `JourneyEditServiceTest` | 38 | `JourneyEditStepETimeoutIntegrationTest` | 1 |
| `JourneyEditReasonGuardTest` | 12 | `JourneyItemCompleteIntegrationTest` | 6 |
| `EditedRunnerTest` | 18 | `JourneyLiveIntegrationTest` | 9 |
| `EditedListenerTest` | 8 | `JourneyEditControllerWebMvcTest` | 155 |
| `JourneyEditContractFilesTest` | 79 | | |

(파라미터화 테스트가 있어 4장 AC 표의 메서드 수와 건수는 다르다.)

### 9.7 변이 점검 (스크래치 복사본, 원본 불변)

- 방법: `server/` 에서 `build`·`.gradle` 을 뺀 복사본을 저장소 밖에 만들고(계약 JSON 은 상대 경로 `../docs/contracts` 를 읽으므로 같은 위치에 복사), 변이를 하나씩 넣어 관련 클래스만 실행한 뒤 원본 소스로 되돌렸다. 기준선(무변이)은 단위 계층 402건 0 실패, 통합 계층 149건 0 실패였다.
- "단위 계층" = `journey.edit.*`, `JourneyEdit*`(service), `Edited*`(event), `FixedOrderSchedulerTest`, `JourneyEditControllerWebMvcTest`, `JourneyEditEntityMethodsTest`(402건). "통합 계층" = 9.5 의 149건.

| # | 변이 (위치) | 단위 계층 | 통합 계층 | 죽인 테스트(대표) |
|---|---|---|---|---|
| ① | restMin 유도를 0 으로 고정 (`EditPlanner.restMinOf`) | **검출 8** | (미실행) | `EditPlannerTest` R1 ×2·R2 ×2·C2·C6·T3, `JourneyEditOrchestratorTest` A1·P3 |
| ② | 완료 접두 동결 해제: 완료 항목 REMOVE 허용 (`EditOperationApplier.requireEditableIndex` 의 `completed()` 가드 제거) | **검출 2** | **검출 5** | `EditOperationApplierTest` C1·C6, Preview 통합 C1·C6, Apply 통합 C1·C3, `JourneyItemCompleteIntegrationTest` M7·C7, `JourneyEditContractIntegrationTest` F3 |
| ③ | `deltaReturnMin` 부호 반전 (`EditPlanner.plan`) | **검출 2** | **검출 13 이상** | `EditPlannerTest` R5, `JourneyEditOrchestratorTest` P3·P7, Preview 통합 expectations 행 |
| ④ | `overAvailableTime` `>` 를 `>=` 로 (`EditPlanner.plan`) | **검출 1** | **검출 1** | `EditPlannerTest` R6, `JourneyEditPreviewIntegrationTest` R6(경계 3행) |
| ⑤ | preview 만 변경이 있는데 `after=before` 로 응답 (`JourneyEditOrchestrator.previewEdit`, unchanged 판정 반전) | **검출 1** | **검출 24** | `JourneyEditOrchestratorTest` P3·P7, `JourneyEditPreviewIntegrationTest` P1·P3 전 연산 종류·expectations 행 |
| ⑥ | `updateReasons` 의 `hasEditLog` 가드 제거 (`JourneyService`) | **검출 1** | **검출 1** | `JourneyEditReasonGuardTest` S11, `JourneyEditStepEIntegrationTest` S4 |
| ⑦ | `runEdited` 의 최신 리비전 비교 제거 (`isSuperseded` 항상 false) | **검출 4** | **생존** (149건 통과) | `EditedRunnerTest` S6 ×4. 통합은 W1 참조 |
| ⑧ | JRN-06 current 판정 `arrival ≤ now` 를 `arrival < now` 로 (`LiveItemSelector.isStayingAt`) | **검출 1** | **생존** (149건 통과) | `LiveItemSelectorTest` L1(`now == arrival`). 통합은 실시계 픽스처라 경계를 못 맞춘다 |

- **검출 8/8, 전체 스위트 기준 생존 0.** ⑦·⑧ 은 통합 계층만 보면 생존하지만 단위 계층이 명시적으로 죽인다(⑧ 은 설계상 통합이 못 보는 경계이고, ⑦ 은 W1 의 약점).
- ② 변이의 주의: `completed()` 가드가 없어도 `index < frozenCount` 가드가 400 을 내므로 상태 코드는 같다. 메시지(`완료한 항목은 …` vs `완료한 항목보다 앞선 …`) 단언이 있어서 죽였다. 메시지 단언을 약화하면 이 변이는 살아남는다.
- ⑤ 변이는 요청의 예시("unchanged 판정 반전")를 EditPlanner 안에서 하면 미리보기와 적용이 같이 틀어져 P3 이 오히려 못 잡으므로, 미리보기 응답 조립 한 곳만 바꾸는 형태로 구현했다(적용은 정상).
- ① 은 통합 계층을 돌리지 않았다(단위 8건이 이미 검출, 통합 R1 이 같은 관계를 DB 로 본다).
- 점검 후 원본: `git status --short` 비어 있음, `git diff` 비어 있음.

### 9.8 기존 테스트 무변경 · 범위 점검

- `git diff --name-status 5be3c7f...HEAD -- server/src/test | grep -v "^A"` → **빈 출력**(변경·삭제 0, 전부 Added 31개 파일).
- `git diff --name-status 5be3c7f...HEAD -- server/src/main` 의 비-Added 는 `Journey`·`JourneyItem`·`JourneyCreatedEventListener`·`ReasonGenerationRunner`·`JourneyRepository`·`JourneyService`·`JourneyEngine` 7개(Handoff 2.4·2.5 의 추가 지점)이고 `build.gradle`·`application.yml`·`pipeline/{dto,port,fake,orchestration}` 변경은 없다.
- `JourneyEngine` diff 에 AC-G3 금지 문자열(`HashMap`·`HashSet`·`groupingBy`·`parallelStream`·`Random`·`now(`·`ZoneId`·`Clock`) 추가 행 0건.

### 9.9 계약 파일 정합 (F1~F4·X3)

- `docs/contracts` 6개(`edit.preview`·`edit.apply`·`item.candidates`·`item.complete`·`item.uncomplete`·`journey.live`)가 존재하고 `JourneyEditContractFilesTest` 79건(F1·F2·F4·X3, 예시의 휴식 관계식·`deltaReturnMin`·`+09:00`·`overAvailableTime` 변형) 통과.
- `JourneyEditContractIntegrationTest` 7건(F3: 실제 응답 `data` 키 집합 = 계약 예시, 오류 예시 `code`·`message` = 2.7 표·`ErrorCode`) 통과. 기존 계약(`journey.create/get/list/status/memo`) 키 집합 불변(X3) 통과.

### 9.10 이미 알려진 한계

1. 9.2 의 미커버 분기는 방어 코드·이중 방어이며 기능 AC 와 무관하다. `EditPlanner` L166(`transport == null`)은 DB 제약상 도달 가능한지 오케스트레이터 확인이 필요하다.
2. W1·W2(9.4). 둘 다 AC 자체는 단위 계층에서 증명된다.
3. 변이 ⑧ 은 통합 계층이 실시계라 경계(`now == arrival`)를 못 본다. 설계상 단위(L1)가 담당한다.
4. `JourneyEditServiceTest`(885줄)·`JourneyEditOrchestratorTest`(803줄)가 파일 크기 권장 800줄을 약간 넘는다. 규칙상 테스트는 정당화되면 허용이다.
5. 레지스트리·잠금은 단일 인스턴스 가정(ADR-0061·0062)이며 다중 인스턴스 검증은 범위 밖이다.

### 9.11 QA Verdict

```
[QA Verdict] PASS
- 테스트: 3050/3050 passed (기존 2399 + 신규 651), 실패 0, 오류 0, skipped 0, @Disabled 0 - check 2회 연속 GREEN
- 커버리지: journey/edit 99.2/94.1, journey/service 99.2/90.7, journey/event 97.4/95.2,
            journey/controller 100/100, pipeline/engine 98.8/99.0 (LINE/BRANCH %), 전체 98.7/95.5, 게이트 통과
- 필수 AC: 80개 중 77개 직접 매핑·통과, X1·X2·X4 는 회귀·게이트(전체 GREEN·check 로 증명) - 누락 0
- 재현성: 통합 149건 2회(+전체 2회) 동일 결과, flaky 없음
- 변이 점검: 8/8 검출(⑦·⑧ 은 통합 계층 생존, 단위 계층이 검출), 원본 불변 확인
- 기존 테스트 변경 0, 계약 6개 정합 통과
- 실패 항목: 없음. 권고만 있음(W1 S6 통합 단언 보강, W2 A10 REORDER 보강, 미커버 방어 분기)
- 증거 보고서: docs/design/handoff/edit.tdd.md
```
