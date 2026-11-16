/backend-agent-team S0은 끝났으니 S1(DESIGN)부터 시작하고 S8(DEPLOY)은 생략한다. 아래 슬라이스 1개만 수행한다.
이 메시지가 계획 승인이다. 시작 시 계획 확인을 다시 묻지 말고 자율 실행하되, 스킬의 정지 조건에 해당하면 멈추고 보고한다.

[시작 전 확인]
- pwd 와 git branch 로 워크트리를 확인하고 시작 시점 HEAD 커밋 해시를 기록한다. S6 경로 점검(git diff --name-only)은 이 해시 기준으로 한다.
- 모든 명령은 server/ 에서 실행한다. 기본 검증은 ./gradlew check (테스트 + jacoco 라인·분기 80%). Docker Desktop 이 켜져 있어야 한다(docker info 로 확인, 꺼져 있으면 Testcontainers 테스트 19건 이상이 실패한다).

[근거 문서 — 설계가 이미 있으므로 재설계하지 않고 발췌한다]
- docs/progress/TODO-01-백엔드코어.plan.md (해당 절, 2장 결정 D1~D3, 3장 협업 계약)
- docs/architecture/CSD_클래스설계서v3.md, docs/api/api설계문서.md, docs/database/db_schema_v6.sql, docs/adr/
- 머지된 슬라이스의 Handoff: docs/design/handoff/*.handoff.md (계약으로 취급, 수정 금지)
- 문서끼리 충돌하면 v6 결정(TODO-01 2장) > 최신 문서 > 이전 문서. 채택한 가정은 Handoff 7번에 기록한다.

[적용 지침 — 스킬 문서의 "지침·스킬 주입 규칙"과 Required reading 표대로 진행]
- 서브에이전트는 Skill 도구가 없으므로 호출할 때마다 해당 SKILL.md/rules 경로를 Required reading 으로 명시해 직접 Read 하게 한다(api-design, backend-patterns, tdd-workflow, code-style, development-workflow).
- 같은 단계가 2회 연속 실패하거나 같은 수정이 반복되면, 재시도하거나 정지 보고하기 전에 agent-introspection-debugging 절차(캡처→진단→격리된 복구)를 먼저 수행하고 요약을 Conflicts 에 적는다.

[이 프로젝트에서 이미 확인된 규칙]
- 응답은 ApiResultDto, 오류는 BusinessException + ErrorCode(입력 오류는 INVALID_REQUEST). 입력 오류에 IllegalArgumentException 을 쓰지 않는다(500 으로 처리됨).
- CRUD 영역 엔티티: setter 금지, 상태 변경은 도메인 메서드로만, 컨트롤러 밖 노출 금지(응답은 XxxResponseDto.from). 계산 영역·DTO: record, 불변, jakarta.persistence/org.springframework.data import 금지. (ADR-0030)
- 인증은 JWT(Authorization: Bearer). 사용자 식별은 CurrentUserProvider 로만 하고 X-User-Id 헤더는 없다. @WebMvcTest 에서는 CurrentUserProvider 를 @MockitoBean 으로 대체한다.
- 포트(pipeline.port)를 주입받는 빈이 있는 @SpringBootTest 에는 @ActiveProfiles("fake") 를 붙인다(실제 ③④ 구현은 @Profile("!fake")). 기존 공용 테스트(NationalParkTourAiApplicationTests, AuthIntegrationTestSupport, SessionIntegrationTestSupport)에는 통합 때 이미 붙였다. 새 @SpringBootTest 도 같게 한다.
- LocalTime 컬럼: application.yml 의 hibernate.jdbc.time_zone=UTC 때문에 9시간 밀려 저장된다. 엔티티 필드에 @JdbcType(LocalTimeJdbcType.class) 를 붙이고, DB 값을 직접 읽는 테스트로 확인한다(session 슬라이스 Conflicts 1).
- 동시에 진행 중인 다른 슬라이스의 수정 경로는 읽기만 한다(슬라이스 블록의 "병렬 경계" 참고). 고쳐야 하면 통합 요청에 적는다.
- 핫스팟(build.gradle, ErrorCode, application*.yml, db/migration/V1__*, SecurityConfig)은 수정하지 않고 최종 보고의 "통합 요청"에 적는다.
- 다른 팀원 소유 영역(place, theme, record, pipeline/llm|search|client)과 web/ 은 수정하지 않는다. 머지된 슬라이스의 계약(pipeline.port, pipeline.dto)은 바꾸지 않는다 — 바꿔야 하면 정지하고 보고한다.
- docs/contracts/**, docs/adr/** 는 에이전트 수정 영역 밖이므로 오케스트레이터가 직접 쓴다. docs/adr/README.md 색인은 고치지 않는다.
- 커밋은 이 브랜치에만, TDD 체크포인트(RED 확인 후, GREEN 확인 후)와 최종 정리로 한정한다. 커밋할 때는 경로를 지정해(git add <paths>) 이 슬라이스 파일만 넣는다(.claude/** 를 섞지 않는다). 새 파일이 빠지지 않았는지 git status 로 확인한다. push, merge, 다른 브랜치 변경은 하지 않는다.

[최종 보고에 포함]
State Log, Agreements, Conflicts, Boundary Report(S6 체크리스트 결과), TDD Evidence 경로와 커버리지 수치(이 슬라이스 패키지가 측정 대상인지 명시), 통합 요청, 다음 슬라이스·담당자가 알아야 할 사항
