---
name: architecture-decision-records
description: Capture architectural decisions as numbered ADR markdown files in docs/adr/ with context, alternatives considered, consequences, and an index README. Use when the user says 'record this decision' or 'ADR this', chooses between frameworks or databases, discusses trade-offs, or asks why the codebase is shaped this way.
---

# 아키텍처 결정 기록 (Architecture Decision Records)

코딩 세션 중에 이루어지는 아키텍처 결정을 즉시 기록한다. Slack 쓰레드, PR 리뷰 댓글, 또는 누군가의 기억 속에만 남는 대신, 이 스킬을 통해 코드와 함께 관리되는 구조화된 ADR 문서를 생성한다.

## 활성화 시점

- 사용자가 명시적으로 "이 결정을 기록하자" 또는 "이것에 대해 ADR을 작성하자"라고 말할 때
- 사용자가 중요한 대안(프레임워크, 라이브러리, 패턴, 데이터베이스, API 설계) 중 하나를 선택할 때
- 사용자가 "우리는 ~하기로 결정했어" 또는 "Y 대신 X를 사용하는 이유는 ~ 때문이야"라고 말할 때
- 사용자가 "왜 X를 선택했어?"라고 질문할 때 (기존 ADR 읽기)
- 계획 단계에서 아키텍처 트레이드오프를 논의하는 동안

## ADR 서식

Michael Nygard가 제안하고 AI 지원 개발에 맞게 조정된 경량 ADR 서식을 사용한다.

```markdown
# ADR-NNNN: [결정 제목]

**날짜**: YYYY-MM-DD
**상태**: proposed | accepted | deprecated | superseded by ADR-NNNN
**결정자**: [참여한 사람]

## 맥락 (Context)

이 결정이나 변경을 이끌어낸 문제는 무엇인가?

[상황, 제약 조건 및 작용하는 요인을 설명하는 2~5문장]

## 결정 (Decision)

우리가 제안하거나 진행하려는 변경 사항은 무엇인가?

[결정을 명확하게 서술하는 1~3문장]

## 검토한 대안 (Alternatives Considered)

### 대안 1: [이름]
- **장점**: [이점]
- **단점**: [단점/불이익]
- **채택하지 않은 이유**: [거절된 구체적인 이유]

### 대안 2: [이름]
- **장점**: [이점]
- **단점**: [단점/불이익]
- **채택하지 않은 이유**: [거절된 구체적인 이유]

## 결과 (Consequences)

이 변경으로 인해 더 쉬워지거나 어려워지는 점은 무엇인가?

### 긍정적 효과
- [이점 1]
- [이점 2]

### 부정적 효과
- [트레이드오프 1]
- [트레이드오프 2]

### 리스크
- [리스크 및 완화 방안]

```

## 워크플로우

### 새 ADR 작성하기

결정 순간이 감지되면:

1. **초기화 (최초 1회만)** — `docs/adr/` 디렉터리가 존재하지 않는 경우, 디렉터리, 인덱스 테이블 헤더가 포함된 `README.md`(아래 ADR 인덱스 서식 참고), 수동 작성용 빈 `template.md`를 생성하기 전에 사용자에게 확인을 구한다. 명시적 동의 없이 파일을 생성하지 않는다.
2. **결정 식별** — 이루어지고 있는 핵심 아키텍처 선택사항을 추출한다.
3. **맥락 수집** — 어떤 문제로 인해 이 결정이 유발되었는가? 어떤 제약 조건이 있는가?
4. **대안 문서화** — 다른 어떤 옵션들이 고려되었는가? 왜 거절되었는가?
5. **결과 명시** — 트레이드오프는 무엇인가? 무엇이 더 쉬워지거나 어려워지는가?
6. **번호 할당** — `docs/adr/`에 있는 기존 ADR을 확인하고 번호를 1 증가시킨다.
7. **확인 및 생성** — 사용자에게 검토를 위한 ADR 초안을 제시한다. 사용자의 명시적인 승인이 있을 때만 `docs/adr/NNNN-decision-title.md` 파일에 기록한다. 사용자가 거부하면 파일을 작성하지 않고 초안을 폐기한다.
8. **인덱스 업데이트** — `docs/adr/README.md` 끝에 새 목록을 추가한다.

### 기존 ADR 읽기

사용자가 "왜 X를 선택했어?"라고 질문할 때:

1. `docs/adr/` 디렉터리가 존재하는지 확인한다. 존재하지 않으면 "이 프로젝트에는 ADR이 없습니다. 아키텍처 결정을 기록하기 시작할까요?"라고 응답한다.
2. 존재한다면 `docs/adr/README.md` 인덱스에서 관련 항목을 스캔한다.
3. 일치하는 ADR 파일을 읽고 맥락(Context) 및 결정(Decision) 섹션을 제시한다.
4. 일치하는 항목이 없으면 "해당 결정에 대한 ADR을 찾을 수 없습니다. 지금 기록하시겠습니까?"라고 응답한다.

### ADR 디렉터리 구조

```
docs/
└── adr/
    ├── README.md               ← 전체 ADR 인덱스
    ├── 0001-use-nextjs.md
    ├── 0002-postgres-over-mongo.md
    ├── 0003-rest-over-graphql.md
    └── template.md            ← 수동 작성용 빈 템플릿

```

### ADR 인덱스 서식

```markdown
# Architecture Decision Records

| ADR | Title | Status | Date |
|-----|-------|--------|------|
| [0001](0001-use-nextjs.md) | Use Next.js as frontend framework | accepted | 2026-01-15 |
| [0002](0002-postgres-over-mongo.md) | PostgreSQL over MongoDB for primary datastore | accepted | 2026-01-20 |
| [0003](0003-rest-over-graphql.md) | REST API over GraphQL | accepted | 2026-02-01 |

```

## 결정 감지 신호

대화 중 아키텍처 결정을 나타내는 다음 패턴을 주의 깊게 관찰한다.

**명시적 신호**

* "X로 가자"
* "Y 대신 X를 사용해야 해"
* "이유는 ~해서 트레이드오프를 감수할 가치가 있어"
* "이걸 ADR로 기록해줘"

**암묵적 신호** (ADR 기록 권장 — 사용자 확인 없이 자동 생성하지 않는다)

* 두 가지 프레임워크나 라이브러리를 비교하고 결론에 도달함
* 명확한 근거를 가지고 데이터베이스 스키마 설계 선택을 내림
* 아키텍처 패턴 중 하나를 선택함 (단일 구조 vs 마이크로서비스, REST vs GraphQL 등)
* 인증/인가 전략 결정
* 대안을 평가한 후 배포 인프라 선택

## 좋은 ADR의 조건

### 권장 사항 (Do)

* **구체적으로 작성** — "ORM 사용"이 아닌 "Prisma ORM 사용"으로 작성한다.
* **이유 기록** — 결론 자체보다 이유/근거가 더 중요하다.
* **거절된 대안 포함** — 미래의 개발자는 어떤 옵션들이 고려되었는지 알아야 한다.
* **결과를 솔직하게 명시** — 모든 결정에는 트레이드오프가 존재한다.
* **간결함 유지** — ADR은 2분 이내에 읽을 수 있어야 한다.
* **현재 시제 사용** — "X를 사용할 것이다"가 아닌 "X를 사용한다"로 작성한다.

### 금지 사항 (Don't)

* 사소한 결정 기록 — 변수명 지칭이나 포맷팅 선택에는 ADR이 필요 없다.
* 에세이 작성 — 맥락(Context) 섹션이 10줄을 넘어가면 너무 길다.
* 대안 생략 — "그냥 골랐음"은 유효한 근거가 아니다.
* 표시 없이 과거 내용 작성 — 과거 결정을 뒤늦게 기록하는 경우 원래 날짜를 명시한다.
* ADR을 방치 — 대체(superseded)된 결정은 반드시 대체한 새 ADR을 링크해야 한다.

## ADR 생애주기

```
proposed → accepted → [deprecated | superseded by ADR-NNNN]

```

* **proposed**: 결정이 논의 중이며 아직 확정되지 않음
* **accepted**: 결정이 발효되어 적용 중임
* **deprecated**: 더 이상 유효하지 않은 결정 (예: 기능 제거됨)
* **superseded**: 더 새로운 ADR이 본 ADR을 대체함 (항상 대체하는 새 ADR 링크 포함)

## 기록할 가치가 있는 결정 카테고리

| 카테고리 | 예시 |
| --- | --- |
| **기술 선택** | 프레임워크, 언어, 데이터베이스, 클라우드 제공업체 |
| **아키텍처 패턴** | 모놀리스 vs 마이크로서비스, 이벤트 기반, CQRS |
| **API 설계** | REST vs GraphQL, 버저닝 전략, 인증 메커니즘 |
| **데이터 모델링** | 스키마 설계, 정규화 결정, 캐싱 전략 |
| **인프라스트럭처** | 배포 모델, CI/CD 파이프라인, 모니터링 스택 |
| **보안** | 인증 전략, 암호화 방식, 시크릿(비밀번호/키) 관리 |
| **테스트** | 테스트 프레임워크, 커버리지 목표, E2E vs 통합 테스트 균형 |
| **프로세스** | 브랜칭 전략, 코드 리뷰 프로세스, 릴리스 주기 |

## 다른 스킬과의 연동

* **기획 에이전트 (Planner agent)**: 기획자가 아키텍처 변경을 제안할 때 ADR 생성을 제안한다.
* **코드 리뷰 에이전트 (Code reviewer agent)**: 대응하는 ADR 없이 아키텍처 변경을 도입하는 PR을 감지하여 플래그를 표시한다.