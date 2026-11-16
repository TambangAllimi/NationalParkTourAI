# ADR-0031: 예산·숙박 입력·단체 기능을 뺀 스키마 v6로 구현한다

**날짜**: 2026-10-05 (기록 2026-10-06)
**상태**: accepted
**결정자**: ② 김채현 (근거: 10/3 팀 결정, 9/30 기업 자문)

## 맥락 (Context)

스키마 v5에는 10/3 팀 결정으로 쓰지 않게 된 컬럼과 테이블이 남아 있었다(예산 제거, 단체 기능 제거, 숙박은 조회·링크까지만). 또 아이디/비밀번호 + JWT 로그인에 게스트 토큰까지 쓰기로 해서 `app_user`에 로그인 컬럼이 필요하다. 구현 전에 정리하지 않으면 엔티티, DTO, LLM Step A 스키마, 시드 데이터가 모두 쓰지 않는 필드를 끌고 간다.

## 결정 (Decision)

v6를 `server/src/main/resources/db/migration/V1__init_schema_v6.sql`로 확정한다(사본: `docs/database/db_schema_v6.sql`). v5 대비 변경은 다음과 같다.

- `app_user`: `login_id`(UNIQUE, 게스트는 NULL)와 `password_hash`를 추가한다. `chk_app_user_member_login` CHECK로 회원은 두 값이 반드시 있게 한다. 게스트가 회원이 되면 `user_id`를 그대로 유지한다.
- `session_condition`: `budget`, `accommodation_needed`, `accommodation_type`을 삭제한다.
- `group_meta` 테이블을 삭제하고, `transport`·`mobility_pref` CHECK에서 `'단체버스'`를 뺀다.
- 코드에서 `TransportType.GROUP_BUS`, `ReplanReason.KEEP_GROUP_BUS`·`SWITCH_INDIVIDUAL`, `GroupMeta` 관련 클래스, `PlanInputDto.groupMeta`, `ExtractedConditionDto.budget`을 없앤다(추출 필드 9개 → 8개).
- 숙박은 `local_poi.category='숙박'` 조회로만 다룬다.

## 검토한 대안 (Alternatives Considered)

### 대안 1: v5를 유지하고 해당 컬럼만 쓰지 않음
- **장점**: 설계 문서를 고칠 필요가 없다.
- **단점**: CHECK 제약, DTO 필드, LLM 추출 필드가 남아 혼란을 주고 테스트 대상도 늘어난다.
- **채택하지 않은 이유**: 구현 전이라 지금 정리하는 비용이 가장 작다.

### 대안 2: 로그인 정보를 별도 `user_credential` 테이블로 분리
- **장점**: 게스트 행에 빈 컬럼이 생기지 않는다.
- **단점**: 조인이 생기고 게스트→회원 승격 로직이 복잡해진다.
- **채택하지 않은 이유**: 사용자와 1:1 관계이고, CHECK 하나로 무결성을 보장할 수 있다.

## 결과 (Consequences)

### 긍정적 효과
- 엔티티와 DTO가 실제 기능 범위와 일치한다.
- 게스트가 회원이 되어도 같은 `user_id`라서 기존 Journey가 그대로 이어진다.

### 부정적 효과
- 후속 조치가 필요하다. DB설계문서, 클래스설계서, API 설계서를 v6에 맞게 고치고 팀에 알려야 한다. ①은 D-3a·D-3b·D-3c 화면 제외, ③은 Step A 8필드, ④는 시드 CSV 컬럼에 반영한다(TODO-01 2장).

### 리스크
- 예산이나 단체 기능을 다시 살리려면 새 마이그레이션이 필요하다. 이때는 슬라이스별 Flyway 번호대를 따른다.
