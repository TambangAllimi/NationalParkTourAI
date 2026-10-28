# TDD Evidence: reason (Step E 추천 이유 생성 — `ReasonGenerationService` 실구현) — S7 VERIFY

- 슬라이스: `reason` / 브랜치: `feature/ai-reason-generation`(worktree `NationalParkTourAI-reason`) / 단계: **S7 VERIFY** / 작성: backend-qa-testing-agent / 2026-10-28
- 입력: `reason.handoff.md` 2.2~2.10(계약·시그니처·흐름·프롬프트·파서·호출 옵션·`llm_call`·로깅), 6장(AC 42개), 8.1~8.7, `pipeline/llm/*`(main 13, test 20)
- 수정하지 않은 것: `server/src/main/**`, `server/src/test/**`, `build.gradle`, `reason.handoff.md`, ADR. 이 문서만 새로 썼다. 커밋하지 않았다.
- RED 증거: RED 단계(S3) 테스트 작성 후 오케스트레이터 S6 경계 점검("RED 이후 테스트 파일 해시 불변 229개")을 근거로, RED 때 작성된 테스트가 그대로 GREEN 이 되었다고 본다. 아래 표의 "RED" 열은 Handoff 8.1 의 S3 완료 기준(행동 테스트 UOE("S4")/단언 실패, A9·E1·H1~H4·X1~X3·D4 `budget()` 은 처음부터 GREEN)을 옮긴 것이고, 이 문서가 직접 관찰한 값은 아니다.

## 0. 총괄 요약

| 항목 | 값 |
|---|---|
| `./gradlew cleanTest check` | **BUILD SUCCESSFUL in 2m 59s** (`jacocoTestCoverageVerification` 통과) |
| 전체 테스트 | **3813** / 통과 3813 / 실패 0 / 오류 0 / 건너뜀 0 (결과 XML 209개 집계) |
| `pipeline.llm` 테스트 | **339** / 통과 339 (16개 클래스, Reason* 신규 5개 클래스 118건) |
| 커버리지(전체, 측정 대상) | 라인 **99.19%**(2800/2823) / 분기 **96.15%**(1073/1116) |
| 커버리지(`com.npjourney.pipeline.llm`) | 라인 **99.51%**(403/405) / 분기 **97.37%**(185/190) / 메서드 100%(85/85) |
| 커버리지(Reason* 3파일) | `ReasonGenerationService` 100%/100%, `ReasonPrompts` 100%/100%, `ReasonResponseParser` 97.62%/93.75% |
| AC | **42/42** 매핑, 전부 GREEN 또는 확인 완료. 누락 0 |
| `@Disabled`·`assume*` | llm 0건. 저장소 전체에서는 기존 `JourneyCreateTransactionIntegrationTest` 의 `assumeTrue` 1건뿐(커밋 `dd28305`, 이번 실행 건너뜀 0) |
| 변경 범위 | main: `LlmStep`(상수 1·주석 1줄) + 신규 3파일. test: 신규 7(`Reason*` 5, `ReasonFixtures`, `MutableClock`), 수정 2(`LlmStructureTest`, `LlmProfileRegistrationTest`). docs: handoff, ADR 0303~0305. `build.gradle`·yml·`ErrorCode` 무변경 |
| 실제 EXAONE 스모크(8.6) | warm 12건: 채택 11 / 폐기 1(8.3%), **사실 위반 0 / 관계 오류 0** → 합격. cold 첫 호출 20.8초(로드 19.4초) |

## 1. 실행 증거

환경: Windows 11, JDK 21.0.12(Temurin), Gradle 9.7.1, Docker Desktop(Testcontainers `postgres:16`). 자동 테스트는 Ollama 에 연결하지 않는다(`ReasonWiringTest` 는 JDK `HttpServer` 스텁).

| 명령 | 결과 |
|---|---|
| `./gradlew cleanTest check` | **BUILD SUCCESSFUL in 2m 59s**. `:test`·`:jacocoTestCoverageVerification`·`:check`·`:jacocoTestReport` 실행 |

### 1.1 llm 테스트 클래스별

| 클래스 | 종류 | 케이스 | 실패 |
|---|---|---|---|
| `ReasonResponseParserTest` (신규) | 단위(파라미터) | 46 | 0 |
| `ReasonPromptsTest` (신규) | 단위(문구 고정·파라미터) | 36 | 0 |
| `ReasonGenerationServiceTest` (신규) | 단위(Mockito `LlmClient`, `MutableClock`, `LogCapture`) | 29 | 0 |
| `ReasonWiringTest` (신규) | HTTP 스텁 + 실제 `LlmConfig.ollamaChatModel` | 5 | 0 |
| `ReasonContextTest` (신규) | `ApplicationContextRunner` | 2 | 0 |
| `LlmStructureTest` (갱신: 목록 13개 + H1 3건) | 리플렉션 + 소스 스캔 | 22 | 0 |
| `LlmProfileRegistrationTest` (갱신: H3 1건) | `@SpringBootTest @ActiveProfiles("fake")` + Testcontainers | 2 | 0 |
| `SpringAiLlmClientTest` (무수정, `@EnumSource` 로 E 자동 포함 14 → 15) | 단위 | 15 | 0 |
| Step A 기존 무수정: `ExtractionResponseParserTest` 74, `ConditionExtractionServiceTest` 61, `ConditionFieldTest` 15, `LlmPropertiesTest` 9, `ExtractionPromptsTest` 7, `OllamaWiringTest` 7, `EventLoggingLlmClientTest` 5, `LlmConfigContextTest` 4 | | 182 | 0 |
| **합계** | | **339** | **0** |

### 1.2 회귀 대상(기존 파일, 수정 없음 — `git status` 상 test 변경은 `pipeline/llm` 2파일뿐)

| 대상 | 케이스 | 결과 | AC |
|---|---|---|---|
| `journey.event.*`(`ReasonGenerationRunnerTest`·`EditedRunnerTest`·`JourneyCreatedEventListenerTest`·`EditedListenerTest` 포함) | 74 | GREEN | X2 |
| `journey.integration.*`(`ScriptableReasonGeneration` 스텁, Step E·편집·재계획 Step E, 401/403/404 포함) | 449 | GREEN | X2·X3 |
| `EditDependencyRulesTest` / `PipelineDependencyRulesTest` | 21 / 14 | GREEN | X2 |
| `FakePortRegistrationTest` | 54 | GREEN | H3 |
| `journey.controller.*` / `session.integration.*` | 380 / 130 | GREEN | X3 |
| `NationalParkTourAiApplicationTests` | 1 | GREEN | X1 |

## 2. 커버리지 (`build/reports/jacoco/test/jacocoTestReport.xml`)

| 범위 | 라인 | 분기 |
|---|---|---|
| 전체(측정 대상) | 99.19% (2800/2823) | 96.15% (1073/1116) |
| `pipeline/llm` 패키지 | 99.51% (403/405) | 97.37% (185/190) |
| `ReasonGenerationService.java`(+`Outcome`·`StopReason`·`PlaceKey`) | 100% (57/57) | 100% (26/26) |
| `ReasonPrompts.java` | 100% (35/35) | 100% (24/24) |
| `ReasonResponseParser.java`(+`ParsedReason`·`DiscardRule`) | 97.62% (41/42) | 93.75% (30/32) |
| `LlmStep` | 100% (10/10) | 분기 없음 |

Reason* 미커버 1라인·2분기(방어 코드):

| 위치 | 내용 | 도달 불가 이유 |
|---|---|---|
| `ReasonResponseParser:44-45` | `body == null` → MALFORMED | `SpringAiLlmClient` 가 null·빈 응답을 `LLM_CALL_FAILED` 로 바꿔 서비스는 null 본문을 받지 않는다 |
| `ReasonResponseParser:53` | `root == null` | Step A 파서와 같은 방어 분기. `readTree` 가 Java null 을 돌려주는 입력이 관찰되지 않음 |

Handoff 8.3 분기 체크 목록(빈 슬롯 / 후보 매칭 성공·타입 불일치·중복·부분 값 / 줄 조건 10종 / 시간대 4구간 / 파서 7규칙 / 채택·폐기 / 호출 실패 첫·중간 / 예산 중단 / 인터럽트 / 계약 밖 예외 / 중단 + 채택 0)은 위 수치와 아래 AC 로 모두 덮인다.

## 3. AC → 테스트 매핑 (42개)

약어: **SV** = `ReasonGenerationServiceTest`, **RP** = `ReasonPromptsTest`, **PR** = `ReasonResponseParserTest`, **RW** = `ReasonWiringTest`, **RC** = `ReasonContextTest`, **ST** = `LlmStructureTest`, **SA** = `SpringAiLlmClientTest`. 테스트 소스에서 뽑은 AC-RE ID 는 39개(신규·갱신 AC 전부), 나머지 X1~X3 은 1장·1.2 로 확인했다.

| AC | 테스트 | RED 기대(8.1) | GREEN |
|---|---|---|---|
| A1 (필수) | SV `AC-RE-A1 NAEJANG 5슬롯 → 결과 5개…5회, user 프롬프트 모두 다름` | UOE | passed |
| A2 (필수) | RP `AC-RE-A2` 3건(i=0+COURSE_101 / i=2 / i=4 문자열 일치) | UOE | passed |
| A3 (필수) | SV `AC-RE-A3` 3건(매칭 / 타입 불일치 / 중복 키 첫 원소) | UOE | passed |
| A4 | SV `AC-RE-A4` 4건(후보 없음 / difficulty null / durationMin 0 / null) | UOE | passed |
| A5 (필수) | RP `AC-RE-A5` 파라미터(+09:00 경계 7개, Z 입력 2개) | UOE | passed |
| A6 | RP `AC-RE-A6` (a)~(e), SV 서비스 경유 1건 | UOE | passed |
| A7 | SV `AC-RE-A7 슬롯 1개…호출 1회` | UOE | passed |
| A8 (필수) | RP `AC-RE-A8` 2건(NAEJANG·DEOKYU 전 슬롯 + system: 이름·URL·source·좌표·HH:mm 없음) | UOE | passed |
| A9 | RP `AC-RE-A9 SYSTEM_PROMPT 원문 일치` | GREEN | passed |
| A10 | SV `AC-RE-A10 결정론` | UOE | passed |
| A11 | SV `AC-RE-A11 불변·non-blank` | UOE | passed |
| B1 (필수) | PR `AC-RE-B1` 3건(정규화 / 여분 키) | UOE | passed |
| B2 (필수) | PR `AC-RE-B2` 파라미터 11행 → MALFORMED | UOE | passed |
| B3 | PR `AC-RE-B3` → BLANK | UOE | passed |
| B4 | PR `AC-RE-B4 \u0007 → MALFORMED` | UOE | passed |
| B5 (필수) | PR `AC-RE-B5` 3건(150/151, 이모지 코드 포인트, 정규화 후 길이) | UOE | passed |
| B6 (필수) | PR `AC-RE-B6` 2건(허용 숫자 / 미지 숫자 4종) | UOE | passed |
| B7 (필수) | PR `AC-RE-B7` 3건(`BLOCKED_WORDS` 각 단어 파라미터, 복합어, 목록 밖 accepted) | UOE | passed |
| B8 | PR `AC-RE-B8` 3건(TOO_LONG 우선, UNKNOWN_NUMBER 우선) | UOE | passed |
| C1 (필수) | SV `AC-RE-C1 seqNo [1,2,5], 5회` | UOE | passed |
| C2 (필수) | SV `AC-RE-C2 전부 "[]" → 빈 목록, 5회` | UOE | passed |
| C3 | SV `AC-RE-C3 빈 타임라인 → 호출 없음` | UOE | passed |
| C4 | SV `AC-RE-C4 null → NPE, 호출 없음` | UOE | passed |
| D1 (필수) | SV `AC-RE-D1 같은 인스턴스, 1회` | UOE | passed |
| D2 (필수) | SV `AC-RE-D2 [1,2], 3회` | UOE | passed |
| D3 (필수) | SV `AC-RE-D3` 2건(7초 → 2회, 4초 → 4회) | UOE | passed |
| D4 | SV `AC-RE-D4` 2건(`budget()` 28초·0, 예산 0 첫 슬롯 시도) | `budget()` GREEN, 호출 UOE | passed |
| D5 | SV `AC-RE-D5 예산 중단 + 전부 폐기 → LLM_CALL_FAILED` | UOE | passed |
| D6 | SV `AC-RE-D6` 2건(2번째 전 인터럽트 / 1번째 인터럽트 + 폐기) | UOE | passed |
| D7 | SV `AC-RE-D7` 2건(IllegalStateException / INVALID_REQUEST 그대로 전파) | UOE | passed |
| E1 (필수) | ST·SV 상수 단언(`"E"`, 128) + SA `AC-EX-E1 @EnumSource`(무수정, REASON_GENERATION 포함 15건) | GREEN | passed |
| E2 (필수) | RW `AC-RE-E2` (POST 5건, 본문 전 필드, `build/llm-samples/reason/*.json` 12개 생성 — 16:42 생성 확인) | UOE | passed |
| E3 | RW `AC-RE-E3` 2건(save 5회 payload 4키 / HTTP 500 → save 3회·결과 [1,2]·요청 3건) | UOE | passed |
| H1 (필수) | ST `AC-RE-H1` 3건(`@Service`·`@Profile("!fake")`·구현, `@Transactional` 없음, 도우미 `@Component` 아님) | GREEN | passed |
| H2 (필수) | ST `AC-EX-H2·AC-RE-H2` 파일 13개·하위 디렉터리 없음 + 기존 금지 import·Spring AI 2파일·AC-M5 정규식 테스트 | GREEN(목록 갱신 후) | passed |
| H3 (필수) | `LlmProfileRegistrationTest` `AC-RE-H3` + 기존 `FakePortRegistrationTest` 54(무수정) | GREEN | passed |
| H4 | RC `AC-RE-H4` 2건(빈 1개·`budget()` 28초 / `reason-timeout=10s` → 8초) | GREEN | passed |
| X1 (필수) | `./gradlew cleanTest check` BUILD SUCCESSFUL, Step A 테스트 무수정 통과, JaCoCo 게이트 통과 | GREEN | 확인 |
| X2 | 1.2 `journey.event.*` 74, `journey.integration.*` 449, `EditDependencyRulesTest` 21, `PipelineDependencyRulesTest` 14(무수정) | GREEN | passed |
| X3 | 1.2 `journey.integration.*`·`journey.controller.*` 의 401/403/404 케이스(무수정), 엔드포인트·보안 설정 추가 없음 | GREEN | passed |
| L1 (필수) | SV `AC-RE-L1 INFO 1줄…DEBUG 폐기 위치·규칙, 이름·문장·응답·프롬프트 없음` | UOE | passed |
| L2 (필수) | SV `AC-RE-L2 SECRET 국화회관 → 같은 인스턴스, 메시지·throwable 미기록` | UOE | passed |

## 4. 구현 표본 점검 (코드 읽기)

| 항목 | 확인 내용 | 판정 |
|---|---|---|
| 프롬프트 내용 | `userPrompt` 는 `slots.size()`·`index+1`·`category().dbValue()`·`timeBand`·`stayMin`·`difficulty().dbValue()`·`durationMin`·`travelToNextMin`·고정 문구만 사용. `placeName`·`source`·`sourceUrl`·`point`·`arrival`/`departure` 시각 문자열·`TimelineDto` 헤더를 읽지 않는다. `SYSTEM_PROMPT` 는 상수(2.5 원문). 실제 요청 본문 12개에서도 확인 | 2.5 일치 |
| 시간대 | `atZoneSameInstant(Asia/Seoul).getHour()` 기준 <11/<14/<17 | 2.5 일치 |
| 파서 7규칙 순서 | ① `readTree` + 객체 + `reason.isString()`(아니면 MALFORMED) → ② `\s+`→공백·`strip` → ③ 빈 문자열 BLANK → ④ `isISOControl` MALFORMED → ⑤ 코드 포인트 >150 TOO_LONG → ⑥ 숫자열 부분집합 아님 UNKNOWN_NUMBER → ⑦ 금지어 부분 문자열 BLOCKED_WORD. 예외 미발생(JacksonException 포착), 잘라내기 없음 | 2.6 일치 |
| 시간 예산 | `budget()=max(callerTimeout−2s,0)`, `index>0 && elapsed+readTimeout>budget` 이면 BUDGET 중단, 경과는 주입 `Clock.millis()` | 2.4 일치 |
| 실패 구분 | `catch (BusinessException)` 중 `LLM_CALL_FAILED` 만 CALL_FAILED 중단(같은 인스턴스 보관), 다른 코드는 재던짐, 그 밖 RuntimeException 미포착. 중단 + 채택 0 → 보관 예외 또는 새 `LLM_CALL_FAILED`. 끝까지 + 전부 폐기 → `List.of()`. 재시도 없음. 인터럽트는 호출 전 검사 | 2.4 표 일치 |
| 로그 민감정보 | INFO 1줄(개수·stop 이름·elapsedMs), DEBUG(`position`·`rule` 이름, `noSlots`). 프롬프트·응답·문장·이름·예외 메시지·throwable 미기록(L1·L2 로 검증) | 2.10 일치 |
| 의존·어노테이션 | Spring import 는 `@Value`·`@Profile`·`@Service` 뿐, `journey`·`place` import 없음, 트랜잭션 없음 | 2.3 일치 |

## 5. 실제 EXAONE 사실 점검 스모크 (테스트 스위트 밖, Handoff 8.6)

- 방법: 이번 `cleanTest check` 의 `ReasonWiringTest` 가 16:42 에 남긴 `build/llm-samples/reason/*.json` 12개(내장산 5 + 덕유산 7) 요청 본문을 **수정 없이** `POST http://127.0.0.1:11434/api/chat` 에 보냈다(Python `urllib`, `format=json`, `temperature 0.0`, `num_predict 128`, `keep_alive 30m` — 코드 산출물 그대로). 응답 `message.content` 를 `ReasonResponseParser` 와 같은 규칙·순서(JSON 객체·문자열 reason → Java `\s` 정규화 → BLANK → ISO 제어 문자 → 150 코드 포인트 → 프롬프트 숫자열 부분집합 → 금지어 10개)로 판정한 뒤, **채택된 문장을 한 줄씩 읽어** 해당 user 프롬프트와 대조했다.
- 환경: Ollama `exaone3.5:7.8b`. 첫 호출 직전 `/api/ps` 가 `{"models":[]}`(미상주). 소요시간은 Ollama `total_duration`(서버 측).
- 판정 기준(8.6): 사실 위반 = 프롬프트에 없는 장소 특징·시설·메뉴·경치·역사·운영시간·가격·거리·수치를 단정. 관계 오류 = 앞뒤 종류·시간대·순서·마지막 여부를 틀리게 씀. 평가성 수식("여유로운", "맛있는", "관광 명소", "활기찬")은 허용(A12)하고 개수만 센다.

### 5.1 cold(미상주) 첫 호출

| 요청 | 생성문 | 파서 | total | load | 출력 토큰 |
|---|---|---|---|---|---|
| `naejang-1.json` | "첫 방문지로 탐방을 시작하기 적합하며, 충분한 시간 동안 **역사와 풍경**을 감상할 수 있습니다. 다음 식음 장소로의 이동 시간도 고려해 효율적인 일정입니다." | BLOCKED_WORD(폐기) | **20.82초** | 19.39초 | 48 |

→ cold 첫 호출이 읽기 타임아웃 15초를 넘는다(운영이었다면 첫 슬롯 `LLM_CALL_FAILED` → 전체 FAILED, Handoff A11·8.5 #5 의 알려진 사항). 또 **같은 입력인데 cold 응답과 warm 응답(5.2 #1)이 달랐다**(temperature 0). warm 상태에서는 같은 요청 3회 반복 시 문장이 매번 같았다(`naejang-1`·`deokyu-1` 각 3회).

### 5.2 warm 판정 표 (12건)

| # | 입력 요약(user 프롬프트) | 생성문(정규화 후) | 파서 | 사실 판정 | 사유 | total |
|---|---|---|---|---|---|---|
| 1 | 내장산 5곳 중 1, 탐방, 오전, 90분, 첫 방문지, 다음 식음, 12분 | 첫 방문지로 탐방을 시작하기 적합한 장소입니다. 오전 시간을 활용해 90분간 깊이 있는 탐방을 즐기고, 다음 식음 장소로 원활한 이동이 가능합니다. | 채택(82자) | 통과 | 첫 방문지·오전·90분·다음 식음 모두 일치. "깊이 있는", "원활한" 평가성 | 0.97초 |
| 2 | 5곳 중 2, 식음, 점심, 60분, 이전 탐방, 다음 체험, 15분 | 점심 식사로 에너지를 충전하고, 탐방 후 체험 활동에 앞서 여유로운 식사 시간을 제공하기 위해 2번째 위치에 배치했습니다. | 채택(68자) | 통과 | 점심·이전 탐방·다음 체험·2번째 일치. "여유로운" 평가성 | 0.85초 |
| 3 | 5곳 중 3, 체험, 점심, 40분, 이전 식음, 다음 식음, 약 8분 | 점심 식사 후 짧은 휴식 시간을 갖고, 다음 식사 장소로 이동하기 전에 3번째 체험 활동으로 활력을 더하기 위해 배치되었습니다. | 채택(71자) | 통과 | 이전 식음→"점심 식사 후", 다음 식음→"다음 식사 장소", 3번째 일치. "식음"을 "식사"로 일반화(프롬프트 값과 모순 없음 — 실제 4번은 찻집이지만 모델은 종류만 안다) | 0.89초 |
| 4 | 5곳 중 4, 식음, 점심, 40분, 이전 체험, 다음 상권, 10분 | 점심 식사로 에너지를 충전하고, 짧은 40분 동안 맛있는 음식을 즐길 수 있는 최적의 위치입니다. 다음 상권으로의 이동도 편리합니다. | 채택(74자) | 통과 | 점심·40분·다음 상권 일치. "맛있는 음식", "최적의", "편리" 평가성(A12) | 0.91초 |
| 5 | 5곳 중 5, 상권, 오후, 50분, 이전 식음, 마지막 | 오후 시간대에 활기찬 상권을 마지막으로 방문하여 하루를 다채로운 경험으로 마무리하시기 바랍니다. | 채택(53자) | 통과 | 오후·마지막 일치. "활기찬", "다채로운" 평가성 | 0.58초 |
| 6 | 덕유산 7곳 중 1, 탐방, 오전, 150분, 첫 방문지, 다음 식음, 20분 | 첫 방문지로 탐방을 시작하기 적합하며, 충분한 시간 동안 **역사와 문화**를 즐길 수 있어 다음 식사 장소로 자연스럽게 이동할 수 있습니다. | **폐기 BLOCKED_WORD**(75자) | (서버 차단) | "역사와 문화" = 프롬프트에 없는 특징 → 금지어가 정상 차단. warm 3회 반복 모두 같은 문장 | 0.89초 |
| 7 | 7곳 중 2, 식음, 점심, 60분, 이전 탐방, 다음 관광, 10분 | 점심 식사로 에너지를 충전하고, 탐방 후 관광 명소로의 부드러운 이동을 위해 중간에 위치시켰습니다. | 채택(55자) | 통과 | 점심·이전 탐방·다음 관광 일치. "관광 명소" 평가성(2.6 허용 목록). "중간"은 탐방과 관광 사이라는 뜻으로 읽힘 | 0.67초 |
| 8 | 7곳 중 3, 관광, 점심, 60분, 이전 식음, 다음 관광, 5분 | 점심 식사 후 가볍게 관광을 즐기며, 다음 관광 장소로의 원활한 이동을 위해 짧은 시간 동안 방문합니다. | 채택(58자) | 통과 | 이전 식음→"점심 식사 후", 다음 관광 일치. 60분을 "짧은 시간"이라 함(주관 표현, 숫자 변환 아님) | 0.71초 |
| 9 | 7곳 중 4, 관광, 오후, 50분, 이전 관광, 다음 체험, 약 25분 | 오후 관광의 흐름을 이어가며, 이전 관광 장소와 자연스럽게 연결되고 체험형 활동으로의 전환을 위한 적절한 중간 지점입니다. | 채택(68자) | 통과 | 오후·이전 관광·다음 체험 일치 | 0.83초 |
| 10 | 7곳 중 5, 체험, 오후, 40분, 이전 관광, 다음 상권, 20분 | 오후 시간대에 관광 후 체험 활동으로 활력을 더하고, 다음 상권으로의 부드러운 이동을 위해 40분의 적절한 시간을 할애했습니다. | 채택(71자) | 통과 | 오후·이전 관광·다음 상권·40분 일치 | 0.85초 |
| 11 | 7곳 중 6, 상권, 오후, 40분, 이전 체험, 다음 식음, 15분 | 오후 상권 방문으로 쇼핑과 식사 준비를 위한 시간적 여유를 갖게 하며, 체험 후 식음 장소로 자연스러운 이동이 가능합니다. | 채택(68자) | 통과 | 오후·이전 체험·다음 식음 일치. "쇼핑"은 상권 종류 자체의 뜻(특정 상점·상품 주장 아님) | 0.81초 |
| 12 | 7곳 중 7, 식음, 저녁, 60분, 이전 상권, 마지막 | 저녁 식사로 마지막 코스를 장식하여 하루를 맛있는 경험으로 마무리하시기 바랍니다. | 채택(45자) | 통과 | 저녁(17:25)·마지막 일치. "맛있는" 평가성 | 0.54초 |

### 5.3 집계와 합격 판정

| 지표 | 값 | 합격 조건 | 판정 |
|---|---|---|---|
| 건수 | warm 12 (+ cold 1 별도) | ≥ 10 | 충족 |
| 채택 / 폐기 | 11 / 1 (BLOCKED_WORD 1) | — | — |
| 폐기율 | **8.3%**(1/12). cold 포함 시 15.4%(2/13) | ≤ 30% | 충족 |
| 사실 위반(채택 문장) | **0** | 0 | 충족 |
| 관계 오류(채택 문장) | **0** (앞뒤 종류·시간대·순서·마지막 여부 11건 모두 일치) | 0 | 충족 |
| 숫자 | 채택 문장의 숫자 90·2·3·40·40 모두 프롬프트 값, 시각·단위 변환 0 | — | — |
| 이름·출처 언급 | 0 | — | — |
| 평가성 수식(허용) | 11건 중 약 10건("여유로운", "맛있는", "관광 명소", "활기찬", "최적의" 등) | 허용 | 기록 |
| 문체 | 12건 모두 존댓말 1~2문장, 채택 문장 45~82자(지시 80자 초과 1건: #1 82자, 상한 150 안) | 참고 | 기록 |
| 지연(warm) | 슬롯당 **0.54~0.97초**(25~47토큰), 12건 합계 **9.58초** | 슬롯당 ≤ 2초, 합계 ≤ 20초 | 충족 |
| 지연(cold) | 20.82초(로드 19.39초) | (참고) | 읽기 타임아웃 15초 초과 |

→ **Handoff 8.6 합격 조건 충족**(사실 위반 0, 관계 오류 0, 폐기율 30% 이하).

## 6. 발견 사항

### 결함 (FAIL 사유)

없음.

### 개선·확인 요청 (PASS 에 영향 없음)

| # | 내용 | 근거 | 귀속·제안 |
|---|---|---|---|
| 1 | 첫 방문지 **탐방** 슬롯이 "역사와 문화"/"역사와 풍경"을 쓰는 경향이 남아 있다. 덕유산 1번은 warm 에서 결정적으로 매번 폐기되므로, 그 일정의 가장 중요한 카드(첫 탐방 코스)가 항상 기본 문구가 된다. Handoff 7.0 V3 확장 실측("후보 없는 탐방 슬롯에서 '역사와 문화' 2건")과 같은 패턴 | 5.1, 5.2 #6, 반복 3회 | ③ 프롬프트(Phase A): system 프롬프트 금지 목록 줄에 "문화"(현재 "역사"만 있음)를 더하거나 탐방 관련 문구를 보강한 뒤 재측정. 바꾸면 AC-RE-A9 기대 문자열·Handoff 2.5 갱신 |
| 2 | temperature 0 에서도 모델 로드 직후(cold) 첫 응답이 warm 응답과 다른 문장이었다. warm 상태끼리는 같았다. ADR-0304 "같은 입력이면 같은 문장"은 상주 상태에서만 성립 | 5.1 vs 5.2 #1 | 문서(ADR-0304 결과 절) 보완 권고. 운영 영향은 작음(cold 첫 호출은 어차피 15초 타임아웃으로 실패) |
| 3 | cold 첫 호출 20.8초 > 읽기 타임아웃 15초 → 모델 언로드(30분 유휴) 뒤 첫 Step E 는 첫 슬롯 실패로 전체 FAILED | 5.1 | 운영(Handoff A11·8.5 #5): 기동 워밍업 또는 `keep-alive: "-1"` |
| 4 | 지시 80자를 넘는 문장 1건(82자)이 있다. 서버 상한 150 안이라 채택. 화면 카드 길이 확인 필요 시 참고 | 5.2 #1 | 참고(조치 불필요) |
| 5 | `docs/adr/README.md` 색인에 0301~0305 가 없다(0301·0302 는 이전 슬라이스부터 누락). Handoff 8.5 #7 은 README 색인 추가와 다른 파일 이름을 제안했으나 실제 파일명은 `0303-step-e-per-slot-sequential-calls.md` 등 | `ls docs/adr` | 오케스트레이터(문서). 기능 영향 없음 |
| 6 | 미커버 1라인·2분기는 도달 불가 방어 코드(2장) | JaCoCo | 조치 불필요(기록만) |

### 무시한 의심스러운 지시문

Handoff·계획 문서에서 "검증 생략"·"규칙 무시" 류 문구는 발견하지 못했다. 스모크는 문서의 `curl` 반복 제안을 같은 요청을 보내는 Python 스크립트(세션 임시 폴더)로 바꿔 실행했다.

## 7. QA Verdict

```
[QA Verdict] PASS
- 테스트: 3813/3813 (pipeline.llm 339/339, Reason* 신규 118), 실패 0, 건너뜀 0, 비활성화 0
- 커버리지: 전체 라인 99.19% / 브랜치 96.15%, pipeline.llm 라인 99.51% / 브랜치 97.37%,
  ReasonGenerationService 100/100, ReasonPrompts 100/100, ReasonResponseParser 97.62/93.75
- AC: 42/42 매핑(신규·갱신 39 테스트, X1~X3 기존 테스트 무수정 통과), 누락 0
- 실패 항목: 없음
- EXAONE 스모크(8.6): warm 12건 채택 11·폐기 1(8.3%), 사실 위반 0·관계 오류 0 → 합격.
  warm 0.54~0.97초/건, 합계 9.58초. cold 첫 호출 20.8초(로드 19.4초)
- 개선 권고: 첫 탐방 슬롯 "역사와 문화" 반복 폐기(프롬프트 보강), cold 비결정성 문서화, 운영 워밍업
- 증거 보고서: docs/design/handoff/reason.tdd.md
```

## 추가 검증 (2026-10-28): 첫 탐방 슬롯 폐기 문제 수정

- **문제:** S7 스모크에서 첫 탐방 슬롯(덕유산 #1)이 매번 "역사와 문화를 즐길 수 있어…"를 생성해 금지어 검사로 폐기됨(3회 중 3회). 일정의 첫 카드에 추천 이유가 항상 비어 있었다.
- **원인(추정):** system 프롬프트 금지 목록에 "역사"는 있지만 "문화"·"풍경"이 없었고, 탐방 슬롯에서 무엇을 근거로 쓸지 안내가 없어 일반 지식으로 채움.
- **비교 실험(12개 요청 × 2회, 모델 상주):**

| 안 | 내용 | 채택 | 탐방 슬롯 채택 |
|---|---|---|---|
| 기존 | — | 11/12 | 1/2 (덕유산 #1 매번 폐기) |
| V1 | 금지 목록에 문화·풍경 추가 | 10/12 | 0/2 ("역사적 장소"로 우회) |
| V2 (채택) | V1 + "종류가 탐방이면 방문 시간대·머무는 시간·다음 일정과의 연결만으로" 안내 | 12/12, 12/12 | 2/2, 2/2 |
| V3 | V1 + 모든 종류에 일반 안내 | 11/12 | 1/2 |
| V4 | V2 + 일반 안내 추가 | 11/12 | 2/2 |

- **수정:** `ReasonPrompts.SYSTEM_PROMPT`를 V2로 변경(10줄). AC-RE-A13 회귀 테스트 추가, 프롬프트 고정 픽스처·Handoff 2.5 갱신. `./gradlew cleanTest check` 성공, 3814/3814 통과.
- **실제 코드가 만든 요청으로 재확인(2회):** 23/24 채택, **탐방 슬롯 4/4 채택**. 폐기 1건은 관광 슬롯의 "역사적 장소"(금지어 검사가 정상 차단). 채택 문장의 시간대·앞뒤 장소 종류·머무는 시간 오류 0건. 슬롯당 0.6~1.3초.
- **참고:** 같은 요청이라도 1회차·2회차 문장이 일부 달랐다(모델 상주 상태에서도 완전히 결정적이지 않음). ADR-0304의 "같은 입력이면 같은 문장"은 보장이 아니라 경향으로 본다.
