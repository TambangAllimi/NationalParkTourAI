# TDD Evidence: journey-read (Step E 비동기 후속 실행 + JRN-02~05) — S3a·S3b RED

- 슬라이스: `journey-read` / 단계: **S3a**(단위·WebMvc·계약·구조·AsyncConfig, Docker 불필요) + **S3b**(통합·지원 클래스, Docker 필요) / 작성: backend-qa-testing-agent
- 입력: `journey-read.handoff.md` 2장(시그니처)·6장(AC-JR-*)·7.3(가정)·8.2(파일 표)·8.3(커버리지)·8.7(기존 테스트 영향), `docs/contracts/journey.{get,list,status,memo,create}.json`
- 이 파일은 RED 증거다. S7(VERIFY)이 GREEN·커버리지를 채운다.
- 수정하지 않은 것: `server/src/main/**` 일체, `build.gradle`, `docs/contracts/**`, `docs/adr/**`, `journey-read.handoff.md`, `web/`. `@Disabled`·`assumeTrue` 신규 사용 0건(기존 `JourneyCreateTransactionIntegrationTest#noConnectionIsHeldDuringExternalCalls` 의 `assumeTrue` 는 이번 작업 이전부터 있던 것). 새 의존성 0건(Awaitility 없음).

## 0. 총괄 요약 (S3b 종료 시점)

| 항목 | 값 |
|---|---|
| 전체 테스트 | **2226** (`./gradlew test` 전체 1회) — 통과 **2042** / 실패(RED) **184** / 오류 0 / 건너뜀 0 |
| RED 184 의 내역 | S3a **103** + S3b **81**(신규 통합 80 + 의미를 바꾼 기존 `JourneyCreateIntegrationTest` AC-A10 1). **기존 테스트의 새 회귀 0건** |
| 전체 AC(`AC-JR-*`) | **90**개(A 20, G 7, L 8, S 6, M 7, T 4, W 9, C 7, E 8, D 10, X 4) |
| AC 상태 | RED 를 포함하는 AC **57** / RED 없이 이미 GREEN 인 AC **32**(E1~E8, D1~D10, C1·C2·C3·C5·C6·C7, W1·W4·W7·W8, S3, M5, X2, X3) / S7 에서만 검증 가능한 AC **1**(X4 = `./gradlew check`) |
| 통합 신규 | 지원 3(`Eventually`·`QueryCounter`·`JourneyDbFixtures`) + 스텁 교체 1(`ScriptableReasonGeneration`) + 신규 통합 테스트 클래스 7 + 스텁 계약 단위 테스트 1, 신규 **116** 케이스(RED 80 / GREEN 36) |
| RED 판정 | 무효 RED(컨텍스트 로드 실패·Testcontainers 오류·NoSuchBean·픽스처 SQL 오류) **0건**. 60건의 500 응답은 모두 `UnsupportedOperationException("S4")` 이다(10.2) |
| 테스트 자체의 검증 | **저장소 밖** 참조 구현(S4 본문을 최소 구현한 복사본)에서 `journey.integration.*` **186/186 GREEN**(3회 반복), 변이 2종(시각 정규화 제거, `@DynamicUpdate` 제거)에서 해당 테스트가 RED(14절) |

알려진 한계는 16절에 모았다.

## 1. 작성·수정한 테스트 파일

신규 9개(합계 346 케이스, 파라미터 호출 포함), 수정 3개.

| 파일 | 종류 | 케이스 수 | AC |
|---|---|---|---|
| `journey/event/ReasonGenerationRunnerTest` | 단위(포트 스텁 + `JourneyService` mock, 래치) | 41 | A1·A2 단위, A3~A6, A10 단위, A11, A12, A14, A15, A16 |
| `journey/event/JourneyCreatedEventListenerTest` | 단위(Mockito) | 7 | A16, A17 |
| `journey/service/JourneyReadServiceTest` | 단위(Repository·협력자 mock) | 43 | G, L3, S1·S2·S4·S6, W9, M3·M7, A12, A13, A18 |
| `journey/entity/JourneyMutationMethodsTest` | 단위(Spring 없음) | 39 | E1~E8 |
| `journey/dto/JourneyReadDtoTest` | Bean Validation + Jackson | 21 | S3, M2~M5, C3 키 집합 |
| `journey/controller/JourneyManageControllerWebMvcTest` | `@WebMvcTest` | 104 | W1, W4, W5(헤더), W7, W8, S3, M2~M5, L4, C4(WebMvc), C5 |
| `journey/contract/JourneyReadContractFilesTest` | 계약 파일 | 50 | C1~C3, C5~C7 |
| `journey/JourneyReadDependencyRulesTest` | 소스 스캔 + 리플렉션 | 36 | D1~D8 |
| `common/config/AsyncConfigTest` | `ApplicationContextRunner` | 5 | D9 |
| `journey/service/JourneyServiceTest` (수정) | 단위 | 6 | 기존 S1~S5 유지 + S1 에 `publishEvent` 1회(InOrder, 이벤트 필드), S3 에 `verifyNoInteractions(eventPublisher)` 추가 |
| `pipeline/orchestration/OrchestrationDependencyRulesTest` (수정) | 소스 스캔 | 27 | `controllerImportsOnlyOrchestratorFromPipeline` 만 파일별 분기(JourneyController → `containsOnly`, 그 외 → `isEmpty`) |
| `journey/dto/JourneyResponseDtoTest` (추가) | 단위 | 46(기존 32 + T1 14) | T1 |

모든 `@DisplayName` 이 `AC-JR-{그룹}{번호}` 로 시작한다(기존 파일 수정분은 기존 표기 유지).

## 2. 실행 증거

환경: Windows, JDK 21, Gradle 9.7.1, Docker 불필요(이번 대상은 `@SpringBootTest` 없음).

| 명령 | 결과 |
|---|---|
| `cd server && ./gradlew compileTestJava` | 성공(컴파일 오류 없음) |
| `./gradlew test --tests "com.npjourney.journey.event.*" --tests "…entity.*" --tests "…dto.*" --tests "…service.*" --tests "…controller.*" --tests "…contract.*" --tests "com.npjourney.journey.JourneyReadDependencyRulesTest" --tests "com.npjourney.common.config.*" --tests "com.npjourney.pipeline.orchestration.*"` | **579개 중 통과 476 / 실패 103 / 오류 0 / 건너뜀 0** |

- 실패 103개는 모두 새로 만들었거나 일부러 추가한 테스트다. 수정하지 않은 기존 테스트의 새 실패는 **0건**이다(`JourneyControllerWebMvcTest` 27, `JourneyCreateContractFileTest` 12, `JourneyDomainMethodsTest` 18, `pipeline.orchestration.*` 중 수정 외 전부 통과).
- 개선된 `OrchestrationDependencyRulesTest#controllerImportsOnlyOrchestratorFromPipeline`(AC-G4) 는 `JourneyManageController`(pipeline import 없음) 때문에 수정 전 단언으로는 실패하던 것이 이번 수정으로 GREEN 이다.

### 2.1 클래스별 집계

| 클래스 | 전체 | 통과 | RED: UOE("S4") | RED: 단언 실패 |
|---|---|---|---|---|
| `ReasonGenerationRunnerTest` | 41 | 1 | 40 | 0 |
| `JourneyCreatedEventListenerTest` | 7 | 0 | 7 | 0 |
| `JourneyReadServiceTest` | 43 | 2 | 41 | 0 |
| `JourneyMutationMethodsTest` | 39 | 39 | 0 | 0 |
| `JourneyReadDtoTest` | 21 | 21 | 0 | 0 |
| `JourneyManageControllerWebMvcTest` | 104 | 103 | 0 | 1 |
| `JourneyReadContractFilesTest` | 50 | 50 | 0 | 0 |
| `JourneyReadDependencyRulesTest` | 36 | 36 | 0 | 0 |
| `AsyncConfigTest` | 5 | 5 | 0 | 0 |
| `JourneyServiceTest`(수정) | 6 | 5 | 0 | 1 |
| `OrchestrationDependencyRulesTest`(수정) | 27 | 27 | 0 | 0 |
| `JourneyResponseDtoTest`(추가) | 46 | 33 | 7 | 6 |
| 기존 무수정 `journey.*`·`pipeline.orchestration.*` | 154 | 154 | 0 | 0 |
| **합계** | **579** | **476** | **95** | **8** |

### 2.2 유효한 RED 판정

- **컴파일·문법·의존성·설정 오류로 인한 무효 RED 는 0건.** 실패 103건을 전부 분류했다.
- UOE 95건: 호출 경로에서 `UnsupportedOperationException("S4")` 가 발생(`ReasonGenerationRunner.run/toTimeline/toReasonMap`, `JourneyCreatedEventListener.onJourneyCreated`, `JourneyService.get/listByUser/changeStatus/updateMemo/updateReasons/failReasons`, `ReasonGenerationEvents.failed`, `ResponseTimes.toSeoul`). "예외가 나가면 안 된다"류 단언(`doesNotThrowAnyException`, `isInstanceOf(BusinessException)`)도 UOE 로 실패하며, `toTimeline` 변환 불가 테스트는 `isNotInstanceOf(UnsupportedOperationException)` 를 함께 걸어 우연 통과를 막았다.
- 단언 실패 8건(구현 부재·정책 결함으로 값이 기대와 다름):

| 테스트 | 실패 사유 |
|---|---|
| `JourneyServiceTest#linksOwnerSavesAndConvertsReturnedEntity` (AC-S1 + A9) | `publishEvent` 가 호출되지 않음(`save` 가 아직 이벤트를 발행하지 않는다) — VerificationInOrderFailure |
| `JourneyResponseDtoTest` AC-JR-T1 6건 | 오프셋이 `Z`/`+00:00`/`-05:00` 그대로(`from` 정규화 미구현): 전 시각 오프셋, 같은 값의 KST 문자열, returnArrivalTime, 항목 단독 `from`, null·startDate(KST 날짜), 마지막 출발 null |
| `JourneyManageControllerWebMvcTest#rejectsInvalidStatusQuery` `status=""` | **프로덕션/설계 결함(5절 #1)**: 기대 400, 실제 200 |

## 3. RED 에서 이미 통과하는 것 (Handoff 8.1 S3 행의 "이미 통과해야 하는 것" 대조)

| AC | 테스트 | 결과 | 근거 |
|---|---|---|---|
| D1~D8 | `JourneyReadDependencyRulesTest` 36 | 통과 | S2 가 구조·어노테이션·패키지 규칙을 이미 만족 |
| D9 | `AsyncConfigTest` 5(기본값, 프로퍼티 override, 접두사, 거절, `@EnableAsync`) | 통과 | `AsyncConfig` 는 S2 에서 완성(값이 상수·프로퍼티) |
| E1~E6, E8 | `JourneyMutationMethodsTest`(기존 도메인 메서드) | 통과 | 기존 메서드의 커버가 목적이라 즉시 GREEN 이어도 됨 |
| E7 | `@DynamicUpdate` 존재, public setter·필드 0 | 통과 | S2 가 추가 |
| C1~C3, C5~C7 | `JourneyReadContractFilesTest` 50 | 통과 | 계약 JSON 은 오케스트레이터가 이미 작성 |
| (새 DTO 검증) S3·M2~M5, C3 키 | `JourneyReadDtoTest` 21 | 통과 | DTO 는 어노테이션만이라 S2 에서 완성 |
| AC-G4(개정) | `OrchestrationDependencyRulesTest#controllerImportsOnlyOrchestratorFromPipeline` | 통과 | 8.7 의 의도된 갱신 |
| W1, W4, W5(헤더), W7, W8, S3, M2~M5, C4(WebMvc), C5 | `JourneyManageControllerWebMvcTest` 103 | 통과 | **컨트롤러가 S2 에서 위임 로직까지 완성**돼 있어 `JourneyService` mock 으로는 RED 가 될 수 없다. 특성(characterization) 테스트로서 S4 이후 컨트롤러 변경을 지킨다. 단 `status=""` 1건은 RED(5절 #1) |
| A12·A13(c)·A18 일부, A14 상수 | `MAX_REASON_LENGTH==500`, `ReasonGenerationEvents.EVENT_TYPE`, `failReasons` `REQUIRES_NEW` 리플렉션 | 통과 | 상수·어노테이션 |
| T1 보호 | `JourneyResponseDtoTest#doesNotMutateEntityTimes` | 통과 | 엔티티 불변은 현재도 참(회귀 보호용) |
| 기존 S1~S5(save) | `JourneyServiceTest` 5 | 통과 | 단언 약화 없음 |

## 4. AC → 테스트 매핑표 (이번 단계분)

상태: RED(UOE) / RED(단언) / GREEN. "GREEN 증거"는 S4/S5/S7 이 채운다. 통합 AC 는 S3b 가 추가한다.

| AC | 테스트 (클래스#메서드) | 상태 | 실패 사유 / 비고 |
|---|---|---|---|
| A1 (단위) | `ReasonGenerationRunnerTest#savesReasonsBySeqNo`, `#logsOneInfoLineOnSuccess` | RED(UOE) | `run` |
| A2 (단위) | `ReasonGenerationRunnerTest#savesOnlyReturnedSlots` | RED(UOE) | |
| A3 | `#recordsPortFailureCause`(6: LLM_CALL_FAILED, BusinessException 다른 코드 2, RuntimeException, ISE, Error), `#recordsFailureWhenPortReturnsNull`, `#restoresInterruptFlagAndRecordsPortError` | RED(UOE) | 원인 매핑·인터럽트 플래그 복원 |
| A4 (단위) | `#warnsWithoutExceptionMessage`, `#warnsWithErrorCodeName` | RED(UOE) | INFO 이상 로그만 검사(DEBUG 스택트레이스 제외, 2.11) |
| A5 | `#recordsEmptyResult`(빈 목록·공백뿐·미지 seqNo 만) | RED(UOE) | |
| A6 (단위) | `#cancelsHangingPortAndRecordsTimeout`, `#remainsUsableAfterTimeout` | RED(UOE) | 래치 `hang` + 100ms 타임아웃, 인터럽트 수신 확인, `assertTimeoutPreemptively` 로 행 방지 |
| A9 (단위 부분) | `JourneyServiceTest#linksOwnerSavesAndConvertsReturnedEntity`(S1 확장), `#propagatesPersistenceFailure`(S3 확장) | RED(단언) / GREEN | publishEvent 미호출. 저장 실패 시 이벤트 0회는 현재도 참 |
| A10 (단위 부분) | `#passesTimelineFromSnapshotAndEmptyCandidates` | RED(UOE) | 트랜잭션·가상 스레드는 통합(S3b) |
| A11 | `#convertsHeaderFields`, `#convertsSlots`, `#fallsBackToLastSlotDeparture`, `#treatsNullDurationAsZeroStay`, `#rejectsUnconvertibleSnapshot`(3), `#recordsInvalidTimelineWithoutCallingPort`(3) | RED(UOE) | |
| A12 | `ReasonGenerationRunnerTest#worksWithoutSecurityContext`, `JourneyReadServiceTest#updateReasonsDoesNotUseCurrentUser`, `#failReasonsDoesNotUseCurrentUser` | RED(UOE) | |
| A13 (a~d) | `JourneyReadServiceTest#updateReasonsTouchesOnlyMappedItems`, `#updateReasonsIgnoresUnknownSeqNo`, `#updateReasonsMarksDone`, `#updateReasonsReturnsQuietlyWhenJourneyMissing` | RED(UOE) | |
| A14 ①~⑤ | `ReasonGenerationRunnerTest#dropsUnknownSeqNos`, `#stripsAndDropsBlankReasons`, `#truncatesAtFiveHundredCharacters`(500/501), `#keepsFirstValueForDuplicateSeqNo`, `#returnsEmptyMapWhenNothingRemains`, `#normalizesPortResultBeforeSaving` | RED(UOE) | `#maxReasonLengthIsFiveHundred` 는 GREEN |
| A15 | `#recordsSaveFailure` | RED(UOE) | |
| A16 | `ReasonGenerationRunnerTest#doesNotPropagateDoubleFailure`(3), `JourneyCreatedEventListenerTest#doesNotPropagateDoubleFailure`, `#doubleFailureLogsNoError` | RED(UOE) | |
| A17 | `JourneyCreatedEventListenerTest#submitsEventToRunner`, `#recordsExecutorRejected`(TaskRejected·ISE·RuntimeException), `#warnsOnceWithoutSensitiveValues` | RED(UOE) | |
| A18 (단위) | `JourneyReadServiceTest#failReasonsMarksFailedAndWritesOneEventLog`, `#failReasonsKeepsRecommendReasons`, `#failReasonsWritesNothingWhenJourneyMissing`, `#buildsFailedEventForEveryCause`(7), `#eventTypeConstant`, `#failReasonsRequiresNewTransaction` | RED(UOE) 4종 / GREEN 2종 | 상수·`REQUIRES_NEW` 리플렉션은 GREEN |
| G (서비스) | `JourneyReadServiceTest#getLoadsChecksOwnerThenConverts`, `#getThrowsNotFoundBeforeOwnerCheck`, `#getPropagatesForbidden`, `#getPassesNullOwnerToAssertOwner` | RED(UOE) | 404 가 403 보다 먼저, 소유자 null → `assertOwner(null)` |
| L2·L3·L5 (서비스) | `#listWithoutFiltersUsesTokenUser`, `#listWithStatusUsesStatusQuery`, `#listReturnsEmptyList`, `#listWithSameUserIdReturnsOwnList`, `#listWithOtherUserIdIsForbidden`, `#listWithBlankUserIdIsBadRequest`(4) | RED(UOE) | 공백은 소유권 검사·쿼리 전 400 |
| L4 | `JourneyManageControllerWebMvcTest#rejectsInvalidStatusQuery`(DONE, planning, 계획중, "") | 3 GREEN / **`""` RED(단언)** | 5절 #1 |
| S1·S2·S4·S6 | `#changeStatusUsesDirtyChecking`, `#changeStatusReportsItemCount`, `#changeStatusRejectsInvalidTransition`, `#changeStatusChecksOwnerBeforeTransition`, `#changeStatusNotFound` | RED(UOE) | `save` 비호출, `itemCount==items.size()` |
| S3 | `JourneyManageControllerWebMvcTest#rejectsInvalidStatusBodies`(5), `#statusNullMessageMatchesContract`(2), `JourneyReadDtoTest` status 4종 | GREEN | 계약 400.statusNull 과 같은 문구 |
| W9 | `#changeStatusDoesNotMutateWhenForbidden`, `#updateMemoDoesNotMutateWhenForbidden`, `#mutationsWithNullOwnerAreForbidden` | RED(UOE) | 403 이면 엔티티 불변·flush 없음 |
| M3·M7 | `#updateMemoFlushesBeforeConverting`(InOrder + flush 시 updatedAt 반영), `#updateMemoClearsWithNull`, `#updateMemoKeepsBlankValues`, `#updateMemoNotFound` | RED(UOE) | |
| M2·M4·M5 | `JourneyManageControllerWebMvcTest#memoTooLongMatchesContract`, `#memoAtLimitIsAccepted`, `#emojiOverLimitIsRejected`, `#rejectsMalformedMemoBodies`(3), `JourneyReadDtoTest` 경계 | GREEN | |
| T1 | `JourneyResponseDtoTest` AC-JR-T1 14건(오프셋 혼합 Z/+00:00/-05:00/+09:00, 순간 불변, returnArrival, null, startDate, 항목 단독, 엔티티 불변, `ResponseTimes` 직접 7) | RED 13(UOE 7 + 단언 6) / GREEN 1 | `ResponseTimes` UOE, `from` 정규화 미구현 |
| W1 | `JourneyManageControllerWebMvcTest#withoutTokenIsUnauthorized`(4), `#badTokensAreUnauthorized`(4×8), `#unauthorizedTakesPrecedenceOverValidation` | GREEN | 서비스 상호작용 0 |
| W4 | `#rejectsNonUuidJourneyId`(GET/PATCH/PUT × 4 값), `#invalidIdMatchesContract` | GREEN | 5절 #2 참고 |
| W5 (헤더) | `#userIdHeaderAloneDoesNotAuthenticate`(4) | GREEN | 토큰 없이 헤더만 → 401 |
| W7 | `#detailDelegatesAndWraps`, `#listDelegatesQueryParameters`, `#listBlankUserIdIsRejectedByService`, `#statusDelegatesBodyStatus`, `#memoDelegatesBodyMemo`, `#mapsBusinessExceptions`(9), `#mapsUnexpectedExceptionTo500`(4) | GREEN | |
| W8 | `#successBodyDoesNotLeak`(4), `#forbiddenBodyDoesNotLeak`(4) | GREEN | |
| C4 (WebMvc) | `#responseEqualsContractExample`(7: get 200·pending·failed, list 200·empty, status, memo) | GREEN | 계약 예시에서 DTO 를 만들어 응답 JSON 이 예시와 값까지 같음 |
| C1~C3, C5~C7 | `JourneyReadContractFilesTest` 50 | GREEN | C5 의 "실제 응답" 은 WebMvc `#mapsBusinessExceptions`·`#memoTooLongMatchesContract` |
| D1~D8 | `JourneyReadDependencyRulesTest` 36 | GREEN | D10 은 S3b |
| D9 | `AsyncConfigTest` 5 | GREEN | 기본 풀 2·큐 50·`step-e-`, 프로퍼티 1/0, 포화 시 `TaskRejectedException` |
| E1~E8 | `JourneyMutationMethodsTest` 39 | GREEN | |
| G4(개정) | `OrchestrationDependencyRulesTest#controllerImportsOnlyOrchestratorFromPipeline` | GREEN | 개정 전 단언은 실패 상태였음 |

## 5. 프로덕션·Handoff 에 대한 발견 (코드 수정 없이 보고)

1. **[Phase A · 컨트롤러/설계] `GET /journeys?status=` (빈 문자열)이 400 이 아니라 200 이다.**
   - 재현: `JourneyManageControllerWebMvcTest#rejectsInvalidStatusQuery` 의 `status=""` 케이스. 응답 `{"success":true,"data":[],"error":null}`.
   - 원인: Handoff 2.6 의 `@RequestParam(required = false) JourneyStatus status` 에서 Spring 의 `StringToEnum` 이 빈 문자열을 `null` 로 변환해 "필터 없음"으로 처리한다. AC-JR-L4("`DONE`, `planning`, `계획중`, 빈 문자열 → 400")와 2.1/5장 입력 검증 표("정확히 3값")와 어긋난다.
   - 제안: 컨트롤러에서 `status` 를 `String` 으로 받아 `JourneyStatus.valueOf`(대소문자 구분) 실패 시 `BusinessException(INVALID_REQUEST)` 로 바꾸거나, 빈 값 변환을 막는 방식. 서비스 시그니처(`JourneyStatus statusOrNull`)는 그대로 둘 수 있다. 이 슬라이스 밖 파일 변경은 없다.
   - 검증: 이 한 가지만 바꾼 임시 참조 구현에서 해당 테스트가 GREEN 이 되었다(아래 6절).
2. **[관찰 · 낮음] `UUID.fromString` 은 마지막 그룹이 짧은 값(`7c9e6679-7425-40de-944b-e07fc1f90ae`, 35자)도 유효한 UUID 로 받는다.** W4 의 "UUID 형식 아님 → 400" 은 `abc`·`1234`·`not-a-uuid`·`zzzzzzzz-zzzz-…` 로 검증했고, 이런 near-miss 는 400 이 아니라 404 가 된다(서비스 조회 결과 없음). Handoff 에 near-miss 요구가 없어 테스트에서 제외했다. 엄격한 형식이 필요하면 정규식 검증을 Handoff 에서 정한다.
3. **[Handoff 해석 · 정보] `toTimeline` 의 변환 불가 예외 타입이 명시돼 있지 않다**(2.6: "NullPointerException(필수 시각 null)·items 비어 있음·timing null"). 테스트는 "RuntimeException 이되 UOE 가 아님"으로만 단언하고, 러너 단위에서 `INVALID_TIMELINE` + 포트 비호출로 행동을 고정했다.
4. **[Handoff 해석] A16 "WARN 1줄만".** 단일 실패(포트 예외, `failReasons` 성공)는 `journey.reason.failed` WARN 정확히 1줄로 단언했다. 이중 실패(failReasons 도 예외)는 "예외 비전파 + WARN 1줄 이상 + ERROR 없음"으로 단언했다(두 번째 실패를 별도 줄로 남기는 구현을 막지 않기 위함). 리스너는 `journey.reason.rejected` 1줄을 단언했다.
5. **[Handoff 해석] A14 의 ②·④ 결합 순서**(빈 값이 먼저 오고 같은 seqNo 의 유효 값이 뒤에 오는 경우)는 Handoff 가 정하지 않아 단언하지 않았다. 규칙 ①~⑤ 를 각각 독립으로 단언했다.
6. **[테스트 작성 주의] AssertJ 의 `OffsetDateTime isEqualTo` 는 순간만 비교한다.** 오프셋까지 같은지는 `toString()` 비교나 `getOffset()` 으로 단언해야 한다(T1 은 그렇게 했고 오프셋 단언이 RED 의 근거다). S3b 의 T2·T3(통합)도 문자열 접미사/오프셋으로 단언할 것.
7. Handoff 의 의심스러운 지시문(검증 생략·규칙 무시 등)은 발견하지 못했다. 문서의 검증 명령은 `./gradlew compileTestJava`, `./gradlew test --tests ...` 로 번역해 실행했다.

## 6. 테스트 자체의 검증 (참조 구현으로 GREEN 가능성 확인)

RED 만으로는 "기대값이 틀려서 영원히 실패하는 테스트"를 구분할 수 없으므로, **저장소 밖**(세션 scratchpad 의 `ref/` 복사본)에서 `server/src/main` 을 복사해 S4 본문을 최소한으로 구현하고 같은 명령을 실행했다.

- 구현 범위: `ResponseTimes`, `from` 정규화, `JourneyService` 6개 메서드 + 이벤트 발행, `ReasonGenerationEvents.failed`, `ReasonGenerationRunner`(가상 스레드 + `Future.get(timeout)`), `JourneyCreatedEventListener`, 컨트롤러의 `status` 문자열 파싱(5절 #1).
- 결과: **579개 전부 통과**(실패 0, 오류 0). 이벤트·`AsyncConfig` 클래스는 3회 반복해도 안정(sleep 의존 없음, 래치 기반).
- 이 복사본은 저장소 변경이 아니며 커밋 대상이 아니다. 필요하면 S4 구현자의 참고용이다.

## 7. S3b 로 미룬 AC (S3b 에서 모두 작성 — 9~12절)

S3a 가 미룬 지원 클래스·통합 AC(A1~A10·A13~A15·A18~A20, G1~G7, L1~L8, S1~S5, M1~M6, T2~T4, W2·W3·W5·W6, C4·C5, D10, X, 8.7 의 AC-A10 교체)는 아래 9~12절에서 다룬다.

## 8. 실행 명령 (S4/S5 참고)

```
cd server
./gradlew compileTestJava
./gradlew test --tests "com.npjourney.journey.event.*" --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.dto.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*" --tests "com.npjourney.journey.JourneyReadDependencyRulesTest" --tests "com.npjourney.common.config.*" --tests "com.npjourney.pipeline.orchestration.*"   # 이번 단계, Docker 불필요
./gradlew test --tests "com.npjourney.journey.integration.*"                                                                                                                                                                                                                  # S3b 이후, Docker 필요
./gradlew check
```

- S4 완료 기준(이 표의 RED 103건): 위 Docker 불필요 명령이 전부 GREEN. 단 5절 #1 은 컨트롤러 변경이 필요하다.
- RED 증거 체크포인트 커밋(`test: add reproducer for journey-read`)은 오케스트레이터 지시가 없어 남기지 않았다(작업 트리에만 있음).

---

# S3b — 통합 테스트·지원 클래스 (Docker 필요)

## 9. S3b 에서 작성·수정한 파일

`server/src/test/java/com/npjourney/journey/integration/`

| 파일 | 구분 | 케이스 | 담당 AC |
|---|---|---|---|
| `Eventually` | 지원(신규) | - | 6.0: 25ms 폴링·10초 한도·마지막 값을 담은 `AssertionError`, `holds` |
| `QueryCounter` | 지원(신규) | - | 6.0: Hibernate Statistics 를 런타임에 켬, `clear/preparedStatementCount/entityLoadCount/collectionFetchCount` |
| `JourneyDbFixtures` | 지원(신규) | - | 6.0: journey·journey_item 직접 삽입(소유자 null·한글 라벨·`reason_status`·`created_at/updated_at` INSERT 지정·UTC 시각·seq_no 임의 순서·`source` null) |
| `JourneyPortStubs` | 지원(수정) | - | `CountingReasonGeneration` → `ScriptableReasonGeneration`(+`StepEExecutorProbe`) 교체(13절) |
| `JourneyIntegrationSupport` | 지원(수정) | - | 필드 타입 교체, `@BeforeEach`+`@AfterEach` reset, `awaitReasonStatus`, JRN-02~05 호출 도우미, `NewJourney`, `assertResponseMatchesDatabase`, `assertSingleFailureEvent`, `fixtures`·`queries` |
| `ScriptableReasonGenerationTest` | 단위(신규, Spring 없음) | 8 | 게이트 계약(release 는 이후 호출도 통과, reset 은 대기자를 풀고 재무장, hang·인터럽트 기록) |
| `JourneyReadIntegrationTest` | 통합(신규) | 40 | G1~G7, T2~T4, W1~W6, L7, C4·C5 |
| `JourneyListIntegrationTest` | 통합(신규) | 15 | L1~L6, L8 |
| `JourneyStatusMemoIntegrationTest` | 통합(신규) | 29 | S1~S5, M1~M6, A20 |
| `JourneyStepEIntegrationTest` | 통합(신규) | 17 | A1~A5, A8, A10, A13~A15, A18, A19, D10 |
| `JourneyStepEDispatchIntegrationTest` | 통합(신규, `@MockitoBean ReasonGenerationRunner`) | 5 | A9 (a·b·c) |
| `JourneyStepETimeoutIntegrationTest` | 통합(신규, `reason-timeout=PT0.5S`) | 1 | A6 |
| `JourneyStepESaturationIntegrationTest` | 통합(신규, pool=1·queue=0) | 1 | A7 |
| `JourneyCreateIntegrationTest` | 기존(수정 1건) | 36 | AC-A10 의미 교체(아래) |

신규 116 케이스(= 8 + 40 + 15 + 29 + 17 + 5 + 1 + 1). 기존 통합 70 케이스(`JourneyCreate*` 5개 클래스)의 단언은 약화하지 않았다.

### 9.1 기존 파일에서 바꾼 줄과 이유(8.7)

| 파일·대상 | 바꾼 내용 | 이유 |
|---|---|---|
| `JourneyCreateIntegrationTest#doesNotRunStepE` → `#startsStepEAsynchronouslyWithClosedGate` (AC-A10) | `reasonGeneration.count() == 0` 단언을 "응답 `reasonStatus==PENDING` + `awaitCalls(1)` 후 `count()==1` + DB `reason_status==PENDING`" 으로 교체 | Step E 가 비동기로 호출되므로 "호출 0회"는 거짓이 된다(8.7). 단언을 느슨하게 한 것이 아니라 새 계약으로 바꾼 것이다 |
| `JourneyPortStubs`: `CountingReasonGeneration` 삭제, `ScriptableReasonGeneration`·`StepEExecutorProbe` 추가, 빈 정의 교체 | 8.7 표 | 기존 스텁은 `List.of()` 를 돌려줘 Step E 가 돌면 EMPTY_RESULT → FAILED 가 되고 게이트가 없었다 |
| `JourneyPortStubs.ConnectionProbe`: `ObjectProvider` 가 null 이어도 -1 을 돌려주도록 null 가드 1줄, `NOT_MEASURABLE` 가시성 package-private | 스텁 단위 테스트(Spring 없음)에서 쓰려고 | 동작 변화 없음 |
| `JourneyIntegrationSupport`: 필드 타입 교체, `@AfterEach` 추가, 도우미 추가 | 8.7 표 | 같은 클래스의 AC-A1·A3·R1·R2 단언은 한 줄도 바꾸지 않았다. 게이트가 기본 닫힘이라 `reason_status=PENDING` 단언이 결정적으로 통과함을 기존 통합 5개 클래스의 GREEN 으로 확인했다 |

## 10. S3b 실행 증거

환경: Windows, JDK 21, Gradle 9.7.1, Docker Desktop(Testcontainers `postgres:16`). 통합 컨텍스트는 4개(공유 1 + Dispatch + Timeout + Saturation).

### 10.1 명령과 집계

| 명령 | 결과 |
|---|---|
| `cd server && ./gradlew compileTestJava` | 성공 |
| `./gradlew test --tests "com.npjourney.journey.integration.*"` (3분 29초) | **186개 중 통과 105 / 실패 81 / 오류 0 / 건너뜀 0** |
| `./gradlew test` (전체, 4분 13초) | **2226개 중 통과 2042 / 실패 184 / 오류 0 / 건너뜀 0** |

클래스별(통합):

| 클래스 | 전체 | 통과 | RED | RED 사유 |
|---|---|---|---|---|
| `JourneyCreateIntegrationTest` | 36 | 35 | 1 | AC-A10: `awaitCalls(1)` 타임아웃(Step E 미실행) |
| `JourneyCreateConditions/Failure/Origin/Transaction…` (기존 4개) | 34 | 34 | 0 | - |
| `JourneyReadIntegrationTest` | 40 | 13 | 27 | UOE→500 |
| `JourneyListIntegrationTest` | 15 | 3 | 12 | UOE→500 |
| `JourneyStatusMemoIntegrationTest` | 29 | 8 | 21 | UOE→500 |
| `JourneyStepEIntegrationTest` | 17 | 1 | 16 | `Eventually` 타임아웃 11 · UOE(`failReasons`·`updateReasons`) 4 · `awaitCalls` 타임아웃 1 |
| `JourneyStepEDispatchIntegrationTest` | 5 | 3 | 2 | `WantedButNotInvoked`(커밋 후 `runner.run` 미호출) |
| `JourneyStepETimeoutIntegrationTest` | 1 | 0 | 1 | `Eventually` 타임아웃(워밍업 Journey 의 DONE 에 도달하지 못함 — Step E 미실행) |
| `JourneyStepESaturationIntegrationTest` | 1 | 0 | 1 | `awaitCalls(1)` 타임아웃 |
| `ScriptableReasonGenerationTest` | 8 | 8 | 0 | - |
| **합계** | **186** | **105** | **81** | |

전체 184 의 분해: S3a 103(`JourneyManageControllerWebMvcTest` 1, `JourneyResponseDtoTest` 13, `JourneyCreatedEventListenerTest` 7, `ReasonGenerationRunnerTest` 40, `JourneyReadServiceTest` 41, `JourneyServiceTest` 1) + S3b 81. S3a 의 103 은 S3a 증거(2.1)와 같은 테스트이며 이번에도 같은 이유로 실패한다. 이 184건 밖의 테스트는 모두 통과했다(기존 테스트의 새 회귀 0건).

### 10.2 유효한 RED 판정

- **컨텍스트 로드 실패·Testcontainers 오류·NoSuchBean·픽스처 SQL 제약 위반으로 인한 무효 RED 는 0건.** 첫 실행에서 81건의 실패 메시지를 전부 확인했다.
- 상태 코드가 기대와 달라(예: 200 기대, 500) 실패한 60건은 모두 서버 로그에 `UnsupportedOperationException: S4`(`GlobalExceptionHandler` 의 "처리되지 않은 예외")가 있다. 다른 예외 타입은 없다.
- Step E 가 일어나야 하는 테스트는 `save` 가 이벤트를 발행하지 않아서 `Eventually`(10초) 또는 `awaitCalls`(10초) 타임아웃의 `AssertionError` 로 실패한다. 이 테스트들은 RED 상태에서 건당 10초를 쓴다(통합 실행이 3분대인 이유).
- 가정 ③(풀 1·큐 0 이면 두 번째 제출이 즉시 거절됨)은 S3a 의 `AsyncConfigTest`(GREEN)와 참조 구현의 `JourneyStepESaturationIntegrationTest`(GREEN, `EXECUTOR_REJECTED` 1행)에서 확인했다. 거절되지 않고 대기하는 동작은 관찰되지 않았다.

### 10.3 RED 와 GREEN 구분

| 구분 | 테스트 |
|---|---|
| **GREEN(이미 통과해야 하는 것)** | 기존 통합 70건 전부(AC-A10 교체분 제외) · `ScriptableReasonGenerationTest` 8 · W1(토큰 없음 1 + 만료·위조 8) · W4(경로 UUID 형식 3) · C5(실제 400 invalidId 1) · S3(본문 검증 5) · M5(본문 형식 3) · L4 의 3값(`DONE`·`planning`·`계획중`) · A9 의 롤백·제약 위반·실패 생성 3 · D10 1 |
| **RED(서비스 본문 UOE)** | G1~G7, T2~T4, W2·W3·W5·W6, L1~L3·L5~L8, S1·S2·S4·S5, M1~M4·M6, A20, C4, L4 의 `""`, A13·A18(3) |
| **RED(이벤트 미발행)** | A1~A5, A8, A10(통합), A14, A15, A19, A6, A7, A9(a)·(b-커밋), 수정된 AC-A10 |

GREEN 인 부정 단언(A9 롤백·제약 위반)은 "이벤트가 아직 발행되지 않아" 지금도 성립한다. 같은 클래스의 긍정 대조군(A9(a), A9(b-커밋))이 RED 이므로 구현 후에 이 부정 단언이 의미를 갖는다.

## 11. 통합 AC → 테스트 매핑 (RED/GREEN)

클래스 약어: **R**=`JourneyReadIntegrationTest`, **L**=`JourneyListIntegrationTest`, **SM**=`JourneyStatusMemoIntegrationTest`, **SE**=`JourneyStepEIntegrationTest`, **SD**=`JourneyStepEDispatchIntegrationTest`, **ST**=`JourneyStepETimeoutIntegrationTest`, **SS**=`JourneyStepESaturationIntegrationTest`, **CI**=`JourneyCreateIntegrationTest`.

| AC | 테스트 (클래스#메서드) | 상태 | 실패 사유 / 비고 |
|---|---|---|---|
| A1 | SE#savesReasonsPerSlotAndMarksDone | RED | `awaitReasonStatus(DONE)` 타임아웃(PENDING 유지). ①~⑥ 전부 단언(응답 PENDING·이유 null, DONE, 이유-1..3, 실패 행 0, generate 1회, GET DONE) |
| A2 | SE#savesOnlyReturnedSlots | RED | DONE 타임아웃 |
| A3 | SE#portFailureRecordsFailedStateWithOneEventRow | RED | FAILED 타임아웃. event_log 1행의 user·session·journey·payload 정확히 2키·cause, 응답에 `cause` 문자열 없음 |
| A4 | SE#genericExceptionIsRecordedWithoutLeakingItsMessage | RED | FAILED 타임아웃. 루트 로거 캡처로 예외 메시지 비노출·`errorType=RuntimeException` |
| A5 | SE#emptyResultIsFailed(빈 목록·공백뿐·미지 seqNo 뿐) | RED(3) | FAILED 타임아웃 |
| A6 | ST#hangingPortIsCancelledAndRecordedAsTimeout | RED | 워밍업 DONE 대기 `Eventually` 타임아웃(구현 후 이어지는 단언: 응답이 호출 진입 후 0.5초 안에 돌아옴·FAILED·TIMEOUT·1행·인터럽트 기록·이후 새 Journey DONE) |
| A7 | SS#rejectedSubmissionIsRecordedAsFailedWithoutBreakingCreation | RED | `awaitCalls(1)` 타임아웃. 두 번째 201(PENDING)·FAILED·EXECUTOR_REJECTED·1행·포트 호출 수 1·release 후 첫 번째 DONE |
| A8 | SE#createResponseIsAlwaysPending | RED | DONE 타임아웃(응답 PENDING 단언은 구현 후 의미) |
| A9(a) | SD#handsOverExactlyOnceAfterCommit | RED | `WantedButNotInvoked`. 인자 journeyId·userId·sessionId·snapshot PENDING·다른 커넥션에서 행이 보임 |
| A9(b) | SD#doesNotHandOverBeforeCommit | RED | `WantedButNotInvoked`(커밋 후 1회). 트랜잭션 안 save 직후 `verifyNoInteractions(runner)` |
| A9(b) | SD#doesNotHandOverWhenTransactionRollsBack | GREEN | 이벤트 미발행이라 현재도 성립, 구현 후 의미 |
| A9(c) | SD#doesNotHandOverWhenSaveViolatesConstraint · #failedCreationDoesNotHandOver | GREEN | 같음 |
| A10 | SE#portIsCalledOutsideTransactionOnVirtualThreadWithSnapshotTimeline · CI#startsStepEAsynchronouslyWithClosedGate | RED(2) | `awaitCalls(1)` 타임아웃. 트랜잭션 비활성·가상 스레드·후보 빈 목록·타임라인=응답·포트 호출 중 Hikari 사용 중 커넥션 0 |
| A13 | SE#updateReasonsTouchesOnlyMappedItems | RED | UOE(`updateReasons`). 없는 Journey 는 예외 없음 |
| A14 | SE#normalizesPortOutputBeforeSaving | RED | DONE 타임아웃 |
| A15 | SE#saveFailureIsRecordedAsSaveFailed | RED | FAILED 타임아웃. NUL 문자 이유로 실제 저장 실패를 만든다 |
| A18 | SE#failReasonsMarksFailedAndWritesOneEvent · #failReasonsWritesNothingWhenJourneyIsMissing · #failReasonsCommitsIndependentlyOfCallerTransaction | RED(3) | UOE(`failReasons`) |
| A19 | SE#repeatedCreationsAreProcessedIndependently | RED | DONE 타임아웃 |
| A20 | SM#concurrentStatusChangeIsNotLostToReasonStatusUpdate · #concurrentMemoIsNotLostToReasonStatusUpdate | RED(2) | 다른 스레드의 PATCH/PUT 이 500(UOE). `@DynamicUpdate` 자체는 S2 에서 이미 있고 14절 변이 시험이 확인 |
| G1 | R#returnsValuesEqualToDatabase | RED | UOE→500 |
| G2 | R#hasSameShapeAndValuesAsCreateResponse | RED | UOE→500 |
| G3 | R#reflectsReasonStatusAndStoredReasons(PENDING·DONE·FAILED) | RED(3) | UOE→500 |
| G4 | R#handlesNullDepartureAndNoItems · #handlesNullOptionalHeaderColumns · #handlesItemWithoutSource | RED(3) | UOE→500 |
| G5 | R#sortsBySeqNo | RED | UOE→500 |
| G6 | R#queryCountDoesNotDependOnItemCount | RED | UOE→500 |
| G7 | R#showsCompletedItemsAndMemo | RED | UOE→500 |
| L1 | L#listsOwnJourneysNewestFirst | RED | UOE→500 |
| L2 | L#filtersByStatus | RED | UOE→500 |
| L3 | L#ownUserIdGivesSameResult · #otherUserIdIsForbidden(2) · #blankUserIdIsBadRequest(3) | RED(6) | UOE→500 |
| L4 | L#invalidStatusIsBadRequest(`DONE`·`planning`·`계획중`·`""`) | GREEN(3) / RED(1) | `""` 는 현재 UOE→500, 구현 후에도 컨트롤러가 빈 문자열을 null 로 받으면 200 이다(S3a 5절 #1) |
| L5 | L#emptyListAndJourneyWithoutItems | RED | UOE→500 |
| L6 | L#usesSingleStatementRegardlessOfSize | RED | UOE→500. 필터 없음·status 있음 모두 `[문장 1, 엔티티 로드 0, 컬렉션 fetch 0]` |
| L7 | R#upgradedMemberSeesGuestJourneyInList | RED | UOE→500 |
| L8 | L#statusChangeMovesJourneyBetweenTabs | RED | UOE→500 |
| S1 | SM#movesThroughBothTransitions | RED | UOE→500 |
| S2 | SM#rejectsInvalidTransitions(7) | RED(7) | UOE→500(409 기대) |
| S3 | SM#rejectsInvalidBodies(5) | GREEN(5) | 검증은 서비스 호출 전(프레임워크) 단계 |
| S4 | SM#errorPrecedence | RED | UOE→500 |
| S5 | SM#refreshesUpdatedAtAndReturnsSummaryOnly | RED | UOE→500 |
| M1 | SM#savesMemoAndKeepsOtherValues | RED | UOE→500 |
| M2 | SM#enforcesFiveHundredCharacterLimit | RED | UOE→500 |
| M3 | SM#replacesWholeMemo(4) | RED(4) | UOE→500 |
| M4 | SM#overwritesAndKeepsSpecialCharacters · #countsLengthInUtf16Units | RED(2) | UOE→500 |
| M5 | SM#rejectsMalformedBodies(3) | GREEN(3) | |
| M6 | SM#memoNeverAppearsInLogs | RED | 성공(200) 경로가 UOE→500. 로그 캡처 대조군 포함 |
| T2 | R#normalizesUtcValuesFromDatabaseToSeoul | RED | UOE→500. 응답 문자열 `+09:00`·오프셋·DB 직접 읽은 값과 같은 순간 |
| T3 | R#createAndMemoResponsesUseSeoulOffset | RED | JRN-05 가 UOE→500 |
| T4 | R#timeRelationsHoldAfterNormalization | RED | UOE→500 |
| W1 | R#withoutTokenIsUnauthorized · #badTokensAreUnauthorized(8) | GREEN(9) | 4개 엔드포인트·DB 불변 |
| W2 | R#otherUsersJourneyIsForbidden(GET·PATCH·PUT) | RED(3) | UOE→500 |
| W3 | R#missingJourneyIsNotFound(3) · #journeyWithoutOwnerIsForbidden(3) | RED(6) | UOE→500 |
| W4 | R#malformedJourneyIdIsBadRequest(3) | GREEN(3) | |
| W5 | R#headersAndQueryCannotImpersonateOwner | RED | UOE→500(403 기대) |
| W6 | R#upgradedMemberKeepsAccess | RED | UOE→500 |
| C4 | R#actualResponsesMatchContractShapes | RED | UOE→500 |
| C5 | R#invalidIdMatchesContract | GREEN | 나머지 오류 계약 대조는 W1~W3·S2·S3·M2·L3·L4 가 `assertContractError` 로 한다 |
| D10 | SE#contextHasSingleListenerRunnerEngineAndClock | GREEN | S2 에서 빈이 이미 등록됨 |

## 12. X1~X4 — 기존 테스트가 이미 보장하는 부분(중복 작성하지 않음)

| AC | 기존 테스트 | 이번 실행 | 비고 |
|---|---|---|---|
| X1 외부 호출은 트랜잭션 밖 | `JourneyCreateTransactionIntegrationTest#externalCallsRunOutsideTransactions`(AC-T1, 무수정) | GREEN | `ReasonGeneration` 호출이 트랜잭션 밖인 부분은 A10(RED) |
| X2 오케스트레이터 경계 | `OrchestrationDependencyRulesTest`: `orchestrationSourcesAreFound`(AC-G1, 7개)·`controllerHasOnlyOrchestratorAndReturnsNoEntity`(AC-G4)·`controllerImportsOnlyOrchestratorFromPipeline`(AC-G4 개정)·`dtoAndPortCountsAreUnchanged`(AC-G3)·`journeyServiceTransactionAnnotations`(AC-T3), `JourneyOrchestratorTest#hasNoPersistenceOrStepEDependencies`(AC-O9) | GREEN | `pipeline/orchestration` 소스 diff 비어 있음은 리뷰 항목(`git status` 에 해당 경로 변경 없음) |
| X3 기존 JRN-01 통합 AC | `JourneyCreateIntegrationTest`(36, AC-A10 교체 1건 제외 35 GREEN)·`…ConditionsIntegrationTest`(4)·`…FailureIntegrationTest`(14)·`…OriginIntegrationTest`(11)·`…TransactionIntegrationTest`(5) | GREEN | 단언 변경 없음, 게이트 기본 닫힘으로 PENDING 단언이 결정적 |
| X4 `./gradlew check` | - | 미실행(S7) | 전체 `test` 는 실행했다(2226 중 RED 184, 회귀 0). JaCoCo LINE·BRANCH 80% 는 구현 후 |

## 13. 지원 클래스 설계와 게이트 계약

- `ScriptableReasonGeneration`(Handoff 6.0): **기본 게이트 닫힘**. `generate` 진입 시 `ReasonCall(timeline, candidates, transactionActive, threadName, virtualThread, enteredAtNanos)` 를 기록하고 `release()` 까지 대기한다.
  - `release()`: 현재 대기자와 **이후의 모든 호출**을 즉시 통과시킨다.
  - `reset()`: ① 에포크를 올리고 게이트를 열어 대기자를 모두 푼다(기본 응답으로 끝난다) → ② **Step E 실행기(`stepEExecutor`)의 실행 중 + 대기 작업이 연속 2회 0 이 될 때까지** 기다린다 → ③ 게이트 재무장·기록·동작 삭제. 이렇게 하지 않으면 한 테스트가 여러 번 생성해 남긴 대기 작업(풀 2·큐 50)이 다음 테스트의 Step E 를 굶기고, 비동기 쓰기가 다음 테스트의 `QueryCounter`·`RepositoryCalls` 기록에 섞인다.
  - `respondWith`/`failWith`/`hang()` 은 게이트를 연 뒤의 응답을 바꾼다. `hang()` 은 게이트와 무관하게 인터럽트(또는 reset)까지 대기하고 `interruptCount()` 에 기록한다.
  - `awaitCalls(n)`(10초), `count()`, `calls()`, `activeConnectionsNow()`(포트 호출이 게이트에서 진행 중인 동안 Hikari 사용 중 커넥션 수, 측정 불가면 -1).
  - 기본 응답은 슬롯마다 `이유-{seqNo}`.
- `JourneyIntegrationSupport`: `@BeforeEach`·`@AfterEach` 모두 스텁 `reset()`(위 ②를 포함). `Clock` 빈을 덮어쓰지 않는다. 통합 테스트 클래스에 `@Transactional` 을 붙이지 않았다. 사용자·데이터는 테스트마다 새로 만든다.
- 시각 단언: AssertJ 의 `OffsetDateTime isEqualTo` 가 순간만 비교한다는 점(S3a 5절 #6)에 따라 T2·T3 는 응답 문자열의 `+09:00` 접미사와 `OffsetDateTime.parse(...).getOffset()` 으로 오프셋을 단언하고, DB 값은 `jdbc.queryForObject(…, OffsetDateTime.class)` 로 직접 읽어 `toInstant()` 가 같은지 본다.
- 픽스처의 `created_at`·`updated_at` 은 2026-01 로 고정했다(과거). 트리거가 UPDATE 때 `now()` 로 덮어쓰므로 "호출 전보다 크다" 단언이 시스템 시각과 무관하게 성립한다(첫 참조 구현 실행에서 픽스처 시각을 미래로 두었다가 S5·M1 이 실패해 고쳤다).

## 14. 테스트 자체의 검증 (저장소 밖 참조 구현)

RED 만으로는 "영원히 실패하는 테스트"를 구분할 수 없어, S3a 와 같은 방식으로 **저장소 밖**(세션 scratchpad 의 `ref/` 복사본)에서 S4/S5 본문을 최소 구현해 같은 통합 테스트를 실행했다. 저장소 변경이 아니며 커밋 대상이 아니다.

- 구현 범위: `ResponseTimes`·`from` 정규화, `JourneyService` 6개 메서드 + `save` 의 이벤트 발행, `ReasonGenerationEvents.failed`, `ReasonGenerationRunner`(가상 스레드 + `Future.get(timeout)`), `JourneyCreatedEventListener`(제출 실패 시 `failReasons(EXECUTOR_REJECTED)`), 컨트롤러의 `status` 문자열 파싱(S3a 5절 #1).
- 결과: `journey.integration.*` **186개 전부 통과**(실패 0). 최종 테스트 파일로 3회 반복해도 동일(sleep 의존 없음).
- 변이 시험: ① `ResponseTimes.toSeoul` 을 항등으로 바꾸면 T2·T3·G2 가 RED, ② `Journey`·`JourneyItem` 의 `@DynamicUpdate` 를 빼면 A20 두 건이 RED(`status` 가 '계획중'으로 되돌아감, `memo` 가 null). 두 변이 모두 해당 테스트만 실패했다.
- 이 시험으로 확인된 Handoff 7.0 의 가정: ② `afterCommit` 단계에서 `REQUIRES_NEW` 가 실제로 새 트랜잭션을 연다(A7 의 event_log 행), ③ 풀 1·큐 0 은 즉시 거절, ④ Hibernate Statistics 를 런타임에 켤 수 있다(L6 `[1,0,0]`·G6 컬렉션 fetch 0), ⑤ `Duration` 변환(`PT0.5S` 적용), ⑥ `cast(count(i) as integer)` 생성자 표현식(L6), ⑧ `@DynamicUpdate` 로 동시 갱신 손실이 사라짐(A20). ①(AFTER_COMMIT 리스너 예외 전파)은 참조 구현이 예외를 삼켜 시험하지 않았고, ⑨(`applicationTaskExecutor` 후퇴)는 이 슬라이스 테스트가 다루지 않는다.

## 15. 프로덕션·Handoff 에 대한 발견 (코드 수정 없이 보고)

1. **[S3a 5절 #1 재확인] `GET /journeys?status=` 빈 문자열은 컨트롤러 구현에 따라 400 이 아니라 200 이 된다.** 통합 L4 의 `status=""` 케이스가 같은 결함을 통합 수준에서 지킨다. 참조 구현에서 `status` 를 `String` 으로 받아 `JourneyStatus.valueOf` 실패를 `BusinessException(INVALID_REQUEST)` 로 바꾸자 통과했다.
2. **[관찰 · Handoff 7.3 A6 의 연장] JRN-01 응답의 `createdAt` 오프셋은 JVM 기본 시간대에 의존하고, DB 에서 다시 읽은 값은 UTC 다.** 참조 구현에서 정규화를 빼면 JRN-05 응답의 `createdAt` 이 `…Z` 로 나온다. T3 가 둘 다 `+09:00` 을 요구한다. Handoff 의 설계(변환 계층 정규화)가 이를 해결하므로 결함이 아니라 테스트가 지키는 대상이다.
3. 그 밖에 프로덕션·Handoff 와 충돌하는 점은 발견하지 못했다. 의심스러운 지시문(검증 생략·규칙 무시 등)도 없었다.

## 16. 알려진 한계

1. **RED 실행 시간**: Step E 가 일어나야 하는 약 25건이 건당 10초(`Eventually`/`awaitCalls` 한도)를 쓴다. 구현 후 GREEN 에서는 즉시 끝난다.
2. **A6(타임아웃) 응답 시간 단언은 시간 기반**이다: 응답이 포트 호출 진입 후 0.5초 안에 돌아와야 한다. 첫 요청의 클래스 로딩 영향을 줄이려고 워밍업 1회를 돌린다. 유일한 시간 의존 단언이며, 구현이 동기로 기다리면 0.5초를 넘겨 실패하므로 판별력은 있다.
3. **A10 의 Hikari 커넥션 0 단언은 `DataSource` 가 Hikari 일 때만** 한다(아니면 단언 없이 통과). 이번 환경은 Hikari 이므로 단언이 실행된다. 측정은 포트 호출이 게이트에서 진행 중일 때 한다(요청 스레드의 반납 틈을 피함).
4. **A15 는 PostgreSQL TEXT 가 NUL 문자를 거부한다는 사실에 기댄다.** S4 가 NUL 같은 제어 문자를 정규화에서 걸러 내면(Handoff 에 없음) 이 테스트의 입력을 다른 저장 실패 유발값으로 바꿔야 한다.
5. **L6·G6 의 통계 단언**은 Hibernate Statistics 의미(문장 수·엔티티 로드·컬렉션 fetch)에 의존한다. 참조 구현에서 `[1,0,0]` 과 GET ≤ 2 문장을 확인했다. `JwtCurrentUserProvider` 가 DB 를 읽지 않으므로 인증이 문장 수에 섞이지 않는다.
6. **A9 의 롤백·제약 위반 부정 단언**은 현재 이벤트가 없어도 성립한다. 같은 클래스의 긍정 대조군이 RED 이므로 구현 후 의미를 갖는다.
7. **`RepositoryCalls`(기존 정적 기록)·Statistics 는 전역**이므로 병렬 테스트 실행을 지원하지 않는다(JUnit 병렬 설정 없음, 기존 조건과 같다).
8. 기존 `JourneyCreateTransactionIntegrationTest#noConnectionIsHeldDuringExternalCalls`(AC-T5)는 이전부터 `assumeTrue` 를 쓴다. `reset()` 이 Step E 실행기를 비우므로 이전 테스트의 비동기 쓰기가 이 테스트의 커넥션 측정에 섞일 일은 줄었다. 이 테스트의 단언 자체는 바꾸지 않았다.
9. 체크포인트 커밋(`test: add reproducer for journey-read`)은 오케스트레이터 지시가 없어 남기지 않았다(작업 트리에만 있음).

## 17. S4/S5 구현자가 알아야 할 점

1. **게이트 기본 닫힘**: 테스트는 `reasonGeneration.release()` 를 부르지 않으면 `generate` 호출까지만 간다. 러너는 포트가 오래 걸려도(`hang`·게이트) 요청 스레드를 막지 않아야 하고, 타임아웃은 `app.journey.reason-timeout` 프로퍼티(코드 기본 `PT30S`)를 읽어야 한다(Timeout 컨텍스트가 `PT0.5S`).
2. **A9 는 `ReasonGenerationRunner` 를 `@MockitoBean` 으로 교체**한다. 클래스가 non-final 이어야 하고, 리스너는 커밋 후 `runner.run(event)` 를 **정확히 1회** 호출해야 하며(트랜잭션 안에서는 0회) 인자는 `JourneyCreatedEvent`(journeyId·userId·sessionId·snapshot PENDING)다.
3. **event_log**: `reason_generation_failed` 는 FAILED 마다 정확히 1행, `user_id`·`session_id`·`journey_id` 컬럼을 채우고 payload 키는 `journeyId`, `cause` 두 개뿐이다.
4. **`failReasons` 의 `REQUIRES_NEW` 는 `afterCommit` 단계에서 실제로 동작**한다(참조 구현으로 확인). 거절 경로는 리스너가 `runner.run` 의 `RuntimeException` 을 잡아 호출한다.
5. **응답 시각**: `createdAt`·`updatedAt`·timing·items 의 모든 시각이 `+09:00`. JRN-05 는 `flush()` 후 변환한 응답의 `updatedAt` 이 호출 전 `updated_at` 이상이고 DB 와 1초 이내여야 한다(M1).
6. **L4 `status=""`**: 컨트롤러가 `JourneyStatus` 로 직접 받으면 빈 문자열이 null 이 되어 200 이다. 문자열로 받아 검증해야 한다(S3a 5절 #1).
7. **N+1**: JRN-02 는 항목 수와 무관하게 문장 수가 같고(≤ 2) 컬렉션 fetch 0, JRN-03 은 `[문장 1, 엔티티 로드 0, 컬렉션 fetch 0]`.
8. **A20**: `@DynamicUpdate` 를 빼지 말 것(이미 S2 에서 추가됨). 다른 스레드의 `changeStatus`/`updateMemo` 가 커밋된 뒤 Step E 트랜잭션이 `markReasonStatus` 만 갱신해도 상태·메모가 보존된다.
9. 새 테스트의 RED 를 GREEN 으로 만드는 순서 제안: ① `ResponseTimes`·`from`(T1·T2) → ② `get`·`listByUser`·`changeStatus`·`updateMemo`(G·L·S·M·W) → ③ `ReasonGenerationEvents`·`updateReasons`·`failReasons`(A13·A18) → ④ `save` 의 이벤트 발행 + 리스너·러너(A1~A10·A14·A15·A19) → ⑤ 컨트롤러 `status` 파싱(L4).
10. 실행 명령은 위 8절과 같고, S5 완료 기준은 `./gradlew test --tests "com.npjourney.journey.integration.*"` 186개 전체 GREEN, 이어서 `./gradlew check`(JaCoCo LINE·BRANCH ≥ 80%)다.

---

# VERIFY 결과 (S7, QA VERIFY 모드)

## 18. 총괄

- 대상: GREEN 체크포인트 `779582c`, RED 체크포인트 `fcf4698`, 시작 기준 `7bbe515e1c446fbb87c40679ba6c07e3749e2aeb`. `server/src/main`·`build.gradle`·`docs/contracts`·`docs/adr`·handoff.md·`web/` 수정 없음, 커밋 없음. 이 절(문서 끝에 추가)만 변경했고 `server/src/test` 는 건드리지 않았다.
- 환경: Windows, JDK 21, Gradle 9.7.1, Docker Desktop(Testcontainers `postgres:16`) 정상. "Docker environment" 연쇄 실패 0건.

### 18.1 전체 실행

| 항목 | 결과 |
|---|---|
| 명령 | `cd server && ./gradlew check --rerun-tasks` (2026-10-11 03:52:15 ~ 03:54:17 KST, 모든 태스크 재실행) |
| 빌드 | **BUILD SUCCESSFUL (2m)**, `jacocoTestCoverageVerification` 통과 |
| 테스트 | **전체 2226 / 통과 2226 / 실패 0 / 오류 0 / 건너뜀 0** (결과 XML 133개 합산). 베이스라인 1750 + 476 = 2226 일치 |
| 이 슬라이스 추가 `@Disabled`·`assumeTrue`·`assumeFalse`·`@EnabledIf` | **0건** (`git diff 7bbe515e..HEAD -- server/src/test` 추가 줄 grep). 저장소 전체의 `assumeTrue` 1건은 이전부터 있던 `JourneyCreateTransactionIntegrationTest#noConnectionIsHeldDuringExternalCalls`(AC-T5)이며 이번 실행에서 건너뛰지 않고 통과(Hikari 측정됨) |
| `Thread.sleep` 추가 | 2건, 모두 **폴링 지원 코드 안**: `Eventually.sleep`(25ms 폴링)·`JourneyPortStubs.StepEExecutorProbe.awaitIdle`(연속 2회 확인 간격). 테스트 본문의 sleep 의존 단언은 0건. `Eventually.holds`(부정 단언용)는 `ScriptableReasonGenerationTest` 스텁 계약 4건에서만 쓰인다 |
| 금지 영역 diff | `git diff 7bbe515e..HEAD --stat -- server/src/main/java/com/npjourney/{pipeline,session,user} server/build.gradle server/src/main/resources` **비어 있음**. main 변경은 `journey/**` + `common/config/AsyncConfig.java` 뿐, `JourneyController`(JRN-01)·`ErrorCode`·`SecurityConfig` 변경 없음 |

### 18.2 커버리지 (JaCoCo XML 직접 집계: `build/reports/jacoco/test/jacocoTestReport.xml`)

게이트: 전체 합계 LINE·BRANCH 각 80% 이상. **측정 제외(분모 아님, "측정되지 않음"):** `**/*Application.class`, `**/common/config/**`(→ `AsyncConfig`), `**/dto/**`(→ `journey/dto/**` 의 `ResponseTimes`·`from` 정규화·새 요청/응답 DTO), `**/pipeline/fake/**`.

| 구분 | 측정 | 라인 | 분기 | 80% |
|---|---|---|---|---|
| **전체 게이트 합계** | O | 1208/1227 = **98.5%** | 282/290 = **97.2%** | 통과 |
| journey/service | O | 68/68 = 100% | 16/16 = 100% | 통과 |
| journey/event | O | 114/116 = 98.3% | 25/26 = 96.2% | 통과 |
| journey/controller | O | 11/11 = 100% | 2/2 = 100% | 통과 |
| journey/entity | O | 75/75 = 100% | 5/6 = 83.3% | 통과 |
| journey/repository | O | 코드 라인 없음(인터페이스) | - | 해당 없음 |
| journey/dto | **측정되지 않음** | - | - | 제외 대상 |
| common/config(`AsyncConfig`) | **측정되지 않음** | - | - | 제외 대상 |

미커버 줄·분기(전체 4곳, 모두 이 슬라이스의 AC 가 요구하는 동작이 아니다):

| 위치 | 미커버 | 이유 |
|---|---|---|
| `ReasonGenerationRunner.java` 75~76 | `catch (RuntimeException unexpected)` → `PORT_ERROR` (명령 2줄) | 방어적 안전망. 도달 경로는 "포트가 `null` 요소를 담은 리스트를 돌려줌"(`toReasonMap` NPE) 정도이고 `ReasonResultDto` 가 `reason` null 을 막는다. 테스트가 이 경로를 만들지 않았다. 동작은 코드상 `PORT_ERROR` 로 FAILED 기록 |
| `ReasonGenerationRunner.java` 165 | 분기 1/2: `failed.getCause() == null` | `ExecutionException` 의 cause 가 null 인 경우는 `Future.get` 계약상 사실상 없다 |
| `Journey.java` 156 | 분기 3/4: `assignOwner` 의 `this.user != null \|\| this.session != null` 에서 "user 는 null, session 만 non-null" | **이 슬라이스가 만들지 않은 기존 코드**(`Journey.assignOwner`, 기존 `JourneyDomainMethodsTest` 소관) |

**제외 대상의 대체 보호**(모두 GREEN, 18.5 변이로도 입증):

| 제외 대상 | 보호 테스트 | 결과 |
|---|---|---|
| `AsyncConfig` | AC-JR-D9 `AsyncConfigTest` 5건(기본값 풀 2·큐 50·`step-e-`, 프로퍼티 1/0, 포화 시 `TaskRejectedException`, `@EnableAsync`) + A7 통합 | GREEN. 변이 M19(큐 용량 무시)를 3건이 잡음 |
| `ResponseTimes`·`from` 정규화 | AC-JR-T1 `JourneyResponseDtoTest` 46건(T1 14건), T2·T3·T4·G2 `JourneyReadIntegrationTest` | GREEN. 변이 M3·M21 을 12건·5건이 잡음 |
| 새 DTO 검증·직렬화 | `JourneyReadDtoTest` 21건(S3, M2~M5, C3 키 집합) + 컨트롤러 WebMvc 검증 400 계약 | GREEN |

## 19. AC 추적

- Handoff 6장의 AC **90개**(A 20, G 7, L 8, S 6, M 7, T 4, W 9, C 7, E 8, D 10, X 4) 전부가 이 문서 4·11·12절 매핑표에 있다. D2~D7·E2~E5 는 개별 행이 아니라 "D1~D8"·"E1~E8" 범위 행으로만 표기돼 있다(표기 문제, 누락 아님). 매핑에서 빠진 AC 는 **0개**.
- **필수 표기 AC 35개 전부 GREEN**: A1, A3, A6, A7, A8, A9, A10, A11, A12, A16, A17, A20, C2, C4, D2, D4, D5, E3, G1, G2, G6, L1, L6, M1, M2, M6, S1, S2, T1, T2, W1, W2, W3, W8, X1.
- 대조 방법: 테스트 소스의 `@DisplayName` 에서 AC ID 를 뽑아 90개 전부의 참조 존재를 확인했고(소스 `@DisplayName` 에 AC ID 가 없는 것은 기존 테스트가 맡는 X1~X4 뿐), 결과 XML 의 `testcase` 이름과 대조했다. XML 이름에 AC ID 가 나오는 것은 78개이고 나머지 12개(A5, C1, C2, E7, G3, L4, W2, W8, X1~X4)는 `@ParameterizedTest(name=…)` 로 개별 케이스 이름에 AC ID 가 빠지거나(condition 슬라이스 8.6 #8 과 같은 표시 문제) 기존 테스트가 맡는 것이다. 실행·통과는 클래스 단위 XML(실패 0)과 파라미터 케이스 이름(예: `[1] class …Journey`, `[1] "GET"`)으로 확인했다.

| 그룹 | AC 수 | 필수 | 담당 테스트(클래스: 케이스 수) | 결과 |
|---|---|---|---|---|
| A Step E | 20 | 12 | `ReasonGenerationRunnerTest` 41, `JourneyCreatedEventListenerTest` 7, `JourneyReadServiceTest` 43, `JourneyServiceTest` 6, 통합 `JourneyStepEIntegrationTest` 17·`…DispatchIntegrationTest` 5·`…TimeoutIntegrationTest` 1·`…SaturationIntegrationTest` 1, A20 은 `JourneyStatusMemoIntegrationTest` | 전부 GREEN |
| G 상세 | 7 | 3 | `JourneyReadIntegrationTest` 40, `JourneyReadServiceTest` | GREEN |
| L 목록 | 8 | 2 | `JourneyListIntegrationTest` 15, WebMvc, 서비스 | GREEN |
| S 상태 | 6 | 2 | `JourneyStatusMemoIntegrationTest` 29, 서비스, WebMvc | GREEN |
| M 메모 | 7 | 3 | 위 + `JourneyReadDtoTest` 21 | GREEN |
| T 시각 | 4 | 2 | `JourneyResponseDtoTest` 46, `JourneyReadIntegrationTest` | GREEN |
| W 보안·웹 | 9 | 4 | `JourneyManageControllerWebMvcTest` 104, `JourneyReadIntegrationTest`, 서비스 | GREEN |
| C 계약 | 7 | 2 | `JourneyReadContractFilesTest` 50, 통합 C4·C5, WebMvc `responseEqualsContractExample` 7 | GREEN |
| E 엔티티 | 8 | 1 | `JourneyMutationMethodsTest` 39 | GREEN |
| D 구조 | 10 | 3 | `JourneyReadDependencyRulesTest` 36, `AsyncConfigTest` 5, D10 통합 1 | GREEN |
| X 회귀 | 4 | 1 | 기존 `JourneyCreateTransactionIntegrationTest` AC-T1·`OrchestrationDependencyRulesTest` 27·`JourneyCreate*IntegrationTest` 5개 클래스, X4 = 18.1 의 `check` | GREEN |

- 새 계약 JSON 4개(`journey.{get,list,status,memo}.json`)와 실제 응답의 일치: 통합 `JourneyReadIntegrationTest#actualResponsesMatchContractShapes`(AC-JR-C4, `assertSameShape`) GREEN, 오류 계약은 W1~W3·S2·S3·M2·L3·L4 의 `assertContractError` 와 `invalidIdMatchesContract`(C5)가 GREEN, WebMvc 는 예시 DTO 를 서비스 mock 이 돌려줄 때 응답 JSON 이 예시와 값까지 같음(7건)이 GREEN.

## 20. 변이 점검

저장소 밖 scratchpad 의 `mutants/base/server` 복사본(`build/`·`.gradle/` 제외, `docs/contracts` 포함)에서 한 번에 한 파일(M4 만 엔티티 2개)씩 변이를 넣고 해당 변이와 관련된 클래스만 `--tests` 로 실행했다. 원본 저장소는 읽기만 했고 변이 후 복사본의 파일은 원본으로 되돌렸다. 변이 전 복사본에서 같은 테스트가 통과함을 먼저 확인했다(50건 GREEN).

**29건 중 28건을 테스트가 잡았고, 살아남은 1건은 동치 변이다.** 지시서의 핵심 변이 ②③④⑤⑦ 은 모두 잡혔다.

| # | 변이 | 실행 범위(건수) | 실패 | 잡은 대표 테스트 |
|---|---|---|---|---|
| M1a ① | `loadOwnedWithItems`: 없는 Journey 를 404 대신 403 (404/403 순서 뒤집기) | 서비스 2·통합 읽기·상태/메모 (118) | **8** | `JourneyReadServiceTest` AC-JR-G·W3·S4·W3(updateMemo), `JourneyReadIntegrationTest` W3 3건(GET/PATCH/PUT), `JourneyStatusMemoIntegrationTest` S4·M6 |
| M1b | `assertOwner` 호출 제거(소유권 검사 없음) | 위와 같음 (118) | **18** | W2 3건·W3 소유자 null 3건·W5·S4·M6 통합, 서비스 G·W2·W3·W9·S1·S4·M7 등 9건 |
| M1c | 소유자 null 이면 검사 생략(누구나 접근) | 위와 같음 (118) | **5** | `JourneyReadIntegrationTest` W3 소유자 null 3건(GET/PATCH/PUT), 서비스 W9·G·W3 |
| M2 ② | `canChangeTo`: `ordinal()+1` → `>` | 엔티티 2·서비스 2·상태/메모 (135) | **5** | `JourneyMutationMethodsTest` E3·E8 `PLANNING→COMPLETED`, `JourneyDomainMethodsTest` AC-N5, 서비스 S2, 통합 S2 `"계획중"→"COMPLETED"` |
| M3 ③ | `ResponseTimes.toSeoul` 이 원본 반환 | DTO 2·읽기·상태/메모 (136) | **15** | `JourneyResponseDtoTest` AC-JR-T1 12건, 통합 T2·T3·G2 |
| M4 ④ | `Journey`·`JourneyItem` 의 `@DynamicUpdate` 제거 | 엔티티 2·상태/메모 (86) | **4** | E7 `hasDynamicUpdate` 2건, **A20 통합 2건**(status·memo 되돌림) |
| M5a ⑤ | 리스너: 거절 시 WARN 뒤 예외를 다시 던짐(삼키지 않음) | 리스너·포화 통합 (8) | **7** | `JourneyCreatedEventListenerTest` A16·A17 6건, `JourneyStepESaturationIntegrationTest` A7 |
| M5b ⑤ | 리스너: 거절을 삼키되 `failReasons` 미호출 | 위와 같음 (8) | **5** | 리스너 A17 3건·A16·A17, 통합 A7 |
| M6a ⑥ | `MAX_REASON_LENGTH` 500 → 501 | 러너·Step E 통합 (58) | **3** | A14 단위 2건(500/501 경계·상수), A14 통합 |
| M6b ⑥ | `truncate` 비교 `>` → `>=` | 위와 같음 (58) | **0** | **동치 변이**: 길이가 정확히 500 이면 `substring(0,500)` 이 원문과 같아 관측 불가. 테스트 약점 아님 |
| M6c ⑥ | `truncate` 절단 제거 | 위와 같음 (58) | **2** | A14 단위·통합(501자 절단) |
| M7 ⑦ | `save` 에서 `publishEvent` 제거 | 서비스 2·Dispatch·Step E (71) | **15** | `JourneyServiceTest` AC-S1(발행 1회 InOrder), Dispatch A9(a)·(b), Step E 통합 A1~A5·A8·A10·A14·A15·A19 12건 |
| M8 | `listByUser`: userId 불일치 `assertOwner` 제거 | 서비스·목록 통합 (64) | **3** | `JourneyListIntegrationTest` L3 403 2건, 서비스 L3 |
| M9 | `failReasons`: `REQUIRES_NEW` → 기본 | 서비스·Step E·포화 (67) | **3** | **A18 통합**(호출자 롤백에도 FAILED·event_log 커밋), A7 통합, 서비스 A18 리플렉션 |
| M10 | `updateMemo`: `flush()` 제거 | 서비스·상태/메모 (78) | **2** | 서비스 M7(InOrder), 통합 M1(응답 `updatedAt` ≈ DB) |
| M11 | `updateReasons`: 맵에 없는 항목도 null 로 덮어씀 | 서비스·Step E (66) | **2** | 서비스 A13(a), 통합 A13(DB) |
| M12 | 타임아웃 시 `future.cancel(true)` 제거 | 러너·Timeout 통합 (42) | **3** | 러너 A6 단위 2건(인터럽트 수신), `JourneyStepETimeoutIntegrationTest` A6 |
| M13 | `strip()` 제거 | 러너·Step E (58) | **6** | A14 ②·⑤·연결(단위)·A14 통합, A5 `공백뿐인 이유` 단위·통합 |
| M14 | 미지의 seqNo 필터 제거 | 위와 같음 (58) | **5** | A14 ①·⑤·연결, A5 `미지의 seqNo 뿐` 단위·통합 |
| M15 | `errorTypeOf` 가 예외 메시지를 로그에 포함 | 위와 같음 (58) | **5** | A4 단위·통합(예외 메시지 비노출), 러너 로그 비노출 파라미터 3건(포트 예외·빈 결과·저장 실패) |
| M16 | `EMPTY_RESULT` 판정 제거(빈 맵도 DONE) | 위와 같음 (58) | **7** | A5 단위 3·통합 3, A3 `null` 반환 |
| M17 | 인터럽트 플래그 복원 제거 | 러너 (41) | **1** | `ReasonGenerationRunnerTest` A3 `restoresInterruptFlagAndRecordsPortError` |
| M18 | 컨트롤러 `parseStatus`: 허용값 밖이면 null | WebMvc·목록 통합 (119) | **8** | WebMvc L4 4건·통합 L4 4건(`DONE`·`planning`·`계획중`·`""`) |
| M19 | `AsyncConfig`: 큐 용량 프로퍼티 무시 | `AsyncConfigTest`·포화 통합 (6) | **3** | D9 2건, A7 통합 |
| M20 | event_log payload 에 `userId` 추가(3키) | 서비스·Step E (66) | **15** | A3·A4·A5·A15·A18 통합(payload 정확히 2키), 서비스 A18 `buildsFailedEventForEveryCause` |
| M21 | `returnArrivalOf` 의 정규화 제거 | DTO·읽기 (107) | **5** | T1 2건, 통합 T2·T3·G2 |
| M22 | 목록 쿼리 `order by updatedAt desc` → `asc` | 목록 통합 (15) | **1** | L1 |
| M23 | 목록 쿼리 `left join` → `join` | 목록 통합 (15) | **1** | L5(항목 0개 Journey 포함) |
| M24 | `changeStatus` 응답 `itemCount` 를 0 | 서비스·상태/메모 (78) | **2** | 서비스 S6, 통합 S1 |

못 잡은 변이는 M6b(동치) 하나뿐이라 약한 AC 는 없다. M6a·M6c 가 잡혔으므로 A14 의 500/501 경계는 보호된다. 커버리지 제외 대상인 `AsyncConfig`(M19)·`ResponseTimes`(M3)·`JourneyResponseDto`(M21)의 변이도 보호 테스트가 잡았다.

작업 후 원본 저장소: `git status --short` **비어 있음**(이 문서 변경 전 기준, 아래 보고서 편집 제외).

## 21. 안정성 (비동기 통합 묶음 3회 연속)

`cd server && ./gradlew cleanTest test --tests "com.npjourney.journey.integration.*"` 를 연속 3회, 매번 `cleanTest` 로 실제 재실행.

| 회차 | 결과 | 소요 |
|---|---|---|
| 1 | 186 / 통과 186 / 실패 0 / 오류 0 / 건너뜀 0 (BUILD SUCCESSFUL) | 1m 8s |
| 2 | 186 / 통과 186 / 실패 0 / 오류 0 / 건너뜀 0 (BUILD SUCCESSFUL) | 1m 5s |
| 3 | 186 / 통과 186 / 실패 0 / 오류 0 / 건너뜀 0 (BUILD SUCCESSFUL) | 1m 4s |

- 플래키 없음. 위 3회와 18.1 의 `check` 1회(통합 186건 포함)까지 총 4회 연속 같은 결과이고, 유일한 시간 의존 단언(A6 응답 0.5초)도 4회 모두 통과했다.
- 같은 날 Docker 없이 도는 묶음(`event`·`entity`·`dto`·`service`·`controller`·`contract`·`JourneyReadDependencyRulesTest`·`common.config`·`pipeline.orchestration`·`PipelineDependencyRulesTest`): 593 / 통과 593 / 실패 0 / 건너뜀 0, 21초.

## 22. 의존·구조 재확인

| 항목 | 결과 |
|---|---|
| `JourneyReadDependencyRulesTest` | 36 / 36 GREEN |
| `OrchestrationDependencyRulesTest`(개정 AC-G4 `controllerImportsOnlyOrchestratorFromPipeline` 포함) | 27 / 27 GREEN |
| `PipelineDependencyRulesTest` | 14 / 14 GREEN |
| `pipeline`·`session`·`user`·`build.gradle`·`resources` 변경 | `git diff … --stat` 비어 있음 |
| `pipeline/orchestration` 소스 7개 | 변경 0(위 diff 가 비어 있음) |

## 23. 리뷰 체크리스트 (Handoff 8.6, 코드 확인)

| # | 항목 | O/X | 근거 |
|---|---|---|---|
| 1 | `session`·`user`·`pipeline`·`build.gradle`·`ErrorCode`·`application*.yml`·`V1__*`·`SecurityConfig` 변경 없음, `pipeline/orchestration` diff 비어 있음, `JourneyController` 변경 없음 | O | 위 18.1·22 의 diff stat |
| 2 | `save` 시그니처 불변, 이벤트는 `save` 트랜잭션 안에서 1회, `save` 오버로드 없음 | O | `JourneyService.save(Journey,String,String)`, `publishEvent` 1회(JourneyServiceTest S1·S4, D5, 변이 M7) |
| 3 | 리스너는 제출만 하고 예외를 던지지 않음, 러너·리스너 모두 catch 뒤 FAILED 기록, 이중 실패는 WARN 만 | O | `JourneyCreatedEventListener`(catch RuntimeException → `failReasons` try/catch), `ReasonGenerationRunner.run`(`StepFailure`·`RuntimeException` catch → `recordFailure`). A16·A17 GREEN, 변이 M5a·M5b. 단 `Error` 는 잡지 않는다(24절 #8) |
| 4 | 포트 호출이 트랜잭션 밖(가상 스레드), `updateReasons`·`failReasons` 가 `CurrentUserProvider` 를 호출하지 않음 | O | `portCallExecutor = newVirtualThreadPerTaskExecutor`, `JourneyService.updateReasons/failReasons` 에 `currentUserProvider` 사용 없음. A10·A12 GREEN |
| 5 | 포트 출력 정규화, 예외 메시지·이유 본문·메모·userId·출발지가 로그·event_log 에 없음 | O | 25절. A4·M6 GREEN, 변이 M13~M15·M20 |
| 6 | `journey/event` 의 pipeline import 가 허용 목록뿐, `journey/{service,entity,dto}` 는 pipeline import 없음 | O | 러너 import: `ReasonResultDto`·`TimelineDto`·`TimelineSlotDto`·`ReasonGeneration` 뿐. D1·D2 GREEN |
| 7 | 404 → 403 순서, 소유자 NULL → 403, JRN-03 userId 불일치 403, 본문 검증 400 이 404 보다 먼저 | O | `loadOwnedWithItems`, `listByUser`, 컨트롤러 `@Valid`. W2·W3·S4·L3 GREEN, 변이 M1a·M1b·M1c·M8 |
| 8 | 컨트롤러는 DTO 만 반환·엔티티 import 없음, 새 요청 DTO 에 메시지 명시 검증 | O | `JourneyManageController` 주입 필드 `JourneyService` 1개, `@NotNull(message=…)`·`@Size(max=500, message=…)`. D3·D4·D7 GREEN |
| 9 | 목록 쿼리 1회·엔티티 로드 0, `items` N회 지연 로딩 없음 | O | 집계 JPQL 2개(`left join`, `cast(count(i) as integer)`). L6·G6 GREEN, 변이 M22·M23 |
| 10 | `updateMemo` 가 flush 후 변환, 모든 응답 시각이 `+09:00`, 엔티티·DB 값 불변 | O | `updateMemo`, `ResponseTimes`. M7·M1·T1~T3 GREEN, 변이 M3·M10·M21 |
| 11 | `@DynamicUpdate` 외 엔티티 변경 없음(setter·public 필드 없음), `Clock` 신규 빈 없음 | O | 엔티티 diff 는 import 1줄 + 어노테이션 1줄씩. `git diff … -- server/src/main` 에 `Clock` 없음. E7 GREEN, 변이 M4 |
| 12 | `AsyncConfig` 가 실행기 이름·기본값을 상수/프로퍼티로 두고 큐 유한, 이름 없는 `@Async` 없음 | O | `STEP_E_EXECUTOR`, 기본 풀 2·큐 50. 소스 전체에서 `@Async` 는 `ReasonGenerationRunner.run` 하나(D8), D9 GREEN, 변이 M19 |
| 13 | 기존 테스트 갱신이 8.7 의 표 범위를 넘지 않음 | O | 기존 파일 변경은 `JourneyCreateIntegrationTest`(AC-A10 의미 교체 1건), `JourneyServiceTest`(생성자 한 줄·발행 검증 추가·단언 약화 없음), `OrchestrationDependencyRulesTest`(G4 파일별 분기), `JourneyPortStubs`·`JourneyIntegrationSupport`(8.7 표의 스텁 교체) |
| 14 | 커버리지 80% 이상, D9·T1·T2(제외 대상 보호 테스트) 존재 | O | 18.2 |

## 24. 알려진 한계·관찰 (프로덕션/Handoff 에 대한 발견, 코드 수정 없음)

모두 AC 위반이 아니며 Verdict 에 영향이 없다.

1. **[낮음~중간] 서버 종료·재시작 시 `PENDING` 고착(Handoff 7.4 #1, 미해결 항목).** 실행기가 인메모리이고 `AsyncConfig` 는 종료 대기(`waitForTasksToCompleteOnShutdown`)를 켜지 않는다. 처리 중·대기 중 작업은 종료 때 유실되고 `reason_status` 가 `PENDING` 으로 남는다. 프론트의 60초 초과 처리(Handoff 7.5 #1)가 전제다.
2. **[낮음] 인터럽트 시 플래그를 복원한 채 `failReasons` 를 호출한다**(`callPort` 의 `InterruptedException` 분기가 `Thread.currentThread().interrupt()` 후 `recordFailure` 로 간다). 단위 테스트 A3 는 mock 이라 이 상태에서 실제 DB 호출이 성공하는지는 검증하지 못한다. 연결 풀에 놀고 있는 커넥션이 있으면 성공하지만, 인터럽트 상태에서 풀이 대기해야 하면 `SQLException` 이 나 `record_failed` WARN 만 남고 `PENDING` 으로 남을 수 있다(추론, 미검증). 실제 발생 시점은 실행기 `shutdownNow` 정도다.
3. **[낮음] UUID near-miss.** 경로 변수는 `UUID.fromString` 계열 변환이라 마지막 그룹이 짧은 값(35자, 예 `7c9e6679-7425-40de-944b-e07fc1f90ae`)도 유효한 UUID 로 받아 400 이 아니라 404 로 간다. 선행 공백도 trim 된다. AC(W4)는 `abc` 같은 명백한 오형식만 요구하므로 위반은 아니다. 엄격한 형식이 필요하면 정규식 검증을 Handoff 가 정해야 한다.
4. **[정보] 후보 빈 목록(A4).** Step E 는 `candidates=[]` 로 포트를 호출한다. 포트 계약상 허용이지만 ③ 합류 시 실제 구현체가 빈 목록에서 동작하고 프롬프트 품질이 충분한지 확인이 필요하다(Handoff 7.4 #2). 테스트는 Fake/스텁만 사용했다.
5. **[정보] Step E 완료(DONE/FAILED)도 `updated_at` 을 갱신**해 JRN-03 "최근 수정순" 이 이유 생성 시점에 바뀐다(Handoff A8, 의도된 부작용). 목록 화면이 이유 생성 직후 순서가 바뀌는 것을 알아야 한다.
6. **[정보] Handoff 2.6 의 컨트롤러 시그니처와 구현 차이.** Handoff 는 `@RequestParam JourneyStatus status` 를 적었지만 S3a 5절 #1(빈 문자열이 null 로 변환돼 200)을 해소하려고 구현은 `String status` 를 받아 `JourneyStatus.valueOf` 로 직접 변환한다(소문자·한글·빈 문자열 → 400). 동작은 AC-JR-L4 를 만족한다. Handoff 문서의 시그니처 표기는 후속 문서 갱신 대상이다.
7. **[정보] A16 "WARN 1줄".** 이중 실패(포트 실패 + `failReasons` 실패)는 WARN 이 2줄(`journey.reason.record_failed`, `journey.reason.failed`)이다. 단일 실패는 정확히 1줄이다. 테스트는 이중 실패를 "예외 비전파·ERROR 없음·WARN 1줄 이상"으로 단언해 둔다(S3a 5절 #4).
8. **[낮음] `Error`(OOM 등)는 러너·리스너가 잡지 않는다.** `RuntimeException` 만 잡는다. 비동기 스레드의 `Error` 는 Spring 의 기본 비동기 예외 처리로 로그가 남고 `PENDING` 이 남는다. 계약상 문제는 아니다.
9. **[정보] 테스트의 시간 의존 단언 1건**(A6: 포트가 매달려도 201 이 호출 진입 후 0.5초 안에 돌아옴). 이 검증에서 4회(`check` 1회 + 통합 3회) 모두 통과했고 구현이 동기로 기다리면 실패하는 판별력이 있다. 부하가 큰 CI 에서는 여유를 볼 필요가 있다.
10. **[정보] 같은 Journey 에 Step E 중복 실행 방지 없음**(Handoff A9 가정). 현재는 `save` 1회 = 이벤트 1회라 문제 없고, EDT-02/06 재사용 때 정해야 한다.

## 25. 로그·민감정보

- `journey/**`·`common/config` 의 로그 호출 11곳(INFO 1, WARN 6, DEBUG 4)을 소스로 확인했다. INFO/WARN 줄의 인자는 `journeyId`, `cause`, `elapsedMs`, `applied`, `total`, `errorType`(예외 **클래스 단순 이름** + `BusinessException` 이면 `ErrorCode` 이름), `operation`, `reason=JOURNEY_NOT_FOUND` 뿐이다. 예외 메시지·추천 이유 본문·메모·`userId`·`sessionId`·출발지는 없다.
- 예외 객체는 DEBUG 줄(`journey.reason.trace`)에만 붙고 `application.yml` 에 로깅 레벨 설정이 없어 기본 INFO 라 출력되지 않는다(Handoff 2.11 허용).
- 검증 테스트(GREEN): 단위 A4(`warnsWithoutExceptionMessage`·`warnsWithErrorCodeName`), 리스너 A17(`warnsOnceWithoutSensitiveValues`), 통합 A4(`genericExceptionIsRecordedWithoutLeakingItsMessage`, 로거 캡처), 통합 M6(`memoNeverAppearsInLogs`, 200·400·403·404 경로), W8(응답 본문 비노출). 변이 M15(예외 메시지를 로그에 포함)를 5건이 잡았다.
- event_log payload 는 `journeyId`·`cause` 2키뿐(A3·A18, 변이 M20). `user_id`·`session_id` 는 컬럼에만 들어간다.

## 26. QA Verdict

```
[QA Verdict] PASS
- 테스트: 2226/2226 통과, 실패 0, 오류 0, 건너뜀 0, 이 슬라이스의 @Disabled·assumeTrue 신규 0 (베이스라인 1750 + 476)
- 커버리지: 전체 라인 98.5% / 분기 97.2%. journey/service 100%·100%, journey/event 98.3%·96.2%, journey/controller 100%·100%, journey/entity 100%·83.3%. journey/dto·AsyncConfig 는 측정 제외이며 D9·T1·T2·DTO 검증 테스트가 GREEN 으로 보호
- AC: 90개 전부 매핑, 필수 35개 전부 GREEN
- 변이: 29건 중 28건 검출, 1건(M6b > → >=)은 동치 변이. 핵심 변이 ②③④⑤⑦ 전부 검출
- 안정성: 비동기 통합 묶음 186건 × 3회 전부 통과(65~69초), 플래키 없음
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/journey-read.tdd.md
```
