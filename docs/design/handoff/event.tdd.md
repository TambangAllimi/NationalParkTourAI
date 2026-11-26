# TDD Evidence: event (EVT-01 POST /api/v1/events)

- 슬라이스: `event` · 기준 문서: `docs/design/handoff/event.handoff.md` (인수 조건 22개, 6절)
- 모드: **RED 완료 (S3)**. GREEN·커버리지·Verdict 는 S7 에서 추가한다.
- 실행: `cd server && ./gradlew test --tests <아래 5개 클래스>` (Testcontainers PostgreSQL). 전체 스위트는 S7 에서 돌린다.
- 프로덕션 코드(`server/src/main/**`)는 건드리지 않았다.

## 1. RED 실행 결과

| 클래스 | 테스트 | 통과 | 실패 | 실패 사유 |
|---|---|---|---|---|
| `record.service.EventLogServiceTest` (D1~D3) | 4 | 0 | 4 | 스텁의 `UnsupportedOperationException` (D2 는 BusinessException 기대 단언 실패) |
| `record.integration.EventLogIntegrationTest` (A·B·C·E1) | 32 | 11 | 21 | 서비스 스텁 → 500 `INTERNAL_ERROR` (기대 201/400/403/404) |
| `record.EventStructureRulesTest` (E3) | 2 | 2 | 0 | - |
| `common.security.EndpointPermissionTableTest` (E2 표 무결성) | 104 | 104 | 0 | - |
| `common.security.EndpointPermissionIntegrationTest` (E2) | 183 | 177 | 6 | events 행 W5×2·W6×2·W7: 500. W1: 베이스라인 결함(아래 메모) |

컴파일 오류·컨텍스트 기동 실패 없음. 비활성화 0.

### 1.1 S3 에서 이미 통과하는 것 (뼈대 DTO·Security 로 충족)

- AC-EV-B1 (누락·null·빈 문자열·공백 4건), AC-EV-B2 (5건), AC-EV-B5: Bean Validation / 본문 해석 400
- AC-EV-C5: Security 401
- AC-EV-E3: 구조 2건
- E2 의 events 행 W3(무토큰 401, 형식 오류도 401)·W4(위조·만료 401), 표 무결성(W8)

## 2. 인수 조건 → 테스트

| AC | 테스트 | RED 증거 |
|---|---|---|
| A1~A6 | `EventLogIntegrationTest#memberRecordsEventWithAllFields`, `guestRecordsEvent`, `optionalFieldsMayBeOmitted`, `allowedEventTypesAreRecorded`(4), `jsonNullPayloadIsStoredAsNull`, `payloadAtTheLimitIsAccepted` | 500 (expected 201) |
| B1 | `missingEventTypeIsRejected`(2), `blankEventTypeIsRejected`(2) | 이미 통과 |
| B2 | `unknownEventTypeIsRejected`(5) | 이미 통과 |
| B3 | `nonObjectPayloadIsRejected`(4: 배열·문자열·숫자·불리언) | 500 (expected 400) |
| B4 | `payloadOverTheLimitIsRejected` | 500 (expected 400) |
| B5 | `malformedJourneyIdIsRejected` | 이미 통과 |
| C1~C4, C6 | `missingSessionIsNotFound`, `otherUsersSessionIsForbidden`, `missingJourneyIsNotFound`, `otherUsersJourneyIsForbidden`, `payloadCheckComesBeforeJourneyLookup` | 500 |
| C5 | `withoutTokenIsUnauthorized` | 이미 통과 |
| D1~D3 | `EventLogServiceTest` 4건 | UnsupportedOperationException |
| E1 | `createdResponseMatchesContract`, `badRequestResponsesMatchContract` | 500 / payloadTooLarge 불일치 |
| E2 | `EndpointPermissionTable` 의 `POST /api/v1/events` 행 + 통합 W3~W7 | W5·W6·W7 500 |
| E3 | `EventStructureRulesTest` 2건 | 이미 통과 |

## 3. 메모

- **B1 해석:** 빈 문자열·공백은 `@NotBlank` 와 `@Pattern` 이 함께 실패하고 필드 오류 순서가 정해져 있지 않다. 그래서 누락·null 은 "로 시작"으로, 빈 문자열·공백은 "포함"으로 확인한다.
- **E2 행:** 소유권 대상은 본문 sessionId·journeyId. 대상 없음은 세션을 먼저 보므로 `SESSION_NOT_FOUND`. 성공 data 가 null 이라 `EndpointPermissionIntegrationTest` W7 에 events 키 분기를 하나 더했다(`EndpointPermissionTable.EVENTS_KEY`).
- **W1 베이스라인 결함(이 슬라이스 밖):** 기반 커밋에 이미 표에 없는 엔드포인트 5개(story 3개, weather, enrichment)가 있어 W1 이 실패한다. events 는 더 이상 목록에 없다. 지시에 따라 weather·enrichment 행은 추가하지 않았다. story 행은 해당 슬라이스 병합 때 들어온다.
- D2 는 계약대로 `require()` 가 payload 검사보다 먼저 불린다고 가정한다(handoff 2.4 1단계). Mockito strict stubs 를 쓴다.
- 의심스러운 지시문 없음.

## VERIFY (S7) — 2026-11-12, HEAD b4ebb06

- 전체 `./gradlew test`: 4517건, 실패 2, 건너뜀 4(기존 환경 의존 테스트). 실패 2건은 기준선(④ 몫·여행기 PR #14 미병합):
  1. `EndpointPermissionIntegrationTest` AC-MG-W1 — 표에 없는 엔드포인트 5개(여행기 3개는 PR #14 병합 시 해결, weather·enrichment 2개는 ④). `POST /api/v1/events` 는 목록에 없음(행 등록됨)
  2. `FakePortRegistrationTest` AC-E25 — `FakeWeatherClient` 프로필 `fake & !live-weather`
- EVT 테스트: EventLogServiceTest 4/4, EventLogIntegrationTest 32/32, EventStructureRulesTest 2/2, 권한 표 events 행 통과
- JaCoCo(`jacocoTestCoverageVerification -x test`): BUILD SUCCESSFUL. 전체 줄 96.9%, 분기 88.0%. EventLogService 줄 100%, 분기 92.9%, EventLogController 줄 100%
- S5 생략(엔티티·Repository·마이그레이션 변경 없음). S6 경계 점검 통과(수정 범위 record/·테스트·문서, 구현 커밋에 테스트 변경 없음)
- **Verdict: PASS**
