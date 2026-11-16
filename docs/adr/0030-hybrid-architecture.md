# ADR-0030: CRUD는 JPA 엔티티를 도메인으로, 계산 영역은 순수 Java로 분리한다

**날짜**: 2026-10-05 (기록 2026-10-06)
**상태**: accepted
**결정자**: ② 김채현

## 맥락 (Context)

에이전트 팀 템플릿은 순수 도메인 객체와 `XxxEntity`를 나누고 `toDomain/fromDomain`으로 변환하는 구조를 강제한다. 그러나 클래스설계서 v3는 `@Entity` 자체가 도메인이다(`Journey.changeStatus`, `addItem` 등). 변경 감지, orphanRemoval, DEFERRABLE seq 교체를 전제로 하고 Repository는 `JpaRepository`를 상속한다. 반면 Journey Engine, `ConditionMergePolicy`, `ReplanIntentResolver`는 DB 없이 단위 테스트해야 하는 계산 로직이다.

## 결정 (Decision)

- **CRUD 영역**(`user`, `session`, `journey` 등)은 `@Entity`가 곧 도메인이다. setter와 public 필드는 두지 않고, 상태 변경은 도메인 메서드로만 한다. `JpaRepository` 상속을 허용한다. 엔티티는 컨트롤러 밖으로 내보내지 않고 `XxxResponseDto.from(entity)`로 변환한다.
- **계산 영역**(`pipeline/engine`, `ConditionMergePolicy`, `ReplanIntentResolver`)은 순수 Java와 불변 record로 작성한다. `jakarta.persistence`와 `org.springframework.data`는 import하지 않는다. 이 규칙은 S6 경계 점검의 grep으로 강제한다.
- 파이프라인의 Phase A는 계약(DTO·포트·서비스 시그니처)과 서비스·컨트롤러·엔진 로직이다. Phase B는 엔티티 매핑, Repository 쿼리, Flyway, 포트 어댑터다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: 모든 영역에서 도메인과 엔티티 분리
- **장점**: 도메인이 영속성 기술에 의존하지 않는다.
- **단점**: 엔티티 13개마다 도메인 객체와 매퍼가 생긴다. `fromDomain`으로 저장하면 연관 컬렉션과 변경 감지가 깨진다. CSD v3를 다시 설계해야 한다.
- **채택하지 않은 이유**: 10월 일정 안에서 비용이 너무 크다. CRUD 영역에서는 얻는 이점이 거의 없다.

### 대안 2: 모든 영역을 JPA 엔티티 중심으로 작성
- **장점**: 규칙이 하나라 단순하다.
- **단점**: 엔진이 영속성에 묶여 순수 단위 테스트가 어렵고, Fake 포트로 바꿔 끼우기 힘들다.
- **채택하지 않은 이유**: 엔진과 재계획 로직이 이 서비스의 핵심 품질 지점이다.

## 결과 (Consequences)

### 긍정적 효과
- CSD v3를 그대로 구현할 수 있다.
- 엔진 테스트는 Testcontainers 없이 빠르게 돈다.

### 부정적 효과
- 영역마다 규칙이 달라 헷갈릴 수 있다.
- 불변성 규칙과 충돌하므로 `.claude/rules/code-style.md`에 JPA 엔티티 예외 조항을 두었다.

### 리스크
- 엔진 패키지에 엔티티나 Repository가 섞여 들어갈 수 있다. S6 grep 점검과 코드 리뷰로 막는다.
