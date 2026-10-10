# ADR-0050: Journey 생성은 비트랜잭션 오케스트레이션 + 짧은 저장 트랜잭션으로 하고, 소유자는 저장 시점에 참조로 연결한다

**날짜**: 2026-10-09
**상태**: proposed
**결정자**: ② 백엔드 코어(김채현), Architect

## 맥락 (Context)

JRN-01 은 세션 조회 → 후보 검색(③) → 지도 이동시간(④) → 엔진 → 조립 → 저장 순서로 진행하며, 일정 표시까지 10초 안에 끝나야 한다. 외부 호출 중에 DB 커넥션을 쥐고 있으면 동시 사용자가 늘 때 커넥션 풀이 고갈된다(CSD 11.1, TODO-01 DoD "외부 호출은 트랜잭션 밖"). 조립은 트랜잭션 밖에서 하므로 관리 상태의 AppUser·SessionCondition 이 없고, open-in-view 가 꺼져 있어 LAZY 연관은 트랜잭션 밖에서 접근할 수 없다.

## 결정 (Decision)

`JourneyOrchestrator.create` 는 트랜잭션 없이 실행하고, `JourneyAssembler` 는 소유자가 비어 있는 Journey 를 순수 계산으로 만든다. `JourneyService.save(journey, userId, sessionId)` 가 짧은 `@Transactional` 안에서 `getReferenceById` 로 소유자 참조를 연결(`Journey.assignOwner`)하고 `saveAndFlush` 한 뒤 응답 DTO 변환까지 마친다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: `create` 전체에 `@Transactional`
- **장점**: 코드가 가장 단순하고 엔티티를 그대로 연결할 수 있다.
- **단점**: 외부 호출(수 초) 동안 커넥션을 점유한다. 풀 크기만큼의 동시 요청에서 전체 API 가 멈춘다.
- **채택하지 않은 이유**: 응답시간 목표와 CSD 11.1 위반.

### 대안 2: 불변 Draft 레코드를 넘기고 `save` 안에서 엔티티 생성
- **장점**: 소유자 없는 엔티티라는 중간 상태가 없다.
- **단점**: 엔티티 필드를 복제한 레코드와 변환 코드가 추가된다. CSD 의 JourneyAssembler 역할(Timeline → Journey)과 어긋난다.
- **채택하지 않은 이유**: 중복 비용이 이득보다 크다. `assignOwner` 의 이중 연결 가드와 테스트로 위험을 줄인다.

### 대안 3: 세션 조회 때 얻은 detached 엔티티를 Journey 에 직접 연결
- **장점**: 추가 메서드가 필요 없다.
- **단점**: detached/transient 판별이 모호해 추가 SELECT 가 생길 수 있고, 트랜잭션 밖 엔티티를 다시 쓰게 되어 LAZY 접근 금지 규칙이 깨지기 쉽다.
- **채택하지 않은 이유**: 동작이 암묵적이고 회귀 위험이 크다.

### 대안 4: `TransactionTemplate` 으로 오케스트레이터에서 직접 트랜잭션 열기
- **장점**: 서비스 클래스가 줄어든다.
- **단점**: 트랜잭션 지식이 orchestration 에 새고 CSD 의 JourneyService.save 책임과 어긋난다.
- **채택하지 않은 이유**: 계층 책임 분리.

## 결과 (Consequences)

### 긍정적 효과
- 외부 호출 동안 DB 커넥션 0개. 응답 변환이 트랜잭션 안에서 끝나 LAZY 문제가 없다.
- 소유권은 이미 검증된 식별자만 연결한다. journey-read 가 같은 경계에 Step E 후속(AFTER_COMMIT)을 붙일 수 있다.

### 부정적 효과
- 소유자가 없는 Journey 라는 중간 상태가 존재한다(가드·테스트로 방어).
- CSD 의 `save(Journey)` 시그니처와 달라진다(문서 갱신 필요).

### 리스크
- 조립 중 세션이 삭제되면 FK 위반으로 500. 드문 경우라 감수한다.
- 후속 슬라이스가 `save` 에 외부 호출을 넣으면 경계가 깨진다 → 리뷰 체크리스트에 포함.
