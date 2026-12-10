# 탐방알리미 — AI 기반 국립공원 초개인화 여행 매니저

> 2026학년도 2학기 산학실전캡스톤 3 (지도교수: 김윤경) · 산업체: ㈜제타럭스시스템<br>
> 저장소: https://github.com/TambangAllimi/NationalParkTourAI<br>
> 제출 기준: `main` 브랜치, 커밋 `bdab0e9`

<p align="center">
  <img src="./docs/presentation/assets/00-overview.png" alt="탐방알리미 주요 화면: 조건 확인, 통합 일정표, 재계획, AI 여행기" width="900">
</p>

<p align="center">
  <strong>조건 확인 · 통합 일정표 · 재계획 · AI 여행기</strong>
</p>

---

## 1. 프로젝트 소개

국립공원 여행은 탐방로 난이도, 주변 식당·관광지, 이동시간, 귀가 시각을 서비스마다 따로 찾아야 합니다. 그리고 여행 중 지연이나 피로가 생기면 남은 일정을 처음부터 다시 계산해야 합니다.

탐방알리미에서는 사용자가 자연어로 요청합니다. 예를 들어 "부모님과 가볍게 걷고, 오후 6시 전에 돌아오고 싶어요"라고 입력하면, AI가 이를 여행 조건으로 정리합니다. 서비스는 그 조건에 맞춰 탐방·식사·관광을 하나의 당일 일정(Journey)으로 만들어 줍니다. 여행 중에는 남은 일정을 다시 계획할 수 있고, 여행이 끝나면 사진과 방문 기록으로 AI 여행기를 만들어 줍니다.

- **대상 권역:** 내장산·정읍권, 덕유산·무주권
- **형태:** 모바일 웹

---

## 2. 주요 기능

| 단계 | 기능 | 설명 |
| --- | --- | --- |
| 발견 | 테마 카드 추천 | 공원별 추천 테마 카드로 여행을 시작 |
| 계획 | 조건 입력 | 동반자·보행 수준·출발지·귀가 시각 선택 + 자연어 추가 요청 |
| 계획 | 조건 확인 | AI가 해석한 조건을 카드로 보여 주고, 사용자가 확인·수정한 뒤 일정 생성 |
| 계획 | 통합 일정표·지도 | 탐방·식사·관광·귀가를 시간표와 지도로 표시, 예상 귀가 시각 표시 |
| 계획 | 추천 이유·출처 | 장소마다 AI 추천 이유와 근거 자료(출처) 표시 |
| 계획 | 주변 지역 콘텐츠 | 일정 근처의 식당·관광지를 더 둘러보고 일정에 추가 |
| 진행 | 진행 화면 | 방문 완료 체크, 다음 일정과 예상 귀가 시각 안내 |
| 진행 | 일정 수정 | 장소 추가·삭제·순서 변경을 미리 보고 적용 |
| 진행 | 재계획 | 지연·피로 등 이유를 고르면, 지난 일정은 그대로 두고 남은 일정만 현재 위치에서 다시 계산해 변경 전후를 비교 후 적용 |
| 기록 | 여행 기록 | 사진(촬영 시각·위치 EXIF로 일정과 자동 연결)과 메모 |
| 기록 | AI 여행기 | 방문 기록과 사진을 근거로 여행기 생성, 평가 |
| 기록 | 내 여행·프로필 | 지난 여행 목록, 여행 취향 프로필 |

- **계정:** 회원가입·로그인을 지원하고, 로그인 없이 게스트로 둘러볼 수도 있습니다.
- **큰글씨 모드:** 글자를 1.3배로 키워 볼 수 있습니다.

### 흐름별 화면

> 화면은 모두 실제 서버와 로컬 LLM(EXAONE)으로 실행한 시연 영상에서 가져왔습니다.

#### 계획 — 자연어 요청과 조건 확인

자연어로 요청하면 AI가 동반자·보행 수준·귀가 시각 같은 조건으로 정리하고, 사용자가 확인한 뒤 일정을 만듭니다.

<table align="center">
  <tr>
    <td align="center"><img src="./docs/presentation/assets/01-request-input.png" alt="자연어 추가 요청" width="300"></td>
    <td align="center"><img src="./docs/presentation/assets/02-condition-confirm.png" alt="AI가 정리한 조건 확인" width="300"></td>
  </tr>
  <tr>
    <td align="center"><sub>자연어 추가 요청</sub></td>
    <td align="center"><sub>AI가 정리한 조건 확인</sub></td>
  </tr>
</table>

#### 일정 — 통합 일정표·지도와 추천 이유

탐방·식사·관광·귀가를 시간표와 지도로 보여 주고, 장소마다 추천 이유와 출처를 표시합니다.

<table align="center">
  <tr>
    <td align="center"><img src="./docs/presentation/assets/03-journey-map.png" alt="조건 칩·예상 귀가·지도" width="300"></td>
    <td align="center"><img src="./docs/presentation/assets/04-journey-timeline.png" alt="시간순 일정표" width="300"></td>
  </tr>
  <tr>
    <td align="center"><sub>조건 칩·예상 귀가·지도</sub></td>
    <td align="center"><sub>시간순 일정표</sub></td>
  </tr>
</table>

<p align="center">
  <img src="./docs/presentation/assets/06-reason-source.png" alt="장소별 추천 이유와 정보 출처" width="300"><br>
  <sub>장소별 추천 이유와 정보 출처</sub>
</p>

#### 진행 — 재계획

이유를 입력하면 남은 일정만 다시 계산해 변경 전후를 비교하고, 사용자가 적용합니다.

<table align="center">
  <tr>
    <td align="center"><img src="./docs/presentation/assets/07-replan-proposal.png" alt="재계획 변경안과 기존 일정" width="300"></td>
    <td align="center"><img src="./docs/presentation/assets/08-replan-summary.png" alt="변경 요약(귀가 16:48 → 17:13)과 이유" width="300"></td>
  </tr>
  <tr>
    <td align="center"><sub>재계획 변경안과 기존 일정</sub></td>
    <td align="center"><sub>변경 요약(귀가 16:48 → 17:13)과 이유</sub></td>
  </tr>
</table>

#### 기록 — 사진 기록과 AI 여행기

사진을 일정에 연결해 기록하고, 방문 기록과 사진을 근거로 AI 여행기를 만듭니다.

<table align="center">
  <tr>
    <td align="center"><img src="./docs/presentation/assets/09-record-photo.png" alt="사진·방문 기록" width="300"></td>
    <td align="center"><img src="./docs/presentation/assets/10-ai-story.png" alt="AI 여행기" width="300"></td>
  </tr>
  <tr>
    <td align="center"><sub>사진·방문 기록</sub></td>
    <td align="center"><sub>AI 여행기</sub></td>
  </tr>
</table>

---

## 3. 시스템 구조

```
[모바일 웹 (React)]
      │  REST API (/api/v1)
      ▼
[Spring Boot 서버]
  ├─ 로컬 LLM (Ollama + EXAONE 3.5 7.8B)
  │     조건 추출 · 추천 이유 생성 · 여행기 생성
  ├─ SQL 기반 경량 RAG (PostgreSQL)
  │     조건에 맞는 코스·장소 후보 검색, 출처를 추천 근거로 사용
  ├─ Journey Engine
  │     방문 순서 · 이동/체류시간 계산 · 보행·식사·귀가 제약 검사 · 재계획
  └─ 외부 API 연동
        카카오 길찾기·주소 변환 · 기상청 단기예보 · 네이버 지역 검색 · 한국관광공사 TourAPI
```

**설계 원칙**
- **사실은 검색, 설명은 AI:** 장소·시간 같은 사실은 DB 검색과 엔진 계산으로 정합니다. LLM은 검색된 정보만 근거로 문장을 씁니다.
- **서버에서 다시 검사:** LLM 응답은 서버가 다시 검증합니다. 검증에 실패하거나 시간이 초과되면 기본 문구로 대체합니다.
- **로컬 실행:** 개인 여행 정보가 외부 AI 서비스로 나가지 않도록 LLM을 로컬(Ollama)에서 실행합니다.

### 기술 스택

| 영역 | 기술 |
| --- | --- |
| 웹 | React 19, React Router 8, Vite 8, MSW 3(개발용 mock), 네이버 지도 JavaScript API |
| 서버 | Java 21, Spring Boot 4.1.1, Spring Data JPA, Spring Security(JWT), Flyway |
| AI | Spring AI 2.0.1 + Ollama, EXAONE 3.5 7.8B (`exaone3.5:7.8b`) |
| DB | PostgreSQL 16 (Docker) |
| 외부 API | 카카오 모빌리티 길찾기·카카오 로컬(주소 변환), 기상청 단기예보, 네이버 지역 검색, 한국관광공사 TourAPI(KorService2) |

---

## 4. 결과

- **개인 조건을 반영한 일정 생성**
  - 시연 사례: 내장산, 부모님 동반, 가벼운 보행, "18시 이전 귀가" 요청 → 생성된 일정의 귀가 도착 예정 **16:48**
  - 같은 여행에서 "부모님이 피곤해하셔서 잠깐 쉬고 싶어"로 재계획 → 휴식을 넣고 일부 일정을 뺀 뒤에도 **17:13** 도착 (조건 유지)
- **데이터 구축**
  - 국립공원 탐방 코스 좌표 23개
  - 정읍·무주 지역 장소 5,066건
  - 관광공사 연계 장소 278건 중 275건에 원문 소개글 반영
- **응답 속도**
  - 일정 표시 1.4초
  - AI 여행기 생성 4.9초

<table align="center">
  <tr>
    <td align="center"><img src="./docs/presentation//assets/02-condition-card.png" alt="요청한 조건 (AI가 정리)" width="300"></td>
    <td align="center"><img src="./docs/presentation//assets/05-return-row.png" alt="생성된 일정의 귀가: 16:48 도착 예정" width="300"></td>
  </tr>
  <tr>
    <td align="center"><sub>요청한 조건 (AI가 정리)</sub></td>
    <td align="center"><sub>생성된 일정의 귀가: 16:48 도착 예정</sub></td>
  </tr>
</table>

---

## 5. 실행 방법

### 준비물

| 도구 | 버전 | 용도 |
| --- | --- | --- |
| JDK | 21 | 서버 실행 (Gradle Wrapper 포함) |
| Node.js | 20.19 이상 또는 22.12 이상 | 웹 개발 서버·빌드 |
| Docker | — | PostgreSQL 16 실행 |
| Ollama | — | 로컬 LLM 실행 (`ollama pull exaone3.5:7.8b`) |

> 화면만 확인하려면 Node.js만 있으면 됩니다. 아래 "화면만 보기"를 참고하세요.

### 화면만 보기 (mock 모드, 서버 없이)

`web/.env.development`의 `VITE_USE_MSW=true`로 실행하면 미리 준비한 mock 데이터로 전체 화면 흐름을 볼 수 있습니다.

```bash
cd web
npm install
npm run dev        # http://localhost:5173
```

### 전체 실행 (실제 서버 연동)

1. **DB 실행** (저장소 루트에서)
  - `.env`의 `POSTGRES_PASSWORD`를 원하는 값으로 채운 뒤 실행합니다.

   ```bash
   cp .env.example .env
   docker compose up -d
   ```

2. **서버 설정**
  - 예시 파일을 복사해 `application-local.yml`을 만들고, DB 비밀번호와 JWT 비밀키(32바이트 이상)를 채웁니다.

   ```bash
   cp server/src/main/resources/application-local.example.yml \
      server/src/main/resources/application-local.yml
   ```

  - 외부 API 키는 저장소 밖 `~/.npjourney/api-keys.properties`에 둡니다.
    - 설정 항목: `app.route.*`(카카오 길찾기), `app.geocode.*`(카카오 주소 변환), `app.weather.*`, `app.naver.*`, `app.tourapi.*`
    - 키가 없어도 서버는 실행되지만, 해당 기능은 비활성화됩니다.
  - API 키와 비밀번호는 저장소에 커밋하지 않습니다.
3. **LLM 실행**
  - `ollama pull exaone3.5:7.8b`로 모델을 받고, Ollama를 실행해 둡니다(기본 `http://localhost:11434`).
4. **서버 실행**
  - DB 테이블과 기초 데이터는 서버가 시작될 때 Flyway(V1~V14)가 자동으로 만듭니다.

   ```bash
   cd server
   ./gradlew bootRun --args='--spring.profiles.active=local,live-weather'
   ```

  - `live-weather`를 붙이면 기상청 날씨를 실제로 받아옵니다.
  - `fake` 프로필은 외부 API·LLM 없이 개발할 때 쓰는 가짜 구현입니다. 이 프로필로 실행하면 장소가 "(샘플)"로 표시되므로 시연에는 쓰지 않습니다.
5. **웹 실행**
  - `web/.env.development`의 `VITE_USE_MSW=false`로 바꾼 뒤 실행합니다.

   ```bash
   cd web
   npm install
   npm run dev
   ```

  - `/api` 요청은 Vite가 서버(8080)로 넘겨 줍니다.

---

## 6. 폴더 구조

```
NationalParkTourAI/
├── server/              # Spring Boot 서버 (패키지 com.npjourney)
│   └── src/main/
│       ├── java/com/npjourney/
│       │   ├── auth/, user/                # 로그인(JWT)·게스트·회원 프로필
│       │   ├── session/, journey/          # 조건 입력·Journey API
│       │   ├── pipeline/engine/            # Journey Engine (일정 계산·재계획)
│       │   ├── pipeline/search/            # 조건 기반 후보 검색 (SQL RAG)
│       │   ├── pipeline/llm/               # LLM 조건 추출·추천 이유·여행기
│       │   ├── pipeline/client/            # 카카오·기상청·네이버·TourAPI 연동
│       │   ├── record/                     # 사진·여행기·이벤트 로그
│       │   └── place/, theme/              # 장소·테마 카드
│       └── resources/db/migration/         # Flyway 스키마·기초 데이터 (V1~V14)
├── web/                 # React 모바일 웹 (src/pages, src/api, src/mocks)
├── data/seed/           # 시드 데이터
├── docs/                # 설계 문서
└── docker-compose.yml   # 로컬 PostgreSQL
```

---

## 7. 설계 문서 (`docs/`)

| 문서 | 위치 |
| --- | --- |
| 요구사항 정리서·요구사항 충족도 | `docs/requirements/` |
| SW 개발계획서, 정보구조도(IA) v1.4, 클래스 설계서 v3, Journey Engine 규칙, RAG 구현방안 | `docs/architecture/` |
| API 설계서 v1.2, API 계약 JSON 샘플, Postman 컬렉션 | `docs/api/`, `docs/contracts/`, `docs/postman/` |
| DB 스키마·ERD | `docs/database/` |
| 화면 디자인(Figma)·기능정의서 | `docs/design/` |
| 아키텍처 결정 기록(ADR) 36건 | `docs/adr/` |

---

## 8. 팀

| 역할 | 이름 | 주 담당 |
| --- | --- | --- |
| 프론트엔드 코어 | 장수민 | React 화면 구조·공통 컴포넌트, 핵심 흐름 화면, 실제 API 연동 |
| 백엔드 코어 | 김채현 | 로그인·DB·Journey API·Journey Engine·재계획 |
| AI·기록 백엔드 | 고채현 | LLM·후보 검색·사진/여행기/평가 로그 |
| 데이터·외부 연동 백엔드 | 신지원 | 데이터 적재·외부 API, 지도·지역 콘텐츠 화면 |

---

## 9. 출처

- 캐릭터 말풍선 글꼴 **KNPS 반달이체**, **KNPS 꼬미체**는 국립공원공단이 제작했습니다.
  - 파일 위치: `web/public/fonts/`
- 장소·관광 정보는 한국관광공사 TourAPI와 네이버 지역 검색 결과를 사용합니다. 화면에는 각 장소의 출처를 함께 표시합니다.
