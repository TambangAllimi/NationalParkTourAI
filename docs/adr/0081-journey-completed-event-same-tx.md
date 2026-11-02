# ADR-0081: 여행 종료 이벤트(journey_completed)는 상태 전이와 같은 트랜잭션에서 event_log 에 기록한다

**날짜**: 2026-10-18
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
