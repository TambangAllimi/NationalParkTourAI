# 탐방알리미 🏔️

**AI 기반 국립공원 초개인화 여행 매니저**

개인의 취향과 상황을 이해하고, 국립공원을 중심으로 탐방·관광·음식·체험·숙박을 하나의 Journey로 구성해
발견 → 계획 → 이동 → 변경 → 기록까지 관리하는 모바일 AI 서비스입니다.

- 대상 권역: 내장산·정읍권(당일형), 덕유산·무주권(1박 2일 체류형)
- 과제: 전북대학교 산학실전캡스톤 · ㈜제타럭스시스템 연계

---

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| 웹 | React (모바일 웹) |
| 서버 | Spring Boot, JPA |
| DB | PostgreSQL |
| LLM | Ollama + EXAONE-3.5-7.8B-Instruct |
| 외부 API | 지도·경로 API(확정 예정), 기상청 API, TourAPI, 네이버 검색 API |

---

## 폴더 구조

```
tambang-allimi/
├── server/     # Spring Boot 서버 (com.npjourney)
├── web/        # React 모바일 웹
├── data/       # 데이터 적재 스크립트 · 시드 데이터(data/seed/)
└── docs/       # API 계약 JSON 샘플, 설계 문서 링크
```

### 서버 패키지 담당

| 패키지 | 내용 | 담당 |
| --- | --- | --- |
| `common/` | 공통 enum·예외·응답 DTO·설정 | ② |
| `user/` | 회원·로그인·프로필 | ② |
| `session/` | 조건 입력·병합 | ② |
| `journey/` | Journey 조회·수정·재계획 | ② |
| `pipeline/engine/` | Journey Engine | ② (+③ 점수화) |
| `pipeline/service/` | LLM 조건 추출·후보 검색·추천 사유·여행기 | ③ |
| `record/` | 사진·여행기·이벤트 로그 | ③ |
| `place/`, `theme/` | 장소·지역 콘텐츠·테마 카드 | ④ |
| `pipeline/client/` | 지도·경로·날씨 API 연동 | ④ |

---

## 팀

| 역할 | 이름 | 주 담당 |
| --- | --- | --- |
| ① 프론트 코어 | 장수민 | React 골격·공통 컴포넌트, 핵심 흐름 화면 |
| ② 백엔드 코어 | 김채현 | 로그인·DB·Journey API·Journey Engine·재계획 |
| ③ AI·기록 백엔드 | 고채현 | LLM·후보 검색·사진/여행기/평점 로그 |
| ④ 데이터·외부연동 백엔드 | 신지원 | 데이터 적재·외부 API, 지도·지역 콘텐츠 화면 |

---

## 로컬 실행

### 사전 준비

| 도구 | 용도 | 필요한 사람 |
| --- | --- | --- |
| JDK (버전 확정 후 기입) | `server/` Spring Boot 실행 | 서버 작업자 (②③④) |
| Node.js (버전 확정 후 기입) | `web/` React 개발 서버·빌드 | 웹 작업자 (①④) |
| PostgreSQL | 로컬 DB | 서버 작업자 |
| [Ollama](https://ollama.com) + 모델 | 로컬 LLM | ③ (LLM 기능을 확인할 사람) |

> 화면만 확인하려면 Node.js만, 서버만 개발하려면 JDK·PostgreSQL만 있어도 됩니다.

```bash
ollama pull exaone3.5:7.8b
```

### 환경 설정

API 키와 DB 비밀번호는 커밋하지 않습니다. 예시 파일을 복사해서 각자 값을 채워주세요.

```bash
# DB (저장소 루트에서). .env 의 POSTGRES_PASSWORD 를 원하는 값으로 채운 뒤 DB 를 띄운다
cp .env.example .env
docker compose up -d

# 서버 (application-local.yml 의 password 를 위 POSTGRES_PASSWORD 와 같게 채운다)
cp server/src/main/resources/application-local.example.yml \
   server/src/main/resources/application-local.yml

# 웹
cp web/.env.example web/.env
```

### 실행

```bash
# 서버
cd server
./gradlew bootRun --args='--spring.profiles.active=local'

# 웹
cd web
npm install
npm run dev
```

---

## 협업 규칙

### 브랜치

- `main`, `develop`에 **직접 push 금지**. 모든 변경은 PR로만 합칩니다.
- 작업은 `develop`에서 브랜치를 따서 시작합니다.
  - 기능: `feature/영역-기능` (예: `feature/server-auth-login`, `feature/web-discover`)
  - 버그: `fix/영역-내용`
  - 설정·문서: `chore/내용`, `docs/내용`
- 머지된 브랜치는 삭제합니다.

### PR

- 대상 브랜치는 `develop`. `main`은 마일스톤 때만 합칩니다.
- 리뷰어 1명 승인 후 머지. 남의 담당 폴더를 건드렸다면 그 담당자가 리뷰합니다.
- 리뷰 요청은 24시간 안에 응답합니다.
- PR 본문은 **무엇을 / 왜 / 확인 방법** 3줄로 씁니다.

### 커밋 메시지

`feat` · `fix` · `docs` · `refactor` · `chore` 접두어를 붙입니다.

```
feat: 로그인 API 추가
fix: 재계획 시 완료 구간이 초기화되는 문제 수정
```

### 보안

- API 키·비밀번호는 절대 커밋하지 않습니다.
- 실수로 올렸다면 바로 팀에 알리고 키를 재발급합니다.

---

## 일정

| 기간 | 목표 | main 반영 |
| --- | --- | --- |
| 10/5 ~ 10/9 | 프로젝트 셋업, AI 기본 데모, 시드 데이터 | |
| 10/12 ~ 10/23 | F01~F06 조건 입력·Journey 생성·지역 콘텐츠 | `v0.1` |
| 10/26 ~ 11/13 | F07~F14 지도·재계획·기록 | `v0.2` |
| 11/16 ~ 11/20 | 통합, Alpha 고정 | `alpha` |
| 11/23 ~ 12/4 | 실사용자 파일럿, 최종 결과 | |

---

## 글꼴 출처

- 캐릭터 말풍선의 **KNPS 반달이체**, **KNPS 꼬미체**는 국립공원공단이 제작한 글꼴이에요. (`web/public/fonts/KNPSBandali.otf`, `KNPSKkomi.otf`)

---

## 설계 문서

- 요구사항 정리서 · SW 개발계획서(SDP)
- 정보구조도(IA) v1.4 · 화면별 기능정의서 v3 · Figma
- DB 테이블명세서 v3 · 클래스 설계서 v3
- API 설계서 v1.2
- RAG 구현방안 v1.2
- 주별 개발 계획표 (docs/weelky-plan.md)

