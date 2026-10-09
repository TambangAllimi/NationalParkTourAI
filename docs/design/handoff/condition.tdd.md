# TDD Evidence: condition (RED 모드 S3 + VERIFY 모드 S7)

> VERIFY 결과는 문서 끝 8장. **QA Verdict: PASS** (1507/1507 GREEN, 게이트·슬라이스 커버리지 통과, 필수 AC 54개 전부 GREEN).

- 슬라이스: `condition` (SES-02 보완 입력, USR-02/03 프로필, USR-04 프리필) / 입력: `condition.handoff.md` 2장, 6.0 테스트 구성, 6.1 AC-A1~AC-M6, 7.6 칩 매핑표, 부록 A 계약 JSON 4개 / 작성: QA (RED 모드)
- 상태: **RED 확인 완료.** 프로덕션 코드(`server/src/main/**`)와 `build.gradle` 수정 없음, 커밋 없음(오케스트레이터가 RED 체크포인트로 커밋). 구현은 S4(정책·엔티티)·S5(서비스·DTO·변환)에서 한다.

## 1. RED 실행 증거

```
cd server
./gradlew compileTestJava      # BUILD SUCCESSFUL (컴파일 오류 없음)
./gradlew test                 # 1507 tests completed, 340 failed   (BUILD FAILED, 의도된 RED)
```

| 구분 | 전체 | 통과 | 실패 | 비활성화 |
|---|---|---|---|---|
| 기존 테스트 (부수 수정 3개 파일 포함) | 959 | 959 | 0 | 0 |
| 새 테스트 (20개 클래스) | 548 | 208 | 340 | 0 |
| 합계 | 1507 | 1167 | 340 | 0 |

- **회귀 0**: 기존 959건은 모두 통과한다. `SessionControllerWebMvcTest`(38), `AuthControllersWebMvcTest`(47), `SessionConditionServiceTest`(14)도 통과한다.
- `@Disabled` 0건. 문법·의존성·컨텍스트 로딩·컴파일 오류로 인한 실패 **0건**(무효 RED 0).

### 실패 340건의 사유 분류

| 분류 | 건수 | 설명 |
|---|---|---|
| (a) `UnsupportedOperationException: S4` 직접 | 220 | 정책·엔티티·서비스·변환 뼈대 본문이 던진 예외가 테스트에서 그대로 터짐 |
| (b) 단언 실패, 원인이 UOE | 119 | 기대한 `BusinessException`(404/403/400) 대신 UOE가 나온 경우 26(단위), 통합에서 UOE가 `GlobalExceptionHandler` 를 거쳐 500 `INTERNAL_ERROR` 가 되어 `expected: 200 but was: 500` 등으로 실패 93(통합) |
| (c) 단언 실패, 그 밖 | 1 | `SessionRefineTx2FailureIntegrationTest`(AC-H6). 응답 500 단언은 UOE 500 으로도 우연히 맞고, 이어서 tx1 반영분(`travel_style='사진 위주'`)이 null 이라 실패한다. 원인은 역시 SES-02 미구현(UOE)이다 |

문법·의존성·컨텍스트·컴파일 오류(무효 RED) 0건. 통합 테스트 컨텍스트(`ConditionExtraction` 을 `@MockitoBean` 으로 대체, `@MockitoSpyBean EventLogRepository`)는 모두 기동했다.

## 2. 테스트 클래스별 결과 (새 테스트)

| 테스트 클래스 | 계층 | 전체 | 통과 | UOE(a) | 단언·UOE 원인(b) | 그 밖(c) |
|---|---|---|---|---|---|---|
| session.policy.ConditionMergePolicyTest | 단위 | 65 | 1 | 63 | 1 | 0 |
| session.policy.QuickAnswerTest | 단위 | 27 | 1 | 26 | 0 | 0 |
| session.entity.SessionConditionRefineMethodsTest | 단위 | 65 | 3 | 62 | 0 | 0 |
| session.service.ConditionConflictEventsTest | 단위 | 12 | 1 | 11 | 0 | 0 |
| session.service.SessionRefineServiceTest | 단위(Mockito) | 40 | 0 | 27 | 13 | 0 |
| session.service.SessionConditionRefineFlowServiceTest (tx1·tx2·prefill) | 단위(Mockito) | 26 | 0 | 18 | 8 | 0 |
| user.service.UserProfileServiceTest | 단위(Mockito) | 13 | 0 | 9 | 4 | 0 |
| session.dto.ConditionExtractRequestDtoTest | 단위 | 7 | 7 | 0 | 0 | 0 |
| session.dto.ConditionResponseJsonTest | 단위(JsonMapper) | 7 | 7 | 0 | 0 | 0 |
| user.dto.UserProfileResponseDtoTest | 단위 | 4 | 0 | 4 | 0 | 0 |
| session.ConditionStructureRulesTest | 구조(스캔·리플렉션) | 20 | 20 | 0 | 0 | 0 |
| session.contract.ConditionContractFilesTest | 계약 파일 | 10 | 10 | 0 | 0 | 0 |
| session.controller.SessionExtractWebMvcTest | 웹 슬라이스 | 38 | 38 | 0 | 0 | 0 |
| user.controller.UserProfileWebMvcTest | 웹 슬라이스 | 59 | 59 | 0 | 0 | 0 |
| session.integration.SessionRefineIntegrationTest | 통합 | 35 | 0 | 0 | 35 | 0 |
| session.integration.SessionRefineConflictIntegrationTest | 통합 | 15 | 0 | 0 | 15 | 0 |
| session.integration.SessionRefineSecurityIntegrationTest | 통합 | 41 | 24 | 0 | 17 | 0 |
| session.integration.SessionRefineTx2FailureIntegrationTest | 통합 | 1 | 0 | 0 | 0 | 1 |
| user.integration.UserProfileIntegrationTest | 통합 | 47 | 29 | 0 | 18 | 0 |
| user.integration.UserPrefillIntegrationTest | 통합 | 16 | 8 | 0 | 8 | 0 |
| **합계** | | **548** | **208** | **220** | **119** | **1** |

지원 클래스(테스트 아님): `session/support/ConditionFieldCase`(8필드 파라미터 케이스), `session/support/ConditionFixtures`(계약 파일 이름·응답 값), `session/integration/ConditionIntegrationTestSupport`(`SessionIntegrationTestSupport` 상속, `@MockitoBean ConditionExtraction`, JdbcTemplate 헬퍼).

### 이미 통과하는 새 테스트 208건과 이유 (RED 가 아닌 항목)

뼈대(S2)에 이미 구현된 것 — 실제 `SecurityConfig`(필터 401), Jackson 역직렬화·enum/형식 400, `@NotBlank`, `GlobalExceptionHandler`, 컨트롤러 매핑·DTO record, `ConditionMergeResult` 검증, `ConditionExtractRequestDto` compact 생성자·`toString`, 서비스가 mock 인 슬라이스 — 만으로 성립한다. Handoff 9.1 S3 가 예고한 "이미 통과해야 하는 것"(AC-G1, G4, G8, J7, J9 의 Jackson/검증 400, AC-B12, AC-M3~M4)과 일치한다.

| 묶음 | 건수 | 이유 |
|---|---|---|
| 웹 슬라이스 2클래스 | 97 | 서비스 mock. 200 래퍼·키 집합·계약 값 비교, 400, 401, 403·404 변환, 미정의 필드 무시 |
| 계약 파일·구조 | 30 | 계약 JSON 형식, 소스 스캔·리플렉션 |
| DTO·JSON 직렬화 | 14 | `@JsonUnwrapped` 평면 18키와 `HH:mm` 유지가 **이미 성립한다**(AC-L6, Handoff 7.1 가정 ① 확인: 평면 17필드 대체안 불필요) |
| 통합 중 보안·Jackson 400·401 | 61 | 토큰 없음·만료·위조 401, `X-User-Id` 만으로 401, sessionId 누락 400, 깨진 JSON·415, 프로필 enum 오류 400(`GROUP_BUS` 포함), `app_user` 없는 경우 등 서비스 이전 단계에서 끝나는 케이스 |
| 단위 일부 | 6 | `ConditionMergeResult` null 검증, `eventTypeConstant`, `SessionCondition` 구조 3, `QuickAnswer` 상수 5개 |

## 3. 사용자 여정 (Handoff 재사용)

새로 만들지 않고 Handoff 6.1 의 A~M 여정을 그대로 썼다. 대표: "개발자로서 보완 입력이 폼 값을 절대 덮어쓰지 않길 원한다"(A), "사용자로서 D-4 에서 칩과 자유 텍스트로 조건을 보완하길 원한다"(C), "AI 가 실패해도 칩이 사라지지 않길 원한다"(E), "LLM 호출이 트랜잭션 밖에서 일어나길 원한다"(H).

## 4. AC ↔ 테스트 매핑

DisplayName 에 AC ID 가 들어 있다(한 케이스가 여러 AC 를 겸하면 모두 표기). 약칭: MP=ConditionMergePolicyTest, QA=QuickAnswerTest, SC=SessionConditionRefineMethodsTest, CE=ConditionConflictEventsTest, RS=SessionRefineServiceTest, FL=SessionConditionRefineFlowServiceTest, UP=UserProfileServiceTest, SW=SessionExtractWebMvcTest, UW=UserProfileWebMvcTest, SI=SessionRefineIntegrationTest, CI=...ConflictIntegrationTest, GI=...SecurityIntegrationTest, TF=...Tx2FailureIntegrationTest, PI=UserProfileIntegrationTest, FI=UserPrefillIntegrationTest, ST=ConditionStructureRulesTest, CF=ConditionContractFilesTest, JS=ConditionResponseJsonTest.

| AC | 테스트 | RED 증거 | GREEN 증거 |
|---|---|---|---|
| A1~A11 (필수 A1·A2·A3·A5) | MP (8필드 파라미터 × {비어 있음 / 같음 / 다름 / 추출 null}, 공백, strip, 순서, null 인자, 불변·결정론, travelStyle 전체 비교) | UOE | S4 |
| B1·B2 (필수 B1) | QA | UOE | S4 |
| B3~B8 (필수 B4·B6) | SC$ApplyQuickAnswers | UOE | S4 |
| B9 (필수) | SC$ApplyExtracted (8필드 × {채움 / 엔티티 값 있어 무시 / applied null / 공백 엔티티}, 8필드 밖 불변) | UOE | S4 |
| B10·B11 | SC$ApplyRefineText, SC$ToExtractedCondition | UOE | S4 |
| B12 | SC$Structure (setter 부재, public 메서드 5개, applyForm 회귀) | 이미 통과 | 통과 |
| C1~C12 (필수 C1·C2·C3·C9·C11) | SI (+ SI#matchesRefineContract), 단위: FL$ApplyRefineInput | 500(UOE) / UOE | S5 |
| D1·D2·D3 (필수) | RS$WithoutUserText, RS$WithUserText, SI#blankUserTextNeverCallsExtraction·alreadyInputIsConditionAfterChips (Mockito `verifyNoInteractions`·`times(1)`·`ArgumentCaptor`) | UOE / 500 | S5 |
| D4·D5·D6 | SI, RS (`InOrder`) | UOE / 500 | S5 |
| E1~E3 (필수) | SI#llmFailureStillSucceedsWithSavedChips (4가지: `LLM_CALL_FAILED`, `IllegalStateException`, `RuntimeException`, null), RS$ExtractionFailure | 500 / UOE | S5 |
| E4·E5·E6 | SI (본문 노출 금지, 재시도), RS (`OutputCaptureExtension`: sessionId·예외 클래스명만 로그) | 500 / UOE | S5 |
| F1·F3·F4 (필수) | CI, FL$ApplyExtractionResult, SI#formValuesAreNeverOverwritten (6행) | 500 / UOE | S5 |
| F2·F5·F6·F7·F8·F9 | CI, CE (이스케이프 6종 + sessionId) | 500 / UOE | S5 |
| F10 | FL$ApplyExtractionResult (save N회, `applyExtracted` 정확히 1회는 `spy`) | UOE | S5 |
| G1 (필수) | SW, GI (401, 만료·위조 8, `X-User-Id`) | 이미 통과 | 통과 |
| G2·G3 (필수) | GI, FL$ApplyRefineInput, RS$Propagation | 500 / assert(UOE) | S5 |
| G4·G8 (필수 G4) | SW, GI | 이미 통과 | 통과 |
| G5·G6·G7 (필수 G5·G7) | RS$ChipParsing, GI (11가지 입력, 400/404/403/401 순서) | assert(UOE) / 500 | S5 |
| G9·G10·G11 | GI, FL, GI#successResponseDoesNotLeak | 500 / assert(UOE) | S5 |
| G12 | ConditionExtractRequestDtoTest | 이미 통과 | 통과 |
| H1·H2·H3 (필수) | SI#externalCallRunsOutsideTransactionAfterTx1Commit (Answer 안에서 `isActualTransactionActive`/`isSynchronizationActive`/별도 커넥션 조회), RS 단위 | 500 | S5 |
| H4 (구조) | ST (`@Transactional` 부재·존재, readOnly 여부) | 이미 통과 | 통과 |
| H5 (필수) | RS$Propagation, FL | UOE | S5 |
| H6 (선택) | TF (`@MockitoSpyBean EventLogRepository`, 별도 컨텍스트) | assert(UOE 원인) | S5 |
| I1~I10 (필수 I1~I4·I6) | PI, UP$Get, UW, UserProfileResponseDtoTest | 500 / UOE | S5 |
| J1~J14 (필수 J1·J2·J3·J5·J6·J8) | PI, UP$Upsert, UW$PutProfile | 500 / UOE (J5·J6·J7·J9 의 400/401 은 이미 통과) | S5 |
| K1~K9 (필수 K1·K2·K4~K7) | FI, FL$Prefill, UW$Prefill | 500 / UOE | S5 |
| L1~L4 | 모든 `ApiJson.successData/error` + `assertContractError`, SI·PI·FI·UW·SW 의 계약 값 비교 | 혼합 | S5 |
| L5 | CF | 이미 통과 | 통과 |
| L6 (필수) | JS, SW#returns200MatchingContract | **이미 통과** | 통과 |
| L7 | JS#sessionResponseStaysSeventeenKeys, SI#sessionResponsesStaySeventeenKeys, 기존 계약 테스트 | 이미 통과 / 500 | 통과 / S5 |
| L8 | JS | 이미 통과 | 통과 |
| M1·M2·M4·M5 | ST | 이미 통과 | 통과 |

## 5. 만들지 않은 AC 와 사유

| AC | 사유 |
|---|---|
| M3 (pipeline/dto 11, port 8 불변) | 기존 `PipelineDependencyRulesTest` 가 이미 확인한다(이번 실행에서도 통과). 중복 작성하지 않았다 |
| M6 (git diff 에 금지 파일 변경 없음) | 코드 리뷰 항목이라 테스트로 만들 수 없다. 이번 S3 에서 `git status` 로 `server/src/main/**`·`build.gradle` 무변경을 확인했다 |
| L7 의 `journey.stub.json` 일부 | 기존 `JourneyControllerWebMvcTest`·`JourneyStubIntegrationTest` 가 계속 통과하는지로 확인한다(이번 실행에서 통과) |
| AC-C2 의 "event_log 0행" 등 "확인 항목" | 별도 케이스가 아니라 해당 케이스 안의 단언으로 포함했다 |

## 6. 메모

- **구현 가능성 검증(프로덕션 무수정):** 저장소 밖 임시 디렉터리에 `server/` 를 복사하고 뼈대 본문만 채운 임시 구현을 만들어 같은 테스트를 돌렸다. **1507/1507 통과**(실패 0). 즉 테스트 자체의 오류(잘못된 기대값, Mockito strict stub 불일치, 컨텍스트 문제)는 없고 H1·H2·H6 같은 까다로운 통합 케이스도 구현 가능하다. 변이 확인으로 임시 구현의 `SessionRefineService` 에 `@Transactional` 을 붙이면 `AC-H1·H2·H3`(통합)와 `AC-H4`(구조)가 실패함을 확인했다(테스트가 공허하지 않음). 임시 구현은 저장소에 반영하지 않았다.
- **부수 수정(기존 테스트 3개, 추가만):** `SessionControllerWebMvcTest` 에 `@MockitoBean SessionRefineService`, `AuthControllersWebMvcTest` 에 `@MockitoBean UserProfileService`·`SessionConditionService`, `SessionConditionServiceTest` 에 `@Mock UserProfileRepository`·`EventLogRepository`. 기존 단언은 바꾸지 않았다. 이 환경 오류(`NoSuchBeanDefinitionException`)는 RED 로 세지 않는다.
- **해석한 모호한 부분:**
  - 충돌 payload 의 문자열 값에 앞뒤 공백이 있을 때 strip 한 값을 기록하는지 Handoff 가 명시하지 않았다. 앞뒤 공백이 있는 충돌 값을 단정하는 테스트는 만들지 않았다(공백은 같은 값 판정·applied 에서만 검증).
  - `{"staminaLevel":""}`(빈 문자열 enum)의 Jackson 처리는 규정되지 않아 테스트하지 않았다.
  - 웹 슬라이스는 서비스가 mock 이라 "quickAnswers 에 null 원소" 의 400 을 서비스가 던지는 `INVALID_REQUEST` 로 시뮬레이션하고(컨트롤러가 null 원소를 서비스까지 전달함을 `verify` 로 확인), 실제 400 은 `SessionRefineServiceTest`·`SessionRefineSecurityIntegrationTest` 에서 확인한다.
  - AC-J2 의 `updatedAt` 은 오프셋 표기가 규정되지 않아 `Instant` 로 비교한다(Handoff A20). AC-J13 은 PUT(Hibernate 시각)과 GET(DB 값)이 ms 단위로 다를 수 있어 1초 허용 오차를 둔다.
- **리플렉션 사용처:** `SessionConditionRefineMethodsTest`·`UserProfileServiceTest` 등에서 `ReflectionTestUtils.setField` 는 **준비 단계 전용**(공개 setter 가 없는 보완 값·`@MapsId` userId·`updatedAt` 세팅, Handoff 2.4 가 지시)이다. 검증은 공개 getter 로만 한다. `ConditionStructureRulesTest`·`SessionConditionRefineMethodsTest$Structure` 의 리플렉션은 AC-B12·M4·H4 가 요구하는 구조 검증이다.
- **통합 테스트 구성:** 모두 `ConditionIntegrationTestSupport`(`@MockitoBean ConditionExtraction`)를 상속해 컨텍스트 1개를 공유하고, AC-H6 만 `@MockitoSpyBean EventLogRepository` 때문에 별도 컨텍스트다. 테스트 메서드에 `@Transactional` 을 쓰지 않고, 테스트마다 USR-01 로 새 사용자를 만든다. 세션·프로필 선행 데이터는 JdbcTemplate insert 이며 SES-01 왕복 검증(AC-C11, K7, 계약 시나리오)만 SES-01 을 거친다.
- Handoff·계획 문서에서 검증 생략·규칙 무시를 요구하는 문구는 발견하지 못했다.

## 7. 다음 단계 (S4·S5 구현자)

- S4: `ConditionMergePolicy.merge`, `QuickAnswer.fromCode`·접근자 3개, `SessionCondition` 새 메서드 4개 → `session.policy.*`, `session.entity.*` 단위 테스트 GREEN.
- S5: `ConditionConflictEvents.of`, `SessionRefineService.extractAndSave`, `SessionConditionService` tx1·tx2·prefill, `UserProfileService`, `UserProfileResponseDto.from/empty` → 나머지 GREEN. `ConditionExtractResponseDto` 는 `@JsonUnwrapped` 그대로 유지(AC-L6 통과 확인).
- VERIFY 에서 `./gradlew check`(커버리지 80%), AC 매핑 재확인, 이 문서에 GREEN 증거를 이어 쓴다.

---

## 8. VERIFY 증거 (S7, QA VERIFY 모드)

- 대상: 구현 커밋 `59c7beb`(GREEN), RED 커밋 `6e826bf`, 시작 기준 `76a218e`. 프로덕션 코드·`build.gradle` 수정 없음, 커밋 없음.
- 환경: Docker Desktop(Testcontainers PostgreSQL 16) 정상. "Docker environment" 연쇄 실패 0건.

### 8.1 전체 실행 (`cd server && ./gradlew cleanTest check`, 테스트 강제 재실행)

| 항목 | 결과 |
|---|---|
| 빌드 | BUILD SUCCESSFUL (58s), `jacocoTestCoverageVerification` 통과 |
| 테스트 | 전체 1507, 통과 1507, 실패 0, 오류 0, 스킵 0 (결과 XML 101개 합산) |
| 새 테스트 | 20개 클래스 548건 전부 통과(RED 때 340건 실패 → 0건) |
| 기존 테스트 | 959건 전부 통과(회귀 0) |
| `@Disabled` | `server/src/test` 전체 grep 0건 |
| 테스트 불변 | `git diff 6e826bf HEAD -- server/src/test` 비어 있음. 구현 커밋은 `server/src/main` 8개 파일만 변경 |

### 8.2 커버리지 (JaCoCo XML 직접 집계: `build/reports/jacoco/test/jacocoTestReport.xml`)

게이트 규칙: 전체 합계 LINE·BRANCH 각 80% 이상. **측정 제외(분모 아님):** `**/*Application.class`, `**/common/config/**`, `**/dto/**`(record), `**/pipeline/fake/**`. 따라서 `session/dto`, `user/dto`(요청·응답 DTO)는 커버리지 수치에 없고, 대신 DTO 단위·직렬화 테스트(`ConditionExtractRequestDtoTest`, `ConditionResponseJsonTest`, `UserProfileResponseDtoTest`)와 계약 비교로 검증한다.

| 구분 | 라인 | 분기 |
|---|---|---|
| **전체 게이트 합계** | 916/945 = **96.9%** | 202/210 = **96.2%** |

| 슬라이스 패키지 | 측정 대상 | 라인 | 분기 | 80% |
|---|---|---|---|---|
| session/policy | O | 54/54 = 100% | 20/20 = 100% | 통과 |
| session/service | O | 70/70 = 100% | 16/16 = 100% | 통과 |
| session/controller | O | 4/4 = 100% | 분기 없음 | 통과 |
| session/entity | O | 54/54 = 100% | 24/24 = 100% | 통과 |
| user/service | O | 16/16 = 100% | 2/2 = 100% | 통과 |
| user/controller | O | 4/4 = 100% | 분기 없음 | 통과 |
| user/entity | O | 22/22 = 100% | 분기 없음 | 통과 |
| session/repository, user/repository | O | 코드 라인 없음(인터페이스) | - | 해당 없음 |
| session/dto, user/dto | **제외** | - | - | 제외 대상 |

클래스별(분기 100% 미만 클래스 없음): `ConditionMergePolicy` 32/32, 20/20 · `QuickAnswer` 17/17 · `ConditionMergeResult` 4/4 · `ConditionConflict` 1/1 · `SessionRefineService` 24/24, 8/8 · `SessionConditionService` 39/39, 8/8 · `ConditionConflictEvents` 7/7 · `SessionCondition` 54/54, 24/24 · `UserProfileService` 14/14, 2/2 · `UserService` 2/2 · `SessionController` 4/4 · `UserController` 4/4 · `AppUser` 12/12 · `UserProfile` 10/10. 미커버 분기 0이라 테스트를 추가하지 않았다. (슬라이스 밖 참고: `common/exception` 분기 9/12, `common/enums` 분기 11/14, `journey/entity` 라인 42/54 는 이 슬라이스 소관이 아님.)

### 8.3 AC 대조 (Handoff 6.1)

- Handoff 6.1 AC 122개 중 `필수` 표시 54개: 전부 4장 표에 매핑돼 있고, 대응 테스트가 전부 통과한다. 소스의 `@DisplayName` 에 AC ID 가 있는지 스캔했고, 파라미터 테스트(AC-A5, C11, D1, E2·E3, J5·J6 등)는 결과 XML 의 개별 케이스 이름에는 AC ID 가 빠지고 컨테이너 이름에만 남는다(표시 문제일 뿐 실행·통과는 확인).
- 매핑 없는 AC 는 5장에 사유가 있는 M3(기존 `PipelineDependencyRulesTest` 가 담당, 이번에도 통과), M6(코드 리뷰 항목: 위 `git diff` 로 금지 파일 변경 없음 확인) 2개뿐이다. 둘 다 필수가 아니다.
- 4장의 "S4/S5" GREEN 증거 칸은 이번 실행으로 채워진다: 위 8.1 의 548/548.

### 8.4 5번 필수 테스트 재확인 (모두 GREEN)

| 필수 항목 | 대표 테스트 |
|---|---|
| 폼 값 불변(병합 단위) | `ConditionMergePolicyTest` AC-A2, A3, A6, A11 / 엔티티 이중 방어 `SessionConditionRefineMethodsTest` AC-B9 / DB 불변 `SessionRefineIntegrationTest` AC-C3 |
| userText 없으면 `ConditionExtraction` 0회 | `SessionRefineServiceTest` AC-D1·D5(null·빈·공백·`\n\t`, 칩 유무 모두), `SessionRefineIntegrationTest` AC-D1·C4·C7(`verifyNoInteractions`) |
| LLM 실패여도 칩 반영분 저장 + 200 | `SessionRefineIntegrationTest` AC-E1~E4(`LLM_CALL_FAILED`, `IllegalStateException`, `RuntimeException`, null), `SessionRefineServiceTest` AC-E1~E3·E6 |
| 충돌 시 event_log 1행 | `SessionRefineConflictIntegrationTest` AC-F1, F3(1·2·6행), F4(충돌 없음 0행), F6(이스케이프) |
| 403 / 404 / 401 | `SessionRefineSecurityIntegrationTest` AC-G1(401, 만료·위조·`X-User-Id`), G2(403), G3(404), G7(우선순위), `SessionExtractWebMvcTest` |
| USR-02 프로필 없음 → null 필드 | `UserProfileIntegrationTest`·`UserProfileServiceTest`·`UserProfileResponseDtoTest` AC-I2, I10 |
| USR-03 두 번 호출 시 1행 유지 | `UserProfileIntegrationTest`·`UserProfileServiceTest` AC-J2, J12 |
| 계약 JSON 일치 | `ConditionContractFilesTest`, `ConditionResponseJsonTest`, 각 통합·웹 슬라이스의 `ApiJson`·`ContractAssertions` 비교 AC-L1~L8 |

### 8.5 변이 확인 (테스트가 공허하지 않음을 증명)

프로덕션 파일은 저장소 밖 임시 복사본(스크래치패드 아래 `mut/server`, `docs/contracts` 포함, `.env` 제외)에서만 변이했고 작업 후 복사본을 삭제했다. 원본 `server/src/main` 은 변경하지 않았다(`git status` 깨끗). 변이 전 복사본에서 같은 테스트가 통과함을 먼저 확인했다.

| # | 변이 | 실행 범위 | 결과 |
|---|---|---|---|
| a | `ConditionMergePolicy` 가 현재 값이 있어도 추출 값을 applied 로 반환(enum·문자열 둘 다) | `ConditionMergePolicyTest`, `SessionRefineConflictIntegrationTest`, `SessionConditionRefineFlowServiceTest` (106건) | **25건 실패**: AC-A2, A3(8필드 + 공백 strip), A4, A6, A7·A8, A11, F5 등. 폼 값 불변 테스트가 변이를 잡음 |
| b | `SessionRefineService` 클래스에 `@Transactional` 추가 | 통합 3 + 구조 + `SessionRefineServiceTest` (111건) | **3건 실패**: AC-H1·H2·H3(통합), AC-H4(구조), AC-H6·A11(tx2 실패 격리) |
| c | `userText` 공백 판정 제거(항상 `extract` 호출) | `SessionRefineIntegrationTest`, `SessionRefineServiceTest`, `SessionExtractWebMvcTest` (113건) | **22건 실패**: AC-D1(통합 5 + 단위 10), AC-D5, AC-C4, C5, C7, C1 |
| d | (추가) `SessionCondition.applyExtracted` 가 값이 있어도 덮어씀 + tx2 가 `eventLogRepository.save` 생략 | `SessionConditionRefineMethodsTest`, `SessionConditionRefineFlowServiceTest`, `SessionRefineConflictIntegrationTest` (106건) | **22건 실패**: AC-B9 8필드, AC-B6, AC-F7·F8·F9, 서비스 단위 tx2 |

참고: (a)에서 통합 `formValuesAreNeverOverwritten`(AC-F4 계열)은 실패하지 않았다. 엔티티의 `applyExtracted` 이중 방어가 DB 불변을 지켜 주기 때문이며 설계 의도와 일치한다. 정책 계층 결함은 단위 테스트가 잡는다.

### 8.6 발견 사항 (보고만, 코드 수정 없음)

모두 인수 조건 위반이 아니며 Verdict 에 영향이 없다.

1. **입력 상한 없음(보안/비용, 낮음~중간):** `userText` 길이와 `quickAnswers` 개수에 상한이 없다. 비용이 드는 LLM 인자와 DB `refine_text` 로 그대로 간다. Handoff 7.4 #2·#3 에 TBD 로 적힌 항목이라 가정대로 구현됐다. 상한(예: 길이 2000자, 칩 개수 `QuickAnswer.values().length` 이하)을 정하는 후속 결정이 필요하다.
2. **tx1~tx2 사이 스냅샷 낡음(낮음):** 병합은 tx1 시점 스냅샷으로 계산한다. 그 사이 같은 세션에 다른 SES-02 요청이 끼면 (a) 충돌 `formValue` 가 낡은 값일 수 있고, (b) 낙관적 락이 없어 `travelStyle` 칩 병행 요청에서 갱신 손실이 가능하다. 폼 값 덮어쓰기는 `applyExtracted` 의 "엔티티 현재 값이 비어 있을 때만" 규칙이 막으므로 안전하다.
3. **USR-03 최초 동시 PUT(낮음):** 같은 사용자가 프로필 없는 상태에서 PUT 두 건을 동시에 보내면 PK 중복으로 한쪽이 500 `INTERNAL_ERROR` 가 된다. 파일럿 규모에서 현실성이 낮고 Handoff 의 upsert 설계(조회 후 생성)대로다.
4. **`applyExtracted` 의 공백 후보(매우 낮음):** `fillIfBlank` 는 후보가 공백 문자열이어도 엔티티가 비어 있으면 그 공백을 채운다. 실제 경로에서는 `ConditionMergePolicy` 가 `strip` + 공백을 걸러 도달하지 않는다. 엔티티 단독 사용 시에만 의미가 있다.
5. **민감 값 로깅(양호):** `session`·`user` 소스의 로그는 `SessionRefineService` 의 `warn` 2건뿐이며 `sessionId` 와 예외 클래스 이름만 남긴다. `userText`, 예외 메시지, 추출 값은 로그에 없다(AC-E6 `OutputCaptureExtension` 으로 검증). `ConditionExtractRequestDto.toString()` 은 `userText` 를 길이로만 출력한다.
6. **트랜잭션 경계(양호):** `SessionRefineService` 는 `@Transactional` 없음, tx1·tx2 는 별도 빈 `SessionConditionService` 의 `@Transactional`(쓰기)이고 변이 (b)가 경계 테스트의 유효성을 증명했다. tx2 실패 시 tx1 반영분이 남는 동작은 AC-H6 가 검증한다.
7. **event_log payload 의 개인 정보(주의):** 충돌 payload 에 폼 값·LLM 추출 값이 평문으로 들어간다. Handoff 5.2 가 허용한 분석용 원천 데이터이고 이 슬라이스는 읽는 API 가 없다. 읽기 API 를 추가할 때 접근 통제가 필요하다.
8. **테스트 표시 이름:** 파라미터 테스트의 개별 케이스 이름에 AC ID 가 없어 XML 만으로 AC 를 집계하면 일부(A5, C11, D1, E2·E3, J5·J6)가 빠져 보인다. 소스의 `@DisplayName` 에는 있다. 기능 문제는 아니다.

### 8.7 QA Verdict

```
[QA Verdict] PASS
- 테스트: 1507/1507 통과, 실패 0, 스킵 0, @Disabled 0
- 커버리지: 전체 게이트 라인 96.9% / 분기 96.2%. 슬라이스 패키지(policy·service·controller·entity, user service·controller·entity) 라인·분기 모두 100%
- 필수 AC 54개 전부 매핑·GREEN, 변이 확인 4건 모두 테스트가 잡음, 테스트 파일 RED 이후 무변경
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/condition.tdd.md
```
