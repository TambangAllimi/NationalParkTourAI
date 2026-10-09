# Architecture Decision Records

번호대: auth `0001~0009`, session `0010~0019`, ports `0020~0029`, 통합 담당 `0030~0039`, engine `0040~0049`(이후는 `.claude/skills/slice-relay/references/slice-catalog.md`). 슬라이스는 이 색인을 고치지 않고, 통합 담당이 머지할 때 한꺼번에 추가한다. 새 ADR은 [template.md](template.md)를 복사해 쓴다.

| ADR | Title | Status | Date |
|-----|-------|--------|------|
| [0001](0001-jwt-authentication.md) | 무상태 JWT 인증 (HS256, Spring Security OAuth2 Resource Server) | accepted | 2026-10-05 |
| [0030](0030-hybrid-architecture.md) | CRUD는 JPA 엔티티를 도메인으로, 계산 영역은 순수 Java로 분리 | accepted | 2026-10-05 |
| [0031](0031-db-schema-v6.md) | 예산·숙박 입력·단체 기능을 뺀 스키마 v6로 구현 | accepted | 2026-10-05 |
| [0040](0040-greedy-nearest-sequencing.md) | Journey Engine 순서 결정은 카테고리 틀 + 상위 3곳 그리디 최근접 | proposed | 2026-10-08 |
