# Handoff Spec: condition (D-4 보완 입력 SES-02 · 프로필 USR-02/03 · 프리필 USR-04)

- **슬라이스:** `condition` (TODO-01 4.8절) · **작성일:** 2026-10-09 · **작성:** Architect (S1 DESIGN)
- **범위:** SES-02 보완 입력(칩 코드 매핑 + 자유 텍스트 Step A + 병합 + 충돌 기록), USR-02 프로필 조회, USR-03 프로필 upsert, USR-04 재방문 프리필, `ConditionMergePolicy`·`QuickAnswer`(순수 Java), `SessionCondition` 도메인 메서드 추가, 계약 JSON 4개(부록 A)
- **재설계 아님:** CSD v3(6.2·6.3·8.1·8.7·9.1·9.2·11.1), API 설계서 v1.2(USR-02·03·04, SES-02, 03_DTO명세, 05_에러코드, 06 Step A, 09 이벤트 `condition_conflict`), RAG구현방안 4.3절, `db_schema_v6.sql`, TODO-01 2장(D2·D3)·3장·4.8, 머지된 계약 `session.handoff.md`·`ports.handoff.md`(ConditionExtraction)·`auth.handoff.md`(CurrentUserProvider·assertOwner)에서 발췌했다. 여기에 v6 차이와 인수 조건을 더했다.
- **문서 우선순위:** v6 결정(TODO-01 2장) > 머지된 Handoff(auth·ports·session) > 최신 문서 > 이전 문서. 충돌과 채택 결과는 7.3에 있다.
- **Flyway:** 불필요(3장). **ErrorCode 추가:** 불필요(2.6). **SecurityConfig·PublicEndpoints 변경:** 불필요(5.1). **새 의존성:** 없음. **ADR:** 0010 초안(7.5).
- **범위 밖:** `journey/**`, `pipeline/orchestration/**`, `pipeline/engine/**`(병렬 orchestration 슬라이스 소유). 실제 `ConditionExtraction` 구현(③). EDT-05(Step A′ `interpretReplan`). 프로필 자동 승격(F02, 7주차). 병합 결과의 사용자 노출(충돌 목록 응답).

---

## 1. 도메인 용어집

| 용어 | 정의 |
|---|---|
| 보완 입력(D-4) | 조건 폼(D-3) 이후 "반달이" 대화 화면에서 칩을 고르거나 자유 텍스트를 적는 단계. SES-02가 받는다. 같은 세션에 여러 번 호출할 수 있다(턴마다 또는 "Journey 만들기" 직전) |
| 칩(quickAnswers) | D-4의 빠른 답변 버튼. 요청에서는 **코드 문자열**(`QuickAnswer` 상수 이름)로 보낸다. LLM 없이 코드로 매핑한다(7.6 매핑표) |
| 폼 값 / 보완 값 | 폼 값 = D-3이 채우는 `region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`(Step A 8필드 중 6개). 보완 값 = D-4가 채우는 `travelStyle`, `restLevel`(+`refineText`). 폼 값이 1차 입력원이라 보완 입력은 절대 덮어쓰지 않는다 |
| 빈 값 | `null`, 또는 `isBlank()`인 문자열(공백만 포함). enum 필드는 `null`만 빈 값이다 |
| 현재 조건(스냅샷) | 세션의 Step A 8필드(`region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`, `travelStyle`, `restLevel`)를 `ExtractedConditionDto`로 내보낸 값. 칩을 반영한 직후의 값이며 `ConditionExtraction.extract`의 `alreadyInput`으로 전달한다 |
| 적용 값(applied) | 병합에서 "비어 있던 항목에 채워도 되는 값". `ExtractedConditionDto` 8필드 중 채울 것만 값이 있고 나머지는 null |
| 충돌(conflict) | 현재 조건에도 값이 있고 추출 결과에도 값이 있는데 다른 경우. 반영하지 않고 `event_log(condition_conflict)`에 1건씩 남긴다 |
| `extractionFailed` | SES-02 응답에 항상 있는 boolean. Step A 호출이 실패했거나(예외·null) 결과를 못 받았으면 `true`. 이 경우에도 HTTP 200이고 칩·`refineText`는 저장돼 있다 |
| 트랜잭션 분리 | 외부 호출(LLM)을 트랜잭션 밖에서 하기 위해 SES-02를 "짧은 트랜잭션 1(칩·텍스트 저장) → 호출 → 짧은 트랜잭션 2(병합 결과 저장)"로 나눈 구조(4.3) |
| 프로필 | `user_profile` 한 행(사용자와 1:1, PK = FK). 지속적으로 기억하는 개인화 정보(체력·성향·음식·이동선호·관심사) |
| 프리필 | D-3 진입 시 폼 기본값으로 쓰는 `profile` + `lastSession`. 최초 방문이면 `profile`의 모든 필드가 null이고 `lastSession`이 null이다 |
| 계약 JSON | `docs/contracts/session.refine.json`, `user.profile.get.json`, `user.profile.put.json`, `user.prefill.json`(부록 A). ①이 MSW 목업에 그대로 쓴다. 테스트는 응답의 키 집합·값을 이 파일과 비교한다 |

---

## 2. API

공통: Base Path `/api/v1`, JSON UTF-8, 응답은 `ApiResultDto<T>` (`{success, data, error}`). 값이 없는 필드도 `null`로 내려준다(생략 금지). 검증 실패는 400 `INVALID_REQUEST`(422 사용 안 함). 컨트롤러는 엔티티를 반환하지 않는다. 시각 `OffsetDateTime`(ISO-8601 + 오프셋), 하루 중 시각 `HH:mm`. enum은 영문 상수이며 DB에는 `dbValue()`(한글)로 저장된다.

### 2.1 엔드포인트 요약

| API-ID | Method | Path | 인가 | 요청 | 성공 응답 | 에러 |
|---|---|---|---|---|---|---|
| SES-02 | POST | `/api/v1/sessions/extract` | 세션·본인 소유 (유효한 토큰 + `assertOwner`) | `ConditionExtractRequestDto` | **200** `ConditionExtractResponseDto` | 400 `INVALID_REQUEST`, 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `SESSION_NOT_FOUND` |
| USR-02 | GET | `/api/v1/users/{userId}/profile` | 세션·본인 소유 | path `userId`(String) | **200** `UserProfileResponseDto` | 401 `UNAUTHORIZED`, 403 `FORBIDDEN`, 404 `USER_NOT_FOUND` |
| USR-03 | PUT | `/api/v1/users/{userId}/profile` | 세션·본인 소유 | path `userId` + `UserProfileRequestDto` | **200** `UserProfileResponseDto` | 400 `INVALID_REQUEST`, 401, 403, 404 `USER_NOT_FOUND` |
| USR-04 | GET | `/api/v1/users/{userId}/prefill` | 세션·본인 소유 | path `userId`(String) | **200** `SessionPrefillResponseDto` | 401, 403, 404 `USER_NOT_FOUND` |

- 네 경로 모두 `PublicEndpoints`에 없으므로 `anyRequest().authenticated()`에 걸린다. 토큰 없음·만료·위조는 컨트롤러에 닿기 전에 401이다(auth 2.3).
- 사용자 식별은 `CurrentUserProvider`(JWT 구현)뿐이다. 요청에 `userId`가 있어도(SES-02 body) 읽지 않고, `X-User-Id` 헤더도 읽지 않는다. USR의 path `userId`는 **리소스 소유자 식별자**일 뿐이며 토큰 `sub`와 같아야 통과한다(`assertOwner`).
- SES-02는 쓰기 API지만 리소스를 만들지 않으므로 200이다(API 규약: 리소스를 만들지 않는 POST는 200). USR-03도 upsert이지만 200이다(API 설계서 USR-03).
- SES-02는 LLM 실패를 502로 내보내지 않는다. `LLM_CALL_FAILED`는 서비스 안에서 삼키고 `extractionFailed=true`로 알린다(2.5, 7.3 C5).

### 2.2 처리 순서 (에러 우선순위)

| API | 순서 |
|---|---|
| SES-02 | ① 토큰(401, 필터) → ② JSON 변환·`sessionId` 필수(400, 컨트롤러 경계) → ③ `quickAnswers` 코드 파싱(모르는 코드·null·공백 원소는 400 `INVALID_REQUEST`, 저장 없음) → ④ **tx1**: 세션 조회(404 `SESSION_NOT_FOUND`) → `assertOwner`(403) → 칩 반영 → `userText`가 비어 있지 않으면 `refineText` 저장 → 커밋, 현재 조건 스냅샷 확보 → ⑤ `userText`가 null·공백이면 여기서 200으로 종료(`ConditionExtraction` 호출 0회) → ⑥ 트랜잭션 밖에서 `ConditionExtraction.extract(userText, 스냅샷)` 1회. 예외(`RuntimeException`, `LLM_CALL_FAILED` 포함)나 `null` 반환이면 tx1 응답에 `extractionFailed=true`로 200 → ⑦ `ConditionMergePolicy.merge(스냅샷, 추출 결과)` → ⑧ **tx2**: 세션 재조회 → `applyExtracted(applied)` → 충돌마다 `event_log` 1행 → 200 |
| USR-02 | ① 토큰(401) → ② `app_user` 존재(404 `USER_NOT_FOUND`) → ③ `assertOwner(userId)`(403) → ④ 프로필 조회(행이 없으면 7필드 모두 null, 200) |
| USR-03 | ① 토큰(401) → ② body 형식·enum(400) → ③ `app_user` 존재(404) → ④ `assertOwner`(403) → ⑤ upsert → 200 |
| USR-04 | ① 토큰(401) → ② `app_user` 존재(404) → ③ `assertOwner`(403) → ④ 프로필 조회 → ⑤ 최근 세션 1건 조회 → 200 |

- 존재 확인(404)을 소유권(403)보다 먼저 한다(SES-03과 같은 순서, session 7.2 A8). 없는 `userId`는 403이 아니라 404다.
- 칩 코드 파싱(③)은 세션 조회(404)보다 먼저다. 모르는 칩 + 없는 세션이면 400이다.
- USR-03에서 body 형식 오류(②)가 존재(③)·소유권(④)보다 먼저다. 남의 `userId` + enum 오류 body는 400이다(정보 노출 없음).
- SES-02 ④의 404·403은 아무것도 저장하지 않는다. ③의 400도 아무것도 저장하지 않는다.

### 2.3 요청 DTO와 필드별 검증

**`ConditionExtractRequestDto`** (`session/dto`, record). CSD 8.1에서 v6·D3로 `userId`, `themeId`를 뺀 3필드.

| # | 필드 | 타입 | 필수 | 검증 규칙 (위반 시 400 `INVALID_REQUEST`) |
|---|---|---|---|---|
| 1 | sessionId | String | **Y** | `@NotBlank`. null·빈 문자열·공백만 → 400(메시지 `sessionId: ...`, 기존 `handleMethodArgumentNotValid`). 형식(UUID 여부)은 검사하지 않는다(없으면 404) |
| 2 | userText | String | N | 검증 없음(길이 상한 TBD, 7.4 #2). null·빈·공백만이면 "없음"으로 취급한다. 원문 그대로 저장·전달한다(strip 안 함) |
| 3 | quickAnswers | `List<String>` | N | 생략·null이면 빈 목록. 배열이 아닌 값(`{}` 객체 등)은 Jackson 변환 실패 → 400. 각 원소는 `QuickAnswer` 코드여야 한다. **모르는 코드, null 원소, 빈·공백 원소, 대소문자 다른 코드(`photo_focus`)는 400**. 중복 코드는 허용한다(멱등) |

- compact 생성자: `quickAnswers`가 null이면 빈 목록, 아니면 **방어적 복사 + 불변 목록**. 단 `List.copyOf`는 null 원소에서 `NullPointerException`을 던져 역직렬화 오류 경로가 불분명하므로 쓰지 않는다. null 원소를 허용하는 복사(`Collections.unmodifiableList(new ArrayList<>(...))` 등)를 쓰고, 원소 검증은 서비스의 코드 파싱(2.2 ③)이 400으로 처리한다.
- 요청의 `userId`, `themeId` 등 정의되지 않은 필드는 **무시**한다(session 2.3과 같은 방식, Boot 기본 Jackson 설정). body의 `userId`로 세션 소유자가 바뀌거나 접근이 허용되는 일은 없다.
- `toString()`을 재정의해 `userText` 값을 출력하지 않는다(개인 상황 정보, auth `AuthLoginRequestDto` 선례). 예: `ConditionExtractRequestDto[sessionId=..., userText=<N자>, quickAnswers=[...]]`.
- body가 없으면 400, 깨진 JSON 400, `Content-Type`이 JSON이 아니면 415 `UNSUPPORTED_MEDIA_TYPE`(기존 핸들러 동작).
- 컨트롤러 파라미터는 `@Valid @RequestBody`.

**`UserProfileRequestDto`** (`user/dto`, record). CSD 8.1 5필드 그대로. **모두 선택**이고 PUT은 **전체 교체**다(7.2 A17).

| # | 필드 | 타입 | 필수 | 검증 규칙 | DB 컬럼 |
|---|---|---|---|---|---|
| 1 | staminaLevel | StaminaLevel | N | `LIGHT` \| `NORMAL` \| `ACTIVE`. 그 밖의 값(`light`, `"가볍게"`, `SUPER`)은 400 | stamina_level |
| 2 | travelStyle | String | N | 콤마 구분 자유 텍스트. 검증·정규화 없음 | travel_style |
| 3 | foodPref | String | N | 자유 텍스트. 검증 없음 | food_pref |
| 4 | mobilityPref | TransportType | N | `PRIVATE_CAR` \| `PUBLIC_TRANSPORT`. **`GROUP_BUS`는 v6에서 삭제돼 400**(7.3 C8) | mobility_pref |
| 5 | interests | String | N | 콤마 구분 자유 텍스트(역사,문화,사진 등). 검증 없음 | interests |

- enum 형식 오류는 Jackson 역직렬화 실패 → `HttpMessageNotReadableException` → `GlobalExceptionHandler`가 400 `INVALID_REQUEST`(기본 메시지 "요청 값이 올바르지 않습니다.", 입력값을 되풀이하지 않음). enum은 대소문자를 구분한다.
- 필수 필드가 없으므로 `{}`도 200이며 5필드를 모두 null로 저장한다. body 자체가 없으면 400.
- 정의되지 않은 필드(`userId`, `createdAt`, `updatedAt` 등)는 무시한다. path가 아닌 body로 사용자를 정할 수 없다.
- 길이 상한·태그 어휘 검증은 넣지 않는다(7.4 #3).

**path `userId`, `sessionId` (GET/PUT):** 형식 검사 없음.

### 2.4 응답 DTO

모두 record, JSON 필드명 camelCase. 값이 없는 필드는 `null` 키로 존재한다.

**`ConditionExtractResponseDto`** (`session/dto`). SES-02 전용. **키 집합은 정확히 18개** = `SessionConditionResponseDto` 17개 + `extractionFailed`.

| 필드 | 타입 | 비고 |
|---|---|---|
| (17개) sessionId, themeId, region, purpose, companion, foodPref, date, durationType, departurePoint, departureLat, departureLng, availableTimeStart, availableTimeEnd, transport, maxWalkLevel, travelStyle, restLevel | `SessionConditionResponseDto`와 같음 | session 2.4. `HH:mm` 형식 유지 |
| extractionFailed | boolean | 항상 존재. 성공·호출 안 함이면 `false`, Step A 호출 실패면 `true` |

- 설계: 17개 필드를 복제하지 않고 `@JsonUnwrapped`로 `SessionConditionResponseDto`를 감싼다(예: `record ConditionExtractResponseDto(@JsonUnwrapped SessionConditionResponseDto condition, boolean extractionFailed)`). 직렬화 결과는 평면 18키여야 하며 중첩 키 `condition`이 없어야 한다. Jackson 3에서 record 컴포넌트의 `@JsonUnwrapped` 직렬화와 하위 `@JsonFormat("HH:mm")` 유지가 불확실하므로 **AC-L6이 확인**한다. 실패하면 17개 컴포넌트를 평면으로 선언하고 `static of(SessionConditionResponseDto, boolean)`로 만드는 방식으로 바꾼다(복제 비용을 감수, 이 경우에도 계약 키는 같다).
- `SessionConditionResponseDto`의 기존 17키와 `from(...)`은 **바꾸지 않는다**(SES-01·SES-03·orchestration이 쓴다).
- 충돌 목록·적용 목록은 응답에 넣지 않는다(YAGNI, 7.4 #12). `refineText`, `userId`, `createdAt`도 넣지 않는다.

**`UserProfileResponseDto`** (`user/dto`). CSD 8.1. 키 정확히 7개.

| 필드 | 타입 | 출처 |
|---|---|---|
| userId | String | `user_profile.user_id` |
| staminaLevel | StaminaLevel | `stamina_level` |
| travelStyle | String | `travel_style` |
| foodPref | String | `food_pref` |
| mobilityPref | TransportType | `mobility_pref` |
| interests | String | `interests` |
| updatedAt | OffsetDateTime | `updated_at` (ISO-8601 + 오프셋. 오프셋 표기는 `Z`/`+09:00` 모두 가능, 7.4 #6) |

- `static UserProfileResponseDto from(UserProfile)`: 서비스의 트랜잭션 안에서 호출한다. `userId`는 `profile.getUserId()`를 쓴다.
- `static UserProfileResponseDto empty()`: 7필드 **모두 null**(`userId` 포함). 프로필 행이 없을 때(USR-02) 그리고 프리필의 최초 방문 `profile`에 쓴다. 호출마다 새 인스턴스든 상수든 상관없다(불변 record).
- 함정: 새로 만든 `UserProfile`은 `@MapsId` 때문에 persist 전에는 `getUserId()`가 null이다. 서비스는 반드시 `saveAndFlush` 이후에 `from`을 호출한다. 단위 테스트는 mock이 돌려주는 엔티티의 `userId`를 `ReflectionTestUtils`로 채워야 한다.

**`SessionPrefillResponseDto`** (`session/dto`). CSD 8.1. 키 정확히 2개.

| 필드 | 타입 | 비고 |
|---|---|---|
| profile | UserProfileResponseDto | 행이 없으면 7필드 모두 null인 객체(null이 아님) |
| lastSession | SessionConditionResponseDto | 본인 소유 최신 세션 1건. 세션이 없으면 `null` |

**`RefineInputResult`** (`session/dto`, 내부 전달용 record, JSON으로 나가지 않음): `SessionConditionResponseDto response`, `ExtractedConditionDto currentCondition`. tx1이 서비스 오케스트레이터(`SessionRefineService`)에 돌려주는 값이다(4.2).

### 2.5 SES-02 동작 규칙

**칩 효과** (코드와 값은 7.6 매핑표가 기준이며 `QuickAnswer` enum 한 곳에만 있다):

- `travelStyle` 효과: 콤마 구분 태그 목록에 **중복 없이** 추가한다. 순서를 보존하고(기존 태그 뒤, 요청 순서대로), 구분자는 `,`(공백 없음). 태그 비교는 각 태그를 `strip()`한 값의 정확 일치다. 이미 같은 태그가 있으면 문자열을 건드리지 않는다. 기존 값이 비어 있으면 태그 하나로 시작한다.
- `restLevel` 효과: 해당 값으로 **설정**한다(이미 값이 있어도 덮어씀. 칩은 사용자의 명시적 선택이고 `restLevel`은 폼 값이 아니다).
- `foodPref` 효과: **폼 우선** 원칙에 따라 현재 값이 비어 있을 때만 채운다. 이미 값이 있으면 무시한다. 이 무시는 충돌이 아니므로 `event_log`를 남기지 않는다.
- `SKIP_TODAY`: 효과 없음. 빈 목록과 같다.
- 칩은 요청 목록의 순서대로 하나씩 적용한다. 같은 칩이 여러 번 와도 결과는 같다(멱등).

**자유 텍스트:**

- `userText`가 `isBlank()`가 아니면 `refine_text`에 **마지막 입력으로 덮어쓴다**(누적하지 않음, 7.2 A7). 비어 있으면 기존 `refine_text`를 건드리지 않는다.
- `userText`가 비어 있지 않을 때만 `ConditionExtraction.extract(userText, 현재 조건)`을 정확히 1회 호출한다. `alreadyInput`은 null이 아니며 **칩 반영 후** 현재 조건이다(non-null 필드는 LLM이 다시 추출하지 않는다는 포트 계약, ports 2.2). `interpretReplan`은 부르지 않는다.
- `user_profile`은 읽지 않는다·전달하지 않는다(7.3 C7).

**병합** (`ConditionMergePolicy.merge(현재 조건, 추출 결과)`, 순수 함수):

1. 8필드를 각각 독립적으로 본다.
2. 추출 값이 빈 값이면 아무것도 하지 않는다(적용도 충돌도 아님).
3. 현재 값이 빈 값이고 추출 값이 있으면 `applied`에 넣는다.
4. 둘 다 값이 있고 같으면 아무것도 하지 않는다. 다르면 `conflicts`에 넣는다.
5. 현재 값이 있으면 절대 `applied`에 넣지 않는다.

문자열 필드(`companion`, `foodPref`, `travelStyle`)는 `strip()`한 값으로 비교하고 `applied`에도 `strip()`한 값을 넣는다. enum 필드는 `equals`로 비교하며 충돌 값은 `name()`이다. `travelStyle`은 태그 단위로 병합하지 않고 문자열 전체를 비교한다(7.2 A2). 결과 목록은 컴포넌트 선언 순서(`region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`, `travelStyle`, `restLevel`)다.

**충돌 기록** (tx2 안에서, 충돌 1건 = `event_log` 1행):

- `EventLog.of(userId, sessionId, null, "condition_conflict", payload)` 기존 팩토리만 사용한다. `userId`는 세션 소유자(= 토큰 사용자)다.
- `payload`는 JSON 문자열 `{"sessionId": ..., "field": ..., "formValue": ..., "extractedValue": ...}` 정확히 4키. `field`는 `ExtractedConditionDto` 컴포넌트 이름, 값은 문자열(enum은 `name()`). **Jackson으로 직렬화**한다(문자열 이어붙이기 금지: 따옴표·개행이 값에 있어도 유효한 JSON).
- `formValue`는 "병합 시점의 세션 현재 값"이다(폼 값일 수도, 칩으로 채워진 값일 수도 있다).
- 호출마다 기록한다(같은 요청 재호출 시 행이 다시 쌓임, 중복 제거 안 함).
- `llm_call` 이벤트는 SES-02가 쓰지 않는다(③의 `EventLoggingLlmClient`가 자동 기록, 7.3 C7).

**실패 처리:**

- `ConditionExtraction.extract`가 `RuntimeException`(`BusinessException(LLM_CALL_FAILED)` 포함)을 던지거나 `null`을 돌려주면 실패다. tx1에서 저장한 칩·`refineText`는 남고, 응답은 tx1 시점의 세션 + `extractionFailed=true`, HTTP 200이다.
- 로그에는 `sessionId`와 예외 클래스 이름만 남긴다. `userText`, 예외 메시지(LLM 응답이 섞일 수 있음), 추출 값은 로그·응답에 넣지 않는다.
- tx2(DB 저장)가 실패하면 예외를 그대로 전파한다(500 `INTERNAL_ERROR`). `extractionFailed`로 바꾸지 않는다. tx1 반영분은 이미 커밋돼 있다(7.2 A11).

### 2.6 오류 응답 형식과 ErrorCode 확인

형식: `{ "success": false, "data": null, "error": { "code": "...", "message": "..." } }`. `message`는 `ErrorCode.defaultMessage()`(검증 실패만 `필드명: 기본 메시지`).

| ErrorCode | HTTP | 이 슬라이스에서의 용도 | `ErrorCode.java` |
|---|---|---|---|
| `INVALID_REQUEST` | 400 | `sessionId` 누락, 모르는 칩 코드, enum·형식 오류, body 없음 | 있음 |
| `UNAUTHORIZED` | 401 | 토큰 없음·만료·위조(필터) | 있음 |
| `FORBIDDEN` | 403 | 남의 세션(SES-02), 남의 `userId`(USR-02~04) | 있음 |
| `USER_NOT_FOUND` | 404 | path `userId`의 `app_user` 행 없음(USR-02~04) | 있음 |
| `SESSION_NOT_FOUND` | 404 | 세션 없음(SES-02) | 있음 |
| `LLM_CALL_FAILED` | 502 | 응답으로 나가지 않는다. 포트가 던지면 서비스가 삼키고 `extractionFailed=true`(2.5) | 있음 |

**결론: `ErrorCode` 추가 불필요.** 모르는 칩 코드는 `BusinessException(INVALID_REQUEST)`(기본 메시지)로 던진다. 입력 오류에 `IllegalArgumentException`을 쓰지 않는다(`GlobalExceptionHandler`가 500으로 처리). 메시지에 입력값을 되풀이하지 않는다.

---

## 3. ERD / 스키마

**변경 없음. 마이그레이션을 추가하지 않는다**(V20~V29 미사용). 실체는 `server/src/main/resources/db/migration/V1__init_schema_v6.sql`. 필요한 컬럼·FK·인덱스·트리거를 코드와 대조해 확인했다.

```
app_user (읽기만) ── 1 : 1 ── user_profile        (USR-02/03/04, PK = FK, ON DELETE CASCADE)
     │ 1 : N
session_condition (SES-02: 읽기·쓰기, USR-04: 최신 1건 읽기)
     │ 1 : N (event_log.session_id, ON DELETE SET NULL)
event_log (SES-02: 쓰기만, 충돌 1건 = 1행)

user_profile
  user_id        TEXT PRIMARY KEY REFERENCES app_user ON DELETE CASCADE
  stamina_level  TEXT CHECK ('가볍게','보통','적극적')
  travel_style, food_pref, interests  TEXT
  mobility_pref  TEXT CHECK ('자차','대중교통')        -- v6: '단체버스' 제거
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now()
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()   -- BEFORE UPDATE 트리거 trg_user_profile_updated_at

session_condition  (SES-02가 쓰는 컬럼)
  travel_style TEXT, rest_level TEXT CHECK ('보통','자주'), refine_text TEXT,
  food_pref/region/companion/duration_type/transport/max_walk_level  -- 빈 값일 때만 채움
  INDEX idx_session_condition_user_id(user_id)          -- USR-04 최신 1건 조회에 사용

event_log
  event_id    BIGINT IDENTITY PK
  user_id     TEXT FK app_user ON DELETE SET NULL       -- 세션 소유자
  session_id  TEXT FK session_condition ON DELETE SET NULL
  journey_id  UUID NULL                                 -- 이 슬라이스에서는 항상 NULL
  event_type  TEXT NOT NULL                             -- 'condition_conflict'
  payload     JSONB                                     -- {sessionId, field, formValue, extractedValue}
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
  INDEX idx_event_log_journey_id, idx_event_log_event_type
```

- `rest_level`: 코드 `RestLevel.BASIC`('보통') / `OFTEN`('자주'). 칩 `REST_OFTEN`은 `OFTEN`('자주')을 저장한다.
- `event_log.payload`는 엔티티가 `String` + `@JdbcTypeCode(SqlTypes.JSON)`로 매핑한다. `SchemaMappingTest.recordEntities`가 JSON 문자열이 jsonb **객체**로 저장됨을 확인했으므로(`payload->>'step'`) 서비스는 JSON 문자열만 넘기면 된다.
- 인덱스: `event_log(session_id)` 인덱스는 없다. 이 슬라이스는 쓰기만 하므로 추가하지 않는다. USR-04는 `idx_session_condition_user_id`로 사용자 세션을 좁힌 뒤 `created_at DESC`로 1건을 고른다. 파일럿 규모에서 충분하다(`(user_id, created_at DESC)` 복합 인덱스는 필요해지면 V20대에 추가).
- `user_profile.updated_at`은 DB 트리거와 Hibernate `@UpdateTimestamp`가 모두 설정한다. 값이 바뀌지 않는 UPDATE는 발생하지 않으므로 같은 값으로 다시 PUT하면 `updated_at`이 그대로일 수 있다(7.2 A20).
- `session_condition.available_time_start/end`는 엔티티가 `LocalTimeJdbcType`으로 매핑한다(전역 `jdbc.time_zone: UTC` 영향으로 시각이 밀리지 않게 하기 위함). SES-02·USR-04 응답이 이 값을 그대로 돌려줘야 한다(AC-C11, AC-K7).
- 스키마 변경이 없는 근거: `user_profile`·`event_log`·`session_condition`에 필요한 컬럼이 모두 V1에 있고 엔티티 매핑(`UserProfile`, `EventLog`, `SessionCondition`)이 맞다. 추가하는 것은 도메인 메서드와 Repository 메서드 1개뿐이다.

---

## 4. Repository 요구사항 · 클래스 구조

### 4.1 Repository (시그니처 초안)

- **신규 1개:** `SessionConditionRepository`에 `Optional<SessionCondition> findFirstByUser_UserIdOrderByCreatedAtDesc(String userId)` — USR-04의 최근 세션 1건. 기존 `findByUser_UserIdOrderByCreatedAtDesc`(목록)는 전체를 로딩하므로 쓰지 않는다. `created_at`이 같을 가능성은 마이크로초 단위라 무시한다(동률 처리 안 함, 테스트는 `created_at`을 명시적으로 벌려 놓는다).
- 기존 `JpaRepository` 메서드 사용:
  - `AppUserRepository.existsById(String)` — USR-02·04 존재 확인(엔티티 로딩 불필요). `AppUserRepository.findById(String)` — USR-03(새 프로필 생성에 `AppUser`가 필요).
  - `UserProfileRepository.findById(String userId)` — USR-02·04·03 조회. `UserProfileRepository.saveAndFlush(UserProfile)` — USR-03(반환값 사용. flush로 `updatedAt`이 응답 시점에 채워짐).
  - `SessionConditionRepository.findById(String)` — SES-02 tx1·tx2(기존 `getOwnedSession`).
  - `EventLogRepository.save(EventLog)` — 충돌 기록. **`record/**`는 수정하지 않는다.**
- 성능 요구: SES-02는 칩만이면 세션 PK 조회 1회(+변경 시 UPDATE 1회). `userText`가 있으면 tx1 + 호출 + tx2(세션 PK 조회 1회 + UPDATE 1회 + 충돌 수만큼 INSERT). USR-02는 존재 확인 1회 + PK 조회 1회, USR-03은 존재 1회 + 프로필 PK 조회 1회 + INSERT/UPDATE 1회, USR-04는 존재 1회 + 프로필 PK 1회 + 최신 세션 1회. 캐시 대상 아님. LAZY 연관(`user`, `theme`)은 식별자만 읽는다(session 4.3 규칙).

### 4.2 패키지·클래스 목록 (구현 코드 없음, 시그니처와 책임만)

`server/src/main/java/com/npjourney/` 아래. 소유: TODO-01 1장 `session/`, `user/` 모두 ②. **이름은 제안**이다(구현자가 바꾸면 이 문서의 해당 항목도 같이 고친다).

| 패키지 | 클래스 | 책임 · 시그니처 |
|---|---|---|
| `session/policy` (신규, **순수 Java**) | `ConditionMergePolicy` | `final` 클래스, 인스턴스 없음. `static ConditionMergeResult merge(ExtractedConditionDto current, ExtractedConditionDto extracted)` — 2.5 병합 규칙. `current`/`extracted`가 null이면 `ExtractedConditionDto.empty()`로 본다(예외 없음). 입력을 바꾸지 않는다 |
| | `ConditionMergeResult` | `record(ExtractedConditionDto applied, List<ConditionConflict> conflicts)`. compact 생성자: `applied` non-null 필수(`requireNonNull`), `conflicts`는 `List.copyOf`(불변) |
| | `ConditionConflict` | `record(String field, String formValue, String extractedValue)` |
| | `QuickAnswer` | `enum`: `PHOTO_FOCUS`, `QUIET_SCENERY`, `REST_OFTEN`, `LUNCH_KOREAN`, `SKIP_TODAY`. 코드 = 상수 이름. `static Optional<QuickAnswer> fromCode(String code)`(정확 일치·대소문자 구분·strip 안 함, null/공백/미지정은 empty), `Optional<String> travelStyleTag()`, `Optional<RestLevel> restLevel()`, `Optional<String> foodPref()`. **칩 의미는 이 enum 한 곳에만 있다**(7.6) |
| `session/dto` | `ConditionExtractRequestDto`, `ConditionExtractResponseDto`, `SessionPrefillResponseDto`, `RefineInputResult` | 2.3·2.4 표 |
| `session/entity` | `SessionCondition` (**메서드 추가**, 기존 `applyForm`·필드·`create` 불변) | 4.4 |
| `session/repository` | `SessionConditionRepository` (**메서드 1개 추가**) | 4.1 |
| `session/service` | `SessionRefineService` (**신규, 트랜잭션 없음**) | 주입: `SessionConditionService`, `ConditionExtraction`(포트 인터페이스). `ConditionExtractResponseDto extractAndSave(ConditionExtractRequestDto request)` — 아래 흐름 |
| | `SessionConditionService` (**메서드·주입 추가**, 기존 `saveForm`·`get`·`getOwnedSession` 시그니처 불변) | 추가 주입: `UserProfileRepository`, `EventLogRepository`. 클래스 기본 `@Transactional(readOnly = true)` 유지 |
| | | `@Transactional RefineInputResult applyRefineInput(String sessionId, List<QuickAnswer> quickAnswers, String userText)` — **tx1**. `getOwnedSession`(404 → 403) → `applyQuickAnswers` → `userText`가 비어 있지 않으면 `applyRefineText` → 현재 조건 스냅샷 + 응답 DTO 반환. 읽기 전용 아님 |
| | | `@Transactional SessionConditionResponseDto applyExtractionResult(String sessionId, ConditionMergeResult merge)` — **tx2**. `getOwnedSession`(재확인) → `applyExtracted(merge.applied())` → 충돌마다 `eventLogRepository.save(ConditionConflictEvents.of(...))` → 응답 DTO |
| | | `SessionPrefillResponseDto prefill(String userId)` — USR-04, 읽기 전용. `existsById`(404) → `assertOwner(userId)`(403) → 프로필 `map(from).orElseGet(empty)` → `findFirstByUser_UserIdOrderByCreatedAtDesc` `map(from).orElse(null)` |
| | `ConditionConflictEvents` | `final` 유틸. `static EventLog of(String userId, String sessionId, ConditionConflict conflict)` — 타입 `"condition_conflict"`(상수), payload 4키 JSON(Jackson 3 `JsonMapper` 정적 사용, 스레드 안전). `journeyId`는 null |
| `session/controller` | `SessionController` (**엔드포인트 추가**, 기존 매핑 불변) | `POST /api/v1/sessions/extract` → `ApiResultDto.ok(sessionRefineService.extractAndSave(request))`(200). 주입에 `SessionRefineService` 추가 |
| `user/dto` | `UserProfileRequestDto`, `UserProfileResponseDto` | 2.3·2.4 표 |
| `user/service` | `UserProfileService` | 주입: `AppUserRepository`, `UserProfileRepository`, `CurrentUserProvider`. 클래스 기본 `@Transactional(readOnly = true)` |
| | | `UserProfileResponseDto get(String userId)` — `existsById`(404) → `assertOwner(userId)`(403) → `findById.map(from).orElseGet(empty)` |
| | | `@Transactional UserProfileResponseDto upsert(String userId, UserProfileRequestDto request)` — `AppUser` 조회(404) → `assertOwner`(403) → 프로필 `findById`, 없으면 `UserProfile.create(user)` → 기존 도메인 메서드 `update(staminaLevel, travelStyle, foodPref, mobilityPref, interests)`(5필드 전체 교체) → `saveAndFlush` → `from` |
| `user/controller` | `UserController` (**엔드포인트 추가**, 기존 `POST /guest` 불변) | `GET /{userId}/profile`, `PUT /{userId}/profile`(`@Valid @RequestBody`), `GET /{userId}/prefill` → 모두 200. 주입에 `UserProfileService`, `SessionConditionService` 추가 |

**`SessionRefineService.extractAndSave` 흐름 (구현 코드 아님):**

1. `request.quickAnswers()`를 `QuickAnswer`로 파싱한다. 하나라도 `fromCode`가 empty면 `BusinessException(INVALID_REQUEST)`(기본 메시지)를 던진다. 아무것도 저장하지 않는다.
2. `sessionConditionService.applyRefineInput(sessionId, 칩, userText)` — tx1.
3. `userText`가 null·공백이면 `ConditionExtractResponseDto(tx1 응답, false)`로 종료한다. 이 경로에서 `ConditionExtraction`을 호출하지 않는다.
4. 트랜잭션 밖에서 `conditionExtraction.extract(userText, 스냅샷)`을 1회 호출한다. `RuntimeException`이면 `sessionId`와 예외 클래스 이름만 `warn` 로그에 남기고, `null`이어도 실패로 보아 `ConditionExtractResponseDto(tx1 응답, true)`로 종료한다.
5. `ConditionMergePolicy.merge(스냅샷, 추출 결과)`.
6. `sessionConditionService.applyExtractionResult(sessionId, 병합 결과)` — tx2. 응답은 `ConditionExtractResponseDto(tx2 응답, false)`.

- tx2는 병합 결과에 `applied`·`conflicts`가 모두 비어 있어도 호출한다(분기를 늘리지 않는다, 7.2 A12). tx2는 `getOwnedSession`으로 세션과 소유권을 다시 확인한다.
- 자기 호출(self-invocation)로 프록시를 우회하지 않도록 트랜잭션 메서드는 별도 빈(`SessionConditionService`)에 있다.

### 4.3 트랜잭션 경계

| 메서드 | 트랜잭션 | 이유 |
|---|---|---|
| `SessionRefineService.extractAndSave` | **없음** (클래스·메서드 모두 `@Transactional` 금지) | LLM 호출을 트랜잭션 밖에 둔다(TODO-01 DoD, API 규약 AI 2번). 호출 동안 DB 커넥션을 잡지 않는다(`open-in-view: false`) |
| `applyRefineInput` (tx1) | `@Transactional`(쓰기) | 세션 확인과 칩·`refineText` 저장을 하나로. 커밋 후 스냅샷이 확정된다 |
| `applyExtractionResult` (tx2) | `@Transactional`(쓰기) | 적용 값 반영과 `event_log` 기록을 하나로. 실패하면 둘 다 롤백, tx1 반영분은 남는다 |
| `prefill`, `UserProfileService.get` | 클래스 기본 readOnly | 변경 없음. DTO 변환을 트랜잭션 안에서 끝낸다 |
| `UserProfileService.upsert` | `@Transactional`(쓰기) | 사용자 확인과 insert/update를 하나로 |

- `ConditionExtraction.extract`가 호출되는 시점에는 `TransactionSynchronizationManager.isActualTransactionActive() == false`여야 한다(AC-H1).
- tx1이 커밋된 뒤에만 호출한다. 호출 시점에 별도 커넥션으로 읽으면 칩·`refine_text`가 이미 보인다(AC-H2).
- 비동기·다른 스레드를 쓰지 않는다. `CurrentUserProvider`는 요청 스레드에서만 호출한다(auth A13).

### 4.4 `SessionCondition` 도메인 메서드 설계 (setter 금지)

| 메서드 | 동작 |
|---|---|
| `void applyQuickAnswers(List<QuickAnswer> quickAnswers)` | 목록 순서대로 각 칩의 효과를 적용한다: `travelStyleTag`가 있으면 태그 목록에 없을 때만 `,`로 덧붙임(기존 값이 비어 있으면 태그로 시작), `restLevel`이 있으면 설정, `foodPref`가 있으면 현재 값이 비어 있을 때만 설정. 그 밖의 필드와 `refineText`는 건드리지 않는다. 인자는 non-null(호출자 보장) |
| `void applyExtracted(ExtractedConditionDto applied)` | Step A 8필드 각각에 대해 `applied` 값이 non-null이고 **엔티티의 현재 값이 비어 있을 때만** 채운다. 엔티티에서도 폼 값을 지키는 이중 방어다(병합 정책이 이미 걸러 줌). 8필드 밖은 건드리지 않는다 |
| `void applyRefineText(String userText)` | `userText`가 null이 아니고 `isBlank()`가 아니면 `refineText`를 그 원문으로 덮어쓴다. 아니면 변화 없음 |
| `ExtractedConditionDto toExtractedCondition()` | 엔티티의 8필드(`region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`, `travelStyle`, `restLevel`)를 그대로 `ExtractedConditionDto`로 내보낸다(null 포함) |

- 기존 `applyForm`은 바꾸지 않는다(`travelStyle`·`restLevel`·`refineText`를 건드리지 않는 session AC-G3 유지).
- `UserProfile`은 바꾸지 않는다(`create(user)`, `update(...)`가 이미 있다).
- `session.entity` → `pipeline.dto`(`ExtractedConditionDto`), `session.entity` → `session.policy`(`QuickAnswer`) 의존이 생긴다. `ExtractedConditionDto`는 일반 record(JPA 의존 없음)이고, 이미 `PipelineDependencyRulesTest`는 `pipeline`이 `session.entity`에 의존하는 것만 `CandidateSearch` 한 곳으로 제한한다. 반대 방향(`session` → `pipeline.dto`)은 규칙에 걸리지 않는다.

### 4.5 계층 규칙·의존

- 컨트롤러 → 서비스만 호출한다. 컨트롤러는 Repository·`CurrentUserProvider`·`ConditionExtraction`을 주입받지 않는다.
- 서비스만 `CurrentUserProvider`(인터페이스)를 쓴다. `JwtCurrentUserProvider`, `SecurityContextHolder`, `Jwt`를 직접 참조하지 않는다.
- `ConditionExtraction`을 주입받는 클래스는 `SessionRefineService` 하나다.
- `session/policy`는 `jakarta.persistence`, `org.springframework.*`, `*.entity.*`, `*.repository.*`, `common.embeddable` import 금지(ADR-0030). 허용 import는 `com.npjourney.pipeline.dto.ExtractedConditionDto`, `com.npjourney.common.enums.*`, JDK뿐이다.
- 의존 방향: `session.service` → `pipeline.port`·`pipeline.dto`, `record.entity`·`record.repository`(사용만), `user.repository`·`user.dto`. `user.controller` → `session.service`(USR-04가 CSD 9.1에서 `SessionConditionService.prefill`이라 `user` ↔ `session` 패키지 의존이 순환한다. CSD가 정한 구조라 받아들인다, 7.3 C10).
- 수정하지 않는 것: `journey/**`, `pipeline/**`(`orchestration`, `engine`, `port`, `dto`, `fake` 모두. 파일 수 `port` 8·`dto` 11 불변), `record/**`, `theme/**`, `place/**`, `auth/**`, `common/**`(`ErrorCode`, `SecurityConfig` 포함), `build.gradle`, `application*.yml`, `V1__*`, 기존 Handoff.
- 추가만 허용(기존 시그니처 불변): `SessionConditionService.getOwnedSession`, `SessionConditionResponseDto`(17키), `SessionCondition.applyForm`, `SessionController` 기존 매핑.

---

## 5. 보안 / 입력 검증

### 5.1 인증·인가

- **인증:** `Authorization: Bearer {accessToken}`(auth 슬라이스의 HS256 JWT). 네 엔드포인트 모두 `authenticated`이며 **보안 설정 변경이 필요 없다**: `PublicEndpoints`(`POST /users/guest`, `POST /auth/login`, `GET /themes`, `GET /themes/*`, `GET /places/*/*`, `GET /actuator/health*`, `POST /auth/signup`)에 `/sessions/extract`, `/users/*/profile`, `/users/*/prefill`이 없고 `SecurityConfig`는 `anyRequest().authenticated()`다. 게스트·회원 토큰 모두 허용한다.
- **사용자 식별:** `CurrentUserProvider`만. SES-02 body의 `userId`·`themeId`, 헤더 `X-User-Id`는 읽지 않는다.
- **인가:**
  - SES-02: 세션 소유자만(`assertOwner(session_condition.user_id)`). API 설계서는 "세션(게스트 허용)"이라고만 적었지만 이 API는 세션을 **수정**하므로 SES-03과 같은 소유권 검사가 필요하다(7.3 C4). 소유자가 다르거나 NULL이면 403.
  - USR-02~04: path `userId`가 토큰 `sub`와 같아야 한다(`assertOwner(userId)`). 다르면 403.
- **존재 노출:** 존재 확인(404)이 소유권(403)보다 먼저라서 `userId`·`sessionId`의 존재 여부를 구분할 수 있다. 둘 다 UUID라 추측이 어렵고 auth 5.1이 "남의 리소스는 404로 숨기지 않고 403"으로 정했다. 같은 정책을 유지한다.
- **승격 연속성:** 게스트가 AUTH-01로 회원이 되어도 `user_id`가 같으므로 승격 전에 만든 프로필·세션에 새 토큰으로 접근된다.

### 5.2 민감 정보

- `userText`(자유 서술, 개인 상황·위치 정보 포함 가능), 프로필 값, 충돌 값(`companion`, `foodPref` 등)은 개인 정보다. **로그에 남기지 않는다.** `ConditionExtractRequestDto.toString()`은 `userText`를 출력하지 않고, `log.info("{}", request)`·`log.*("{}", profile/dto)`를 금지한다. 허용되는 로그 값은 `sessionId`, `userId`, 예외 **클래스 이름**뿐이다.
- 예외 메시지(`ConditionExtraction` 구현이 LLM 응답·입력을 메시지에 넣을 수 있음)는 로그·응답에 출력하지 않는다. 응답 오류 메시지는 `ErrorCode.defaultMessage()`뿐이다.
- `event_log.payload`에는 폼 값과 LLM 추출 값이 들어간다(분석용 원천 데이터, F15). 접근은 서버 내부로 한정한다. 이 슬라이스는 읽는 API를 만들지 않는다.
- 응답에 토큰, 다른 사용자 정보, 스택트레이스, 예외 메시지가 없다.

### 5.3 입력 검증 경계

| 입력 | 경계 | 검증 |
|---|---|---|
| SES-02 `sessionId` | 컨트롤러 요청 DTO | Bean Validation `@NotBlank` → 400 |
| SES-02 `quickAnswers` | 서비스(`SessionRefineService`)의 코드 파싱 | `QuickAnswer.fromCode`로 화이트리스트 검증 → 400. 알려진 코드만 효과를 가진다 |
| SES-02 `userText` | 없음 | 길이·내용 검증 없음. **신뢰하지 않는 데이터**로 취급: DB에는 원문 저장, LLM에는 인자로 전달. 프롬프트 구성은 ③ 소관 |
| `ConditionExtraction` 반환값 | `ConditionMergePolicy` + `applyExtracted` | 타입이 있는 필드(enum)는 포트가 허용값 밖을 null로 만든다(ports 2.2). 문자열 3필드(`companion`, `foodPref`, `travelStyle`)는 길이·어휘 검증이 없으나 **비어 있는 항목에만** 채워진다(7.4 #4) |
| USR-03 enum | Jackson 역직렬화 | 허용값 밖 → 400 |
| USR-03 문자열 | 없음 | 길이·어휘 검증 없음(7.4 #3) |
| path `userId`, `sessionId` | 서비스 | 존재(404) + 소유권(403) |

- 서비스 계층은 검증된 DTO를 받는다고 가정하되, `quickAnswers` 파싱은 서비스 책임이다(DTO가 null 원소를 허용하기 때문).
- `IllegalArgumentException`·`NullPointerException`을 입력 오류에 쓰지 않는다.
- 세션 하이재킹·재생 공격: 토큰 만료 120분(auth). 이 슬라이스에서 새 위협 없음.
- 남는 위험: `userText` 길이 무제한 → 요청 크기·LLM 비용(7.4 #2), LLM 생성 문자열의 프롬프트 주입(7.4 #4), 동일 세션 동시 SES-02(7.4 #7).

---

## 6. 인수 조건 (사용자 여정)

ID는 QA가 테스트 이름에 붙인다. 별도 지시가 없으면 응답은 `ApiResultDto` 형식이고, 성공은 `success=true, error=null`, 실패는 `success=false, data=null, error{code, message}`(키 집합 정확히 일치, `auth/support/ApiJson.successData`·`error`·`errorWithDefaultMessage` 재사용). "유효 토큰"은 통합 테스트에서 USR-01(`POST /api/v1/users/guest`)로 받은 토큰이다. "필수"는 이 슬라이스의 합격에 반드시 필요한 조건이다.

### 6.0 테스트 구성

| 계층 | 도구 | 대상 |
|---|---|---|
| 단위 | JUnit5, Mockito, `OutputCaptureExtension` | `ConditionMergePolicy`, `QuickAnswer`, `SessionCondition`(새 메서드 4개), `ConditionConflictEvents`, `SessionRefineService`(`SessionConditionService`·`ConditionExtraction` mock), `SessionConditionService`(Repository 4개 + `EventLogRepository` + `CurrentUserProvider` mock: tx1·tx2·prefill), `UserProfileService`(Repository 2개 + `CurrentUserProvider` mock), `ConditionExtractRequestDto`, `ConditionExtractResponseDto`·`UserProfileResponseDto`·`SessionPrefillResponseDto`의 JSON 직렬화(`JsonMapper`) |
| 웹 슬라이스 | `@WebMvcTest(SessionController.class)` + `@Import({SecurityConfig.class, GlobalExceptionHandler.class})` + `@MockitoBean SessionConditionService`, `@MockitoBean SessionRefineService`, `@MockitoBean CurrentUserProvider`; `@WebMvcTest(UserController.class)` + 같은 `@Import` + `@MockitoBean UserService`, `UserProfileService`, `SessionConditionService`, `CurrentUserProvider` | 상태 코드, 래퍼·키 집합, 400(`sessionId` 누락, 형식, enum, body 없음), 401(실제 `SecurityConfig`), 서비스 예외 → 403·404 변환, 401일 때 서비스 mock 무상호작용. 토큰은 `JwtTestSupport.validToken(...)` |
| 통합 | `@SpringBootTest` + `@AutoConfigureMockMvc` + `@Import(TestcontainersConfiguration.class)` + `@ActiveProfiles("fake")`(PostgreSQL 16, 실제 Flyway·SecurityConfig) | USR-01 토큰으로 전체 흐름, DB 행 확인, 소유권 403, 계약 JSON 비교, 트랜잭션 경계, `event_log` 행 |
| 구조 | 소스 텍스트 스캔(`PipelineDependencyRulesTest`와 같은 방식), 리플렉션 | `session/policy` 의존 경계, setter 부재, `@Transactional` 위치, 시그니처 불변 |

- **통합 지원 클래스:** `SessionIntegrationTestSupport`(public abstract, `@ActiveProfiles("fake")` 이미 있음)를 상속하는 새 추상 클래스 `ConditionIntegrationTestSupport`(`session/integration/`)를 둔다. 여기에 `@MockitoBean ConditionExtraction conditionExtraction`을 선언한다. SES-02·USR 통합 테스트가 모두 이 클래스를 상속하면 Spring 컨텍스트가 하나만 더 생긴다. 기존 `SessionIntegrationTestSupport`는 수정하지 않는다. 필요한 보조 메서드(프로필 직접 insert, `created_at` 보정, 세션 행 전체 스냅샷)는 새 클래스에 추가한다.
- **`ConditionExtraction` 호출 횟수 검증은 mock으로 한다. Fake를 쓰지 않는다.** `@MockitoBean`은 컨텍스트의 `FakeConditionExtraction`을 mock으로 대체하며 테스트마다 초기화된다. mock의 기본 반환값은 `null`이고 이는 **실패 경로**(`extractionFailed=true`)이므로, 성공 시나리오는 반드시 `given(conditionExtraction.extract(any(), any())).willReturn(...)`을 지정한다. 호출 0회는 `verifyNoInteractions(conditionExtraction)`, 정확히 1회는 `verify(conditionExtraction, times(1)).extract(...)`, `alreadyInput`은 `ArgumentCaptor<ExtractedConditionDto>`로 확인한다. (`@MockitoSpyBean`으로 Fake를 감싸는 방법도 같은 검증이 가능하나 기본이 empty() 반환이라 실패 경로가 가려지므로 `@MockitoBean`을 권장한다.)
- **트랜잭션 밖 호출 확인:** 통합 테스트에서 `extract` stub의 `Answer` 안에서 `TransactionSynchronizationManager.isActualTransactionActive()`와 `isSynchronizationActive()`를 캡처해 호출 후 단언한다(MockMvc는 요청 스레드와 테스트 스레드가 같으므로 `ThreadLocal`이 보인다). **통합 테스트 메서드에 `@Transactional`을 붙이지 않는다**(붙이면 테스트 트랜잭션이 활성이라 이 확인이 무의미해진다). 같은 `Answer` 안에서 `JdbcTemplate`으로 `session_condition`을 읽어 tx1 커밋을 확인한다(AC-H2).
- **tx2 실패 주입(선택):** `ConditionIntegrationTestSupport`에 `@MockitoSpyBean EventLogRepository`를 추가하고 `doThrow(...).when(spy).save(any())`로 tx2를 실패시킨다(AC-H6). 리포지토리 프록시 spy가 동작하지 않으면 AC-H5(단위)로 대체한다.
- 테스트 격리: `@Transactional` 롤백에 의존하지 않고 테스트마다 USR-01로 새 사용자를 만든다. DB 확인은 `JdbcTemplate`으로 `session_id`·`user_id` 조건을 걸어 조회한다. 세션 선행 데이터는 SES-02 테스트에서는 `JdbcTemplate` insert(`insertSession`을 확장한 컬럼 지정 버전)로 만들어 SES-01 결함이 번지지 않게 한다. 왕복 일치(AC-C11, AC-K7)만 SES-01을 거친다.
- **기존 테스트 파일의 부수 수정(테스트 소스만, 추가만):** ① `session/controller/SessionControllerWebMvcTest`에 `@MockitoBean SessionRefineService`(생성자 의존이 늘어 컨텍스트가 뜨지 않음). ② `auth/controller/AuthControllersWebMvcTest`에 `@MockitoBean UserProfileService`, `@MockitoBean SessionConditionService`(`UserController` 의존 증가). ③ `session/service/SessionConditionServiceTest`에 `@Mock UserProfileRepository`, `@Mock EventLogRepository`(생성자 주입이 null이어도 기존 테스트는 통과하지만 명시한다). ④ `SessionConditionApplyFormTest`의 setter 부재 검사(AC-G5)는 새 public 메서드가 `set`으로 시작하지 않으므로 그대로 통과해야 한다. 이 수정은 8.2 #2.
- 커버리지: `jacocoTestCoverageVerification`은 전체 합계 LINE·BRANCH 80%다(제외: `**/dto/**`, `**/common/config/**`, `**/pipeline/fake/**`, `*Application`). 이 슬라이스의 대상 패키지는 **`session/policy`, `session/service`, `session/controller`, `session/entity`, `user/service`, `user/controller`** 이다(dto 제외). 분기를 덮을 단위 테스트 항목:
  - `ConditionMergePolicy`: 8필드 × {현재 비어 있음 / 같음 / 다름}, 추출 null / 공백 문자열, 현재 공백 문자열, 인자 null 2종, 충돌 순서
  - `QuickAnswer`: `fromCode` 알려진 5개 / 미지정 / null / 공백 / 대소문자, 칩별 `Optional` 3종
  - `SessionCondition`: `applyQuickAnswers`(태그 비어 있음 / 새 태그 / 중복 태그 / 공백 낀 기존 태그 / `restLevel` / `foodPref` 비어 있음·있음 / `SKIP_TODAY` / 빈 목록), `applyExtracted` 8필드 각각 {채움 / 엔티티에 값 있어 무시 / applied null / 엔티티가 공백 문자열}, `applyRefineText`(null / 공백 / 값 / 연속 두 번), `toExtractedCondition`
  - `SessionRefineService`: 모르는 칩 / `userText` null·빈·공백 / 성공 / `RuntimeException` / `BusinessException(LLM_CALL_FAILED)` / `null` 반환 / tx2 예외 전파
  - `SessionConditionService`: tx1(세션 없음 / 남의 세션 / 칩만 / 칩 + 텍스트 / 텍스트 공백), tx2(충돌 0·1·2건), `prefill`(사용자 없음 / 남의 userId / 프로필 없음·있음 / 세션 없음·있음)
  - `UserProfileService`: `get`(사용자 없음 / 남의 userId / 프로필 없음·있음), `upsert`(신규 / 갱신 / 사용자 없음 / 남의 userId)
  - `ConditionConflictEvents`: 4키, 특수문자 이스케이프
  - 컨트롤러: 매핑·상태 코드 200, 서비스 호출 인자 전달, 예외 변환
- 계약 JSON은 S1 직후 오케스트레이터가 부록 A 내용으로 `docs/contracts/`에 저장한다. 테스트는 `ApiJson.contract("session.refine.json")` 등으로 읽는다(작업 디렉터리 `server/`). 계약의 보조 응답 키 이름(`200ExtractionFailed`, `200NoProfile`, `200FirstVisit`)은 부록 A 머리말에 있다.

### 6.1 인수 조건 목록

**A. 개발자로서, 나는 보완 입력이 폼 값을 절대 덮어쓰지 않길 원한다. (ConditionMergePolicy 단위) 그 이유는 D-3 폼 값이 1차 입력원이기 때문이다.**

- AC-A1 (정상, 필수) Given `current = empty()`이고 `extracted`에 8필드가 모두 값이 있다, When `merge`, Then `applied`가 `extracted`와 같고(문자열은 `strip` 후) `conflicts`가 빈 목록이다.
- AC-A2 (폼 값 불변, 필수) Given `current.foodPref="한식"`, `extracted.foodPref="중식"`(나머지 null), When `merge`, Then `applied`가 `empty()`와 같고(폼 값이 있으므로 절대 applied에 없음) `conflicts == [("foodPref","한식","중식")]`.
- AC-A3 (같은 값, 필수) Given `current.region=NAEJANGSAN`과 `extracted.region=NAEJANGSAN`, When `merge`, Then `applied.region==null`이고 `conflicts`는 비어 있다. 문자열도 `strip` 후 같으면(`"한식"` vs `" 한식 "`) 충돌이 아니다.
- AC-A4 (필드 독립) Given `companion`은 현재 비어 있고 추출 값 있음, `durationType`은 현재 값 있고 추출 값이 다름, `transport`는 현재 값 있고 추출 null, When `merge`, Then `applied`는 `companion`만, `conflicts`는 `durationType`만이다.
- AC-A5 (공백 문자열, 필수) Given `current.companion`이 `""` 또는 `"   "`, When `extracted.companion="부모님"`으로 `merge`, Then 비어 있는 것으로 보아 `applied.companion="부모님"`이다. Given `extracted.companion`이 `""`·`"  "`, Then 값이 없는 것으로 보아 `applied`에 넣지 않고 충돌도 아니다(현재 값이 있어도).
- AC-A6 (enum 필드) Given enum 5필드(`region`, `durationType`, `transport`, `maxWalkLevel`, `restLevel`) 각각(파라미터 테스트), When 현재 비어 있고 추출 값 있음, Then `applied`; 다름, Then 충돌이고 `formValue`·`extractedValue`가 `name()` 문자열(예: `"NORMAL"`, `"HARD"`)이다.
- AC-A7 (field 이름) Then 충돌의 `field`는 항상 `ExtractedConditionDto` 레코드 컴포넌트 이름과 같다. 8필드를 모두 충돌시키면 `field` 집합이 리플렉션으로 읽은 컴포넌트 이름 집합과 정확히 같다.
- AC-A8 (순서) 충돌이 여럿이면 `region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`, `travelStyle`, `restLevel` 선언 순서로 나온다.
- AC-A9 (null 인자) `merge(null, extracted)`는 `merge(empty(), extracted)`와 같고, `merge(current, null)`은 `applied==empty()`·충돌 없음이다. 둘 다 null이어도 예외 없이 빈 결과다.
- AC-A10 (불변·결정론) `conflicts`에 `add`하면 `UnsupportedOperationException`이다. 입력 DTO는 변하지 않는다. 같은 입력을 두 번 넣으면 `equals`인 결과가 나온다. `ConditionMergeResult`의 `applied`가 null이면 `NullPointerException`이다.
- AC-A11 (travelStyle은 문자열 전체 비교, 회귀 고정) Given `current.travelStyle="사진 위주"`, `extracted.travelStyle="사진 위주,야경"`, When `merge`, Then 충돌이다(태그 단위로 합치지 않는다).

**B. 개발자로서, 나는 칩 의미를 한 곳에서 관리하고 `SessionCondition`을 도메인 메서드로만 바꾸길 원한다. (QuickAnswer, applyQuickAnswers, applyExtracted, applyRefineText, toExtractedCondition)**

- AC-B1 (필수) `QuickAnswer.fromCode`: `"PHOTO_FOCUS"`, `"QUIET_SCENERY"`, `"REST_OFTEN"`, `"LUNCH_KOREAN"`, `"SKIP_TODAY"`는 해당 상수, `"UNKNOWN"`, `"photo_focus"`, `" PHOTO_FOCUS"`, `""`, `"   "`, `null`은 `Optional.empty()`.
- AC-B2 (매핑표 고정) 칩별 효과가 7.6 표와 값까지 같다: `PHOTO_FOCUS`→태그 `"사진 위주"`, `QUIET_SCENERY`→태그 `"경치는 한적"`, `REST_OFTEN`→`RestLevel.OFTEN`, `LUNCH_KOREAN`→`foodPref "한식"`, `SKIP_TODAY`→효과 없음. 각 칩은 정해진 효과 한 가지만 가진다.
- AC-B3 (태그 추가) Given `travelStyle==null`, When `applyQuickAnswers([PHOTO_FOCUS])`, Then `"사진 위주"`. `[PHOTO_FOCUS, QUIET_SCENERY]`이면 `"사진 위주,경치는 한적"`(요청 순서, 쉼표 구분·공백 없음).
- AC-B4 (칩 중복 태그, 필수) Given 기존 `travelStyle="사진 위주"`, When `[PHOTO_FOCUS]` 또는 `[PHOTO_FOCUS, PHOTO_FOCUS]`, Then `"사진 위주"` 그대로. 기존 `"경치는 한적"` + `[PHOTO_FOCUS]`이면 `"경치는 한적,사진 위주"`. 기존 `" 사진 위주 , 야경 "`(공백 낀 태그) + `[PHOTO_FOCUS]`이면 이미 태그가 있는 것으로 보고 문자열이 **변하지 않는다**. 기존이 `""`·`"  "`이면 태그로 시작한다.
- AC-B5 (restLevel) `[REST_OFTEN]`이면 `restLevel==OFTEN`. 기존 `BASIC`이어도 `OFTEN`으로 바뀐다.
- AC-B6 (foodPref 비덮어쓰기, 필수) Given `foodPref==null` 또는 `"  "`, When `[LUNCH_KOREAN]`, Then `"한식"`. Given `foodPref=="중식"`, Then `"중식"` 그대로.
- AC-B7 (SKIP_TODAY·빈 목록) `[SKIP_TODAY]`와 `[]`는 어떤 필드도 바꾸지 않는다(8필드 + `refineText` 모두 호출 전과 같음).
- AC-B8 (범위) `applyQuickAnswers`는 `travelStyle`, `restLevel`, `foodPref` 밖의 필드(폼 필드, `departure`, `theme`, `date`, `refineText` 등)를 바꾸지 않는다.
- AC-B9 (applyExtracted, 필수) 8필드 각각에서: 엔티티 값이 비어 있고 `applied` 값이 non-null이면 채운다. 엔티티에 값이 있으면(`applied`가 달라도) 바뀌지 않는다(이중 방어). `applied` 필드가 null이면 건드리지 않는다. 엔티티의 문자열이 공백만이면 비어 있는 것으로 보아 채운다. 8필드 밖(`purpose`, `date`, `departure`, 시각, `theme`, `refineText`)은 바뀌지 않는다.
- AC-B10 (applyRefineText) `"  가나다 "`면 `refineText`가 원문 그대로 `"  가나다 "`. `null`·`""`·`"   "`면 기존 값 유지. 연속 두 번 호출하면 마지막 값(누적 안 함).
- AC-B11 (toExtractedCondition) 8필드 값이 엔티티 값과 같다(null 포함). 새 엔티티(`create`만)는 `ExtractedConditionDto.empty()`와 `equals`. `applyForm` 뒤에는 폼 6필드 값이, `applyQuickAnswers` 뒤에는 칩 반영 값이 들어 있다.
- AC-B12 (구조·회귀) `SessionCondition`에 `set`으로 시작하는 public 메서드가 없다(session AC-G5 유지). `applyForm`은 여전히 `travelStyle`·`restLevel`·`refineText`를 건드리지 않는다(session AC-G3 유지). 새 public 메서드는 `applyQuickAnswers`, `applyExtracted`, `applyRefineText`, `toExtractedCondition` 네 개다.

**C. 사용자로서, 나는 D-4에서 칩과 자유 텍스트로 조건을 보완하길 원한다. (SES-02) 그 이유는 폼에 없던 이번 여행의 취향이 일정에 반영되기 위해서다.**

- AC-C1 (정상, 칩만, 필수) Given 폼 값이 있는 본인 세션(foodPref `"한식"` 등)과 토큰, When `POST /api/v1/sessions/extract` body `{sessionId, quickAnswers:["PHOTO_FOCUS","REST_OFTEN"]}`, Then 200, `data` 키 집합이 정확히 18개(17 + `extractionFailed`), `extractionFailed==false`, `travelStyle=="사진 위주"`, `restLevel=="OFTEN"`, 나머지 15개 값은 호출 전 세션과 같다. DB는 `travel_style='사진 위주'`, `rest_level='자주'`. `ConditionExtraction` 호출 0회.
- AC-C2 (정상, 칩 + 텍스트, 필수) Given `region`만 있는 세션, 칩 `[PHOTO_FOCUS]`, `userText`, `extract` stub이 `(companion="부모님", transport=PRIVATE_CAR, restLevel=OFTEN)`를 반환, When 호출, Then 200, `extractionFailed==false`, 응답과 DB에 `companion="부모님"`, `transport=PRIVATE_CAR`, `restLevel=OFTEN`, `travelStyle="사진 위주"`, `region` 그대로. `event_log` 0행.
- AC-C3 (폼 값 DB 불변, 필수) Given 폼 값이 모두 있는 세션(SES-01 계약 body)과 `extract` stub이 폼 6필드(`region`, `companion`, `durationType`, `transport`, `maxWalkLevel`, `foodPref`) 모두 다른 값 + `travelStyle`, `restLevel` 값을 반환, When 호출, Then 응답의 폼 6필드는 호출 전과 같고, `travelStyle`·`restLevel`만 stub 값으로 채워진다. DB 행을 호출 전후 비교하면 **변경된 컬럼은 `travel_style`, `rest_level`, `refine_text`뿐**이다(그 밖의 컬럼 값 동일).
- AC-C4 (엣지, 입력 없음) `{sessionId}`만 보낸 요청 → 200, 응답이 SES-03 응답과 같고(+`extractionFailed=false`), DB 행 불변, `ConditionExtraction` 0회, `event_log` 0행.
- AC-C5 (엣지) `quickAnswers`를 생략·`null`·`[]`로 보내도 같은 결과다. `userText`를 생략·`null`로 보내도 같다.
- AC-C6 (엣지, 알 수 없는 필드) body에 `"userId":"<다른 사용자>"`, `"themeId":999`를 함께 보내면 200이고 무시된다. 세션 소유자와 `theme_id`는 변하지 않는다.
- AC-C7 (엣지, SKIP_TODAY) `["SKIP_TODAY"]`만 → 200, DB 불변, 호출 0회.
- AC-C8 (누적 호출) 같은 세션에 SES-02를 두 번(첫 `[PHOTO_FOCUS]`+`userText "A"`, 둘째 `[QUIET_SCENERY]`+`userText` 없음) 호출하면 `travel_style=="사진 위주,경치는 한적"`, `refine_text=="A"`(둘째가 텍스트 없으므로 유지). 둘째에 `userText "B"`를 주면 `refine_text=="B"`(덮어씀).
- AC-C9 (foodPref 칩이 폼 값을 덮어쓰지 않음, 필수) Given 세션 `foodPref="중식"`, When `[LUNCH_KOREAN]`, Then 응답·DB `food_pref=="중식"`이고 `event_log` 0행(칩은 충돌 로그 대상이 아님). Given `foodPref` 비어 있음, Then `"한식"`.
- AC-C10 (칩 중복 태그, 통합) Given DB에 `travel_style='사진 위주'`인 세션, When `[PHOTO_FOCUS, PHOTO_FOCUS]`, Then `travel_style` 그대로 `'사진 위주'`.
- AC-C11 (LocalTime 일치, 필수) Given SES-01로 `availableTimeStart:"08:00"`, `availableTimeEnd:"18:00"`을 저장한 세션, When SES-02(칩만 / 칩 + 텍스트 성공), Then 응답의 두 값이 `"08:00"`, `"18:00"`이고 DB(`to_char(available_time_start,'HH24:MI')`)와 같으며 호출 전후로 DB 시각·`departure_lat/lng`가 변하지 않는다.
- AC-C12 (refine_text 저장) `userText "  가나다 "` → DB `refine_text`가 원문 그대로(`"  가나다 "`). 응답에 `refineText` 키는 없다.

**D. 사용자로서, 나는 자유 텍스트를 썼을 때만 AI가 호출되길 원한다. (ConditionExtraction 호출 규칙) 그 이유는 불필요한 LLM 비용·지연을 막기 위해서다.**

- AC-D1 (호출 0회, 필수) `userText`를 생략·`null`·`""`·`"   "`·`"\n\t"`로 보내면(칩이 있든 없든) `verifyNoInteractions(conditionExtraction)`이다(파라미터 테스트, mock 사용).
- AC-D2 (호출 1회, 필수) `userText`가 비어 있지 않으면 `extract`가 정확히 1회 호출되고, 첫 인자는 `userText` 원문(strip 안 함), `interpretReplan`은 호출되지 않는다.
- AC-D3 (alreadyInput = 칩 반영 후 현재 조건, 필수) Given 세션 `{region:NAEJANGSAN, companion:"부모님", foodPref:"한식"}`와 칩 `[PHOTO_FOCUS, REST_OFTEN]`, When 호출, Then `ArgumentCaptor`로 잡은 `alreadyInput`은 non-null이고 `travelStyle=="사진 위주"`, `restLevel==OFTEN`, 폼 값 그대로, 값 없는 필드(`durationType`, `transport`, `maxWalkLevel`)는 null이다. 빈 세션 + 칩 없음이면 `alreadyInput.equals(empty())`.
- AC-D4 (엣지) `[SKIP_TODAY]` 또는 `[]` + `userText`이면 `alreadyInput`은 폼 값 그대로다.
- AC-D5 (서비스 단위, 순서) `SessionRefineService`는 `applyRefineInput` → `extract` → `applyExtractionResult` 순서로 각 1회 호출한다(`InOrder`). `userText`가 없으면 `applyRefineInput`만 호출한다.
- AC-D6 (엣지) `extract`가 `ExtractedConditionDto.empty()`를 반환 → 200, `extractionFailed==false`, 충돌·적용 없음, DB 변화는 tx1 반영분뿐, `event_log` 0행.

**E. 사용자로서, 나는 AI가 실패해도 내가 고른 칩이 사라지지 않길 원한다. (LLM 실패) 그 이유는 보완 입력은 선택 사항이고 일정 생성을 막으면 안 되기 때문이다.**

- AC-E1 (예외, 필수) Given `extract`가 `BusinessException(LLM_CALL_FAILED)`를 던진다, When 칩 `[PHOTO_FOCUS]` + `userText`로 호출, Then **200**, `success==true`, `error==null`, `extractionFailed==true`, 응답 `travelStyle=="사진 위주"`, DB에 `travel_style`과 `refine_text`가 저장돼 있다. `event_log` 0행.
- AC-E2 (임의 예외, 필수) `IllegalStateException`·타임아웃성 `RuntimeException`도 AC-E1과 같다.
- AC-E3 (null 반환, 필수) `extract`가 `null`을 반환해도(mock 기본값) AC-E1과 같다.
- AC-E4 (노출 금지) 실패 응답 본문에 예외 메시지, 스택트레이스, `userText`가 없다.
- AC-E5 (무상태) 실패 직후 같은 요청을 다시 보내고 이번엔 정상 결과를 주면 `extractionFailed==false`이고 값이 반영된다.
- AC-E6 (서비스 단위) 실패 경로에서 `applyExtractionResult`는 호출되지 않고, 반환값은 tx1 응답의 17필드 + `extractionFailed==true`다. 로그(`OutputCaptureExtension`)에 `userText`, 예외 메시지, 추출 값이 없고 `sessionId`와 예외 클래스 이름만 있다.

**F. 운영자로서, 나는 폼 값과 AI 추출 값이 어긋난 사례가 기록되길 원한다. (condition_conflict) 그 이유는 개인화·추출 품질을 분석하기 위해서다.**

- AC-F1 (충돌 1건, 필수) Given 세션 `foodPref="한식"`, `extract`가 `foodPref="중식"` 반환, When 호출, Then `event_log`에서 `session_id` 조건으로 `event_type='condition_conflict'`가 정확히 **1행**, `user_id`는 토큰 사용자, `journey_id`는 NULL, `payload`의 키가 정확히 4개(`sessionId`, `field`, `formValue`, `extractedValue`)이고 값이 `(세션 ID, "foodPref", "한식", "중식")`이다. 응답·DB의 `foodPref`는 `"한식"`.
- AC-F2 (enum 충돌) `maxWalkLevel` NORMAL(현재) vs HARD(추출)면 `field=="maxWalkLevel"`, `formValue=="NORMAL"`, `extractedValue=="HARD"`.
- AC-F3 (충돌 N건, 필수) 충돌이 2개면 정확히 2행(필드마다 1행), 6개(폼 6필드 모두 다름, AC-C3)면 6행이다. `event_id` 순서가 컴포넌트 선언 순서와 같다.
- AC-F4 (충돌 없음, 필수) 같은 값, 비어 있는 곳 채움, 추출 결과 없음(`empty()`), 칩만, 텍스트 없음, LLM 실패 — 모두 해당 세션의 `condition_conflict` 행이 0이다.
- AC-F5 (혼합) 충돌 필드와 채움 필드가 섞이면 채움 필드만 반영되고 충돌 필드는 폼 값을 유지하며 행 수는 충돌 수와 같다.
- AC-F6 (JSON 이스케이프) 충돌 값에 `"`, `\`, 개행, 한글, 이모지가 있어도 `payload`가 유효한 JSON이고 `payload->>'formValue'`·`extractedValue`가 원문과 같다(`ConditionConflictEvents` 단위 + 통합 1건).
- AC-F7 (칩 값과의 충돌) 칩이 채운 `travelStyle="사진 위주"`와 다른 `travelStyle="야경"`이 추출되면 충돌 1행(`formValue=="사진 위주"`). 칩 `foodPref`가 무시된 경우(AC-C9)에는 행이 생기지 않는다.
- AC-F8 (재호출) 같은 요청을 다시 보내면 충돌 행이 다시 1행 쌓인다(중복 제거 안 함, 회귀 고정).
- AC-F9 (소유자·범위) `event_log.user_id`는 세션 소유자이고 `llm_call` 이벤트는 SES-02가 쓰지 않는다(해당 세션의 `event_type='llm_call'` 행 0).
- AC-F10 (단위, 서비스) tx2에서 충돌 N건이면 `eventLogRepository.save`가 정확히 N회 호출되고 인자 엔티티의 `eventType`이 `"condition_conflict"`다. 충돌 0건이면 호출되지 않는다. `applyExtracted`는 `applied`로 정확히 1회 호출된다.

**G. 사용자로서, 나는 남의 세션을 바꿀 수 없고 잘못된 요청은 400으로 알려지길 원한다. (SES-02 오류·보안)**

- AC-G1 (토큰 없음, 필수) 토큰 없이 `POST /sessions/extract` → 401 `UNAUTHORIZED`, `WWW-Authenticate: Bearer`. 유효한 body여도 DB 불변·`ConditionExtraction` 0회. 만료·위조 토큰(`JwtTestSupport.expiredAndInvalidTokens()`)도 401. `X-User-Id` 헤더만으로는 401(사칭 방지).
- AC-G2 (남의 세션, 필수) 사용자 B의 토큰 + A의 `sessionId`(칩·`userText` 있음) → 403 `FORBIDDEN`, 메시지 "접근 권한이 없습니다.", `data==null`(A의 조건 값이 본문에 없음). A의 세션 `travel_style`·`refine_text`가 바뀌지 않고 `ConditionExtraction` 0회. A 토큰으로는 200.
- AC-G3 (없는 세션, 필수) 존재하지 않는 `sessionId` → 404 `SESSION_NOT_FOUND`, `ConditionExtraction` 0회, `event_log` 증가 없음.
- AC-G4 (sessionId 누락, 필수) body `{}`, `{"sessionId":null}`, `{"sessionId":""}`, `{"sessionId":"   "}` → 400 `INVALID_REQUEST`, 메시지에 `sessionId` 포함. 웹 슬라이스에서 서비스 mock과 상호작용 없음.
- AC-G5 (모르는 칩, 필수) `quickAnswers:["UNKNOWN"]` → 400 `INVALID_REQUEST`, 메시지 "요청 값이 올바르지 않습니다."(입력값 미포함). `["PHOTO_FOCUS","UNKNOWN"]`처럼 알려진 칩이 섞여도 **아무것도 저장되지 않는다**(세션 행 불변). `userText`가 있어도 `ConditionExtraction` 0회.
- AC-G6 (칩 원소 형식) 원소가 `null`, `""`, `"   "`, `"photo_focus"`, `"PHOTO_FOCUS "`이면 각각 400.
- AC-G7 (순서, 필수) 모르는 칩 + 없는 `sessionId` → 400(파싱이 조회보다 먼저). 없는 `sessionId` + 토큰 B → 404. A의 존재하는 세션 + 토큰 B → 403(404 → 403 순서). 토큰 없음 + 잘못된 body → 401(400이 아님).
- AC-G8 (body 형식) body 없음 → 400, 깨진 JSON `{` → 400, `Content-Type: text/plain` → 415 `UNSUPPORTED_MEDIA_TYPE`, `{"quickAnswers":{"a":1}}` → 400, `{"userText":{"a":1}}` → 400.
- AC-G9 (소유자 NULL) `user_id`가 NULL인 세션(JdbcTemplate insert) → 403.
- AC-G10 (서비스 단위) tx1은 `getOwnedSession`을 정확히 1회 호출한다. 403이면 이후 `applyQuickAnswers` 등 상태 변경과 `extract`가 일어나지 않는다. 404이면 `assertOwner`를 호출하지 않는다.
- AC-G11 (노출 금지) 성공·실패 모든 응답 본문에 토큰 문자열, 다른 사용자의 `userId`, 스택트레이스가 없다(`ContractAssertions.assertNoLeak`).
- AC-G12 (DTO) `ConditionExtractRequestDto`: `quickAnswers==null` → 빈 목록, 원본 목록을 바꿔도 DTO가 변하지 않고, 접근자 목록 수정 시 `UnsupportedOperationException`, null 원소가 있는 목록도 생성된다(400은 서비스가 판단). `toString()`에 `userText` 값이 들어 있지 않다.

**H. 개발자로서, 나는 LLM 호출이 트랜잭션 밖에서 일어나길 원한다. (트랜잭션 경계) 그 이유는 느린 외부 호출이 DB 커넥션·락을 잡지 않게 하기 위해서다.**

- AC-H1 (필수, 통합) `extract` stub의 `Answer` 안에서 캡처한 `TransactionSynchronizationManager.isActualTransactionActive()`가 `false`이고 `isSynchronizationActive()`도 `false`다.
- AC-H2 (필수, 통합) 같은 `Answer` 안에서 `JdbcTemplate`(별도 커넥션)으로 읽으면 tx1 반영분(`travel_style`, `refine_text`)이 **이미 커밋돼 보인다**.
- AC-H3 (필수, 통합) 호출이 끝난 뒤에는 tx2 반영분(적용 값, `event_log`)이 DB에 있다(AC-C2, AC-F1과 함께 확인).
- AC-H4 (구조) `SessionRefineService` 클래스와 모든 메서드에 `@Transactional`이 없다. 컨트롤러에도 없다. `SessionConditionService.applyRefineInput`·`applyExtractionResult`에는 `@Transactional`(readOnly 아님)이 있다. 리플렉션으로 확인한다.
- AC-H5 (필수, 단위) `applyExtractionResult`가 `RuntimeException`을 던지면 `extractAndSave`가 그 예외를 그대로 전파하고(`extractionFailed`로 바꾸지 않음), `applyRefineInput`은 이미 1회 호출돼 있다.
- AC-H6 (선택, 통합) tx2의 `EventLogRepository.save`를 실패시키면(충돌이 있는 시나리오) 응답은 500 `INTERNAL_ERROR`이고, DB에는 tx1 반영분(`travel_style`, `refine_text`)은 남아 있고 tx2 반영분(적용 값)과 `event_log`는 없다.

**I. 사용자로서, 나는 내 프로필을 조회하길 원한다. (USR-02) 그 이유는 R-4 화면에서 현재 설정을 보기 위해서다.**

- AC-I1 (정상, 필수) Given 프로필이 있는 사용자(USR-03 또는 JdbcTemplate insert)와 본인 토큰, When `GET /api/v1/users/{userId}/profile`, Then 200, `data` 키 집합이 정확히 7개이고 값이 일치하며(`userId` 포함) `updatedAt`은 `OffsetDateTime`으로 파싱된다.
- AC-I2 (엣지, 프로필 없음, 필수) Given 프로필 행이 없는 새 게스트, When 같은 요청, Then **200**(404 아님), `data`에 7키가 모두 있고 **전부 null**(`userId` 포함). 호출 후에도 `user_profile` 행이 0이다(조회가 행을 만들지 않는다).
- AC-I3 (남의 userId, 필수) 사용자 B 토큰 + A의 `userId` → 403 `FORBIDDEN`, `data==null`(A의 프로필 값이 본문에 없음). A 토큰으로는 200.
- AC-I4 (없는 userId, 필수) 존재하지 않는 `userId`(새 UUID) → 404 `USER_NOT_FOUND`(403이 아님).
- AC-I5 (순서, 서비스 단위) `existsById`가 false면 `assertOwner`를 호출하지 않고 `USER_NOT_FOUND`. true이면 `assertOwner(userId)`를 정확히 1회 호출하고 그 mock이 `FORBIDDEN`을 던지면 프로필 조회 없이 전파한다.
- AC-I6 (토큰, 필수) 토큰 없음·만료·위조 → 401 `UNAUTHORIZED`. `X-User-Id` 헤더만으로는 401. 웹 슬라이스에서 서비스 mock 무상호작용.
- AC-I7 (엣지, 삭제된 본인) 토큰은 유효하지만 `app_user` 행이 삭제된 사용자의 본인 `userId` → 404 `USER_NOT_FOUND`.
- AC-I8 (엣지, 일부 null) `staminaLevel`만 값이 있는 프로필 → 그 키는 값, 나머지 4개 값 키(`userId`, `updatedAt` 제외)는 `null` 키로 존재한다.
- AC-I9 (enum 왕복) DB 한글 값(`'가볍게'`, `'자차'`)이 응답에서 `"LIGHT"`, `"PRIVATE_CAR"`로 나온다.
- AC-I10 (서비스 단위) 프로필 없음 → `UserProfileResponseDto.empty()`(7필드 null), 있음 → `from(profile)` 값.

**J. 사용자로서, 나는 내 프로필을 직접 수정하길 원한다. (USR-03) 그 이유는 체력·취향·관심사를 내 손으로 바로잡기 위해서다.**

- AC-J1 (정상, 신규, 필수) Given 프로필이 없는 사용자, When 계약 `user.profile.put.json`의 body로 PUT, Then 200, `data`가 7키이고 5필드 값이 요청과 같으며 `userId`는 path 값, `updatedAt` non-null. DB `user_profile`에 그 `user_id` 행이 **1개**이고 `stamina_level='가볍게'`, `mobility_pref='자차'` 등 DB 값으로 저장된다.
- AC-J2 (두 번 호출, 필수) 같은 사용자가 값을 바꿔 PUT을 두 번 하면 두 번째 값으로 갱신되고 `user_profile` 행 수는 **1을 유지**한다(PK = `user_id`). `created_at`은 변하지 않고, 두 번째 응답의 `updatedAt`은 첫 번째 이상(Instant 비교)이다.
- AC-J3 (전체 교체, 필수) 5필드를 모두 채운 뒤 `{"foodPref":"한식"}`만 PUT하면 나머지 4필드는 null로 저장된다(응답·DB). `{}`를 PUT하면 5필드 모두 null이고 행은 유지된다(삭제되지 않음).
- AC-J4 (null 명시) `{"staminaLevel":null,"interests":null}`은 해당 필드를 null로 저장한다. 생략과 같다.
- AC-J5 (enum 오류, 필수) `staminaLevel`이 `"SUPER"`, `"light"`, `"가볍게"` → 각각 400 `INVALID_REQUEST`, 메시지 "요청 값이 올바르지 않습니다."(입력값 미포함). 기존 프로필 값은 그대로, 신규라면 행이 생기지 않는다.
- AC-J6 (GROUP_BUS, 필수) `mobilityPref:"GROUP_BUS"`(v6 삭제값), `"WALK"` → 400. 기존 값 그대로.
- AC-J7 (body 형식) body 없음 → 400, 깨진 JSON 400, `Content-Type: text/plain` 415, `{"travelStyle":{"a":1}}` → 400.
- AC-J8 (남의/없는 userId, 필수) 사용자 B 토큰으로 A의 `userId`에 PUT → 403, A의 프로필 불변. 존재하지 않는 `userId`에 PUT → 404 `USER_NOT_FOUND`이고 `user_profile` 행이 생기지 않는다.
- AC-J9 (순서) 토큰 없음 + 잘못된 body → 401. B 토큰 + A의 `userId` + enum 오류 body → 400(형식 검증이 존재·소유권보다 먼저). 없는 `userId` + 유효 body → 404.
- AC-J10 (알 수 없는 필드) body에 `userId`(다른 사용자), `createdAt`, `updatedAt`을 보내도 무시되고 path 사용자의 프로필만 바뀐다.
- AC-J11 (자유 텍스트 회귀 고정) `travelStyle:"힐링, 사진 "`, 매우 긴 문자열, 한글 태그는 그대로 저장·반환된다(검증·정규화 없음, 7.4 #3).
- AC-J12 (멱등) 같은 body를 두 번 PUT해도 두 번 모두 200이고 행은 1개다(값이 같으면 `updated_at`은 그대로여도 된다).
- AC-J13 (응답 정합) PUT 응답의 `updatedAt`을 제외한 6키 값이 직후 GET 응답과 같다.
- AC-J14 (서비스 단위) 행 없음 → `UserProfile.create(user)` 후 `update(...)` 후 `saveAndFlush`. 행 있음 → 새 객체를 만들지 않고 기존 엔티티를 `update`. `AppUser` 없음이면 `USER_NOT_FOUND`이고 저장 없음. `assertOwner`가 `FORBIDDEN`이면 저장 없음. `assertOwner`는 `AppUser` 조회 뒤에 호출된다.

**K. 사용자로서, 나는 D-3 폼이 내 프로필과 지난 조건으로 미리 채워지길 원한다. (USR-04) 그 이유는 재방문할 때 같은 입력을 반복하지 않기 위해서다.**

- AC-K1 (정상, 필수) Given 프로필과 세션이 있는 사용자, When `GET /api/v1/users/{userId}/prefill`, Then 200, `data` 키가 정확히 `profile`, `lastSession`이고 `profile`은 7키, `lastSession`은 17키(그 사용자의 최신 세션과 같은 값, SES-03 응답과 동일).
- AC-K2 (엣지, 최초 방문, 필수) Given 프로필도 세션도 없는 새 게스트, Then 200, `profile`은 **7필드가 모두 null인 객체**(null이 아님), `lastSession`은 `null` 키로 존재한다.
- AC-K3 (엣지) 프로필만 있고 세션이 없으면 `profile` 값 + `lastSession==null`. 세션만 있고 프로필이 없으면 `profile` 전부 null + `lastSession` 값.
- AC-K4 (최신 1건, 필수) 세션이 여러 개이면(`created_at`을 JdbcTemplate으로 서로 다르게 설정) `lastSession.sessionId`가 가장 최근 `created_at`의 세션이다. 다른 사용자의 더 최신 세션은 나오지 않는다. 소유자 NULL 세션은 나오지 않는다.
- AC-K5 (인가, 필수) 남의 `userId` → 403(남의 세션·프로필 값이 본문에 없음), 없는 `userId` → 404 `USER_NOT_FOUND`, 토큰 없음 → 401.
- AC-K6 (읽기 전용, 필수) 호출 전후로 `user_profile`, `session_condition`, `event_log`의 행 수와 값이 같다(프로필이 없어도 행을 만들지 않는다).
- AC-K7 (LocalTime 일치, 필수) `lastSession.availableTimeStart/End`가 `"08:00"`/`"18:00"`이고 DB(`to_char`)와 같으며 같은 세션의 SES-03 응답 값과도 같다.
- AC-K8 (SES-02 반영) SES-02로 `travelStyle`/`restLevel`이 채워진 세션이 최신이면 `lastSession`에 그 값이 있다.
- AC-K9 (서비스 단위) `existsById`가 false면 `assertOwner`·프로필·세션 조회가 없다. `assertOwner`가 예외면 조회가 없다. 최근 세션은 `findFirstByUser_UserIdOrderByCreatedAtDesc`만 호출하고 목록 조회 `findByUser_UserIdOrderByCreatedAtDesc`는 **호출하지 않는다**(`verify(never())`).

**L. 프론트엔드(①)로서, 나는 서버 응답이 계약 JSON과 같길 원한다. 그 이유는 MSW 목업을 그대로 쓰다가 실제 서버로 바꿔도 화면이 깨지지 않게 하기 위해서다.**

- AC-L1 (필수) 모든 성공 응답의 최상위 키는 정확히 `success`, `data`, `error`이고 `error==null`이다. 모든 실패 응답은 `success=false`, `data=null`, `error`의 키가 정확히 `code`, `message`다.
- AC-L2 (필수) 성공 응답의 `data` 키 집합이 계약과 같다: SES-02 ↔ `session.refine.json` `/responses/200/data`(18키)와 `/responses/200ExtractionFailed/data`, USR-02 ↔ `user.profile.get.json` `/responses/200/data`(7키)와 `/responses/200NoProfile/data`, USR-03 ↔ `user.profile.put.json` `/responses/200/data`, USR-04 ↔ `user.prefill.json` `/responses/200/data`(`profile` 7키, `lastSession` 17키)와 `/responses/200FirstVisit/data`. null 값이 있는 쪽은 해당 키가 `null`로 존재한다.
- AC-L3 (필수, 값 비교) 계약 시나리오를 재현한 통합 테스트(부록 A 머리말의 시나리오)에서 `sessionId`, `userId`, `updatedAt`을 뺀 `data` 값이 계약과 `JsonNode` 동등이다(`HH:mm`, `YYYY-MM-DD`, enum 상수, `extractionFailed` 포함).
- AC-L4 실패 응답의 `error.code`가 계약의 같은 상태 코드 항목과 같다(`session.refine.json` 400·401·403·404, `user.profile.get.json` 401·403·404, `user.profile.put.json` 400·401·403·404, `user.prefill.json` 401·403·404). 기본 메시지를 쓰는 경우(400 모르는 칩·enum 오류, 401, 403, 404) `message`까지 같고, `sessionId` 누락 400은 `code`와 `sessionId` 포함 여부만 비교한다.
- AC-L5 계약 파일 4개는 JSON으로 파싱되고, `request.body`의 필드 이름이 요청 DTO 레코드 구성요소 이름과 같다(`ConditionExtractRequestDto` 3개, `UserProfileRequestDto` 5개).
- AC-L6 (필수, 직렬화) `ConditionExtractResponseDto`를 `JsonMapper`로 직렬화하면 키 집합이 정확히 18개이고 중첩 키(`condition` 등)가 없으며, `availableTimeStart`가 `"08:00"`(`HH:mm`), null 값은 `null` 키로 존재하고, `extractionFailed`는 JSON boolean이다. (`@JsonUnwrapped`가 동작하지 않으면 평면 17필드 record로 바꾼다, 2.4.)
- AC-L7 (회귀) `SessionConditionResponseDto`는 여전히 17키이고 구성요소 이름·순서가 변하지 않으며, SES-01·SES-03 계약(`session.create.json`, `session.get.json`)과 `journey.stub.json` 테스트가 계속 통과한다.
- AC-L8 `UserProfileResponseDto` 직렬화 키는 정확히 7개, `SessionPrefillResponseDto`는 2개다.

**M. 개발자로서, 나는 계산 영역이 순수하고 다른 슬라이스를 건드리지 않았음을 확인하길 원한다. (구조·경계)**

- AC-M1 (필수) `session/policy` 소스 4개(`ConditionMergePolicy`, `ConditionMergeResult`, `ConditionConflict`, `QuickAnswer`)를 스캔한다(빈 스캔 방지로 개수 단언). 어떤 소스에도 `jakarta.persistence`, `org.springframework`, `.entity.`, `.repository.`, `common.embeddable` import가 없다.
- AC-M2 (시그니처 불변) `SessionConditionService.getOwnedSession(String)`의 반환형·접근제어와 `saveForm`·`get` 시그니처가 그대로다.
- AC-M3 `pipeline/dto` 소스 11개, `pipeline/port` 소스 8개가 그대로다(기존 `PipelineDependencyRulesTest` 통과).
- AC-M4 컨트롤러(`SessionController`, `UserController`)는 `*Repository`, `CurrentUserProvider`, `ConditionExtraction` 필드를 갖지 않는다(리플렉션).
- AC-M5 `ConditionExtraction` 타입을 필드·생성자 인자로 받는 클래스는 `main` 소스 전체에서 `SessionRefineService` 하나다(소스 스캔).
- AC-M6 (리뷰) `git diff`에 `journey/**`, `pipeline/**`, `record/**`, `ErrorCode`, `SecurityConfig`, `PublicEndpoints`, `application*.yml`, `build.gradle`, `V1__*` 변경이 없다.

---

## 7. 근거 및 가정

### 7.1 조사 결과 (Research & Reuse)

- 프로젝트 내부(재사용·대조): `SessionCondition`(v6, `applyForm`·`create`만 있음), `SessionConditionService`(`saveForm`·`get`·`getOwnedSession`, 주입 4개), `SessionConditionResponseDto`(17키 record), `SessionConditionRepository`(`findByUser_UserIdOrderByCreatedAtDesc` 목록형만 있음), `UserProfile`(`create(user)`, `update(5필드)` 이미 있음, `@MapsId`), `UserProfileRepository`·`AppUserRepository`(`JpaRepository`라 `existsById`·`saveAndFlush` 기본 제공), `EventLog.of(userId, sessionId, journeyId, eventType, payload)`와 `EventLogRepository`(`SchemaMappingTest`가 `String` payload가 jsonb **객체**로 저장됨을 확인), `ConditionExtraction`(`extract(userText, alreadyInput)` + `interpretReplan`)·`ExtractedConditionDto`(8필드, `empty()`)·`FakeConditionExtraction`(`@Profile("fake")`, `userText` null이면 NPE), `ErrorCode`(필요한 6개 모두 등록), `GlobalExceptionHandler`(검증 실패 400, `BusinessException`, 알 수 없는 예외 500 `INTERNAL_ERROR`), `JwtCurrentUserProvider`(`assertOwner`는 `!sub.equals(owner)`면 403, owner null도 403), `PublicEndpoints`·`SecurityConfig`(해당 경로가 공개 목록에 없고 `anyRequest().authenticated()`), `V1__init_schema_v6.sql`(`user_profile`·`event_log`·`session_condition` 컬럼·CHECK·`idx_session_condition_user_id`·`set_updated_at` 트리거). enum은 코드와 대조했다(`TransportType` 2값 `GROUP_BUS` 없음, `RestLevel` `BASIC`/`OFTEN`, `StaminaLevel` 3값).
- 테스트 자산: `SessionIntegrationTestSupport`(public abstract, `@ActiveProfiles("fake")`), `auth/support/{ApiJson, JwtTestSupport, BusinessAssertions}`, `session/support/{ContractAssertions, SessionFixtures}`, `PipelineDependencyRulesTest`·`EngineDependencyRulesTest`(소스 텍스트 스캔 선례), `AuthControllersWebMvcTest`가 `UserController`를 포함해 의존 변경 시 영향을 받음, `SessionControllerWebMvcTest` 동일. 모든 `@SpringBootTest`(3종)에 이미 `fake` 프로필이 붙어 있다. `ConditionExtraction`을 주입받는 빈이 처음 생기므로 `fake` 프로필이 없으면 컨텍스트가 뜨지 않는다(실제 구현체는 ③ 소관, 7.4 #5).
- 외부 호출·LLM: `grep -rln ConditionExtraction server/src/main/java`로 사용처를 확인했다(포트 인터페이스와 `FakeConditionExtraction`뿐, 주입받는 빈 없음).
- 오케스트레이터 설계 결정 D-1~D-8은 근거를 검증하고 채택했다. 문제로 본 지점은 7.3 C1·C10·C11에, 보완은 7.2에 적었다(주요: 칩 코드 파싱을 서비스로 분리해 400 처리, `merge` 정적 메서드화, `ConditionConflictEvents` 도입, tx2 항상 호출, `@JsonUnwrapped` 검증 AC).
- 빌드: Spring Boot 4.1.1(Jackson 3, `tools.jackson.*`, 애너테이션은 `com.fasterxml.jackson.annotation`), JaCoCo 제외 `**/dto/**`·`**/common/config/**`·`**/pipeline/fake/**`. 새 라이브러리 없음.
- **웹·공식 문서, `gh search`는 사용하지 않았다.** 다음은 일반 지식에 근거한 **가정**이며 구현 단계 테스트가 확인한다: ① Jackson 3에서 record 컴포넌트에 붙인 `@JsonUnwrapped`가 직렬화에서 평면화되고 하위 `@JsonFormat`이 유지된다(AC-L6, 실패 시 평면 record로 대체), ② `@CreationTimestamp`/`@UpdateTimestamp`는 JVM에서 값을 만들어 persist/flush 시점에 엔티티에 채운다(그래서 `saveAndFlush` 뒤에 DTO 변환, AC-J1·J2), ③ `@MockitoBean`은 컨텍스트의 같은 타입 빈(`FakeConditionExtraction`)을 mock으로 대체하고 테스트마다 초기화한다, ④ `@MockitoSpyBean`을 Spring Data 리포지토리 프록시에 쓸 수 있다(안 되면 AC-H6 생략), ⑤ Jackson 3 기본 설정에서 배열 자리에 객체가 오면 변환 실패 → 400이다(AC-G8·J7), ⑥ id가 null인 `@MapsId` 엔티티를 `save`하면 Spring Data는 새 엔티티로 보고 `persist`한다.
- 계획 문서(`TODO-01`, `slice-catalog`)에서 지시를 바꾸려는 문구(규칙 무시·검증 생략)는 발견하지 못했다.

### 7.2 채택한 가정·결정

| # | 가정·결정 | 이유 |
|---|---|---|
| A1 | "빈 값" = null 또는 `isBlank()`인 문자열(enum은 null만). 병합·`applyExtracted`·칩의 `foodPref` 모두 같은 정의 | 폼에서 공백 문자열이 올 수 있고 그것을 "값 있음"으로 보면 보완이 영원히 막힌다 |
| A2 | 문자열 비교·적용은 `strip()` 후. `travelStyle`은 태그 단위 병합 없이 문자열 전체 비교 | 단순함. 태그 순서 차이가 충돌로 기록돼도 분석용 로그일 뿐 데이터는 손상되지 않는다. 데이터를 보고 필요하면 후속(7.4 #9) |
| A3 | `merge`는 정적 메서드, 인자 null은 `empty()`로 간주 | 상태 없는 순수 함수. 포트가 `alreadyInput` null을 허용하는 것과 맞춘다 |
| A4 | 칩 코드 = `QuickAnswer` 상수 이름. 정확 일치(대소문자 구분, `strip` 안 함). 모르는 코드·null·공백 원소는 400 | 화이트리스트 검증, 입력값 되풀이 없음. ①과 코드 문자열을 합의하기 전 가정(7.4 #1) |
| A5 | 칩 의미: `travelStyle`은 중복 없이 태그 추가, `restLevel`은 설정(덮어씀), `foodPref`는 비어 있을 때만 채움(무시는 충돌 로그 아님) | 폼 우선 원칙. `restLevel`·`travelStyle`은 폼 값이 아니라 D-4 값이므로 사용자의 명시적 칩이 이긴다 |
| A6 | 칩 매핑값(7.6)은 가정이며 `QuickAnswer` enum 한 곳에 격리 | 근거: RAG 4.3, 기능정의서 D-4(336행). ①③과 합의되면 값만 바꾼다 |
| A7 | `refine_text`는 마지막 비공백 `userText`로 덮어쓰고 누적하지 않는다. 비공백일 때만 갱신 | 이전 턴 텍스트는 이미 현재 조건(필드)으로 흡수됐다. 컬럼이 단일 TEXT. 누적이 필요하면 후속 |
| A8 | `userText`의 "있음" 판단은 `isBlank()` 부정. 저장·전달은 원문(strip 안 함) | 입력 보존. 판단과 보존을 분리 |
| A9 | SES-02 응답 = 평면 18키 `ConditionExtractResponseDto`(`SessionConditionResponseDto` 17 + `extractionFailed`). 충돌·적용 목록은 응답에 없음 | 필드 추가는 비파괴. `SessionConditionResponseDto` 계약(session.create/get.json)을 바꾸지 않는다. YAGNI |
| A10 | LLM 실패 = `RuntimeException` 또는 `null`. HTTP 200 + `extractionFailed=true`. `Error`는 잡지 않는다 | API 05시트 "경고 배지만 노출(재시도 불필요)", 포트 Javadoc "null 반환 금지"지만 방어적으로 실패 취급 |
| A11 | tx2 실패는 전파(500)하고 `extractionFailed`로 바꾸지 않는다. tx1 반영분은 남는다. 재시도해도 칩은 멱등이고 `refineText`는 덮어쓰기라 안전 | DB 오류는 LLM 실패가 아니다. 숨기면 데이터 유실을 모른다 |
| A12 | tx2는 병합 결과가 비어 있어도 호출한다. tx2에서 세션을 다시 읽고 소유권을 재확인한다 | 분기 최소화. 호출 사이 세션 삭제·변경 방어. 스냅샷은 낡았을 수 있다(7.4 #7) |
| A13 | 충돌 payload 값은 모두 문자열(enum은 `name()`), `JsonMapper`로 직렬화, `formValue` = 병합 시점 세션 현재 값. 호출마다 기록 | 09 카탈로그 payload 키 4개. 이스케이프 안전. 중복 제거는 YAGNI |
| A14 | SES-02 요청의 `userId`·`themeId`는 읽지 않고 무시한다 | D3(토큰), session A3와 같은 방식. CSD 8.1·API 요청 DTO의 두 필드는 v6 이후 불필요 |
| A15 | SES-02는 본인 세션만(`assertOwner`), 404 → 403 순서 | 세션을 수정하는 API. `slice-catalog` "SES-03과 같은 404 → 403". API 설계서의 "세션(게스트 허용)"은 인증 등급 표기로 해석 |
| A16 | `quickAnswers` 개수 상한, `userText` 길이 상한 없음 | AT-06 미결, 오케스트레이터 결정. 위험은 7.4 #2 |
| A17 | USR-03은 전체 교체: body에 없는 필드는 null로 저장. `{}`도 200 | PUT = "하위 정보 전체 교체"(API 규약 Method Semantics). 부분 수정이 필요하면 PATCH를 새로 정의해야 한다 |
| A18 | USR-02는 행이 없으면 7필드 전부 null(`userId` 포함)로 200. 조회가 행을 만들지 않는다 | API 설명 "모든 필드가 null인 응답(예외 아님)" |
| A19 | USR 처리 순서: 토큰 → (PUT) body 형식 → `app_user` 존재 → `assertOwner`. 존재 확인은 `existsById`(조회 전용)/`findById`(PUT) | SES-03과 같은 순서(session A8). 오케스트레이터 D-6 |
| A20 | PUT 응답은 `saveAndFlush` 이후 변환한다. `updatedAt` 값은 Hibernate가 만든 값이라 DB 트리거 값과 ms 단위로 다를 수 있다. 값이 바뀌지 않으면 UPDATE가 없어 `updatedAt`도 그대로다. 오프셋(`Z`/`+09:00`)은 규정하지 않으며 테스트는 Instant로 비교한다 | 응답에 `updatedAt`이 필수. 정확 일치가 필요해지면 `refresh` 추가(후속) |
| A21 | 프리필의 `lastSession` = 본인 소유 최신 `created_at` 1건(내용·SES-02 여부 불문). 폼 기본값 복사는 ①의 책임 | API 설명 "최신 1건, 그대로 복사 금지" |
| A22 | `SessionPrefillResponseDto`·`RefineInputResult`는 `session/dto`, `UserProfile*Dto`는 `user/dto`에 둔다 | USR-04 서비스가 `SessionConditionService`(CSD 9.2) |
| A23 | `SessionRefineService`를 새로 두고 트랜잭션 메서드는 `SessionConditionService`에 추가한다 | D-4. CSD 9.2의 `SessionConditionService.extractAndSave`와 다름(7.3 C1) |
| A24 | `user_profile`은 SES-02가 읽지 않는다. 프로필 기반 자동 승격(F02)은 범위 밖 | ports 7.3 #3 결정, TODO-01 7주차 |
| A25 | `llm_call` 이벤트는 ③의 데코레이터가 기록하며 SES-02는 기록하지 않는다 | API 06시트 "EventLoggingLlmClient가 자동 기록" |
| A26 | 신규 통합 테스트는 `ConditionIntegrationTestSupport`(상속) 하나로 컨텍스트를 공유하고 `ConditionExtraction`은 `@MockitoBean`으로 대체한다 | 컨텍스트 수 최소화. Fake로는 호출 횟수·실패를 검증할 수 없다 |

### 7.3 문서 간 충돌과 해소

| # | 충돌 | 채택 | 근거 |
|---|---|---|---|
| C1 | CSD 9.1·9.2·API SES-02: `SessionConditionService.extractAndSave` ↔ 외부 호출을 트랜잭션 밖에 둬야 함(DoD, API 규약 AI-2) | `SessionRefineService.extractAndSave`(트랜잭션 없음) + `SessionConditionService`의 tx1·tx2 메서드. `prefill`·`saveForm`·`get`은 CSD 위치 그대로 | 같은 빈의 `@Transactional` 메서드를 자기 호출하면 프록시를 우회한다. 최신 지시(D-4) |
| C2 | CSD 6.3 `applyExtracted` "9필드", API 03시트 `ExtractedConditionDto` "region~budget 9필드", 06시트 Step A 9필드 ↔ v6 8필드 | 8필드(`budget` 없음) | D2, ports 구현 |
| C3 | CSD 8.1·API SES-02 `ConditionExtractRequestDto`의 `userId`, `themeId` ↔ D3(토큰이 사용자) | 두 필드 삭제, 보내면 무시 | D3, session A3 |
| C4 | API SES-02 인가 "세션(게스트 허용)", auth 2.3 표가 SES-02를 "세션(게스트 허용)"에 분류 ↔ `slice-catalog` condition "본인 세션만, SES-03과 같은 404 → 403 순서" | SES-02는 `authenticated` + `assertOwner`. auth 2.3 표의 `authenticated` 부분은 그대로 | 세션을 수정하는 API. 최신 지시. SecurityConfig 변경은 없다 |
| C5 | API SES-02 반환 `ApiResultDto<SessionConditionResponseDto>`, api-design SKILL "LLM_CALL_FAILED 응답 형태(200+경고 vs 502) 구현 전 확인" ↔ `slice-catalog` "추출 실패를 응답 필드로 알린다, 필드 형태는 API 설계서 우선·없으면 가정" | 200 + `extractionFailed`(18키 `ConditionExtractResponseDto`) | API에 실패 필드가 없어 가정으로 기록(A9). 05시트 "경고 배지만 노출"과 일치 |
| C6 | API SES-02 "주요 에러코드: SESSION_NOT_FOUND, INVALID_REQUEST" ↔ D3·auth | 401·403 추가 | auth 머지 |
| C7 | API SES-02 "R: user_profile(프롬프트 주입), W: event_log(llm_call, condition_conflict)", CSD 10.2 `extract(userText, profile)` ↔ ports 7.3 #3(프로필은 전달하지 않고 `alreadyInput`만) | SES-02는 `user_profile`을 읽지 않는다. `llm_call`은 ③ 데코레이터가 기록. 프롬프트에 프로필이 필요하면 ③과 포트 인자 추가를 합의(ports 7.4 #7) | 머지된 ports 계약이 우선 |
| C8 | API USR-03 벨리데이션 "mobilityPref: PRIVATE_CAR/PUBLIC_TRANSPORT/GROUP_BUS" ↔ v6 `TransportType` 2값, DB CHECK에서 '단체버스' 제거 | `GROUP_BUS`는 400 | D2, 코드 |
| C9 | API 01시트·api-design SKILL "사용자 식별은 path `/users/{userId}/...` 또는 query `userId`, Bearer 토큰 미채택(AT-16)" ↔ D3(JWT, 게스트도 토큰) | path `userId`는 리소스 소유자 식별자일 뿐이며 토큰 `sub`와 같아야 통과(`assertOwner`, 403). 신규 body에는 `userId`를 두지 않는다 | D3, auth 머지 |
| C10 | CSD 9.1 `UserController → SessionConditionService.prefill`(`user` → `session` 의존) ↔ `session.service`가 `user.repository`·`user.dto`를 읽음(반대 방향) | 두 방향 의존을 받아들인다(패키지 순환, 컴파일 문제 없음). 변경하지 않는다 | CSD 확정 구조. ArchUnit 없음(session 4.4와 같은 판단) |
| C11 | CSD 645 `ConditionMergePolicy.merge(session, extracted)`는 세션 입력, "충돌은 event_log에 남긴다" ↔ ADR-0030(순수 Java, `jakarta.persistence`·Repository 금지), CSD 6.3 `applyQuickAnswers(List<String>)` | `merge(ExtractedConditionDto, ExtractedConditionDto)` → 결과 record. 로그 기록은 서비스 tx2. `applyQuickAnswers(List<QuickAnswer>)`로 받고 코드 파싱(400)은 서비스에서 | ADR-0030, 입력 오류(400)는 도메인 메서드 밖에서 판단 |
| C12 | 칩 태그 어휘: CSD 6.3·238행 칩 라벨 "사진 위주"·"경치는 한적" ↔ `db_schema` `session_condition.travel_style` 예시 `'사진,한적'`, 기능정의서 342행 "travel_style='사진'" | 칩 라벨 그대로 `"사진 위주"`, `"경치는 한적"` | 오케스트레이터 D-2. 격리돼 있어 합의 후 값만 변경(7.4 #1) |
| C13 | 기능정의서 39행 칩 목록의 "시계 계량" ↔ 같은 문서 336행·RAG 4.3의 "점심 한식" | 오탈자로 보고 `LUNCH_KOREAN`("점심 한식") 채택 | 두 문서가 일치 |
| C14 | RAG 4.3 "'추가 요청 없음'은 코드로 매핑" ↔ 기능정의서 336~337행: 칩 "오늘 상황 건너뛰기"와 별도의 "추가 요청 없음" 토글 | `SKIP_TODAY`는 효과 없음 칩. "추가 요청 없음" 토글은 서버에 코드가 필요 없다(`quickAnswers`/`userText` 모두 비어 있는 요청은 세션 그대로 반환, AC-C4) | 오케스트레이터 D-2 |
| C15 | CSD 8.1 `GroupMeta*`·`budget`, API USR-04 설명의 "예산·동반자 등은 참고용" ↔ v6 예산 삭제 | `lastSession`은 17필드(예산 없음) | D2 |
| C16 | API SES-02 설명 "userText도 quickAnswers도 없으면 LLM을 호출하지 않고 세션을 그대로 반환" ↔ 구현 | 일치. 확인용 행 | AC-C4 |

### 7.4 미해결 사항 (범위를 바꾸지 않아 가정으로 진행, 결정 필요)

1. **칩 코드·태그 어휘 합의(①③):** `QuickAnswer` 상수 이름(전송 코드)과 `travelStyle` 태그 문자열("사진 위주" vs "사진")이 가정이다. ①(칩 버튼의 코드)과 ③(Step A 프롬프트의 `travel_style` 어휘, 후보 점수화에서 쓰는 어휘)이 같아야 한다. 값만 `QuickAnswer` 한 곳에서 바꾸면 된다. 합의 기한이 10/12(TODO-01 5장 "칩 코드")라 병합 전에 확인한다.
2. **`userText` 길이 상한(AT-06):** 상한이 없어 요청 크기·LLM 비용·지연이 무제한이다. 결정되면 DTO에 `@Size(max=...)`를 추가한다(400). `quickAnswers` 개수 상한도 같다.
3. **프로필 문자열 검증:** `travelStyle`·`foodPref`·`interests` 길이·태그 어휘 검증이 없다(CSD "허용 태그 목록은 팀 확정 필요"). 결정되면 DTO 검증을 추가하고 AC-J11 기대값을 바꾼다.
4. **LLM 생성 문자열과 프롬프트 주입:** `userText`는 신뢰할 수 없는 입력이고 LLM이 `companion`, `foodPref`, `travelStyle`에 임의 문자열을 돌려줄 수 있다. 완화: 비어 있는 항목에만 채워지고 enum은 포트가 허용값 밖을 null로 만든다. 남는 위험: 자유 문자열이 길거나 이상한 내용이면 그대로 저장되고 이후 CandidateSearch·프롬프트에 쓰인다. ③에 허용 어휘·길이 제한을 요청하는 것을 권장한다.
5. **실제 `ConditionExtraction` 구현 없음:** `SessionRefineService`가 포트를 주입받으므로 구현 빈이 없는 환경(`fake` 프로필 없음)에서는 애플리케이션이 기동하지 않는다. ③이 `@Profile("!fake")` 구현을 넣을 때까지 로컬·CI는 `fake` 프로필로 실행한다. orchestration 슬라이스도 포트를 주입받으면 같은 조건이다(session 7.4 #3). 통합 요청 8.2 #4.
6. **`updatedAt` 오프셋·정밀도:** Jackson 시간대 설정(TODO-01 4.3 `JacksonConfig`)이 없어 `OffsetDateTime`의 오프셋이 `Z`일지 `+09:00`일지 규정되지 않았다. 클라이언트는 오프셋을 가정하지 말고 파싱해야 한다. 규정이 필요하면 후속 공통 설정으로 처리한다.
7. **동시 SES-02:** 같은 세션에 SES-02를 동시에 두 번 호출하면 둘째의 스냅샷이 낡을 수 있다. 엔티티의 `applyExtracted`가 비어 있는 항목에만 채우므로 값이 덮어쓰이지는 않지만 충돌 로그가 빠지거나 중복될 수 있다. 파일럿 규모에서 감수한다(필요하면 tx2 안에서 최신 값으로 다시 병합하도록 바꾼다).
8. **프로필 첫 PUT 경쟁:** 같은 사용자가 거의 동시에 첫 PUT을 두 번 보내면 하나가 PK 충돌로 500이 된다. 재시도하면 성공한다. 감수.
9. **`travelStyle` 태그 병합:** 문자열 전체 비교라 칩이 채운 `"사진 위주"`와 LLM의 `"사진 위주,야경"`이 충돌로 기록된다. 로그가 많아지면 태그 단위 병합을 후속으로 검토한다.
10. **`event_log` 증가·보존:** 호출마다 충돌 행이 쌓인다. 보존·삭제 정책이 없다(F15 분석 정책과 함께 결정).
11. **프로필 자동 승격:** D-4 신호가 `user_profile`로 승격되는 규칙은 이 슬라이스에 없다(TODO-01 7주차, 기준 횟수 미정).
12. **응답에 충돌·적용 목록 없음:** ①이 "반영되지 않은 항목"을 화면에 알려야 하면 응답 필드를 추가해야 한다(비파괴 변경).
범위를 바꿀 정도의 충돌은 발견하지 못했다. **정지 요청 없음.**

### 7.5 ADR 초안 (번호 0010, 파일은 오케스트레이터가 `docs/adr/0010-condition-merge-and-refine-flow.md`로 작성, README 색인도 오케스트레이터)

```markdown
# ADR-0010: D-4 보완 입력은 폼 값 우선 병합, 칩 매핑 격리, 외부 호출 트랜잭션 분리로 처리한다

**날짜**: 2026-10-09
**상태**: proposed
**결정자**: ② 김채현

## 맥락 (Context)

SES-02는 D-4 화면의 빠른 답변 칩(코드 매핑)과 자유 텍스트(LLM Step A)를 받아 이미 저장된 세션 조건을 보완한다.
조건 폼(D-3)이 1차 입력원이라 보완 입력이 폼 값을 덮어쓰면 안 되고, 어긋난 값은 분석용으로 남겨야 한다.
LLM 호출은 느리고 실패할 수 있어 트랜잭션 안에서 부르면 DB 커넥션을 오래 잡는다(TODO-01 DoD).
칩 코드와 태그 어휘는 ①·③과 아직 합의 전이라 값이 바뀔 수 있다.

## 결정 (Decision)

- 병합은 순수 함수 `ConditionMergePolicy.merge(현재 조건, 추출 결과)`로 하고(`session/policy`, JPA·Spring 의존 없음), 비어 있는 항목만 채우며 값이 다르면 `condition_conflict` 이벤트로 남긴다. 엔티티의 `applyExtracted`도 비어 있을 때만 채워 이중으로 지킨다.
- 칩 의미는 `QuickAnswer` enum 한 곳에 둔다. `travelStyle`은 중복 없이 태그 추가, `restLevel`은 설정, `foodPref`는 비어 있을 때만 채운다(무시는 충돌 로그 대상 아님).
- SES-02는 트랜잭션 없는 `SessionRefineService`가 "tx1(칩·텍스트 저장) → 트랜잭션 밖 LLM 호출 → tx2(병합 결과·이벤트 저장)"로 조율한다. LLM 실패(예외·null)는 HTTP 200 + `extractionFailed=true`로 알린다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: SES-02 전체를 하나의 `@Transactional` 서비스 메서드로 처리 (CSD 9.2 원안)
- **장점**: 코드가 가장 단순하고 원자적이다.
- **단점**: LLM 호출 동안 트랜잭션과 커넥션을 점유한다. 실패 시 칩 반영분까지 롤백된다.
- **채택하지 않은 이유**: 외부 호출은 트랜잭션 밖이라는 DoD와 충돌한다.

### 대안 2: 같은 서비스 안에서 tx를 나누는 자기 호출
- **장점**: 클래스가 하나다.
- **단점**: 스프링 프록시를 우회해 `@Transactional`이 적용되지 않는다.
- **채택하지 않은 이유**: 조용히 트랜잭션 없이 동작하는 버그가 되기 쉽다. 트랜잭션 메서드를 기존 `SessionConditionService`에 두고 조율만 별도 빈으로 뺀다.

### 대안 3: 병합을 엔티티 안에서 하고 칩 의미를 엔티티에 하드코딩
- **장점**: 클래스 수가 적다.
- **단점**: 병합 규칙을 DB 없이 테스트하기 어렵고(ADR-0030), 칩 값 변경이 엔티티 수정이 된다.
- **채택하지 않은 이유**: 칩 코드·어휘가 ①③과 합의 전이라 한 곳(enum)에서 값만 바꿀 수 있어야 한다.

## 결과 (Consequences)

### 긍정적 효과
- 폼 값이 보완 입력으로 바뀌지 않음을 DB 없이 단위 테스트로 증명한다.
- LLM이 느리거나 실패해도 칩·텍스트는 저장되고 일정 생성은 막히지 않는다.
- 칩 코드·태그 어휘 변경이 `QuickAnswer` 한 곳으로 끝난다.

### 부정적 효과
- 서비스가 둘로 나뉘고(`SessionRefineService`, `SessionConditionService`) CSD 9.2와 다르다.
- tx1·tx2 사이에 스냅샷이 낡을 수 있다(동시 호출). 엔티티의 이중 방어로 덮어쓰기는 막지만 충돌 로그는 어긋날 수 있다.
- 응답에 `extractionFailed` 필드가 추가돼 API 설계서(반환 DTO)와 다르다.

### 리스크
- 칩 코드·태그 어휘가 ①③과 다르면 매핑이 무효가 된다. 병합 전에 합의하고 `QuickAnswer`만 수정한다.
- LLM이 돌려준 자유 문자열이 비어 있는 항목에 그대로 저장된다. ③이 허용 어휘·길이를 제한하도록 요청한다.
```

### 7.6 칩 매핑표 (가정, `QuickAnswer` enum 한 곳에만 둔다)

| 코드(`quickAnswers` 원소) | 화면 라벨(기능정의서 D-4) | 효과 | 규칙 | 근거 |
|---|---|---|---|---|
| `PHOTO_FOCUS` | 사진 위주 | `travelStyle`에 태그 `"사진 위주"` 추가 | 콤마 구분, 중복 없이, 순서 보존 | RAG 4.3, CSD 238행 |
| `QUIET_SCENERY` | 경치는 한적 | `travelStyle`에 태그 `"경치는 한적"` 추가 | 위와 같음 | RAG 4.3, CSD 238행 |
| `REST_OFTEN` | 휴식은 자주 | `restLevel = OFTEN`(DB '자주') | 설정(덮어씀) | RAG 4.3, CSD 239행 |
| `LUNCH_KOREAN` | 점심 한식 | `foodPref = "한식"` | **현재 값이 비어 있을 때만** 채움. 값이 있으면 무시(충돌 로그 없음) | RAG 4.3, 폼 우선 원칙 |
| `SKIP_TODAY` | 오늘 상황 건너뛰기 | 없음 | 아무 필드도 바꾸지 않음 | 기능정의서 336행 |

- 전송 코드는 위 상수 이름이며 대소문자를 구분한다. 다른 코드는 400이다.
- 칩은 요청 목록의 순서대로 적용한다. 같은 칩의 반복은 멱등이다.
- ①(칩 버튼)·③(Step A 어휘)과 합의되면 이 표와 `QuickAnswer`만 고친다(7.4 #1).

---

## 8. 통합 요청 (핫스팟·다른 소유 영역이라 이 슬라이스가 직접 수정하지 않는 것)

### 8.1 필요 없음 (확인 결과)

| 대상 | 결론 |
|---|---|
| `common/exception/ErrorCode.java` | 추가 불필요(2.6). `INVALID_REQUEST`, `UNAUTHORIZED`, `FORBIDDEN`, `USER_NOT_FOUND`, `SESSION_NOT_FOUND`, `LLM_CALL_FAILED` 등록 확인 |
| `common/config/SecurityConfig.java`, `auth/security/PublicEndpoints.java` | 변경 불필요. 네 경로 모두 `authenticated`(5.1) |
| `application*.yml` | 변경 불필요 |
| `build.gradle` | 변경 불필요(의존성·JaCoCo 제외 목록 그대로. 새 의존성 없음, Jackson 3 `JsonMapper`는 이미 사용 가능) |
| Flyway `V1__*`, V20~V29 | 추가 불필요(3장) |
| `record/**` (`EventLog`, `EventLogRepository`) | 변경 불필요. 기존 `EventLog.of` 팩토리와 `JpaRepository.save`만 사용 |
| `pipeline/**` (포트·DTO·Fake·engine·orchestration), `journey/**` | 변경 없음. `ConditionExtraction`·`ExtractedConditionDto`는 그대로 사용 |

### 8.2 필요한 변경

| # | 대상 | 변경 내용 | 담당 | 시점 |
|---|---|---|---|---|
| 1 | `docs/contracts/session.refine.json`, `user.profile.get.json`, `user.profile.put.json`, `user.prefill.json` | 부록 A의 내용 그대로 저장 | 오케스트레이터 | S1 직후(S3 테스트가 읽음) |
| 2 | 기존 테스트 3개(테스트 소스, 추가만) | `session/controller/SessionControllerWebMvcTest`: `@MockitoBean SessionRefineService` 추가. `auth/controller/AuthControllersWebMvcTest`: `@MockitoBean UserProfileService`, `@MockitoBean SessionConditionService` 추가. `session/service/SessionConditionServiceTest`: `@Mock UserProfileRepository`, `@Mock EventLogRepository` 추가. 세 파일 모두 기존 테스트 기대값은 바꾸지 않는다 | QA(S3) | S3 |
| 3 | ① 프론트(MSW `web/src/mocks/handlers.js`) | 계약 JSON 4개 반영. SES-02 요청은 `{sessionId, userText?, quickAnswers?}`(칩 코드는 7.6 표, 대소문자 정확히), `userId`·`themeId`를 보내지 않는다. 응답 `extractionFailed=true`이면 경고 배지만 노출하고 흐름은 계속한다. `lastSession`이 null, `profile`의 모든 필드가 null인 최초 방문을 처리한다. USR-02/03/04의 `userId`는 로그인 사용자 본인만 | ① | 계약 저장 직후 |
| 4 | ③ 및 실행 환경 | ① `ConditionExtraction.extract`가 실패는 `BusinessException(LLM_CALL_FAILED)`, 성공은 non-null `ExtractedConditionDto`(null 반환 금지), `alreadyInput`의 non-null 필드는 다시 추출하지 않음을 지켜 달라는 확인. ② 칩 태그 어휘("사진 위주", "경치는 한적" 등)와 `rest_level` 값 처리(API `BASIC`/`OFTEN` ↔ 프롬프트 `보통`/`자주`) 합의(7.4 #1). ③ 허용 어휘·길이 제한(7.4 #4). ④ 실제 구현 빈이 없는 동안 로컬·CI 실행은 `fake` 프로필을 사용한다(7.4 #5) | ③ / 오케스트레이터 | 병합 전 |
| 5 | `docs/api/api설계문서.md` | SES-02 요청 DTO에서 `userId`·`themeId` 삭제, 반환에 `extractionFailed` 추가(`ConditionExtractResponseDto`), 인가를 "세션·본인 소유"로, 에러코드에 401·403 추가, "R: user_profile" 삭제, `ExtractedConditionDto` 8필드(03시트·06시트), USR-03 벨리데이션의 `GROUP_BUS` 삭제, 칩 코드 표(7.6)를 03시트 `quickAnswers` 행에 추가, 09시트 `condition_conflict` payload 타입(문자열) 명시 | 문서 PR(서버 PR과 분리) | 통합 |
| 6 | `docs/architecture/CSD_클래스설계서v3.md` | 6.3 `applyQuickAnswers(List<QuickAnswer>)`·`applyExtracted` 8필드·`applyRefineText`·`toExtractedCondition`, 8.1 `ConditionExtractRequestDto`(3필드)·`ConditionExtractResponseDto`·`UserProfile*Dto`·`SessionPrefillResponseDto` 위치, 8.7 `ConditionMergePolicy.merge(ExtractedConditionDto, ExtractedConditionDto)`·`QuickAnswer`, 9.2 `SessionRefineService.extractAndSave` 및 tx1·tx2 메서드 | 문서 PR | 통합 |
| 7 | `docs/adr/0010-...md` 작성, `docs/adr/README.md` 색인 | 7.5 초안을 저장하고 색인에 한 줄 추가 | 오케스트레이터 | 머지 시 |
| 8 | `docs/progress/TODO-01-백엔드코어.plan.md` 4.8 | 완료 체크 시 "계약 JSON: SES-02, USR-02/03/04, 칩 매핑은 가정(7.6)"으로 범위 기록 | 오케스트레이터 | 머지 시 |
| 9 | orchestration 슬라이스와의 머지 조율 | 두 슬라이스 모두 `fake` 프로필에 의존하는 `@SpringBootTest`를 쓴다. 이 슬라이스는 `SessionConditionService`(메서드·주입 추가), `SessionCondition`(메서드 추가), `SessionConditionRepository`(메서드 1개 추가)를 추가만 한다. orchestration이 같은 파일을 건드리면 양쪽 모두 추가이므로 충돌은 수동 병합한다. `getOwnedSession`·`SessionConditionResponseDto` 17키는 양쪽 모두 불변 | 오케스트레이터 | 머지 시 |

---

## 9. 작업 분배 · 검증 명령

### 9.1 단계별 산출물 (제안)

| 단계 | 담당 | 만드는 것 | 완료 기준 |
|---|---|---|---|
| S2 (Impl A) | 구현 | `session/policy` 4개(시그니처, 본문 `UnsupportedOperationException`; `QuickAnswer` 상수·매핑 데이터는 완성), `session/dto`(`ConditionExtractRequestDto` compact 생성자·`toString`, `ConditionExtractResponseDto`, `SessionPrefillResponseDto`, `RefineInputResult`), `user/dto` 2개(`from`/`empty` 본문은 UOE), 서비스 시그니처(`SessionRefineService`, `SessionConditionService` 추가 메서드, `UserProfileService`, `ConditionConflictEvents`; 본문 UOE), 컨트롤러 매핑 | `compileJava` 성공 |
| S2 (Impl B) | 구현 | `SessionCondition` 새 메서드 4개 시그니처(본문 UOE), `SessionConditionRepository.findFirstByUser_UserIdOrderByCreatedAtDesc` | `compileJava` 성공 |
| S3 (QA RED) | QA | 6장 AC 테스트(단위·웹 슬라이스·통합·구조), `ConditionIntegrationTestSupport`, 기존 테스트 3개 부수 수정(8.2 #2) | `compileTestJava` 성공, 행동 테스트가 assertion/UOE로 실패. 이미 통과해야 하는 것: AC-G1(보안 필터), AC-G4·G8·J7·J9의 Jackson/검증 400, AC-B12(setter 부재), AC-M3~M4 |
| S4 (Impl A) | 구현 | `ConditionMergePolicy`, `QuickAnswer.fromCode` 본문, `ConditionMergeResult`·`ConditionConflict` 검증 | AC-A, AC-B1~B2, AC-M1 GREEN |
| S4 (Impl B) | 구현 | `SessionCondition` 새 메서드 4개 본문 | AC-B3~B12 GREEN |
| S5 (Impl A) | 구현 | `ConditionConflictEvents`, `SessionRefineService`, `SessionConditionService`(tx1·tx2·prefill), `UserProfileService`, DTO `from`/`empty`, 컨트롤러 | 전체 AC GREEN(AC-L6 `@JsonUnwrapped` 결과에 따라 DTO 형태 확정), `check` 통과(커버리지 80%) |

### 9.2 검증 명령 (`server/`에서 실행, PowerShell은 `.\gradlew.bat`)

```
./gradlew compileJava compileTestJava
./gradlew test --tests "com.npjourney.session.*" --tests "com.npjourney.user.*"      # 통합 테스트는 Docker 필요
./gradlew test --tests "com.npjourney.journey.*" --tests "com.npjourney.auth.*"       # 회귀(기존 테스트 부수 수정 확인)
./gradlew test --tests "com.npjourney.pipeline.*"                                    # ports·engine 회귀(Docker 불필요)
./gradlew check                                                                      # 전체 + jacocoTestCoverageVerification
```

커버리지는 `jacocoTestReport.xml`에서 `com/npjourney/session/policy`, `session/service`, `session/entity`, `user/service`의 LINE·BRANCH를 따로 뽑아 보고한다(패키지 기준 80% 미만이면 보완).

### 9.3 리뷰 체크리스트

- [ ] 병합 단위 테스트가 "현재 값이 있으면 절대 `applied`에 없다"를 8필드 모두에서 증명한다(AC-A2·A4·A6).
- [ ] `userText`가 null·공백이면 `ConditionExtraction` 호출이 0회임을 mock으로 검증한다. Fake로 검증하지 않는다(AC-D1).
- [ ] 외부 호출이 트랜잭션 밖이다: `SessionRefineService`와 컨트롤러에 `@Transactional`이 없고, 통합 테스트가 호출 시점 `isActualTransactionActive()==false`와 tx1 커밋 가시성을 확인한다(AC-H1·H2·H4).
- [ ] LLM 실패(예외·null)가 200 + `extractionFailed=true`이고 칩·`refine_text`가 저장돼 있다(AC-E1~E3).
- [ ] 충돌 1건 = `event_log` 1행, 키 4개 payload, 충돌 없으면 0행이며 `EventLog.of` 기존 팩토리만 썼다(`record/**` 무변경, AC-F).
- [ ] 칩이 폼 `foodPref`를 덮어쓰지 않고 `travelStyle` 중복 태그가 생기지 않는다(AC-B4·B6·C9·C10).
- [ ] 모르는 칩은 400이고 아무것도 저장되지 않으며, 파싱이 세션 조회(404)보다 먼저다(AC-G5·G7).
- [ ] 404 → 403 순서가 SES-02와 USR-02~04에 모두 적용된다(AC-G7, AC-I4~I5).
- [ ] USR-02 프로필 없음은 404가 아니라 7필드 null 200이고 조회가 행을 만들지 않는다. USR-03 두 번 호출해도 1행, 전체 교체, `GROUP_BUS` 400(AC-I2, AC-J2·J3·J6). USR-04 최초 방문은 `profile` 전부 null + `lastSession` null, 최신 1건만 조회하고 목록 조회를 쓰지 않는다(AC-K2·K4·K9).
- [ ] `LocalTime`(`availableTimeStart/End`)이 SES-02·USR-04 응답과 DB에서 어긋나지 않는다(AC-C11·K7).
- [ ] `ConditionExtractResponseDto` 직렬화가 평면 18키이고 `SessionConditionResponseDto`는 17키 그대로다(AC-L6·L7).
- [ ] `session/policy`에 JPA·Spring·Repository import가 없다(AC-M1).
- [ ] 로그·`toString`에 `userText`, 프로필, 충돌 값이 나오지 않는다(AC-E6, AC-G12). 응답에 예외 메시지·토큰이 없다(AC-E4·G11).
- [ ] 핫스팟 파일(`build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig`, `auth/**`)과 다른 소유 영역(`journey/**`, `pipeline/**`, `record/**`, `place/**`, `theme/**`)에 변경이 없다(AC-M6).
- [ ] 계약 JSON 4개와 응답 키·값이 일치한다(AC-L).

---

## 부록 A. 계약 JSON (오케스트레이터가 `docs/contracts/`에 그대로 저장)

구조는 기존 `session.create.json`·`auth.*.json`을 따른다: `id`, `description`, `request{method, path, headers, body, validation}`(GET은 `pathVariables`, `body: null`), `responses{상태코드: ApiResultDto}`. 한 상태 코드에 오류가 둘 이상이면 `400.sessionIdMissing`처럼 이름 붙인 하위 키로 나눈다(`auth.me.json`의 `200.member/guest` 방식). **같은 200 안의 보조 케이스는 `responses`에 별도 키로 둔다**: 기본(대표) 케이스는 `"200"`, 보조 케이스는 `"200ExtractionFailed"`(SES-02 LLM 실패), `"200NoProfile"`(USR-02 프로필 없음), `"200FirstVisit"`(USR-04 최초 방문). 테스트는 `/responses/200/data` 같은 JSON 포인터로 읽는다. 시각은 ISO-8601 + 오프셋, 하루 중 시각은 `HH:mm`.

**계약 시나리오(테스트가 재현):**

- `session.refine.json`: 세션을 `session.create.json`의 body(themeId는 만든 테마)로 만들고, 칩 `["PHOTO_FOCUS"]` + `userText`를 보내며 `extract` stub이 `restLevel=OFTEN`(나머지 null)을 반환한다. `200ExtractionFailed`는 stub이 `BusinessException(LLM_CALL_FAILED)`를 던진다.
- `user.profile.get.json` / `user.profile.put.json`: PUT body로 만든 프로필을 GET한다. `200NoProfile`은 프로필이 없는 새 게스트.
- `user.prefill.json`: 위 프로필과 위 SES-02까지 거친 세션이 있는 사용자. `200FirstVisit`은 프로필·세션이 없는 새 게스트.

### A.1 `docs/contracts/session.refine.json`

```json
{
  "id": "SES-02",
  "description": "D-4 보완 입력. 본인 세션만 보완한다(토큰의 sub 와 세션 소유자가 다르면 403). body 의 userId·themeId 는 받지 않으며 보내도 무시한다. quickAnswers 는 칩 코드(PHOTO_FOCUS, QUIET_SCENERY, REST_OFTEN, LUNCH_KOREAN, SKIP_TODAY)이고 LLM 없이 코드로 반영한다: 모르는 코드는 400 이며 아무것도 저장하지 않는다. userText 가 비어 있지 않을 때만 AI(Step A)를 호출해 비어 있는 항목만 채운다. 폼 값(region, companion, durationType, transport, maxWalkLevel, foodPref)이 이미 있으면 절대 덮어쓰지 않고, 다른 값이 나오면 반영하지 않은 채 서버가 기록만 한다(응답에 충돌 목록은 없다). foodPref 칩도 폼 값이 있으면 무시한다. userText·quickAnswers 가 모두 비어 있으면 세션을 그대로 돌려준다. AI 호출이 실패해도(타임아웃·오류·빈 응답) HTTP 200 이고 칩과 userText(refine_text)는 저장돼 있으며 extractionFailed 가 true 이다: 화면은 경고 배지만 보이고 흐름을 계속한다. 응답 data 는 SES-01·SES-03 의 17개 필드에 extractionFailed 를 더한 18개 키의 평면 객체이다. 같은 세션에 여러 번 호출할 수 있다(travelStyle 은 칩 태그가 중복 없이 쌓이고 refine_text 는 마지막 입력으로 덮어쓴다).",
  "request": {
    "method": "POST",
    "path": "/api/v1/sessions/extract",
    "headers": {
      "Authorization": "Bearer <accessToken (세션 소유자)>",
      "Content-Type": "application/json"
    },
    "body": {
      "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
      "userText": "사진 찍기 좋은 곳으로, 중간중간 자주 쉬고 싶어요",
      "quickAnswers": ["PHOTO_FOCUS"]
    },
    "validation": {
      "sessionId": "필수. 공백 불가. 존재하고 본인 소유인 세션",
      "userText": "선택. 비어 있거나 공백뿐이면 AI 를 호출하지 않는다. 길이 상한 미정(AT-06)",
      "quickAnswers": "선택. 칩 코드 목록(PHOTO_FOCUS | QUIET_SCENERY | REST_OFTEN | LUNCH_KOREAN | SKIP_TODAY, 대소문자 정확히). 모르는 코드·빈 값은 400. 중복은 허용(멱등)"
    }
  },
  "responses": {
    "200": {
      "success": true,
      "data": {
        "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
        "themeId": 1,
        "region": "NAEJANGSAN",
        "purpose": "단풍 구경",
        "companion": "부모님",
        "foodPref": "한식",
        "date": "2026-10-17",
        "durationType": "DAY_TRIP",
        "departurePoint": "전주시 덕진구",
        "departureLat": 35.847,
        "departureLng": 127.13,
        "availableTimeStart": "08:00",
        "availableTimeEnd": "18:00",
        "transport": "PRIVATE_CAR",
        "maxWalkLevel": "NORMAL",
        "travelStyle": "사진 위주",
        "restLevel": "OFTEN",
        "extractionFailed": false
      },
      "error": null
    },
    "200ExtractionFailed": {
      "success": true,
      "data": {
        "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
        "themeId": 1,
        "region": "NAEJANGSAN",
        "purpose": "단풍 구경",
        "companion": "부모님",
        "foodPref": "한식",
        "date": "2026-10-17",
        "durationType": "DAY_TRIP",
        "departurePoint": "전주시 덕진구",
        "departureLat": 35.847,
        "departureLng": 127.13,
        "availableTimeStart": "08:00",
        "availableTimeEnd": "18:00",
        "transport": "PRIVATE_CAR",
        "maxWalkLevel": "NORMAL",
        "travelStyle": "사진 위주",
        "restLevel": null,
        "extractionFailed": true
      },
      "error": null
    },
    "400": {
      "sessionIdMissing": { "success": false, "data": null, "error": { "code": "INVALID_REQUEST", "message": "sessionId: ..." } },
      "invalidValue": { "success": false, "data": null, "error": { "code": "INVALID_REQUEST", "message": "요청 값이 올바르지 않습니다." } }
    },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "SESSION_NOT_FOUND", "message": "조건 세션을 찾을 수 없습니다." } }
  }
}
```

### A.2 `docs/contracts/user.profile.get.json`

```json
{
  "id": "USR-02",
  "description": "내 프로필 조회. path userId 는 토큰의 sub(본인)와 같아야 한다(다르면 403). 프로필이 아직 없으면(첫 방문) 404 가 아니라 200 이고 data 의 7개 키가 모두 null 이다(200NoProfile). 일부 필드만 null 일 수 있다. 조회는 프로필을 만들지 않는다. updatedAt 의 오프셋 표기는 +09:00 이 아니라 Z 일 수 있으니 파싱해서 쓴다.",
  "request": {
    "method": "GET",
    "path": "/api/v1/users/{userId}/profile",
    "pathVariables": { "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3" },
    "headers": { "Authorization": "Bearer <accessToken (본인)>" },
    "body": null
  },
  "responses": {
    "200": {
      "success": true,
      "data": {
        "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3",
        "staminaLevel": "LIGHT",
        "travelStyle": "힐링,사진",
        "foodPref": "한식",
        "mobilityPref": "PRIVATE_CAR",
        "interests": "역사,문화,사진",
        "updatedAt": "2026-10-09T10:30:00+09:00"
      },
      "error": null
    },
    "200NoProfile": {
      "success": true,
      "data": {
        "userId": null,
        "staminaLevel": null,
        "travelStyle": null,
        "foodPref": null,
        "mobilityPref": null,
        "interests": null,
        "updatedAt": null
      },
      "error": null
    },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "USER_NOT_FOUND", "message": "사용자를 찾을 수 없습니다." } }
  }
}
```

### A.3 `docs/contracts/user.profile.put.json`

```json
{
  "id": "USR-03",
  "description": "내 프로필 수정(전체 교체). 프로필이 없으면 새로 만들고 있으면 갱신한다. 요청에 없는 필드는 null 로 저장된다(부분 수정 아님): 바꾸지 않을 값도 다시 보내야 한다. 모든 필드가 선택이라 {} 도 200 이며 5개 필드를 모두 null 로 저장한다. path userId 는 토큰의 sub(본인)와 같아야 한다(다르면 403). 같은 사용자에게 여러 번 호출해도 프로필은 1개이다. staminaLevel 은 LIGHT | NORMAL | ACTIVE, mobilityPref 는 PRIVATE_CAR | PUBLIC_TRANSPORT(단체버스 GROUP_BUS 는 삭제돼 400). travelStyle·interests 는 쉼표로 구분한 자유 텍스트이다. 정의되지 않은 필드는 무시한다. 응답은 USR-02 와 같은 모양이다.",
  "request": {
    "method": "PUT",
    "path": "/api/v1/users/{userId}/profile",
    "pathVariables": { "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3" },
    "headers": {
      "Authorization": "Bearer <accessToken (본인)>",
      "Content-Type": "application/json"
    },
    "body": {
      "staminaLevel": "LIGHT",
      "travelStyle": "힐링,사진",
      "foodPref": "한식",
      "mobilityPref": "PRIVATE_CAR",
      "interests": "역사,문화,사진"
    },
    "validation": {
      "staminaLevel": "선택. LIGHT | NORMAL | ACTIVE 또는 null",
      "travelStyle": "선택. 쉼표 구분 자유 텍스트(어휘 미확정)",
      "foodPref": "선택. 자유 텍스트",
      "mobilityPref": "선택. PRIVATE_CAR | PUBLIC_TRANSPORT 또는 null (GROUP_BUS 는 400)",
      "interests": "선택. 쉼표 구분 자유 텍스트"
    }
  },
  "responses": {
    "200": {
      "success": true,
      "data": {
        "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3",
        "staminaLevel": "LIGHT",
        "travelStyle": "힐링,사진",
        "foodPref": "한식",
        "mobilityPref": "PRIVATE_CAR",
        "interests": "역사,문화,사진",
        "updatedAt": "2026-10-09T10:30:00+09:00"
      },
      "error": null
    },
    "400": { "success": false, "data": null, "error": { "code": "INVALID_REQUEST", "message": "요청 값이 올바르지 않습니다." } },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "USER_NOT_FOUND", "message": "사용자를 찾을 수 없습니다." } }
  }
}
```

### A.4 `docs/contracts/user.prefill.json`

```json
{
  "id": "USR-04",
  "description": "재방문 프리필(D-3 폼 기본값). path userId 는 토큰의 sub(본인)와 같아야 한다(다르면 403). profile 은 프로필이 없으면 404 가 아니라 모든 필드가 null 인 객체이고(200FirstVisit), lastSession 은 본인이 만든 가장 최근 세션 1건이며 세션이 없으면 null 이다. lastSession 은 참고용이다: 이번 여행에서만 달라지는 값(동반자·날짜·출발 시각 등)을 그대로 폼에 복사하지 않는다. 조회만 하며 프로필·세션을 만들거나 바꾸지 않는다. lastSession 은 SES-01·SES-03 의 data 와 같은 17개 키이다.",
  "request": {
    "method": "GET",
    "path": "/api/v1/users/{userId}/prefill",
    "pathVariables": { "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3" },
    "headers": { "Authorization": "Bearer <accessToken (본인)>" },
    "body": null
  },
  "responses": {
    "200": {
      "success": true,
      "data": {
        "profile": {
          "userId": "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3",
          "staminaLevel": "LIGHT",
          "travelStyle": "힐링,사진",
          "foodPref": "한식",
          "mobilityPref": "PRIVATE_CAR",
          "interests": "역사,문화,사진",
          "updatedAt": "2026-10-09T10:30:00+09:00"
        },
        "lastSession": {
          "sessionId": "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34",
          "themeId": 1,
          "region": "NAEJANGSAN",
          "purpose": "단풍 구경",
          "companion": "부모님",
          "foodPref": "한식",
          "date": "2026-10-17",
          "durationType": "DAY_TRIP",
          "departurePoint": "전주시 덕진구",
          "departureLat": 35.847,
          "departureLng": 127.13,
          "availableTimeStart": "08:00",
          "availableTimeEnd": "18:00",
          "transport": "PRIVATE_CAR",
          "maxWalkLevel": "NORMAL",
          "travelStyle": "사진 위주",
          "restLevel": "OFTEN"
        }
      },
      "error": null
    },
    "200FirstVisit": {
      "success": true,
      "data": {
        "profile": {
          "userId": null,
          "staminaLevel": null,
          "travelStyle": null,
          "foodPref": null,
          "mobilityPref": null,
          "interests": null,
          "updatedAt": null
        },
        "lastSession": null
      },
      "error": null
    },
    "401": { "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요합니다." } },
    "403": { "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "접근 권한이 없습니다." } },
    "404": { "success": false, "data": null, "error": { "code": "USER_NOT_FOUND", "message": "사용자를 찾을 수 없습니다." } }
  }
}
```

- `session.refine.json`의 `400.sessionIdMissing.message`(`"sessionId: ..."`)는 형식 예시다(실제 문구는 Bean Validation 기본 메시지이며 로케일에 따라 다르다). 테스트는 `code`와 `sessionId` 포함 여부만 비교한다(AC-G4, AC-L4). 나머지 오류 메시지는 `ErrorCode.defaultMessage()`와 정확히 같다.
- `200NoProfile`·`200FirstVisit`의 `profile` 객체는 `null`이 아니라 7키가 모두 `null`인 객체다(AC-I2, AC-K2).
- `updatedAt` 값은 예시이며 테스트는 시각 형식(파싱 가능)만 확인하고 값은 비교하지 않는다.
- 네 파일은 JSON 문법 검사를 통과했다(작성 시 확인).
