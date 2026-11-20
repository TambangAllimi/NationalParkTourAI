# API 설계 문서

AI 기반 국립공원 초개인화 여행 매니저(탐방알리미)의 내부 REST API 설계와, 구현에 쓸 외부 API·공공데이터 후보를 하나로 정리한 문서다.

> **통합 안내**
> 이 문서는 아래 네 자료를 합쳤다. 내용은 줄이지 않고 원문 그대로 옮겼고, 보강한 내용은 `[보강]` 표시를 붙였다.
> - 260927_김채현_API설계서_v1.2.xlsx: 11개 시트(00~10)와 드롭다운 목록용 숨김 시트 1개. 2~11장과 부록에 모든 시트를 옮겼다.
> - API설계서_v1.2.pdf: 위 xlsx와 같은 내용이며 파일 형식만 다르다. 두 자료의 단어를 대조해 차이가 없음을 확인했다.
> - 구현용_외부API_리스트업.pdf: 외부 API 후보 정리(작성 기준일 2026-09-24). 12장에 옮겼다.
> - 공공데이터셋_필드조사.pdf: 공공데이터 필드 조사(작성 기준일 2026-09-24). 13장에 옮겼다.
>
> 14장은 내부 API와 외부 API를 이어 붙인 종합 정리이고, 15장은 최근 팀 결정과 이 API 설계서가 어긋나는 곳을 점검한 표다. 두 장은 원문에 없던 `[보강]` 내용이다.

## 목차

1. 문서 개요와 API 한눈에 보기
2. 공통 규약
3. API 명세
4. DTO 명세
5. 코드값(Enum)
6. 에러 코드
7. RAG·LLM 호출 맵
8. 화면과 API 매핑
9. F-ID 커버리지
10. 이벤트 카탈로그
11. 미결정(TBD)
12. 구현용 외부 API 리스트업
13. 공공데이터셋 필드 조사
14. 내부 API와 외부 API 종합 `[보강]`
15. 최신 결정 반영 점검 `[보강]`
16. 부록: 드롭다운 목록 시트

---

## 1. 문서 개요와 API 한눈에 보기

### 1.1 API 설계서 소개 (시트 `00_작성가이드`)

**AI 기반 국립공원 초개인화 여행 매니저 — API 설계서 v1.0**

클래스설계서 v3(9.1절 컨트롤러·엔드포인트)을 뼈대로 34개 API 전체를 확장 정의했습니다(v1.1: 팀 참고 API설계문서와 대조해 JRN-06·EDT-07 2건 추가, Base Path 확정). DB설계설명문서(9/21 v1.0)는 최신화 전 문서라 참조하지 않았고, db_schema_v5.sql·테이블명세서v3(v5 반영)를 기준으로 이해했습니다.

#### 1. 문서 정보

| 항목 | 내용 |
| --- | --- |
| 문서명 | API 설계서 (RESTful API 엔드포인트 명세) |
| 버전 / 작성일 | v1.1 (실작성본, 팀 참고문서 대조 고도화) / 2026-09-27 |
| 기준 문서(최신) | db_schema_v5.sql · 테이블명세서v3(v5 반영) · 클래스설계서v3(2026.09.21, v1.1 변경분 포함) · RAG구현방안v1.2 · 260923_고채현_RAG_LocalLLM · IA v1.4 · 화면별기능정의서v3 · 요구사항설계충족도분석(2026.09.27) · 요구사항정리서 · SDP |
| 참고했으나 부분 채택 | 260927_김채현_API설계서_v1_0.xlsx(팀원 작성본, IA v1.2 기준) — JRN-06(진행 화면 조회)·완료 해제 API·Base Path(/api/v1)·이벤트 2종 등 구조적으로 유효한 부분만 반영. budget이 String인 것 등 v5 스키마 이전 가정은 채택하지 않음 |
| 참고하지 않은 문서 | DB설계설명문서(2026.09.21 v1.0) — 예산·숙박 복원, 출발·귀가 노드, image_url·description·operating_hours, interests, reason_status, travel_estimated, reason_codes 등 v4~v5 변경이 반영되지 않은 구버전 |
| 이 문서의 뼈대 | 클래스설계서 9.1절 '컨트롤러와 엔드포인트' 표(10개 컨트롤러)를 그대로 채택해 32개 API로 확장. 참고 문서(User/Product/Order 예시)의 칼럼 구성(도메인·기능·요청·요청DTO·반환DTO·설명·벨리데이션·엔드포인트·인가)에 RAG·응답·추적 칼럼을 더한 이전 양식을 그대로 사용 |

#### 2. 시트 구성

| 시트 | 주로 보는 사람 | 용도 | 작성 상태 |
| --- | --- | --- | --- |
| 01_공통규약 | FE·BE·AI | Base Path·식별/인증·응답 래퍼·시간/ID 형식·AI 규칙 | 1차 확정(클래스설계서 채택분 위주) |
| 02_API명세 | FE·BE·AI | 핵심 시트. API 1개=1행, 34개 API 전체 | 1차 확정, 팀 리뷰 대상 |
| 03_DTO명세 | BE·FE | 02에서 쓰인 주요 DTO의 필드별 설명 | 핵심 DTO 위주 작성 |
| 04_코드값(Enum) | FE·BE | API 표기값↔DB 저장값↔화면 라벨 대응표(21개 enum) | 클래스설계서 5.1 그대로 |
| 05_에러코드 | FE·BE | ErrorCode·HTTP·발생조건·발생 API | 클래스설계서 11.2 + 누락 보완 제안 3건 |
| 06_RAG·LLM호출맵 | AI·BE | Step A~F, Step A'(재계획)가 어느 클래스·API로 동작하는지 | RAG v1.2 반영 |
| 07_화면-API매핑 | FE | IA v1.4 28개 화면이 호출하는 API 목록 | 1차 확정 |
| 08_F-ID커버리지 | PM·검수 | F01~F15별 연결 API 수 자동 집계(수식) | 자동 집계 |
| 09_이벤트카탈로그 | BE·분석 | F15 event_type과 payload 규격 | EventTypes 확정 4종 + 제안 4종 |
| 10_미결정(TBD) | 전원 | IA TBD-001~016 + 클래스설계서 미결정#1~14 병합·중복제거 + 팀 참고문서 대조 발견분 | 19건, AT-01~19 |

#### 3. 작성 순서 제안 (SDP 구현 단계와 맞춤)

| 순서 | 단계 | 작업 | 근거 |
| --- | --- | --- | --- |
| ① | 공통 | 01_공통규약 확정 → 04_코드값 → 05_에러코드 | 모든 API가 공통으로 참조 |
| ② | CORE 1 | F01·F02·F03 (Session · User · Theme) | SDP 5.2: CORE 1 |
| ③ | CORE 2 | F04·F05·F06 (Journey 생성 · Place) — LLM Step E 포함, 06 시트와 함께 작성 | SDP 5.2: CORE 2 |
| ④ | JOURNEY · MANAGE | F07~F11 (동선 · 수정 · 재계획 · 추천 근거) | SDP 5.2 |
| ⑤ | RECORD | F12~F15 (저장 · 사진 · 여행기 · 이벤트) | SDP 5.2 |
| ⑥ | 점검 | 07 · 08 시트로 화면/기능 누락 점검 → 10_미결정 정리 | 완료 기준 |

### 1.2 API 한눈에 보기 `[보강]`

02_API명세 시트의 34개 API를 도메인, 방식, 처리 성격별로 센 결과다.

| 도메인 | API 수 | API-ID |
| --- | --- | --- |
| User | 4 | USR-01, USR-02, USR-03, USR-04 |
| Session | 3 | SES-01, SES-02, SES-03 |
| Theme | 2 | THM-01, THM-02 |
| Journey | 6 | JRN-01, JRN-02, JRN-03, JRN-04, JRN-05, JRN-06 |
| JourneyEdit | 7 | EDT-01, EDT-02, EDT-03, EDT-04, EDT-05, EDT-06, EDT-07 |
| Place | 2 | PLC-01, PLC-02 |
| Photo | 5 | PHO-01, PHO-02, PHO-03, PHO-04, PHO-05 |
| Story | 4 | STY-01, STY-02, STY-03, STY-04 |
| Event | 1 | EVT-01 |
| Admin | 1 | ADM-01 |

**HTTP 방식:** POST 13건, GET 12건, PUT 5건, PATCH 4건

**처리 방식:** 규칙(결정론) 17건, 조회 11건, 혼합(규칙+LLM) 5건, LLM 1건

**담당 트랙:** 백엔드 27건, 협업 6건, AI 1건

**구현 단계(SDP):** CORE 1 9건, CORE 2 4건, RECORD 11건, MANAGE 9건, DATA 1건

**인가 등급:** 공개 4건, 세션·본인 소유 26건, 세션(게스트 허용) 3건, 관리자 1건

**상태:** 확정 31건, 검토중 3건


- 문서 곳곳에 API 개수가 32개와 34개로 섞여 적혀 있다. 시트를 직접 세면 34개다(15장 참조).
- LLM이 관여하는 API는 SES-02, JRN-01, EDT-02, EDT-05, EDT-06, STY-01이다. 처리 방식이 '혼합(규칙+LLM)'인 5개와 'LLM'인 1개다. EDT-01(편집 미리보기)은 Step B~D만 쓰고 LLM을 호출하지 않는다. 나머지는 규칙 기반이거나 단순 조회다(7장 참조).
- 외부 API를 호출하는 내부 API는 JRN-01(지도 경로), JRN-06(기상청, 선택), ADM-01(지오코딩)이다.

---

## 2. 공통 규약 (시트 `01_공통규약`)

원문 시트 제목: 01. 공통규약

클래스설계서 9.1의 엔드포인트 표기와 11장(예외·트랜잭션)을 그대로 따릅니다. '검토 필요'는 클래스설계서에도 명시적 결정이 없는 항목입니다.

| 구분 | 항목 | 규칙 | 근거 문서 | 상태 |
| --- | --- | --- | --- | --- |
| 기본 | Base Path | /api/v1  (버전 접두어 포함) | 클래스설계서 9.1 원문은 /api(접두어 없음)이지만, 별도로 작성된 팀 참고 API설계문서 초안과 팀원(고채현) 작성본이 독립적으로 모두 /api/v1을 채택해 실질적 팀 합의로 판단, /api/v1로 확정. 이하 모든 엔드포인트에 /api/v1 접두어 적용 | 확정(AT-18 해소) |
| 기본 | 요청·응답 형식 | JSON, UTF-8. 사진 업로드(PHO-01)만 multipart/form-data | 클래스설계서 8.4 PhotoUploadRequestDto | 확정 |
| 식별·인증 | 사용자 식별 | 클래스설계서 9.1은 userId를 path variable(/api/users/{userId}/...) 또는 query(?userId=)로 그대로 받는다. 별도 인증 헤더·토큰 방식은 명시되어 있지 않음 | 클래스설계서 9.1 | 검토 필요(AT-16 — 팀원 별도 작성본도 같은 항목을 '결정 필요'로 남겨둠, 아직 미해소) |
| 식별·인증 | 인가 등급 | 공개(로그인·세션 불필요) / 세션(게스트 허용) / 세션·본인 소유 / 관리자 | IA v1.4 '인증' 칼럼 + 02시트 인가 칼럼 | 확정 |
| ID | Journey ID | UUID(gen_random_uuid, 추측 불가 — URL에 노출) | db_schema_v5 journey.journey_id | 확정 |
| ID | 그 외 ID | userId·sessionId: String(UUID 문자열) / themeId·courseId·poiId·itemId·photoId·storyId·logId: Long | 클래스설계서 6장 | 확정 |
| ID | 세션 ID 발급 주체 | session_condition.session_id는 '@Id. UUID 문자열을 직접 할당'으로만 명시. 서버가 생성해 응답(SES-01)으로 반환하는 것으로 가정 | 클래스설계서 6.3, 09_API명세 SES-01 비고 | 가정(검토 필요) |
| ID | 장소 식별 | (placeType, placeRefId) 한 쌍으로 식별. DB 레벨 FK 없음, 존재 검증은 PlaceResolver | db_schema_v5 다형 참조 + 클래스설계서 10.3 | 확정 |
| 응답 | 성공 응답 래퍼 | `ApiResultDto<T>` = { success: true, data: T, error: null } | 클래스설계서 2.2·8.1 | 확정 |
| 응답 | 오류 응답 | ApiResultDto = { success: false, data: null, error: { code, message } }. code는 05_에러코드의 ErrorCode 문자열 | 클래스설계서 11.2 | 확정 |
| 응답 | HTTP 상태 코드 | 200 조회·수정 / 201 생성 / 204 삭제(현재 삭제 API 없음) / 400 요청 검증 실패 / 404 대상 없음 / 409 상태 충돌·중복 / 502 외부 호출 실패. 401/403은 명시 없음(05시트 참고) | 클래스설계서 11.2 | 확정(401/403은 제안) |
| 형식 | 날짜·시각 | 날짜 YYYY-MM-DD, 시각 OffsetDateTime(ISO-8601+오프셋), 하루 중 시각 LocalTime(HH:mm) | db_schema_v5 timestamptz, 클래스설계서 6장 | 확정 |
| 형식 | JSON 필드명 | camelCase. DTO는 Java record | 클래스설계서 2.2·8장 | 확정 |
| 형식 | enum 표기 | API는 영문 상수(예: NAEJANGSAN), DB에는 dbValue()로 한글/소문자 저장. 화면 라벨은 04_코드값(Enum) 참조 | 클래스설계서 5.1 | 확정 |
| 형식 | null 표기 | 값이 없는 필드는 생략하지 않고 null로 내려줌 | - | 제안 |
| AI | LLM 호출 범위 | LLM은 Step A(조건추출, D-4) · Step A'(재계획 사유 해석, 같은 호출 지점 재사용) · Step E(추천사유) · Step F(여행기) — 물리적 호출 지점은 3곳(A/E/F)으로 유지 | RAG구현방안v1.2 6장, 클래스설계서 1.3 | 확정 |
| AI | Step E 비동기 처리 | Journey 생성/편집/재계획은 Step B~D를 마치고 reasonStatus=PENDING으로 저장·응답한 뒤, Step E는 후속 실행으로 recommendReason과 reasonStatus(DONE/FAILED)를 채운다. 프론트는 GET /api/journeys/{id} 폴링으로 완료를 확인 | RAG구현방안v1.2 4.3절 'Step E 응답 시간 관리', 클래스설계서 10.1·11.1 | 확정(동기 유지 여부는 3주차 실측, AT-11) |
| AI | LLM 실패 처리 | Step E 실패: Journey 생성은 성공 유지, recommendReason=null, reasonStatus=FAILED, event_log 기록. Step A 응답이 허용값 밖이면 해당 필드만 null 처리하고 세션 저장은 계속 진행 | 클래스설계서 11.1 | 확정 |
| AI | 폼 값 우선 병합 | D-3 폼 값이 1차 입력원. Step A 결과는 세션에서 비어 있는 항목만 채우고(ConditionMergePolicy), 폼 값과 다른 값이 나오면 반영하지 않고 event_log(condition_conflict)에 기록 | RAG구현방안v1.2 4.3절, 클래스설계서 8.7·11.1 | 확정 |
| AI | 로컬 LLM 모델·파라미터 | EXAONE-3.5-7.8B-Instruct(3주차 비교 후 최종 확정). Step A: temperature=0.0 + Ollama response_format=json_object. Step E: temperature=0.2~0.3. Step F: temperature=0.7 | 260923_고채현_RAG_LocalLLM | 확정(모델 최종 후보는 3주차 결정) |
| AI | 출처 규칙 | 장소를 반환하는 모든 DTO는 source·sourceUrl 포함. 배지: PLAN_A_OFFICIAL→'공식정보', 그 외→'참고정보' | RAG구현방안v1.2 3.3, IA B-1a | 확정 |
| AI | 스냅샷 원칙 | Journey 응답의 장소명·좌표·출처는 journey_item에 저장된 스냅샷 값을 사용(원천 재조회 안 함) | 클래스설계서 1.4 | 확정 |
| AI | 성능 로그 | Step A·A'·E·F 호출마다 event_log(event_type='llm_call', payload={step, latency_ms, model}) 기록 (EventLoggingLlmClient 데코레이터가 자동 기록) | 클래스설계서 10.3·10.14, SDP 8.1 | 확정 |
| 트랜잭션 | 외부 호출과 DB | LLM·지도 API 호출은 트랜잭션 밖. 조립 결과 저장만 짧은 트랜잭션(JourneyService.save). Step E 후속 실행도 짧은 트랜잭션(updateReasons) | 클래스설계서 11.1 | 확정 |
| 트랜잭션 | 편집 미리보기/적용 | previewEdit는 readOnly 트랜잭션, 저장·LLM 호출 없음. applyEdit는 변경+JourneyEditLog 기록을 한 트랜잭션에서 처리 후 변경 항목의 Step E만 후속 실행 | 클래스설계서 1.4·11.1 | 확정 |
| 지도 | 경로 데이터 | 폴리라인 미저장. mapRoute=origin+items 좌표를 seqNo순 연결한 직선. 구간별 estimated=true면 점선 표시(B-5) | db_schema_v5 결정, 클래스설계서 8.2 RouteSegmentDto | 확정(약관 확인 후 재검토, AT-05) |
| 출발·귀가 | 구간 처리 | 출발지→첫 장소, 마지막 장소→귀가지(기본값=출발지) 이동시간은 journey_item이 아니라 journey 헤더(origin_*, return_*)에 저장. 예상 귀가 시각은 저장하지 않고 '마지막 장소 출발시간 + returnTravelMin'으로 매 응답 시 계산 | db_schema_v5 journey v4 변경, 클래스설계서 6.9·8.2 | 확정 |

---

## 3. API 명세 (시트 `02_API명세`)

02. API 명세 — 32개 API 전체 (클래스설계서 9.1 기준 확장)

설명은 【언제】→【하는 일】→【주의】 3단 규칙. AT-번호는 10_미결정(TBD) 시트 참조. 노란 칸은 향후 팀이 추가 행을 넣을 자리입니다.

원문은 API 1개가 1행이고 25개 열이다. 표로 옮기면 읽을 수 없어 3.1에 목록 요약표를 두고, 3.2에 API마다 25개 열의 값을 모두 옮겼다. 값이 비어 있는 열은 생략했다.

### 3.1 목록 요약표

| No | 도메인 | 기능명 | F-ID | 화면 ID | Method | 엔드포인트 | 인가 | 처리 방식 | 담당 트랙 | 구현 단계 | 상태 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| USR-01 | User | 게스트 사용자 생성 | F12 | S-001(최초 진입) | POST | /api/v1/users/guest | 공개 | 규칙(결정론) | 백엔드 | CORE 1 | 확정 |
| USR-02 | User | 내 프로필 조회 | F02 | R-4, D-3(재방문 판별) | GET | /api/v1/users/{userId}/profile | 세션·본인 소유 | 조회 | 백엔드 | CORE 1 | 확정 |
| USR-03 | User | 내 프로필 수정 | F02 | R-4 | PUT | /api/v1/users/{userId}/profile | 세션·본인 소유 | 규칙(결정론) | 백엔드 | CORE 1 | 확정 |
| USR-04 | User | 재방문 프리필 조회 | F02 | D-3 | GET | /api/v1/users/{userId}/prefill | 세션·본인 소유 | 조회 | 백엔드 | CORE 1 | 확정 |
| SES-01 | Session | 조건 입력 폼 저장 | F01 | D-3, D-3a, D-3b, D-3c | POST | /api/v1/sessions | 세션(게스트 허용) | 규칙(결정론) | 백엔드 | CORE 1 | 확정 |
| SES-02 | Session | 반달이 대화형 보완 입력(자연어 조건 추출) | F01, F02 | D-4 | POST | /api/v1/sessions/extract | 세션(게스트 허용) | 혼합(규칙+LLM) | 협업 | CORE 1 | 확정 |
| SES-03 | Session | 세션 조건 조회 | F01 | D-3(재진입), B-1 | GET | /api/v1/sessions/{sessionId} | 세션·본인 소유 | 조회 | 백엔드 | CORE 1 | 확정 |
| THM-01 | Theme | 테마 카드 목록 조회 | F03 | D-1 | GET | /api/v1/themes | 공개 | 조회 | 백엔드 | CORE 1 | 확정 |
| THM-02 | Theme | 테마 상세(스토리·미니 일정) 조회 | F03 | D-1a | GET | /api/v1/themes/{themeId} | 공개 | 조회 | 백엔드 | CORE 1 | 검토중 |
| JRN-01 | Journey | Journey 자동 생성 | F04, F05, F06, F07, F08, F11 | D-4 → B-1 | POST | /api/v1/journeys | 세션·본인 소유 | 혼합(규칙+LLM) | 협업 | CORE 2 | 확정 |
| JRN-02 | Journey | Journey 상세 조회(일정표·지도·추천이유) | F04, F08, F11 | B-1, B-1a, B-4, B-5, M-5 | GET | /api/v1/journeys/{journeyId} | 세션·본인 소유 | 조회 | 백엔드 | CORE 2 | 확정 |
| JRN-03 | Journey | 내 여행 목록 조회 | F12 | R-3 | GET | /api/v1/journeys | 세션·본인 소유 | 조회 | 백엔드 | RECORD | 확정 |
| JRN-04 | Journey | Journey 상태 변경 | F12 | B-1('여행 시작'), M-1/R-1('여행 종료') | PATCH | /api/v1/journeys/{journeyId}/status | 세션·본인 소유 | 규칙(결정론) | 백엔드 | MANAGE | 확정 |
| JRN-05 | Journey | 여행 메모 저장 | F13, F14 | R-1('오늘 기억하고 싶은 순간') | PUT | /api/v1/journeys/{id}/memo | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| JRN-06 | Journey | 진행 화면 조회(현재·다음·체크리스트·날씨) | F10, F13 | M-1 | GET | /api/v1/journeys/{id}/live | 세션·본인 소유 | 조회 | 백엔드 | MANAGE | 확정 |
| EDT-01 | JourneyEdit | 일정 편집 미리보기(저장 없음) | F09 | M-2('변경사항 확인'), B-3('+35분' 안내) | POST | /api/v1/journeys/{id}/edit/preview | 세션·본인 소유 | 규칙(결정론) | 협업 | MANAGE | 확정 |
| EDT-02 | JourneyEdit | 일정 편집 적용(저장) | F09 | M-2('적용'), B-3('추가할까요?' 확인) | POST | /api/v1/journeys/{id}/edit/apply | 세션·본인 소유 | 혼합(규칙+LLM) | 협업 | MANAGE | 확정 |
| EDT-03 | JourneyEdit | 대체 후보 조회 | F09 | M-2('바꾸기') | GET | /api/v1/journeys/{id}/items/{itemId}/candidates | 세션·본인 소유 | 조회 | 백엔드 | MANAGE | 확정 |
| EDT-04 | JourneyEdit | 일정 항목 완료 처리 | F10 | M-1(체크리스트) | PATCH | /api/v1/journeys/{id}/items/{itemId}/complete | 세션·본인 소유 | 규칙(결정론) | 백엔드 | MANAGE | 확정 |
| EDT-05 | JourneyEdit | 재계획 제안 요청 | F10 | M-3('변경안 확인') → M-4 | POST | /api/v1/journeys/{id}/replan | 세션·본인 소유 | 혼합(규칙+LLM) | 협업 | MANAGE | 확정 |
| EDT-06 | JourneyEdit | 재계획 확정 | F10 | M-4('변경안 적용') | POST | /api/v1/journeys/{id}/replan/confirm | 세션·본인 소유 | 혼합(규칙+LLM) | 협업 | MANAGE | 확정 |
| EDT-07 | JourneyEdit | 일정 항목 완료 해제 | F10 | M-1(체크리스트, 실수 취소) | PATCH | /api/v1/journeys/{id}/items/{itemId}/uncomplete | 세션·본인 소유 | 규칙(결정론) | 백엔드 | MANAGE | 확정 |
| PLC-01 | Place | 지역 콘텐츠 목록 조회 | F06 | B-2 | GET | /api/v1/places/local | 세션·본인 소유 | 규칙(결정론) | 백엔드 | CORE 2 | 확정 |
| PLC-02 | Place | 장소 상세 조회 | F06, F08 | B-3(바텀시트), B-5(하단 카드) | GET | /api/v1/places/{placeType}/{placeRefId} | 공개 | 조회 | 백엔드 | CORE 2 | 확정 |
| PHO-01 | Photo | 사진 업로드 | F13 | R-1('사진 추가'), M-1('오늘의 추억') | POST | /api/v1/journeys/{id}/photos | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| PHO-02 | Photo | 사진 자동 매칭 | F13 | R-1 | POST | /api/v1/journeys/{id}/photos/auto-match | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| PHO-03 | Photo | 사진 수동 매칭 | F13 | R-1(편집 연필 아이콘) | PUT | /api/v1/photos/{photoId}/match | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| PHO-04 | Photo | 사진 메모 수정 | F13 | R-1 | PATCH | /api/v1/photos/{photoId}/memo | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 검토중 |
| PHO-05 | Photo | 사진 목록 조회(읽기 전용, 매칭 안 함) | F13 | R-1, M-1('오늘의 추억'), R-2 | GET | /api/v1/journeys/{id}/photos | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 검토중 |
| STY-01 | Story | AI 여행기 생성 | F14 | R-1('AI 여행기 만들기') → R-2 | POST | /api/v1/journeys/{id}/story | 세션·본인 소유 | LLM | AI | RECORD | 확정 |
| STY-02 | Story | 여행기 조회 | F14 | R-2, R-5(카드 탭 시 읽기전용) | GET | /api/v1/journeys/{id}/story | 세션·본인 소유 | 조회 | 백엔드 | RECORD | 검토중 |
| STY-03 | Story | 여행기 본문 수정 | F14 | R-2('저장') | PUT | /api/v1/journeys/{id}/story | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| STY-04 | Story | 별점·재사용 의향 등록 | F15 | R-2(평가 섹션, '확인') | PUT | /api/v1/journeys/{id}/story/rating | 세션·본인 소유 | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| EVT-01 | Event | 행동/평가 이벤트 기록 | F15 | 전체 화면(선택·조회·수정·재계획 요청 등) | POST | /api/v1/events | 세션(게스트 허용) | 규칙(결정론) | 백엔드 | RECORD | 확정 |
| ADM-01 | Admin | 장소 데이터 일괄 적재 | - | - (관리자 전용, 화면 없음) | POST | /api/v1/admin/places/import | 관리자 | 규칙(결정론) | 백엔드 | DATA | 확정 |

### 3.2 API별 상세

#### 3.2.1 User

##### USR-01 게스트 사용자 생성

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | USR-01 |
|  | 도메인 | User |
|  | 기능명 | 게스트 사용자 생성 |
|  | F-ID | F12 |
|  | 화면 ID | S-001(최초 진입) |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/users/guest |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<GuestSessionResponseDto>` |
| 설명·규칙 | 설명 | 【언제】앱을 처음 실행했거나 저장된 사용자 식별자가 없을 때 클라이언트가 자동 호출<br>【하는 일】① UUID 문자열로 게스트 user_id 생성(AppUser.createGuest) ② app_user에 is_guest=true로 저장 ③ 생성된 userId 반환<br>【주의】클라이언트는 반환된 userId를 로컬에 보관해 이후 모든 요청에 사용해야 함. 게스트 세션 유지기간·정식 계정 전환 경로는 미확정(AT-14) |
|  | 벨리데이션 | 없음 |
|  | 인가 | 공개 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: app_user |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | - |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | UserController → UserService.createGuest |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-14(게스트 세션 유지기간·정식 계정 전환) |

##### USR-02 내 프로필 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | USR-02 |
|  | 도메인 | User |
|  | 기능명 | 내 프로필 조회 |
|  | F-ID | F02 |
|  | 화면 ID | R-4, D-3(재방문 판별) |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/users/{userId}/profile |
|  | 요청 파라미터 (Path·Query·Header) | Path: userId(String, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<UserProfileResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-4 내 프로필 화면 진입 시<br>【하는 일】userId로 user_profile 조회. 레코드가 없으면(첫 방문) 모든 필드가 null인 응답을 반환(예외 아님)<br>【주의】staminaLevel·travelStyle·foodPref·mobilityPref·interests 모두 null 가능. R-4는 null 항목을 '아직 없음'으로 표시 |
|  | 벨리데이션 | userId: 존재하는 app_user (없으면 USER_NOT_FOUND) |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: user_profile |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | USER_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | UserController → UserProfileService.get |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

##### USR-03 내 프로필 수정

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | USR-03 |
|  | 도메인 | User |
|  | 기능명 | 내 프로필 수정 |
|  | F-ID | F02 |
|  | 화면 ID | R-4 |
| 요청 | 요청 (Method) | PUT |
|  | 엔드포인트 | /api/v1/users/{userId}/profile |
|  | 요청 파라미터 (Path·Query·Header) | Path: userId(String, 필수) |
|  | 요청 DTO (Body) | UserProfileRequestDto{staminaLevel, travelStyle, foodPref, mobilityPref, interests} |
|  | 반환 DTO (data) | `ApiResultDto<UserProfileResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-4에서 체력·여행성향·음식취향·이동선호·관심사 태그를 직접 탭해 수정하고 저장할 때<br>【하는 일】userId로 user_profile upsert(UserProfileService.upsert). 처음이면 신규 생성, 있으면 갱신<br>【주의】이 API가 유일한 '수동' 갱신 경로이며, D-4 대화 신호의 자동 승격 로직은 클래스설계서에 별도 서비스로 명시돼 있지 않음(요구사항 설계 충족도 분석 '부분만족' 지적) |
|  | 벨리데이션 | staminaLevel: LIGHT/NORMAL/ACTIVE 또는 null<br>mobilityPref: PRIVATE_CAR/PUBLIC_TRANSPORT/GROUP_BUS 또는 null<br>travelStyle·interests: 콤마 구분 자유텍스트 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: app_user(존재확인)<br>W: user_profile |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | USER_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | UserController → UserProfileService.upsert |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

##### USR-04 재방문 프리필 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | USR-04 |
|  | 도메인 | User |
|  | 기능명 | 재방문 프리필 조회 |
|  | F-ID | F02 |
|  | 화면 ID | D-3 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/users/{userId}/prefill |
|  | 요청 파라미터 (Path·Query·Header) | Path: userId(String, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<SessionPrefillResponseDto>` |
| 설명·규칙 | 설명 | 【언제】D-3 조건 입력 폼 진입 시, 재방문 사용자인지 판별하고 기본값을 채우기 위해 호출<br>【하는 일】① user_profile 조회 ② 가장 최근 session_condition 조회 ③ 두 값을 함께 반환해 폼 기본값으로 사용<br>【주의】lastSession은 '이번 여행에서만 달라지는 것'이라 예산·동반자 등은 참고용일 뿐 그대로 복사하면 안 됨(요구사항정리서 2.4 개인화 원칙) |
|  | 벨리데이션 | userId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: user_profile, session_condition |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | USER_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | UserController → SessionConditionService.prefill |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

#### 3.2.2 Session

##### SES-01 조건 입력 폼 저장

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | SES-01 |
|  | 도메인 | Session |
|  | 기능명 | 조건 입력 폼 저장 |
|  | F-ID | F01 |
|  | 화면 ID | D-3, D-3a, D-3b, D-3c |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/sessions |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | SessionConditionRequestDto{userId, themeId, region, purpose, companion, foodPref, date, durationType,<br>departurePoint, departureLat, departureLng, availableTimeStart, availableTimeEnd, transport,<br>maxWalkLevel, budget, accommodationNeeded, accommodationType, groupMeta} |
|  | 반환 DTO (data) | `ApiResultDto<SessionConditionResponseDto>` |
| 설명·규칙 | 설명 | 【언제】D-3(+D-3a 예산, D-3b 숙박, D-3c 단체버스) 멀티스텝 폼을 모두 마치고 D-4로 넘어가기 직전<br>【하는 일】① session_condition 신규 저장(SessionConditionService.saveForm) ② transport=단체버스이면 group_meta도 함께 저장<br>【주의】이 시점에는 Step A(LLM)를 호출하지 않음. budget/accommodationNeeded/accommodationType은 D-3a/D-3b를 건너뛰면 null/false로 저장(요구사항정리서 F01·2.4에 따라 컬럼 유지). session_id는 서버가 생성해 응답으로 반환하는 것으로 가정(명세서에 발급 주체 명시 없음) |
|  | 벨리데이션 | region: NAEJANGSAN/DEOGYUSAN 또는 null<br>durationType: DAY_TRIP/ONE_NIGHT<br>transport: 3값 중 하나<br>maxWalkLevel: 3값 중 하나<br>accommodationType: accommodationNeeded=true면 필수 입력 권장<br>departureLat·Lng: 위경도 범위(유효성 조건 TBD, AT-06) |
|  | 인가 | 세션(게스트 허용) |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: theme_card(themeId 검증)<br>W: session_condition, group_meta |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | SessionController → SessionConditionService.saveForm |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |
|  | 비고 · TBD | session_id 발급 주체는 01시트 'ID' 항목 참고 |

##### SES-02 반달이 대화형 보완 입력(자연어 조건 추출)

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | SES-02 |
|  | 도메인 | Session |
|  | 기능명 | 반달이 대화형 보완 입력(자연어 조건 추출) |
|  | F-ID | F01, F02 |
|  | 화면 ID | D-4 |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/sessions/extract |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | ConditionExtractRequestDto{userId, sessionId(필수), themeId, userText(선택), quickAnswers(선택, `List<String>`)} |
|  | 반환 DTO (data) | `ApiResultDto<SessionConditionResponseDto>` |
| 설명·규칙 | 설명 | 【언제】D-4에서 사용자가 빠른답변 칩을 고르거나 자유 텍스트를 입력할 때(턴마다 또는 'Journey 만들기' 직전 누적 호출)<br>【하는 일】① quickAnswers는 LLM 호출 없이 코드로 매핑(applyQuickAnswers)해 travelStyle/restLevel/foodPref에 반영 ② userText가 있을 때만 【LLM·Step A】(temperature=0.0, json_object 강제)로 조건 JSON 추출 ③ ConditionMergePolicy로 세션에 이미 채워진 값은 덮어쓰지 않고 빈 항목만 채움 ④ 폼 값과 다른 값이 나오면 반영하지 않고 event_log(condition_conflict) 기록<br>【주의】userText도 quickAnswers도 없으면 LLM을 호출하지 않고 세션을 그대로 반환. 재계획 사유 해석(EDT-05)도 이 서비스의 같은 호출 지점을 재사용함(step='A-replan') |
|  | 벨리데이션 | sessionId: 필수, 존재하는 세션<br>userText: 선택(길이 상한 TBD)<br>Step A 응답: 허용값 목록 밖이면 해당 필드만 null |
|  | 인가 | 세션(게스트 허용) |
| RAG·AI 관여 | 처리 방식 | 혼합(규칙+LLM) |
|  | RAG 단계 | Step A |
|  | LLM 호출 (1회 호출당) | 0~1회(userText 있을 때만) |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: user_profile(프롬프트 주입), session_condition<br>W: session_condition, event_log(llm_call, condition_conflict) |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | SESSION_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | SessionController → SessionConditionService.extractAndSave → ConditionExtractionService.extract |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

##### SES-03 세션 조건 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | SES-03 |
|  | 도메인 | Session |
|  | 기능명 | 세션 조건 조회 |
|  | F-ID | F01 |
|  | 화면 ID | D-3(재진입), B-1 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/sessions/{sessionId} |
|  | 요청 파라미터 (Path·Query·Header) | Path: sessionId(String, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<SessionConditionResponseDto>` |
| 설명·규칙 | 설명 | 【언제】폼을 이어서 작성하거나 Journey 화면에서 원 조건을 다시 확인할 때<br>【하는 일】session_condition + group_meta를 조회해 반환<br>【주의】세션이 만료(AT-15, 게스트 세션 유지기간 미확정)되어 없을 수 있음 |
|  | 벨리데이션 | sessionId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: session_condition, group_meta |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | SESSION_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | SessionController → SessionConditionService.get |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

#### 3.2.3 Theme

##### THM-01 테마 카드 목록 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | THM-01 |
|  | 도메인 | Theme |
|  | 기능명 | 테마 카드 목록 조회 |
|  | F-ID | F03 |
|  | 화면 ID | D-1 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/themes |
|  | 요청 파라미터 (Path·Query·Header) | Query: region(선택) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<List<ThemeCardResponseDto>>` |
| 설명·규칙 | 설명 | 【언제】D-1 테마 카드 추천 화면 진입(앱 최초 화면) 시<br>【하는 일】① region 지정 시 해당 권역+권역무관(NULL) 테마 함께 조회, 없으면 전체 sort_order순 조회(ThemeCardService.findAll) ② 각 테마의 미니 일정(items: 코스·식음·관광 순서 목록)도 함께 반환(ThemeCardItemRepository.findAllWithPlaceByThemeIds로 한 번에 조회)<br>【주의】imageUrl이 null인 카드는 클라이언트가 기본 이미지로 대체(v4 추가 컬럼, 이용범위 확인 전이라 값이 비어 있을 수 있음) |
|  | 벨리데이션 | region: NAEJANGSAN/DEOGYUSAN 또는 없음(그 밖의 값은 400 INVALID_REQUEST) |
|  | 인가 | 공개 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: theme_card, theme_card_item, national_park_course, local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | - |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | ThemeController.list → ThemeCardService.findAll |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 확정 |

##### THM-02 테마 상세(스토리·미니 일정) 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | THM-02 |
|  | 도메인 | Theme |
|  | 기능명 | 테마 상세(스토리·미니 일정) 조회 |
|  | F-ID | F03 |
|  | 화면 ID | D-1a |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/themes/{themeId} |
|  | 요청 파라미터 (Path·Query·Header) | Path: themeId(Long, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<ThemeCardResponseDto>` |
| 설명·규칙 | 설명 | 【언제】D-1에서 카드를 짧게 탭했을 때<br>【하는 일】theme_card 단건 + 미니 일정 목록(ThemeCardItemRepository.findAllWithPlaceByThemeId, seq_no 순) 조회. 응답 모양은 THM-01 항목과 같다<br>【주의】introStory는 팀이 사전 정의한 장소 범위 안에서 생성형 AI로 사전에 보강된 정적 문구이며, 이 API 호출 시점에는 LLM을 호출하지 않음(런타임 호출 대상 아님) |
|  | 벨리데이션 | themeId 존재 |
|  | 인가 | 공개 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: theme_card, theme_card_item, national_park_course, local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | THEME_NOT_FOUND(보완 제안), INVALID_REQUEST(themeId가 숫자가 아님) |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | ThemeController.get → ThemeCardService.findById |
|  | 구현 단계 (SDP) | CORE 1 |
|  | 상태 | 검토중 |
|  | 비고 · TBD | THEME_NOT_FOUND가 클래스설계서 11.2 목록에 없음 — 05시트에 보완 제안 |

#### 3.2.4 Journey

##### JRN-01 Journey 자동 생성

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-01 |
|  | 도메인 | Journey |
|  | 기능명 | Journey 자동 생성 |
|  | F-ID | F04, F05, F06, F07, F08, F11 |
|  | 화면 ID | D-4 → B-1 |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | JourneyCreateRequestDto{sessionId} |
|  | 반환 DTO (data) | `ApiResultDto<JourneyResponseDto>` |
| 설명·규칙 | 설명 | 【언제】D-4에서 'Journey 만들기'를 눌러 조건이 확정된 직후<br>【하는 일】JourneyOrchestrator.create가 순서대로 실행: ① Step B 후보 검색(source 우선 정렬 + local_poi 반경, 0건이면 Step B-2 4단계 완화→테마 폴백) ② Step C 이동시간 계산(출발지→후보, 후보간, 마지막장소→귀가지 포함, 실패 시 근사치estimated=true) ③ Step D Journey Engine이 순서·시간표 확정(카테고리 우선+최근접, 체력 상한, 식사시간대 규칙, 귀가 도착 마감 검증) ④ journey/journey_item을 reasonStatus=PENDING으로 저장하고 즉시 응답 ⑤ 【LLM·Step E】(temperature=0.2~0.3) 추천 이유는 후속(비동기) 실행되어 완료되면 reasonStatus=DONE으로 갱신<br>【주의】응답 시점에는 각 item의 recommendReason이 null일 수 있음(reasonStatus=PENDING). 프론트는 GET /api/journeys/{id}를 폴링해 DONE이 되면 채운다. Step E가 최종 실패하면 reasonStatus=FAILED(DB 필드 기반 기본 문구 표시) |
|  | 벨리데이션 | sessionId: 필수, 존재. 세션에 최소 조건(동반자·이동수단·기간·권역)이 비어 있어도 에러가 아니며 후보 0건→테마 폴백으로 처리 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 혼합(규칙+LLM) |
|  | RAG 단계 | Step B~D,E(비동기) |
|  | LLM 호출 (1회 호출당) | 1회(Step E, 후속) |
|  | 외부 API | 지도 경로(RouteClient) |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: session_condition, group_meta, national_park_course, local_poi, theme_card, theme_card_course, user_profile(체력), event_log(과거 평점)<br>W: journey, journey_item, event_log(llm_call) |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | SESSION_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyOrchestrator.create(트랜잭션 없음) → JourneyService.save(짧은 트랜잭션) |
|  | 구현 단계 (SDP) | CORE 2 |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-11(Step E 비동기 채택 여부, 3주차 실측) / AT-13(게스트 staminaLevel 기본값) / AT-12(과거 낮은 평점 반영 기준) |

##### JRN-02 Journey 상세 조회(일정표·지도·추천이유)

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-02 |
|  | 도메인 | Journey |
|  | 기능명 | Journey 상세 조회(일정표·지도·추천이유) |
|  | F-ID | F04, F08, F11 |
|  | 화면 ID | B-1, B-1a, B-4, B-5, M-5 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/journeys/{journeyId} |
|  | 요청 파라미터 (Path·Query·Header) | Path: journeyId(UUID, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<JourneyResponseDto>` |
| 설명·규칙 | 설명 | 【언제】B-1 진입, 지도 탭(B-5) 전환, 추천 근거(M-5) 확인, Step E 완료 여부 확인을 위한 반복 폴링<br>【하는 일】① journey + items(seqNo순) 조회(findWithItemsByJourneyId, @EntityGraph) ② origin/timing/segments 조립(출발·귀가 노드, 근사치 여부) ③ mapRoute는 origin 좌표부터 items 좌표를 seqNo순으로 연결한 직선 좌표열<br>【주의】reasonStatus가 PENDING이면 각 item.recommendReason은 null → B-1/M-5는 '추천 이유를 준비 중이에요' 표시. FAILED면 프론트가 DB 필드(난이도·소요시간·source)로 기본 문구를 조합. routeEstimated 또는 segment.estimated=true면 B-5는 점선 표시. M-5는 이 응답의 items[itemId] 필드를 그대로 쓰며 별도 엔드포인트가 없음(클래스설계서 9.1 기준) |
|  | 벨리데이션 | journeyId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyService.get |
|  | 구현 단계 (SDP) | CORE 2 |
|  | 상태 | 확정 |

##### JRN-03 내 여행 목록 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-03 |
|  | 도메인 | Journey |
|  | 기능명 | 내 여행 목록 조회 |
|  | F-ID | F12 |
|  | 화면 ID | R-3 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/journeys |
|  | 요청 파라미터 (Path·Query·Header) | Query: userId(필수), status(선택) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<List<JourneySummaryResponseDto>>` |
| 설명·규칙 | 설명 | 【언제】R-3 내 여행 목록 진입/'계획중·진행중·종료' 탭 전환 시<br>【하는 일】userId+status(PLANNING/IN_PROGRESS/COMPLETED)로 journey 조회, 최근 수정순, itemCount 포함<br>【주의】status 미지정 시 전체 반환. 각 탭 옆 숫자 배지(개수)를 위한 별도 카운트 API는 없어, 프론트가 3번 호출하거나 전체를 한 번 받아 클라이언트에서 집계해야 함 |
|  | 벨리데이션 | userId 필수 / status: 3값 또는 없음 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item(개수) |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | - |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyService.listByUser |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |
|  | 비고 · TBD | userId를 query로 받음(클래스설계서 9.1 원문). 01시트 식별 규칙과 표기 통일 필요(AT-16) |

##### JRN-04 Journey 상태 변경

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-04 |
|  | 도메인 | Journey |
|  | 기능명 | Journey 상태 변경 |
|  | F-ID | F12 |
|  | 화면 ID | B-1('여행 시작'), M-1/R-1('여행 종료') |
| 요청 | 요청 (Method) | PATCH |
|  | 엔드포인트 | /api/v1/journeys/{journeyId}/status |
|  | 요청 파라미터 (Path·Query·Header) | Path: journeyId(UUID, 필수) |
|  | 요청 DTO (Body) | JourneyStatusUpdateRequestDto{status} |
|  | 반환 DTO (data) | `ApiResultDto<JourneySummaryResponseDto>` |
| 설명·규칙 | 설명 | 【언제】B-1 '여행 시작'(계획중→진행중), M-1 진입 후 '여행 종료'(진행중→종료) 흐름 시<br>【하는 일】Journey.changeStatus(next)로 전이. 계획중→진행중→종료 순서만 허용<br>【주의】역행하거나 단계를 건너뛰면 INVALID_STATUS_TRANSITION(409) |
|  | 벨리데이션 | status: PLANNING/IN_PROGRESS/COMPLETED 중, 현재 상태에서 허용된 다음 상태여야 함 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R/W: journey |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, INVALID_STATUS_TRANSITION |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyService.changeStatus |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |

##### JRN-05 여행 메모 저장

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-05 |
|  | 도메인 | Journey |
|  | 기능명 | 여행 메모 저장 |
|  | F-ID | F13, F14 |
|  | 화면 ID | R-1('오늘 기억하고 싶은 순간') |
| 요청 | 요청 (Method) | PUT |
|  | 엔드포인트 | /api/v1/journeys/{id}/memo |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | JourneyMemoUpdateRequestDto{memo} |
|  | 반환 DTO (data) | `ApiResultDto<JourneyResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-1에서 여행 단위 메모를 입력/수정할 때<br>【하는 일】journey.memo 갱신(Journey.updateMemo)<br>【주의】이 값은 Step F(AI 여행기 생성) 호출 시 VisitLogDto.tripMemo로 그대로 전달됨 |
|  | 벨리데이션 | memo: 최대 500자 권장 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: journey |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyService.updateMemo |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |

##### JRN-06 진행 화면 조회(현재·다음·체크리스트·날씨)

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | JRN-06 |
|  | 도메인 | Journey |
|  | 기능명 | 진행 화면 조회(현재·다음·체크리스트·날씨) |
|  | F-ID | F10, F13 |
|  | 화면 ID | M-1 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/journeys/{id}/live |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<JourneyLiveResponseDto>`{journey, currentItem, nextItem, weather} |
| 설명·규칙 | 설명 | 【언제】M-1 여행 중 진행 화면 진입 시, 그리고 화면이 열려 있는 동안 주기적으로 재호출<br>【하는 일】① JourneyService.get으로 journey+items를 가져와 서버 현재 시각과 arrivalTime/departureTime/is_completed를 비교해 '현재'/'다음' 항목을 판단(자동 추정 방식은 화면정의서에 '팀 논의 필요'로 남아 있어, 이 API는 시간 기준의 단순 판정만 제공) ② WeatherClient(기상청 단기예보)로 오늘 날씨를 함께 조회(선택적 확장 필드)<br>【주의】JRN-02(Journey 상세 조회)와 같은 journey_item 데이터를 쓰지만, M-1 화면이 매번 currentItem/nextItem을 다시 계산할 필요가 없도록 서버가 미리 가공해 반환하는 전용 엔드포인트. 체크리스트의 완료 체크는 이 API가 아니라 EDT-04/EDT-07로 별도 호출 |
|  | 벨리데이션 | journeyId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 기상청 단기예보(WeatherClient, 선택) |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyController → JourneyService.get(+ live 가공), WeatherClient.forecast |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |
|  | 비고 · TBD | 클래스설계서 9.1에는 전용 엔드포인트가 없어 JRN-02 재사용으로 기술했었으나, M-1이 매 화면마다 currentItem/nextItem을 다시 계산하게 되는 비효율을 줄이기 위해 신규 정의(팀 검토 문서 반영). 날씨는 WeatherClient 연동 범위 미확정(AT-07) |

#### 3.2.5 JourneyEdit

##### EDT-01 일정 편집 미리보기(저장 없음)

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-01 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 일정 편집 미리보기(저장 없음) |
|  | F-ID | F09 |
|  | 화면 ID | M-2('변경사항 확인'), B-3('+35분' 안내) |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/edit/preview |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | JourneyEditRequestDto{operations: `List<JourneyEditOperationDto>`} |
|  | 반환 DTO (data) | `ApiResultDto<JourneyEditPreviewResponseDto>` |
| 설명·규칙 | 설명 | 【언제】M-2에서 빼기·바꾸기·순서변경을 하나 이상 쌓았을 때, 또는 B-3에서 지역 콘텐츠 추가 후보를 탭했을 때(ADD 연산 1건)<br>【하는 일】① operations를 순서대로 반영한 가상의 Journey를 Step B~D만 다시 계산(LLM 미호출, DB 저장 없음, readOnly 트랜잭션) ② 변경 전/후 예상 귀가 시각 차이(deltaReturnMin), 가용시간 초과 여부(overAvailableTime) 계산 ③ 초과 시 대체 후보(alternatives) 제안<br>【주의】몇 번을 호출해도 DB에 흔적이 남지 않음. '되돌리기'는 클라이언트가 들고 있는 operations 목록을 비우는 것으로, 이 API를 호출할 필요조차 없음 |
|  | 벨리데이션 | operations: 최소 1건, 각 연산의 type(REMOVE/REPLACE/REORDER/ADD)에 맞는 하위 필드만 채워야 함 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | Step B~D |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item, national_park_course, local_poi(대체 후보) |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, JOURNEY_ITEM_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.previewEdit |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |
|  | 비고 · TBD | M-2·B-3가 재계산 로직을 공유(화면정의서 명시) |

##### EDT-02 일정 편집 적용(저장)

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-02 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 일정 편집 적용(저장) |
|  | F-ID | F09 |
|  | 화면 ID | M-2('적용'), B-3('추가할까요?' 확인) |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/edit/apply |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | JourneyEditRequestDto{operations} |
|  | 반환 DTO (data) | `ApiResultDto<JourneyResponseDto>` |
| 설명·규칙 | 설명 | 【언제】미리보기(EDT-01)를 확인한 사용자가 최종 확정했을 때<br>【하는 일】① operations를 실제로 반영해 journey_item 갱신/삭제(orphanRemoval)/추가 ② journey_edit_log에 edit_type(manual_edit/local_add), before/after 스냅샷 기록 ③ 변경된 항목만 【LLM·Step E】를 후속 재호출 ④ REMOVE 연산은 event_log(journey_item_removed)로도 기록<br>【주의】Journey 변경+JourneyEditLog 기록은 한 트랜잭션, Step E 재호출은 그 밖에서 후속 실행(JRN-01과 같은 비동기 원칙) |
|  | 벨리데이션 | EDT-01과 동일 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 혼합(규칙+LLM) |
|  | RAG 단계 | Step B~D,E(비동기) |
|  | LLM 호출 (1회 호출당) | 0~N회(변경 항목 수만큼, Step E) |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item<br>W: journey_item, journey_edit_log, event_log(journey_item_removed, llm_call) |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, JOURNEY_ITEM_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.applyEdit |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |

##### EDT-03 대체 후보 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-03 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 대체 후보 조회 |
|  | F-ID | F09 |
|  | 화면 ID | M-2('바꾸기') |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/journeys/{id}/items/{itemId}/candidates |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수), itemId(Long, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<List<ReplacementCandidateResponseDto>>` |
| 설명·규칙 | 설명 | 【언제】M-2에서 카드 오른쪽 '바꾸기' 아이콘을 눌렀을 때<br>【하는 일】같은 category·같은 시간대 조건으로 national_park_course/local_poi에서 3~4개 후보 검색(PlaceService.findReplacementCandidates)<br>【주의】여기서 고른 후보의 실제 반영은 EDT-01(미리보기)→EDT-02(적용) 흐름을 따름(이 API 자체는 조회만) |
|  | 벨리데이션 | itemId 존재, 해당 journey에 속함 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey_item, national_park_course, local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, JOURNEY_ITEM_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyEditController → PlaceService.findReplacementCandidates |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |

##### EDT-04 일정 항목 완료 처리

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-04 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 일정 항목 완료 처리 |
|  | F-ID | F10 |
|  | 화면 ID | M-1(체크리스트) |
| 요청 | 요청 (Method) | PATCH |
|  | 엔드포인트 | /api/v1/journeys/{id}/items/{itemId}/complete |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수), itemId(Long, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<JourneyItemResponseDto>` |
| 설명·규칙 | 설명 | 【언제】M-1 체크리스트에서 사용자가 방문 완료를 수동 체크할 때<br>【하는 일】JourneyItem.markCompleted()로 is_completed=true 설정<br>【주의】완료 여부의 자동 추정(시간·위치 기반)은 화면정의서에 '팀 논의 필요'로 남아 있어, 이 API는 수동 체크 경로만 확정됨. 완료 해제(되돌리기) API는 명시 안 됨 |
|  | 벨리데이션 | itemId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: journey_item |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_ITEM_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.complete |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |
|  | 비고 · TBD | 완료 해제 API 부재 — 필요 시 같은 엔드포인트에 body{completed:false} 확장 검토 |

##### EDT-05 재계획 제안 요청

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-05 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 재계획 제안 요청 |
|  | F-ID | F10 |
|  | 화면 ID | M-3('변경안 확인') → M-4 |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/replan |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | ReplanRequestDto{reasonCodes: `List<ReplanReason>`, targetItemId(선택), reasonText(선택), currentTime, currentLat, currentLng} |
|  | 반환 DTO (data) | `ApiResultDto<ReplanProposalResponseDto>` |
| 설명·규칙 | 설명 | 【언제】M-3에서 빠른 사유 칩(보행 줄이기/휴식 추가/대중교통 위주/단체버스 유지/개인 이동 전환)을 고르거나 자유 텍스트를 적고 '변경안 확인'을 눌렀을 때<br>【하는 일】① reasonText만 있으면 Step A 호출 지점을 재사용해 ReplanReason 코드로만 해석(【LLM·Step A'】, step='A-replan') ② ReplanIntentResolver가 코드값을 PlanInputDto 조정값으로 변환 ③ 완료 구간(is_completed=true)을 lockedItems로 고정하고 현재 시각·위치부터 Journey Engine 재실행 ④ 변경 이유 문장은 코드값 템플릿으로 생성(LLM 미호출)<br>【주의】저장하지 않는 제안 단계이며, 실제 반영은 EDT-06(확정)에서 이루어짐. UNAVAILABLE(통제·이용불가)은 대상 장소 지정 UI가 필요해 후순위(파일럿 필수는 지연·피로·날씨 3종) |
|  | 벨리데이션 | reasonCodes 또는 reasonText 중 하나 이상 필수<br>reasonCodes: 8개 코드값(REDUCE_WALK/ADD_REST/PREFER_TRANSIT/KEEP_GROUP_BUS/SWITCH_INDIVIDUAL/DELAY/WEATHER/UNAVAILABLE) 중<br>KEEP_GROUP_BUS·SWITCH_INDIVIDUAL은 이동수단이 단체버스인 Journey에서만 유효 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 혼합(규칙+LLM) |
|  | RAG 단계 | Step A'(재계획), Step D |
|  | LLM 호출 (1회 호출당) | 0~1회(reasonText 있을 때만) |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey, journey_item, group_meta |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.proposeReplan |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |

##### EDT-06 재계획 확정

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-06 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 재계획 확정 |
|  | F-ID | F10 |
|  | 화면 ID | M-4('변경안 적용') |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/replan/confirm |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | ReplanConfirmRequestDto(EDT-05와 동일 구조) |
|  | 반환 DTO (data) | `ApiResultDto<JourneyResponseDto>` |
| 설명·규칙 | 설명 | 【언제】M-4에서 '변경안 적용'을 눌렀을 때<br>【하는 일】① EDT-05와 같은 입력으로 Journey Engine을 다시 실행(서버는 제안을 보관하지 않고 같은 입력이면 같은 결과를 낸다고 가정, AT-02) ② 남은 구간을 교체(Journey.replaceItemsFrom) ③ journey_edit_log에 edit_type=replan, reason_codes 기록 ④ 변경된 항목의 추천 이유(Step E)를 후속 재호출<br>【주의】M-4에서 '다시 요청'을 누르면 이 API 대신 EDT-05를 다른 사유로 재호출 |
|  | 벨리데이션 | EDT-05와 동일 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 혼합(규칙+LLM) |
|  | RAG 단계 | Step D,E(비동기) |
|  | LLM 호출 (1회 호출당) | 0~1회(Step E 후속, 변경 항목 있을 때) |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: journey_item, journey_edit_log, event_log(llm_call) |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 협업 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.confirmReplan |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-02(재계획 제안 보관 방식) — 제안↔확정 사이 위치·시각이 달라지면 결과가 다를 수 있음 |

##### EDT-07 일정 항목 완료 해제

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EDT-07 |
|  | 도메인 | JourneyEdit |
|  | 기능명 | 일정 항목 완료 해제 |
|  | F-ID | F10 |
|  | 화면 ID | M-1(체크리스트, 실수 취소) |
| 요청 | 요청 (Method) | PATCH |
|  | 엔드포인트 | /api/v1/journeys/{id}/items/{itemId}/uncomplete |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수), itemId(Long, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<JourneyItemResponseDto>` |
| 설명·규칙 | 설명 | 【언제】M-1 체크리스트에서 완료 체크를 실수로 눌렀거나 되돌려야 할 때<br>【하는 일】is_completed=false로 되돌림(EDT-04 markCompleted()의 역방향)<br>【주의】클래스설계서 6.10에는 markCompleted()만 명시돼 있어 완료 해제 경로가 없었음(AT-10 지적). 되돌린 뒤에는 재계획(EDT-05) 시 이 항목이 다시 lockedItems 대상에서 빠짐 |
|  | 벨리데이션 | itemId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: journey_item |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_ITEM_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | JourneyEditController → JourneyEditService.complete(false) |
|  | 구현 단계 (SDP) | MANAGE |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-10 해소(완료 해제 API 신규 추가) |

#### 3.2.6 Place

##### PLC-01 지역 콘텐츠 목록 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PLC-01 |
|  | 도메인 | Place |
|  | 기능명 | 지역 콘텐츠 목록 조회 |
|  | F-ID | F06 |
|  | 화면 ID | B-2 |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/places/local |
|  | 요청 파라미터 (Path·Query·Header) | Query: journeyId(필수), category(선택) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<List<LocalPoiResponseDto>>` |
| 설명·규칙 | 설명 | 【언제】B-2 지역 콘텐츠 탐색 화면 진입, 카테고리 탭 전환, 필터 칩 적용 시<br>【하는 일】① Journey에 포함된 탐방코스 좌표 기준 bounding box(약 5km, 위경도 ±0.045) 1차 필터 ② region+category로 local_poi 조회 ③ 각 항목까지의 대략 거리(distanceFromAnchorM) 계산<br>【주의】'보행량이 적은 곳만 보기'·'가족 동반 추천' 필터 칩은 D-3 조건(maxWalkLevel·companion)과 연동되는데, LocalPoiSearchRequestDto에는 category 파라미터만 정의돼 있어 이 필터가 서버·클라이언트 중 어디서 적용되는지 명시 없음 |
|  | 벨리데이션 | journeyId 존재 / category: 5값 중 하나 또는 없음 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | Step B-1 |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey_item(좌표), local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PlaceController → PlaceService.findLocalPois |
|  | 구현 단계 (SDP) | CORE 2 |
|  | 상태 | 확정 |
|  | 비고 · TBD | walkLevel·companion 필터 반영 위치(서버/클라이언트) 확인 필요 |

##### PLC-02 장소 상세 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PLC-02 |
|  | 도메인 | Place |
|  | 기능명 | 장소 상세 조회 |
|  | F-ID | F06, F08 |
|  | 화면 ID | B-3(바텀시트), B-5(하단 카드) |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/places/{placeType}/{placeRefId} |
|  | 요청 파라미터 (Path·Query·Header) | Path: placeType(PARK_COURSE\|LOCAL_POI, 필수), placeRefId(Long, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<PlaceDetailResponseDto>` |
| 설명·규칙 | 설명 | 【언제】B-2/B-5에서 장소 카드를 탭했을 때<br>【하는 일】placeType으로 PlaceResolver 구현체 선택(PARK_COURSE→ParkCoursePlaceResolver, LOCAL_POI→LocalPoiPlaceResolver) 후 원본 테이블에서 단건 조회<br>【주의】description·imageUrl·businessHours(코스는 operatingHours)는 v4 추가 컬럼이라 데이터 확보 전까지 null 가능. description은 AI 생성 금지(원천 데이터 그대로) |
|  | 벨리데이션 | placeType: PARK_COURSE/LOCAL_POI |
|  | 인가 | 공개 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: national_park_course 또는 local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | PLACE_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PlaceController → PlaceService.getDetail |
|  | 구현 단계 (SDP) | CORE 2 |
|  | 상태 | 확정 |

#### 3.2.7 Photo

##### PHO-01 사진 업로드

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PHO-01 |
|  | 도메인 | Photo |
|  | 기능명 | 사진 업로드 |
|  | F-ID | F13 |
|  | 화면 ID | R-1('사진 추가'), M-1('오늘의 추억') |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/photos |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) · Content-Type: multipart/form-data |
|  | 요청 DTO (Body) | PhotoUploadRequestDto{journeyId(경로), file: MultipartFile, memo, takenAtOverride(선택)} |
|  | 반환 DTO (data) | `ApiResultDto<PhotoResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-1/M-1에서 사진을 추가할 때<br>【하는 일】① multipart로 받은 원본 파일에서 ExifReader가 촬영시간·GPS를 읽음(리사이즈 전 원본 기준) ② PhotoStorage(파일럿: 서버 로컬 디스크)에 저장 시 GPS EXIF 제거+파일명 UUID화 ③ 발급된 file_url과 함께 photo 레코드 저장(match_status=unmatched로 시작)<br>【주의】자동 매칭은 이 API가 아니라 PHO-02에서 별도 수행. takenAtOverride는 EXIF가 없는 사진(스크린샷 등)에 시간을 직접 지정하는 용도로 추정(사용법 상세는 명세에 없음) |
|  | 벨리데이션 | file: 필수, PhotoProperties에 정의된 허용 확장자·최대 용량 내 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: photo |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PhotoController → PhotoService.upload |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-04(사진 저장소: 서버 디스크 vs 오브젝트 스토리지, PhotoStorage 포트로 분리돼 결정 지연 가능) |

##### PHO-02 사진 자동 매칭

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PHO-02 |
|  | 도메인 | Photo |
|  | 기능명 | 사진 자동 매칭 |
|  | F-ID | F13 |
|  | 화면 ID | R-1 |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/photos/auto-match |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<List<PhotoResponseDto>>` |
| 설명·규칙 | 설명 | 【언제】R-1 화면 진입 시 또는 사진 업로드 후 일괄로 호출<br>【하는 일】해당 Journey의 unmatched 사진 전체에 대해 PhotoMatcher.match(photo, items)로 촬영시간 시간창+GPS 거리 임계값 매칭 시도, 성공하면 match_status=auto<br>【주의】코스는 좌표가 입구 한 점이라 임계값을 더 넓게 잡음(PhotoMatchProperties). 매칭 실패한 사진은 unmatched로 남아 Step F 입력에서 제외됨 |
|  | 벨리데이션 | journeyId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey_item<br>W: photo |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PhotoController → PhotoService.autoMatch |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |

##### PHO-03 사진 수동 매칭

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PHO-03 |
|  | 도메인 | Photo |
|  | 기능명 | 사진 수동 매칭 |
|  | F-ID | F13 |
|  | 화면 ID | R-1(편집 연필 아이콘) |
| 요청 | 요청 (Method) | PUT |
|  | 엔드포인트 | /api/v1/photos/{photoId}/match |
|  | 요청 파라미터 (Path·Query·Header) | Path: photoId(Long, 필수) |
|  | 요청 DTO (Body) | PhotoMatchRequestDto{journeyItemId} |
|  | 반환 DTO (data) | `ApiResultDto<PhotoResponseDto>` |
| 설명·규칙 | 설명 | 【언제】자동 매칭이 실패했거나 사용자가 다른 장소로 재태깅할 때<br>【하는 일】Photo.matchManual(journeyItem)로 match_status=manual 설정<br>【주의】수동 태깅 인터랙션 방식(리스트 선택형 vs 드래그형)은 화면단 미확정(IA TBD-011)이며, 이 API 자체는 방식과 무관하게 동작 |
|  | 벨리데이션 | journeyItemId 존재, 같은 journey 소속 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: journey_item<br>W: photo |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_ITEM_NOT_FOUND, PHOTO_NOT_FOUND(보완 제안) |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PhotoController → PhotoService.manualMatch |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |
|  | 비고 · TBD | PHOTO_NOT_FOUND 누락 — 05시트 보완 제안 |

##### PHO-04 사진 메모 수정

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | PHO-04 |
|  | 도메인 | Photo |
|  | 기능명 | 사진 메모 수정 |
|  | F-ID | F13 |
|  | 화면 ID | R-1 |
| 요청 | 요청 (Method) | PATCH |
|  | 엔드포인트 | /api/v1/photos/{photoId}/memo |
|  | 요청 파라미터 (Path·Query·Header) | Path: photoId(Long, 필수) |
|  | 요청 DTO (Body) | PhotoMemoUpdateRequestDto{memo} |
|  | 반환 DTO (data) | `ApiResultDto<PhotoResponseDto>` |
| 설명·규칙 | 설명 | 【언제】사진 한 장에 짧은 메모(예: '부모님이 좋아하심')를 남길 때<br>【하는 일】Photo.updateMemo(memo)<br>【주의】이 메모는 Step F(AI 여행기) 입력의 VisitLogItemDto.memos에 포함되는 근거 데이터 중 하나 |
|  | 벨리데이션 | memo: 최대 255자 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: photo |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | PHOTO_NOT_FOUND(보완 제안) |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | PhotoController → PhotoService.updateMemo |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 검토중 |
|  | 비고 · TBD | PHOTO_NOT_FOUND 누락 — 05시트 보완 제안 |

#### 3.2.8 Story

##### STY-01 AI 여행기 생성

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | STY-01 |
|  | 도메인 | Story |
|  | 기능명 | AI 여행기 생성 |
|  | F-ID | F14 |
|  | 화면 ID | R-1('AI 여행기 만들기') → R-2 |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/journeys/{id}/story |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | StoryGenerateRequestDto{journeyId} |
|  | 반환 DTO (data) | `ApiResultDto<TravelStoryResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-1에서 'AI 여행기 만들기'를 눌렀을 때<br>【하는 일】① VisitLogAssembler가 match_status≠unmatched인 사진들을 journey_item별로 그룹화하고 journey.memo를 더해 VisitLogDto 구성 ② 【LLM·Step F】(temperature=0.7)로 3~4문단 감성 여행기 생성, '방문기록에 없는 사건은 지어내지 않기' 시스템 프롬프트 제약 ③ travel_story 신규 저장<br>【주의】같은 Journey에 이미 여행기가 있으면 DUPLICATE_STORY(409). 실제 방문 인증(사진 매칭)된 장소와 메모만 컨텍스트로 주입됨 |
|  | 벨리데이션 | journeyId 존재, travel_story가 아직 없어야 함 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | LLM |
|  | RAG 단계 | Step F |
|  | LLM 호출 (1회 호출당) | 1회 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: photo, journey_item, journey(memo)<br>W: travel_story, event_log(llm_call) |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, DUPLICATE_STORY |
| 구현·추적 | 담당 트랙 | AI |
|  | 컨트롤러 → 서비스 | StoryController → TravelStoryService.generate → StoryGenerationService.generate |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |

##### STY-02 여행기 조회

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | STY-02 |
|  | 도메인 | Story |
|  | 기능명 | 여행기 조회 |
|  | F-ID | F14 |
|  | 화면 ID | R-2, R-5(카드 탭 시 읽기전용) |
| 요청 | 요청 (Method) | GET |
|  | 엔드포인트 | /api/v1/journeys/{id}/story |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<TravelStoryResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-2 재진입 또는 R-5에서 완료된 여행기 카드를 탭했을 때<br>【하는 일】journey_id로 travel_story 단건 조회<br>【주의】아직 생성 전이면 404(TRAVEL_STORY_NOT_FOUND — 명세서에 없어 보완 제안). R-5 목록을 위한 전용 API는 클래스설계서에 없어, R-3(status=COMPLETED) 목록을 조합해 이 API를 여행마다 반복 호출하는 방식이 됨(N+1, 10시트 참고) |
|  | 벨리데이션 | journeyId 존재 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 조회 |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | R: travel_story |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND, TRAVEL_STORY_NOT_FOUND(보완 제안) |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | StoryController → TravelStoryService.get |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 검토중 |
|  | 비고 · TBD | AT-09(R-5 전용 목록 API 부재) 참고 |

##### STY-03 여행기 본문 수정

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | STY-03 |
|  | 도메인 | Story |
|  | 기능명 | 여행기 본문 수정 |
|  | F-ID | F14 |
|  | 화면 ID | R-2('저장') |
| 요청 | 요청 (Method) | PUT |
|  | 엔드포인트 | /api/v1/journeys/{id}/story |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | StoryUpdateRequestDto{content} |
|  | 반환 DTO (data) | `ApiResultDto<TravelStoryResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-2에서 AI가 쓴 여행기를 사용자가 다듬은 뒤 저장할 때<br>【하는 일】TravelStory.updateContent(content)로 덮어씀<br>【주의】LLM 원본과 사용자 수정본을 구분하지 않고 같은 컬럼에 덮어쓰므로, 원본 보존이 필요하면 별도 이력 테이블이 추가로 필요(현재 설계에는 없음) |
|  | 벨리데이션 | content: 최소 1자 이상 |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: travel_story |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | StoryController → TravelStoryService.updateContent |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |

##### STY-04 별점·재사용 의향 등록

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | STY-04 |
|  | 도메인 | Story |
|  | 기능명 | 별점·재사용 의향 등록 |
|  | F-ID | F15 |
|  | 화면 ID | R-2(평가 섹션, '확인') |
| 요청 | 요청 (Method) | PUT |
|  | 엔드포인트 | /api/v1/journeys/{id}/story/rating |
|  | 요청 파라미터 (Path·Query·Header) | Path: id(UUID, 필수) |
|  | 요청 DTO (Body) | StoryRatingRequestDto{rating, reuseIntent} |
|  | 반환 DTO (data) | `ApiResultDto<TravelStoryResponseDto>` |
| 설명·규칙 | 설명 | 【언제】R-2 하단에서 별점(5점)과 '다시 이용하고 싶나요?'를 선택하고 [확인]을 누를 때<br>【하는 일】① TravelStory.rate(rating, reuseIntent) 저장 ② 이 값은 이후 Journey 생성 시 CandidateSearchService가 낮은 평점을 받은 place_ref_id/category를 후보에서 제외/하향하는 데 쓰임(F15→F02 피드백 루프)<br>【주의】'제외'와 '하향' 중 어느 정책인지, 몇 점 이하를 기준으로 볼지는 미확정(AT-12) |
|  | 벨리데이션 | rating: 1~5 또는 null |
|  | 인가 | 세션·본인 소유 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: travel_story |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | JOURNEY_NOT_FOUND |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | StoryController → TravelStoryService.rate |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |
|  | 비고 · TBD | AT-12 참고 |

#### 3.2.9 Event

##### EVT-01 행동/평가 이벤트 기록

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | EVT-01 |
|  | 도메인 | Event |
|  | 기능명 | 행동/평가 이벤트 기록 |
|  | F-ID | F15 |
|  | 화면 ID | 전체 화면(선택·조회·수정·재계획 요청 등) |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/events |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | EventLogRequestDto{eventType, sessionId, journeyId, payload} |
|  | 반환 DTO (data) | `ApiResultDto<Void>` |
| 설명·규칙 | 설명 | 【언제】09_이벤트카탈로그에 정의된 사용자 행동(journey_saved, local_poi_viewed 등)이 발생할 때마다 프론트가 호출<br>【하는 일】event_log에 event_type+payload(JSONB)로 느슨하게 저장(EventLogService.record)<br>【주의】llm_call 이벤트는 프론트가 아니라 서버 내부(EventLoggingLlmClient 데코레이터)가 Step A/A'/E/F 호출마다 자동 기록하며, 이 공개 API를 거치지 않음 |
|  | 벨리데이션 | eventType: 최소 1자(사전 정의된 EventTypes 상수 권장) |
|  | 인가 | 세션(게스트 허용) |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | 없음 |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: event_log |
| 응답·오류 | 성공 코드 | 201 |
|  | 주요 에러코드 | INVALID_REQUEST |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | EventController → EventLogService.record |
|  | 구현 단계 (SDP) | RECORD |
|  | 상태 | 확정 |

#### 3.2.10 Admin

##### ADM-01 장소 데이터 일괄 적재

| 구분 | 항목 | 내용 |
| --- | --- | --- |
| 식별 | No | ADM-01 |
|  | 도메인 | Admin |
|  | 기능명 | 장소 데이터 일괄 적재 |
|  | F-ID | - |
|  | 화면 ID | - (관리자 전용, 화면 없음) |
| 요청 | 요청 (Method) | POST |
|  | 엔드포인트 | /api/v1/admin/places/import |
|  | 요청 파라미터 (Path·Query·Header) | 없음 |
|  | 요청 DTO (Body) | 없음 |
|  | 반환 DTO (data) | `ApiResultDto<ImportReportDto>` |
| 설명·규칙 | 설명 | 【언제】파일럿 개시 전 또는 데이터 갱신 시 관리자가 수동 실행<br>【하는 일】① PlaceSourceClient 구현체(KnpsFilePlaceSourceClient/PublicDataPlaceSourceClient/TeamSheetPlaceSourceClient)로 원천 데이터 fetch ② PlaceNormalizer로 정규화, CoordinateValidator로 위경도 검증(한국 범위·정읍/무주 범위·위경도 뒤바뀜 검사) ③ (provider, external_id) 기준 upsert(PlaceUpsertService) ④ 좌표 없는 데이터만 GeocodeClient 호출<br>【주의】지도 API 검색·지오코딩 결과의 DB 저장은 약관 확인 필요(카카오는 길찾기·로컬검색 결과 저장 불허 안내, 네이버는 미확인) |
|  | 벨리데이션 | - |
|  | 인가 | 관리자 |
| RAG·AI 관여 | 처리 방식 | 규칙(결정론) |
|  | RAG 단계 | - |
|  | LLM 호출 (1회 호출당) | 0 |
|  | 외부 API | GeocodeClient(좌표 없는 데이터만) |
|  | 사용 테이블 (R: 읽기 / W: 쓰기) | W: national_park_course, local_poi |
| 응답·오류 | 성공 코드 | 200 |
|  | 주요 에러코드 | - |
| 구현·추적 | 담당 트랙 | 백엔드 |
|  | 컨트롤러 → 서비스 | AdminPlaceController(선택) → PlaceImportService.importAll |
|  | 구현 단계 (SDP) | DATA |
|  | 상태 | 확정 |
|  | 비고 · TBD | 선택적 컨트롤러(대안: PlaceImportRunner CommandLineRunner) |

---

## 4. DTO 명세 (시트 `03_DTO명세`)

원문 시트 제목: 03. DTO 명세 — 필드 단위

02_API명세에서 실제로 쓰인 주요 DTO만 다룹니다(65개 전체가 아니라 핵심 위주). 근거는 클래스설계서 8장 표를 그대로 옮겼습니다.

| DTO명 | 구분 | 사용 API-ID | 필드명 | 타입 | 필수 | 검증 규칙 | 설명 | 근거(테이블.컬럼/문서) |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| SessionConditionRequestDto | Request | SES-01 | region | ParkName | N | NAEJANGSAN/DEOGYUSAN | 권역 | session_condition.region |
| SessionConditionRequestDto | Request | SES-01 | companion | String | N | 자유 텍스트(어휘 미확정) | 동반자(혼자/친구연인/부모님/단체/유아가족 등) | session_condition.companion, AT-06 |
| SessionConditionRequestDto | Request | SES-01 | durationType | DurationType | N | DAY_TRIP/ONE_NIGHT | 당일/1박2일 | session_condition.duration_type |
| SessionConditionRequestDto | Request | SES-01 | departureLat/Lng | Double | N | 위경도 범위(TBD) | 출발지 좌표. 프론트 선택값 우선, 없으면 지오코딩 | session_condition.departure_lat/lng |
| SessionConditionRequestDto | Request | SES-01 | maxWalkLevel | WalkLevel | N | EASY/NORMAL/HARD | 보행 선호(슬라이더) | session_condition.max_walk_level |
| SessionConditionRequestDto | Request | SES-01 | budget | Integer | N | 0 이상 | 1인당 예상 예산(D-3a) | session_condition.budget |
| SessionConditionRequestDto | Request | SES-01 | accommodationNeeded | boolean | Y | 기본 false | 숙박 필요 여부(D-3b, duration_type=1박2일일 때만 노출) | session_condition.accommodation_needed |
| SessionConditionRequestDto | Request | SES-01 | groupMeta | GroupMetaRequestDto | N | transport=GROUP_BUS일 때 입력 | 단체버스 하위 입력(D-3c) | group_meta |
| SessionConditionResponseDto | Response | SES-01, SES-03 | travelStyle | String | N | 콤마 구분 | 이번 여행 한정 성향 태그(D-4에서 채워짐) | session_condition.travel_style |
| SessionConditionResponseDto | Response | SES-01, SES-03 | restLevel | RestLevel | N | BASIC/OFTEN | 휴식 빈도(D-4 '휴식은 자주' 칩) | session_condition.rest_level |
| ConditionExtractRequestDto | Request | SES-02 | sessionId | String | Y | 존재하는 세션 | 대화가 귀속될 세션 | session_condition.session_id |
| ConditionExtractRequestDto | Request | SES-02 | userText | String | N | 길이 상한 TBD | D-4 자유 텍스트 원문. 있을 때만 Step A 호출 | session_condition.refine_text |
| ConditionExtractRequestDto | Request | SES-02 | quickAnswers | `List<String>` | N | 빠른답변 칩 코드 | D-4 칩('사진 위주' 등). LLM 미사용, 코드 매핑 | - |
| ExtractedConditionDto | Internal | SES-02(내부) | region~budget | 9필드 | N(all) | 허용값 밖은 null | Step A LLM 출력 그대로. 세션에서 비어 있는 항목만 반영 | RAG구현방안v1.2 4.3절 |
| JourneyResponseDto | Response | JRN-01, JRN-02 | reasonStatus | ReasonStatus | Y | PENDING/DONE/FAILED | Step E 추천 이유 생성 상태. PENDING이면 각 item.recommendReason이 null | journey.reason_status |
| JourneyResponseDto | Response | JRN-01, JRN-02 | origin | JourneyEndpointDto | N | - | 출발지 노드(이름+좌표). B-1/M-1 '전주 출발', B-5 ①마커 | journey.origin_name/lat/lng |
| JourneyResponseDto | Response | JRN-01, JRN-02 | timing | JourneyTimingDto | N | - | 출발·귀가 구간(이동시간, 근사치 여부, 예상 귀가 시각) | journey.departure_time/origin_travel_*/return_travel_* |
| JourneyResponseDto | Response | JRN-01, JRN-02 | segments | `List<RouteSegmentDto>` | N | - | B-5 구간별 이동시간·근사치 여부(점선 판단 근거) | journey_item.travel_time_to_next_min/travel_estimated |
| JourneyResponseDto | Response | JRN-01, JRN-02 | mapRoute | `List<GeoPointDto>` | N | - | origin+items 좌표를 seqNo순으로 연결한 직선 동선(폴리라인 아님) | - |
| JourneyResponseDto | Response | JRN-01, JRN-02 | memo | String | N | 최대 500자 | R-1 '오늘 기억하고 싶은 순간'. Step F 입력에 포함 | journey.memo |
| JourneyEndpointDto | Response | JRN-01, JRN-02 | name/point | String/GeoPointDto | N | - | 출발지 이름·좌표 | journey.origin_name/origin_lat/origin_lng |
| JourneyTimingDto | Response | JRN-01, JRN-02 | returnTravelMin | Integer | N | 0 이상 | 마지막 장소→귀가지 이동시간 | journey.return_travel_min |
| JourneyTimingDto | Response | JRN-01, JRN-02 | returnArrivalTime | OffsetDateTime | N | - | 예상 귀가 시각 = 마지막 장소 출발시간 + returnTravelMin(저장 안 함, 매번 계산) | -(계산값) |
| RouteSegmentDto | Response | JRN-02 | estimated | boolean | Y | - | true면 지도API 실패로 인한 근사치 → B-5 점선 표시 | journey_item.travel_estimated |
| JourneyItemResponseDto | Response | JRN-02 | recommendReason | String | N | 최대 500자 권장 | Step E 생성 문구. reasonStatus=PENDING이면 null | journey_item.recommend_reason |
| JourneyItemResponseDto | Response | JRN-02 | source | DataSource | N | 3값 또는 null | 출처. 화면 배지: PLAN_A_OFFICIAL→공식정보, 그 외→참고정보 | journey_item.source(NULL 허용, AT-01) |
| JourneyItemResponseDto | Response | JRN-02 | travelEstimated | boolean | Y | 기본 false | 다음 장소까지 이동시간이 근사치인지(B-5 점선) | journey_item.travel_estimated |
| JourneySummaryResponseDto | Response | JRN-03 | itemCount | int | Y | - | R-3 카드에 표시할 장소 수 | journey_item 개수(집계) |
| JourneyEditOperationDto | Request | EDT-01, EDT-02 | type | EditOperationType | Y | REMOVE/REPLACE/REORDER/ADD | 편집 연산 종류. type에 맞는 하위 필드만 사용 | -(DB 비저장 enum) |
| JourneyEditPreviewResponseDto | Response | EDT-01 | deltaReturnMin | int | Y | - | 변경 전/후 예상 귀가 시각 차이(분). M-2 '18:40→19:05' | -(계산값) |
| JourneyEditPreviewResponseDto | Response | EDT-01 | overAvailableTime | boolean | Y | - | 가용시간(귀가 도착 마감) 초과 여부. true면 alternatives 함께 반환 | -(계산값) |
| JourneyEditPreviewResponseDto | Response | EDT-01 | alternatives | `List<ReplacementCandidateResponseDto>` | N | overAvailableTime=true일 때만 채움 | 대체 후보(B-3 초과 시 안내) | - |
| ReplanRequestDto | Request | EDT-05, EDT-06 | reasonCodes | `List<ReplanReason>` | N | 8개 코드값 중 | M-3 빠른 사유 칩 | journey_edit_log.reason_codes(콤마 저장) |
| ReplanRequestDto | Request | EDT-05, EDT-06 | currentTime/Lat/Lng | OffsetDateTime/Double | Y | - | 재계획 시점의 현재 시각·위치. lockedItems 판단과 Step D 재실행 기준 | - |
| ReplanProposalResponseDto | Response | EDT-05 | before/after | `List<JourneyItemResponseDto>` | Y | - | M-4 '기존 일정'/'변경 제안' 비교 카드 | - |
| ReplanProposalResponseDto | Response | EDT-05 | reasonText | String | Y | 코드값 템플릿 생성(LLM 미호출) | M-4 '보행을 줄이고 휴식시간을 추가했어요' 문장 | - |
| LocalPoiResponseDto | Response | PLC-01 | distanceFromAnchorM | Integer | N | - | Journey 장소들로부터의 대략 거리(B-2 카드) | -(계산값, bounding box 기준) |
| LocalPoiResponseDto | Response | PLC-01 | imageUrl | String | N | http/https(이용범위 확인 필요) | B-2 카드 대표 이미지 | local_poi.image_url(v4 추가) |
| PlaceDetailResponseDto | Response | PLC-02 | businessHours | String | N | 코스는 operatingHours로 대체 | B-3/B-5 영업(이용)시간 표시 | local_poi.business_hours / national_park_course.operating_hours |
| PlaceDetailResponseDto | Response | PLC-02 | description | String | N | 원천 데이터 그대로, AI 생성 금지 | B-3 소개글 | local_poi.description / national_park_course.description(v4) |
| PhotoUploadRequestDto | Request | PHO-01 | file | MultipartFile | Y | PhotoProperties(용량·확장자) | 업로드 원본 파일. 서버가 EXIF를 읽은 뒤 저장 | photo.file_url(서버 발급) |
| PhotoUploadRequestDto | Request | PHO-01 | takenAtOverride | OffsetDateTime | N | - | EXIF 없는 사진의 촬영시간 수동 지정(선택) | photo.taken_at |
| PhotoResponseDto | Response | PHO-01~04 | matchStatus | MatchStatus | Y | AUTO/MANUAL/UNMATCHED | 매칭 상태. UNMATCHED는 Step F 입력에서 제외 | photo.match_status |
| TravelStoryResponseDto | Response | STY-01~04 | content | String | Y | 최소 1자 | Step F 생성 본문(사용자 수정 가능, 원본 비보존) | travel_story.content |
| StoryRatingRequestDto | Request | STY-04 | reuseIntent | Boolean | N | - | '다시 이용하고 싶나요?' 예/아니오 | travel_story.reuse_intent |
| ThemeCardResponseDto | Response | THM-01, THM-02 | introStory | String | N | 최대 500자 권장, 사전 작성/AI 보강(런타임 호출 아님) | D-1a 감성 스토리 문구 | theme_card.intro_story |
| ThemeCardResponseDto | Response | THM-01, THM-02 | themeId | Long | Y | - | 테마 ID | theme_card.theme_id |
| ThemeCardResponseDto | Response | THM-01, THM-02 | themeName | String | Y | - | 테마명 | theme_card.theme_name |
| ThemeCardResponseDto | Response | THM-01, THM-02 | titleEmoji | String | N | - | D-1a 제목 옆 이모지(V11 추가) | theme_card.title_emoji |
| ThemeCardResponseDto | Response | THM-01, THM-02 | region | ParkName | N | NAEJANGSAN/DEOGYUSAN, null=권역무관 | 목적지 권역 | theme_card.region |
| ThemeCardResponseDto | Response | THM-01, THM-02 | summary | String | N | - | D-1 카드 한 줄 설명(V11 추가) | theme_card.summary |
| ThemeCardResponseDto | Response | THM-01, THM-02 | imageUrl | String | N | - | 카드 대표 이미지 경로(프런트 정적 경로 또는 URL). null이면 클라이언트가 기본 배경 | theme_card.image_url |
| ThemeCardResponseDto | Response | THM-01, THM-02 | tags | `List<String>` | Y | 없으면 빈 배열 | D-1·D-1a 카드 칩 태그(V11 추가). DB는 콤마 구분 문자열 | theme_card.tags |
| ThemeCardResponseDto | Response | THM-01, THM-02 | estimatedDurationLabel | String | N | - | D-1a '예상 소요시간' 표시 문구(예: 약 5시간). 팀 큐레이션 값, null이면 화면에서 숨김(AT-19 해소) | theme_card.estimated_duration_label |
| ThemeCardResponseDto | Response | THM-01, THM-02 | difficultyLabel | String | N | 쉬움/보통/어려움 | D-1a '난이도' 표시값(AT-19 해소) | theme_card.difficulty_label |
| UserProfileRequestDto | Request | USR-03 | interests | String | N | 콤마 구분(역사,문화,사진 등) | R-4 '관심사' 섹션(v5 추가, 화면-DB 불일치 해소) | user_profile.interests |
| EventLogRequestDto | Request | EVT-01 | payload | JsonNode | N | 자유 스키마 | 이벤트별 부가 데이터. 09_이벤트카탈로그 참고 | event_log.payload |
| GuestSessionResponseDto | Response | USR-01 | userId | String | Y | UUID | 이후 모든 요청에 실어야 하는 게스트 식별자 | app_user.user_id |
| GuestSessionResponseDto | Response | USR-01 | guest | boolean | Y | - | 게스트 여부(회원 전환 UI 분기용). 필드명은 boolean 컬럼 규칙(is_xxx→xxx)에 따라 guest | app_user.is_guest |
| SessionPrefillResponseDto | Response | USR-04 | profile | UserProfileResponseDto | N | - | 재방문 시 프로필 값. 최초 방문이면 모든 하위 필드가 null(클래스설계서 8.1 원문) | user_profile |
| SessionPrefillResponseDto | Response | USR-04 | lastSession | SessionConditionResponseDto | N | - | 가장 최근 세션 조건(폼 기본값 참고용, 동반자·예산 등은 그대로 복사하면 안 됨) | session_condition 최신 1건 |
| ThemeCardResponseDto | Response | THM-01, THM-02 | items | `List<ThemeItemResponseDto>` | Y | seqNo 오름차순, 없으면 빈 배열 | D-1a '미니 일정 미리보기'. 국립공원 코스와 지역 콘텐츠(식음·관광 등)가 섞인 순서 목록 | theme_card_item, national_park_course, local_poi |
| ThemeItemResponseDto | Response | THM-01, THM-02 | seqNo | Integer | Y | 1 이상 | 미니 일정 순서(화면의 01, 02, 03) | theme_card_item.seq_no |
| ThemeItemResponseDto | Response | THM-01, THM-02 | placeType | PlaceType | Y | PARK_COURSE/LOCAL_POI | 장소 유형. journey_item.place_type과 같은 규칙 | theme_card_item.place_type |
| ThemeItemResponseDto | Response | THM-01, THM-02 | placeRefId | Long | Y | - | course_id 또는 poi_id. 장소 상세 API(/places/{placeType}/{placeRefId})와 같은 값 | theme_card_item.course_id / poi_id |
| ThemeItemResponseDto | Response | THM-01, THM-02 | name | String | Y | - | 코스명 또는 장소명 | national_park_course.course_name / local_poi.name |
| ThemeItemResponseDto | Response | THM-01, THM-02 | category | PlaceCategory | Y | TRAIL/FOOD/SIGHTSEEING/EXPERIENCE/LODGING/COMMERCIAL | 카테고리. 코스는 항상 TRAIL, 표시 문구(탐방·자연, 식음, 관광)는 클라이언트가 매핑 | local_poi.category |
| ThemeItemResponseDto | Response | THM-01, THM-02 | stayMinutes | Integer | N | 0보다 큰 정수 | '체류 약 40분'. null이면 화면에서 숨김 | theme_card_item.stay_minutes |

---

## 5. 코드값(Enum) (시트 `04_코드값(Enum)`)

원문 시트 제목: 04. 코드값(Enum) 대응표

클래스설계서 5.1을 그대로 옮겼습니다. DB 저장 18개 + 비저장 파이프라인용 3개(RelaxationStage/ReplanReason/EditOperationType).

| enum | API 표기값(상수) | DB 저장값 | 사용처(테이블.컬럼) | 비고 |
| --- | --- | --- | --- | --- |
| ParkName | NAEJANGSAN | 내장산 | session_condition.region, theme_card.region, journey.region, national_park_course.park_name | region()으로 소속 지역 반환 |
| ParkName | DEOGYUSAN | 덕유산 | 〃 |  |
| RegionName | JEONGEUP | 정읍 | national_park_course.region, local_poi.region |  |
| RegionName | MUJU | 무주 | 〃 |  |
| StaminaLevel | LIGHT | 가볍게 | user_profile.stamina_level, PlanInputDto.staminaLevel |  |
| StaminaLevel | NORMAL | 보통 | 〃 | 게스트(프로필 없음) 기본값은 AT-13 미결정 |
| StaminaLevel | ACTIVE | 적극적 | 〃 |  |
| TransportType | PRIVATE_CAR | 자차 | user_profile.mobility_pref, session_condition.transport, journey.transport |  |
| TransportType | PUBLIC_TRANSPORT | 대중교통 | 〃 |  |
| TransportType | GROUP_BUS | 단체버스 | 〃 | D-3c 하위 입력(group_meta) 연동 |
| DurationType | DAY_TRIP | 당일 | session_condition.duration_type, journey.duration_type |  |
| DurationType | ONE_NIGHT | 1박2일 | 〃 | D-3b(숙박 입력) 노출 조건 |
| WalkLevel | EASY | 쉬움 | session_condition.max_walk_level | allowedDifficulties()가 Step B 난이도 필터 값 반환 |
| WalkLevel | NORMAL | 보통 | 〃 |  |
| WalkLevel | HARD | 어려움 | 〃 | Figma는 4단계(가볍게/보통/많이/도전적으로) — 매핑 확정 필요(미결정#5) |
| Difficulty | EASY/NORMAL/HARD | 쉬움/보통/어려움 | national_park_course.difficulty |  |
| SlopeType | FLAT/GENTLE/STEEP | 평지/완경사/급경사 | national_park_course.slope_type |  |
| PoiCategory | FOOD/SIGHTSEEING/EXPERIENCE/LODGING/COMMERCIAL | 식음/관광/체험/숙박/상권 | local_poi.category | B-2 카테고리 탭 |
| PlaceCategory | TRAIL + PoiCategory 5개 | 탐방/식음/관광/체험/숙박/상권 | journey_item.category | B-4 아이콘: 탐방=산,식음=그릇,관광=카메라,체험=별,숙박=침대 |
| PlaceType | PARK_COURSE | park_course | journey_item.place_type | 다형 참조 분기 |
| PlaceType | LOCAL_POI | local_poi | 〃 |  |
| JourneyStatus | PLANNING | 계획중 | journey.status | R-3 탭. canChangeTo(next)로 전이 검증 |
| JourneyStatus | IN_PROGRESS | 진행중 | 〃 |  |
| JourneyStatus | COMPLETED | 종료 | 〃 |  |
| DataSource | PLAN_A_OFFICIAL | PLAN_A_공단 | national_park_course.source, local_poi.source, journey_item.source | priority()=0 (F05 정렬 기준). 화면 배지: 공식정보(초록) |
| DataSource | PLAN_B_PUBLIC | PLAN_B_공공 | 〃 | priority()=1. 배지: 참고정보(회색) |
| DataSource | PLAN_B_TEAM | PLAN_B_팀조사 | 〃 | priority()=2. 배지: 참고정보(회색) |
| AddedVia | INITIAL/LOCAL_ADD/EDIT/REPLAN | initial/local_add/edit/replan | journey_item.added_via | 최초생성/지역추가(B-3)/수정(M-2)/재계획(M-4) 추적 |
| EditType | MANUAL_EDIT/REPLAN/LOCAL_ADD | manual_edit/replan/local_add | journey_edit_log.edit_type |  |
| MatchStatus | AUTO/MANUAL/UNMATCHED | auto/manual/unmatched | photo.match_status | UNMATCHED는 Step F 입력에서 제외 |
| RestLevel | BASIC | 보통 | session_condition.rest_level | v4 신규(D-4 '휴식은 자주' 칩) |
| RestLevel | OFTEN | 자주 | 〃 | Journey Engine 휴식·체류 슬롯(restMin) 입력 |
| ReasonStatus | PENDING | PENDING | journey.reason_status | v4 신규. Step E 후속 실행 중 상태. B-1/M-5 '준비 중' 표시 근거 |
| ReasonStatus | DONE | DONE | 〃 | Step E 완료 → recommendReason 채워짐 |
| ReasonStatus | FAILED | FAILED | 〃 | Step E 실패 → recommendReason은 계속 null, 화면은 DB 필드 기반 기본 문구 |
| RelaxationStage | ALL_CONDITIONS/WITHOUT_WALK_LEVEL/WITHOUT_COMPANION/THEME_FALLBACK | (DB 미저장) | Step B-2 파이프라인 내부(CandidateSetDto.stage) | 1차 전체조건→2차 보행제거→3차 동반유형제거→4차 테마폴백 |
| ReplanReason | REDUCE_WALK/ADD_REST/PREFER_TRANSIT/KEEP_GROUP_BUS/SWITCH_INDIVIDUAL/DELAY/WEATHER/UNAVAILABLE | (DB에는 상수 이름 콤마 저장) | journey_edit_log.reason_codes, ReplanRequestDto.reasonCodes | 앞 5개는 사용자 선택 칩, DELAY·WEATHER는 시스템 판단, UNAVAILABLE은 후순위(대상 장소 지정 UI 필요) |
| EditOperationType | REMOVE/REPLACE/REORDER/ADD | (DB 미저장) | JourneyEditOperationDto.type | M-2·B-3 미리보기·적용 연산 종류 |

---

## 6. 에러 코드 (시트 `05_에러코드`)

원문 시트 제목: 05. 에러코드

| ErrorCode | HTTP | 발생 조건 | 발생 API-ID | 프론트 처리 가이드 | 상태 |
| --- | --- | --- | --- | --- | --- |
| USER_NOT_FOUND | 404 | 대상 사용자(app_user)가 없음 | USR-02, USR-03, USR-04 | 온보딩(USR-01)부터 다시 시작 안내 | 확정 |
| SESSION_NOT_FOUND | 404 | 대상 세션(session_condition)이 없음(만료 포함) | SES-02, SES-03, JRN-01 | D-3 조건 입력부터 재시작 | 확정 |
| JOURNEY_NOT_FOUND | 404 | 대상 Journey가 없음 | JRN-02~05, EDT-01~06, PLC-01, PHO-01~02, STY-01~04 | R-3 목록으로 이동 | 확정 |
| JOURNEY_ITEM_NOT_FOUND | 404 | 대상 일정 항목(journey_item)이 없음 | EDT-01~04, PHO-03 | 일정표 새로고침 후 재시도 | 확정 |
| PLACE_NOT_FOUND | 404 | 다형 참조(placeType, placeRefId) 대상이 없음(PlaceResolver 검증 실패) | PLC-02 | 해당 카드를 목록에서 숨김 처리 | 확정 |
| INVALID_STATUS_TRANSITION | 409 | Journey 상태를 허용되지 않은 순서로 변경(계획중→진행중→종료만 허용) | JRN-04 | 현재 상태를 다시 조회해 버튼 노출 갱신 | 확정 |
| DUPLICATE_STORY | 409 | 이미 여행기가 있는 Journey에 재생성 요청(travel_story.journey_id UNIQUE) | STY-01 | 기존 여행기 조회(STY-02)로 전환 | 확정 |
| INVALID_REQUEST | 400 | 요청 DTO 검증 실패 | 전체 POST/PUT/PATCH API | 필드별 오류 메시지 표시 | 확정 |
| LLM_CALL_FAILED | 502 | LLM 호출 실패. Step E 실패는 예외로 전파하지 않고 reasonStatus=FAILED로만 처리(이 코드는 나지 않음) | SES-02, STY-01, EDT-05(Step A') | SES-02·EDT-05는 세션/재계획 저장 자체는 성공하므로 경고 배지만 노출(재시도 불필요, 텍스트 해석만 실패). STY-01(여행기 생성)은 결과물 자체가 없는 실패라 재시도 버튼을 노출해야 함 | 확정 |
| ROUTE_CALL_FAILED | 502 | 지도 경로 API 호출 실패. estimated=true 폴백이 되는 경우는 예외로 전파하지 않음(이 코드는 폴백 자체가 실패한 극단적 경우) | JRN-01, EDT-01~02, EDT-05~06 | 대부분은 직선거리 근사(estimated=true)로 자동 폴백되므로 이동시간 앞에 '약' 표기만 하면 되고 별도 에러 UI 불필요. 이 코드가 실제로 응답되면 폴백 자체도 실패한 것이므로 전체 재시도를 안내 | 확정 |
| THEME_NOT_FOUND | 404 | 대상 테마(theme_card)가 없음 | THM-02 | D-1 테마 목록으로 이동 | 보완 제안(클래스설계서 11.2에 없음) |
| PHOTO_NOT_FOUND | 404 | 대상 사진(photo)이 없음 | PHO-03, PHO-04 | R-1 사진 그리드 새로고침 | 보완 제안(클래스설계서 11.2에 없음) |
| TRAVEL_STORY_NOT_FOUND | 404 | 대상 여행기(travel_story)가 아직 생성되지 않음 | STY-02, STY-03, STY-04 | R-1 'AI 여행기 만들기'로 유도 | 보완 제안(클래스설계서 11.2에 없음) |
| UNAUTHORIZED | 401 | 인증 정보가 없거나 유효하지 않음 | - | - | 보완 제안(01시트 AT-16 식별 방식 결정과 연동) |
| FORBIDDEN | 403 | 본인 소유가 아닌 리소스에 접근 | - | - | 보완 제안(01시트 AT-16 식별 방식 결정과 연동) |

---

## 7. RAG·LLM 호출 맵 (시트 `06_RAG·LLM호출맵`)

원문 시트 제목: 06. RAG · LLM 호출 맵

RAG구현방안v1.2 4.3·5·6장, 260923_고채현_RAG_LocalLLM, 클래스설계서 10장을 한 표로 묶었습니다.

| Step | 단계명 | LLM | 온도(temperature) | 담당 클래스 | 입력 | 출력 | 호출 API-ID | 실패·비동기 처리 | 관련 F-ID | 담당 트랙 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Step A | 자연어 조건 추출 | ○ | 0.0 + json_object 강제 | ConditionExtractionService | D-4 자유 텍스트(userText, 있을 때만) + 이미 입력된 폼 값(다시 추출 안 함) + user_profile(프로필 주입) | ExtractedConditionDto 9필드(region, companion, duration_type, transport, max_walk_level, food_pref, travel_style, rest_level, budget) | SES-02 | 허용값 밖의 값 → 해당 필드만 null, 세션 저장은 계속 진행. 폼 값과 다르면 event_log(condition_conflict) | F01, F02 | AI |
| Step A' | 재계획 사유 해석(재사용) | ○ | 0.0(Step A와 동일 가정) | ConditionExtractionService(step='A-replan') | M-3 자유 텍스트(reasonText) | ReplanReason 코드 목록(허용값으로만 추출) | EDT-05, EDT-06 | 호출 지점을 늘리지 않고 Step A를 재사용. llm_call 이벤트에는 step='A-replan'으로 구분 기록 | F10 | AI |
| Step B | 후보 검색(SQL) | × | - | CandidateSearchService, NationalParkCourseQueryRepository | session_condition 값(region, max_walk_level, companion) | CandidateSetDto — source 우선 정렬(공단→공공→팀조사, F05), 상위 N건 | JRN-01, EDT-01/02, EDT-05/06(재계획) | 0건 → Step B-2. CandidateSearchService가 event_log의 낮은 평점 place_ref_id/category를 제외·하향(AT-12) | F04, F05 | 백엔드 |
| Step B-1 | 반경 검색(지역 콘텐츠) | × | - | LocalPoiQueryRepository, BoundingBox | 선택된 코스 좌표 + 반경(약 5km ≈ 위경도 ±0.045) + region·category | local_poi 후보 | PLC-01, JRN-01 | - | F06 | 백엔드 |
| Step B-2 | 조건 단계적 완화 | × | - | CandidateSearchService(RelaxationStage) | 1차 전체조건 → 2차 보행수준 제거 → 3차 동반유형 제거 → 4차 테마 폴백 | CandidateSetDto(stage 포함) | JRN-01 | 4차까지 0건이면 ThemeCardService 폴백 | F03, F04 | 백엔드 |
| Step C | 이동시간 계산 | × | - | TravelTimeService, RouteClient(6~7주차 확정) | 출발 좌표 + 후보 + 이동수단. 후보 많으면 Haversine 사전 필터 | TravelTimeMatrix(estimated 포함) + 출발지→후보, 후보→귀가지(마지막 장소만 1회 호출) | JRN-01, EDT-01/02, EDT-05/06 | 지도 API 장애·한도초과 → estimated=true 근사치 폴백(ROUTE_CALL_FAILED은 폴백 자체 실패 시에만) | F07, F08 | 백엔드 |
| Step D | Journey Engine | × | - | JourneyEngine, JourneySequencer, ConstraintValidator, TimeslotAssigner, StayTimePolicy | PlanInputDto(후보, origin, startTime, endTime=귀가도착마감, returnPoint, restMin, transport, walkLevel, staminaLevel, companion, groupMeta, lockedItems) | TimelineDto(순서·시간표 + 출발·귀가 구간 + 예상 귀가 시각) | JRN-01, EDT-01/02, EDT-05/06 | 제약 실패 → 후보 교체 또는 체류시간 축소 후 재계산. 재계획은 lockedItems로 완료 구간만 고정해 같은 함수 재사용 | F04, F07 | 백엔드 |
| Step E | 추천 사유 생성 | ○ | 0.2~0.3 | ReasonGenerationService | ReasonPromptItemDto(seqNo, name, category, source, difficulty, durationMin, distanceFromPreviousKm) | ReasonResultDto(seqNo, reason). source는 응답 값이 아니라 DB 값을 사용 | JRN-01(후속), EDT-02(변경 항목만 후속), EDT-06(후속) | Journey 저장 시 reasonStatus=PENDING → 후속 실행 완료 시 DONE, 실패 시 FAILED(recommendReason은 null 유지, DB 필드 기반 기본 문구로 대체) | F04, F11 | AI |
| Step F | AI 여행기 생성 | ○ | 0.7 | StoryGenerationService, VisitLogAssembler | VisitLogDto — UNMATCHED 제외 사진의 journey_item별 그룹화 + journey.memo(여행 단위 메모) | 여행기 본문(3~4문단, 1인칭 여행수필 톤) | STY-01 | 실패 시 처리 방식 미확정(비고: '방문기록에 없는 사건 지어내지 않기' 시스템 프롬프트 제약) | F13, F14 | AI |

---

## 8. 화면과 API 매핑 (시트 `07_화면-API매핑`)

원문 시트 제목: 07. 화면 ↔ API 매핑

IA v1.4의 화면 28개(D-3a·D-3b 복원 포함). '호출하는 API-ID'가 비어 있으면 해당 화면을 지원하는 전용 API가 없다는 뜻이며, 10_미결정(TBD)의 관련 AT-번호를 참고합니다.

| 화면 ID | 화면명 | 관련 F-ID | 인증(IA) | 호출하는 API-ID | 호출 시점 · 비고 |
| --- | --- | --- | --- | --- | --- |
| C-001 | 전역 헤더 | - | 공개 | JRN-03 | 로고 클릭 시 내 여행 목록 조회. 알림 기능 포함 여부 TBD(IA TBD-006) |
| C-002 | 하단 탭바 | - | 공개 | THM-01, JRN-03, STY-02(반복) | 홈→THM-01, 내여행→JRN-03, 기록→R-5(전용 API 없음, AT-09) |
| D-1 | 테마 카드 추천 | F03 | 세션 | THM-01 | 카드 탭 시 D-1a로 이동 |
| D-1a | 테마 스토리 상세 | F03 | 세션 | THM-02 | '이 테마로 시작하기' → D-3(테마 기본조건 프리셋은 클라이언트가 반영) |
| D-2 | 권역 바로 선택 | F03 | 세션 | - | region 값만 들고 D-3으로 이동(별도 API 없음) |
| D-3 | 핵심 조건 입력 | F01 | 세션 | USR-04(프리필), SES-01(저장) | 재방문 시 USR-04로 프리필 → SES-01로 저장 후 D-3a로 |
| D-3a | 예산 입력 | F01 | 세션 | SES-01(같은 폼 저장에 포함) | 1박2일이면 D-3b로, 당일이면 D-4로(FLW-040/041) |
| D-3b | 숙박 필요 여부 입력 | F01 | 세션 | SES-01(같은 폼 저장에 포함) | duration_type=1박2일일 때만 노출 |
| D-3c | 이동수단·단체버스 하위입력 | F07 | 세션 | SES-01(같은 폼 저장에 포함) | group_meta 필드 포함 |
| D-4 | 반달이 대화 입력 | F01, F02 | 세션 | SES-02(반복), JRN-01('Journey 만들기') | 칩/텍스트마다 SES-02 호출 후 확정 시 JRN-01 |
| B-1 | 일정표·기본 탭 | F04, F05 | 세션 | JRN-02, JRN-04('여행 시작') | reasonStatus 폴링을 위해 JRN-02 반복 호출 |
| B-1a | 출처 배지 | F05 | 세션 | JRN-02(응답 재사용) | 배지 탭 시 M-5로(별도 호출 없이 같은 응답 사용) |
| B-4 | 카테고리 배지 | F06 | 세션 | JRN-02(응답 재사용) | - |
| B-5 | 지도 탭 | F08 | 세션 | JRN-02(응답 재사용) | segments[].estimated로 점선 판단. 지도 API 미확정(AT-05) |
| B-2 | 지역 콘텐츠 탐색 | F06 | 세션 | PLC-01 | 카테고리 탭·필터 칩마다 재호출 |
| B-3 | 콘텐츠 → Journey 추가 | F06 | 세션 | PLC-02(상세), EDT-01(미리보기), EDT-02(적용) | +35분 안내는 EDT-01 결과 |
| M-1 | 여행 중 진행 화면 | F10, F13 | 세션 | JRN-06(현재·다음·날씨), EDT-04(완료 체크), EDT-07(완료 해제), JRN-04('여행 종료') | JRN-06 신설로 전용 조회 확보(이전 버전은 JRN-02 재사용). 체크리스트 자동 추정 방식은 IA TBD 남음 |
| M-2 | 협의·수정 화면 | F09 | 세션 | EDT-03(바꾸기 후보), EDT-01(미리보기), EDT-02(적용) | '되돌리기'는 클라이언트 목록 비우기(API 호출 없음). 완료 항목 관련은 M-1/EDT-04·07 참고 |
| M-3 | 재계획 요청 모달 | F10 | 세션 | EDT-05 | 단체버스 칩은 이동수단이 단체버스일 때만 노출 |
| M-4 | 재계획 결과 확인 | F10 | 세션 | EDT-06('변경안 적용'), EDT-05('다시 요청') | - |
| M-5 | 추천 근거 상세 | F11 | 세션 | JRN-02(응답 재사용) | 별도 엔드포인트 없음. itemId로 items[] 필터링 |
| R-1 | 오늘의 여행기록 | F13 | 세션 | PHO-01, PHO-02, PHO-03, PHO-04, JRN-05(메모) | 'AI 여행기 만들기' → STY-01 |
| R-2 | AI 여행기·평가 | F14, F15 | 세션 | STY-01, STY-02, STY-03, STY-04 | - |
| R-5 | 전체 여행기록 목록(가정) | F14 | 세션 | JRN-03(status=COMPLETED) + STY-02(반복) | 전용 목록 API 없음(N+1) — AT-09 참고, IA TBD-005 |
| R-3 | 내 여행 목록 | F12 | 세션 | JRN-03 | - |
| R-4 | 내 프로필 | F02 | 세션 | USR-02, USR-03 | 저장 시 D-3 기본값에 반영(FLW-037) |
| S-001 | 최초 진입 | - | 공개 | USR-01 | 정책 자체가 미기획(IA TBD-007) |
| S-002 | 네트워크·오류 상태 | - | 공개 | - | 오류 유형별 문구·재시도 정책 미정(IA TBD-007) |

---

## 9. F-ID 커버리지 (시트 `08_F-ID커버리지`)

원문 시트 제목: 08. F-ID 커버리지 (자동 집계)

02_API명세의 F-ID 칼럼에서 자동으로 셉니다. 0이면 해당 기능의 API가 아직 없다는 뜻입니다.

| F-ID | 기능명 | SDP 구현 단계 | SDP 7.1 담당 | 연결된 API 수 | 커버 여부 | 연결 API-ID(수동 확인용) |
| --- | --- | --- | --- | --- | --- | --- |
| F01 | 여행 요구 파악 | CORE 1 | 백엔드 | 3 | ● 작성됨 | SES-01, SES-02 |
| F02 | 개인화 프로필 | CORE 1 | 백엔드 | 4 | ● 작성됨 | USR-02, USR-03, USR-04, SES-02 |
| F03 | 여행 발견 | CORE 1 | 백엔드+AI | 2 | ● 작성됨 | THM-01, THM-02 |
| F04 | Journey 자동 생성 | CORE 2 | AI+백엔드 | 2 | ● 작성됨 | JRN-01, JRN-02, EDT-01, EDT-02 |
| F05 | 공식 탐방정보 활용 | CORE 2 | 백엔드 | 1 | ● 작성됨 | JRN-01 |
| F06 | 지역 콘텐츠 연계 | CORE 2 | 백엔드 | 3 | ● 작성됨 | PLC-01, PLC-02, EDT-01, EDT-02 |
| F07 | 이동방식별 일정 | JOURNEY | 백엔드 | 1 | ● 작성됨 | JRN-01 |
| F08 | 지도 기반 동선 | JOURNEY | 백엔드 | 3 | ● 작성됨 | JRN-02, PLC-02 |
| F09 | Journey 협의·수정 | MANAGE | 백엔드 | 3 | ● 작성됨 | EDT-01, EDT-02, EDT-03 |
| F10 | 여행 중 재계획 | MANAGE | 백엔드+AI | 5 | ● 작성됨 | EDT-04, EDT-05, EDT-06, EDT-07, JRN-06 |
| F11 | 추천 근거 설명 | MANAGE | AI | 2 | ● 작성됨 | JRN-01, JRN-02 |
| F12 | 저장·불러오기 | RECORD | 백엔드 | 3 | ● 작성됨 | JRN-03, JRN-04 |
| F13 | 사진 기반 여행기록 | RECORD | 백엔드 | 6 | ● 작성됨 | PHO-01, PHO-02, PHO-03, PHO-04, JRN-05 |
| F14 | AI 여행기 생성 | RECORD | AI | 4 | ● 작성됨 | STY-01, STY-02, STY-03 |
| F15 | 평가·행동 수집 | RECORD | 백엔드 | 2 | ● 작성됨 | STY-04, EVT-01 |
|  |  |  | 합계(중복 포함) | 44 | 15 / 15 |  |

> ※ 02_API명세의 F-ID 칼럼(D열)에 F-ID 문자열이 포함된 행 수를 셉니다(쉼표로 여러 F-ID를 적은 행은 각 F-ID에 1씩 집계). 실제 구현 완료 여부가 아니라 '설계 문서상 연결 여부'입니다.

> `[보강]` 연결된 API 수는 원문 시트의 수식이 계산한 값이다. 3.1절 목록의 F-ID 열을 직접 세어도 같은 값이 나온다.

---

## 10. 이벤트 카탈로그 (시트 `09_이벤트카탈로그`)

원문 시트 제목: 09. 이벤트 카탈로그 (F15 · event_log)

클래스설계서 6.14가 EventTypes 클래스에 모아 관리한다고 명시한 4종(확정)과, 화면·F15 요구사항상 필요해 보이는 4종(제안)입니다. SDP 6.5.2: 개발 초기에 스키마를 확정해야 누락 없이 수집됩니다.

| event_type | 발생 시점 · 화면 | 발생 주체 | payload 규격(제안) | 기록 API | 파일럿 6가지 가치 매핑 | 근거 | 상태 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| journey_saved | B-1 'Journey 저장' 클릭 | FE→EVT-01 | { journeyId } | EVT-01 | 실행·지속사용 | 클래스설계서 6.14 EventTypes 예시 | 확정 |
| llm_call | Step A/A'/E/F 호출마다(서버 자동) | BE(자동) | { step, latencyMs, model } | -(자동 기록) | AI 성능지표(SDP 8.1) | 클래스설계서 6.14, 10.3 EventLoggingLlmClient | 확정 |
| journey_item_removed | M-2 '빼기'로 항목 삭제(EDT-02 적용 시) | BE(자동) | { journeyId, itemId, placeName } | -(EDT-02 내부 자동 기록) | 관리 | 클래스설계서 6.14, IA v1.4 M-2 비고 | 확정 |
| condition_conflict | SES-02에서 Step A 결과가 폼 값과 다를 때 | BE(자동) | { sessionId, field, formValue, extractedValue } | -(SES-02 내부 자동 기록) | 개인화(데이터 품질) | RAG구현방안v1.2 4.3절 ConditionMergePolicy | 확정 |
| local_poi_viewed | B-2 지역 콘텐츠 카드 조회(제안) | FE→EVT-01 | { poiId, category } | EVT-01 | 지역 확장 | 요구사항정리서 7장 6가지 가치 — 명시적 EventTypes 나열에는 없어 제안 | 제안 |
| replan_requested | M-3 '변경안 확인' 제출(제안) | FE→EVT-01 | { journeyId, reasonCodes } | EVT-01 | 관리 | RAG구현방안v1.2 5.4절 서술 근거, EventTypes 나열에는 없어 제안 | 제안 |
| story_rated | R-2 별점·재사용 의향 '확인'(제안) | FE→EVT-01 | { journeyId, rating, reuseIntent } | EVT-01 | 지속사용 | travel_story.rating과 별개로 행동 로그로도 남기는 안(중복 기록, 팀 확인 필요) | 제안 |
| journey_status_changed | JRN-04 상태 변경 시(제안) | BE(자동) 또는 FE | { journeyId, from, to } | EVT-01 또는 자동 | 실행 | R-3 탭 전환 흐름 분석용, 명시적 근거 없어 제안 | 제안 |
| local_add | EDT-02 적용 시 ADD 연산이 포함될 때(제안) | BE(자동) | { journeyId, poiId } | -(EDT-02 내부 자동 기록) | 지역 확장 | journey_item.added_via=LOCAL_ADD와 연계, 지역 콘텐츠 실제 추가 전환율 분석용 | 제안 |
| photo_uploaded | PHO-01 사진 업로드 완료 시(제안) | BE(자동) 또는 FE | { photoId, matchStatus } | PHO-01 또는 EVT-01 | 실행 | 여행 중 기록 활동량(F13) 측정용 | 제안 |

> 파일럿 6가지 가치: 여행 유발·개인화·실행·지역 확장·관리·지속사용(요구사항정리서 7장). '여행 유발' 가치를 직접 측정할 이벤트가 아직 없습니다(제안 필요).

---

## 11. 미결정(TBD) (시트 `10_미결정(TBD)`)

원문 시트 제목: 10. 미결정 (TBD)

IA v1.4의 TBD-001~016과 클래스설계서 13장 미결정#1~14를 병합·중복제거했습니다. API 설계에 직접 영향을 주는 항목 위주로 AT-01~18을 부여했고, 화면 UX 성격이 강한 항목은 AT-17에 모아 요약했습니다.

| ID | 주제 | 근거(원문서 ID) | API 설계에 미치는 영향 | 현재 가정(설계에 반영된 값) | 관련 API-ID | 상태 |
| --- | --- | --- | --- | --- | --- | --- |
| AT-01 | journey_item.source의 NULL 허용 | 클래스설계서 미결정#1 | SourceInfo, JourneyItemResponseDto.source의 nullable 여부 | 현재 NULL 허용(원천에서 복사). NOT NULL로 정하면 DDL·명세서·SourceInfo를 함께 수정 | JRN-01, JRN-02 | 미결정 |
| AT-02 | 재계획 제안의 보관 방식 | 클래스설계서 미결정#2 | EDT-05(제안)↔EDT-06(확정) 사이 결과 불일치 가능성 | 서버에 보관하지 않고 확정 요청 때 같은 입력으로 재계산(편집 미리보기 EDT-01도 같은 가정) | EDT-05, EDT-06 | 미결정 |
| AT-03 | 지도 API 선택·경로/이동시간 저장 약관 | 클래스설계서 미결정#4, IA TBD-009, TBD-013 | RouteClient 구현체, RouteResultDto 저장 가능 범위, B-5 표시 방식 | 포트만 정의(RouteClient). 폴리라인 미저장, 좌표 직선+estimated 점선(A안). 6~7주차 전 확정 | JRN-01, JRN-02, EDT-01, EDT-02, EDT-05, EDT-06, PLC-02 | 미결정 |
| AT-04 | 사진 저장소·업로드 방식 | 클래스설계서 미결정#3, IA TBD-015 | PhotoUploadRequestDto 형식, PhotoStorage 구현체 | multipart 업로드, 서버가 EXIF 읽고 PhotoStorage(파일럿: 서버 디스크)에 저장. 4주차 전 결정 | PHO-01 | 미결정 |
| AT-05 | companion·suitable_for 어휘, WalkLevel/보행량 매핑 | 클래스설계서 미결정#5 | CompanionMatcher 로직, 04_코드값 WalkLevel↔Figma 4단계 매핑 | 자유 텍스트 유지, 매칭 로직은 CompanionMatcher에만 둠 | JRN-01, PLC-01 | 미결정 |
| AT-06 | 요청 DTO 유효성 조건(위경도·URL·시간순서 등) | 클래스설계서 미결정#6 | Bean Validation 적용 범위(SES-01 departureLat/Lng 등) | 확정된 항목(enum, 필수값)만 적용, 나머지는 데이터셋 확정 후 결정 | SES-01, 전체 | 미결정 |
| AT-07 | 날씨 API 연동 범위 | 클래스설계서 미결정#7 | WeatherClient, 재계획 트리거 사용 여부 | 기상청 단기예보로 확정, 재계획 트리거로 쓸지는 미정 | EDT-05(간접) | 미결정 |
| AT-08 | 재계획 자유 텍스트/개인 이동 전환 이동수단 | 클래스설계서 미결정#10, IA TBD-016 | ReplanIntentResolver, SWITCH_INDIVIDUAL 전환 후 transport 값 | 개인 이동은 자차로 가정. 자유 텍스트는 Step A' 재사용, 채택 안 하면 저장·표시만 | EDT-05, EDT-06 | 미결정 |
| AT-09 | R-5 전체 기록 보관함 전용 API 부재 | IA TBD-005, 07시트 발견 | R-5 목록 조회가 JRN-03+STY-02 반복 호출(N+1)이 되는 임시 조합 | 전용 GET /api/stories?userId= 신설 여부 결정 필요(현재 클래스설계서 9.1에 없음) | JRN-03, STY-02 | 미결정 |
| AT-10 | 완료 항목 해제(되돌리기) API | 02시트 EDT-04 작성 중 발견 | M-1 체크리스트에서 완료를 취소하는 경로가 없었음 | 해소: EDT-07(PATCH .../uncomplete)을 신규 추가함 | EDT-04, EDT-07 | 결정 |
| AT-11 | Step E 비동기 채택 여부 | 클래스설계서 미결정#11, IA TBD-014 | JourneyOrchestrator, JourneyResponseDto.reasonStatus 계약 유지 여부 | 3주차 로컬 LLM 응답시간 실측 후 결정. 응답 계약(reasonStatus)은 미리 포함해 전환 비용을 줄임 | JRN-01, EDT-02, EDT-06 | 미결정 |
| AT-12 | F15→F02 피드백 루프의 구체 기준(제외 vs 하향) | 클래스설계서 미결정#13 | CandidateSearchService의 낮은 평점 반영 로직 | 요구사항 설계 충족도 분석에서 지적된 공백. AI 트랙 확인 필요, 기준 점수·정책 미정 | JRN-01, STY-04 | 미결정 |
| AT-13 | 체력(staminaLevel) 없는 게스트의 기본값 | 클래스설계서 미결정#14 | PlanInputDto.staminaLevel 기본값 — companion 유형 추정 vs 고정값('보통') | 온보딩에 체력 입력 스텝이 없어(R-4 방문에만 의존) 게스트는 대부분 NULL로 시작 — 결정 필요 | JRN-01 | 미결정 |
| AT-14 | 게스트 세션 유지기간·정식 계정 전환 경로 | IA TBD-008 | app_user.is_guest 이후의 로그인 정책, 세션 만료 처리 | F12는 로그인 방식을 자유로 둠. 유지기간·전환 경로 정책 결정 필요 | USR-01, JRN-03, R-4 전체 | 미결정 |
| AT-15 | 통제·이용불가(UNAVAILABLE) 재계획 UI | 클래스설계서 미결정#12 | ReplanReason.UNAVAILABLE, ReplanRequestDto.targetItemId 사용 시점 | 대상 장소를 지정하는 UI가 필요해 파일럿 필수 3종(지연·피로·날씨) 이후 후순위 | EDT-05 | 미결정 |
| AT-16 | 사용자 식별·인증 방식 | 01시트 발견(클래스설계서 9.1 path/query 그대로) | 전 API의 파라미터 형태(path variable userId vs 인증 헤더), 소유권 검사 | 클래스설계서 9.1 표기(path/query의 userId)를 그대로 따름. 세션 하이재킹 방지책은 미정(401/403 코드 보완 제안과 연동) | 전체 | 미결정 |
| AT-17 | 화면 UX 성격 TBD(API 설계에 직접 영향 적음) | IA TBD-001,002,003,004,006,007,010,011,012 | 지역콘텐츠 진입시점(TBD-001)·배지 노출방식(TBD-002)·단체버스 우선순위(TBD-003)·프로필 화면 필수범위(TBD-004)·헤더 알림기능(TBD-006)·최초진입 정책(TBD-007)·M-2/M-3 문구구분(TBD-010)·EXIF 수동태깅 인터랙션(TBD-011)·AI여행기 사람검수(TBD-012) | 화면/UX 결정 사항이며 이 API 설계서의 엔드포인트·DTO 구조에는 직접 영향 없음(기존 API로 지원 가능) | - | 협의중 |
| AT-18 | Base Path | 01시트 발견 + 팀 참고 API설계문서 초안·팀원(고채현) 작성본 | 전체 엔드포인트 URL 접두어 | 해소: /api/v1로 확정(클래스설계서 9.1 원문은 /api였으나 다른 두 문서가 독립적으로 /api/v1을 채택해 팀 합의로 판단, 전체 엔드포인트에 반영) | 전체 | 결정 |
| AT-19 | 테마 카드 예상 소요시간·난이도 라벨 근거 없음 | 03시트 DTO 작성 중 발견(팀원 작성본 AT-10과 유사 지적) | D-1a '약 5시간·쉬움' 같은 요약 라벨을 만들 집계 로직·전용 필드가 없음 | 해소: 식음·관광은 소요시간·난이도 근거가 약해 자동 집계 대신 theme_card.estimated_duration_label·difficulty_label에 큐레이션 문구로 저장하고 ThemeCardResponseDto가 그대로 내려준다(V11) | THM-01, THM-02 | 결정 |

---

## 12. 구현용 외부 API 리스트업 (구현용_외부API_리스트업.pdf)

**작성 기준일:** 2026-09-24 | 클래스 설계서(v3) · 요구사항 정리서(v1.0) 기준으로 정리

이 워크북은 캡스톤 프로젝트(국립공원공단 연계)에서 구현 시 연동할 수 있는 외부 API를 용도별로 정리한 것입니다.

**시트 구성**
1) 지도·경로·위치 API — Directions/Geocoding/지도 표시. Journey Engine의 RouteClient, GeocodeClient 포트 구현체 후보.
2) 대중교통 길찾기 API — TransportType.PUBLIC_TRANSPORT(대중교통) 경로/소요시간 조회.
3) 관광·지역콘텐츠·숙박 API — NationalParkCourse/LocalPoi(Plan A·B), ThemeCard 원천 데이터 후보.
4) 날씨·안전 API — WeatherClient(재계획 트리거), 산행 안전정보.
5) 로컬 LLM·생성형 AI 옵션 — LlmClient 포트(Step A/E/F) 구현체 후보 및 비용 비교.
6) 비용 요약 비교표 — 전 API의 무료 제공량과 초과 요금을 한 표로 비교.

색상 안내: 녹색 배경 = 완전 무료 또는 넉넉한 무료 사용량 / 주황 배경 = 초과 시 과금 또는 제휴 필요(협의)
(이 문서에서는 배경색을 옮기지 못했다. 초과 비용 열의 문구로 구분한다.)

주의: 요금·무료 사용량은 각 제공사 공지에 따라 수시로 변경됩니다. 실제 계약 전 반드시 공식 페이지에서 재확인하세요.

### 12.1 지도 · 경로(길찾기) · 위치(지오코딩) API

설계서의 `RouteClient`, `GeocodeClient`, 프론트 지도 표시(`mapRoute`)에 대응한다.

| 구분 | API/서비스명 | 제공기관 | 연동 방식 | 인증 방식 | 무료 제공량 | 초과 시 비용 | 설계서 연계(용도) | 발급/문서 URL |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 지도 표시 | Dynamic Map(동적 지도, 벡터) | 네이버 클라우드 플랫폼(NCP) | Web JS / Android / iOS SDK | Client ID+Secret(IAM), 도메인/앱 등록 | 월 600만 건(대표계정 1개당) — 모바일 SDK는 사실상 무제한(2025.7 기준) | 초과 시 별도 계약(단가 비공개, 문의 필요) | 프론트엔드 지도 렌더링, JourneyResponseDto.mapRoute 시각화 | ncloud.com/product/applicationService/maps |
| 지도 표시 | Static Map(정적 지도 이미지) | 네이버 클라우드 플랫폼(NCP) | REST(이미지 URL) | Client ID+Secret | 월 300만 건 무료 | 초과 시 별도 계약 | 여행기(F14) 공유 카드 등 썸네일 지도 | ncloud.com/product/applicationService/maps |
| 지오코딩 | Geocoding(주소→좌표) | 네이버 클라우드 플랫폼(NCP) | REST API | Client ID+Secret | 월 300만 건 무료 | 초과 시 별도 계약 | GeocodeClient 구현체 후보 — LocalPoi.address 좌표 보정, 출발지(session_condition) 좌표 확보 | api.ncloud-docs.com/docs/application-maps-overview |
| 역지오코딩 | Reverse Geocoding(좌표→주소) | 네이버 클라우드 플랫폼(NCP) | REST API | Client ID+Secret | 월 300만 건 무료 | 초과 시 별도 계약 | 현재 위치 기반 재계획(F10)의 위치 표시 | api.ncloud-docs.com/docs/application-maps-overview |
| 자동차 경로 | Directions 5(경유지 최대 5개) | 네이버 클라우드 플랫폼(NCP) | REST API | Client ID+Secret | 월 60,000건 무료 | 초과 시 별도 계약 | RouteClient 구현체 후보 — TravelTimeService(Step C) 자차 이동시간·경로 | api.ncloud-docs.com/docs/application-maps-overview |
| 자동차 경로 | Directions 15(경유지 최대 15개) | 네이버 클라우드 플랫폼(NCP) | REST API | Client ID+Secret | 월 3,000건 무료 | 초과 시 별도 계약 | 1박2일 다구간(무주) 코스의 다중 경유 최적 경로 | api.ncloud-docs.com/docs/application-maps-overview |
| 자동차 경로 | 길찾기(Directions) API — 자동차 | 카카오모빌리티 | REST API | REST API 키 + '자동차 길찾기' 사용권한 별도 신청(심사) | 일 10,000건 무료 | 10,000건 초과~100만 건: 건당 8원 / 100만 건 초과: 별도 협의 | RouteClient 대체 구현체 — 실시간 교통 반영 소요시간·통행료(fare.toll)·택시요금 정보 포함 | developers.kakaomobility.com |
| 지오코딩/장소검색 | 카카오 로컬(Local) API — 주소↔좌표 변환, 좌표계 변환, 키워드/카테고리 장소검색 | 카카오(Kakao Developers) | REST API | REST API 키(비즈니스 앱 전환 권장) | 지도 30만 건/일, 로컬 10만 건/일(무료) | 쿼터 상향은 비즈앱 제휴 심사(콘텐츠 상호교환 조건) 필요 | GeocodeClient 대체, PlaceCandidateDto 보조 검색(카카오 POI로 지역 상권 후보 탐색) | developers.kakao.com/docs/latest/ko/local/common |
| 지도 표시 | 카카오맵(Kakao Map) SDK — Web/Android/iOS | 카카오(Kakao Developers) | JS/SDK | REST API 키 + 카카오맵 사용 설정(2024.12~ 신규 앱 필수) | 지도 30만 건/일 무료(2024.12 이후 별도 사용설정 필요) | 쿼터 상향은 비즈앱 제휴 | 대체 프론트 지도 렌더링(네이버 지도 대체 옵션) | developers.kakao.com/product/map |
| 내비 연동 | 카카오내비 API/앱 스킴(딥링크) | 카카오모빌리티 | URL 스킴(앱 실행) | 없음(딥링크) | 무료 | 무료 | '길안내 시작' 버튼 등 외부 내비게이션 앱 연동(선택 기능) | developers.kakao.com/docs/latest/ko/kakaonavi/common |
| 참고(비교용) | Google Maps Platform (Directions/Geocoding/Places) | Google | REST API/SDK | API Key + 결제계정 | 신규 크레딧 외 사용량 기반 종량제(건당 과금) | SKU별 종량 과금(원화 환산 시 국내 API대비 고가) | 국내 서비스 특성상 비추천 — 해외 확장 시에만 검토 | developers.google.com/maps/billing-and-pricing |

### 12.2 대중교통 길찾기 API

`TransportType.PUBLIC_TRANSPORT`(대중교통) 세션의 경로·소요시간 산출용이다.

| API/서비스명 | 제공기관 | 연동 방식 | 인증 방식 | 무료 제공량 | 초과 시 비용 | 제공 범위 | 설계서 연계(용도) | 발급/문서 URL |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ODsay 대중교통 길찾기 API(LIVE) | ㈜오즈텍(ODsay) | REST API | Server API Key + 호출 IP 화이트리스트 | Basic 상품 기준 체험 1,000건/일(최초 6개월) | 체험 종료 후 유료 등급 전환(등급별 월정액, 콘솔에서 확인) | 전국 지하철·버스·고속/시외버스·국내선 항공 약 18만 개 노선(월 2회 갱신) | RouteClient 대체 구현체 — 대중교통 이동수단 세션의 환승·소요시간·요금 정보 | lab.odsay.com |
| 대전교통공사 등 지자체 교통공사 역간 소요시간 API(참고) | 각 지방 교통공사(대전 등) | REST API | 공공데이터포털 인증키 | 개발계정 1,000건/일, 운영계정은 트래픽 증설 가능(무료) | 무료 | 해당 도시철도 노선 한정 — 정읍·무주 권역은 해당 없음(참고용) | 정읍·무주는 도시철도가 없어 실사용 대상 아님. 버스 중심 이동은 ODsay로 대체 | data.go.kr |
| 카카오맵 대중교통 길찾기(웹/앱 스킴) | 카카오 | URL 스킴(딥링크만 제공, REST API 미공개) | 없음 | 무료(딥링크) | 무료 | 전국 | 카카오맵/네이버지도는 대중교통 경로 REST API를 공개하지 않음 — '지도 앱에서 보기' 버튼용 딥링크로만 활용 | m.map.kakao.com |

### 12.3 관광 · 지역콘텐츠 · 숙박 API

`NationalParkCourse`, `LocalPoi`(F05·F06) 원천 데이터와 `ThemeCard` 폴백 콘텐츠 후보다.

| 구분 | API/서비스명 | 제공기관 | 연동 방식 | 인증 방식 | 무료 제공량 | 제공 데이터 요약 | 설계서 연계(용도) | 발급 경로 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 종합 관광정보 | TourAPI 4.0 — 국문 관광정보서비스(KorService2) | 한국관광공사 | REST API(JSON/XML) | 공공데이터포털 서비스키 | 개발계정 1,000건/일(무료) / 운영계정: 활용사례 등록 후 트래픽 증설 가능(무료) | 관광지·문화시설·축제행사·여행코스·레포츠·숙박·쇼핑·음식점(contentTypeId 12/14/15/25/28/32/38/39), 지역기반·위치기반·키워드 검색, 상세정보(공통/소개/반복/이미지) 4종 API | LocalPoi(F06) Plan B 원천, ThemeCard 소개 콘텐츠·ThemeCardCourse 폴백 후보 | data.go.kr → '한국관광공사_국문 관광정보서비스_GW' 활용신청 |
| 반려동물 동반여행 | TourAPI — 반려동물 동반여행정보 | 한국관광공사 | REST API | 공공데이터포털 서비스키(TourAPI 계정과 별도 신청) | 개발계정 1,000건/일(무료) | 반려동반 가능 관광지·식당·숙박 목록 | LocalPoi.suitableFor(동반유형) 보강 데이터 | data.go.kr (15135102) |
| 생태관광 | TourAPI — 생태관광정보 | 한국관광공사 | REST API | 공공데이터포털 서비스키 | 개발계정 1,000건/일(무료) | 생태·녹색·자연관광 테마 코스 | ThemeCard 자연 테마 콘텐츠 보강 | data.go.kr (15101908) |
| 코스형 여행정보 | TourAPI — 여행코스(contentTypeId=25) / searchFestival(행사) | 한국관광공사 | REST API | TourAPI 계정 공통 | TourAPI 계정 무료 한도 내 | 테마별 추천 코스, 지역 축제·행사 일정(기간·장소) | ThemeCardCourse 사전 큐레이션 참고자료, 무주반딧불축제 등 행사 일정 F06 연계 | TourAPI 문서 내 searchFestival2/코스 API |
| 열린관광지 | 문화체육관광부·한국관광공사_열린관광지목록 | 한국관광공사 | 파일데이터(다운로드) / 자동변환 오픈API | 공공데이터포털 회원가입 | 무료 | 고령자·장애인·영유아 가족이 이용하기 좋은 배리어프리 관광지 목록(전국 112건) | UserProfile.staminaLevel=LIGHT, 고령자 동반 페르소나(F01) 필터링 후보 | data.go.kr (15105717) |
| 지역 상권·업소 | 소상공인시장진흥공단_상가(상권)정보 API | 소상공인시장진흥공단 | REST API(JSON/XML) | 공공데이터포털 서비스키 | 실시간 업데이트, 자동승인(사실상 무제한 무료) | 전국 상가업소 상호명·업종(대/중/소분류)·표준산업분류·도로명/지번주소·좌표(경도·위도) — 전국 수백만 건 | LocalPoi(식음/상권/체험 일부) 원천 데이터 — 정읍·무주 좌표 반경/행정동 단위로 필터링해 적재 | data.go.kr (15012005) |
| 지역 상권 보조 | 소상공인시장진흥공단_전자상품권가맹점 상세정보 | 소상공인시장진흥공단 | 파일데이터/오픈API | 공공데이터포털 서비스키 | 무료 | 전통시장 내 전자상품권 가맹점명·취급품목·주소 | 정읍·무주 전통시장 상권(F06) 연계 콘텐츠 | data.go.kr (15091259) |
| 숙박(정읍) | 전북특별자치도 정읍시_관광숙박업 | 정읍시청 관광과 | 파일데이터(연 1회 갱신) / 오픈API | 공공데이터포털 서비스키 | 무료 | 호스텔업·소형호텔업·관광펜션업·한옥체험업 상호명·소재지·객실수·연락처(2025.3 기준 10건) | LocalPoi(숙박, 정읍) 원천 — 규모가 작아 Plan B 보강 필요 | data.go.kr (15098212) |
| 숙박(전북 전체) | 전북특별자치도_한옥체험업 현황 | 전북특별자치도 | 파일데이터/오픈API | 공공데이터포털 서비스키 | 무료 | 도 전체 한옥체험업소명·주소·대표자·홈페이지(247건, 정읍·무주만 필터링 필요) | LocalPoi(숙박) 보강 — 지역코드로 정읍·무주만 추출 | data.go.kr (15055600) |
| 음식점(인접 시군, 포맷 참고) | 전북특별자치도 전주시_음식점 정보 / 완주군_모범음식점 등 | 각 시군청 | 파일데이터 | 공공데이터포털 계정 | 무료 | 언어별(한/영/일/중) 음식점명·주소·전화번호 — 정읍·무주 자체 데이터가 부족할 때 필드 포맷 참고용 | 정읍·무주 시청에 동일 포맷 데이터 직접 요청(Plan A) 시 레퍼런스 | data.go.kr (15097768 등) |
| 캠핑 | 고캠핑(GoCamping) API | 한국관광공사(문화체육관광부) | REST API | 공공데이터포털 서비스키 | TourAPI 계정과 유사한 무료 한도(개발 1,000건/일) | 전국 야영장(캠핑장) 명칭·주소·부대시설·예약정보·좌표 | 덕유산 구천동 일대 캠핑장(숙박 대체) LocalPoi 보강 | 고캠핑(gocamping.or.kr) → data.go.kr 연계 |
| 문화행사 | 문화포털 공연전시축제 정보 API | 한국문화정보원 | REST API | 문화데이터광장 인증키 | 무료(일반적으로 트래픽 여유) | 전국 공연·전시·축제 일정, 장소, 기간 | 체험 카테고리(PoiCategory.EXPERIENCE) 보강, 축제 시즌 ThemeCard 갱신 | culture.go.kr(문화데이터광장) |

### 12.4 날씨 · 산행 안전 API

`WeatherClient`(F10 재계획 트리거)와 산행 안전정보 안내(MANAGE 단계)에 쓴다.

| API/서비스명 | 제공기관 | 연동 방식 | 인증 방식 | 무료 제공량 | 제공 데이터 | 설계서 연계(용도) | 발급 경로 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 기상청_단기예보 조회서비스(동네예보/초단기실황·예보) | 기상청(국가기후데이터센터) | REST API(JSON/XML) | 공공데이터포털 서비스키 | 개발계정 10,000건/일(무료) / 운영계정: 트래픽 증설 가능(무료) | 격자좌표(nx, ny) 기준 3시간 단위 읍면동 상세 예보 — 기온·강수형태·강수확률·풍속·하늘상태 등 | WeatherClient 구현체(KmaWeatherClient) — F10 재계획 트리거(비/강풍 감지) | data.go.kr (15084084) |
| 기상청_중기예보 조회서비스 | 기상청 | REST API | 공공데이터포털 서비스키(단기예보와 공용) | 개발계정 10,000건/일(무료) | 3~10일 후 중기 기온·날씨 전망(시/군 단위) | 여행 D-3~D-7 사전 안내(BUILD 단계 참고 정보) | data.go.kr (15059468) |
| 행정안전부_생활안전지도 산행안전지도(WMS) | 행정안전부 | WMS(지도 레이어) | 공공데이터포털 신청(트래픽은 기관 정책에 따름) | 무료 | 국립공원 내 산악사고 다발구간(사고일자·긴급구조위치·유형)을 지도 레이어로 제공 | MANAGE 단계 '통제·안전' 경고 표시, restrictions 필드 보강 | safemap.go.kr / data.go.kr (15101872) |
| 국립공원공단_재난위험지구 | 국립공원공단 | 파일데이터(CSV)/자동변환 오픈API | 공공데이터포털 계정 | 무료 | 국립공원 내 산사태·낙석·침수 등 위험지구 명칭·위치·위험등급·지정사유(289건) | NationalParkCourse.restrictions 통제정보 보강, F10 재계획 시 우회 판단 | data.go.kr (15135281) |

### 12.5 LLM · 생성형 AI 옵션 (참고)

`LlmClient` 포트(Step A 조건추출 / Step E 추천이유 / Step F 여행기) 구현체 후보다. 요구사항서 5장 '로컬 LLM 우선' 원칙을 반영했다.

| 구분 | 서비스/모델 | 제공 방식 | 비용 구조 | 무료 제공량 | 설계서 연계(용도) | 비고 |
| --- | --- | --- | --- | --- | --- | --- |
| 로컬(권장, 1순위) | Ollama + 오픈소스 7B~8B급 모델(Llama 3.1 8B, Qwen2.5 7B, EXAONE 3.5 7.8B 등) | 자체 서버/GPU에 설치해 REST로 호출(localhost) | 완전 무료 — GPU/서버 전기·호스팅 비용만 발생 | 무제한(자체 인프라 한도 내) | LlmClient 기본 구현체(로컬 우선 원칙). 요구사항서 5.4 '토큰비용이 중심비용이 되지 않도록' 조건에 부합 | 한국어 성능은 EXAONE(LG)·Qwen2.5 계열이 비교적 우수. 팀이 2~3종 비교 후 선정 필요(요구사항서 로드맵 3주차) |
| 상용 API(비교·보완용) | Anthropic Claude API(Haiku/Sonnet 등) | REST API | 입출력 토큰당 종량제(모델별 상이, $ 단위) | 무료 크레딧 소량 제공(신규 가입시, 변동) | Step E/F 등 난이도 높은 생성 품질 비교·보완용(요구사항서 5.2 '상용 LLM은 비교·개발·보완 목적 최소 사용') | docs.claude.com에서 최신 모델·가격 확인 필요 |
| 상용 API(비교·보완용) | OpenAI API(GPT-4o mini 등) | REST API | 토큰당 종량제 | 무료 크레딧 소량 제공(변동) | 동일(비교용) | platform.openai.com에서 최신 가격 확인 필요 |
| 상용 API(비교·보완용) | 네이버 CLOVA Studio(하이퍼클로바X) | REST API(NCP) | 토큰당 종량제 + 무료 크레딧 | 가입 시 무료 크레딧 제공(변동) | 한국어 특화 비교 대상, 지도 API와 동일 NCP 생태계로 통합 관리 용이 | ncloud.com → CLOVA Studio |
| 임베딩(RAG) | 로컬 임베딩 모델(BGE-M3, KoSimCSE 등) 또는 Ollama 내장 임베딩 | 로컬 실행 | 무료 | 무제한 | RAG Retrieval 단계(national_park_course/local_poi 검색벡터 보조, 의미검색 필요시) | 설계서는 tsvector 키워드검색 기본 — 의미검색 고도화 시 고려 |

### 12.6 비용 요약 비교표

전체 API를 한눈에 비교 — 예산 200만원(요구사항서 5.4) 내 운용 가능성 검토용

| 카테고리 | API | 무료 한도 | 초과 요금 | 파일럿(2개월, 소규모 트래픽) 예상 비용 |
| --- | --- | --- | --- | --- |
| 지도/경로 | 네이버 Directions5 | 월 60,000건 | 초과분 별도 계약(문의) | 0원 — Journey 1회당 5~10회 호출 가정 시 월 수천 건 수준으로 무료 한도 내 |
| 지도/경로 | 네이버 Geocoding/Reverse Geocoding | 월 300만 건 | 초과분 별도 계약(문의) | 0원 |
| 지도/경로 | 네이버 Dynamic Map | 월 600만 건(대표계정) | 초과분 별도 계약(문의) | 0원 |
| 지도/경로(대체) | 카카오모빌리티 길찾기 | 일 10,000건 | 건당 8원(~100만건) | 0원(일 10,000건 이내 운용 시) |
| 지도/경로(대체) | 카카오 로컬 API | 지도 30만/일, 로컬 10만/일 | 쿼터 상향은 제휴(비용 아닌 협의) | 0원 |
| 대중교통 | ODsay | 1,000건/일(최초 6개월 체험) | 체험 종료 후 유료 등급(월정액) | 0원(체험기간) → 이후 등급별 월정액 확인 필요 |
| 관광정보 | TourAPI 4.0(전체) | 개발 1,000건/일 | 활용사례 등록 시 무료 증설 | 0원 |
| 지역상권 | 소상공인시장진흥공단 상가정보 | 사실상 무제한(자동승인) | 없음 | 0원 |
| 날씨 | 기상청 단기·중기예보 | 10,000건/일 | 운영계정 무료 증설 | 0원 |
| 안전 | 행안부 산행안전지도(WMS) / 국립공원공단 재난위험지구 | 무료 | 없음 | 0원 |
| LLM(로컬) | Ollama + 오픈소스 모델 | 무제한(자체 인프라) | GPU 서버 비용만 | 서버/GPU 대여료(팀 인프라에 따라 상이, 총예산 200만원의 핵심 변수) |
| LLM(상용, 비교용) | Claude/OpenAI/CLOVA API | 무료 크레딧 소량 | 토큰당 종량제 | 비교·QA 목적 소량 호출 — 월 수천~수만원 이내로 통제 권장 |

---

## 13. 공공데이터셋 필드 조사 (공공데이터셋_필드조사.pdf)

**작성 기준일:** 2026-09-24 | DB 테이블명세서(v3) · national_park_course / local_poi 적재(F05·F06) 대응

이 워크북은 DB 설계서의 national_park_course / local_poi 테이블에 적재할 수 있는, 인터넷·공공데이터포털에서 실제로 다운로드하거나 API로 조회 가능한 데이터셋을 찾아 그 필드(컬럼) 구성을 정리한 것입니다.

**시트 구성**
1) 국립공원·탐방로 데이터셋 — 탐방로/등산로/안전 관련 공공데이터 필드
2) TourAPI 필드정의 — 한국관광공사 TourAPI 4.0 공통/소개/이미지 필드 및 contentTypeId 코드표
3) 상가업소정보 필드정의 — 소상공인시장진흥공단 상가(상권)정보 전체 컬럼(지역 식음·상권 원천)
4) 정읍·무주·전북 지역데이터 — 관광숙박업·한옥체험업 등 시군 단위 데이터 필드
5) 기상청 단기예보 필드정의 — 재계획(F10) 트리거용 예보 요소 코드
6) 데이터 탐색 사이트 목록 — 추가로 뒤져볼 만한 공공데이터/오픈데이터 포털 목록과 특징

필드 표의 '데이터 타입'은 원문 가이드 기준이며, DB 설계서 반영 시 SourceInfo/ExternalRef 등 임베더블 필드로 매핑해 사용하면 됩니다(예: provider/external_id ↔ 아래 각 데이터셋의 고유 식별자).

### 13.1 국립공원 · 탐방로 · 등산로 공공데이터셋

`national_park_course` 테이블(difficulty, distanceKm, durationMin, slopeType, restrictions) 매핑 후보다.

**[1] 국립공원공단_안내표지판** 출처: data.go.kr(15136190), 파일형태: CSV(19,197행), 갱신: 수시

| 필드명(국문) | 데이터 타입(추정) | 설명 | DB 매핑 후보 |
| --- | --- | --- | --- |
| 표지판 명칭 | text | 안내표지판 명칭 | national_park_course.courseName 보조 / local_poi.name 매칭 참고 |
| 국립공원명 | text(코드성) | 내장산/덕유산 등 | ParkName enum 매핑 |
| 설치 위치(위도) | double | 위도 | GeoPoint.lat |
| 설치 위치(경도) | double | 경도 | GeoPoint.lng |
| 설치 유형 | text | 방향안내/거리표시/경고문/자연해설 | PlaceCategory 힌트, restrictions 텍스트 보조 |
| 크기/재질/설치연도/사용여부 | text/int/bool | 시설 메타정보 | 미매핑(참고용) |

**[2] 국립공원공단_재난위험지구** 출처: data.go.kr(15135281), 파일형태: CSV(289행), 갱신: 수시

| 필드명(국문) | 데이터 타입(추정) | 설명 | DB 매핑 후보 |
| --- | --- | --- | --- |
| 위험지구 명칭 | text | 위험지구명 | national_park_course.restrictions 텍스트 구성 요소 |
| 국립공원명 | text | 소속 공원 | ParkName |
| 위험 유형 | text | 산사태/낙석/침수/붕괴 등 | restrictions |
| 위험등급 | text | 등급 | restrictions |
| 위치좌표(위도·경도) | double, double | 지점 좌표 | GeoPoint(경고 표시용, JourneyEngine 회피판단 보조) |
| 고도/면적/지정사유/관리주체/점검주기 | double/text | 부가정보 | 미매핑(참고용) |

**[3] 국립공원공단_자동우량경보시설 우량국 위치 정보** 출처: data.go.kr(15124545), 파일형태: CSV/실시간 연동(85행), 갱신: 수시

| 필드명(국문) | 데이터 타입(추정) | 설명 | DB 매핑 후보 |
| --- | --- | --- | --- |
| 관측 지점명 | text | AWS 관측소명 | WeatherClient 보조(공원 내부 실측) |
| 위치 좌표(위도·경도) | double, double | 관측소 좌표 | GeoPoint |
| 해발고도 | double | 고도(m) | - |
| 기온/풍속/풍향/강수량/습도/적설량/기압 | double(각각) | 10분~1시간 단위 실측값 | 재계획(F10) 트리거 보조 지표(기상청 예보 대비 실측 검증) |

**[4] 한국등산트레킹지원센터_9정맥코스정보 서비스** 출처: data.go.kr(15098013), API 유형: REST(JSON+XML), 자동변환 오픈API

| 필드명(국문) | 필드명(영문, 추정) | 설명 | DB 매핑 후보 |
| --- | --- | --- | --- |
| 경로식별자 | routeId | 코스 구간 식별자 | ExternalRef.externalId |
| 숲길식별자 | trailId | 숲길(트레일) 식별자 | ExternalRef.externalId |
| 숲길명 | trailName | 코스명 | NationalParkCourse.courseName |
| 위도/경도 | lat/lng | 각 지점 좌표(라인 스트링 형태로 다수 포인트) | GeoPoint — 상세 트랙(폴리라인)은 별도 테이블/JSON 필요, 현 설계서는 대표 1점만 저장 |
| 해발고도 | elevation | 지점별 고도 | - |
| 원천노면유형명/코드 | surfaceType/Code | 노면 재질(흙길/데크 등) | facilities 텍스트 참고 |
| 기준일시 | baseDate | 데이터 기준 시점 | updatedAt |

**[5] 산림청_산림공간정보_등산로정보_GW** 출처: data.go.kr(파일 다운로드/등산로 shp·구간 정보), 제공: 산림청

| 필드명(국문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| 등산로명/코스명 | 등산로 명칭 | NationalParkCourse.courseName 보조(국립공원 외곽 연계 코스 참고) |
| 거리(km)/소요시간(분) | 코스 길이, 예상 소요시간 | distanceKm, durationMin — 값 검증용 교차 참조 |
| 난이도/경사 | 구간 난이도 정보 | difficulty, slopeType 교차 검증 |
| 좌표(경로선, 다수 포인트) | 등산로 파일(지도) 다운로드로 상세 경로 확인 가능 | 지도 표시용 폴리라인(설계서 범위 밖, 필요시 확장) |

**[6] 서울둘레길 코스정보(포맷 참고용, 서울시 사례)** 출처: data.seoul.go.kr(OA-22438), 지자체 둘레길 데이터의 표준적 필드 구성 참고용

| 필드명(국문) | 설명 |
| --- | --- |
| 코스명/구간명 | 둘레길 코스, 세부 구간명 |
| 거리(km)/소요시간 | 구간별 거리·예상 소요시간 |
| 난이도 | 쉬움/보통/어려움 등급 |
| 세부 코스 설명/경유지 | 코스 스토리텔링용 텍스트 |

### 13.2 한국관광공사 TourAPI 4.0(KorService2) 필드정의

`local_poi` / `theme_card` 콘텐츠 적재용이다. 공식 가이드(TourAPI_Guide.zip, data.go.kr) 기준 대표 필드를 정리했다.

**콘텐츠 유형(contentTypeId) 코드표**

| 코드 | 콘텐츠 유형 | local_poi.category / place_category 매핑 후보 |
| --- | --- | --- |
| 12 | 관광지(Tour spot) | 관광(SIGHTSEEING) |
| 14 | 문화시설(Culture facility) | 관광(SIGHTSEEING) 또는 체험(EXPERIENCE) |
| 15 | 축제/공연/행사(Festival, Performance, Event) | 체험(EXPERIENCE) — 기간 한정 콘텐츠, mini_timeline/축제 배지용 |
| 25 | 여행코스(Travel course) | ThemeCardCourse 폴백 콘텐츠 참고 |
| 28 | 레포츠(Leports) | 체험(EXPERIENCE) |
| 32 | 숙박(Stay) | 숙박(LODGING) |
| 38 | 쇼핑(Shopping) | 상권(COMMERCIAL) |
| 39 | 음식점(Food) | 식음(FOOD) |

**주요 API 엔드포인트**

| 엔드포인트 | 기능 |
| --- | --- |
| areaCode2 | 지역코드 조회(시/도 → 시군구) — 전북/정읍시/무주군 코드 확인에 사용 |
| categoryCode2 | 서비스 분류코드(대/중/소분류) 조회 |
| areaBasedList2 | 지역(시/도+시군구) 기반 관광정보 목록 조회 — 정읍시·무주군 전체 수집 시 기본 API |
| locationBasedList2 | 좌표 기반 반경 검색(위치기반) — LocalPoiQueryRepository.findInBoundingBox와 유사한 개념 |
| searchKeyword2 | 키워드 검색 조회 |
| searchFestival2 | 기간 내 행사/축제 정보 조회 — eventStartDate/eventEndDate 파라미터 |
| searchStay2 | 숙박 정보 조회(굿스테이 인증 여부 포함) |
| detailCommon2 | 상세 공통정보(주소/좌표/개요/대표이미지 등) |
| detailIntro2 | 상세 소개정보(운영시간/휴무일/주차/반려동물 동반 가능 여부 등, contentTypeId별 상이) |
| detailInfo2 | 반복정보(품목/이용요금 등 다건 정보) |
| detailImage2 | 이미지 정보(원본/썸네일 URL 목록) |

**대표 응답 필드(공통정보 detailCommon2 기준)**

| 필드명(영문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| contentid | 콘텐츠 고유 ID | ExternalRef.externalId (provider='TOURAPI') |
| contenttypeid | 콘텐츠 유형 코드(위 표 참조) | PoiCategory/PlaceCategory 매핑 기준 |
| title | 명칭 | local_poi.name / national_park_course.courseName |
| addr1 / addr2 | 주소(기본/상세) | local_poi.address |
| zipcode | 우편번호 | 미매핑 |
| mapx / mapy | GPS 좌표(경도/위도, WGS84) | GeoPoint.lng / GeoPoint.lat |
| areacode / sigungucode | 지역코드/시군구코드 | RegionName 매핑(37=전북, 정읍/무주 시군구코드) |
| cat1 / cat2 / cat3 | 대/중/소 분류코드 | PoiCategory 매핑 참고 |
| tel / telname | 전화번호/전화번호명 | local_poi에는 전화번호 컬럼 없음 — 필요시 확장 |
| firstimage / firstimage2 | 대표이미지(원본/썸네일) URL | sourceUrl 또는 별도 이미지 필드(설계서 범위밖, 확장 필요) |
| overview | 상세 설명(개요) | local_poi에는 설명 컬럼 없음 — 필요시 확장 또는 tags에 요약 반영 |
| homepage | 홈페이지 URL(a 태그 포함 HTML) | sourceUrl 후보(정제 필요) |
| cpyrhtDivCd | 저작권 유형(공공누리 코드 등) | 2차 활용 시 라이선스 확인용 |

**소개정보(detailIntro2) 대표 필드 — 숙박(32)/음식점(39) 예시**

| 필드명(영문) | 적용 유형 | 설명 | DB 매핑 후보 |
| --- | --- | --- | --- |
| checkintime / checkouttime | 숙박(32) | 체크인/체크아웃 시각 | local_poi.businessHours 텍스트 구성 |
| roomcount | 숙박(32) | 객실 수 | 미매핑(참고) |
| parkinglodging | 숙박(32) | 주차 가능 여부 | GroupMeta.parkingAvailable 산정 참고(단체 숙박 시) |
| reservationurl | 숙박(32) | 예약 페이지 URL | sourceUrl |
| firstmenu / treatmenu | 음식점(39) | 대표메뉴/취급메뉴 | local_poi.tags 구성 요소 |
| opentimefood | 음식점(39) | 영업시간 | businessHours |
| packing | 음식점(39) | 포장 가능 여부 | 미매핑(참고) |
| chkpetculture / chkbabycarriage | 공통 | 반려동물 동반/유모차 대여 가능 여부 | suitableFor(동반유형) 태그 구성 |
| parking | 관광지(12) | 주차시설 여부 | 미매핑(참고) |
| expguide / expagerange | 관광지(12) | 체험 안내/체험 가능 연령 | suitableFor 보강 |

### 13.3 소상공인시장진흥공단 상가(상권)정보 필드정의

조회 방식은 지정상권조회, 반경내 상권조회(반경상권), 사각형내 상권조회, 행정구역 단위 상권조회가 있다. 정읍시·무주군 행정동코드로 일괄 수집한 뒤 소분류 코드로 FOOD/COMMERCIAL 등 `PoiCategory`에 매핑하는 방식을 권장한다.

| 필드명(국문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| 상가업소번호 | 업소 고유 식별번호 | ExternalRef.externalId (provider='SBIZ') |
| 상호명 | 업소 상호 | local_poi.name |
| 지점명 | 지점 구분(있는 경우) | name에 병기 또는 미매핑 |
| 상권업종대분류코드/명 | 예: 음식, 소매, 생활서비스 등(대분류 10개) | PoiCategory 매핑 1차 기준 |
| 상권업종중분류코드/명 | 중분류(75개) | PoiCategory 세분 매핑 보조 |
| 상권업종소분류코드/명 | 소분류(247개, 2024 개편) | 가장 세분화된 업종 — 한식/카페/펜션 등 구체 매핑 |
| 표준산업분류코드/명 | 통계청 표준산업분류(10차) 연계 | 참고용(상권업종분류와 상이할 수 있음) |
| 시도코드/명 | 예: 전북특별자치도 | RegionName 상위 필터 |
| 시군구코드/명 | 예: 정읍시/무주군 | RegionName 필터 기준 |
| 행정동코드/명 | 행정동 단위 | 지역 필터 세분화 |
| 법정동코드/명 | 법정동 단위 | 지역 필터 세분화 |
| PNU코드 | 필지 고유번호(19자리) | 미매핑(참고) |
| 대지구분코드/명 | 대지/산 구분 | 미매핑 |
| 지번본번지/지번부번지 | 지번 주소 구성요소 | address 조합 구성요소 |
| 지번주소 | 지번 기준 전체 주소 | local_poi.address 후보 |
| 도로명코드/도로명 | 도로명 주소 구성요소 | address 조합 구성요소 |
| 건물본번지/건물부번지 | 건물번지 구성요소 | address 조합 구성요소 |
| 건물관리번호/건물명 | 건물 식별정보 | address 보조 |
| 도로명주소 | 도로명 기준 전체 주소 | local_poi.address (권장: 도로명주소 우선 사용) |
| 구우편번호/신우편번호 | 우편번호(구/신) | 미매핑 |
| 동정보/층정보/호정보 | 상세 위치(동/층/호) | address 보조 또는 미매핑 |
| 경도 | X좌표(WGS84) | GeoPoint.lng |
| 위도 | Y좌표(WGS84) | GeoPoint.lat |

### 13.4 정읍시 · 무주군 · 전북특별자치도 지역 공공데이터

Plan A(공식) 미확보 시 Plan B 대체 데이터이며 `local_poi`(숙박/식음) F06 보강용이다.

**[1] 전북특별자치도 정읍시_관광숙박업** 출처: data.go.kr(15098212), 파일형태: XML/JSON(오픈API 자동변환), 10건(2025.3 기준), 갱신: 연 1회

| 필드명(국문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| 종류 | 관광숙박시설(고정값) | PlaceCategory=LODGING |
| 구분 | 호스텔업/소형호텔업/관광펜션업/한옥체험업 | local_poi.tags |
| 상호명 | 숙박업소명 | local_poi.name |
| 소재지 | 위치(주소) | local_poi.address — 좌표는 별도 지오코딩 필요 |
| 객실수 | 보유 객실 수 | local_poi.tags 또는 businessHours 근처 텍스트 |
| 연락처 | 전화번호(일부 비공개) | 미매핑(참고) |
| 휴업구분 | 휴업 여부 | 참고용 |

**[2] 전북특별자치도_한옥체험업 현황** 출처: data.go.kr(15055600), 파일형태: CSV(247행, 도 전체), 갱신: 수시. 정읍·무주만 필터링해야 한다.

| 필드명(국문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| 업소명 | 한옥체험업소명 | local_poi.name |
| 주소 | 소재지 | local_poi.address |
| 대표자 | 대표자명 | 미매핑 |
| 웹사이트(일부) | 예약/안내 페이지 | sourceUrl |

**[3] 전북특별자치도 전주시_음식점 정보(포맷 참고용)** 출처: data.go.kr(15097768), 파일형태: XLSX(396,373행, 전주시 한정). 정읍·무주 자체 데이터를 요청하면 동일 포맷을 기대할 수 있다.

| 필드명(국문) | 설명 | DB 매핑 후보 |
| --- | --- | --- |
| 언어구분 | 한/영/일/중 다국어 데이터 구분 | 참고용 |
| 업소명 | 음식점명 | local_poi.name |
| 업소위치 | 위치 설명 | local_poi.address 보조 |
| 전화번호 | 연락처 | 미매핑 |
| 지번주소 / 도로명주소 | 주소 2종 | local_poi.address |

**[4] 완주군_모범음식점 등 인근 시군 유사 데이터** 출처: data.go.kr(15086769 등). 지자체별로 모범음식점 형태 데이터가 흔하므로 정읍시·무주군청에 동일 데이터를 직접 요청(Plan A)할 때 참고 포맷으로 쓴다.

| 필드명(국문) | 설명 |
| --- | --- |
| 상호 | 업소 상호명 |
| 주소 | 소재지 |
| 전화번호 | 연락처 |
| 주된 음식 | 대표 메뉴 |

> 정읍·무주 좌표 확보 팁: 위 데이터 대부분은 주소만 제공하고 위경도가 없다. NCP Geocoding 또는 카카오 로컬 API로 일괄 지오코딩한 뒤 `CoordinateValidator`(정읍·무주 범위 체크)로 검증해야 한다.

### 13.5 기상청 단기예보 조회서비스 필드정의

`WeatherClient`(`KmaWeatherClient`) 구현 시 요청·응답 파라미터다.

**요청 파라미터(공통)**

| 파라미터명(국문) | 파라미터명(영문) | 설명 |
| --- | --- | --- |
| 서비스키 | ServiceKey | 공공데이터포털 발급 인증키 |
| 페이지번호 | pageNo | 페이지 번호(기본 1) |
| 한 페이지 결과수 | numOfRows | 예: 1000(격자 1지점의 전체 예보요소를 한 번에 받기 위함) |
| 응답자료형식 | dataType | XML(기본) 또는 JSON |
| 발표일자 | base_date | 예보 발표 일자(YYYYMMDD) |
| 발표시각 | base_time | 예보 발표 시각(정시 단위, 예: 0600) |
| 예보지점 X좌표 | nx | 기상청 격자 X좌표(위경도 아님 — 별도 변환표 필요) |
| 예보지점 Y좌표 | ny | 기상청 격자 Y좌표 |

**주요 예보요소 코드(category) — 초단기실황/단기예보 공통 발췌**

| 코드 | 요소명 | 단위 | 재계획(F10) 활용 |
| --- | --- | --- | --- |
| PTY | 강수형태(없음/비/비눈/눈/소나기 등) | 코드값 | '비가 오기 시작' 트리거 — 야외 일정 축소 판단 |
| RN1 / PCP | 1시간 강수량 | mm | 강수 강도 기반 우선순위 조정 |
| SKY | 하늘상태(맑음/구름많음/흐림) | 코드값 | 야외활동 쾌적도 참고 |
| TMP / T1H | 기온(단기예보/초단기실황) | ℃ | 혹서·혹한 시 체류시간 조정 참고 |
| REH | 습도 | % | 체감 쾌적도 참고 |
| WSD | 풍속 | m/s | 강풍 경보 시 야외 코스 회피 판단 |
| POP | 강수확률 | % | 출발 전 사전 안내(BUILD 단계) 및 우산 지참 안내 |
| VEC | 풍향 | deg | 참고용 |

### 13.6 추가로 탐색할 공공데이터 · 오픈데이터 포털 목록

국립공원·정읍·무주 관련 데이터를 더 찾을 때 확인할 사이트다.

| 사이트명 | URL | 특징 | 이 프로젝트에서의 활용 포인트 |
| --- | --- | --- | --- |
| 공공데이터포털 | data.go.kr | 정부/지자체/공공기관 오픈API·파일데이터 통합 포털. 본 워크북 데이터 대부분의 원천 | TourAPI, 상가업소정보, 기상청, 국립공원공단 데이터 모두 여기서 검색·인증키 발급 |
| 관광데이터랩(한국관광공사) | datalab.visitkorea.or.kr | TourAPI 원천 데이터 + 관광 통계(내비게이션 검색량, 카드소비 등) 시각화·다운로드 | 정읍·무주 방문자 수·소비 트렌드 등 파일럿 검증(F15) 참고 지표 |
| 전북특별자치도 공공데이터포털(전북데이터광장 등) | 전북 도청 및 각 시군 데이터개방 페이지(정읍시청·무주군청 누리집 내 정보공개) | data.go.kr에 없는 최신·세부 지역 데이터가 시군 자체 페이지에만 있는 경우가 많음 | 정읍시·무주군에 '탐방알리미 캡스톤' 명목으로 관광과에 데이터 직접 요청(Plan A) 시 출발점 |
| 국가공간정보포털 | nsdi.go.kr | 국토교통부 공간정보(수치지형도, 용도지역·지구, 경계 등) 개방 | 정읍·무주 행정경계 폴리곤, 국립공원 경계(용도지구) 등 공간 검증용 |
| 문화데이터광장(한국문화정보원) | culture.go.kr | 공연·전시·축제, 문화시설 데이터 개방(문화포털 API) | 체험(EXPERIENCE) 카테고리 및 ThemeCard 축제 시즌 콘텐츠 보강 |
| 고캠핑(GoCamping) | gocamping.or.kr (data.go.kr 연계 API) | 전국 야영장 인증정보·부대시설·예약연동 데이터 | 덕유산 구천동 일대 캠핑장 — 숙박(LODGING) 대체 콘텐츠 |
| 안전Data.go.kr / 생활안전지도(safemap.go.kr) | safemap.go.kr | 행안부 재난안전 공간정보(산행안전지도 WMS 등) | 재계획(F10) 시 위험구간 표시, restrictions 필드 보강 |
| 국립공원공단 정보공개/알림마당 | knps.or.kr | 공단 자체 공지사항·통제구간·탐방로 등급제 상세자료(PDF/HWP 형태가 많음, API 미제공 항목 다수) | data.go.kr에 없는 '탐방로 등급(매우쉬움~매우어려움)' 원자료 — 공식 협조 요청(Plan A) 시 1차 접촉 창구 |
| 국립공원 탐방알리미 앱/웹 | 국립공원공단 운영 앱(별도 공개 API 없음) | 본 프로젝트가 보완하려는 기존 서비스 그 자체 — 화면 벤치마킹용 | UX 벤치마킹 및 어떤 정보가 이미 제공되는지 기준선 확인 |
| 소상공인 상권정보시스템 | sg.sbiz.or.kr | 상가업소정보 API의 원 서비스 — 웹 UI로 상권 시각화 확인 가능 | 정읍·무주 상권 데이터 사전 확인(다운로드 전 미리보기) |
| 통계청 KOSIS 국가통계포털 | kosis.kr | 인구·관광객 수 등 지역 통계 | 페르소나(6장) 산정 근거, 파일럿 대상 지역 배경 통계 |
| Kaggle / AI Hub(과학기술정보통신부) | kaggle.com, aihub.or.kr | 관광/자연어(한국어 대화, 여행 리뷰 등) 학습·평가용 데이터셋 | Step A 조건추출용 한국어 LLM 파인튜닝·프롬프트 검증 데이터가 필요할 경우 참고(요구사항서는 파인튜닝 비요구 항목이므로 참고용) |

---

## 14. 내부 API와 외부 API 종합 `[보강]`

이 장은 원문에 없는 종합 정리다. 2~11장의 내부 API 설계, 12장의 외부 API 후보, 13장의 공공데이터 필드 조사를 서로 이어 붙였다. 사실은 모두 위 장의 원문에서 가져왔고, 해석이 들어간 곳은 문장에 표시했다.

### 14.1 Journey 생성 요청이 지나가는 외부 연동

JRN-01(Journey 자동 생성) 한 번의 요청이 내부 단계와 외부 연동을 거치는 순서다. 단계 정의는 7장, 외부 후보는 12장이다.

| 순서 | 단계 | 처리 주체 | 외부 연동 | 후보 | 관련 API-ID |
| --- | --- | --- | --- | --- | --- |
| 1 | Step A 조건 추출 | 로컬 LLM(자유 텍스트가 있을 때만) | Ollama | EXAONE-3.5-7.8B-Instruct(확정, 개발역할분배 최신본) | SES-02 |
| 2 | Step B/B-1/B-2 후보 검색 | 백엔드(SQL) | 없음(자체 DB) | - | JRN-01, PLC-01 |
| 3 | Step C 이동시간 계산 | 백엔드 | 지도 경로 API | 네이버 Directions 5, 카카오모빌리티 길찾기, 대중교통은 ODsay | JRN-01, EDT-01·02·05·06 |
| 4 | Step D Journey Engine | 백엔드(규칙) | 없음 | - | JRN-01 |
| 5 | Step E 추천 사유(후속 비동기) | 로컬 LLM | Ollama | 위와 동일 | JRN-01, EDT-02, EDT-06 |
| 6 | 진행 화면의 날씨(선택) | 백엔드 | 기상청 단기예보 | 기상청 단기예보 조회서비스 | JRN-06 |
| 7 | 장소 데이터 적재(관리자) | 백엔드(importer) | 공공데이터 API·파일, 지오코딩 | TourAPI, 상가업소정보 등과 네이버 Geocoding·카카오 로컬 | ADM-01 |

### 14.2 클래스 포트별 외부 API 후보

설계서(클래스 설계서)의 포트마다 12장의 후보를 맞춰 본 표다. 무료 한도는 12장의 수치이며 계약 전에 공식 페이지에서 다시 확인해야 한다.

| 포트·기능 | 쓰이는 내부 API | 1순위 후보 | 대체·보조 후보 | 확인할 제약 |
| --- | --- | --- | --- | --- |
| `RouteClient`(자차) | JRN-01, EDT-01·02·05·06 | 네이버 Directions 5(월 60,000건 무료), 다구간은 Directions 15(월 3,000건) | 카카오모빌리티 길찾기(일 10,000건 무료, 초과 건당 8원, 자동차 길찾기 사용권한 심사) | 지도 API 선택 미확정(AT-03). 카카오는 길찾기 결과의 DB 저장을 불허한다는 안내가 있고 네이버는 약관 미확인. 이동시간·폴리라인 저장 가능 범위가 여기에 달렸다 |
| `RouteClient`(대중교통) | 같음 | ODsay(체험 1,000건/일, 최초 6개월) | 카카오맵 딥링크(경로 REST API 없음, 앱 열기용) | 체험 종료 뒤 유료 월정액. 정읍·무주는 도시철도가 없어 버스 중심 |
| `GeocodeClient` | SES-01 출발지 좌표, ADM-01 적재 | 네이버 Geocoding(월 300만 건) | 카카오 로컬(로컬 10만 건/일) | 장소 검색·지오코딩 결과의 DB 저장 가능 여부는 약관 확인 필요 |
| 프론트 지도 표시 | JRN-02 `mapRoute`, PLC-02 | 네이버 Dynamic Map(월 600만 건, 모바일 SDK는 사실상 무제한) | 카카오맵 SDK(일 30만 건) | 지도 API 선택에 따라 B-5 구현이 달라진다 |
| `WeatherClient` | JRN-06(선택), EDT-05(간접) | 기상청 단기예보(개발 10,000건/일) | 기상청 중기예보, 국립공원공단 자동우량경보시설 실측 | 재계획 트리거로 쓸지 미정(AT-07). 기상청은 위경도가 아니라 격자 좌표(nx, ny)를 쓴다 |
| `LlmClient` | SES-02, EDT-05(Step A′), STY-01, 후속 Step E | Ollama + EXAONE-3.5-7.8B-Instruct | 후보였던 Qwen2.5-7B, Llama-3.1-8B. 비교용 Claude, OpenAI, CLOVA Studio | 서버 GPU 사양과 EXAONE 라이선스(비상업 조건) 확인이 개발역할분배 최신본과 주간 계획표에 남아 있다 |
| `PlaceSourceClient` 구현체 | ADM-01 | 공단 파일(Plan A), TourAPI, 상가업소정보 | 정읍시 관광숙박업, 한옥체험업, 고캠핑, 문화포털 | 공단 자료 수령 여부에 따라 Plan A·B 결정 |
| 안전 정보(`restrictions` 보강) | (전용 API 없음) | 국립공원공단 재난위험지구(CSV 289건) | 행안부 산행안전지도(WMS) | 재계획(F10) 우회 판단 보조 용도. 내부 API에 연결되어 있지 않다 |

### 14.3 공공데이터 → 테이블 컬럼 매핑 요약

13장의 필드 조사 표에서 핵심 매핑만 모았다. 컬럼명은 DB 스키마 v5 기준이다.

| 대상 테이블.컬럼 | 원천 데이터셋(필드) | 비고 |
| --- | --- | --- |
| `national_park_course.course_name` | 9정맥코스정보(숲길명), 안내표지판(표지판 명칭, 보조), 산림청 등산로(등산로명, 보조) | 국립공원 탐방로 자체는 공단 자료(Plan A) 확보가 우선 |
| `national_park_course.difficulty` / `distance_km` / `duration_min` / `slope_type` | 산림청 등산로(난이도/경사, 거리/소요시간) | 교차 검증용 |
| `national_park_course.restrictions` | 재난위험지구(명칭·위험유형·위험등급), 안내표지판(설치 유형) | 재난위험지구 289건 |
| `national_park_course.lat` / `lng` | 재난위험지구 좌표, 9정맥코스 좌표 | 상세 트랙(폴리라인)은 현 설계서 범위 밖. 대표 1점만 저장 |
| `local_poi.name` | TourAPI(title), 상가업소정보(상호명), 지역 데이터(상호명·업소명) |  |
| `local_poi.category` | TourAPI(contentTypeId 12/14/15/28/32/38/39), 상가업소정보(업종 대·중·소분류) | TourAPI 코드표와 상가정보 소분류(247개)를 PoiCategory로 변환 |
| `local_poi.address` | TourAPI(addr1/addr2), 상가업소정보(도로명주소 우선), 지역 데이터(소재지·주소) | 주소만 있는 데이터는 지오코딩 필요 |
| `local_poi.lat` / `lng` | TourAPI(mapy/mapx), 상가업소정보(위도/경도) | 지역 데이터는 좌표가 없어 지오코딩 후 `CoordinateValidator`로 검증 |
| `local_poi.business_hours` | TourAPI(checkintime·opentimefood 등) |  |
| `local_poi.tags` / `suitable_for` | TourAPI(firstmenu, chkpetculture, chkbabycarriage, expguide), 열린관광지·반려동반 데이터 | 동반유형 어휘 통일 필요(AT-05) |
| `local_poi.provider` / `external_id` | TourAPI(contentid, provider='TOURAPI'), 상가업소정보(상가업소번호, provider='SBIZ') | `SBIZ`는 필드 조사가 제안한 값이고 테이블명세서의 provider 예시(TOURAPI, DATA_GO_KR, TEAM_SHEET, MANUAL)에는 없다. 값 체계를 정해야 한다 |
| `local_poi.source_url` | TourAPI(homepage, reservationurl), 한옥체험업(웹사이트) | 필드 조사는 예약 URL도 `source_url`로 매핑했다. 출처 표기용 컬럼과 의미가 다르다(14.4 참조) |

### 14.4 필드 조사(9/24)와 최신 DB 스키마 v5의 차이

필드 조사는 DB 테이블명세서 v3를 기준으로 했다. 이후 스키마가 v4, v5로 바뀌어 조사 결과의 일부 지적이 달라졌다.

| 항목 | 필드 조사의 지적 | 현재 상태(DB 스키마 v5, 최근 결정) |
| --- | --- | --- |
| 대표 이미지·소개글 | `local_poi`에 설명 컬럼이 없어 확장이 필요하다고 지적 | v4에서 `image_url`, `description`이 추가되어 해소. 원천 소개를 그대로 쓰고 AI 생성은 금지 |
| 전화번호 | `local_poi`에 전화번호 컬럼이 없음 | 여전히 없음. 필요하면 확장 |
| 예약 링크 | 숙박 `reservationurl`을 `source_url`로 매핑 | `source_url`은 출처 표기용. 숙박 예약 링크는 조회·링크 제공으로 범위가 정해졌고 링크용 컬럼 여부는 미결정. 개발역할분배 최신본은 네이버 검색 API 링크 제공을 ④에 배정 |
| 주차 | `parkinglodging`은 `GroupMeta.parkingAvailable` 산정 참고, `parking`은 미매핑 | 단체 기능 제거 결정으로 `GroupMeta` 근거가 사라짐. 주차 구현 여부는 담당측 전달 데이터를 보고 결정(결정 대기) |
| 경로 폴리라인 | 상세 트랙은 별도 테이블이 필요하며 설계서 범위 밖 | 폴리라인 미저장, 좌표 직선 동선과 `estimated` 점선으로 확정(AT-03, 약관 확인 뒤 재검토) |
| 좌표 확보 | 주소만 있는 데이터는 지오코딩 후 범위 검증 | 적재 시점에 좌표를 확보하고 런타임에는 DB 값만 복사하는 원칙으로 확정 |

### 14.5 [참고] 후속 장에서 쓰는 잔존 위치 집계

15장의 점검 근거로, 시트 본문(헤더 행 이후)에서 예산·단체·숙박 관련 문구가 들어 있는 행 수를 시트별로 센 표다.

| 시트 | 예산 | 단체 | 숙박 |
| --- | --- | --- | --- |
| 01_공통규약 | 0 | 0 | 0 |
| 02_API명세 | 2 | 5 | 1 |
| 03_DTO명세 | 3 | 2 | 1 |
| 04_코드값(Enum) | 0 | 2 | 3 |
| 05_에러코드 | 0 | 0 | 0 |
| 06_RAG·LLM호출맵 | 1 | 1 | 0 |
| 07_화면-API매핑 | 1 | 2 | 2 |
| 08_F-ID커버리지 | 0 | 0 | 0 |
| 09_이벤트카탈로그 | 0 | 0 | 0 |
| 10_미결정(TBD) | 0 | 1 | 0 |
| 합계 | 7 | 13 | 7 |

---

## 15. 최신 결정 반영 점검 `[보강]`

이 API 설계서의 원문은 2026-09-27 기준이다. 그 뒤에 정해진 팀 결정과 최신 개발역할분배 문서(2026-09-30)를 비교해, 설계서에서 고쳐야 할 곳을 표로 모았다. 원문은 2~11장에 그대로 두었고 이 표는 수정 후보 목록이다.

| # | 최신 결정·사실 | API 설계서 현재 내용 | 영향 받는 곳 | 조치 제안 |
| --- | --- | --- | --- | --- |
| 1 | 예산 입력과 관련 기능 제거(2026-10-03 결정). 개발역할분배 최신본은 "예산을 선택 입력의 필터 칩으로 축소"라고 적어 표현이 다름 | `budget` 필드가 SES-01 요청, Step A 출력 9필드, DTO 명세, 화면 D-3a 매핑에 남아 있음 | SES-01, SES-02, `SessionConditionRequestDto`, `ExtractedConditionDto`, 06 시트 Step A, 07 시트 D-3a | 제거로 확정되면 `budget`을 삭제하고 Step A 출력을 8필드로 줄인다. 필터 칩으로 유지하면 필드는 남기고 문서 표현을 바로잡는다. 팀이 먼저 결정해야 한다 |
| 2 | 단체(단체식사·단체버스 주차·집결·버스 진입) 기능 제거 결정. 개발역할분배 최신본은 "후순위·보류"로 표기 | `groupMeta`, `GROUP_BUS`, D-3c, 재계획 칩 KEEP_GROUP_BUS·SWITCH_INDIVIDUAL이 남아 있음 | SES-01, `GroupMetaRequestDto`, 04 시트 `TransportType.GROUP_BUS`, `ReplanReason`, EDT-05, 07 시트 D-3c·M-3, AT-08 | `groupMeta` 요청 필드와 단체 칩을 삭제하고 `TransportType`에서 `GROUP_BUS`를 뺄지 결정한다. DB의 `transport` CHECK 값과 `group_meta` 테이블도 함께 정리한다 |
| 3 | 숙박은 조회와 예약 링크 제공까지. 링크는 ④가 네이버 검색 API로 제공하고 동선에 맞는 후보를 먼저 보여줌(개발역할분배 최신본, 기업 자문 9/30) | `accommodationNeeded`·`accommodationType` 입력(D-3b)이 남아 있고, 링크를 만드는 API·필드가 없음 | SES-01, 07 시트 D-3b, PLC-01, PLC-02, `LocalPoiResponseDto`, `PlaceDetailResponseDto` | 숙박 입력 스텝 삭제 여부를 정한다. 예약·검색 링크 필드를 `PLC-01`, `PLC-02` 응답에 넣을지 정하고 외부 API 목록(12장)에 네이버 검색 API를 추가한다 |
| 4 | 과거여행 반영은 평점을 추천 가중치로 쓰는 방식(기업 자문). ③이 평점·행동 로그를 집계해 ②에 값을 제공 | AT-12가 "제외 vs 하향, 기준 점수 미정"으로 남아 있음 | AT-12, JRN-01, STY-04, 06 시트 Step B | 방향은 가중치 반영으로 정해졌으므로 AT-12의 현재 가정을 갱신하고 집계값을 전달하는 내부 인터페이스를 정한다 |
| 5 | 지도 API 선택을 10/9까지 하고 기업 계정·결과 저장 약관을 확인(개발역할분배 최신본). 2026-10-05 현재 미확정 | AT-03이 "6~7주차 전 확정"으로 적혀 있음 | AT-03, 01 시트 지도 행, 06 시트 Step C, 12장 | 확정일을 10/9로 고치고, 선택 뒤 이동시간 저장 방식과 폴리라인 저장 여부를 정한다 |
| 6 | 로그인 기능 추가(기업 자문 9/30). 사용자 key 기반, 방식은 JWT 등 ②가 제안 | 게스트 생성 API(USR-01)만 있고 로그인·회원가입 API가 없음. 식별은 path의 `userId`(AT-16 미결정). 05 시트의 401·403은 제안 상태 | USR 계열, 01 시트 식별·인증, 05 시트 UNAUTHORIZED·FORBIDDEN, AT-14, AT-16 | 로그인·회원가입 API와 인증 헤더 규약을 추가하고 401·403을 확정한다. 게스트 유지기간·전환 경로를 정한다 |
| 7 | 로컬 LLM은 EXAONE-3.5-7.8B-Instruct로 확정(조건 추출 테스트 완료, 건당 약 2초) | 01 시트가 "3주차 비교 후 최종 확정"으로 적음 | 01 시트 로컬 LLM 행, 06 시트 Step A | 확정으로 문구를 고친다 |
| 8 | Journey Engine 일부를 ③이 분담(2번이 3번에게 요청해 수락) | 담당 트랙 열이 대부분 `백엔드`이고 엔진 구현 담당 표기가 없음 | 02 시트 담당 트랙, 06 시트 담당 트랙 | API 구조에는 영향이 없다. 담당 열만 갱신한다 |
| 9 | 주차 기능은 담당측 전달 데이터를 보고 구현 여부 결정 | `national_park_course.facilities`가 자유 텍스트이고 주차 구조화 필드가 없음 | PLC-02 `PlaceDetailResponseDto`, 13.2·13.4 필드 조사 | 데이터에 주차 정보가 있으면 응답 필드와 컬럼을 추가하고, 없으면 범위에서 뺀다 |
| 10 | API 개수 표기가 문서마다 다름 | 00 시트와 PDF는 34개, 02 시트 제목과 00 시트 "뼈대" 문장은 32개. 실제 행 수는 34개 | 00 시트, 02 시트 제목 | 32개를 34개로 고친다 |
| 11 | 버전 표기가 문서마다 다름 | 00 시트 제목은 v1.0, 문서 정보는 v1.1, 파일명과 PDF는 v1.2 | 00 시트 | 버전 하나로 통일한다 |
| 12 | 외부 API 목록의 요금·무료 한도는 변동 가능(작성 기준일 2026-09-24) | 12장 수치는 9/24 기준 | 12장 | 계약·키 발급 전에 각 공식 페이지에서 다시 확인한다 |

---

## 16. 부록: 드롭다운 목록 시트 (숨김 시트 `_lists`)

원문 xlsx의 숨김 시트다. 헤더가 없고, 다른 시트의 드롭다운(데이터 유효성) 선택지로 쓰이는 값 목록이다. 열 이름은 값의 내용으로 추정했다.

| 도메인 | HTTP 방식 | 인가 | 처리 방식 | RAG 단계 | 성공 코드 | 담당 트랙 | 구현 단계 | 상태 | DTO 구분 | 필수 여부 | TBD 상태 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| User | GET | 공개 | 조회 | - | 200 | AI | DATA | 확정 | Request | Y | 미결정 |
| Session | POST | 세션(게스트 허용) | 규칙(결정론) | Step A | 201 | 백엔드 | CORE 1 | 검토중 | Response | N | 협의중 |
| Theme | PUT | 세션·본인 소유 | LLM | Step A'(재계획) | 202 | 협업 | CORE 2 | 보류 | Internal |  | 결정 |
| Journey | PATCH | 관리자 | 혼합(규칙+LLM) | Step B | 204 |  | JOURNEY |  |  |  |  |
| JourneyEdit | DELETE |  |  | Step B-1 |  |  | MANAGE |  |  |  |  |
| Place |  |  |  | Step B-2 |  |  | RECORD |  |  |  |  |
| Photo |  |  |  | Step C |  |  |  |  |  |  |  |
| Story |  |  |  | Step D |  |  |  |  |  |  |  |
| Event |  |  |  | Step E |  |  |  |  |  |  |  |
| Admin |  |  |  | Step B~D |  |  |  |  |  |  |  |
|  |  |  |  | Step B~D,E(비동기) |  |  |  |  |  |  |  |
|  |  |  |  | Step F |  |  |  |  |  |  |  |
|  |  |  |  | Step D,E(비동기) |  |  |  |  |  |  |  |
