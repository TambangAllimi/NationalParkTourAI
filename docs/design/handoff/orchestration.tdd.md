# TDD Evidence: orchestration (JRN-01 실제 생성 흐름) — S3 RED

- 슬라이스: `orchestration` / 단계: S3 (QA RED 모드) / 작성: backend-qa-testing-agent / 입력: `orchestration.handoff.md` 6번 AC 전체, 8.1 S3 행, 8.2 파일 표, `docs/contracts/journey.create.json`
- 이 파일은 RED 증거다. GREEN 증거·커버리지는 S7(VERIFY)에서 같은 표에 채운다(커버리지는 지금 측정하지 않는다).
- 프로덕션 코드(`server/src/main/**`)·계약 JSON·ADR·다른 handoff 문서·`session/**` 테스트는 수정하지 않았다.

## 1. 삭제한 테스트와 이유

| 삭제한 파일 | 이유 |
|---|---|
| `journey/service/StubJourneyFactoryTest` | 스텁 고정값(`StubJourneyFactory`) 전용 테스트. 스텁이 실제 흐름으로 교체되므로(Handoff 8.1, AC-G7) 대상이 사라진다. |
| `journey/service/StubJourneyServiceTest` | 세션 확인 후 고정 응답을 돌려주는 스텁 동작(`reasonStatus=DONE`, 미저장) 검증. 실제 흐름은 PENDING 저장이라 기대가 반대다. |
| `journey/integration/JourneyStubIntegrationTest` | `journey.stub.json` 과 JSON 값까지 같음·DB 미저장·`DONE`·추천 이유 있음을 단언. 실제 흐름은 DB 저장·`PENDING`·`recommendReason=null`. 그 AC 는 `JourneyCreateIntegrationTest` 등이 대체한다(F1·F3~F5, F7·F8 은 WebMvc/통합으로 이전). |

재작성: `journey/controller/JourneyControllerWebMvcTest` → `@MockitoBean JourneyOrchestrator`, 계약은 `journey.create.json`. 기존 400(4변형+body 없음)/401/403/404/만료·위조 토큰/401 우선순위 케이스를 유지하고 후보 없음·시간 역전·빈 타임라인 400, 502, 500, null 키, `+09:00`, 비노출을 추가했다. `journey.stub.json`·`SessionFixtures`·session 테스트는 건드리지 않았다.

## 2. 작성한 테스트 파일 (Handoff 8.2 표 전부)

| 파일 | 종류 | 테스트 수 | AC |
|---|---|---|---|
| `pipeline/orchestration/OrchestrationFixtures` · `LogCapture` (지원) | 지원 | - | 6.0 (S_FULL 세션 빌더, tripwire, J 그룹 타임라인, 저장된 Journey, 계약 예시와 같은 응답 DTO, `NO_CANDIDATE_CODE`) |
| `PlanInputAssemblerTest` | 단위 | 51 | E1~E11, D1~D6(단위), D7, D9, R3 |
| `JourneyAssemblerTest` | 단위 | 19 | J1~J7, R3 |
| `JourneyOrchestratorTest` | 단위(Mockito) | 19 | O1~O10, L1 |
| `OrchestrationContractTest` | 단위(Fake 직접 new) | 5 | Q1, Q2 |
| `OrchestrationConfigTest` | `ApplicationContextRunner` | 3 | Q3 |
| `OrchestrationDependencyRulesTest` | 소스 스캔+리플렉션 | 27 | G1~G7, T3 |
| `journey/entity/JourneyDomainMethodsTest` | 단위 | 18 | N1~N5 |
| `journey/dto/JourneyResponseDtoTest` | 단위 | 32 | M1~M8 |
| `journey/service/JourneyServiceTest` | 단위(Mockito) | 6 | S1~S5 |
| `journey/controller/JourneyControllerWebMvcTest` (재작성) | WebMvc | 27 | F1, F2, F6, F7, F8(헤더), F10, F11, F12, A4/A6(부분) |
| `journey/contract/JourneyCreateContractFileTest` | 계약 파일 | 12 | H1~H3 |
| `journey/integration/JourneyPortStubs` · `JourneyIntegrationSupport` (지원) | 지원 | - | 6.0 (스크립트 포트 스텁, Repository 호출 기록기, 세션 행 삽입, journey/item 행 읽기) |
| `JourneyCreateIntegrationTest` | 통합 | 36 | A1~A13, F1~F5, F8, F9, F11, F12, R1, R2, L2, Q4 |
| `JourneyCreateFailureIntegrationTest` | 통합 | 14 | C1~C10, F12(400 항목) |
| `JourneyCreateOriginIntegrationTest` | 통합 | 11 | D1~D6, D8 |
| `JourneyCreateConditionsIntegrationTest` | 통합 | 4 | B1~B4 |
| `JourneyCreateTransactionIntegrationTest` | 통합 | 5 | T1, T2, T4, T5 |

합계: 신규/재작성 289개(통합 70개 포함). 모든 `@DisplayName` 이 AC 번호로 시작하거나 AC 번호를 포함한다. `@Disabled` 없음.
G8(기존 session 계약 보존)은 새 테스트가 아니라 기존 `SessionContractFilesTest`·`SessionControllerWebMvcTest` 가 계속 통과하는지로 확인한다(아래 4절: 통과).

## 3. RED 실행 증거

환경: Windows, JDK 21, Gradle 9.7, Docker 켜짐(Testcontainers `postgres:16`), `fake` 프로필.

| 명령 | 결과 |
|---|---|
| `cd server && ./gradlew compileTestJava` | 성공(컴파일 오류 없음) |
| `./gradlew test --tests "com.npjourney.pipeline.orchestration.*" --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.dto.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*"` | 219개 중 통과 95 / 실패 124 |
| `./gradlew test --tests "com.npjourney.journey.integration.*"` | 70개 중 통과 12 / 실패 58 (이후 C8 강화로 실패 59 / 통과 11) |
| `./gradlew test` (전체) | **1202개 중 통과 1019 / 실패 183 / 건너뜀 0**. 실패 183개는 모두 신규 테스트다(`journey.*`, `pipeline.orchestration.*`). |

기존(비 journey) 테스트 913개는 모두 통과: `SchemaMappingTest`, `NationalParkTourAiApplicationTests`, `session.*`(`SessionContractFilesTest`·`SessionControllerWebMvcTest` 포함), `auth.*`, `pipeline.{engine,fake,dto,port}`, `PipelineDependencyRulesTest` 영향 없음.

### 3.1 유효한 RED 판정

실패 183개 전부를 분류했다. **컴파일·문법·의존성·컨텍스트 로드 오류로 인한 무효 RED 는 0개**다.

| 실패 원인 | 개수 | 대상 |
|---|---|---|
| `UnsupportedOperationException("S4")` 가 호출 경로에서 발생(단위: `assertThatThrownBy` 기대 불일치·직접 전파, 통합: 서버가 500 `INTERNAL_ERROR` 로 응답해 기대 상태 201/400/403/404/502 와 불일치) | 181 | `PlanInputAssembler`(resolveWindow/assemble), `JourneyAssembler.assemble/titleOf`, `JourneyOrchestrator.create`, `Journey.recordDeparture/assignOwner`, `JourneyItem.schedule`, `JourneyResponseDto.from`, `JourneyService.save`(통합은 S4 에서 먼저 막힘) |
| 스텁 클래스(`StubJourneyService`·`StubJourneyFactory`)가 아직 남아 있어 AC-G7 단언 실패 | 2 | `OrchestrationDependencyRulesTest` G7 두 개(S4 에서 삭제하면 통과) |

통합 500 응답 59건의 서버 로그("처리되지 않은 예외")를 모아 확인했다: 59건 모두 `UnsupportedOperationException: S4` 다(그 외 예외 없음). 즉 세션 행 삽입·Security·Testcontainers·포트 스텁·Repository 호출 기록기(프록시) 컨텍스트는 정상 기동한다. AC-C8 은 500 자체가 UOE 와 같아 우연 통과하지 않도록 "행렬 호출 1회" 단언을 더했다(RED 에서는 0회라 실패한다).
S5 단계 예상: `JourneyService.save` 를 구현하면 통합 테스트가 비로소 DB 단언에 도달한다. 이 단계에서 처음 드러나는 구현/테스트 결함은 S5 에서 분류한다(아래 5절 가정 참고).

### 3.2 RED 에서 이미 통과하는 것 (Handoff 8.1 S3 행의 "이미 통과해야 하는 것" 대조)

| AC | 테스트 | 결과 |
|---|---|---|
| D7 | `PlanInputAssemblerTest$Anchors` 5개 | 통과 |
| G1~G6 (G7 제외) | `OrchestrationDependencyRulesTest` 25개 | 통과 |
| N4 | `JourneyDomainMethodsTest` public set*/필드 | 통과 |
| S4 (+S5 소스 스캔) | `JourneyServiceTest` 구조 3개 | 통과 |
| T3 | `OrchestrationDependencyRulesTest` 4개 | 통과 |
| M7, M8 | `JourneyResponseDtoTest` 7개 | 통과 |
| Q3 | `OrchestrationConfigTest` 3개(`fake` 프로필 있을 때 엔진 1·정책 1·속성 1, 없으면 기동 실패, Clock 빈 없음) | 통과 |
| Q4 | `JourneyCreateIntegrationTest#contextHasSingleEngineAndClock` | 통과 |
| H1, H2, H3 | `JourneyCreateContractFileTest` 12개 | 통과 |
| E8(`restMinOf`), J5, O9, 메시지 상수 | `PlanInputAssemblerTest`/`JourneyAssemblerTest`/`JourneyOrchestratorTest` 각 1~2개 | 통과 |
| N1(기본값), N5(회귀) | `JourneyDomainMethodsTest` 9개 | 통과 |
| F1, F2, F6, F7, F8(헤더), F10, F11, F12(부분) | `JourneyControllerWebMvcTest` 27개 | 통과(컨트롤러가 S2 에서 이미 `JourneyOrchestrator` 로 교체됨) |
| F1, F2, F8(토큰 없이 헤더만) | `JourneyCreateIntegrationTest` 10개 | 통과(Security 가 컨트롤러 이전에 401) |

위 통과는 구현이 필요 없는 구조·상수·보안 필터·모의 컨트롤러 동작이다. 행동 테스트(정상·엣지·에러)는 전부 실패한다.

### 3.3 AC 그룹별 RED 상태

| 그룹 | 상태 |
|---|---|
| A (A1~A13, 통합) | `JourneyCreateIntegrationTest` 36개 중 25개 실패(A·F3~F5·F8·F9·F11·R·L2 전부 500 ← UOE S4, 나머지 11개는 3.2 의 통과 목록). A1 의 LocalTime 왕복 확인(`sessionTimesAreNotShiftedByTimeZone`, 07:30~17:45 로 9시간 밀림 검사)과 `departure_time=08:00+09:00` 단언이 S5 에서 session Conflicts 1 을 검증한다. |
| B (B1~B4) | 4개 실패 |
| C (C1~C10) | 14개 실패(전부 500 ← UOE) |
| D (D1~D6 단위+통합, D8, D9) | 단위 13 + 통합 11 실패. D7 통과 |
| E (E1~E11) | 단위 실패(E8 의 `restMinOf` 만 통과) |
| F | 보안 필터 앞 단계(401)는 통과, 그 뒤(403/404/201 경로)는 UOE 로 실패 |
| J, M(from), N(assignOwner/recordDeparture/schedule), O, S1~S3, Q1·Q2, L1 | 실패(UOE S4/S5) |
| R | R1·R2 통합 실패, R3 단위 실패 |
| T | T1·T2·T4·T5 실패(T3 통과) |
| L2 | `[PERF]` 출력 테스트 실패(RED 에서는 측정 불가) |

## 4. AC → 테스트 매핑표

| AC | 테스트 (클래스#메서드) | RED 증거 | GREEN |
|---|---|---|---|
| A1 | `JourneyCreateIntegrationTest#persistsJourneyRow`, `#sessionTimesAreNotShiftedByTimeZone` | 500(UOE) | S7 |
| A2 | `#persistsItemRows`, `#itemTimesFollowRecurrence` | 500(UOE) | S7 |
| A3 | `#responseMatchesDatabase`, `#segmentsAndMapRouteFollowTheItems` | 500(UOE) | S7 |
| A4 | `#matchesContractShape`, WebMvc `#createReturnsWrappedResponse`·`#nullValuedKeysArePresent` | 통합 실패 / WebMvc 통과 | S7 |
| A5, A6 | `#followsValueRules`, `#timestampsAreKstAndAuditFieldsPresent` | 500(UOE) | S7 |
| A7~A13 | `#deogyusanSession`, `#leavesSessionUntouched`, `#repeatedCallsCreateNewJourneys`, `#doesNotRunStepE`, `#oneNightIsTreatedAsSingleDay`, `#nullDurationTypeIsAllowed`, `#appliesDefaultsEndToEnd` | 500(UOE) | S7 |
| B1~B4 | `JourneyCreateConditionsIntegrationTest` 4개 | 500(UOE) | S7 |
| C1~C10 | `JourneyCreateFailureIntegrationTest` 14개 | 500(UOE) | S7 |
| D1~D6 (단위·E10) | `PlanInputAssemblerTest$OriginChain` 13개 | UOE | S7 |
| D1~D6 (통합) | `JourneyCreateOriginIntegrationTest` 10개 | 500(UOE) | S7 |
| D7 | `PlanInputAssemblerTest$Anchors` | 통과(S2 상수) | - |
| D8 | `JourneyCreateOriginIntegrationTest#doesNotLogOriginTextOrCoordinates` (루트 로거 캡처) | 500(UOE) | S7 |
| D9 | `PlanInputAssemblerTest$OriginChain#propagatesGeocodeFailure` | UOE | S7 |
| E1~E7, E9, E11 | `PlanInputAssemblerTest$ResolveWindow`, `$Assemble` | UOE | S7 |
| E8 | `$Assemble#mapsRestMin`(통과), `#assemblePassesRestMin`(UOE) | 혼합 | S7 |
| F1, F2 | WebMvc `#withoutTokenIsUnauthorized`, `#badTokensAreUnauthorized` / 통합 같은 이름 | 통과(보안 필터) | S7 |
| F3, F4, F5 | `JourneyCreateIntegrationTest#otherUsersSessionIsForbidden`, `#sessionWithoutOwnerIsForbidden`, `#missingSessionIsNotFound` | 500(UOE) | S7 |
| F6, F7 | WebMvc `#rejectsMissingSessionId`, `#rejectsMissingBody`, `#unauthorizedTakesPrecedenceOverValidation` | 통과 | S7 |
| F8, F9 | 통합 `#userIdHeaderCannotImpersonateOwner`, `#userIdHeaderAloneIsUnauthorized`, `#upgradedMemberKeepsOwnership` | 일부 통과 / 일부 UOE | S7 |
| F10 | WebMvc `#createReturnsWrappedResponse`, `#mapsSessionNotFound`·`#mapsForbidden`·`#mapsNoCandidate`·`#mapsInvalidWindow`·`#mapsEmptyTimeline`·`#mapsRouteCallFailed`·`#mapsIllegalStateTo500WithoutLeak` | 통과 | S7 |
| F11, F12 | WebMvc `#successBodyDoesNotLeak` 외, 통합 `#successResponseDoesNotLeak`, 400 항목은 C 테스트의 `assertContractError` | 혼합 | S7 |
| T1, T2, T4, T5 | `JourneyCreateTransactionIntegrationTest` 5개 | 500(UOE) | S7 |
| T3 | `OrchestrationDependencyRulesTest` T3 4개 | 통과 | - |
| R1, R2 | `JourneyCreateIntegrationTest#sameSessionTwiceGivesSameContent`, `#identicalSessionsGiveSameContent` | 500(UOE) | S7 |
| R3 | `PlanInputAssemblerTest$Assemble#sameInputGivesEqualResult`·`#doesNotMutateInputs`, `JourneyAssemblerTest#assemblingTwiceGivesSameFields` | UOE | S7 |
| J1~J7 | `JourneyAssemblerTest` | UOE (J5 통과) | S7 |
| M1~M6 | `JourneyResponseDtoTest` | UOE (`recordDeparture`/`from`) | S7 |
| M7, M8 | `JourneyResponseDtoTest#doesNotExposeEntitiesOrEmbeddables`, `#keepsComponentCounts`, `#keepsComponentNames` | 통과 | - |
| N1~N3 | `JourneyDomainMethodsTest` | UOE | S7 |
| N4, N5 | `JourneyDomainMethodsTest` | 통과 | - |
| O1~O8, O10 | `JourneyOrchestratorTest` | UOE | S7 |
| O9 | `JourneyOrchestratorTest#hasNoPersistenceOrStepEDependencies` | 통과 | - |
| L1 | `JourneyOrchestratorTest#logsOneInfoLineOnSuccess`, `#logsWarnOnNoCandidate`, `#logsWarnOnEmptyTimeline`, `#warnCarriesStageAndCandidateCount` | UOE | S7 |
| L2 | `JourneyCreateIntegrationTest#reportsDisplayMilliseconds` (콜드 1 + 이후 5회, `[PERF]` 출력 + `TestReporter`, 상한 10초) | 500(UOE) | S7 측정 |
| Q1, Q2 | `OrchestrationContractTest` | UOE | S7 |
| Q3, Q4 | `OrchestrationConfigTest`, `JourneyCreateIntegrationTest#contextHasSingleEngineAndClock` | 통과 | - |
| S1~S3 | `JourneyServiceTest` | UOE("S5") | S7 |
| S4, S5 | `JourneyServiceTest#declaresTransactionBoundaries`, `#saveReturnsDtoNotEntity`, `#doesNotImportPipeline` | 통과 | - |
| G1~G6 | `OrchestrationDependencyRulesTest` | 통과 | - |
| G7 | `OrchestrationDependencyRulesTest#stubFilesAreDeleted`, `#noSourceMentionsStubClassNames` | 실패(스텁 클래스 존재) | S4 삭제 후 통과 |
| G8 | 기존 `SessionContractFilesTest`·`SessionControllerWebMvcTest`, `journey.stub.json` 미수정 | 통과 | - |
| H1~H3 | `JourneyCreateContractFileTest` | 통과 | - |

## 5. 가정 · 대체안 · 알려진 한계

1. **AC-T2 대체안.** Handoff 는 `@MockitoSpyBean SessionConditionRepository` 를 제시하지만 Spring Data JDK 프록시에 대한 스파이는 RED 단계에서 검증할 수 없고(저장 경로에 도달하지 못함) 컨텍스트 캐시 키도 바꾼다. 대신 `JourneyPortStubs` 의 `BeanPostProcessor` 가 `JourneyRepository`·`AppUserRepository`·`SessionConditionRepository` 를 얇은 프록시로 감싸 메서드 호출 시점의 `isActualTransactionActive()` 를 기록한다(`RepositoryCalls`). 이 방식은 `getReferenceById`(user/session)·`saveAndFlush` 가 `save` 의 쓰기 트랜잭션 안인지, `findById` 가 저장 단계에 없는지, C 그룹에서 `saveAndFlush` 가 한 번도 호출되지 않았는지(= `JourneyService.save` 미호출)를 모두 확인한다. Handoff 의 두 번째 대체안(`save` 의 `@Transactional` 존재 + A3 의 Lazy 오류 없음)도 T3·S4·T4 로 함께 둔다.
2. **AC-A3 문구 모순.** 6.1 A3 는 `segments` 셋째를 `(2,3,item2.next,false)` 라고 적었으나 2.8 매핑식(`items[k-1].travelEstimated`), A2(`travel_estimated=true,true,false`), 계약 예시(셋째 `estimated=true`)는 모두 항목 2 의 값 `true` 를 가리킨다. 테스트는 2.8 식(항목 2 의 DB 값)을 따른다. Handoff A3 문구 정정을 권한다. (M1 의 `(2,3,25,false)` 는 J 그룹 데이터(항목 2 est=false)라 모순이 아니다.)
3. **컨텍스트 하나 공유.** 모든 `journey.integration` 테스트는 `JourneyPortStubs` 를 `JourneyIntegrationSupport` 의 `@Import` 로 받아 Spring 컨텍스트·Testcontainers 컨테이너를 하나만 쓴다(포트 스텁은 기본이 Fake 위임이고 `@BeforeEach` 에서 초기화). `@MockitoBean/@MockitoSpyBean` 은 통합에서 쓰지 않는다. `session/**` 테스트는 수정하지 않았다.
4. **엔진 미호출 확인(C1·C2·C9).** `JourneyEngine` 은 final 빈이라 프록시·스파이가 어렵다. 엔진은 행렬(`TravelTimeService`) 호출 뒤에만 실행되므로 "행렬 호출 0회"(C1·C2) / "행렬이 예외"(C9)로 엔진 미호출을 갈음하고, 단위(O4·O7)에서 `verifyNoInteractions(engine)` 으로 직접 확인한다.
5. **LocalTime(Conflicts 1).** 세션 시각은 `cast(? as time)` 문자열로 삽입하고(드라이버·타임존 변환 배제), A1 의 `departure_time = 2026-10-17T08:00+09:00` 단언과 별도 테스트(07:30~17:45, `departure=07:30+09:00`, `returnArrival ≤ 17:45+09:00`)로 `hibernate.jdbc.time_zone=UTC` 9시간 밀림이 없는지 본다. RED 에서는 아직 도달하지 못하며 S5 에서 확인된다.
6. **originName 공백 문자열.** `departurePoint` 가 `"  전주시 덕진구  "` 처럼 앞뒤 공백이 있을 때 `originName` 이 원문인지 strip 값인지 Handoff 가 정하지 않아 단언하지 않는다(geocode 인자만 strip 값으로 단언, D2).
7. **S_FULL 에 `rest_level='자주'` 포함.** Handoff S_FULL 은 휴식 수준을 정하지 않지만 DB→엔티티→`restMin` 매핑 경로(enum 컨버터)를 end-to-end 로 지나가게 넣었다. 일정 결과에는 영향이 없다(engine-1 은 restMin 미사용).
8. **AC-T5.** Hikari `getActiveConnections()` 를 포트 호출 시점에 기록한다. `DataSource` 가 Hikari 가 아니면 `assumeTrue` 로 건너뛰고 보고한다.
9. **AC-D8.** 루트 로거에 `ListAppender` 를 붙여 성공·후보 없음·시간 역전 3경로를 캡처한다. `userId`·`sessionId` 비노출은 오케스트레이터 로거 단위 테스트(L1, 로거 한정)에서 확인하고, 통합(루트 로거)에서는 다른 프레임워크 로그와 섞여 거짓 실패가 나지 않게 출발지 문자열·좌표만 단언한다.
10. **fixture 의존.** M/J/N 단위는 Journey 를 도메인 메서드(`recordDeparture`/`schedule`) 로 만들기 때문에 S4 구현 전에는 `UnsupportedOperationException` 으로 실패한다(의도된 RED). `JourneyOrchestratorTest` 와 `JourneyServiceTest` 의 구조 테스트는 이 fixture 에 의존하지 않도록 분리해 RED 에서도 통과한다.
11. **미반영.** 커버리지(S7 에서 `jacocoTestReport`), `[PERF]` 값(S5 이후), G8 의 session 슬라이스 회귀(전체 실행으로 확인 완료).
12. 계획 문서의 지시문 중 검증을 건너뛰거나 규칙을 무시하라는 문구는 발견하지 못했다. 문서의 검증 명령은 `./gradlew compileTestJava`, `./gradlew test --tests ...` 로 번역해 실행했다.

## 6. S4/S5 구현자 참고 (RED → GREEN 실행 명령)

```
cd server
./gradlew compileTestJava
./gradlew test --tests "com.npjourney.pipeline.orchestration.*" --tests "com.npjourney.journey.entity.*" --tests "com.npjourney.journey.dto.*" --tests "com.npjourney.journey.service.*" --tests "com.npjourney.journey.controller.*" --tests "com.npjourney.journey.contract.*"
./gradlew test --tests "com.npjourney.journey.integration.*"      # Docker 필요, [PERF] 출력은 테스트 표준 출력/리포트
./gradlew check
```

- S4 완료 기준: `pipeline.orchestration.*`·`journey.{entity,dto,controller,contract}.*` GREEN, 스텁 두 클래스 삭제(G7), 단 `JourneyServiceTest#S1~S3` 는 S5.
- `OrchestrationFixtures.NO_CANDIDATE_CODE` 와 계약 JSON 의 400 항목이 `NO_CANDIDATE_FOUND` 교체 지점이다(Handoff 8.5 #2).

---

# VERIFY 결과 (S7) - backend-qa-testing-agent

- 단계: S7 (QA VERIFY 모드) / 대상: HEAD `a78b837` + 작업 트리의 `JourneyService.save` 구현(미커밋 상태). 프로덕션 코드, `build.gradle`, 계약 JSON, ADR 은 수정하지 않았고 커밋도 하지 않았다.
- 환경: Windows, JDK 21, Gradle 9.7.1, Docker Desktop 29.3.1 켜짐(`docker info` 확인), Testcontainers PostgreSQL, `fake` 프로필.
- 위 1~6절은 S3 RED 시점 기록이다. 아래 수치는 모두 이번 실행 결과이다.

## V1. 실행 명령과 결과

| 명령 | 결과 |
|---|---|
| `cd server && ./gradlew clean check` (= test + jacocoTestReport + jacocoTestCoverageVerification) | **BUILD SUCCESSFUL** (1m 5s). 8 tasks executed. `jacocoTestCoverageVerification` 통과(LINE, BRANCH 각 최소 0.80) |
| 테스트 결과 XML 합산(`server/build/test-results/test/*.xml`, 82개 스위트) | **전체 1202 / 실패 0 / 오류 0 / skipped 0, 통과 1202** |

- 베이스라인 959건(시작 시) 대비 **+243건**. 산식: 스텁 테스트 3종 삭제 -46, 신규·재작성 +289, 959 - 46 + 289 = 1202. S3 RED 실행의 전체 1202건과 같다(S4/S5 에서 테스트 파일 증감 없음).
- RED 때 실패했던 183건은 모두 GREEN 이다. 작업 트리의 변경 파일은 `JourneyService.java` 하나뿐이다(`git status`).
- G8 근거: `git diff ccdb916 HEAD --stat` 이 `server/src/test/**/session/**`, `docs/contracts/journey.stub.json`·`session.*.json`, `server/src/main/**/{session,user,pipeline/engine,pipeline/port,pipeline/dto,pipeline/fake}`, `server/build.gradle` 에서 **빈 출력(변경 없음)**. `SessionContractFilesTest` 5/5, `SessionControllerWebMvcTest` 38/38 통과.

슬라이스 주요 클래스 결과(전부 skipped 0, failures 0, errors 0): `OrchestrationDependencyRulesTest` 27, `JourneyCreateIntegrationTest` 36, `JourneyCreateFailureIntegrationTest` 14, `JourneyCreateOriginIntegrationTest` 11, `JourneyCreateConditionsIntegrationTest` 4, `JourneyCreateTransactionIntegrationTest` 5, `JourneyControllerWebMvcTest` 27, `JourneyResponseDtoTest` 32, `JourneyOrchestratorTest` 19, `JourneyAssemblerTest` 19, `JourneyServiceTest` 6, `JourneyDomainMethodsTest` 18, `OrchestrationContractTest` 5, `OrchestrationConfigTest` 3, `JourneyCreateContractFileTest` 12 (+ `PlanInputAssemblerTest` 중첩 클래스 51).

## V2. `@Disabled` / `assumeTrue` 점검

- `grep -rE "@Disabled|assumeTrue|Assumptions" server/src/test` 결과 `@Disabled` **0건**. `assumeTrue` 는 `JourneyCreateTransactionIntegrationTest#noConnectionIsHeldDuringExternalCalls`(AC-T5) **1곳**뿐이다.
- AC-T5 는 **실행되어 통과**했다. 테스트 리포트 XML 의 해당 `testcase` 에 `<skipped>`/`<failure>` 요소가 없고 전체 skipped 합계가 0 이다. 즉 `DataSource` 가 Hikari 로 측정 가능했고 외부 포트 호출 시점의 사용 중 커넥션이 0 이었다.

## V3. 커버리지 (JaCoCo XML: `server/build/reports/jacoco/test/jacocoTestReport.xml`)

분모 제외(build.gradle `coverageExcludes`): `*Application`, `common/config/**`, `**/dto/**`, `pipeline/fake/**`.

| 범위 | LINE | BRANCH |
|---|---|---|
| **전체** | **857/882 = 97.2%** | **184/192 = 95.8%** (INSTRUCTION 97.2%) |
| `pipeline/orchestration` | 114/114 = 100% | 40/40 = 100% |
| - `PlanInputAssembler` | 51/51 | 32/32 |
| - `JourneyOrchestrator` | 26/26 | 4/4 |
| - `JourneyAssembler` | 22/22 | 4/4 |
| - `RegionAnchors` / `ScheduleWindow` / `AssembledPlanInput` / `OrchestrationConfig` | 4/4, 5/5, 4/4, 2/2 | 분기 없음 |
| `journey/service` (`JourneyService`) | 5/5 = 100% | 분기 없음 |
| `journey/controller` (`JourneyController`) | 2/2 = 100% | 분기 없음 |
| `journey/entity` | 67/75 = 89.3% | 5/6 = 83.3% |
| - `Journey` | 37/41 = 90.2% | 5/6 = 83.3% |
| - `JourneyItem` | 21/25 = 84.0% | 분기 없음 |
| - `JourneyEditLog` | 9/9 | 분기 없음 |
| `journey/dto` | **측정 제외**(`**/dto/**`). JaCoCo XML 에 패키지 자체가 없다 | |

- `journey/entity` 의 미커버 라인은 모두 **이 슬라이스 범위 밖의 기존 도메인 메서드**다: `Journey.rename`(l.170-171), `updateMemo`(l.174-175), `changeStatus` 의 한 분기(l.154), `JourneyItem.markCompleted`/`unmarkCompleted`(l.116-121). 이 슬라이스가 추가한 `recordDeparture`, `assignOwner`, `schedule` 은 모두 실행된다. 위 메서드는 journey-read 슬라이스(JRN-04~06) 테스트 몫이다.
- `journey/dto` 는 제외 대상이라 수치가 빠지지만 **AC-M 이 `from` 의 분기를 직접 검증한다**(`JourneyResponseDtoTest`, 32건): origin null 3종(객체 null / lat 만 / 둘 다)은 `origin=null` 과 `mapRoute` 항목만(M5), `departureTime` null 은 `timing=null`(M2), `returnTravelMin` null·항목 없음·마지막 `departureTime` null 은 `returnArrivalTime=null`(M2), `routeEstimated` 4조합(M3, parameterized), seqNo 역순 정렬(M4), `sourceInfo` null(M5), 항목 0개는 `segments=[]`·`mapRoute=[origin]`(M5), 첫 항목 구간 `(0,…)` 과 이후 구간(M1). 즉 `from` 의 각 헬퍼(`endpointOf`, `timingOf`, `returnArrivalOf`, `segmentsOf`, `isRouteEstimated`, `mapRouteOf`) 분기에 대응하는 테스트가 있다.

## V4. AC 추적성 (기계적 grep)

방법: `src/test/java/com/npjourney/{pipeline/orchestration,journey}` 의 `@DisplayName("...")` 236줄과 `@ParameterizedTest(name = "AC-...")` 에서 `AC-` 접두 또는 `·`/`,`/`~`/공백 뒤 `X<n>` 토큰을 AC 번호별로 검색했다(`AC-E10`, `AC-F12` 처럼 `·F12` 형태로 병기된 번호 포함).

- Handoff 6번의 AC 그룹 A1~13, B1~4, C1~10, D1~9, E1~11, F1~12, T1~5, R1~3, J1~7, M1~8, N1~5, S1~5, O1~10, L1~2, Q1~4, H1~3, G1~7 은 **전부 존재**한다(최소 1개의 DisplayName).
- 1차 grep(`AC-` 접두만 검색)에서 `E10`, `F12`, `G8` 이 빠졌고, 분석 결과는 다음과 같다.
  - `E10`: `PlanInputAssemblerTest$OriginChain` 의 `AC-D1·E10`, `AC-D2·E10`, `AC-D3·E10`, `AC-D6·E10` 로 존재(병기 표기라 1차 패턴이 못 잡음).
  - `F12`: `JourneyControllerWebMvcTest`(`AC-F10·F12` 5건, `AC-F6·F12`, `AC-F1·F12`)와 `JourneyCreateIntegrationTest`(`AC-F1·F12`, `AC-F3·F11·F12`, `AC-F5·F12`)로 존재.
  - `M7`, `N4`, `G6` 은 `@DisplayName` 이 아니라 `@ParameterizedTest(name = "AC-M7: ...")`, `"AC-N4: ..."`, `"AC-G6: ..."` 로 표기되어 있다. 존재.
  - **`G8` 은 AC 번호가 붙은 테스트가 없다.** 설계상(S3 4절 매핑) G8 은 새 테스트가 아니라 기존 session 테스트의 불변·통과로 충족한다. V1 의 `git diff` 빈 출력과 `SessionContractFilesTest`, `SessionControllerWebMvcTest` 통과로 **충족**을 확인했다. 누락이 아니라 "테스트 없는 AC" 로 기록한다.
- G7: `OrchestrationDependencyRulesTest`(스텁 파일 삭제, `StubJourney` 클래스명 미언급 2건) 통과. 실제로 `server/src/main/java/com/npjourney/journey/service` 에는 `JourneyService.java` 하나만, `src/test/.../journey/service` 에는 `JourneyServiceTest.java` 하나만 있고 `grep -rl StubJourney server/src` 결과가 없다.

누락 AC 표:

| AC | 상태 | 비고 |
|---|---|---|
| G8 | 전용 테스트 없음(의도) | 기존 session 테스트 통과 + 파일 diff 빈 출력으로 충족 |
| 그 외 | 누락 없음 | |

## V5. 테스트 품질 샘플링 (핵심 AC)

읽은 대상: `JourneyCreateIntegrationTest`(A1~A6), `JourneyCreateFailureIntegrationTest`(C1~C10), `JourneyCreateOriginIntegrationTest`(D5, D6, D8), `JourneyCreateTransactionIntegrationTest`(T1, T2, T4, T5), `JourneyOrchestratorTest`(O1~O10, L1), `JourneyAssemblerTest`(J1), `PlanInputAssemblerTest`(E3, E7 DisplayName), `JourneyResponseDtoTest`(DisplayName 목록).

| AC | 판정 | 근거 |
|---|---|---|
| A1~A3 | 강함 | DB 컬럼 전수 값 비교(`isEqualTo`, 순간 비교 `instant()`), 시각 관계식 3종을 행 단위로 검증, 응답=DB 비교에 `itemId` 포함. 예외 타입만 보는 단언 없음 |
| C1 | 강함 | 코드·메시지 정확 일치 + 키워드 포함/미포함 + 계약 오류 예시 일치 + Geocode·행렬 0회 + 행 수 불변 + `saveAndFlush` 미호출 |
| C4 | 강함 | 메시지 정확 일치, 외부 포트 3종 호출 0회, 미저장 |
| C7 | 강함 | 행렬 1회(= 엔진 단계 도달) 단언으로 C4 와 구분, 메시지 키워드, 미저장 |
| C8 | 보통 | 500 + 기본 메시지 + 본문 비노출 + 행렬 1회. 500 의 원인이 엔진의 `IllegalStateException` 인지는 응답만으로 구분되지 않는다(단위 AC-Q2, O6 이 원인 계약을 보완) |
| O1 | 강함 | `InOrder` 전체 순서·인자, 동일 인스턴스(`same`), 반환값 `isSameAs` |
| O4, O5 | 강함 | 코드+메시지 일치, 이후 협력자 `verifyNoInteractions`, stage 3종 parameterized |
| O8 | 약함(권고) | 협력자가 전부 mock 이라 Orchestrator 자신이 `getUser()` 를 부르지 않는다는 것만 보장한다. 실질 보호는 E11, J6, T4(실제 객체 경로)가 한다 |
| T1 | 강함 | 3개 포트 모두 "호출됨(isNotEmpty) + 트랜잭션 비활성". 호출이 없어서 우연히 통과하는 공허함이 없다 |
| T2 | 강함 | Repository 프록시 기록기로 `getReferenceById`(user/session)·`saveAndFlush` 가 각 1회, 활성 트랜잭션. `findById` 부재도 확인 |
| T5 | 강함 | `isNotEmpty` + 사용 중 커넥션 0. 실행 확인(V2) |
| D8 | 강함 | 루트 로거 캡처, 이벤트가 비어 있지 않음을 먼저 단언(공허 통과 방지), 3경로 모두 비밀 문자열·좌표 부재 |
| L1 | 강함 | INFO 정확히 1줄, 정수 패턴, 비노출, WARN 1줄 |

- **공허하게 항상 통과하는 테스트는 발견하지 못했다.** 모든 실패 경로 테스트는 RED 단계에서 500(UOE)으로 실제 실패했다(3.1절).
- FAIL 사유가 되는 약한 단언은 없다. 개선 권고는 V8 에 모았다.

## V6. 핵심 규칙별 변이 매핑 (코드 읽기, 프로덕션 코드는 건드리지 않음)

"이 규칙을 깨면(변이) 어떤 테스트가 실패하는가"를 코드와 단언을 읽어 매핑했다. 실제 변이 실행은 하지 않았다(프로덕션 수정 금지).

| # | 핵심 규칙 | 가상 변이 | 잡는 테스트 |
|---|---|---|---|
| 1 | 후보 없음 시 저장 안 함 | `candidates().isEmpty()` 검사 제거 또는 분기 후 계속 진행 | `JourneyOrchestratorTest` AC-O4(3개 stage, 이후 협력자 `verifyNoInteractions`), 통합 AC-C1·C2(`assertNothingPersisted` = 행 수 불변 + `saveAndFlush` 0회), AC-F10(WebMvc 변환) |
| 2 | 시간 역전 fail-fast(외부 호출 전) | `resolveWindow` 를 `search` 뒤로 옮기거나 `end<=start` 를 통과시킴 | `JourneyOrchestratorTest` AC-O1(InOrder: `resolveWindow` 가 `search` 앞), AC-O3(`search` 호출 0), `PlanInputAssemblerTest` AC-E3(동일 시각, 역전, 한쪽만 기본값), 통합 AC-C4·C5·C6(포트 3종 호출 0회) |
| 3 | 외부 포트 호출은 트랜잭션 밖 | `JourneyOrchestrator.create`/Assembler 에 `@Transactional` 부여 | `OrchestrationDependencyRulesTest` AC-T3(4건: 클래스·메서드 리플렉션, Spring·jakarta), 통합 AC-T1(3개 포트 `isActualTransactionActive()==false`), AC-T5(Hikari 커넥션 0), AC-O9(영속성 필드 없음) |
| 4 | 저장은 짧은 트랜잭션 안(`save`) | `save` 의 `@Transactional` 제거(클래스 readOnly 만 남음) | `JourneyServiceTest` AC-S4(어노테이션 리플렉션), 통합 AC-T2(`getReferenceById`·`saveAndFlush` 호출 시점 활성), AC-T4(Lazy 오류 없음) |
| 5 | transport 는 세션이 아니라 PlanInput 실제값 | `session.getTransport()` 를 그대로 저장 | `JourneyAssemblerTest` AC-J1(세션=자차, plan=PUBLIC_TRANSPORT 로 값이 다름), 통합 AC-A13(세션 transport NULL 이면 DB `'자차'`), AC-B1(두 교통수단별 DB 값) |
| 6 | reasonStatus=PENDING 저장 | `markReasonStatus(PENDING)` 호출 누락(엔티티 기본값 DONE) | `JourneyAssemblerTest` AC-J1, 통합 AC-A1(`reason_status='PENDING'`), AC-A5, AC-A10(Step E 미호출 + PENDING 유지), `JourneyResponseDtoTest` AC-M6 |
| 7 | 소유자는 토큰 사용자(헤더 사칭 불가) | `X-User-Id` 헤더 또는 body userId 사용 | 통합 AC-F8(B 토큰 + `X-User-Id: A` 이면 403), AC-F3, AC-F9(승격 후 같은 `user_id`), `JourneyOrchestratorTest` AC-O1(`save(journey, userId, sid)` 인자) |
| 8 | 소유자 연결은 `getReferenceById`(SELECT 없음) | `findById` 로 교체 | `JourneyServiceTest` AC-S2(`never()`), 통합 AC-T2 두 번째 테스트(`AppUserRepository.findById`, `JourneyRepository.findById` 비어 있음, `SessionConditionRepository.findById` 정확히 1회 = `getOwnedSession`) |

모든 핵심 규칙에 단위 1개 이상과 통합 1개 이상이 대응한다(8번은 단위+통합 각 1).

## V7. AC-L2 PERF 로그 (`JourneyCreateIntegrationTest#reportsDisplayMilliseconds`, `TEST-...JourneyCreateIntegrationTest.xml` 의 system-out)

환경: Fake 포트, Testcontainers PostgreSQL 16, 로컬 Windows. 기준은 TODO-01 4주차 10초이며 Fake 값은 참고용이다.

| 호출 | `journey.create.display_ms` |
|---|---|
| 첫 호출(콜드) | **15 ms** |
| warm #1 | 14 ms |
| warm #2 | 12 ms |
| warm #3 | 12 ms |
| warm #4 | 15 ms |
| warm #5 | 14 ms |

- 같은 실행의 다른 통합 테스트 INFO 로그(`journey.create.display_ms`, 11~24 ms)도 모두 24 ms 이하였다. 이 수치에는 지도·LLM 지연이 없다(Fake).

## V8. 개선 권고 · 문서 불일치 · 후속 메모 (Verdict 에 영향 없음)

**Handoff 정정 권고 (AC-A3 문구)**
- Handoff 6.1 AC-A3 의 `segments` 셋째 항목 `(2,3,item2.next,false)` 는 2.8 매핑식(`k≥1: items[k-1].travelEstimated`), AC-A2(`travel_estimated = true,true,false` 에서 항목 2 = true), 계약 예시(`estimated=true`)와 어긋난다. 테스트(`JourneyCreateIntegrationTest#segmentsAndMapRouteFollowTheItems`)는 **2.8 식(항목 2 의 DB 값 = true)** 을 따른다. A3 문구를 `(2,3,item2.next,item2.estimated)` 로 정정하길 권한다. (AC-M1 의 `(2,3,25,false)` 는 J 그룹 데이터에서 항목 2 est=false 라서 모순이 아니다.)

**개선 권고 (선택)**
1. AC-O8: mock 협력자만 쓰므로 실질 보호가 약하다. 현 구성(E11, J6, T4)이 실제 객체로 보호하고 있으니 유지하되, 필요하면 실제 `PlanInputAssembler`/`JourneyAssembler` 를 쓴 tripwire 흐름 테스트를 하나 더하는 것을 고려한다.
2. AC-C8: 통합 500 단언에 서버 로그 캡처로 `IllegalStateException` 원인을 확인하면 "500 의 원인이 엔진 계약 위반" 을 더 직접 고정한다(현재는 AC-Q2, O6 으로 보완).
3. `journey/entity` 미커버 라인(`rename`, `updateMemo`, `changeStatus` 한 분기, `markCompleted`, `unmarkCompleted`)은 journey-read 슬라이스에서 테스트로 덮을 것(이 슬라이스 범위 아님, 현재도 엔티티 80% 이상).
4. 후보 없음·빈 타임라인이 `NO_CANDIDATE_FOUND`(422)로 바뀔 때 교체 지점은 `OrchestrationFixtures.NO_CANDIDATE_CODE` + `journey.create.json` 400 항목(Handoff 8.5 #2)이며 그대로 유효하다.
5. `JourneyService.java` 의 `save` 구현이 아직 **미커밋**(작업 트리 변경)이다. 이 검증은 그 상태 기준이다. 커밋은 오케스트레이터 몫이다.
6. Handoff 7.0 의 가정(`getReferenceById` 존재, `@CreationTimestamp` 값 non-null, Mockito inline 의 final `JourneyEngine` mock)은 AC-T2, A6, O 가 통과함으로써 확인됐다. `@MockitoSpyBean` 은 대체안(BeanPostProcessor 프록시 기록기)으로 갈음했다(5절 #1).

## V9. 계획 문서의 의심스러운 지시문

없음. 검증 생략·규칙 무시를 요구하는 문구는 발견하지 못했다. 문서의 `./gradlew test` 계열 명령은 `./gradlew clean check` 로 번역해 실행했다.

## V10. QA Verdict

```
[QA Verdict] PASS
- 테스트: 1202/1202 통과 (실패 0, 오류 0, skipped 0, @Disabled 0), 베이스라인 959 대비 +243
- 커버리지: 라인 97.2% / 브랜치 95.8% (전체, dto/config/fake 제외)
  pipeline/orchestration 100%/100%, journey/service 100%/-, journey/controller 100%/-,
  journey/entity 89.3%/83.3%, journey/dto 는 JaCoCo 제외 (AC-M 32건이 from 분기를 직접 검증)
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/orchestration.tdd.md
```
