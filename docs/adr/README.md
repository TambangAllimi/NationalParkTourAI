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
| [0070](0070-replan-locked-items-single-calculation.md) | 재계획은 JourneyEngine.plan 에 lockedItems(접두 구간 동결)를 넘기고, 제안과 확정은 같은 계산 함수 하나를 쓴다 | proposed | 2026-10-15 |
| [0071](0071-reduce-walk-candidate-difficulty-filter.md) | REDUCE_WALK 는 엔진 입력(walkLevel)이 아니라 후보 난이도 필터로 효과를 낸다 | proposed | 2026-10-15 |
| [0072](0072-replan-reason-codes-in-proposal.md) | 자유 텍스트 해석 결과를 제안 응답에 실어 확정 요청이 코드로 보내게 한다 | proposed | 2026-10-15 |
| [0073](0073-replan-frozen-boundary-and-departure.md) | 재계획의 동결 구간 연결은 시각을 보존하고 이동값만 갱신하며, 전체 재계획 때만 출발 시각을 현재 시각으로 옮긴다 | proposed | 2026-10-15 |
| [0080](0080-one-in-progress-journey-per-user.md) | 진행중 Journey 는 사용자당 1개로 제한하고, 시작 전이를 사용자 행 비관적 잠금 뒤에 검사한다 | proposed | 2026-10-18 |
| [0081](0081-journey-completed-event-same-tx.md) | 여행 종료 이벤트(journey_completed)는 상태 전이와 같은 트랜잭션에서 event_log 에 기록한다 | proposed | 2026-10-18 |
| [0082](0082-profile-promotion-after-commit.md) | 반복된 세션 조건은 순수 규칙으로 판단해 종료 커밋 이후 user_profile 에 승격한다 (기준 3회) | proposed | 2026-10-18 |
| [0083](0083-stale-pending-startup-sweep.md) | 서버 기동 시 5분보다 오래 PENDING 인 Journey 는 FAILED 로 정리한다 | proposed | 2026-10-18 |
| [0084](0084-edit-anchor-after-replan.md) | 재계획 직후 편집은 경계 쌍의 초과 간격을 보존하고, 휴식 분은 경계 쌍을 제외하고 정한다 | proposed | 2026-10-18 |
| [0085](0085-api-authorization-matrix-guard.md) | 전 API 권한은 컨트롤러 엔드포인트 열거 가드와 표 주도 테스트로 고정한다 | proposed | 2026-10-18 |
