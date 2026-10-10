# Architecture Decision Records

번호대: auth `0001~0009`, session·condition `0010~0019`, ports `0020~0029`, 통합 담당 `0030~0039`, engine `0040~0049`, journey 생성·조회 `0050~0059`(이후는 `.claude/skills/slice-relay/references/slice-catalog.md`). 슬라이스는 이 색인을 고치지 않고, 통합 담당이 머지할 때 한꺼번에 추가한다. 새 ADR은 [template.md](template.md)를 복사해 쓴다.

| ADR | Title | Status | Date |
|-----|-------|--------|------|
| [0001](0001-jwt-authentication.md) | 무상태 JWT 인증 (HS256, Spring Security OAuth2 Resource Server) | accepted | 2026-10-05 |
| [0010](0010-condition-merge-and-refine-flow.md) | D-4 보완 입력은 폼 값 우선 병합, 칩 매핑 격리, 외부 호출 트랜잭션 분리로 처리 | proposed | 2026-10-09 |
| [0030](0030-hybrid-architecture.md) | CRUD는 JPA 엔티티를 도메인으로, 계산 영역은 순수 Java로 분리 | accepted | 2026-10-05 |
| [0031](0031-db-schema-v6.md) | 예산·숙박 입력·단체 기능을 뺀 스키마 v6로 구현 | accepted | 2026-10-05 |
| [0040](0040-greedy-nearest-sequencing.md) | Journey Engine 순서 결정은 카테고리 틀 + 상위 3곳 그리디 최근접 | proposed | 2026-10-08 |
| [0050](0050-journey-create-transaction-boundary.md) | Journey 생성은 비트랜잭션 오케스트레이션 + 짧은 저장 트랜잭션, 소유자는 저장 시점에 참조로 연결 | proposed | 2026-10-09 |
| [0051](0051-fallback-policy-no-candidate.md) | 비어 있는 조건은 기본값·폴백 체인으로 채우고, 후보가 없으면 저장하지 않고 오류 응답. 오류 코드는 400 `INVALID_REQUEST` 유지로 확정(2026-10-10, 본문의 NO_CANDIDATE_FOUND 교체 계획은 폐기) | proposed | 2026-10-09 |
