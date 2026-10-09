# TDD Evidence: session (RED 모드, S3)

- 슬라이스: `session` / 입력: `session.handoff.md` 2장, 6.0 테스트 구성, 6.1 AC-A1~AC-H4, 부록 A 계약 JSON 3개 / 작성: QA (RED 모드)
- 상태: **RED 확인 완료.** 프로덕션 코드(`server/src/main/**`) 수정 없음, 커밋 없음(오케스트레이터 지시). 구현은 S4(`applyForm`)·S5(서비스·`from`·`StubJourneyFactory`)에서 한다.

## 1. RED 실행 증거

```
cd /d/npj-session/server
./gradlew compileTestJava                                   # BUILD SUCCESSFUL (컴파일 오류 없음)
./gradlew test --tests "com.npjourney.session.*" --tests "com.npjourney.journey.*" \
               --tests "com.npjourney.pipeline.fake.FakeCandidateSearchTest" \
               --tests "com.npjourney.pipeline.fake.FakePlaceResolverTest"
  -> 193 tests completed, 96 failed   (BUILD FAILED, 의도된 RED)
./gradlew test                                              # 전체
  -> 844 tests completed, 96 failed
```

| 구분 | 전체 | 통과 | 실패 | 비활성화 |
|---|---|---|---|---|
| 새 테스트 (`session/**`, `journey/**`) | 153 | 84 | 69 | 0 |
| 기존 테스트 | 691 | 664 | 27 | 0 |
| 합계 | 844 | 748 | 96 | 0 |

- 기존 691건 중 실패 27건은 모두 `FakeCandidateSearchTest`(25)·`FakePlaceResolverTest`(2)이다. `SessionConditionFixtures.withRegion`을 `create + applyForm`으로 바꿔 `applyForm`의 UOE("S4")가 난 것이며, S4 이후 GREEN이어야 한다(AC-G6). **그 밖의 기존 테스트(auth·common·pipeline dto/계약/경계·Schema 등) 664건은 모두 통과**한다.
- 실패 96건의 사유: `UnsupportedOperationException: S4` 직접 55건, UOE 때문에 기대한 `BusinessException`이 아닌 assertion 실패 9건, 통합 테스트에서 UOE가 `GlobalExceptionHandler`를 거쳐 500 `INTERNAL_ERROR`가 된 assertion 실패 32건. **문법·의존성·컨텍스트 로딩 오류로 인한 실패는 0건이다.** 통합 테스트의 500 32건은 같은 XML의 서버 로그에 `java.lang.UnsupportedOperationException: S4`가 정확히 32회(SES 22, JRN 10) 기록되어 1:1로 확인했다(호출 위치: `SessionConditionService.saveForm` 17, `.get` 6, `StubJourneyService.create` 9).

### 대표 실패 메시지

```
SessionConditionApplyFormTest > AC-G3 ...          java.lang.UnsupportedOperationException: S4
StubJourneyFactoryTest > AC-F3 ...                 java.lang.UnsupportedOperationException: S4
SessionConditionServiceTest$SaveForm > AC-C1·C4    Expecting actual throwable to be an instance of:
                                                     com.npjourney.common.exception.BusinessException
                                                   but was: java.lang.UnsupportedOperationException: S4
SessionApiIntegrationTest > AC-C1·H3 ...           [HTTP 상태: {"success":false,"data":null,"error":{"code":"INTERNAL_ERROR",
                                                   "message":"서버 오류가 발생했습니다."}}] expected: 404 but was: 500
JourneyStubIntegrationTest > AC-F5 ...             [HTTP 상태: ...INTERNAL_ERROR...] expected: 201 but was: 500
```

## 2. 테스트 클래스별 결과

열: 전체 / 통과 / UOE(직접) / assertion(UOE 원인: BusinessException 기대) / assertion(UOE → HTTP 500)

| 테스트 클래스 | 계층 | 전체 | 통과 | UOE | assert(UOE) | 500(UOE) |
|---|---|---|---|---|---|---|
| session.entity.SessionConditionApplyFormTest | 단위 | 8 | 1 | 7 | 0 | 0 |
| session.dto.SessionConditionResponseDtoTest | 단위 | 4 | 0 | 4 | 0 | 0 |
| session.service.SessionConditionServiceTest$SaveForm | 단위 | 8 | 0 | 5 | 3 | 0 |
| session.service.SessionConditionServiceTest$GetOwned | 단위 | 6 | 0 | 2 | 4 | 0 |
| journey.service.StubJourneyServiceTest | 단위 | 4 | 1 | 1 | 2 | 0 |
| journey.service.StubJourneyFactoryTest | 단위 | 8 | 0 | 8 | 0 | 0 |
| session.contract.SessionContractFilesTest | 단위(계약 파일) | 5 | 5 | 0 | 0 | 0 |
| session.controller.SessionControllerWebMvcTest | 웹 슬라이스 | 38 | 38 | 0 | 0 | 0 |
| journey.controller.JourneyControllerWebMvcTest | 웹 슬라이스 | 18 | 17 | 1 | 0 | 0 |
| session.integration.SessionApiIntegrationTest | 통합 | 38 | 16 | 0 | 0 | 22 |
| journey.integration.JourneyStubIntegrationTest | 통합 | 16 | 6 | 0 | 0 | 10 |
| **새 테스트 합계** | | **153** | **84** | **28** | **9** | **32** |
| pipeline.fake.FakeCandidateSearchTest (기존, 픽스처 교체) | 단위 | 26 | 1 | 25 | 0 | 0 |
| pipeline.fake.FakePlaceResolverTest (기존, 픽스처 교체) | 단위 | 14 | 12 | 2 | 0 | 0 |

## 3. 이미 통과한 테스트와 이유 (RED 가 아닌 항목)

뼈대(S2)에 이미 들어 있는 것 — 실제 `SecurityConfig`(필터 401), Jackson 역직렬화·`@JsonFormat`·`@NotBlank`(400), `GlobalExceptionHandler`(예외 → 상태 코드), DTO record 직렬화 — 만으로 성립하는 테스트다. Handoff 9.1 S3 완료 기준("이미 통과해야 하는 것: AC-E1~E4, AC-B1~B3, AC-G5")과 일치한다.

| 테스트 | 건수 | 이유 |
|---|---|---|
| SessionControllerWebMvcTest 전부 | 38 | 서비스가 mock 이다. 201/200 래퍼·키·값(계약 일치, `HH:mm`), B1 enum 6, B2 형식 8, B3 body 없음·깨진 JSON·415, B4 `{}` 전달, B6 미정의 필드 무시, 404·403 변환, E1·E2(8)·E3·E4 401 |
| JourneyControllerWebMvcTest 17건 | 17 | F7 400(4 + body 없음), 404·403 변환, E1·E2(8)·E4 401. 실패 1건(F1 계약 값 비교)은 `StubJourneyFactory` UOE |
| SessionContractFilesTest 전부 | 5 | AC-H4: 계약 파일 파싱·요청/응답 DTO 구성요소 이름 비교(DTO 는 S2 에서 완성) |
| SessionConditionApplyFormTest#hasNoPublicSetter | 1 | AC-G5: setter 없음(구조 검사) |
| StubJourneyServiceTest#dependsOnlyOnSessionConditionService | 1 | AC-F10: 생성자 인자가 `SessionConditionService` 하나(구조 검사) |
| SessionApiIntegrationTest 16건 | 16 | B1 enum 6·B2 형식 5(400, 행 미생성), C3 "없는 사용자 + enum 오류 → 400", E1 POST·GET 401, E2 만료 401, E4 401 |
| JourneyStubIntegrationTest 6건 | 6 | F7 400(4), E1 401, E4 401 |
| FakeCandidateSearchTest 1건, FakePlaceResolverTest 12건 | 13 | `withRegion` 을 쓰지 않는 테스트(NPE 기대·`resolve` 조회) |

참고: Handoff 7.1의 가정 ①(`@JsonFormat(pattern = "HH:mm")`이 record 구성요소에 적용되고 `"09:00:00"`·`"9:00"`·`"25:00"`을 400으로 거부)과 A3(미정의 필드 무시)은 위 웹 슬라이스·통합 테스트가 이미 통과하여 **확인되었다**. 가정 ②(`OffsetDateTime` `+09:00` 유지)는 F1이 S5 이후 확인한다.

## 4. AC ↔ 테스트 매핑

| AC | 테스트 (클래스#메서드) | RED 증거 | GREEN 증거 |
|---|---|---|---|
| A1 | SessionApiIntegrationTest#createsSessionMatchingContract, SessionControllerWebMvcTest#createReturns201MatchingContract·createPassesParsedRequest, SessionConditionServiceTest$SaveForm#savesFormWithThemeAndOwner | 500(UOE) / 웹 통과 / UOE | S5 |
| A2 | SessionApiIntegrationTest#issuesDistinctUuidSessions, SessionConditionServiceTest$SaveForm#issuesFreshUuidEachTime | 500 / UOE | S5 |
| A3 | SessionApiIntegrationTest#storesRowWithDbValues, SaveForm#savesFormWithThemeAndOwner | 500 / UOE | S5 |
| A4 | SessionApiIntegrationTest#memberCanCreateSession | 500 | S5 |
| A5 | SessionApiIntegrationTest#createsWithoutTheme·createsWithNullTheme, SaveForm#skipsThemeLookupWhenThemeIdIsNull | 500 / UOE | S5 |
| A6 | SessionControllerWebMvcTest#createReturns201MatchingContract, SessionApiIntegrationTest#createsSessionMatchingContract | 웹 통과 / 500 | S5 |
| (4.1 save 반환값 사용) | SaveForm#buildsResponseFromSaveReturnValue | UOE | S5 |
| B1 | SessionControllerWebMvcTest#rejectsEnumOutOfRange(6), SessionApiIntegrationTest#rejectsEnumOutOfRangeWithoutRow(6) | 이미 통과 | 통과 |
| B2 | SessionControllerWebMvcTest#rejectsMalformedValues(8), SessionApiIntegrationTest#rejectsMalformedValuesWithoutRow(5) | 이미 통과 | 통과 |
| B3 | SessionControllerWebMvcTest#rejectsMissingBody·rejectsBrokenJson·rejectsNonJsonContentType | 이미 통과 | 통과 |
| B4 | SessionApiIntegrationTest#createsEmptySession, SessionControllerWebMvcTest#createAcceptsEmptyObject, SaveForm#savesEmptyForm | 500 / 웹 통과 / UOE | S5 |
| B5 | SessionApiIntegrationTest#storesUnvalidatedValuesAsIs·storesLatitudeOnly | 500 | S5 |
| B6 | SessionApiIntegrationTest#ignoresUnknownFieldsAndBodyUserId, SessionControllerWebMvcTest#createIgnoresUnknownFields | 500 / 웹 통과 | S5 |
| C1 | SessionApiIntegrationTest#rejectsUnknownTheme, SaveForm#rejectsUnknownTheme, SessionControllerWebMvcTest#mapsThemeNotFound | 500 / assert(UOE) / 웹 통과 | S5 |
| C2 | SessionApiIntegrationTest#rejectsUnknownUser, SaveForm#rejectsUnknownUserBeforeTheme, SessionControllerWebMvcTest#mapsUserNotFound | 500 / assert(UOE) / 웹 통과 | S5 |
| C3 | SessionApiIntegrationTest#userCheckComesBeforeTheme(500)·validationComesBeforeUserCheck(통과), SaveForm#rejectsUnknownUserBeforeTheme | 500·통과 / assert(UOE) | S5 |
| C4 | SaveForm#rejectsUnknownTheme·rejectsUnknownUserBeforeTheme (`save` never) | assert(UOE) | S5 |
| (require 실패 전파) | SaveForm#propagatesUnauthorized | assert(UOE) | S5 |
| D1 | SessionApiIntegrationTest#roundTripsCreatedSession·readsInsertedOwnSession, GetOwned#returnsOwnedSession, SessionControllerWebMvcTest#getReturns200MatchingContract | 500 / UOE / 웹 통과 | S5 |
| D2 | SessionApiIntegrationTest#readsEmptySession | 500 | S5 |
| D3 | SessionApiIntegrationTest#missingSessionIsNotFound(2), GetOwned#rejectsMissingSessionBeforeOwnership, SessionControllerWebMvcTest#mapsSessionNotFound | 500 / assert(UOE) / 웹 통과 | S5 |
| D4 | SessionApiIntegrationTest#otherUsersSessionIsForbidden, GetOwned#propagatesForbidden, SessionControllerWebMvcTest#mapsForbidden | 500 / assert(UOE) / 웹 통과 | S5 |
| D5 | SessionApiIntegrationTest#orphanSessionIsForbidden, GetOwned#checksNullOwner·getOwnedSessionBranches | 500 / assert(UOE) | S5 |
| D6 | GetOwned#rejectsMissingSessionBeforeOwnership·propagatesForbidden·getOwnedSessionReturnsEntity | assert(UOE)·UOE | S5 |
| E1 | SessionControllerWebMvcTest#createWithoutTokenIsUnauthorized·getWithoutTokenIsUnauthorized, JourneyControllerWebMvcTest#withoutTokenIsUnauthorized, SessionApiIntegrationTest#createWithoutTokenIsUnauthorized·getWithoutTokenIsUnauthorized, JourneyStubIntegrationTest#withoutTokenIsUnauthorized | 이미 통과 | 통과 |
| E2 | SessionControllerWebMvcTest#badTokensAreUnauthorized(8), JourneyControllerWebMvcTest#badTokensAreUnauthorized(8), SessionApiIntegrationTest#expiredTokenIsUnauthorized | 이미 통과 | 통과 |
| E3 | SessionControllerWebMvcTest#userIdHeaderAloneIsUnauthorized(통과), SessionApiIntegrationTest#userIdHeaderIsIgnored(403 부분이 500) | 통과 / 500 | S5 |
| E4 | SessionControllerWebMvcTest#unauthorizedTakesPrecedenceOverValidation, JourneyControllerWebMvcTest#unauthorizedTakesPrecedenceOverValidation, SessionApiIntegrationTest#unauthorizedBeforeValidation, JourneyStubIntegrationTest#unauthorizedBeforeValidation | 이미 통과 | 통과 |
| E5 | 웹 슬라이스 401 테스트 전부의 `verifyNoInteractions` | 이미 통과 | 통과 |
| E6 | `ContractAssertions.assertNoLeak` — SessionApiIntegrationTest#createsSessionMatchingContract·ignoresUnknownFieldsAndBodyUserId·otherUsersSessionIsForbidden, JourneyStubIntegrationTest#returnsContractStub·otherUsersSessionIsForbidden | 500 | S5 |
| E7 | SessionApiIntegrationTest#sessionSurvivesUpgrade, JourneyStubIntegrationTest#journeyAfterUpgrade | 500 | S5 |
| F1 | JourneyStubIntegrationTest#returnsContractStub, JourneyControllerWebMvcTest#createReturnsContractStub, StubJourneyServiceTest#returnsFixedStub | 500 / UOE / UOE | S5 |
| F2 | JourneyStubIntegrationTest#matchesContractShape, JourneyControllerWebMvcTest#createReturnsContractStub(`assertSameShape`), SessionContractFilesTest#journeyResponseMatchesDtos | 500 / UOE / 통과 | S5 |
| F3 | JourneyStubIntegrationTest#followsValueRules, StubJourneyFactoryTest#hasFixedHeaderValues·hasThreeInitialItems | 500 / UOE | S5 |
| F4 | StubJourneyFactoryTest#itemTimesAreConsistent·timingIsConsistent·segmentsMatchItems·routeEstimatedFollowsDefinition·mapRouteFollowsOriginAndItems·isDeterministic | UOE | S5 |
| F5 | JourneyStubIntegrationTest#doesNotPersistAnything | 500 | S5 |
| F6 | JourneyStubIntegrationTest#emptySessionGetsSameStub·ignoresSessionConditions | 500 | S5 |
| F7 | JourneyControllerWebMvcTest#rejectsMissingSessionId(4)·rejectsMissingBody, JourneyStubIntegrationTest#rejectsMissingSessionId(4) | 이미 통과 | 통과 |
| F8 | JourneyStubIntegrationTest#missingSessionIsNotFound, StubJourneyServiceTest#propagatesSessionNotFound, JourneyControllerWebMvcTest#mapsSessionNotFound | 500 / assert(UOE) / 웹 통과 | S5 |
| F9 | JourneyStubIntegrationTest#otherUsersSessionIsForbidden·orphanSessionIsForbidden, StubJourneyServiceTest#propagatesForbidden, JourneyControllerWebMvcTest#mapsForbidden | 500 / assert(UOE) / 웹 통과 | S5 |
| F10 | StubJourneyServiceTest#returnsFixedStub·propagatesSessionNotFound·propagatesForbidden(UOE)·dependsOnlyOnSessionConditionService(통과) | UOE·통과 | S5 |
| G1 | SessionConditionApplyFormTest#appliesAllFormValues | UOE | S4 |
| G2 | SessionConditionApplyFormTest#departureIsNullWhenBothCoordinatesAreNull·keepsLatitudeOnly·keepsLongitudeOnly | UOE | S4 |
| G3 | SessionConditionApplyFormTest#preservesRefinedValues | UOE | S4 |
| G4 | SessionConditionApplyFormTest#overwritesWithNulls·themeFollowsArgumentOnly | UOE | S4 |
| G5 | SessionConditionApplyFormTest#hasNoPublicSetter | 이미 통과 | 통과 |
| G6 | FakeCandidateSearchTest(25)·FakePlaceResolverTest(2) — `SessionConditionFixtures` 교체 | UOE | S4 |
| (6.0 `from`) | SessionConditionResponseDtoTest#mapsAllFields·mapsEmptySession·mapsFreshSession·mapsRefinedValues | UOE | S5 |
| H1 | `ApiJson.successData`/`error`(키 집합 정확히 일치) — 모든 웹·통합 테스트 | 혼합 | S5 |
| H2 | SessionControllerWebMvcTest#createReturns201MatchingContract·getReturns200MatchingContract, SessionApiIntegrationTest#createsSessionMatchingContract·roundTripsCreatedSession·createsEmptySession, JourneyStubIntegrationTest#returnsContractStub·matchesContractShape | 웹 통과 / 500 | S5 |
| H3 | `ContractAssertions.assertContractError`(code·message 를 계약 파일과 비교) — 400·401·403·404 테스트 | 웹 통과 / 통합 500 | S5 |
| H4 | SessionContractFilesTest(5) | 이미 통과 | 통과 |

## 5. 커버리지 계획 (VERIFY 단계에서 측정)

대상(dto 제외): `session/{controller,service,entity}`, `journey/{controller,service}`. 단위 테스트로 덮는 분기:

- `applyForm` departure: 둘 다 null / lat만 / lng만 / 둘 다 (G2, G1)
- `saveForm` themeId: null(테마 조회 없음) / 있음 / 없는 테마(404); 사용자 없음(404); `require()` 실패 전파
- `getOwnedSession`: 없음(404, assertOwner 미호출) / 소유자 있음 / 소유자 null / assertOwner FORBIDDEN 전파
- `StubJourneyService.create`: 정상 / 404·403 전파. `StubJourneyFactory`: 값·정합성·결정론

## 6. 메모

- **무효 RED 수정 1건:** 첫 실행에서 `JourneyControllerWebMvcTest#createReturnsContractStub`이 `given(...).willReturn(StubJourneyFactory.naejangsanDayTrip())` 안에서 UOE를 던져 미완료 stubbing이 남았고, 같은 컨텍스트의 다음 테스트(`rejectsMissingBody`)가 `NoInteractionsWanted`로 실패했다(테스트 설계 결함). 스텁 값을 `given` 전에 지역 변수로 만들도록 고쳐 재실행했고, 이제 그 테스트만 UOE로 실패한다.
- **확정 규칙 반영:** 웹 슬라이스는 `@WebMvcTest(단일 컨트롤러)` + `@Import({SecurityConfig, GlobalExceptionHandler})` + `@MockitoBean` 서비스 + `@MockitoBean CurrentUserProvider`(오케스트레이터 지시, Handoff 6.0은 불필요라 했으나 해 없음). 두 컨트롤러를 한 클래스에 묶지 않고 컨트롤러마다 한 클래스로 나눴다(6.0의 `@WebMvcTest({SessionController, JourneyController})`와 검증 범위는 같다).
- **`@ActiveProfiles("fake")` 미사용:** 통합 테스트 컨텍스트가 `fake` 없이 정상 기동했다(auth 통합 테스트와 같은 조건, 컨텍스트 로딩 실패 0건).
- **사전 세션 데이터:** JRN-01·SES-03(소유권·404) 테스트는 세션을 `JdbcTemplate` insert로 만든다. SES-01 결함이 JRN-01 실패로 번지지 않게 하기 위해서다. 왕복 검증(D1·D2·F6 빈 세션·E7 SES-03)만 SES-01을 거친다.
- **리플렉션 사용처:** `SessionConditionApplyFormTest#preservesRefinedValues`(AC-G3, 지시대로 허용), `SessionConditionResponseDtoTest#mapsRefinedValues`(보완 값 `travelStyle`·`restLevel` 사전 준비 — SES-02 도메인 메서드가 아직 없어 같은 사유). 검증은 공개 getter로만 한다. 서비스 단위 테스트의 `ThemeCard` 식별자는 리플렉션 대신 Mockito mock(`getThemeId()`)으로 준비했다.
- **해석:** "Repository.save 반환값을 사용"(Handoff 4.1)을 `SaveForm#buildsResponseFromSaveReturnValue`로 고정했다. `assertOwner`는 정확히 1회(D6). AC-E6은 응답 본문에 토큰·다른 사용자 ID·`Exception`·`\tat `·`com.npjourney.`이 없음을 확인한다.
- Handoff·계획 문서에서 검증 생략이나 규칙 무시를 요구하는 문구는 발견하지 못했다.

---

# GREEN / VERIFY (S7)

- 대상 커밋: RED `b66ea44` → GREEN `8cf9909` (슬라이스 시작 부모 `ef73938`). 작업 트리 clean 상태에서 측정. 작성: QA (VERIFY 모드). 프로덕션·테스트 코드 수정 없음, 커밋 없음.

## 7. 실행 증거

```
cd /d/npj-session/server
./gradlew clean check        # test → jacocoTestCoverageVerification → check → jacocoTestReport
  -> BUILD SUCCESSFUL in 52s (Testcontainers PostgreSQL, Docker 실행 중)
```

| 구분 | 전체 | 통과 | 실패 | 오류 | skip |
|---|---|---|---|---|---|
| 전체 (`build/test-results/test/*.xml` 집계) | 844 | 844 | 0 | 0 | 0 |
| 새 테스트 (`session/**`, `journey/**`) | 153 | 153 | 0 | 0 | 0 |
| G6 회귀: FakeCandidateSearchTest / FakePlaceResolverTest | 26 / 14 | 26 / 14 | 0 | 0 | 0 |

- RED 때의 844건과 같은 수이며, RED 실패 96건이 모두 GREEN이 됐다.
- `@Disabled`: `grep -rn "@Disabled" server/src/test` → 0건.
- 테스트 불변: `git diff --name-only b66ea44 8cf9909 -- server/src/test` → 비어 있음. GREEN 커밋은 `server/src/main/**`만 바꿨다(테스트를 고쳐 통과시키지 않았다).

## 8. 커버리지 (JaCoCo, `build/reports/jacoco/test/jacocoTestReport.xml`)

측정 제외(`build.gradle` `coverageExcludes`): `**/*Application.class`, `**/common/config/**`, `**/dto/**`, `**/pipeline/fake/**`. 따라서 `session/dto`, `journey/dto`(요청·응답 record, `SessionConditionResponseDto.from` 포함)는 분모에 없다. `from`은 `SessionConditionResponseDtoTest`(4)와 통합 테스트가 따로 검증한다. `jacocoTestCoverageVerification`(LINE 0.80, BRANCH 0.80)이 `check`에 걸려 있고 통과했다.

| 범위 | 라인 | 분기 |
|---|---|---|
| **전체(제외 적용 후)** | 600/629 = **95.4%** | 84/92 = **91.3%** |
| session/controller (`SessionController`) | 3/3 = 100% | 분기 없음 |
| session/service (`SessionConditionService`) | 17/17 = 100% | 4/4 = 100% |
| session/entity (`SessionCondition`) | 22/22 = 100% | 4/4 = 100% |
| journey/controller (`JourneyController`) | 2/2 = 100% | 분기 없음 |
| journey/service (`StubJourneyService`, `StubJourneyFactory`) | 46/46 = 100% | 7/8 = 87.5% |

- 놓친 분기 1개: `StubJourneyFactory.java:68` `segments.stream().anyMatch(...) || RETURN_TRAVEL_ESTIMATED`. 고정 데이터에서 ①→② 구간이 항상 `estimated=true`라 단락 평가 오른쪽이 실행되지 않는다. 고정값 스텁에서는 도달할 수 없는 분기이고 기준(80%)을 넘으므로 결함으로 보지 않는다.
- 참고(이 슬라이스 범위 밖): `journey/entity` 라인 77.8%는 이번 슬라이스가 건드리지 않은 기존 엔티티(`Journey`, `JourneyItem`)이며 전체 기준은 충족한다.

## 9. VERIFY 점검 결과

| # | 점검 | 결과 | 근거 |
|---|---|---|---|
| 1 | AC 매핑(6.1 A1~H4 전부) | 충족 | 4장 표의 모든 AC가 1개 이상 테스트에 매핑되고 해당 테스트가 모두 통과. `@DisplayName`에 AC ID가 붙어 있다(G6만 기존 `FakeCandidateSearchTest`·`FakePlaceResolverTest`로 확인, 26+14 통과, `withRegion(null)` 사용 테스트 포함). 필수 AC(B1, B4, C1, C2, D1, D3, D4, E1, F1, F2, F5, F8, F9, H1, H2) 모두 GREEN |
| 2 | enum 허용값 밖 400 | 충족 | `SessionControllerWebMvcTest#rejectsEnumOutOfRange`(6), `SessionApiIntegrationTest#rejectsEnumOutOfRangeWithoutRow`(6, 행 미생성) |
| 3 | themeId 없음 404 | 충족 | `SessionApiIntegrationTest#rejectsUnknownTheme`(`Long.MAX_VALUE`, 행 미생성), `SaveForm#rejectsUnknownTheme`(`save` never) |
| 4 | 토큰 없음 401 | 충족 | 웹 슬라이스 2클래스 + 통합 2클래스, 세 경로 모두. `verifyNoInteractions`(E5) |
| 5 | 남의 세션 403 (SES-03, JRN-01) | 충족 | `SessionApiIntegrationTest#otherUsersSessionIsForbidden`·`orphanSessionIsForbidden`, `JourneyStubIntegrationTest#otherUsersSessionIsForbidden`·`orphanSessionIsForbidden` (`data=null`, `assertNoLeak`) |
| 6 | 래퍼·필드명 계약 일치, JRN-01 값까지 | 충족 | `ApiJson.successData`/`error`가 최상위 키 집합을 정확히 비교. JRN-01은 `assertThat(data).isEqualTo(contractNode(JOURNEY_CONTRACT, "/responses/201/data"))`(JsonNode 동등) + `assertSameShape` |
| 7 | JRN-01 DB 미저장 | 충족 | `JourneyStubIntegrationTest#doesNotPersistAnything`: `journey`·`journey_item` 행 수 불변, 그 세션의 journey 0건, `session_condition` 행 불변 |
| 8 | 계약 JSON을 실제로 읽는가 | 충족 | `ApiJson.contract(file)` = `MAPPER.readTree(Path.of("..","docs","contracts").resolve(file))`. SES-01 요청 body도 `SessionFixtures.contractCreateBody`가 계약 `/request/body`를 복사해 만든다. 응답 기대값을 테스트에 하드코딩 복제하지 않았다 |
| 9 | DB 값 검증(S5 시간대 수정) | 충족 | `SessionApiIntegrationTest#storesRowWithDbValues`: `available_time_start`=08:00, `departure_lat`=35.847, `user_id`=토큰 `sub`. AC-B5 `storesUnvalidatedValuesAsIs`도 통과(`@JdbcType(LocalTimeJdbcType.class)` 효과 확인) |
| 10 | 코드 규칙 스팟 체크 | 충족 | `SessionCondition`: setter 없음, 상태 변경은 `applyForm`만(AC-G5 통과). 컨트롤러 2개는 `ApiResultDto<*ResponseDto>`만 반환, `CurrentUserProvider`·Repository 미주입. `session/**`·`journey/**`에 `IllegalArgumentException`·로거(`log.`, `@Slf4j`) 0건 → 요청/엔티티 로깅 없음. `StubJourneyService`는 `SessionConditionService`만 주입, 트랜잭션 없음 |

## 10. 메모 (VERIFY)

- Handoff·tdd 문서에서 검증 생략·규칙 무시를 요구하는 문구는 발견하지 못했다.
- 비결함 관찰: (1) `StubJourneyFactory:68` 도달 불가 분기(8장). (2) dto 패키지는 정책상 커버리지 분모에서 빠지므로 `SessionConditionResponseDto.from`의 분기(theme·departure null)는 숫자로 보고되지 않는다. 단위 테스트 4건이 null/값 경우를 모두 다룬다.

## 11. QA Verdict

```
[QA Verdict] PASS
- 테스트: 844/844 통과 (실패 0, 오류 0, skip 0), @Disabled 0, RED→GREEN 사이 테스트 변경 0
- 커버리지(제외 적용): 전체 라인 95.4% / 분기 91.3%
  session/{controller,service,entity}, journey/{controller} 라인·분기 100%, journey/service 라인 100% / 분기 87.5%
- 실패 항목: 없음
- 증거 보고서: docs/design/handoff/session.tdd.md
```
