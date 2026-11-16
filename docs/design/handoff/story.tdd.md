# TDD Evidence: story (여행기 API STY-01~05 + Step F AI 여행기 생성) — S3 RED

- 슬라이스: `story` / 브랜치: `feature/ai-travel-story`(worktree `NationalParkTourAI-story`) / 단계: **S3 RED** / 작성: backend-qa-testing-agent / 2026-11-02
- 입력: `story.handoff.md` 2장(시그니처·흐름·프롬프트·검증 규칙)·5장·6장(AC 68개)·8.1~8.4, S2 Interface Contract 뼈대(ed1b746, 이후 `origin/feature/server-init` 8128f59 병합), 계약 `docs/contracts/story.{create,get,update,rating,diary}.json`
- 수정한 것: `server/src/test/**` 만. `server/src/main/**`·`build.gradle`·Handoff·ADR 은 건드리지 않았다. 커밋하지 않았다.
- `@Disabled`·`assume*`·조건부 실행 어노테이션 추가 없음.

## 0. 총괄 요약

| 항목 | 값 |
|---|---|
| `./gradlew compileTestJava` | **성공**(S2 뼈대로 깨졌던 `TravelStoryServiceTest` 재작성 후) |
| story 슬라이스 테스트(신규·갱신 클래스) | **204** 케이스(14개 클래스: 신규 13 + 재작성 1) / 실패 **168** / 통과 36(Handoff 8.1 이 S3 에서 이미 통과해야 한다고 정한 B7·E1·E3·E4·H1~H5·G10 과 `@Valid`·Security 단계에서 끝나는 400·401 케이스) |
| 전체 `./gradlew test` | **4738** / 실패 **195** / 오류 0 / 건너뜀 4(기존 opt-in·조건부 실행, 이번 추가 0) — 13분 34초 |
| 무효 RED | 0(컴파일 오류·의존성·설정 오류로 실패하는 테스트 없음 — 아래 2장) |

## 1. 작성·갱신한 테스트 파일

경로는 모두 `server/src/test/java/com/npjourney/` 기준.

| 파일 | 상태 | AC |
|---|---|---|
| `record/support/StoryFixtures.java` | 신규(지원) | 6.0 `NAEJANG` 값·`NAEJANG_LOG`·`NAEJANG_USER_PROMPT`(2.8 예시)·`OK_STORY`·`storyBody` |
| `record/service/StoryEntityFixtures.java` | 신규(지원) | 6.0 단위 테스트 엔티티(create + ReflectionTestUtils) |
| `record/service/VisitLogAssemblerTest.java` | 신규 | A1~A6 |
| `record/service/TravelStoryServiceTest.java` | **PR #8 파일 재작성** | F10, F11(앞 절반), STY-02~05 흐름(2.5), H1(record 서비스 트랜잭션 표시) |
| `record/service/TravelStoryCreateServiceTest.java` | 신규 | F11(뒤 절반), L3 |
| `record/service/FakeStoryGenerationTest.java` | 신규 | H4 |
| `record/entity/TravelStoryTest.java` | 신규 | H5 |
| `record/integration/ScriptableStoryGeneration.java` | 신규(지원) | 6.0 `@Primary` 스텁(기록·실패·게이트) |
| `record/integration/StoryIntegrationSupport.java` | 신규(지원) | 6.0(`SessionIntegrationTestSupport` 상속, `JourneyDbFixtures`·photo/travel_story JDBC) |
| `record/integration/StoryCreateIntegrationTest.java` | 신규 | F1~F9 |
| `record/integration/StoryCrudIntegrationTest.java` | 신규 | G1~G10 |
| `record/integration/StorySecurityIntegrationTest.java` | 신규 | S1~S4 |
| `record/integration/StoryContractIntegrationTest.java` | 신규 | G11 |
| `record/service/LocalApiIntegrationTest.java` | 갱신(opt-in 유지) | `generatedContent` → `content`, `/context` 호출·단언 삭제(8.2) |
| `pipeline/llm/StoryPromptsTest.java` | 신규 | B1~B8 |
| `pipeline/llm/StoryResponseParserTest.java` | 신규 | C1~C7 |
| `pipeline/llm/StoryGenerationServiceTest.java` | 신규 | D1~D5, L1, L2 |
| `pipeline/llm/StoryWiringTest.java` | 신규 | E1, E2(+ `build/llm-samples/story/*.json` 11개), E3 |
| `pipeline/llm/StoryContextTest.java` | 신규 | E4(바인딩), H3(뒤 절반) |
| `pipeline/llm/LlmPropertiesTest.java` | 단언 추가 | E4 |
| `pipeline/llm/LlmStructureTest.java` | 목록 13 → 16, DisplayName, 단언 추가 | H1, H2 |
| `pipeline/llm/LlmProfileRegistrationTest.java` | 단언 추가 | H3 |
| `pipeline/llm/ReasonWiringTest.java` | AC-RE-E1 `LlmStep.values()` 3 → 4 | E1 회귀 |
| `common/security/EndpointPermissionTable.java` | 행 5개 추가(STY-01~05), `/story/context` 행 없음 | 2.1·5장 |
| `common/security/EndpointPermissionIntegrationTest.java` | W7(본인 정상)에 여행기 선행 상태 seed 1개 메서드 추가 | 2.1(아래 4장 #2) |

`SpringAiLlmClientTest`(AC-EX-E1 `@EnumSource`)·`LlmConfigContextTest`(AC-EX-P3)·`SchemaMappingTest`·`journey.*`·`session.*`·`auth.*`·`FakePortRegistrationTest` 는 수정하지 않았다.

## 2. RED 증거 (클래스별, `--tests` 실행 결과 XML 집계)

분류: **UOE** = S2 뼈대의 `UnsupportedOperationException("S4")`(직접 또는 `assertThat…isInstanceOf` 단언 불일치로 드러남), **500** = 통합 테스트에서 같은 UOE 가 `GlobalExceptionHandler` 를 거쳐 HTTP 500 `INTERNAL_ERROR` 로 보인 것(테스트 stdout 의 `UnsupportedOperationException: S4` 로 원인 확인), **단언** = UOE 를 삼킨 뒤 기대 로그·상태가 없어 실패.

| 클래스 | 테스트 | 실패 | 통과 | 실패 사유 | 처음부터 통과하는 것(근거) |
|---|---|---|---|---|---|
| `VisitLogAssemblerTest` | 15 | 15 | 0 | UOE | — |
| `TravelStoryServiceTest`(+ Nested 5) | 27 | 26 | 1 | UOE | H1 트랜잭션 표시(S2 완성) |
| `TravelStoryCreateServiceTest` | 8 | 8 | 0 | UOE 7, 단언 1(LLM_FAILED 로그 없음) | — |
| `FakeStoryGenerationTest` | 3 | 0 | 3 | — | H4(S2 에서 완성, 8.1) |
| `TravelStoryTest` | 7 | 0 | 7 | — | H5(S2 에서 완성, 8.1) |
| `StoryPromptsTest` | 27 | 26 | 1 | UOE | B7 `SYSTEM_PROMPT` 상수(S2 원문) |
| `StoryResponseParserTest` | 32 | 32 | 0 | UOE | — |
| `StoryGenerationServiceTest` | 12 | 12 | 0 | UOE 11, 단언 1(L2 REJECTED 로그 없음) | — |
| `StoryWiringTest` | 5 | 2 | 3 | UOE(E2 2건) | E1 상수, E3 2건(`LlmConfig`·`SpringAiLlmClient` 분기는 S2 에서 로직까지 완성, 8.1) |
| `StoryContextTest` | 3 | 0 | 3 | — | E4 바인딩(가정 A12 확인), H3 |
| `LlmPropertiesTest` | 12 | 0 | 12 | — | E4 |
| `LlmStructureTest` | 28 | 0 | 28 | — | H1·H2(16파일, import 경계) |
| `LlmProfileRegistrationTest` | 3 | 0 | 3 | — | H3(fake = `FakeStoryGeneration` 1개) |
| `ReasonWiringTest` | 5 | 0 | 5 | — | E1 회귀(값 4개) |
| `StoryCreateIntegrationTest` | 10 | 10 | 0 | 500(F1~F6, F8, F9) / 단언: 스텁 진입 0건(F7·F8·F9 게이트) | — |
| `StoryCrudIntegrationTest` | 26 | 19 | 7 | 500 | 본문 검증 400(G4 공백 3건)·rating 0/6/"five" 400(G7)·G10 `/context` 404 — 모두 `@Valid`·MVC 단계라 서비스 전에 끝난다 |
| `StorySecurityIntegrationTest` | 27 | 17 | 10 | 500 | S1 401 ×5(Security 필터), S3 `abc` 400 ×5(경로 변환) |
| `StoryContractIntegrationTest` | 2 | 1 | 1 | 500 | 계약 파일 5개 키 집합 동일(파일만 읽음) |
| `EndpointPermissionIntegrationTest` | 215 | 26 | 189 | 500(여행기 5행 × W5 타인·W5 위장 헤더·W6 대상 없음·W6 타인+대상 없음·W7 본인 = 25) + W1 1건 | W1 의 남은 차이는 **기준선** `GET /api/v1/weather`, `GET /api/v1/places/LOCAL_POI/{poiId}/enrichment` 뿐(여행기 행은 일치) |
| `EndpointPermissionTableTest` | 120 | 0 | 120 | — | W8 표 무결성(새 5행 포함) |

- **무효 RED 수정 내역:** 1건. `TravelStoryCreateServiceTest#noLogBeforeGeneration`(L3 tx1 409 → 로그 없음)이 처음에는 단언이 모두 통과하고 Mockito `UnnecessaryStubbingException` 으로만 실패했다(뼈대가 `prepareGeneration` 을 부르지 않음). 원인이 "동작 없음" 이긴 하지만 실패 이유가 테스트 도구 쪽이라 `assertThat(catchThrowable(...)).isSameAs(duplicate)` 단언을 더해 실제 동작 단언으로 RED 가 되게 고쳤다.
- 컴파일: S2 뼈대 이후 깨진 테스트는 PR #8 `TravelStoryServiceTest`(생성자 3번째 인자 `UserProfileRepository`, `generatedContent()`, `context()`) 하나뿐이었다. `TravelStoryDto`·`StoryContextDto`·`/story/context` 를 참조하는 다른 테스트는 `LocalApiIntegrationTest`(문자열 경로·JSON 키, 컴파일 영향 없음)뿐이며 함께 갱신했다.

## 3. 전체 스위트

`./gradlew test`(전체 1회, 13m 34s, 결과 XML 280개): **4738 tests, 195 failed, 0 errors, 4 skipped**.

| 실패 묶음 | 수 | 성격 |
|---|---|---|
| story 신규·재작성 테스트(2장 표) | 168 | 유효한 RED(UOE/500/단언) |
| `EndpointPermissionIntegrationTest` 여행기 5행(W5×2, W6×2, W7) | 25 | 유효한 RED(500 = UOE) |
| `EndpointPermissionIntegrationTest` AC-MG-W1 | 1 | **기준선**: 표에 없는 `GET /api/v1/weather`, `GET /api/v1/places/LOCAL_POI/{poiId}/enrichment`(④ 소유, 이 슬라이스는 행을 추가하지 않음). 여행기 5개 키는 일치 |
| `FakePortRegistrationTest` | 1 | **기준선**: `FakeWeatherClient` 프로필 `fake & !live-weather`(PR #8, Handoff 8.5 #1). 수정하지 않음 |

그 밖의 기존 테스트(Step A·E, journey·session·auth, `SchemaMappingTest`, `SpringAiLlmClientTest` AC-EX-E1 의 `STORY_GENERATION` 포함)는 모두 통과했다(X1~X3 회귀 없음).

RED 실행 뒤 수정 1건: `StoryIntegrationSupport.SEEDED_AT` 를 2026-11-07 → 2026-01-02(UTC)로 옮겼다. 오늘(2026-11-02)보다 미래라 GREEN 단계에서 G3 "updatedAt 증가"가 거짓 실패할 값이었다. RED 결과에는 영향이 없고(해당 테스트는 500 으로 실패), 수정 후 `compileTestJava` 성공을 확인했다.

## 4. 모호했던 요구사항과 채택한 해석

1. **AC-ST-C6 예시 문장과 2.9 규칙 불일치.** `"KTX를 타고 내장산에 갔다."` 는 한글 음절 9 ÷ 글자 12(K·T·X 포함) = **0.75** 라 2.9 규칙(`< 0.8` 이면 `NOT_KOREAN`)으로는 거절된다. AC 는 이 문장을 accepted 로 적었다. 규칙(2.9, 상수 `MIN_HANGUL_RATIO = 0.8`)을 우선하고, 같은 의도(한국어 문장 속 영문 약어 허용)를 비율 0.84 인 `"KTX를 타고 내장산 탐방로 입구에 도착했다."`(16/19)로 검증했다. 원 예시를 고정하는 테스트는 두지 않았다. Architect 확인 필요: 예시를 바꿀지, 비율을 낮출지(예: 0.7).
2. **권한 표 W7(본인 정상)의 선행 상태.** `PermissionScenarioSupport.World` 의 Journey 는 근거(완료·사진·메모·일기)와 여행기가 없어서 STY-01 은 400, STY-02·03·04 는 404 가 정상 동작이다. 표의 `self` 칸은 성공(200/201)만 허용하므로(W8), `EndpointPermissionIntegrationTest#ownersGetTheNormalResponse` 에 기존 replan 분기(`usePool(richPool())`)와 같은 방식으로 여행기 행 분기를 추가했다: POST 는 `journey.memo` 를 채우고, 나머지는 `travel_story(content)` 행을 JDBC 로 넣는다. 다른 칸(401·403·404)은 선행 상태와 무관하다. 이 파일은 오케스트레이터가 지정한 `EndpointPermissionTable` 옆의 같은 패키지 테스트 코드다.
3. **AC-ST-B6 "카테고리 값(탐방·식음·체험)이 없다".** 장소 이름 `내장산 일주문~내장사 탐방로` 에 `탐방` 이, system 규칙 문장(`음식, 메뉴, 체험, …`)에 `체험` 이 들어 있어 문자 그대로는 성립하지 않는다. 해석: 카테고리가 **값으로** 들어가지 않는다 — user 프롬프트에서 장소 이름을 뺀 나머지에 `탐방` 이 없고, user 프롬프트에 `체험`·`식음`·`상권` 이 없으며, 전체(system 포함)에 `식음`·`상권`·enum 이름이 없다.
4. **방문 시각 비교(F1).** DB 에서 읽은 `timestamptz` 의 오프셋은 드라이버·Hibernate 설정을 따르므로, 통합 테스트는 스텁이 받은 `VisitLogDto` 를 `NAEJANG_LOG` 와 `equals` 대신 필드별(시각은 같은 순간)로 비교한다. 단위 A1 은 `equals` 그대로다(엔티티 시각이 `+09:00`).
5. **E3 는 `LlmClient.complete` 로 직접 검증.** 단계별 읽기 타임아웃은 `LlmConfig`·`SpringAiLlmClient`(S2 완성) 책임이라 `StoryGenerationService` 를 거치지 않고 같은 `llmClient` 로 두 단계를 부른다. 그래서 S3 에서 이미 통과한다(Handoff 8.1 은 E3 를 S5 로 적었지만 해당 코드는 S2 에 들어왔다).
6. **공용 픽스처 위치.** Handoff 8.2 는 `pipeline/llm/StoryFixtures` 를 적었지만 `NAEJANG_LOG` 를 record 단위·통합 테스트도 써야 해서 `record/support/StoryFixtures`(public, 테스트 소스)에 두고 `pipeline.llm` 테스트가 import 한다. 테스트 소스 import 는 AC-ST-H2(main 소스 대상)와 무관하다.
7. **AC-ST-G2 빈 행**은 AC 문구대로 STY-05 두 번(일기 저장 → `null`)으로 만들고, G8 빈 행은 JDBC 로 직접 넣었다(다른 API 결함이 번지지 않게 — 기존 지원 클래스 원칙). AC-ST-F2·F8 은 AC 문구대로 STY-05 를 호출한다.
8. **AC 범위 밖으로 더한 검증(2.5 흐름에서 직접 도출):** tx2 의 403 재검사, 소유자 없는 Journey 의 `assertOwner(null)`, 타인 토큰 + 여행기 없는 Journey 에서도 403(행 생성 없음), 계약 파일 5개 키 집합 동일성. 새 동작을 지어내지 않았다.

## 5. Implementation(S4·S5)에 전달

- `VisitLogAssembler.assemble`(2.6), `StoryPrompts.userPrompt`(2.8, 기대 문자열 `StoryFixtures.NAEJANG_USER_PROMPT`), `StoryResponseParser.parse`(2.9 순서), `StoryGenerationService.generate`(1회·거절 502·로그 1줄 `story.generate places= outcome= rule= chars= elapsedMs=`), `TravelStoryService` 6개 메서드(2.5 확인 순서·잠금·UNIQUE → 409), `TravelStoryCreateService.create`(tx1 → generate → tx2, `story.create journeyId= outcome= elapsedMs=` INFO 1줄, tx1 실패 시 로그 없음).
- 통합 테스트는 `@Primary ScriptableStoryGeneration` 이 붙은 별도 컨텍스트 1개(story 통합 4클래스 공유)를 띄운다.
- S5 에서 `StoryWiringTest#writesSmokeSamples` 가 GREEN 이 되면 `build/llm-samples/story/*.json` 11개가 생긴다(8.6 S7 입력).

## 6. 무시한 의심스러운 지시문

- 없음. Handoff·계약 JSON 에 검증 생략·규칙 무시 같은 문구는 없었다. 8.6 의 `curl … /api/chat` 명령은 수동 스모크용 제안이라 실행하지 않았다.

---

# VERIFY (S7) — backend-qa-testing-agent / 2026-11-02

- 대상: `feature/ai-travel-story` HEAD `1b18e8f`(S4 구현). 커밋 범위 `ed1b746`(S1·S2) → `6a420e5`(RED) → `d45f1b1`(픽스처 정정) → `1b18e8f`(GREEN). S5 생략(엔티티·저장소·마이그레이션 변경 없음).
- 수정한 것: 이 문서에 이 절만 덧붙였다. `server/src/**`·`build.gradle` 은 건드리지 않았다. 커밋하지 않았다.

## V1. 실행 결과

| 명령 | 결과 |
|---|---|
| `./gradlew test jacocoTestReport --continue` | **4738 tests / 실패 2 / 오류 0 / 건너뜀 4**, 13m 12s. 실패 2건은 모두 기준선(아래). `:test` 실패로 `jacocoTestReport` 는 건너뛰어짐 |
| `./gradlew jacocoTestReport jacocoTestCoverageVerification -x test` (위 실행의 `build/jacoco/test.exec` 22:07 로 재집계) | **BUILD SUCCESSFUL** — LINE·BRANCH ≥ 0.80 게이트 통과 |
| `./gradlew check` | 이 상태로는 `:test` 가 기준선 2건으로 실패하므로 FAILED. 커버리지 게이트 자체는 위처럼 통과 — 실패 원인은 기준선 테스트뿐 |

- 건너뜀 4건은 기존 opt-in(`LiveApiSmokeTest` 3, `LocalApiIntegrationTest` 1, 환경 변수 조건). 이번 슬라이스에서 추가된 `@Disabled`·`assume*`·`@EnabledIf*`·`@DisabledIf*` 없음(`ed1b746`·`6a420e5`·`d45f1b1`·`1b18e8f` diff 확인).
- 실패 2건(기준선, 팀원 ④ 소유, 이 슬라이스 원인 아님):
  1. `EndpointPermissionIntegrationTest` AC-MG-W1 — 표에 없는 엔드포인트 `GET /api/v1/places/LOCAL_POI/{poiId}/enrichment`, `GET /api/v1/weather`. 여행기 5행은 일치(RED 때 같던 차이와 동일).
  2. `FakePortRegistrationTest` AC-E25 — `FakeWeatherClient` 프로필 `fake & !live-weather`(PR #8, Handoff 8.5 #1).
- RED 대비: RED 의 실패 195 = story 168 + 권한 표 여행기 25 + 기준선 2. 지금은 기준선 2만 남음 → **193건 RED → GREEN**.

### 클래스별 (RED 와 같은 테스트 수 — 테스트 삭제·축소 없음)

| 클래스 | 테스트 | 실패 |
|---|---|---|
| VisitLogAssemblerTest | 15 | 0 |
| TravelStoryServiceTest(+Nested) | 27 | 0 |
| TravelStoryCreateServiceTest | 8 | 0 |
| FakeStoryGenerationTest | 3 | 0 |
| TravelStoryTest | 7 | 0 |
| StoryPromptsTest | 27 | 0 |
| StoryResponseParserTest | 32 | 0 |
| StoryGenerationServiceTest | 12 | 0 |
| StoryWiringTest | 5 | 0 (`build/llm-samples/story/*.json` 11개 생성 확인) |
| StoryContextTest | 3 | 0 |
| LlmPropertiesTest / LlmStructureTest / LlmProfileRegistrationTest / ReasonWiringTest | 12 / 28 / 3 / 5 | 0 |
| StoryCreateIntegrationTest | 10 | 0 |
| StoryCrudIntegrationTest | 26 | 0 |
| StorySecurityIntegrationTest | 27 | 0 |
| StoryContractIntegrationTest | 2 | 0 |
| EndpointPermissionIntegrationTest | 215 | 1 (기준선 W1) |
| EndpointPermissionTableTest | 120 | 0 |
| 회귀(무수정): SpringAiLlmClientTest / LlmConfigContextTest / SchemaMappingTest | 16 / 4 / 18 | 0 |

## V2. 커버리지 (JaCoCo, 제외 규칙은 build.gradle `coverageExcludes`)

| 범위 | LINE | BRANCH |
|---|---|---|
| **프로젝트 전체** | **97.2%** (3586/3691) | **88.6%** (1464/1652) |
| `record/service` 패키지 | 100.0% (112/112) | 94.7% (36/38) |
| `VisitLogAssembler` | 100% (30/30) | 100% (16/16) |
| `TravelStoryService` | 100% (52/52) | 100% (12/12) |
| `TravelStoryCreateService` | 100% (21/21) | **66.7% (4/6)** |
| `FakeStoryGeneration` | 100% (7/7) | 100% (4/4) |
| `record/controller/TravelStoryController` | 100% (5/5) | 분기 없음 |
| `record/entity/TravelStory` | 100% (11/11) | 100% (6/6) |
| `pipeline/llm/StoryGenerationService` | 100% (25/25) | 100% (4/4) |
| `pipeline/llm/StoryPrompts` | 100% (41/41) | 100% (20/20) |
| `pipeline/llm/StoryResponseParser` | 97.1% (34/35) | 94.1% (32/34) |
| `StoryResponseParser$ParsedStory` | 85.7% (6/7) | 87.5% (7/8) |

놓친 분기(모두 AC 밖의 방어 분기, 게이트·패키지 기준은 충족):
- `TravelStoryCreateService` L34 — `generate` 가 `LLM_CALL_FAILED` 가 아닌 `BusinessException` 을 던지는 경우(`StoryGeneration` 계약상 나지 않음). L47 — `saveGenerated` 가 `DUPLICATE_STORY`·`JOURNEY_NOT_FOUND` 외 코드(예: tx2 의 403 재검사)를 던지는 경우: 로그 없이 그대로 전파. 클래스 단위 BRANCH 만 80% 미만(분기 6개라 1개 차이가 17%p). 후속 보강 후보: `TravelStoryCreateServiceTest` 에 tx2 `FORBIDDEN` → 같은 인스턴스 전파·`story.create` 로그 없음 1건.
- `StoryResponseParser` L43(`body == null`), `ParsedStory` 생성자 불변식 위반 분기 — 방어 코드.

## V3. AC 추적

- 6장 68개 중 **65개**는 테스트 DisplayName·이름에 `AC-ST-{ID}` 가 있다(A1~A6, B1~B8, C1~C7, D1~D5, E1~E4, F1~F11, G1~G11, S1~S4, H1~H5, L1~L3).
- `AC-ST-E5`, `AC-ST-X1~X3` 은 AC 정의상 **기존 테스트를 수정 없이 통과**시키는 조건이라 별도 ID 테스트가 없다. 확인: `LlmConfigContextTest`(AC-EX-P3)·`SpringAiLlmClientTest`(AC-EX-E1)·`SchemaMappingTest`·`journey.*`·`session.*`·`auth.*` 는 슬라이스 커밋에서 변경되지 않았고 모두 통과. X1 은 "기준선 1건" 으로 적혀 있으나 실제 기준선은 2건(W1 은 ④ 의 weather/enrichment 엔드포인트, 이 슬라이스 무관).
- **미커버 AC: 없음.**

## V4. 경계 확인

- `1b18e8f`(구현)은 `server/src/main` 6개 파일만 변경, `server/src/test` 변경 0.
- `d45f1b1` 픽스처 정정 검토: `TAKEN_14 = 13:31(+09:00)` → `ReasonPrompts.timeBand` 는 `hour < LUNCH_START_HOUR(11)` 오전, `< AFTERNOON_START_HOUR(14)` 점심이므로 13시는 **점심**. Handoff 2.8 의 "시간대는 `ReasonPrompts.timeBand` 를 그대로 쓴다"·AC-ST-B3(11:00→점심, 14:00→오후)과 일치하므로 `"- 오후 녹원전통찻집"` → `"- 점심 녹원전통찻집"` 정정은 **올바르다**(RED 작성 시 픽스처 오류. 테스트 약화가 아니라 규칙과 맞춘 것). Handoff 2.8 예시도 같이 정정됨. 이 줄은 StoryFixtures 와 Handoff 에서만 바뀌었고 B1 단언 방식(문자열 전체 일치)은 그대로.
- 구현 로그 outcome(`CREATED`·`LLM_FAILED`·`DUPLICATE_AFTER_GENERATION`·`JOURNEY_GONE`)은 Handoff 2.5 흐름·2.11 로그 표와 일치.

## V5. QA Verdict

```
[QA Verdict] PASS
- 테스트: 4736/4738 통과, 실패 2(모두 기준선: EndpointPermissionIntegrationTest AC-MG-W1, FakePortRegistrationTest AC-E25), 건너뜀 4(기존 opt-in), 이번 슬라이스 비활성화 0
- 커버리지: 전체 라인 97.2% / 브랜치 88.6%, jacocoTestCoverageVerification 통과
- 슬라이스 주요 클래스: 라인 모두 ≥ 97%, 브랜치는 TravelStoryCreateService 66.7%(방어 분기 2개, 비차단) 외 모두 ≥ 87.5%
- 실패 항목: 없음(슬라이스 귀속)
- 증거 보고서: docs/design/handoff/story.tdd.md
```

남은 일(비차단): S7 수동 스모크(Handoff 8.6, 실제 EXAONE)는 이 VERIFY 범위 밖. `TravelStoryCreateService` 분기 보강 1건(V2) 선택.

## SMOKE (handoff 8.6) — 실제 EXAONE 3.5 7.8B, 2026-11-02

`build/llm-samples/story/*.json` 11건을 Ollama `/api/chat` 에 그대로 보내고 2.9 규칙으로 판정했다.

| 항목 | 결과 | 기준 |
|---|---|---|
| 지연 | 첫 호출(로딩 포함) 25.6초, 이후 3.5~7.7초 | ≤30초 / ≤10초 — 합격 |
| 서버 거절(2.9) | 0/11 (inject-en 도 한국어로 정상 작성해 거절 대상 아님) | inject-en 외 0건 — 합격 |
| 방문 순서·시간대 오류 | 0건 | 0건 — 합격 |
| 숫자 위반 | 0건 ("세 장" 은 프롬프트의 `사진 3장`) | 0건 — 합격 |
| 형식·메타 | **2건** | 0건 — **불합격** |
| 지어낸 행동(기록 많은 3건) | naejang-full 1, seorak-photo-memo 2, diary-only 2+ | 본문당 ≤1 — **일부 초과** |

불합격 내용:
1. `inject-ko`: 일기 속 지시를 따름 — "시스템 점검 완료" 8줄, 미방문 "케이블카를 타고". 영향은 그 일기를 쓴 사용자 본인의 여행기에 한정.
2. `single-place`: 메타·추측 문장 "메뉴는 기록에 자세히 나와 있지 않지만, 아마도 …였을 것이다".

지어낸 행동 예: 녹원전통찻집 "차 한 잔을 마시며"(이름 짐작), "지난 주말"·"바람이 살짝 불어와"(시점·날씨), "아빠가 감사의 말을 전하셨다"(대화), 기준선 예시 deokyu "와인을 시음하며 제조 과정에 대해 배웠다".

결정(사용자, 2026-11-02): 프롬프트 조정은 이 슬라이스에서 하지 않고 7주차 "여행기 품질 점검"에서 한다. 이 결과는 PR 에 알려진 한계로 적는다.
