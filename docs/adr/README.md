# Architecture Decision Records

번호대: auth `0001~0009`, session·condition `0010~0019`, ports `0020~0029`, 통합 담당 `0030~0039`, engine `0040~0049`, journey 생성·조회 `0050~0059`(이후는 `.claude/skills/slice-relay/references/slice-catalog.md`). 슬라이스는 이 색인을 고치지 않고, 통합 담당이 머지할 때 한꺼번에 추가한다. 새 ADR은 [template.md](template.md)를 복사해 쓴다.

| ADR | Title | Status | Date |
|-----|-------|--------|------|
| [0001](0001-jwt-authentication.md) | 무상태 JWT 인증 (HS256, Spring Security OAuth2 Resource Server) | accepted | 2026-10-05 |
| [0010](0010-condition-merge-and-refine-flow.md) | D-4 보완 입력은 폼 값 우선 병합, 칩 매핑 격리, 외부 호출 트랜잭션 분리로 처리 | proposed | 2026-10-09 |
| [0030](0030-hybrid-architecture.md) | CRUD는 JPA 엔티티를 도메인으로, 계산 영역은 순수 Java로 분리 | accepted | 2026-10-05 |
| [0031](0031-db-schema-v6.md) | 예산·숙박 입력·단체 기능을 뺀 스키마 v6로 구현 | accepted | 2026-10-05 |
| [0040](0040-greedy-nearest-sequencing.md) | Journey Engine 순서 결정은 카테고리 틀 + 상위 3곳 그리디 최근접 | proposed | 2026-10-08 |
| [0041](0041-rest-as-time-gap.md) | 휴식(restMin)은 슬롯을 만들지 않고 방문 사이 시간 간격으로 표현한다 | proposed | 2026-10-11 |
| [0042](0042-rule-order-and-meal-insertion.md) | 규칙 적용은 선택 → 보정(체류 축소·교체·제거) → 식사 끼워 넣기의 단일 순서로 하고, 마감 초과에는 체류 축소를 쓰지 않는다 | proposed | 2026-10-11 |
| [0043](0043-guest-stamina-default-normal.md) | 체력 입력이 없는 게스트는 NORMAL 로 처리한다. AT-13 임시 결정이며 최종 확정은 ② 팀 10/19 | proposed | 2026-10-11 |
| [0050](0050-journey-create-transaction-boundary.md) | Journey 생성은 비트랜잭션 오케스트레이션 + 짧은 저장 트랜잭션, 소유자는 저장 시점에 참조로 연결 | proposed | 2026-10-09 |
| [0051](0051-fallback-policy-no-candidate.md) | 비어 있는 조건은 기본값·폴백 체인으로 채우고, 후보가 없으면 저장하지 않고 오류 응답. 오류 코드는 400 `INVALID_REQUEST` 유지로 확정(2026-10-10, 본문의 NO_CANDIDATE_FOUND 교체 계획은 폐기) | proposed | 2026-10-09 |
| [0052](0052-step-e-async-after-commit.md) | Step E 는 커밋 후 별도 실행기에서 호출자 타임아웃을 걸어 실행하고, 어떤 실패도 FAILED 기록으로만 처리한다 | proposed | 2026-10-11 |
| [0053](0053-response-time-offset-seoul.md) | Journey 응답의 모든 시각은 DTO 변환 계층에서 Asia/Seoul(+09:00)로 정규화한다 | proposed | 2026-10-11 |
| [0060](0060-fixed-order-edit-scheduling.md) | 편집 재계산은 순서를 보존하는 시각 배정(FixedOrderScheduler)으로 하고 JourneyEngine.plan 을 재사용하지 않는다 | proposed | 2026-10-15 |
| [0061](0061-edit-apply-three-phase-transaction.md) | 편집 적용은 읽기 트랜잭션 → 트랜잭션 밖 계산 → 짧은 쓰기 트랜잭션(행 잠금 + 지문 검증)으로 나눈다 | proposed | 2026-10-15 |
| [0062](0062-step-e-after-edit.md) | 편집 후 Step E 는 추가·교체된 항목만 itemId 키로 다시 만들고, 오래된 실행은 편집 이력 가드와 최신 편집 우선으로 무시한다 | proposed | 2026-10-15 |
| [0063](0063-completed-prefix-freeze-and-edit-status.md) | 완료 구간 고정은 마지막 완료 항목까지의 접두 구간 동결로 하고, 편집은 종료된 Journey 에서만 거절한다 | proposed | 2026-10-15 |
