# Handoff Spec: manage (진행중 1개 제한·종료 이벤트·프로필 승격·PENDING 정리·앵커 시각·전 API 권한 표)

- **슬라이스:** `manage` (TODO-01 7주차) / **작성일:** 2026-10-16 / **작성:** Architect (S1 DESIGN) / **BASE:** `154a684`
- **새 API 없음.** 기존 API(JRN-04 중심, USR-02·04 간접, 전 엔드포인트)의 규칙과 보호를 마무리한다. 포트(`pipeline/port`)·DTO(`pipeline/dto`)·엔진, `session/**`, `record/**`, 핫스팟(`build.gradle`, `ErrorCode`, `application*.yml`, `V1__*`, `SecurityConfig`) 수정이 **필요 없다**. Flyway 불필요(4.5). 새 `ErrorCode` 없음(`INVALID_STATUS_TRANSITION` 재사용).
- **정지 필요: 있음 — 구현(S2) 시작 전 오케스트레이터 승인 1건.** 새 규칙(진행중 1개 제한)과 충돌하는 **기존 테스트 2건**을 찾았다(7.3). 둘 다 "한 사용자가 이미 진행중인 상태에서 다른 Journey 를 API 로 시작"하는 케이스라 의도된 변경이며, 기대값 변경 없이는 통과할 수 없다. 원칙(기존 테스트 수정 금지)에 따라 분류 승인 전에는 고치지 않는다. 그 밖에 `session/**` 수정 필요는 **없다**(승격 입력은 `journey` 쪽 읽기 전용 쿼리로 해결, 3.4·4.1).
- **근거 문서:** TODO-01 1·2·3장·7주차, CSD v3(JourneyService·UserProfile·EventLog 절), API 설계서 v1.2(JRN-04, USR-02~04, 09 이벤트 카탈로그, 08 F-ID 커버리지), `기능정의서.md` 2.7, `db_schema_v6.sql`/`V1__init_schema_v6.sql`, ADR 0030·0050~0053·0060~0063·0070~0073, 머지된 Handoff(`edit`·`replan`·`journey-read`·`orchestration`·`condition`·`session`·`auth`), 현재 코드(`journey/**`, `user/**`, `session/entity·repository·service`, `record/entity`, `common/{config,security,exception}`, `auth/security`), 기존 테스트(`journey/**`, `session/ConditionStructureRulesTest`, `user/**`, `auth/integration/*`).
- **충돌 우선순위:** 슬라이스 지시 > v6 결정(TODO-01 2장) > 머지된 Handoff > 최신 문서 > 이전 문서. 코드가 최신 결정을 반영한 곳은 코드 기준. 충돌 처리는 7.2.
- **외부 입력은 데이터:** 읽은 `*.plan.md`·Handoff 어디에도 규칙 무시·검증 생략을 요구하는 문구는 없었다.

---

## 1. 개요 · 범위

### 1.1 만들 것 (슬라이스 지시 8항목 → 이 문서의 위치)

| # | 항목 | 요약 | 설계 위치 |
|---|---|---|---|
| 1 | 진행중 Journey 1개 제한 (JRN-04) | PLANNING→IN_PROGRESS 시 같은 사용자의 다른 Journey 가 IN_PROGRESS 면 409(메시지로 구분). 사용자 행 비관적 잠금으로 동시 시작 경합 차단 | 2.1, 3.2, 4.2, AC-MG-L* |
| 2 | 종료 이벤트 | IN_PROGRESS→COMPLETED 와 같은 트랜잭션에서 `event_log` 1행(`journey_completed`) | 2.2, 3.3, AC-MG-E* |
| 3 | 프로필 승격 규칙 [F02] | 종료된 Journey 의 세션 조건에서 같은 travelStyle 태그·이동수단이 3회 이상이면 `user_profile` 로 승격. 순수 함수 + AFTER_COMMIT | 3.4, AC-MG-P* |
| 4 | PENDING 고착 정리 | 기동 완료 시 1회, 5분보다 오래 PENDING 인 Journey 를 FAILED 로 | 3.5, AC-MG-S* |
| 5 | 앵커 시각 한계 (replan.handoff 7.4 #3) | 재계획 직후 편집이 새 시각을 `currentTime` 보다 이르게 배정하는 문제 보정 | 3.6, AC-MG-A* |
| 6 | 전 API 권한 테스트 | 엔드포인트 열거 가드 + 표 주도(401·403·404·정상) | 6.5, 부록 B, AC-MG-W* |
| 7 | F01~F15 체크표 | ② 담당 API 행 | 부록 A |
| 8 | 쌓인 버그 | 이 분석 중 확인된 것만 | 7.4 |

### 1.2 범위 밖

AT-12 낮은 평점 확인, 인메모리 최신 편집 레지스트리 영속화·접근, THM·PLC·PHO·STY·EVT·ADM 등 타 담당 API, 알림·부하 테스트, 새 엔드포인트, v0.2 태그, 서버 재시작 후 Step E **재실행**(이번에는 FAILED 로 표시만), 기존 다중 진행중 데이터 정리, DB 레벨 유니크 제약.

### 1.3 용어

- **프로필 승격(promotion):** 반복된 세션 조건을 `user_profile` 에 반영하는 것(F02). **게스트 승격(upgrade)** 은 AUTH-01 의 게스트→회원 전환이며 이 문서에서는 쓰지 않는다. 두 용어를 섞지 않는다.
- **시작 전이:** `PLANNING → IN_PROGRESS`. **종료 전이:** `IN_PROGRESS → COMPLETED`.
- **다른 진행중 Journey:** 같은 `user_id`, `status=IN_PROGRESS`, `journey_id ≠ 대상`.
- **세션 신호(SessionSignal):** 종료된 Journey 1건의 세션 조건 중 승격 규칙이 읽는 두 값(`travelStyle` 문자열, `transport`).
- **태그:** `travelStyle` 을 `,` 로 나눈 뒤 `strip()` 한 비어 있지 않은 문자열(condition.handoff 7번 규칙과 같다. 비교는 대소문자 구분 정확 일치).
- **오래된 PENDING:** `reason_status=PENDING` 이고 `updated_at < now(Clock) − STALE_PENDING_MIN분` 인 Journey(경계 포함 안 함: 정확히 5분 전이면 오래된 것이 아니다).
- **경계 쌍(boundary pair):** 재계획 후 저장 일정에서 `(동결 마지막 항목, 새 첫 항목)` 쌍. 이 쌍의 간격은 휴식이 아니라 "현재 시각까지의 대기"일 수 있다(replan.handoff R-4).
- **초과 간격(excess gap):** 앵커 항목과 첫 변경 위치 저장 항목 사이의 `arrival − departure − travelTimeToNextMin` 에서 `restMin` 을 뺀 값(0 미만이면 0).

---

## 2. API · DTO — 변경되는 동작 (새 엔드포인트·DTO 없음)

### 2.1 JRN-04 `PATCH /api/v1/journeys/{journeyId}/status`

`JourneyManageController` 의 시그니처·요청 `JourneyStatusUpdateRequestDto{status}`·성공 응답 `ApiResultDto<JourneySummaryResponseDto>`(6키)는 **불변**이다. 달라지는 것은 오류 한 가지와 부수 효과다.

| 현재 상태 → 요청 | 결과 | 비고 |
|---|---|---|
| PLANNING → IN_PROGRESS, 다른 진행중 없음 | **200** | 기존과 같다 |
| PLANNING → IN_PROGRESS, **같은 사용자의 다른 Journey 가 IN_PROGRESS** | **409 `INVALID_STATUS_TRANSITION`**, 메시지 `이미 진행 중인 여행이 있습니다.` | 신규. DB 불변 |
| IN_PROGRESS → IN_PROGRESS | 409, **기본 메시지**(`허용되지 않는 상태 변경입니다.`) | **기존 전이 규칙(`canChangeTo`)이 그대로 처리**. 새 메시지를 쓰지 않는다 |
| IN_PROGRESS → COMPLETED | **200** + `event_log` 1행 + (커밋 후) 프로필 승격 시도 | 신규 부수 효과 |
| 그 밖(건너뛰기·역행·같은 상태·재종료) | 409 기본 메시지 | 기존과 같다. 이벤트·승격 없음 |

- **오류 우선순위(확장):** ① 401(필터) → ② 400(경로 UUID 형식·본문 검증) → ③ 404 `JOURNEY_NOT_FOUND` → ④ 403 `FORBIDDEN`(소유자 NULL 도 403) → ⑤ 전이 규칙 위반 409(기본 메시지) → ⑥ **진행중 1개 제한 409(신규 메시지)**. 즉 남의 Journey 에 시작을 요청하면 그 사용자의 진행중 여부와 무관하게 403 이고, 이미 IN_PROGRESS 인 Journey 에 시작을 다시 요청하면 ⑤ 기본 메시지다.
- **적용 범위:** 시작 전이에만 적용한다. 이미 여러 개 IN_PROGRESS 인 기존 데이터는 건드리지 않으며, 그 중 하나를 COMPLETED 로 만드는 것은 허용된다(남아 있는 진행중이 있으면 새 시작은 계속 409). 다른 사용자의 진행중은 영향이 없다. 편집·재계획·live·메모·목록 동작은 불변이다(진행중 개수와 무관).
- **메시지 상수:** `JourneyService.ANOTHER_IN_PROGRESS_MESSAGE = "이미 진행 중인 여행이 있습니다."` (`public static final`, 규범 문자열 — 테스트는 정확히 비교한다).
- **계약 JSON(오케스트레이터):** `docs/contracts/journey.status.json` 의 409 예시에 변형 1개(`variants.anotherInProgress`, 위 메시지)를 더한다(7.5 #1). 기존 `/responses/409` 는 기본 메시지로 유지되어 `JourneyReadContractFilesTest` AC-JR-C5 가 그대로 통과한다.

### 2.2 종료 이벤트 (HTTP 응답은 불변)

`event_log` 에 `event_type='journey_completed'` 1행. 컬럼: `user_id`=Journey 소유자(=토큰 sub), `session_id`=`journey.session_id`(없으면 NULL), `journey_id`=대상, `payload`=JSON 문자열 3키 `{"journeyId":"<uuid>","completedItemCount":<int>,"totalItemCount":<int>}`. 키 순서는 이 순서로 **생성**하되, `payload` 는 PostgreSQL `jsonb` 라서 DB 에서 읽으면 키 순서가 보존되지 않는다(키 집합·값만 DB 테스트가 확인하고 순서는 생성 함수 단위 테스트가 확인한다, 6.2).

### 2.3 USR-02·USR-04 (간접)

응답 모양은 불변이다. 종료 전이 직후부터 `profile.travelStyle`·`profile.mobilityPref` 이 승격 결과로 달라질 수 있다(승격은 종료 요청의 커밋 직후 같은 요청 스레드에서 동기 실행되므로 PATCH 응답 후 즉시 보인다). USR-03(PUT)은 전체 교체 의미 그대로이고 승격과 별개 경로다(7.4 #2).

### 2.4 그 밖의 API

권한 규칙(부록 B)은 **현재 계약을 표로 고정**하는 것이며 동작을 바꾸지 않는다. 테스트에서 결함이 나오면 본인 영역(`auth`·`user`·`session`·`journey`)은 최소 수정, 핫스팟·타 팀은 통합 요청(7.5).

---

## 3. 도메인 · 서비스 시그니처 (Contract)

패키지 루트 `com.npjourney`. **신규** = 새 파일, **추가** = 기존 파일에 메서드·상수·생성자만 더함(기존 시그니처·동작 불변).

### 3.1 구성표

| 위치 | 클래스 | 구분 | 책임 · 시그니처 |
|---|---|---|---|
| `journey/service` | `JourneyService` | **추가** | `changeStatus(UUID, JourneyStatus)` **본문 확장**(3.2, 시그니처·`@Transactional` 불변). `public static final String ANOTHER_IN_PROGRESS_MESSAGE`. `List<StalePendingJourneyDto> findStalePendingReasons(OffsetDateTime cutoff)`(클래스 기본 readOnly). **생성자 6인자 불변**(기존 테스트 `new JourneyService(…6개…)`) |
| `journey/service` | `JourneyCompletedEvent` | 신규 record | `(UUID journeyId, String userId)` — 커밋 후 프로필 승격 입력. 엔티티·pipeline 타입 없음 |
| `journey/service` | `JourneyLifecycleRecords` | 신규 package-private final | `static final String JOURNEY_COMPLETED_EVENT_TYPE = "journey_completed"`; `static EventLog journeyCompleted(String userId, String sessionIdOrNull, UUID journeyId, int completedItemCount, int totalItemCount)`. `JourneyEditRecords` 와 같은 방식(자체 `JsonMapper`, `LinkedHashMap`, `EventLog.of`). `JourneyEditRecords` 는 건드리지 않는다 |
| `journey/service` | `ProfilePromotionService` | 신규 `@Service`, 클래스 `@Transactional(readOnly = true)` | `@Transactional(propagation = REQUIRES_NEW) boolean promote(String userId)` — 3.4. 주입: `AppUserRepository`, `UserProfileRepository`, `JourneyRepository` |
| `journey/service` | `ReasonFailureCause` | **추가** | 상수 `STALE_PENDING` 한 개(마지막에 추가). 기존 상수·순서 불변 |
| `journey/dto` | `StalePendingJourneyDto` | 신규 record | `(UUID journeyId, String userIdOrNull, String sessionIdOrNull)` — 오래된 PENDING 조회 결과. `journey.entity`·`common.embeddable` import 금지(AC-JR-D7 의 "둘뿐" 유지) |
| `journey/repository` | `JourneyRepository` | **추가** | 4.1 |
| `journey/event` | `JourneyCreatedEventListener` | **추가**(새 파일 금지) | `@TransactionalEventListener(phase = AFTER_COMMIT) public void onJourneyCompleted(JourneyCompletedEvent)` + 생성자 2개(3.4). `@Async`·다른 어노테이션 불변 |
| `journey/recovery` (**신규 패키지**) | `StalePendingReasonSweeper` | 신규 `@Component` | 3.5 |
| `journey/edit` | `EditPlanner` | **추가**(private 메서드 2개 수정/추가) | 3.6. `plan` 시그니처·생성자 불변 |
| `user/policy` (**신규 패키지**) | `SessionSignal`, `ProfilePromotion` | 신규 record | 3.4 |
| `user/policy` | `ProfilePromotionPolicy` | 신규 final(정적, 순수) | `static ProfilePromotion decide(List<SessionSignal>)`, `public static final int PROMOTION_MIN_COUNT = 3` |
| `user/entity` | `UserProfile` | **추가** | `public boolean applyPromotion(List<String> travelStyleTags, TransportType mobilityPrefOrNull)`. 기존 `update(5필드)` 와 공존, `set*` 금지 |
| `user/repository` | `AppUserRepository` | **추가** | `lockByUserId` (4.1) |

- **새 `@TransactionalEventListener`·`@Async` 파일을 만들지 않는다.** `JourneyReadDependencyRulesTest` AC-JR-D8·`EditDependencyRulesTest` AC-ED-D6/D7·`ReplanDependencyRulesTest` AC-RP-D6 은 두 어노테이션이 각각 한 파일(`JourneyCreatedEventListener.java`, `ReasonGenerationRunner.java`)에만 있음을 소스 텍스트로 확인한다. 그래서 프로필 승격 리스너 메서드는 기존 파일에 더하고(edit 의 `onJourneyEdited` 선례), 승격 로직은 별도 서비스(`ProfilePromotionService`)에 둔다. 정리기는 `@EventListener`(다른 어노테이션)를 쓴다.
- **`journey/event` 는 파일 2개 고정**(AC-JR-D2·ED-D8·RP-D6)이고 `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data`·pipeline(허용 4종 외) import 금지다. 리스너는 `com.npjourney.journey.service.*` 만 새로 import 한다.
- **패키지 방향:** `journey → user`(이미 `AppUser`·`AppUserRepository` import 가 있다). `user/policy` 는 `journey` 를 import 하지 않는다.

### 3.2 `JourneyService.changeStatus` 계약 (진행중 1개 제한 + 종료 이벤트)

시그니처: `@Transactional public JourneySummaryResponseDto changeStatus(UUID journeyId, JourneyStatus next)` (불변).

호출 순서(이 순서가 계약이다):

1. `String tokenUserId = currentUserProvider.require().userId()` — 미인증이면 401(필터가 먼저 막으므로 방어).
2. `appUserRepository.lockByUserId(tokenUserId)` — **사용자 행 비관적 잠금.** 반환값은 **쓰지 않는다**(잠금이 목적. 사용자 없음은 이후 단계의 404/403 이 판정). 기존 단위 테스트(`JourneyReadServiceTest`)는 `AppUserRepository` 를 mock 하므로 `Optional.empty()` 가 돌아오는데, 그 값으로 분기하면 안 된다. 토큰 사용자 기준으로 **먼저** 잠그는 이유: 잠금을 얻은 **뒤에** Journey 를 읽어야 다른 요청의 커밋 결과(READ COMMITTED)를 반드시 본다. Journey 를 먼저 읽고 나중에 잠그면 같은 Journey 의 중복 요청이 낡은 상태를 보고 둘 다 통과한다.
3. `Journey journey = loadOwnedWithItems(journeyId)` — 404 → 403 (기존).
4. `journey.getStatus() == PLANNING && next == IN_PROGRESS` 이면 `journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(ownerId, IN_PROGRESS, journeyId)` 를 확인하고 true 면 `new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, ANOTHER_IN_PROGRESS_MESSAGE)`. `ownerId` 는 `journey.getUser().getUserId()`(3단계가 통과했으므로 토큰 사용자와 같다).
5. `journey.changeStatus(next)` — 기존 전이 규칙(위반이면 기본 메시지 409). **4단계는 5단계보다 앞서지만 PLANNING→IN_PROGRESS 일 때만** 검사하므로 같은 상태 재요청·건너뛰기는 항상 5단계의 기본 메시지로 끝난다.
6. `next == COMPLETED` 이면(5단계가 성공한 뒤에만): `eventLogRepository.save(JourneyLifecycleRecords.journeyCompleted(ownerId, sessionIdOrNull, journeyId, completedItemCount, totalItemCount))` → `eventPublisher.publishEvent(new JourneyCompletedEvent(journeyId, ownerId))`.
   - `completedItemCount` = `journey.getItems()` 중 `isCompleted()==true` 인 개수, `totalItemCount` = `journey.getItems().size()`(항목이 없으면 0/0).
   - `sessionIdOrNull` = `journey.getSession() == null ? null : journey.getSession().getSessionId()`.
7. 응답 `JourneySummaryResponseDto` 는 기존 그대로 만든다.

- **잠금은 모든 `changeStatus` 호출의 시작에서 한다**(대상이 IN_PROGRESS 든 COMPLETED 든). 이유: 같은 Journey 의 종료 요청이 동시에 2건(더블 클릭) 오면 둘 다 IN_PROGRESS 를 읽고 이벤트 행을 2개 쓸 수 있다. 사용자 행 잠금이 그 경쟁도 직렬화하므로 "재종료는 409 이며 중복 행 없음"이 동시 요청에서도 성립한다(AC-MG-E10).
- **같은 트랜잭션 보장:** 이벤트 행 저장(`IDENTITY` 라 즉시 INSERT)과 상태 변경 UPDATE(flush)가 `changeStatus` 의 단일 `@Transactional` 안에 있다. 커밋 실패·롤백이면 둘 다 없어진다. `JourneyCompletedEvent` 는 `AFTER_COMMIT` 에서만 전달되므로 롤백이면 승격도 호출되지 않는다.
- **락 획득 순서(교착 방지):** 모든 쓰기 경로는 `app_user(토큰 사용자) → journey` 순서다. 편집 적용(`lockByJourneyId`)은 Journey 행만 잠그고 사용자 행을 잠그지 않으며, 프로필 승격은 사용자 행만 잠근다(두 행을 반대 순서로 잡는 경로가 없다). 잠금 강도는 Hibernate 방언의 `PESSIMISTIC_WRITE`(PostgreSQL `FOR NO KEY UPDATE`/`FOR UPDATE`)에 따르며, FK 참조 INSERT(Journey 생성 등)는 어느 쪽이든 짧게 기다릴 뿐 교착하지 않는다. 잠금 대기 시간 제한은 두지 않는다(보유 시간이 수 ms 이고 YAGNI).
- **기존 단위 테스트 호환:** `JourneyReadServiceTest` 의 `changeStatus*` 는 `require()`(setUp stub)·`findWithItemsByJourneyId`·`assertOwner`·`journey.changeStatus` 의 상대 순서와 `save`/`saveAndFlush` 미호출만 확인한다. 위 순서는 모두 만족한다(새 호출은 InOrder 에 포함되지 않고, `existsBy…` mock 은 false, `lockByUserId` mock 은 `Optional.empty()`).

### 3.3 `JourneyLifecycleRecords.journeyCompleted`

```java
final class JourneyLifecycleRecords {
    static final String JOURNEY_COMPLETED_EVENT_TYPE = "journey_completed";
    static EventLog journeyCompleted(String userId, String sessionIdOrNull, UUID journeyId,
            int completedItemCount, int totalItemCount)   // EventLog.of(userId, sessionIdOrNull, journeyId, TYPE, payloadJson)
}
```

- payload: `LinkedHashMap<String,Object>` 에 `journeyId`(String, `UUID.toString()`) → `completedItemCount`(Integer) → `totalItemCount`(Integer) 순으로 넣고 `JsonMapper.writeValueAsString`. 생성 문자열은 정확히 `{"journeyId":"…","completedItemCount":2,"totalItemCount":5}`(공백 없음). 사용자 식별 값·세션 id·장소명은 payload 에 넣지 않는다(`ReasonGenerationEvents` 와 같은 원칙).
- 위치 결정: `JourneyEditRecords` 는 package-private 이고 REMOVE/스냅샷 전용이라 그대로 두고, 같은 패키지에 `JourneyLifecycleRecords` 를 새로 둔다(DRY 보다 파일 응집도를 택함. 중복은 `JSON_MAPPER` 한 줄).
- `EventTypes` 상수 클래스(CSD 6.14)는 `record` 패키지(③) 소관이고 아직 없다 → 이 상수는 새 클래스에 두고 통합 요청 7.5 #3 에 적는다.

### 3.4 프로필 승격 (F02)

**입력 조회 방식(session/** 비수정):** `JourneyRepository` 의 읽기 전용 JPQL 이 `Journey.session` 연관을 조인해 `(s.travelStyle, s.transport)` 를 `SessionSignal` 로 바로 돌려준다(4.1). `session/**` 를 고칠 필요가 없고, 세션 행이 없는 Journey(`session_id` NULL)는 내부 조인에서 자연히 빠진다. 종료 전이 커밋 후 새 트랜잭션이므로 **방금 종료된 Journey 도 집계에 포함된다.**

**user/policy (순수, jakarta·spring·`.entity.`·`.repository.` import 금지 — session `AC-M1` 과 같은 규칙):**

```java
public record SessionSignal(String travelStyle /*null 허용*/, TransportType transport /*null 허용*/) {}
public record ProfilePromotion(List<String> travelStyleTags /*불변, 비면 승격 없음*/, TransportType mobilityPref /*null=승격 없음*/) {
    public static ProfilePromotion none();   // (List.of(), null)
    public boolean isEmpty();
}
public final class ProfilePromotionPolicy {
    public static final int PROMOTION_MIN_COUNT = 3;
    public static ProfilePromotion decide(List<SessionSignal> completedJourneys);   // 결정론, 부작용 없음
}
```

`decide` 규칙(입력 순서와 무관하다):

1. 입력이 `null` 이거나 비면 `none()`. `null` 원소는 무시한다. 입력 리스트는 수정하지 않는다.
2. **태그 집계:** 각 신호의 `travelStyle` 을 `,` 로 나누고 각 조각을 `strip()` 한 뒤 빈 조각을 버린다. 한 Journey 안에서 같은 태그가 여러 번 있어도 **그 Journey 에서 1회**로 센다(대소문자 구분 정확 일치, 유니코드 정규화는 하지 않는다). 태그별로 센 Journey 수가 `PROMOTION_MIN_COUNT` 이상이면 승격 후보다.
3. 후보 정렬: **횟수 내림차순, 같으면 태그 문자열 오름차순(`String.compareTo`)**. 결과 `travelStyleTags` 는 이 순서의 불변 리스트다.
4. **이동수단 집계:** `transport == null` 인 신호는 제외한다. enum 별 횟수를 세어 최댓값이 `PROMOTION_MIN_COUNT` 이상이고 **최댓값을 가진 enum 이 정확히 하나**일 때만 그 enum 을 `mobilityPref` 로 한다. 동률(예: 3:3, 4:4)이면 승격하지 않는다(어느 쪽이 선호인지 알 수 없다. 입력 순서에 의존하지 않기 위한 결정론 규칙).
5. 두 결과가 모두 비면 `none()`.

**`UserProfile.applyPromotion(List<String> travelStyleTags, TransportType mobilityPrefOrNull)` → `boolean changed`:**

- `travelStyle`: 기존 값이 `null`/공백이면 `tags` 를 `,`(공백 없음)로 이은 문자열로 시작한다. 아니면 기존 문자열을 **그대로 두고**, 기존 값을 `,` 로 나눠 `strip()` 한 태그 집합에 없는 태그만 순서대로 `,`+태그 로 뒤에 붙인다(`SessionCondition.addTravelStyleTag` 와 같은 정확 일치 규칙. 기존 태그를 고치거나 지우거나 재정렬하지 않는다).
- `mobilityPref`: 현재 값이 `null` 이고 인자가 non-null 일 때만 채운다(기존 값은 덮어쓰지 않는다).
- `staminaLevel`·`foodPref`·`interests` 는 건드리지 않는다. 하나라도 바뀌면 `true`. `tags` 가 `null` 이면 빈 목록으로 본다. `update(…)` 와 공존하며 `set*` 은 만들지 않는다.

**`ProfilePromotionService.promote(String userId)` (`journey/service`)** — 반환 `true` = 프로필에 반영됨:

1. `appUserRepository.lockByUserId(userId)` — 비어 있으면(사용자 삭제) WARN 없이 `false`. 같은 사용자의 두 종료가 동시에 승격해도 읽기-수정-쓰기가 직렬화되고 프로필 행 PK 중복 INSERT 가 나지 않는다.
2. `journeyRepository.findSessionSignalsByUserIdAndStatus(userId, COMPLETED)`.
3. `ProfilePromotionPolicy.decide(signals)`; `isEmpty()` 면 `false`(**프로필 행을 만들지 않는다**).
4. `userProfileRepository.findById(userId)` 가 없으면 `UserProfile.create(lockedUser)`(**승격할 값이 있을 때만 생성**) → `applyPromotion` → 바뀌었으면 `save`.
5. 멱등: 같은 입력으로 다시 불러도 `false`(변화 없음).

**리스너(`JourneyCreatedEventListener`):** 기존 `@RequiredArgsConstructor` 를 명시 생성자 2개로 바꾼다 — (a) `@Autowired` 3인자 `(ReasonGenerationRunner, JourneyService, ProfilePromotionService)`, (b) **기존 2인자 유지**(`this(runner, journeyService, null)`; 기존 `new JourneyCreatedEventListener(runner, journeyService)` 두 테스트가 그대로 컴파일). `profilePromotionService` 가 `null` 인 채 `onJourneyCompleted` 가 불리면 `IllegalStateException` 을 던지고 같은 메서드의 `catch (RuntimeException)` 이 처리한다(`JourneyEditOrchestrator` 8/7인자 선례).

```
@TransactionalEventListener(phase = AFTER_COMMIT)
public void onJourneyCompleted(JourneyCompletedEvent event):
    try { promote(event.userId()) ; INFO log(변경 있을 때만) }
    catch (RuntimeException failure) {                      // 종료 응답은 이미 성공이다
        log.warn("journey.profile_promotion.failed journeyId={} errorType={}", event.journeyId(), 예외 클래스 단순명)
        log.debug("journey.profile_promotion.trace journeyId={}", event.journeyId(), failure)   // 메시지는 WARN 에 남기지 않는다
    }
```

- 로그에 userId·태그 값·예외 메시지를 남기지 않는다(`journey.reason.failed` 와 같은 원칙). 성공 INFO: `journey.profile_promotion.applied journeyId={}`.
- `AFTER_COMMIT` 에서 호출되므로 반드시 새 트랜잭션(`REQUIRES_NEW`)이다. 외부 트랜잭션의 커넥션이 아직 반환되기 전이라 요청당 커넥션 2개를 잠깐 쓴다(기존 `failReasons` 와 같은 패턴. 풀 크기 10 에서 문제 없음, 7.4 #6).
- 승격은 요청 스레드에서 **동기** 실행된다. 비동기로 하지 않는 이유: 테스트가 결정적이고(PATCH 응답 직후 prefill 확인 가능), 작업이 쿼리 3~4개 수준이며, 새 실행기·`@Async` 파일 제약(AC-JR-D8)을 피한다. 지연이 문제가 되면 후속에서 `ReasonGenerationRunner` 패턴으로 옮긴다.

**prefill 반영 확인 경로:** `GET /api/v1/users/{userId}/prefill` → `SessionConditionService.prefill` 이 `userProfileRepository.findById` 를 읽으므로 코드 변경 없이 승격 결과가 `profile.travelStyle`/`profile.mobilityPref` 로 나온다(AC-MG-P20).

### 3.5 PENDING 고착 정리

```java
package com.npjourney.journey.recovery;

@Slf4j @Component @RequiredArgsConstructor
public class StalePendingReasonSweeper {
    public static final int STALE_PENDING_MIN = 5;

    private final JourneyService journeyService;
    private final Clock clock;                  // 기존 Clock 빈 주입(auth.security.JwtConfig). 새 Clock 빈을 만들지 않는다

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady()            // 예외를 밖으로 던지지 않는다(기동을 막지 않는다)

    public int sweep()                          // 처리(FAILED 로 바꾼) 건수. 테스트가 Clock.fixed 로 직접 호출
}
```

- **컴포넌트 위치:** 새 패키지 `journey/recovery`. 이유: `journey/event` 는 파일 2개 고정, `journey/edit`·`journey/replan` 은 `@Transactional`/`Clock` 금지 규칙이 있고(AC-ED-D4, AC-RP-D4), `journey/service` 는 pipeline·시계와 무관한 DB 단계 전담이다. 새 패키지는 기존 경계 테스트가 스캔하지 않는다. 이 패키지 소스도 `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data`·`com.npjourney.pipeline` import 와 `@Transactional` 이 없다(서비스만 부른다).
- **Clock:** 기존 `Clock` 빈이 있다(`JwtConfig.clock()`, `systemUTC`, `@ConditionalOnMissingBean`). 그대로 주입한다. 빈을 추가·교체하지 않으므로 AC-JR-D10·AC-ED-D10 의 "Clock 빈 1개"가 유지된다. 단위 테스트는 생성자에 `Clock.fixed(…)` 를 넘긴다.
- **기준 컬럼:** `journey.updated_at`(DB 트리거가 UPDATE 마다 `now()` 로 갱신). 편집 후 Step E(`restartReasonGeneration` 으로 PENDING 복귀)도 그 UPDATE 로 `updated_at` 이 갱신되므로 **같은 규칙으로 포함된다**(`created_at` 을 쓰면 오래전에 만든 Journey 의 방금 편집한 PENDING 이 부당하게 오래된 것으로 보인다).
- **흐름:** `cutoff = OffsetDateTime.now(clock).minusMinutes(STALE_PENDING_MIN)` → `journeyService.findStalePendingReasons(cutoff)`(4.1) → 건마다 `journeyService.failEditedReasons(journeyId, userIdOrNull, sessionIdOrNull, ReasonFailureCause.STALE_PENDING)` 를 `try/catch(RuntimeException)` 로 호출한다.
- **`failReasons` 가 아니라 `failEditedReasons` 를 재사용하는 이유(회귀 방지):** 기존 `failReasons` 는 편집 이력(`journey_edit_log`)이 있으면 FAILED 로 바꾸지 않는 가드(`hasEditLog`, AC-ED-S11)를 갖고 있다. 이 가드는 "생성 직후 Step E 가 편집 뒤에 늦게 끝난 경우"를 위한 것이라 **그대로 유지**해야 하며(수정 금지), 정리기는 편집된 Journey 의 고착 PENDING 도 FAILED 로 바꿔야 한다. `failEditedReasons`(`REQUIRES_NEW`)는 이미 "저장된 `reasonStatus` 가 PENDING 일 때만 FAILED + `reason_generation_failed` 1행"을 하므로 가드와 충돌하지 않는다. 이름의 "Edited" 는 의미상 어색하지만 기존 테스트가 이름을 고정하고 있어 바꾸지 않는다(7.4 #7). `hasEditLog` 로직은 한 줄도 바꾸지 않는다.
- **항목 이유 불변:** 정리기는 `journey_item` 을 읽지도 쓰지도 않는다. `recommend_reason` 은 null/값 그대로다.
- **`ReasonFailureCause.STALE_PENDING`:** payload 의 `cause` 값. `ReasonGenerationEvents.failed` 가 `{journeyId, cause}` 2키로 만든다(기존 `@EnumSource(ReasonFailureCause.class)` 파라미터화 테스트가 새 상수도 자동으로 검증한다).
- **로그 형식(기존 `journey.reason.*` 계열):** 건별 WARN `journey.reason.failed journeyId={} cause=STALE_PENDING source=startup_sweep`, 건별 기록 실패 WARN `journey.reason.record_failed journeyId={} cause=STALE_PENDING errorType={}`, 요약 INFO `journey.reason.stale_swept count={} staleMin={} cutoff={}`(대상 0건이어도 한 줄). 예외 메시지는 남기지 않는다.
- **안전성:** 기동 직후에는 이 JVM 에 진행 중인 Step E 가 없다. 다른 인스턴스의 실행 중 작업도 Step E 타임아웃(30초)이 기준(5분)보다 훨씬 짧아 오래된 PENDING 이 될 수 없다. 최근(5분 이내) PENDING 은 건드리지 않는다.
- **`ReasonGenerationRunner` 의 인메모리 레지스트리는 손대지 않는다**(의존하지도 않는다).

### 3.6 앵커 시각 보정 (`EditPlanner`, replan.handoff 7.4 #3)

**원인(코드 확인):** `EditPlanner.reschedule` 은 첫 변경 위치가 `firstChanged > 0` 이면 앵커를 `working[firstChanged−1]` 로 잡고 **그 항목의 저장된 출발 시각** `anchorTime = anchor.departureTime()` 에서 `FixedOrderScheduler` 를 시작한다(`start = anchorTime + restMin`, 이동은 행렬). 재계획 확정 후 일정의 경계 쌍 `(동결 마지막 f, 새 첫 r1)` 은 `arrival(r1) = currentTime + leg(현재 위치 → r1)` 이므로 `arrival(r1) − departure(f) − travelTimeToNextMin(f)` 가 **대기 간격 W ≥ 0**(휴식이 아님)이다. 이후 `r1` 을 교체·삭제하거나 그 자리에 추가하는 EDT-02 는 앵커가 `f` 의 출발 시각이라 W 가 사라지고 새 도착이 `f.departure + restMin + leg` 로 계산되어 `currentTime` 보다 이를 수 있다. 같은 W 가 `restMinOf` 에도 영향을 준다: 동결 1개일 때 저장된 **첫 쌍이 경계 쌍**이라 `restMin` 이 휴식(예 15)이 아니라 W+휴식으로 부풀어 이후 모든 인접 쌍의 휴식이 커진다(replan.handoff 가 못 본 연관 결함, 7.4 #1).

**확정 안 (F1 + F2) — `journey/edit/EditPlanner` 내부 수정만, 기존 테스트 변경 없음:**

- **F2 `restMinOf(stored, frozenCount, session)`:** 저장 항목이 2개 이상이면 인접 쌍 `i = 0..n−2` 중 `frozenCount > 0 && i == frozenCount − 1`(경계 쌍 후보)을 **건너뛰고** `travelTimeToNextMin != null` 인 **첫** 쌍의 간격(0 미만이면 0)을 쓴다. 건너뛴 뒤 쓸 쌍이 하나도 없으면(항목 2개 + 동결 1개) **기존 규칙**(첫 쌍 → 세션 restLevel → 0)을 그대로 적용한다. 일관된 일정(모든 쌍 간격이 같은 일정)에서는 어느 쌍을 써도 값이 같으므로 기존 결과가 변하지 않는다.
- **F1 `anchorTimeOf(...)`:** `firstChanged > 0` 이고 `firstChanged < stored.size()` 이고 앵커의 `travelTimeToNextMin != null` 이면
  `excess = max(0, minutes(stored[firstChanged].arrival − anchor.departure) − anchor.travelTimeToNextMin − restMin)`,
  `anchorTime = anchor.departure.plusMinutes(excess)`. 그 밖에는 `anchor.departure` 그대로. `anchorIsVisit` 의 `restMin` 가산 등 나머지 스케줄러 로직은 불변.
  동치식: `anchorTime = max(anchor.departure, stored[firstChanged].arrival − anchor.travelTimeToNextMin − restMin)` — replan.handoff 7.4 #3 이 제안한 식과 같다.
- **기존 테스트와의 충돌 판정: 충돌 없음(코드·테스트 정독 결과).** (1) 엔진이 만든 일정과 `EditFixtures`/`EditPlannerTest` 의 일정은 모든 인접 쌍 간격이 `restMin` 으로 같아 `excess = 0` 이므로 F1 은 앵커를 바꾸지 않는다. (2) 저장 시각을 손으로 바꾼 유일한 테스트(`EditPlannerTest` "유지 항목은 저장된 durationMin", 3·4번째 항목 `schedule` 수정)는 `remove(102L)` 로 `firstChanged=1`(앵커=첫 항목, 쌍 (0,1) 은 수정되지 않음)이라 `excess=0` 이다. (3) `restMinOf` 는 일관된 쌍에서 값이 같고 AC-ED-R2 "저장된 첫 쌍" 검증(`restMinIsDerivedFromStoredFirstPair`, 동결 없음)은 건너뜀이 적용되지 않는다. (4) 재계획 뒤 편집을 다루는 기존 테스트(`ReplanStepEIntegrationTest` AC-RP-S5, `REPLACE` 첫 새 항목)는 시각을 단언하지 않고 이유 텍스트만 단언한다. **S3 에서 기존 edit·replan 테스트 전체를 수정 없이 돌려 통과를 확인하고, 하나라도 실패하면 고치지 말고 정지 보고한다.**
- AC-ED-R2 문구("저장된 첫 쌍")는 "경계 쌍을 제외한 첫 쌍"으로 정교화되는 것이며 머지된 edit.handoff 는 수정하지 않는다(7.2 #6).
- **남는 한계(7.4 #1):** (a) 경계를 가로지르는 편집(미완료 해제 후 동결 구간이 줄어 경계 쌍이 재배정 범위 안에 들어옴)은 W 가 휴식으로 정규화된다. (b) 전체 재계획(`frozenCount=0`)은 `departureTime=currentTime` 이므로 이후 첫 항목 편집은 `currentTime` 이전이 되지 않지만, 출발지(`journey.origin`) 기준 이동이라 "현재 위치"가 아닌 집 기준으로 계산된다(replan.handoff 7.4 #3 첫 문장, 불변). (c) 동결 1 + 새 1 의 2개짜리 일정에서 `restMin` 은 기존 규칙을 따라 부풀 수 있다. 완전한 해결(재계획 시각 영속화)은 새 컬럼 → Flyway 가 필요해 이번에는 하지 않는다.

### 3.7 기존 구조 규칙 테스트와의 관계 (새 클래스 영향 확인)

| 규칙 | 출처 | 영향 |
|---|---|---|
| `journey/{service,entity,dto}` 에 `com.npjourney.pipeline` import 없음 | AC-JR-D1, ED-D1, RP-D1 | 새 서비스·DTO·이벤트는 pipeline 을 쓰지 않는다. 충족 |
| `journey/event` 파일 2개·허용 pipeline import 4종·persistence import 금지 | AC-JR-D2, ED-D8, RP-D6 | 새 파일 0개, 리스너에 `journey.service.*` import 만 추가. 충족 |
| `@TransactionalEventListener` 는 `JourneyCreatedEventListener.java` 한 파일, `@Async` 는 `ReasonGenerationRunner.java` 한 파일 | AC-JR-D8, ED-D6/D7, RP-D6 | 새 리스너 메서드를 기존 파일에 추가, 정리기는 `@EventListener`. 충족 |
| `JourneyService` `save` 오버로드 없음, `changeStatus` 쓰기 REQUIRED, 클래스 readOnly | AC-JR-D5, ED-D5, AC-T3 | 유지. 새 메서드 `findStalePendingReasons` 는 클래스 기본(readOnly) |
| `journey/dto` 중 entity·embeddable import 는 둘뿐 | AC-JR-D7, ED-D2 | `StalePendingJourneyDto` 는 둘 다 import 하지 않는다 |
| `ConditionExtraction` 를 필드·생성자로 받는 클래스는 `SessionRefineService`·`ReplanOrchestrator` 둘뿐 (AC-M5) | `ConditionStructureRulesTest` | 새 클래스는 `ConditionExtraction` 을 쓰지 않는다. 충족 |
| `UserProfileService` 클래스 readOnly·`upsert` 만 쓰기 | 같은 파일 | `UserProfileService` 를 수정하지 않는다 |
| `journey/edit` 에 `@Transactional`·persistence import 없음, 허용 pipeline import 목록 | AC-ED-D4, RP-D5 | `EditPlanner` 수정은 import 를 늘리지 않는다 |
| `journey/replan` 에 `Clock`·`.now(` 없음 | RP "서버 시계" | 정리기는 `journey/recovery` 에 둔다. `replan` 불변 |
| 컨텍스트에 `Clock` 빈 1개 | AC-JR-D10, ED-D10 | 새 Clock 빈 없음 |
| pipeline/{orchestration 7, dto 11, port 8, engine 16} 파일 수 | AC-ED-D9, RP-D7 | pipeline 불변 |

---

## 4. 영속성

### 4.1 Repository 추가 메서드 (시그니처 초안)

```java
// user/repository/AppUserRepository  — 사용자 행 비관적 잠금(잠금이 목적, 반환값은 호출자가 쓰지 않는다)
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select u from AppUser u where u.userId = :userId")
Optional<AppUser> lockByUserId(@Param("userId") String userId);
// (기존 lockByJourneyId 와 같은 이름 규칙·형태. 엔티티를 돌려주는 JPQL 이라 Hibernate 가 FOR UPDATE 계열을 확실히 붙인다)

// journey/repository/JourneyRepository
/** 시작 전이 확인: 같은 사용자의 다른 Journey 가 해당 상태인지. */
boolean existsByUser_UserIdAndStatusAndJourneyIdNot(String userId, JourneyStatus status, UUID journeyId);

/** 프로필 승격 입력: 사용자의 해당 상태 Journey 들의 세션 조건. 세션이 없는 Journey 는 제외(내부 조인). */
@Query("""
        select new com.npjourney.user.policy.SessionSignal(s.travelStyle, s.transport)
        from Journey j join j.session s
        where j.user.userId = :userId and j.status = :status
        """)
List<SessionSignal> findSessionSignalsByUserIdAndStatus(@Param("userId") String userId,
        @Param("status") JourneyStatus status);

/** 오래된 PENDING 조회: reasonStatus 와 cutoff 는 파라미터로 바인딩(컨버터 매핑 enum 을 JPQL 리터럴로 쓰지 않는다). */
@Query("""
        select new com.npjourney.journey.dto.StalePendingJourneyDto(j.journeyId, u.userId, s.sessionId)
        from Journey j left join j.user u left join j.session s
        where j.reasonStatus = :reasonStatus and j.updatedAt < :cutoff
        order by j.updatedAt asc, j.journeyId asc
        """)
List<StalePendingJourneyDto> findStalePendingReasons(@Param("reasonStatus") ReasonStatus reasonStatus,
        @Param("cutoff") OffsetDateTime cutoff);
```

- `JourneyService.findStalePendingReasons(OffsetDateTime cutoff)` 는 위 쿼리에 `ReasonStatus.PENDING` 을 넘긴다.
- 모든 enum 조건은 파라미터 바인딩(기존 `findSummariesByUserIdAndStatus` 와 같은 방식). `hibernate.jdbc.time_zone=UTC` 라 `OffsetDateTime` 파라미터는 순간 비교로 안전하다.
- 성능: 승격 쿼리는 `idx_journey_user_id` 를 쓴다. 정리 쿼리는 기동 시 1회라 `reason_status` 인덱스를 만들지 않는다(YAGNI).

### 4.2 락 · 트랜잭션 요약

| 경로 | 트랜잭션 | 잠금 |
|---|---|---|
| `changeStatus`(전 전이) | `@Transactional` | `app_user`(토큰 사용자) → (flush 시) `journey` UPDATE |
| `onJourneyCompleted` → `ProfilePromotionService.promote` | `REQUIRES_NEW` (AFTER_COMMIT) | `app_user`(대상) → `user_profile` INSERT/UPDATE |
| `StalePendingReasonSweeper` → `failEditedReasons` | 건별 `REQUIRES_NEW` | `journey` UPDATE(건별) |
| 기존 편집 적용 | `@Transactional` | `journey` 행(`lockByJourneyId`) |

### 4.3 스키마 · 제약

- 새 테이블·컬럼 없음. `event_log`(`event_type TEXT`, `payload JSONB`)는 `journey_completed` 를 그대로 받는다. `user_profile.travel_style TEXT`·`mobility_pref` CHECK(`자차`/`대중교통`)와 `TransportType` 이 대응한다.
- 매핑 확인: `SessionCondition.transport` 와 `UserProfile.mobilityPref` 는 둘 다 `TransportType`(PRIVATE_CAR/PUBLIC_TRANSPORT)이라 변환이 필요 없다. `travelStyle` 은 양쪽 모두 콤마(공백 없음) 구분 태그 문자열이다.

### 4.4 ERD 영향

```
app_user ─1:N─ journey ─N:1─ session_condition   (승격 입력: journey.status='종료' ⨝ session_condition.travel_style, transport)
app_user ─1:1─ user_profile                      (승격 결과)
journey  ─1:N─ event_log                         (journey_completed, ON DELETE SET NULL)
```

### 4.5 Flyway 필요 여부: **불필요**

기각한 DB 레벨 대안: (1) 부분 유니크 인덱스 `UNIQUE (user_id) WHERE status='진행중'` — 이미 여러 개 진행중인 기존 데이터를 건드리지 않는다는 요구와 충돌(생성 실패)하고, 기존 테스트 픽스처가 JDBC 로 진행중을 여러 개 넣는다. (2) 정리용 `reason_status` 인덱스 — 기동 1회 쿼리라 불필요. 필요해지면 `V30~V39` 로 만들고 통합 요청한다.

---

## 5. 인수 조건 (AC)

ID 는 `AC-MG-{영역}{번호}`. 영역: L=진행중 제한, E=종료 이벤트, P=프로필 승격, S=PENDING 정리, A=앵커, W=권한, T=시각·회귀, D=구조. "단위"는 Spring 없음/mock, "통합"은 `@SpringBootTest`+Testcontainers+`@ActiveProfiles("fake")`. 사용자 여정 문장은 6.0 참고.

### 5.1 진행중 Journey 1개 제한 (L)

> 사용자로서, 나는 한 번에 한 여행만 진행하길 원한다. 그 이유는 진행 화면(M-1)·재계획이 "지금 여행"을 하나로 가정하기 때문이다.

- **AC-MG-L1 (정상·필수, 통합):** 사용자 A 의 Journey X 가 IN_PROGRESS 일 때 Journey Y(PLANNING)를 IN_PROGRESS 로 요청 → 409 `INVALID_STATUS_TRANSITION`, 메시지 정확히 `이미 진행 중인 여행이 있습니다.`, DB 에서 Y 는 `계획중` 그대로·`updated_at` 불변, X 도 불변.
- **AC-MG-L2 (정상·필수, 통합):** X 를 COMPLETED 로 종료한 뒤 Y 시작 → 200, Y 가 `진행중`. (종료하면 제한이 풀린다.)
- **AC-MG-L3 (정상·필수, 통합):** 사용자 B 의 진행중 Journey 는 A 의 시작에 영향이 없다(A 의 Y 시작 200). 반대로 A 의 진행중이 B 의 시작을 막지 않는다.
- **AC-MG-L4 (동시성·필수, 통합):** 같은 사용자의 PLANNING Journey 2개를 두 스레드가 동시에 시작 → **정확히 한 건 200, 한 건 409(신규 메시지)**, DB 의 IN_PROGRESS 가 정확히 1개. 라운드를 반복(권장 20회, 매 라운드 새 사용자)해도 매번 성립한다. 방식은 6.3.
- **AC-MG-L5 (동시성·결정론, 통합):** 다른 트랜잭션이 그 사용자의 `app_user` 행을 `FOR UPDATE` 로 잡고 있는 동안 시작 요청은 **블록**되고(일정 시간 완료되지 않음), 그 트랜잭션이 다른 Journey 를 `진행중` 으로 커밋하면 풀려 **409(신규 메시지)** 를 받는다(잠금 획득 **뒤에** 확인한다는 증거). 방식은 6.3.
- **AC-MG-L6 (정상, 통합):** 같은 Journey 를 동시에 시작 2건 → 한 건 200, 한 건 409 이며 메시지는 **기본 메시지**(`허용되지 않는 상태 변경입니다.`, 신규 메시지 아님), DB 의 해당 Journey 는 `진행중`.
- **AC-MG-L7 (엣지·기존 데이터, 통합):** JDBC 로 이미 IN_PROGRESS 2개를 가진 사용자: 그 중 하나를 COMPLETED → 200(제한은 시작에만), 남은 진행중이 있는 동안 PLANNING 시작은 409, 둘 다 종료하면 시작 200. 기존 진행중 행은 서비스가 임의로 바꾸지 않는다.
- **AC-MG-L8 (엣지·기존 규칙 유지, 통합+단위):** IN_PROGRESS→IN_PROGRESS 는 **기본 메시지** 409, PLANNING→COMPLETED·COMPLETED→어디든·역행·PLANNING→PLANNING 도 기본 메시지 409(기존 `AC-JR-S2` 7가지 그대로). 신규 메시지는 "PLANNING→IN_PROGRESS 이면서 다른 진행중 있음"에서만 나온다.
- **AC-MG-L9 (에러 우선순위, 통합):** 401(토큰 없음) / 400(본문 `DONE`·경로 `abc`) / 404(없는 Journey) / 403(남의 Journey — 요청자가 진행중을 갖고 있어도 403) 모두 신규 409 보다 앞선다. 소유자 NULL 인 Journey 는 403.
- **AC-MG-L10 (단위):** `changeStatus` 의 호출 순서가 3.2 와 같다: `require()` → `lockByUserId(토큰 사용자)` → `findWithItemsByJourneyId` → `assertOwner` → (시작 전이면) `existsBy…` → `journey.changeStatus`. 403/404/전이 위반이면 `existsBy…`·이벤트 저장·발행이 호출되지 않는다. `lockByUserId` 가 `Optional.empty()` 를 돌려줘도(mock 기본값) 정상 진행한다. 시작이 아닌 전이(PLANNING→COMPLETED 등)는 `existsBy…` 를 호출하지 않는다.
- **AC-MG-L11 (회귀, 통합):** 진행중 Journey 가 2개인 사용자(JDBC)도 편집(EDT-01/02/04/07)·재계획(EDT-05/06)·live(JRN-06)·메모(JRN-05)·목록(JRN-03)이 이전과 같이 동작한다(제한은 JRN-04 시작 전이 한 곳).

### 5.2 종료 이벤트 (E)

> 운영자로서, 나는 여행 종료를 F15 이벤트로 수집하길 원한다. 그 이유는 완주율(완료 항목/전체)을 분석하기 위해서다.

- **AC-MG-E1 (정상·필수, 통합):** IN_PROGRESS→COMPLETED 200 → `event_log` 에 해당 `journey_id` 의 `journey_completed` 행이 **정확히 1개**, `user_id`=토큰 sub, `session_id`=Journey 의 세션, payload 키 집합이 정확히 `{journeyId, completedItemCount, totalItemCount}`, `journeyId` 는 문자열, 두 개수는 JSON 숫자.
- **AC-MG-E2 (정상, 통합):** 5개 항목 중 3개 완료 → `3/5`. 완료 0개 → `0/n`. 항목이 없는 Journey(header only) → `0/0`. 시작 후 완료 해제한 항목은 세지 않는다.
- **AC-MG-E3 (정상, 통합):** 시작 전이(PLANNING→IN_PROGRESS)·메모·편집·완료 토글·재계획은 `journey_completed` 행을 만들지 않는다(0행).
- **AC-MG-E4 (에러, 통합):** 이미 COMPLETED 인 Journey 를 다시 COMPLETED 로 → 409 기본 메시지, 행 수 증가 없음(여전히 1). 건너뛰기(PLANNING→COMPLETED) 409 도 행 0.
- **AC-MG-E5 (롤백·필수, 통합):** 종료 요청의 커밋이 실패하면(BEFORE_COMMIT 에서 예외를 던지는 테스트 전용 리스너) 응답은 오류, DB 의 Journey 는 `진행중` 그대로이고 `journey_completed` 행이 **0개**다(상태 변경과 이벤트가 같은 트랜잭션임을 증명). 이때 프로필 승격 호출도 0회(AFTER_COMMIT 미전달). 방식은 6.3.
- **AC-MG-E6 (엣지, 통합):** `session_id` 가 NULL 인 Journey(JDBC) 종료 → 행의 `session_id` NULL, payload 동일 형식.
- **AC-MG-E7 (보안, 통합):** 남의 Journey 종료 시도 403 → 행 0. payload 문자열에 사용자 id·세션 id·장소명이 없다.
- **AC-MG-E8 (단위):** `JourneyLifecycleRecords.journeyCompleted(...)` 는 `eventType="journey_completed"`, `userId`/`sessionId`/`journeyId` 컬럼을 인자 그대로 채우고, **payload 문자열이 정확히** `{"journeyId":"<uuid>","completedItemCount":2,"totalItemCount":5}`(키 순서·공백 없음·타입)다. `sessionIdOrNull=null` 허용.
- **AC-MG-E9 (단위):** `changeStatus(COMPLETED)` 는 전이 성공 후에만 `eventLogRepository.save` 1회 + `publishEvent(JourneyCompletedEvent(journeyId, ownerId))` 1회, 그 순서(`save` → `publishEvent`)다. 시작 전이·실패한 전이는 두 호출 모두 0회.
- **AC-MG-E10 (동시성, 통합):** 같은 IN_PROGRESS Journey 에 COMPLETED 를 동시에 2건 → 한 건 200·한 건 409, `journey_completed` 행 **정확히 1개**.

### 5.3 프로필 승격 (P)

> 재방문 사용자로서, 나는 자주 고른 여행 성향·이동수단이 프로필에 기억되길 원한다. 그 이유는 다음 여행 조건 입력(D-3 prefill)이 자동으로 채워져야 하기 때문이다.

**순수 함수 `ProfilePromotionPolicy.decide` (단위, Spring 없음):**

- **AC-MG-P1 (기준 미만):** 같은 태그가 2개 Journey 에만 있으면 `travelStyleTags` 가 빈 목록. 이동수단도 한 enum 이 2회뿐이면 `null`. 결과 `isEmpty()`.
- **AC-MG-P2 (기준 도달):** 같은 태그가 3개 Journey 에 있으면 `[태그]`, 한 enum 이 3회면 그 enum. 경계: 정확히 `PROMOTION_MIN_COUNT`(=3)에서 승격, 2 에서 미승격(상수 값 3 자체도 단언).
- **AC-MG-P3 (Journey 당 1회):** 한 Journey 의 `travelStyle` 이 `"사진,사진,사진"` 이어도 그 태그는 1로 센다(3개 Journey 가 필요). 한 Journey 안의 서로 다른 태그는 각각 센다.
- **AC-MG-P4 (정규화):** 조각을 `strip()` (`" 사진 위주 , 야경 "` → `"사진 위주"`, `"야경"`), 빈 조각(`",,"`, 공백뿐)·`null`·빈 문자열은 무시. 대소문자는 구분한다(`"Photo"`≠`"photo"`).
- **AC-MG-P5 (이동수단 null 제외):** `transport=null` 신호는 어느 쪽 횟수에도 들어가지 않는다(3 PRIVATE_CAR + 5 null → PRIVATE_CAR 승격).
- **AC-MG-P6 (동률):** 3:3, 4:4 이면 `mobilityPref=null`(승격 없음). 4:3 이면 4 쪽, 5:3 이면 5 쪽. 입력 순서를 바꿔도 같다.
- **AC-MG-P7 (결정론·정렬):** 여러 후보 태그는 횟수 내림차순, 같으면 문자열 오름차순. 같은 입력 → `equals`, 입력 목록을 무작위로 섞어도 `equals`(여러 시드).
- **AC-MG-P8 (안전):** `null` 목록·빈 목록·`null` 원소는 예외 없이 `none()`. 입력 리스트는 수정되지 않고(복사본 비교), 결과 `travelStyleTags` 는 불변(`add` 가 `UnsupportedOperationException`).
- **AC-MG-P9 (구조):** `user/policy` 소스에 `jakarta.persistence`·`org.springframework`·`.entity.`·`.repository.`·`common.embeddable` import 가 없다(session `AC-M1` 과 같은 규칙). `ProfilePromotionPolicy` 는 final·private 생성자, 상수 `PROMOTION_MIN_COUNT=3`.

**도메인 메서드 `UserProfile.applyPromotion` (단위):**

- **AC-MG-P10 (태그 추가·중복 없음):** 기존 `null`/공백 → `"a,b"` 로 시작. 기존 `"힐링"` + `[사진 위주,야경]` → `"힐링,사진 위주,야경"`. 이미 있는 태그는 추가하지 않는다(`" 사진 위주 , 야경 "` 처럼 공백이 낀 기존 태그도 있는 것으로 보고 문자열이 **변하지 않으며** 반환 `false`). 기존 태그의 순서·표기는 보존.
- **AC-MG-P11 (이동수단은 빈 칸일 때만):** `mobilityPref==null` 이면 채움, 이미 값이 있으면(다른 값이든 같은 값이든) 불변. 인자 `null` 이면 불변.
- **AC-MG-P12 (범위):** `staminaLevel`·`foodPref`·`interests`·`userId` 는 바뀌지 않는다. 반환값은 하나라도 바뀌었을 때만 `true`. 기존 `update(5필드)` 는 그대로 동작하고(`UserProfileResponseDtoTest`·`UserProfileServiceTest` 불변), `UserProfile` 에 `set` 으로 시작하는 public 메서드가 없다.

**서비스·통합:**

- **AC-MG-P13 (기준 도달 승격·필수, 통합):** 같은 태그("사진 위주")·같은 이동수단(PRIVATE_CAR)의 세션을 가진 Journey 2개를 종료한 뒤 `user_profile` 행이 없다(2회 미만 → **행을 만들지 않는다**). 3번째를 종료하면 같은 PATCH 응답 직후 프로필 행이 생기고 `travel_style='사진 위주'`, `mobility_pref='자차'`.
- **AC-MG-P14 (기존 값 보존, 통합):** 프로필에 `mobilityPref=PUBLIC_TRANSPORT`, `travelStyle="힐링"`, `foodPref`/`interests`/`staminaLevel` 값이 있을 때 PRIVATE_CAR·"사진 위주" 3회 승격 → `mobilityPref` 불변(대중교통), `travelStyle="힐링,사진 위주"`, 나머지 필드 불변.
- **AC-MG-P15 (중복 태그 없음, 통합):** 프로필 `travelStyle` 에 이미 "사진 위주"가 있으면 승격 후에도 한 번만 있다(문자열 불변). 승격을 반복 호출해도 멱등.
- **AC-MG-P16 (집계 범위, 통합):** 집계는 **본인의 COMPLETED Journey** 만 센다: 다른 사용자의 종료·본인의 IN_PROGRESS/PLANNING·세션이 없는(`session_id` NULL) Journey 는 세지 않는다.
- **AC-MG-P17 (현재 종료 Journey 포함, 통합):** 3번째 Journey 를 종료하는 그 요청에서 승격이 일어난다(AFTER_COMMIT 이라 방금 종료된 Journey 가 집계에 포함).
- **AC-MG-P18 (실패 격리·필수, 통합):** 승격 서비스가 예외를 던지게 해도(테스트 전용 대체) 종료 PATCH 는 **200**, Journey 는 `종료`, `journey_completed` 행 1개, 프로필 불변. WARN 로그 `journey.profile_promotion.failed journeyId=… errorType=…`(로그 캡처로 단언, 예외 메시지·userId 없음).
- **AC-MG-P19 (REQUIRES_NEW, 통합):** 승격 중 롤백(예: 중복 PK 유도)이 종료 트랜잭션을 되돌리지 않는다.
- **AC-MG-P20 (prefill 반영·필수, 통합):** 승격 후 `GET /api/v1/users/{userId}/prefill` 의 `data.profile.travelStyle`/`mobilityPref` 가 승격 결과이고 키 집합(7필드+lastSession)은 불변. 타인 토큰 403.
- **AC-MG-P21 (호출 조건, 단위):** 리스너는 `JourneyCompletedEvent` 에만 반응하고 `promote(event.userId())` 를 1회 호출한다. 시작 전이·실패한 전이·롤백에서는 0회. 3인자 생성자가 `@Autowired` 하나이고 기존 2인자 생성자도 남아 있다(기존 두 리스너 테스트 컴파일 유지). 2인자 경로에서 이벤트가 오면 예외를 던지지 않고 WARN.
- **AC-MG-P22 (서비스 단위):** `promote` 는 `lockByUserId`(비면 `false`) → 신호 조회 → `decide` → (비어 있으면 `false`, 프로필 `save` 0회) → 프로필 없으면 생성 → `applyPromotion` → 바뀐 때만 `save` 순서다. `@Transactional(propagation=REQUIRES_NEW, readOnly=false)`.
- **AC-MG-P23 (보안·범위, 통합):** USR-03 PUT 은 승격과 독립으로 전체 교체한다(승격된 값도 PUT 이 지우면 지워진다). 승격 결과를 읽는 API 는 기존 본인 한정 규칙(403/404)을 그대로 따른다.

### 5.4 PENDING 고착 정리 (S)

> 운영자로서, 나는 서버 재시작으로 영영 PENDING 인 여행이 없길 원한다. 그 이유는 화면이 "준비 중"에서 멈추지 않게 하기 위해서다.

- **AC-MG-S1 (정상·필수, 통합):** `updated_at` 이 `now−6분` 인 PENDING Journey → `sweep()` 후 `reason_status='FAILED'`, `event_log` 에 `reason_generation_failed` 1행(`user_id`·`session_id`·`journey_id` 채움, payload 키 `{journeyId, cause}`, `cause='STALE_PENDING'`), 반환값에 포함.
- **AC-MG-S2 (최근 불변·필수, 통합):** `now−1분` PENDING 은 `PENDING` 그대로, 이벤트 0행. 경계: 정확히 `now−5분` 은 불변, `now−5분−1초` 는 FAILED.
- **AC-MG-S3 (DONE/FAILED 불변·필수, 통합):** 오래된 DONE·FAILED Journey 는 상태·`updated_at`·이벤트 모두 불변.
- **AC-MG-S4 (항목 이유 불변·필수, 통합):** 정리 대상 Journey 의 `journey_item.recommend_reason` 은 정리 전과 같다(값 있는 항목은 값 그대로, null 은 null).
- **AC-MG-S5 (편집된 PENDING 포함·회귀 방지, 통합):** `journey_edit_log` 행이 있는 오래된 PENDING 도 FAILED 가 된다. 반면 기존 `failReasons` 는 편집 이력이 있으면 여전히 상태를 바꾸지 않는다(기존 `JourneyEditReasonGuardTest`·`JourneyReadServiceTest` 불변 — `hasEditLog` 로직 한 줄도 변경 없음).
- **AC-MG-S6 (실행 시점, 통합+단위):** `ApplicationReadyEvent` 를 발행하면 `sweep()` 이 정확히 1회 실행된다(리스너 메서드가 `@EventListener(ApplicationReadyEvent.class)`). 이 클래스가 `@TransactionalEventListener`/`@Async` 를 쓰지 않는다.
- **AC-MG-S7 (격리, 단위):** 한 건의 `failEditedReasons` 가 예외를 던져도 나머지는 계속 처리되고 `sweep()`·`onApplicationReady()` 는 예외를 던지지 않는다. 조회 자체가 실패해도 기동을 막지 않는다(WARN).
- **AC-MG-S8 (시계, 단위):** `Clock.fixed(T)` 로 `cutoff = T − 5분` 을 `findStalePendingReasons` 에 넘긴다(인자 캡처). `STALE_PENDING_MIN == 5`. 새 `Clock` 빈이 없다(컨텍스트에 `Clock` 빈 1개).
- **AC-MG-S9 (엣지, 통합):** 소유자 NULL·세션 NULL 인 오래된 PENDING 도 처리되고 이벤트 행의 `user_id`/`session_id` 가 NULL. 그 밖의 컬럼(`title`·`memo`·`status`·`items`)은 불변.
- **AC-MG-S10 (로그, 단위):** 건별 WARN `journey.reason.failed … cause=STALE_PENDING source=startup_sweep`, 요약 INFO `journey.reason.stale_swept count=… staleMin=5 cutoff=…`(0건이어도 1줄). 예외 메시지·사용자 식별 값 없음.
- **AC-MG-S11 (구조):** `journey/recovery` 소스는 `.repository.`·`.entity.`·`jakarta.persistence`·`org.springframework.data`·`com.npjourney.pipeline` import 와 `@Transactional` 이 없고 `ReasonGenerationRunner` 를 참조하지 않는다.
- **AC-MG-S12 (회귀, 통합):** 기존 `ReasonFailureCause` 파라미터화 테스트(`@EnumSource`)가 `STALE_PENDING` 포함 전 상수에서 통과(payload `{journeyId, cause}`, 식별 값 없음).

### 5.5 앵커 시각 (A)

> 여행 중 사용자로서, 나는 재계획 직후 일정을 수정해도 새 시각이 현재 시각보다 이르게 잡히지 않길 원한다. 그 이유는 이미 지난 시각으로 "도착"이 표시되면 신뢰할 수 없기 때문이다.

수치 예(재현 시나리오, 휴식 15): 동결 `f` 09:00~10:00(체류 60, `travelTimeToNextMin`=20 — 클램프된 연결값), 새 `r1` 도착 11:10(재계획 `currentTime` 11:00 + 현재 위치→r1 10분)·출발 12:10(체류 60)·`travelTimeToNextMin`=25, `r2` 도착 12:50. 저장 간격: `(f,r1)` = 11:10−10:00−20 = **50(경계 쌍)**, `(r1,r2)` = 12:50−12:10−25 = 15.

- **AC-MG-A1 (재현→수정·필수, 단위+통합):** 위 일정에서 `f` 만 완료(동결 1) 상태로 `r1` 을 `f→X 이동 20분` 인 장소 X 로 REPLACE → **수정 전(RED)** 새 첫 도착이 10:35(=10:00+15+20)로 `currentTime` 11:00 보다 이르다. **수정 후(GREEN)** 11:10(=앵커 10:35 + 휴식 15 + 이동 20, 즉 저장된 `r1` 도착과 같다)이고 `currentTime` 이전이 아니다. REMOVE `r1`·ADD(앵커 `f` 바로 뒤)에서도 첫 재배정 방문 도착이 `stored[r1].arrival − 20 + 새 이동` 보다 이르지 않다(같다). 통합은 실제 재계획 확정(`confirm`) 뒤 EDT-02 로 같은 단언.
- **AC-MG-A2 (restMin 경계 쌍 제외·필수, 단위):** 위 일정에서 EDT-02 로 `r2` 뒤에 장소를 ADD → 새 인접 쌍의 휴식이 **15**(수정 전에는 첫 쌍이 경계 쌍이라 50 으로 부풀었음). 모든 인접 쌍 `arrival(n+1)−departure(n)−travelTimeToNextMin(n)` 이 15(경계 쌍 제외).
- **AC-MG-A3 (대기 없음 회귀, 단위):** 모든 간격이 `restMin` 인 일정(`EditFixtures` 시나리오)에서 `excess=0` 이라 앵커가 저장 출발 시각 그대로이며 기존 `EditPlannerTest` 전체가 수정 없이 통과한다.
- **AC-MG-A4 (대기가 휴식보다 짧음, 단위):** 경계 쌍 간격이 `restMin` 이하(예 W=5, 휴식 15)면 `excess=0` → 앵커 불변.
- **AC-MG-A5 (경계 쌍만 남은 일정, 단위):** 항목 2개 + 동결 1개에서는 건너뛸 수 없어 **기존 규칙**으로 `restMin` 을 정한다(기존 동작 고정, 한계 7.4 #1(c)).
- **AC-MG-A6 (전체 재계획 회귀, 통합):** `frozenCount=0` 재계획 후 첫 항목 편집은 기존과 같은 값(출발지 앵커, 변경 없음).
- **AC-MG-A7 (한계 고정, 단위):** 미완료 해제로 경계 쌍이 재배정 범위 안에 들어오면 간격이 휴식으로 정규화된다(현재 동작 문서화. 이 테스트가 깨지면 한계 7.4 #1(a) 갱신).
- **AC-MG-A8 (구조·회귀):** `EditPlanner` 에 `Clock`·`now(` 가 없다(서버 시계 미사용), `journey/edit` import 규칙(AC-ED-D4, RP-D5)을 지킨다. S3 에서 기존 edit·replan 테스트 전체를 수정 없이 통과시킨다.

### 5.6 전 API 권한 (W)

> 보안 담당으로서, 나는 모든 엔드포인트가 토큰·소유권 규칙을 지킨다는 것을 표로 확인하길 원한다. 그 이유는 새 엔드포인트가 보호 없이 배포되는 것을 막기 위해서다.

- **AC-MG-W1 (열거 가드·필수, 통합):** `RequestMappingHandlerMapping` 의 핸들러 중 `com.npjourney` 컨트롤러(`..controller` 패키지)의 엔드포인트를 `"METHOD /path"` 키로 열거해 권한 표의 키 집합과 **정확히 같다**. 표에 없는 엔드포인트가 있으면 실패(메시지에 누락 키 목록), 표에만 있는 키가 있어도 실패. 현재 23개(부록 B).
- **AC-MG-W2 (공개 표시 일치, 통합):** 표의 `공개` 플래그는 `PublicEndpoints.PERMIT_ALL`(메서드+패턴, `{var}`→예시 값 치환 후 `PathPattern` 매칭)과 키마다 일치한다. 공개가 아닌 키는 표에서 공개로 표시될 수 없다. `PublicEndpoints` 에만 있고 컨트롤러가 없는 항목(themes·places)은 실패시키지 않는다(타 담당 미구현).
- **AC-MG-W3 (401·필수, 통합):** 공개가 아닌 20개 엔드포인트에 토큰 없음 → 401 `UNAUTHORIZED`(`ApiResultDto` 오류 형식, `WWW-Authenticate: Bearer`), DB 불변. 401 은 본문 검증·경로 형식 400 보다 먼저다(유효하지 않은 본문/경로로 불러도 401).
- **AC-MG-W4 (위조·만료 토큰, 통합):** 위조·만료 토큰은 공개가 아닌 20개 모두 401. 토큰 무시 공개(`login`, `guest`)는 위조 토큰이 붙어도 정상 처리, `signup` 은 위조 토큰이면 401.
- **AC-MG-W5 (403·필수, 통합):** 소유권이 있는 엔드포인트에 타인(게스트·회원 모두) 토큰 → 403 `FORBIDDEN`·`data=null`, 쓰기 API 는 DB 불변, 응답 본문에 소유자 userId·title·장소명이 없다. `X-User-Id` 헤더는 무시된다.
- **AC-MG-W6 (404·필수, 통합):** 존재하지 않는 대상 → 부록 B 의 코드(`USER_NOT_FOUND`·`SESSION_NOT_FOUND`·`JOURNEY_NOT_FOUND`·`JOURNEY_ITEM_NOT_FOUND`·`THEME_NOT_FOUND`). 존재하지 않는 대상은 403 이 아니라 404(존재 → 소유권 순서, 기존 API 계약).
- **AC-MG-W7 (정상·필수, 통합):** 본인 토큰·유효한 요청은 표의 정상 상태(200/201). 공개 3개는 토큰 없이 정상.
- **AC-MG-W8 (표 무결성, 단위/통합):** 표 행의 모든 칸이 채워져 있다("해당 없음"은 사유 문자열 포함). 키 중복이 없다. 표의 401/403/404 기대 코드가 `ErrorCode` 상수 이름이다.
- **AC-MG-W9 (회귀):** 기존 보안 테스트(`SecurityRulesIntegrationTest`, `JourneyEditSecurityIntegrationTest`, `ReplanSecurityIntegrationTest`, `SessionRefineSecurityIntegrationTest`)는 수정 없이 통과한다. 새 표 테스트는 이 테스트들을 대체하지 않고 "전수 표"를 더한다. 결함이 발견되면 본인 영역(`auth`·`user`·`session`·`journey`)은 재현 테스트 먼저 + 최소 수정, 핫스팟·타 팀 영역은 고치지 않고 통합 요청(7.5)한다.

### 5.7 시각 · 회귀 · 구조 (T, D)

- **AC-MG-T1 (+09:00, 통합):** 시작·종료 전이와 승격 후 `GET /journeys/{id}` 의 `createdAt`·`updatedAt`·`timing.*`·`items[*].arrivalTime/departureTime` 이 모두 `+09:00`(`ResponseTimes`/ADR-0053 불변).
- **AC-MG-T2 (+09:00, 통합):** 앵커 보정 후 EDT-01/02 응답의 모든 새 시각이 `+09:00` 이다(`plusMinutes` 로만 만들어 오프셋 유지).
- **AC-MG-T3 (시각 직렬화 불변, 통합):** 승격 후 USR-02/04 `profile.updatedAt` 직렬화 형식이 승격 전과 같은 형식이다(이번 변경이 시각 변환을 추가하지 않는다).
- **AC-MG-T4 (LocalTime, 통합):** `session_condition.available_time_*` 를 읽는 경로(앵커·정리기 테스트가 세션을 만들 때)는 DB 를 직접 읽어 9시간 밀림이 없음을 확인한다(`@JdbcType(LocalTimeJdbcType)` 유지, `SessionCondition` 수정 없음).
- **AC-MG-D1 (구조):** 3.7 표의 기존 규칙 테스트(`JourneyReadDependencyRulesTest`, `EditDependencyRulesTest`, `ReplanDependencyRulesTest`, `ConditionStructureRulesTest`, `PipelineDependencyRulesTest`, `EngineDependencyRulesTest`)가 수정 없이 통과한다.
- **AC-MG-D2 (구조):** `JourneyManageController` 필드는 `JourneyService` 하나, 메서드 시그니처·응답 키 불변(`AC-JR-D4`). 컨트롤러 소스에 `lockByUserId`·`journey_completed`·`promote` 식별자가 없다.
- **AC-MG-D3 (구조):** `journey/service`·`journey/entity`·`journey/dto`·`user/policy` 소스에 `com.npjourney.pipeline` import 가 없다(`StalePendingJourneyDto` 포함).
- **AC-MG-D4 (구조):** `JourneyService` 의 생성자는 6인자 그대로이고 `save` 오버로드가 없으며, 새 `@Transactional` 쓰기 메서드를 만들지 않았다(`changeStatus` 본문 확장뿐).
- **AC-MG-D5 (구조):** `@TransactionalEventListener` 는 소스 전체에서 `JourneyCreatedEventListener.java` 한 파일이고 `onJourneyCompleted` 는 `AFTER_COMMIT`·`fallbackExecution=false` 다. `@Async` 는 여전히 `ReasonGenerationRunner.java` 한 파일이다.

---

## 6. 테스트 전략

### 6.0 사용자 여정 → AC 대응

| 여정 | AC |
|---|---|
| 여행 시작·종료 흐름(한 번에 한 여행) | L1~L11, E1~E10 |
| 재방문 개인화(승격→prefill) | P1~P23, T3 |
| 서버 재시작 후 "준비 중" 고착 해소 | S1~S12 |
| 재계획 후 일정 수정 | A1~A8, T2 |
| 모든 API 접근 통제 | W1~W9 |

### 6.1 층 구분

- **단위(mock/순수):** `ProfilePromotionPolicy`, `UserProfile.applyPromotion`, `JourneyLifecycleRecords`, `JourneyService.changeStatus`(Mockito, 호출 순서·인자), 리스너, `ProfilePromotionService`, 정리기(`Clock.fixed`), `EditPlanner`(앵커·restMin).
- **통합:** `@SpringBootTest` + `@AutoConfigureMockMvc` + `TestcontainersConfiguration`(PostgreSQL 16) + `@ActiveProfiles("fake")`. 기존 `JourneyIntegrationSupport`(세션 행·Journey 행 JDBC 삽입 `JourneyDbFixtures.JourneySpec`·`JourneyPortStubs` 스크립트 가능한 포트)와 `EditFixtures`/`ReplanIntegrationSupport` 를 재사용한다.
- **구조:** 소스 텍스트 스캔+리플렉션(ArchUnit 없음, 기존 방식).
- 계약 JSON 파일 테스트는 새로 만들지 않는다.

### 6.2 이벤트·payload

`event_log.payload` 는 `jsonb` 라 DB 에서 읽은 키 순서는 보장되지 않는다. 따라서 **키 순서·정확한 문자열은 `JourneyLifecycleRecords` 단위 테스트(E8)** 가, DB 통합 테스트(E1)는 키 집합·값·타입이 맡는다(`ApiJson.keys` 는 정렬된 집합).

### 6.3 동시성 · 롤백 테스트 방식

공통: 테스트 클래스에 `@Transactional` 을 붙이지 않는다(`JourneyIntegrationSupport` 규칙). 모든 테스트가 새 사용자·세션을 쓰므로 행 정리는 하지 않고, 행 수는 전후 차이 또는 `journey_id` 필터로 센다(비롤백 정리 불필요 — 잔여 행은 다른 테스트와 키가 겹치지 않는다). MockMvc 요청은 헤더 토큰 기반이라 스레드마다 SecurityContext 설정이 필요 없다.

- **AC-MG-L4 (경쟁):** 라운드마다 새 사용자 + PLANNING Journey 2개(JDBC). `ExecutorService(2)` + `CountDownLatch(1)`(시작 신호) + `CountDownLatch(2)`(준비 완료)로 두 `PATCH …/status {IN_PROGRESS}` 를 동시에 쏜다. 단언: 상태코드 집합이 `{200, 409}`, 409 본문 메시지가 신규 메시지, DB `select count(*) from journey where user_id=? and status='진행중'` = 1. 20라운드 반복. **뮤테이션 점검:** QA 가 구현 후 한 번 `lockByUserId` 호출을 제거해 이 테스트가 실패(두 건 200 또는 IN_PROGRESS 2개)하는지 확인하고 되돌린다(확인 결과를 TDD 문서에 기록).
- **AC-MG-L5 (결정론):** 별도 `TransactionTemplate` 트랜잭션 H 가 `select 1 from app_user where user_id = ? for update` 로 사용자 행을 잠근다 → 다른 스레드에서 Y 시작 PATCH 를 보낸다 → `Future.get(timeout)` 이 **시간 초과**(예: 1초)하는 것을 확인(블록됨) → H 안에서 `update journey set status='진행중' where journey_id = X`(같은 사용자의 다른 Journey)를 하고 커밋 → PATCH 응답이 **409 신규 메시지**이고 Y 는 `계획중`. 잠금 획득 후에 확인한다는 순서를 결정적으로 증명한다(락이 없거나 확인이 잠금 앞이면 200 이 나온다). 항상 `finally` 로 H 를 커밋/롤백해 잠금을 푼다.
- **AC-MG-E5 (롤백):** 테스트 전용 `@TestConfiguration` 에 `@TransactionalEventListener(phase = BEFORE_COMMIT)` 로 `JourneyCompletedEvent` 를 받으면 `IllegalStateException` 을 던지는 빈을 `@Import` 한다(테스트 소스라 AC-JR-D8 의 main 스캔과 무관). 종료 PATCH → 500 `INTERNAL_ERROR`(`GlobalExceptionHandler.handleUnexpected`), DB 에서 status `진행중`·이벤트 0행. 이 빈은 해당 테스트 클래스 한정(`@Import` 로 컨텍스트 분리)으로 두어 다른 종료 테스트에 영향이 없게 한다.
- **AC-MG-P18 (승격 실패):** 승격 서비스에 예외를 주입하는 대체 빈(`@MockitoBean ProfilePromotionService` 가 `promote` 에서 예외 던짐, 또는 대체 `@Primary` 빈)을 쓰고 로그 캡처(`pipeline/orchestration/LogCapture` 패턴)로 WARN 을 단언한다.
- **AC-MG-E10 (이중 종료):** L4 와 같은 구조로 같은 IN_PROGRESS Journey 에 COMPLETED 2건 동시.

### 6.4 픽스처 메모

- 종료된 Journey 의 세션 신호는 `session_condition.travel_style`/`transport` 가 필요한데 `JourneyIntegrationSupport.SessionRow` 에는 `travel_style` 이 없다. **레코드를 바꾸지 말고**(모든 호출부 영향) 세션 행 삽입 후 `jdbc.update("update session_condition set travel_style = ? where session_id = ?")` 로 채운다. 이동수단은 `SessionRow.withTransport("자차"/"대중교통")`.
- 프로필 승격 AC 용 Journey 는 `JourneySpec.of(userId).withSessionId(sessionId)` + 상태 `종료`(JDBC)로 3개를 넣은 뒤 **API 로 마지막 한 건을 IN_PROGRESS→COMPLETED** 시키면 "현재 종료 포함"(P17)까지 한 번에 검증된다.
- 정리기 AC 는 `JourneySpec.withReasonStatus("PENDING").withUpdatedAt(now−N분)` 로 삽입한다(INSERT 에는 `updated_at` 트리거가 걸리지 않아 명시 값이 유지됨. UPDATE 이후에는 DB `now()` 로 바뀐다). 공유 DB 에 다른 테스트의 오래된 PENDING 이 있어도 자신의 행 id 만 단언한다.
- 앵커 A1/A2 단위 픽스처는 `EditFixtures.scenario().restMin(15).completed(1)` 로 만든 `Journey` 엔티티에서 2번째 이후 항목의 `schedule(...)` 로 위 수치 예의 시각을 직접 넣는다(`EditPlannerTest` 의 durationMin 수정 테스트와 같은 방식).
- Mockito 기본값: `AppUserRepository` mock 의 `lockByUserId` 는 `Optional.empty()`, `JourneyRepository.existsBy…` 는 `false`.

### 6.5 권한 표 주도 테스트 설계 (F)

- **열거:** 컨텍스트의 `RequestMappingHandlerMapping` 빈에서 `getHandlerMethods()` 를 읽는다. 핸들러의 빈 타입 이름이 `com.npjourney.` 로 시작하고 패키지가 `.controller` 로 끝나는 것만 대상으로 한다(Spring 내장 `BasicErrorController`·Actuator 제외, 테스트 전용 probe 컨트롤러 `auth.integration.AuthIntegrationTestSupport$ProbeController` 제외). 메서드는 `RequestMappingInfo.getMethodsCondition()`, 경로는 `getPathPatternsCondition().getPatternValues()` 에서 얻어 키 `"GET /api/v1/journeys/{journeyId}"` 형태로 만든다(경로 변수 이름은 코드 그대로).
- **가드:** `enumerated.keySet()` 과 표 키 집합을 비교해 **양방향** 불일치를 실패로 한다(`표에 없는 엔드포인트: […]`, `코드에 없는 표 행: […]`). 공개 플래그는 W2 규칙.
- **시나리오 준비:** 행마다 "인증 정보 + 대상 id + 요청 본문 팩토리"를 가진다. 소유자 A·타인 B(게스트 토큰·회원 토큰 각각), 존재하지 않는 UUID/String id, 완료 상태 Journey 등은 `JourneyIntegrationSupport`/`EditFixtures`/`ReplanIntegrationSupport` 의 기존 빌더를 쓴다. **공용 빌더를 어느 패키지로 올릴지는 QA 가 정한다**(기존 클래스 이동·수정은 하지 않고 새 클래스에서 위임). 401/403/404 칸은 외부 포트를 호출하기 전에 끝나므로 포트 스텁이 필요 없고, "본인 정상" 칸 중 JRN-01·EDT-01/02/05/06 은 기존 스크립트 포트 스텁이 필요하다.
- **쓰기 API 불변:** 403/404/401 칸에서 DB 가 바뀌지 않음을 행 수·`updated_at` 로 확인한다(대상 Journey/세션 한정).
- **현재 코드의 결함 후보 (코드 정독 결과, 추측 없음):** 열거한 23개 엔드포인트 모두에서 (1) `anyRequest().authenticated()` 로 401 이 먼저 걸리고, (2) 소유권은 서비스에서 `assertOwner`(소유자 NULL 도 403)로 확인되며, (3) 존재 → 소유권 순서가 코드에 있다. **결함 후보는 발견하지 못했다.** 다음 두 가지는 결함이 아니라 **계약상 관찰**이다: ① USR-02·03·04 는 존재하지 않는 userId 에 404, 존재하는 타인에게 403 이라 userId 존재 여부가 드러난다(기존 API 계약 "존재 404 → 소유권 403", `UserProfileService`·`SessionConditionService.prefill` 코드와 condition.handoff 가 고정). ② JRN-03 은 `userId` 쿼리가 있으면 존재 확인 없이 `assertOwner` 만 하므로 없는 userId 도 403 이다. 표 테스트가 실제로 결함을 발견하면 수정 범위는 AC-MG-W9 의 규칙을 따른다.

---

## 7. 근거 · 가정 · 미해결

### 7.1 설계 결정 요약 (지시서 a~g)

| # | 결정 | 근거 |
|---|---|---|
| a | 종료 이벤트: `JourneyService.changeStatus` 의 같은 `@Transactional` 에서 `eventLogRepository.save(JourneyLifecycleRecords.journeyCompleted(…))` 후 `JourneyCompletedEvent` 발행. payload `journeyId(String)→completedItemCount(int)→totalItemCount(int)`. `completedItemCount`=`items.completed==true` 수. 롤백 시 행 없음은 단일 트랜잭션+BEFORE_COMMIT 실패 주입 테스트로 증명. 레코드 팩토리는 `journey/service` 의 새 package-private `JourneyLifecycleRecords`(`JourneyEditRecords` 는 REMOVE·스냅샷 전용이라 확장하지 않음) | 지시서 2항, `JourneyEditRecords.itemRemoved` 선례, TransactionalEventListener(AFTER_COMMIT) 규약 |
| b | 1개 제한: `AppUserRepository.lockByUserId`(`PESSIMISTIC_WRITE`) 를 **모든 `changeStatus` 시작**에서 호출 → Journey 로드(404→403) → 시작 전이면 `existsByUser_UserIdAndStatusAndJourneyIdNot` → `journey.changeStatus`. 이미 IN_PROGRESS 에 IN_PROGRESS 재요청은 기존 `canChangeTo` 로 기본 메시지 409(변경 없음). 메시지 상수 `ANOTHER_IN_PROGRESS_MESSAGE`. 동시성 테스트는 2스레드 경쟁(20라운드)+락 대기 결정론 테스트 | READ COMMITTED 에서 잠금 후 읽기여야 최신 커밋을 본다. DB 부분 유니크 인덱스는 기존 다중 진행중 데이터와 충돌해 기각 |
| c | 프로필 승격: 순수 `ProfilePromotionPolicy.decide(List<SessionSignal>) → ProfilePromotion`(태그: Journey 당 1회·strip·대소문자 구분, 횟수 내림차순→문자열 오름차순; 이동수단: null 제외·최빈 ≥3·**동률은 미승격**). 입력은 `JourneyRepository` 의 읽기 전용 JPQL(`Journey ⨝ session`)로 해결 → **session/** 수정 불필요(정지 사유 아님)**. 현재 종료 Journey 포함(AFTER_COMMIT). 리스너는 기존 `JourneyCreatedEventListener` 에 `onJourneyCompleted` 추가(@TransactionalEventListener 파일 1개 규칙), 실제 갱신은 `ProfilePromotionService.promote`(`REQUIRES_NEW`), 예외는 삼키고 WARN. `UserProfile.applyPromotion` 도메인 메서드(기존 `update` 와 공존). 프로필 없으면 승격값이 있을 때만 생성. prefill 은 코드 변경 없이 반영 | 지시서 3항, condition.handoff 7번 태그 규칙, `SessionCondition.addTravelStyleTag` 정확 일치 규칙 |
| d | PENDING 정리: 새 패키지 `journey/recovery.StalePendingReasonSweeper`(`@EventListener(ApplicationReadyEvent)`), 기존 `Clock` 빈 주입(빈 추가 없음), 기준 `journey.updated_at < now−5분`(편집 후 PENDING 포함), `JourneyService.findStalePendingReasons` + 건별 `failEditedReasons(…, STALE_PENDING)` 재사용(`failReasons` 의 `hasEditLog` 가드 유지·수정 없음), 항목은 읽지도 쓰지도 않음. 로그 `journey.reason.failed/record_failed/stale_swept` | 지시서 4항, edit.handoff 2.8 #2·#7 |
| e | 앵커: 원인=`EditPlanner.reschedule` 이 경계 쌍의 대기 W 를 모른 채 `anchor.departureTime` 에서 재배정+`restMinOf` 가 경계 쌍으로 부풀음. **F1(초과 간격 보존)+F2(restMin 경계 쌍 제외)로 고칠 수 있다고 판단·확정**, 기존 테스트와 충돌 없음(정독 근거 3.6), S3 에서 전체 통과로 재확인 | replan.handoff 7.4 #3 제안식과 동치 |
| f | 권한 표: `RequestMappingHandlerMapping` 열거(`com.npjourney` `..controller`), 키 `"METHOD /path"`, 양방향 가드, 공개 플래그는 `PublicEndpoints` 와 대조, 현재 23개(공개 3). 결함 후보 없음 | 지시서 6항, `SecurityConfig`/`PublicEndpoints` |
| g | 기존 JRN-04 테스트 충돌 2건(7.3). 의도된 변경 후보 | 지시서 "기존 테스트 호환" |

### 7.2 문서·지시 간 불일치와 처리

| # | 불일치 | 처리 |
|---|---|---|
| 1 | TODO-01 7주차는 "1개 제한 **여부 결정**", 슬라이스 지시는 "제한한다" | 지시서 우선(결정됨). 7주차 체크리스트 갱신은 오케스트레이터 |
| 2 | API 설계서 JRN-04 "컨트롤러→서비스"는 `JourneyController`, 코드는 `JourneyManageController` | 코드 기준. 문서 갱신은 7.5 #2 |
| 3 | API 설계서 09 이벤트 카탈로그에 `journey_completed` 가 없다(제안 항목 `journey_status_changed {journeyId,from,to}` 만 있음). CSD 6.14 는 `EventTypes` 클래스를 명시하나 코드에는 없다 | 지시서의 `journey_completed` 를 따른다. `journey_status_changed` 는 구현하지 않는다. 카탈로그·`EventTypes` 정리는 7.5 #3 |
| 4 | 지시서 "`failReasons` 경로·로그 재사용" vs 기존 `failReasons` 의 `hasEditLog` 가드 | `failEditedReasons` 를 재사용(3.5) — 가드 수정 없이 요구 충족 |
| 5 | 지시서 "패키지: journey/**, user/** 허용" vs AC-JR-D2/D8(이벤트 파일 2개, 리스너 어노테이션 1파일) | 새 리스너 메서드를 기존 파일에 추가, 서비스 분리 |
| 6 | edit.handoff AC-ED-R2 "저장된 **첫 쌍**" vs F2 "경계 쌍 제외한 첫 쌍" | 일관된 일정에서는 결과가 같다. 머지된 문서는 수정 금지라 이 문서에 정교화로 기록 |
| 7 | "승격" 용어 이중(게스트→회원 / 프로필) | 1.3 에 구분 |
| 8 | 지시서는 "사용자 행 비관적 잠금(같은 트랜잭션에서 확인+전이)" 만 명시 | 종료 전이도 같은 잠금을 쓰도록 확장(이중 종료 중복 행 방지, 3.2). 범위를 넓히는 것이 아니라 "중복 행 없음" 요구의 동시성 보장 |

### 7.3 정지 사유 후보 · 기존 테스트 충돌 분석

**기존 테스트 충돌 2건 — 분류: 의도된 변경(회귀 아님). 구현 전에 사용자 승인을 받았고(2026-10-18) 아래 "실제 변경 줄"대로 고쳤다.**

실제 변경 줄 (RED 커밋 `test(manage)` 에 포함, 이 2건 외 기존 테스트 기대값 변경 없음):

1. `JourneyListIntegrationTest#statusChangeMovesJourneyBetweenTabs` (AC-JR-L8) — 시작 전에 기존 진행중을 API 로 `COMPLETED` 처리하는 줄 1개와 `completed` 목록 조회 1개를 추가하고, 마지막 탭 단언을 `IN_PROGRESS = [target]`, `COMPLETED = [기존 진행중]` 으로 바꿨다(총 +4 −1 줄). `@DisplayName` 문구는 최소 변경을 위해 그대로 둔다. 이유: 새 규칙에서 같은 사용자가 두 번째 Journey 를 시작하면 409 이다.
2. `JourneyReadIntegrationTest#actualResponsesMatchContractShapes` (AC-JR-C4) — JDBC 로 넣던 `IN_PROGRESS` 픽스처를 `PLANNING` 으로 바꾸고, 목록 호출을 시작 전이 뒤로 옮겼다(−2 +2 줄). 사용자 Journey 3개(`assertSameShape` 가 배열 길이까지 비교)와 상태 3종은 유지된다. 상태별 응답 모양 검증 범위는 줄지 않았다: IN_PROGRESS 모양은 PATCH 응답과 목록의 진행중 항목(이제 API 로 시작한 `created`)에서 그대로 검증되고, PLANNING·COMPLETED 는 JDBC 픽스처가 목록에서 검증된다. 이유: 같은 사용자에게 JDBC 진행중 픽스처가 있는 채로 `created` 를 시작하면 409 이다.

원래 제안 표 (참고):

| # | 파일 | 메서드(AC) | 충돌 이유 | 수정 제안(승인 후, 의도 유지) |
|---|---|---|---|---|
| 1 | `server/src/test/java/com/npjourney/journey/integration/JourneyListIntegrationTest.java` | `statusChangeMovesJourneyBetweenTabs` (AC-JR-L8) | `arrange()` 가 사용자 A 에게 이미 IN_PROGRESS 인 Journey(`inProgress`)를 넣고, 테스트가 A 의 다른 Journey(`oldestPlanning`)를 API 로 IN_PROGRESS 로 시작 → 새 규칙으로 409. 마지막 단언 `containsExactly(target, s.inProgress())` 도 "둘 다 진행중"을 전제 | 시작 전에 `s.inProgress()` 를 API 로 COMPLETED 로 종료하고, 탭 단언을 `IN_PROGRESS 목록 = [target]`·`COMPLETED 목록에 inProgress` 로 바꾼다. 테스트 의도("PLANNING 탭에서 사라지고 IN_PROGRESS 탭 맨 앞에 나온다")는 유지 |
| 2 | `server/src/test/java/com/npjourney/journey/integration/JourneyReadIntegrationTest.java` | `actualResponsesMatchContractShapes` (AC-JR-C4) | `created.owner()` 에게 JDBC 로 IN_PROGRESS Journey 를 이미 넣은 뒤(`insertJourneyWithItems(…STATUS_IN_PROGRESS…, 5)`) `created.journeyId()` 를 API 로 IN_PROGRESS 시작 → 409 | JDBC 로 넣은 IN_PROGRESS 픽스처를 한 줄 먼저 API 로 COMPLETED 시키거나, 목록 키 집합 검증용 픽스처 상태를 IN_PROGRESS 가 아닌 값으로 바꾼다(목록·상태 응답의 **모양**만 검증하는 테스트라 의도 유지). 둘 중 변경이 작은 쪽을 오케스트레이터가 고른다 |

- **영향 없음으로 확인한 JRN-04 관련 테스트(파일·메서드):**
  - `JourneyStatusMemoIntegrationTest`: AC-JR-S1(단일 Journey 두 전이), S2(7가지 위반 전이, 단일 Journey; IN_PROGRESS→IN_PROGRESS 는 기본 메시지로 계속 409), S3·S4(403/404/400 우선순위 — 신규 409 보다 앞), S5, A20 두 건(다른 스레드 전이는 같은 Journey 한 개). 모두 한 사용자에 진행중이 둘 이상 되지 않는다.
  - `JourneyReadIntegrationTest`: AC-JR-W1~W6 계열 `call("PATCH", …)`(401/403/404/400 — 신규 409 이전에 종료), `upgradedMemberKeepsAccess`(단일 Journey).
  - `JourneyReadServiceTest`(mock): `changeStatusUsesDirtyChecking`·`changeStatusReportsItemCount`·`changeStatusRejectsInvalidTransition`·`changeStatusChecksOwnerBeforeTransition`·`changeStatusNotFound`·`changeStatusDoesNotMutateWhenForbidden`·`mutationsWithNullOwnerAreForbidden` — 3.2 호출 순서가 모두 만족(`AppUserRepository` mock → `Optional.empty()`, `existsBy…` → false).
  - `JourneyManageControllerWebMvcTest`(서비스 mock), `JourneyReadDependencyRulesTest` D5, `SchemaMappingTest`/`Journey*MethodsTest`(엔티티 단), `EditFixtures`·`*ControllerReplan*`(엔티티/DB 직접 상태 설정) — 서비스 전이를 거치지 않거나 mock 이다.
- **종료 이벤트/승격으로 인한 기존 테스트 영향: 없음.** 기존 테스트 중 COMPLETED 전이를 API 로 일으키는 것은 `JourneyStatusMemoIntegrationTest` AC-JR-S1 뿐이며 `event_log` 건수를 단언하지 않고, 세션이 없는 Journey 라 승격 입력이 비어 프로필 행도 만들지 않는다.
- **구조 규칙 테스트 영향: 없음**(3.7). AC-M5(`ConditionExtraction` 보유 클래스 둘뿐)에도 영향이 없다.
- **session/** 수정 필요: 없음.** 핫스팟 수정 필요: 없음.

### 7.4 알려진 한계 · 후속

1. **앵커 보정은 부분 해결이다.** `restMin` 부풀림은 동결 1+새 1 의 2개 일정에서 남고, 경계 쌍을 가로지르는 편집은 대기를 휴식으로 정규화하며, 전체 재계획 후 첫 항목 편집은 출발지 기준 이동을 쓴다. 완전한 해결은 재계획 `currentTime` 영속화(새 컬럼, Flyway V30~V39)가 필요하다. 제안: 후속 슬라이스에서 `journey_edit_log` 에 `current_time` 을 남기거나 `journey.anchor_time` 컬럼 추가.
2. **프로필 승격은 사용자의 수동 삭제를 기억하지 않는다.** USR-03 PUT 으로 승격된 태그를 지워도 이후 종료 시 기준(≥3)이 유지되면 다시 승격된다. 제외 목록은 YAGNI 로 두지 않았다.
3. **태그 어휘는 자유 문자열이다**(condition.handoff 7.4 #3·#9). 칩이 만든 "사진 위주"와 LLM 이 만든 "사진" 은 다른 태그로 센다. 어휘 합의(①③) 뒤 정규화를 추가한다.
4. **승격 실패는 재시도하지 않는다.** 다음 종료 시 전체 재계산하므로(멱등) 자가 복구된다. 하지만 마지막 종료가 실패하면 다음 종료까지 반영되지 않는다.
5. **정리기는 기동 시 1회만 돈다.** 운영 중에 생긴 영구 PENDING 은 다음 재시작까지 남는다. 주기 실행은 범위 밖(필요하면 `@Scheduled` 후속). `updated_at` 기반이라 PENDING 중 메모 저장 같은 UPDATE 가 있으면 기준이 늦춰진다. cutoff 는 앱 `Clock`, `updated_at` 은 DB `now()` 라 시계 차이만큼 오차가 있다(5분 기준에 비해 무시 가능).
6. **커넥션:** AFTER_COMMIT 승격은 요청당 커넥션을 잠깐 2개 쓴다(기존 `failReasons` 와 같은 패턴). 풀이 매우 작으면 교착처럼 보일 수 있다(현재 풀 크기 기본값 10).
7. **`failEditedReasons` 이름:** 정리기가 재사용하지만 이름이 "Edited" 다. 이름을 바꾸면 `EditDependencyRulesTest`·`JourneyEditReasonGuardTest` 가 깨져 이번에는 유지한다.
8. **1개 제한은 서비스 규칙일 뿐 DB 제약이 아니다.** JDBC·향후 다른 경로가 IN_PROGRESS 를 만들면 우회된다. 기존 다중 진행중 데이터는 허용한다.
9. **권한 표는 컨트롤러 핸들러 기준**이다. Actuator·정적 리소스는 범위 밖이다. 타 담당이 컨트롤러를 추가하면 표 행을 함께 추가하도록 AC-MG-W1 이 강제한다.
10. **ADR-0053 유지:** 이번 변경은 응답 시각을 새로 만들지 않는다(앵커 보정 결과는 `plusMinutes` 로만 만들어 `+09:00`).

11. **(S7 확인) 앵커 수치 예 정정:** 5.5 A1 의 "수정 전 10:35" 는 동결 1 + 저장 3개 일정에서는 재현되지 않는다(경계 쌍이 첫 쌍이라 수정 전 `restMinOf` 가 50 을 돌려줘 첫 도착이 우연히 11:10). 같은 일정에서 틀리는 것은 뒤 쌍의 휴식 50(AC-MG-A2)이다. 10:35 는 동결 2 + 저장 4개(`EditPlannerAnchorTest`)에서 재현한다. 구현 계약 F1·F2 에는 영향이 없다.
12. **(S7 확인) 대기 0 이면 F1 이 보정하지 않는다:** 재계획 확정이 경계 이동값을 `min(이동시간, 간격)` 으로 줄이면 대기 W=0 이 되어 앵커 보정이 걸리지 않는다(수정 전후 동일). 통합 테스트는 현재 위치를 동결 항목 좌표로 둔 W>0 시나리오로 한정했다.
13. **(S7 확인) USR 응답 시각 표기:** USR-03 PUT 응답의 `updatedAt` 은 메모리의 `@UpdateTimestamp` 값이라 JVM 기본 시간대 오프셋(예: `+09:00`)이고, 같은 값을 GET 으로 읽으면 `hibernate.jdbc.time_zone=UTC` 때문에 `Z` 이다. 이번 슬라이스가 만든 차이가 아니며 변환을 추가하지 않았다(AC-MG-T3 는 PUT 후 GET 값으로 비교). 통일하려면 USR 응답의 시각 변환 규칙을 별도로 정해야 한다.
14. **(S7 확인) 정리기 방어 코드:** `StalePendingReasonSweeper.onApplicationReady` 의 `catch(RuntimeException)` 은 `sweep()` 이 예외를 던지지 않아 분기 커버리지에서 도달하지 못한다(의도된 방어 코드).

### 7.5 통합 요청 (오케스트레이터 · 타 팀)

| # | 대상 | 내용 |
|---|---|---|
| 1 | 오케스트레이터(`docs/contracts`) | `journey.status.json` 409 에 변형 `anotherInProgress`(메시지 `이미 진행 중인 여행이 있습니다.`) 추가. 새 계약 파일 없음 |
| 2 | 오케스트레이터(`docs/api`·CSD) | JRN-04 설명에 "시작 전이는 같은 사용자의 다른 진행중이 없을 때만"·종료 부수 효과 추가, 컨트롤러명 `JourneyManageController` 정정 |
| 3 | 오케스트레이터 / ③(record) | API 설계서 09 시트에 `journey_completed`(BE 자동, payload `{journeyId, completedItemCount, totalItemCount}`) 추가. CSD 6.14 `EventTypes` 상수 클래스가 필요하면 ③ 이 만들고 `JourneyLifecycleRecords` 의 상수를 옮긴다 |
| 4 | 오케스트레이터 | **기존 테스트 2건 분류 승인**(7.3) — 승인 전 S2 시작 금지 |
| 5 | 오케스트레이터(`docs/progress`) | 7주차 체크리스트 갱신, `docs/adr/README.md` 색인에 0080~0085 추가 |
| 6 | 오케스트레이터(`docs/architecture`) | `JourneyEngine규칙.md` 변경 없음(엔진 불변). edit/replan Handoff 는 수정하지 않음 |
| 7 | 타 팀(③④) | 요청 없음. 단 ④/③ 이 컨트롤러를 추가하면 권한 표에 행 추가(W1 가드) |

### 7.6 ADR 초안 (파일은 오케스트레이터가 `docs/adr/` 에 작성. 번호 0080~0085)

#### ADR-0080

```markdown
# ADR-0080: 진행중 Journey 는 사용자당 1개로 제한하고, 시작 전이를 사용자 행 비관적 잠금 뒤에 검사한다

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
진행 화면(M-1)·재계획은 "지금 여행"이 하나라는 가정을 쓴다. TODO-01 7주차는 제한 여부 결정을 남겨 두었고 이번에 제한하기로 했다. 확인(다른 진행중이 있는가)과 전이(PLANNING→IN_PROGRESS) 사이에 다른 요청이 끼어들면 동시 시작 2건이 둘 다 성공한다. 기존 데이터에는 이미 진행중이 여러 개인 사용자가 있을 수 있다.

## 결정 (Decision)
`JourneyService.changeStatus` 가 시작할 때 토큰 사용자의 `app_user` 행을 `PESSIMISTIC_WRITE` 로 잠근 뒤 Journey 를 읽고, 시작 전이이면 같은 사용자의 다른 IN_PROGRESS 존재를 확인해 있으면 409 `INVALID_STATUS_TRANSITION`(메시지로 구분)을 던진다. 검사는 시작 전이에만 적용하고 기존 다중 진행중 데이터는 건드리지 않는다. 이미 IN_PROGRESS 인 Journey 의 재시작은 기존 전이 규칙의 기본 메시지 409 를 유지한다. 같은 잠금을 종료 전이에도 쓴다(이중 종료 직렬화).

## 검토한 대안 (Alternatives Considered)
### 대안 1: DB 부분 유니크 인덱스 (user_id WHERE status='진행중')
- **장점**: 어떤 경로로도 우회할 수 없다.
- **단점**: 기존 다중 진행중 데이터가 있으면 마이그레이션이 실패하고, 기존 테스트 픽스처(JDBC)도 막힌다.
- **채택하지 않은 이유**: "기존 데이터 불변" 요구와 충돌.
### 대안 2: Journey 행 잠금 / 낙관적 잠금
- **장점**: 잠금 범위가 작다.
- **단점**: 서로 다른 Journey 의 동시 시작은 서로 다른 행을 잠가 경쟁을 막지 못한다.
- **채택하지 않은 이유**: 보호 대상이 사용자 단위 불변식이다.

## 결과 (Consequences)
### 긍정적 효과
- 동시 시작 2건 중 1건만 성공하고 규칙이 한 곳(JourneyService)에 모인다.
### 부정적 효과
- 같은 사용자의 상태 변경이 직렬화된다(보유 시간 수 ms).
### 리스크
- DB 제약이 아니라 서비스 규칙이라 다른 경로로 우회될 수 있다. 잠금 순서는 app_user → journey 로 고정한다.
```

#### ADR-0081

```markdown
# ADR-0081: 여행 종료 이벤트(journey_completed)는 상태 전이와 같은 트랜잭션에서 event_log 에 기록한다

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
F15 분석에 완주율이 필요하다. 이벤트가 전이와 따로 기록되면 전이는 롤백됐는데 이벤트만 남거나, 전이는 성공했는데 이벤트가 빠질 수 있다. 중복 종료 요청에서는 행이 늘면 안 된다.

## 결정 (Decision)
IN_PROGRESS→COMPLETED 가 성공한 뒤 같은 `@Transactional` 에서 `event_log` 1행(`journey_completed`, payload `{journeyId, completedItemCount, totalItemCount}`)을 저장하고 `JourneyCompletedEvent` 를 발행한다. 행 생성은 `journey/service` 의 package-private `JourneyLifecycleRecords` 에 둔다. 시작 등 다른 전이는 기록하지 않는다. `completedItemCount` 는 완료 표시된 항목 수다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: AFTER_COMMIT 에서 기록
- **단점**: 기록이 실패하면 이벤트가 영영 빠지고 새 트랜잭션이 필요하다.
- **채택하지 않은 이유**: 같은 트랜잭션이 단순하고 원자적이다.
### 대안 2: `journey_status_changed`(from/to) 로 모든 전이 기록
- **단점**: 요구는 종료 이벤트이고 API 설계서에서도 "제안" 항목이다.
- **채택하지 않은 이유**: YAGNI.

## 결과 (Consequences)
### 긍정적 효과
- 롤백되면 행도 없다. 재종료는 409 라 중복 행이 없다.
### 부정적 효과
- `payload` 가 jsonb 라 키 순서는 DB 에서 보존되지 않는다(생성 시점 문자열로만 보장).
### 리스크
- 카탈로그(09 시트)·EventTypes 상수에 `journey_completed` 를 추가해야 한다.
```

#### ADR-0082

```markdown
# ADR-0082: 반복된 세션 조건은 순수 규칙으로 판단해 종료 커밋 이후 user_profile 에 승격한다 (기준 3회)

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
F02 는 반복 선택을 프로필에 기억해 다음 여행에 자동 반영하길 요구하고, TODO-01 7주차는 기준 횟수 결정을 남겼다. 승격이 실패해도 여행 종료는 성공해야 하고, 사용자가 직접 입력한 프로필 값은 덮어쓰면 안 된다.

## 결정 (Decision)
종료된 본인 Journey 의 세션 조건에서 같은 travelStyle 태그(Journey 당 1회로 집계)·이동수단(null 제외, 최빈값이 유일)이 3회 이상이면 승격한다. 규칙은 `user/policy` 의 순수 함수이고 서비스는 조회·반영만 한다. 반영은 `UserProfile.applyPromotion`(태그는 추가만·중복 없음, 이동수단은 빈 칸일 때만)으로 한다. 실행은 종료 전이 커밋 이후 AFTER_COMMIT 리스너가 새 트랜잭션으로 하며 예외는 WARN 으로 삼킨다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: 종료 트랜잭션 안에서 승격
- **단점**: 승격 실패가 종료를 롤백한다.
### 대안 2: 비동기 실행기
- **단점**: 테스트가 비결정적이고 @Async 한 파일 규칙을 건드린다.
### 대안 3: 이벤트 로그 집계로 승격
- **단점**: event_log 는 ③ 소유이고 세션 조건 원본이 더 직접적이다.

## 결과 (Consequences)
### 긍정적 효과
- 결정론적이고 멱등이라 재호출해도 안전하다. 기존 값은 보존된다.
### 부정적 효과
- 요청 스레드에서 쿼리 몇 개가 더 실행된다.
### 리스크
- 사용자가 지운 태그가 다시 승격될 수 있다. 태그 어휘가 자유 문자열이다.
```

#### ADR-0083

```markdown
# ADR-0083: 서버 기동 시 5분보다 오래 PENDING 인 Journey 는 FAILED 로 정리한다

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
Step E 는 인메모리 실행기라 서버가 재시작되면 실행 중이던 작업이 사라져 reason_status 가 PENDING 으로 남는다(ADR-0052). 화면은 "준비 중"에서 멈춘다.

## 결정 (Decision)
`ApplicationReadyEvent` 때 1회, `updated_at` 이 `STALE_PENDING_MIN`(5분)보다 오래된 PENDING Journey 를 기존 `failEditedReasons` 경로로 FAILED 로 바꾸고 `reason_generation_failed`(`cause=STALE_PENDING`) 1행을 남긴다. 시계는 기존 `Clock` 빈을 주입한다. 항목 추천 이유와 인메모리 최신 편집 레지스트리는 건드리지 않는다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: 재시작 후 Step E 재실행
- **단점**: LLM 비용·순서 복잡도, 범위 밖(서버 재시작 후 재처리는 이전 슬라이스에서 제외).
### 대안 2: 주기 스케줄러
- **단점**: 새 스케줄링 설정이 필요하고 요구는 기동 시 1회다.

## 결과 (Consequences)
### 긍정적 효과
- 고착 상태가 FAILED 로 드러나 화면이 기본 문구로 전환된다.
### 부정적 효과
- 운영 중 영구 PENDING 은 다음 재시작까지 남는다.
### 리스크
- cutoff(앱 시계)와 updated_at(DB 시계)의 오차.
```

#### ADR-0084

```markdown
# ADR-0084: 재계획 직후 편집은 경계 쌍의 초과 간격을 보존하고, 휴식 분은 경계 쌍을 제외하고 정한다

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
재계획 확정 후 동결 마지막 항목과 새 첫 항목 사이에는 "현재 시각까지의 대기"가 있다(휴식이 아님). 이후 EDT-02 는 앵커를 동결 항목의 저장 출발 시각으로 잡아 새 시각이 현재 시각보다 이를 수 있고, 저장된 첫 쌍에서 휴식 분을 구하는 규칙이 경계 쌍을 읽어 휴식이 부풀 수 있다(replan.handoff 7.4 #3).

## 결정 (Decision)
`EditPlanner` 가 앵커 시각을 `max(앵커 출발, 변경 위치 저장 도착 − 앵커 이동 − restMin)` 로 정하고(대기가 휴식보다 길 때만 초과분 보존), `restMin` 은 동결 경계 쌍을 건너뛴 첫 쌍에서 구한다. 일관된 일정에서는 값이 변하지 않는다. 시각 영속화(새 컬럼)는 하지 않는다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: 재계획 currentTime 을 컬럼으로 저장해 하한으로 사용
- **장점**: 가장 정확하다.
- **단점**: Flyway·엔티티·EditCommit 확장이 필요하다.
- **채택하지 않은 이유**: 범위 초과. 후속 후보.
### 대안 2: 한계로 남김
- **채택하지 않은 이유**: 기존 테스트 변경 없이 고칠 수 있다.

## 결과 (Consequences)
### 긍정적 효과
- 재계획 직후 편집이 과거 시각을 만들지 않는다.
### 부정적 효과
- 경계를 가로지르는 편집과 2개짜리 일정에는 한계가 남는다.
### 리스크
- 손으로 만든 불규칙 일정은 간격이 보존될 수 있다.
```

#### ADR-0085

```markdown
# ADR-0085: 전 API 권한은 컨트롤러 엔드포인트 열거 가드와 표 주도 테스트로 고정한다

**날짜**: 2026-10-16
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)
권한 테스트는 API 별로 흩어져 있고 새 엔드포인트가 추가돼도 누락을 알아챌 방법이 없다. TODO-01 7주차는 "남의 여행·세션 접근 시 403" 전수 확인을 요구한다.

## 결정 (Decision)
`RequestMappingHandlerMapping` 으로 `com.npjourney` 컨트롤러 엔드포인트를 `"METHOD /path"` 키로 열거하고, 권한 표와 키 집합이 양방향으로 같지 않으면 실패시킨다. 표는 키마다 공개 여부·무토큰 401·타인 403·대상 없음 404·본인 정상을 갖고 `PublicEndpoints` 와 대조한다. 기존 API 별 보안 테스트는 유지한다.

## 검토한 대안 (Alternatives Considered)
### 대안 1: OpenAPI 문서 기반 생성
- **단점**: 별도 문서·의존성이 필요하다.
### 대안 2: API 별 테스트만 유지
- **단점**: 누락 감지가 안 된다.

## 결과 (Consequences)
### 긍정적 효과
- 새 엔드포인트가 보호 규칙 없이 들어올 수 없다.
### 부정적 효과
- 표를 손으로 유지해야 한다.
### 리스크
- 컨트롤러 밖 경로(Actuator)는 범위 밖이다.
```

### 7.7 다음 단계 (슬라이스 흐름)

1. **승인 대기:** 7.3 기존 테스트 2건 분류.
2. **S2(Impl A) 시그니처:** 3.1 표의 신규 클래스·메서드 시그니처(본문 `UnsupportedOperationException`)와 `ReasonFailureCause.STALE_PENDING`, Repository 메서드.
3. **S3(QA) RED:** 5장 AC 중 필수(L1~L6·L8~L10, E1~E5·E8~E10, P1~P8·P10~P13·P18·P20, S1~S5, A1·A2, W1~W7)를 먼저 작성. A1 은 수정 전에 실패해야 한다. L4 뮤테이션 점검.
4. **S4(Impl B) GREEN:** `changeStatus` 확장 → 이벤트 → 승격 → 정리기 → `EditPlanner` 보정. 기존 edit·replan·JRN-04 테스트는 승인된 2건 외 수정 없이 통과.
5. **S5~S7:** 권한 표, 전체 테스트(기준선 3474건 + 신규), 문서·ADR(오케스트레이터).

---

## 부록 A. F01~F15 체크표 (② 담당 API: AUTH, USR, SES, JRN, EDT)

범례: **Fake 의존** = 현재 포트가 `pipeline/fake` 구현뿐(실 구현 ③④ 미합류)이라 해당 동작은 Fake 기준으로만 검증됨. **미구현(타 담당)** = ② 소유 API 가 아님. 포트 8개(`CandidateSearch`, `ConditionExtraction`, `GeocodeClient`, `PlaceResolver`, `RatingWeightProvider`, `ReasonGeneration`, `TravelTimeService`, `WeatherClient`)는 모두 Fake 만 존재한다. F-ID↔API 매핑은 API 설계서 v1.2 02·08 시트 기준이며 AUTH-01~03 은 설계서에 F-ID 가 없어 **F12(재접속 조회)에 붙인 가정**(7.2 비고)이다. 신규 테스트 클래스 이름은 제안이며 QA 가 정한다.

| F-ID | ② 담당 API | 커버하는 동작 | 대응 테스트 클래스 | 상태 |
|---|---|---|---|---|
| F01 여행 요구 파악 | SES-01, SES-02, SES-03 | 조건 폼 저장(13필드)·본인 세션 조회·보완 입력(칩 매핑·폼 값 우선 병합·충돌 `condition_conflict` 로깅·추출 실패 시 200) | `SessionApiIntegrationTest`, `SessionControllerWebMvcTest`, `SessionConditionServiceTest`, `SessionConditionApplyFormTest`, `SessionRefineIntegrationTest`, `SessionRefineConflictIntegrationTest`, `SessionRefineSecurityIntegrationTest`, `SessionRefineTx2FailureIntegrationTest`, `SessionConditionRefineFlowServiceTest`, `ConditionMergePolicyTest`, `QuickAnswerTest`, `SessionRefineServiceTest`, `SessionContractFilesTest`, `ConditionContractFilesTest` | 구현됨. **SES-02 자유 텍스트 추출은 Fake 의존**(`FakeConditionExtraction`: 칩 경로만 실검증). 예산·숙박은 v6 에서 삭제 |
| F02 개인화 프로필 | USR-02, USR-03, USR-04, SES-02 | 프로필 조회(행 없으면 7필드 null)·전체 교체 upsert·재방문 prefill(profile+lastSession)·**반복 조건 프로필 승격(신규)** | `UserProfileIntegrationTest`, `UserPrefillIntegrationTest`, `UserProfileServiceTest`, `UserProfileWebMvcTest`, `UserProfileResponseDtoTest`, **신규** `ProfilePromotionPolicyTest`, `UserProfilePromotionTest`, `ProfilePromotionServiceTest`, `ProfilePromotionIntegrationTest`(AC-MG-P*) | 구현됨(승격은 이번 슬라이스). 체력 입력 없는 게스트는 NORMAL 처리(ADR-0043 임시) |
| F03 여행 발견 | — | ② 담당 API 없음(THM-01·02 는 ④) | — | 미구현(타 담당) |
| F04 Journey 자동 생성 | JRN-01, JRN-02, EDT-01, EDT-02 | 세션→후보→이동시간→엔진→저장(201)·상세 조회·편집 미리보기/적용·항목 시각 재배정 | `JourneyCreateIntegrationTest`, `JourneyCreateConditionsIntegrationTest`, `JourneyCreateFailureIntegrationTest`, `JourneyCreateOriginIntegrationTest`, `JourneyCreateTransactionIntegrationTest`, `JourneyReadIntegrationTest`, `JourneyOrchestratorTest`, `JourneyAssemblerTest`, `PlanInputAssemblerTest`, `JourneyEngine*Test`(Contract·Timeline·Sequencing·Stamina·Meal·Rest·Deadline·Determinism), `EditPlannerTest`, `JourneyEditApplyIntegrationTest` | 구현됨. **후보(CandidateSearch)·이동시간(TravelTimeService)·지오코딩은 Fake 의존**, 보행량·동반자가 후보를 바꾸는지는 Fake 한계(orchestration AC-B4) |
| F05 공식 탐방정보 활용 | JRN-01 | 후보 `source`/`sourceUrl` 를 항목에 보존해 응답(출처 배지 입력). "공단 데이터 우선" 점수화 자체는 ③ | `JourneyCreateIntegrationTest`(source 필드), `JourneyReadIntegrationTest`, `FakeCandidateSearchTest` | **Fake 의존**(우선순위 로직은 ③ 미구현) |
| F06 지역 콘텐츠 연계 | EDT-01, EDT-02, EDT-03 (+PLC-01·02 는 ④) | 편집 ADD/REPLACE 로 지역 POI 추가(`LOCAL_ADD`)·대체 후보 0~4개·`journey_edit_log` | `EditOperationApplierTest`, `EditPlannerTest`, `JourneyEditPreviewIntegrationTest`, `JourneyEditApplyIntegrationTest`, `JourneyEditCandidatesIntegrationTest`, `JourneyEditCommitBoundaryIntegrationTest` | 구현됨. **PlaceResolver/CandidateSearch Fake 의존**, PLC-* 미구현(타 담당) |
| F07 이동방식별 일정 | JRN-01 (+재계획 PREFER_TRANSIT) | 세션 `transport` 를 Journey·이동시간 행렬 입력에 반영, 재계획 조정값 | `JourneyCreateIntegrationTest`, `PlanInputAssemblerTest`, `ReplanIntentResolverTest`, `FakeTravelTimeServiceTest` | 구현됨. **TravelTimeService Fake 의존**(Haversine/근사치 `estimated=true`). 단체버스는 v6 에서 삭제 |
| F08 지도 기반 동선 | JRN-02 (+PLC-02 는 ④) | 응답의 `segments`·`routeEstimated`·`mapRoute`·`timing`(출발·귀가 구간) | `JourneyReadIntegrationTest`, `JourneyResponseDtoTest`, `JourneyReadDtoTest`, `JourneyReadContractFilesTest` | 구현됨. 이동시간은 Fake 근사치, PLC-02 미구현(타 담당) |
| F09 Journey 협의·수정 | EDT-01, EDT-02, EDT-03 | 4연산(REMOVE·REPLACE·REORDER·ADD)·완료 접두 구간 고정·시각 재배정·마감 초과 대체 후보·편집 후 Step E·**앵커 보정(신규)** | `EditPlannerTest`, `EditOperationApplierTest`, `EditOperationValidatorTest`, `FixedOrderSchedulerTest`, `JourneyEditPreviewIntegrationTest`, `JourneyEditApplyIntegrationTest`, `JourneyEditCandidatesIntegrationTest`, `JourneyEditCommitBoundaryIntegrationTest`, `JourneyEditStepEIntegrationTest`, `JourneyEditSecurityIntegrationTest`, `JourneyEditContractIntegrationTest`, **신규** 앵커 테스트(AC-MG-A*) | 구현됨. 포트 Fake 의존 |
| F10 여행 중 재계획 | EDT-04, EDT-05, EDT-06, EDT-07, JRN-06 | 완료/해제·진행 화면 current/next·재계획 제안/확정(동결 접두·lockedItems·사유 5종)·Step E 후속 | `JourneyItemCompleteIntegrationTest`, `JourneyLiveIntegrationTest`, `LiveItemSelectorTest`, `ReplanProposeIntegrationTest`, `ReplanConfirmIntegrationTest`, `ReplanEffectIntegrationTest`, `ReplanContractIntegrationTest`, `ReplanSecurityIntegrationTest`, `ReplanStepEIntegrationTest`, `ReplanPlannerTest`, `ReplanIntentResolverTest`, `ReplanOrchestratorTest`, `EngineLockedItemsTest` | 구현됨. **날씨(`WeatherClient`)는 Fake=null, 자유 텍스트 사유 해석(`interpretReplan`)은 Fake 의존**. `UNAVAILABLE` 사유·AT-12 낮은 평점 제외는 미구현(범위 밖) |
| F11 추천 근거 설명 | JRN-01, JRN-02 (Step E) | 생성 후 비동기 이유 채움(PENDING→DONE/FAILED)·타임아웃·포화·편집 후 변경 항목만 재생성·**기동 시 고착 PENDING 정리(신규)** | `JourneyStepEIntegrationTest`, `JourneyStepEDispatchIntegrationTest`, `JourneyStepESaturationIntegrationTest`, `JourneyStepETimeoutIntegrationTest`, `JourneyEditStepE*IntegrationTest`, `ReplanStepE*IntegrationTest`, `ReasonGenerationRunnerTest`, `EditedRunnerTest`, `JourneyEditReasonGuardTest`, **신규** `StalePendingReasonSweeper*Test`(AC-MG-S*) | 구현됨. **`ReasonGeneration` 은 Fake 템플릿 문장**(실 LLM ③ 미구현) |
| F12 저장·불러오기 | USR-01, AUTH-01, AUTH-02, AUTH-03, JRN-03, JRN-04 | 게스트 발급(토큰)·가입/게스트 승격(같은 user_id)·로그인·내 정보·내 Journey 목록(최근순·상태 필터)·상태 전이(**진행중 1개 제한·종료 이벤트 신규**) | `GuestIssuanceIntegrationTest`, `UserServiceTest`, `SignupIntegrationTest`, `GuestUpgradeIntegrationTest`, `LoginIntegrationTest`, `MeEndpointIntegrationTest`, `SecurityRulesIntegrationTest`, `AuthServiceTest`, `JourneyListIntegrationTest`, `JourneyStatusMemoIntegrationTest`, `JourneyReadServiceTest`, **신규** `JourneyStatusLimitIntegrationTest`·`JourneyCompletionEventIntegrationTest`(AC-MG-L*, E*) | 구현됨 |
| F13 사진 기반 여행기록 | JRN-05, JRN-06 (PHO-* 는 ③) | 메모 저장(전체 교체)·진행 화면 | `JourneyStatusMemoIntegrationTest`(AC-JR-M*), `JourneyLiveIntegrationTest` | 메모·live 구현됨. **사진 업로드/매칭(PHO-*) 미구현(타 담당)** |
| F14 AI 여행기 생성 | JRN-05 (STY-* 는 ③) | 여행기 입력이 되는 메모 저장만 | `JourneyStatusMemoIntegrationTest` | **여행기 생성(STY-*) 미구현(타 담당)**, ② 는 입력(메모)까지 |
| F15 평가·행동 수집 | (내부 자동 기록; EVT-01·STY-04 는 ③) | `journey_item_removed`(EDT-02 REMOVE)·`condition_conflict`(SES-02)·`reason_generation_failed`(Step E 실패·정리기)·**`journey_completed`(신규)** event_log 작성 | `JourneyEditApplyIntegrationTest`(AC-ED-A3), `SessionRefineConflictIntegrationTest`, `JourneyStepEIntegrationTest`, `ConditionConflictEventsTest`, **신규** AC-MG-E*·S* | ② 가 쓰는 이벤트는 구현됨. **`llm_call` 데코레이터·EVT-01·별점은 미구현(타 담당)**. 09 시트에 `journey_completed` 미등재(7.5 #3) |

---

## 부록 B. 권한 매트릭스 (코드에서 열거한 엔드포인트 23개)

열거 근거: `auth/controller/AuthController`, `user/controller/UserController`, `session/controller/SessionController`, `journey/controller/{JourneyController, JourneyManageController, JourneyEditController}` 의 `@RequestMapping` 정독. 모든 경로는 `/api/v1` 아래이며 `SecurityConfig` 의 `anyRequest().authenticated()` 가 공개 목록(`PublicEndpoints.PERMIT_ALL`) 밖을 보호한다. `/api/v1/admin/**` 는 컨트롤러가 없고 `denyAll`(401 토큰 없음 / 403 토큰 있음)이다. 이 표의 키(`METHOD /path`)가 AC-MG-W1 의 가드 입력이다.

기대값 표기: 숫자 = HTTP 상태. `—` = 해당 없음(사유는 비고). 400 열은 "해당 인증·소유권 검사보다 **먼저** 걸리는 형식 검증"이다(401 은 모든 400 보다 먼저).

### B.1 공개 엔드포인트 (3)

| 키 | 공개 구분(PublicEndpoints) | 무토큰 | 위조/만료 토큰 | 타인 토큰 | 대상 없음 | 본인 정상 | 비고 |
|---|---|---|---|---|---|---|---|
| `POST /api/v1/auth/signup` | TOKEN_OPTIONAL(토큰 선택, 있으면 검증) | 201(신규 가입) | **401**(검증 실패) | 403 `FORBIDDEN`("이미 회원으로 로그인된 상태입니다.") — 회원 토큰일 때 | 404 `USER_NOT_FOUND`(토큰 sub 가 DB 에 없음) | 201(게스트 토큰이면 같은 user_id 로 승격) | 400: 본문 검증 |
| `POST /api/v1/auth/login` | TOKEN_IGNORED | 200 | 200(토큰 무시) | — (토큰 무시) | — | 200 | 잘못된 자격은 401 `INVALID_CREDENTIALS`(인가가 아니라 인증 실패). 400: 본문 검증 |
| `POST /api/v1/users/guest` | TOKEN_IGNORED | 201 | 201(토큰 무시) | — | — | 201 | 본문·헤더 미사용 |

### B.2 인증 필요 + 본인 한정 엔드포인트 (20)

| 키 | 무토큰 | 위조/만료 | 타인 토큰 | 대상 없음 | 본인 정상 | 400(선행 검증) | 비고 |
|---|---|---|---|---|---|---|---|
| `GET /api/v1/auth/me` | 401 | 401 | — (항상 본인) | 404 `USER_NOT_FOUND`(토큰 사용자가 삭제됨) | 200 | — | |
| `GET /api/v1/users/{userId}/profile` | 401 | 401 | 403 | 404 `USER_NOT_FOUND`(존재 → 소유권 순서) | 200(행 없으면 7필드 null) | — | |
| `PUT /api/v1/users/{userId}/profile` | 401 | 401 | 403 | 404 `USER_NOT_FOUND` | 200 | 본문 파싱·enum 허용값 밖 | 전체 교체 |
| `GET /api/v1/users/{userId}/prefill` | 401 | 401 | 403 | 404 `USER_NOT_FOUND` | 200(`profile`+`lastSession`) | — | 승격 결과 반영 확인 경로 |
| `POST /api/v1/sessions` | 401 | 401 | — (항상 본인) | 404 `THEME_NOT_FOUND`(themeId 없음) / 404 `USER_NOT_FOUND`(토큰 사용자 삭제) | 201 | 본문 검증 | |
| `POST /api/v1/sessions/extract` | 401 | 401 | 403(남의 sessionId) | 404 `SESSION_NOT_FOUND` | 200(칩만, 포트 호출 0) | 본문 검증·**칩 코드 파싱 400 이 404/403 보다 먼저** | |
| `GET /api/v1/sessions/{sessionId}` | 401 | 401 | 403 | 404 `SESSION_NOT_FOUND` | 200 | — | |
| `POST /api/v1/journeys` | 401 | 401 | 403(남의 sessionId) | 404 `SESSION_NOT_FOUND` | 201(Fake/스크립트 포트) | 본문 검증(sessionId 비어 있음) | 후보 0건·빈 타임라인은 400 `INVALID_REQUEST` |
| `GET /api/v1/journeys/{journeyId}` | 401 | 401 | 403(소유자 NULL 도 403) | 404 `JOURNEY_NOT_FOUND` | 200 | 경로 UUID 형식 | |
| `GET /api/v1/journeys` | 401 | 401 | 403(`userId=타인`) | — (존재 검증 없음: 없는 `userId` 도 403) | 200 | `userId` 빈 문자열·`status` 허용값 밖 | `userId` 생략 = 토큰 사용자 |
| `PATCH /api/v1/journeys/{journeyId}/status` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200 | 본문(`status` null·허용값 밖)·경로 UUID | **신규 409**: 다른 진행중(메시지 구분). 순서 404→403→409 |
| `PUT /api/v1/journeys/{journeyId}/memo` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200 | 본문 검증·경로 UUID | |
| `POST /api/v1/journeys/{journeyId}/edit/preview` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200 | 본문·연산 형상(**404/403 보다 먼저**)·경로 | 종료된 Journey 409 |
| `POST /api/v1/journeys/{journeyId}/edit/apply` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200 | 위와 같음 | 쓰기: 403/404 에서 DB 불변 |
| `POST /api/v1/journeys/{journeyId}/replan` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200(저장 없음) | 본문·교차 필드(사유 없음/`UNAVAILABLE`) | 종료된 Journey 409, 포트·LLM 은 403/404/409 에서 0회 |
| `POST /api/v1/journeys/{journeyId}/replan/confirm` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200 | 위와 같음 | 추가 409 `EDIT_CONFLICT` |
| `GET /api/v1/journeys/{journeyId}/items/{itemId}/candidates` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` / `JOURNEY_ITEM_NOT_FOUND`(다른 Journey 의 itemId 포함) | 200(0~4개) | 경로 형식 | 종료된 Journey 도 허용 |
| `PATCH /api/v1/journeys/{journeyId}/items/{itemId}/complete` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` / `JOURNEY_ITEM_NOT_FOUND` | 200 | 경로 형식 | 순서 404→403→409(종료)→404(항목) |
| `PATCH /api/v1/journeys/{journeyId}/items/{itemId}/uncomplete` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` / `JOURNEY_ITEM_NOT_FOUND` | 200 | 경로 형식 | 위와 같음 |
| `GET /api/v1/journeys/{journeyId}/live` | 401 | 401 | 403 | 404 `JOURNEY_NOT_FOUND` | 200(날씨 실패는 오류 아님) | 경로 형식 | |

### B.3 표 운영 규칙

- 합계 23행 = 공개 3 + 보호 20. 공개 3개의 "타인 토큰/대상 없음" 칸의 `—` 는 인가 검사가 없다는 뜻이다(signup 의 403/404 는 위 표 문구대로 존재).
- `PublicEndpoints` 에 있지만 컨트롤러가 아직 없는 항목(`GET /api/v1/themes`, `/themes/*`, `/places/*/*`, `GET /actuator/health[/**]`)은 표에 넣지 않는다. 컨트롤러가 생기면 AC-MG-W1 가드가 행 추가를 강제하고 AC-MG-W2 가 공개 플래그를 대조한다.
- 400/409 열은 비고용 설명이며, 401/403/404/정상 칸이 AC-MG-W3~W7 의 단언 대상이다.
- 표의 정확한 데이터 구조(레코드·CSV·메서드 소스)와 시나리오 빌더 위치는 QA 가 정한다(6.5).
