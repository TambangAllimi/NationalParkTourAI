# 데이터베이스 설계 문서

## 1. 기준 자료와 범위

이 문서는 테이블명세서v3.pdf의 14개 테이블과 모든 필드 행을 표로 옮기고, DB설계문서v2.pdf의 테이블별 설계 의도와 RAG 관점 설명을 결합한 것이다. 키·인덱스·트리거는 `db_schema_v5.sql`로 확인했고 ERD는 `ERD설계도.png`를 참조했다. 데이터베이스명은 `npjourney`, DBMS는 PostgreSQL이다.

- 필드 표는 명세서의 열 순서(컬럼명, 컬럼 ID, 타입 및 길이, Not null, PK, FK, IDX, 기본값, 제약조건, 유효성 조건)와 값을 그대로 유지한다. 빈 칸은 원본의 빈 칸이다.
- 원본 `IDX` 열에는 실제 인덱스 이름 대신 `one to one`, `many to one` 같은 관계 표기가 들어 있다. 실제 인덱스는 각 테이블의 'SQL 구현' 항목에 따로 적었다.
- 명세서 PDF 셀에서 글자가 잘렸거나 오타인 부분은 원문 그대로 두었다. 해당 내용은 7장에 정리했다.
- 설계 설명서 PDF의 표지 버전은 v1.0이고 본문은 v5 스키마(`db_schema_v5.sql`)까지 반영한다.

## 2. 전체 구조와 설계 원칙

서비스 생애주기 5단계(DISCOVER·BUILD·JOURNEY·MANAGE·RECORD/LEARN)에 맞춰 14개 테이블을 6개 도메인 그룹으로 나눴다.

| 그룹 | 테이블 | 한 줄 역할 |
| --- | --- | --- |
| 사용자/개인화 | `app_user` | 게스트 세션 또는 회원 계정 식별자(공용 앵커) |
| 사용자/개인화 | `user_profile` | 지속적으로 기억하는 개인화 정보(F02) |
| 여행 조건 | `session_condition` | 이번 여행에서만 적용되는 조건(F01) |
| 여행 조건 | `group_meta` | 단체버스 이동 시 하위 입력값(F07 보완) |
| 원천 데이터 | `national_park_course` | 국립공원 탐방코스(F05) |
| 원천 데이터 | `local_poi` | 정읍·무주 지역 콘텐츠(F06) |
| 테마 | `theme_card` | 목적지 미정 사용자용 테마 카드(F03) |
| 테마 | `theme_card_item` | 테마의 순서 있는 일정 구성. 국립공원 코스와 지역 콘텐츠(식음·관광 등)를 함께 담는다(F03) |
| Journey | `journey` | 확정된 여행 일정의 헤더(F04) |
| Journey | `journey_item` | 일정표 각 장소(F04·F07·F08·F09·F10·F11) |
| Journey | `journey_edit_log` | 수정·재계획 변경 이력(F09·F10) |
| 기록/학습 | `photo` | 여행 중 업로드 사진(F13) |
| 기록/학습 | `travel_story` | AI 여행기 + 평점(F14·F15) |
| 기록/학습 | `event_log` | 사용자 행동 이벤트 로그(F15) |

그룹 간 흐름은 사용자/개인화, 여행 조건·테마, 원천 데이터 조회, Journey 확정, 기록/학습 순서다. 설계 전체를 관통하는 두 축은 '지속적으로 기억할 것과 이번 여행에서만 달라지는 것의 분리'와 '모든 장소 데이터에 출처(source)를 필수로 남기는 것(F05·F11)'이다. 이를 풀어 쓴 5가지 설계 원칙은 다음과 같다.

1. **개인화 2분류 원칙 (`user_profile` vs `session_condition`).** 요구사항정리서 2.4절은 정보를 '지속적으로 기억할 것'(체력·여행성향·음식취향·이동수단 등)과 '이번 여행에서만 달라지는 것'(동반자·출발지·날짜·예산·숙박 등)으로 구분한다. 이를 애플리케이션 로직이 아니라 테이블 분리로 강제했다. 재방문 사용자가 `user_profile`을 프리필로 불러오고 `session_condition`만 새로 입력하는 축소 플로우(SDP 6.1.1)가 JOIN 없이 성립한다.
2. **출처 필드(`source`, `source_url`) 필수화 (F05·F11).** `national_park_course`, `local_poi`, `journey_item` 세 테이블이 `source`를 갖는다. F05(공식 탐방정보 우선활용)의 정렬 기준이자 F11(추천 근거 설명)이 LLM 프롬프트에 넘기는 값이다. 원천 두 테이블은 적재 시점부터 NOT NULL로 강제했고, `journey_item.source`는 Journey 확정 시 원천 값을 복사하며 현재 NULL을 허용한다(6장 15번).
3. **LLM은 검색에 관여하지 않는다.** RAG 구현방안의 결론(구조화 검색 기반 경량 RAG)에 따라 DB에는 임베딩·청크 테이블이 없다. LLM 호출은 Step A(조건추출), Step E(추천사유), Step F(여행기) 3곳뿐이고 입출력은 모두 이미 정의된 컬럼(예: `journey_item.recommend_reason`)으로 받는다. 스키마만 봐도 AI가 관여하는 경계가 드러난다.
4. **Journey는 다형 참조로 구현.** 하나의 일정표에 국립공원 코스와 지역 콘텐츠가 섞여 들어간다(B-4 카테고리 배지). 하나의 FK로 묶을 수 없어 `place_type`(park_course/local_poi) + `place_ref_id`로 분기하고 DB FK는 걸지 않았다. PostgreSQL은 하나의 FK 컬럼이 여러 테이블을 가리키는 것을 지원하지 않으므로 검증은 Spring 백엔드가 맡는다.
5. **표시 안정성을 위한 의도적 비정규화.** `journey_item.place_name`, `lat`/`lng`(v3)는 원본 레코드와 중복이지만, 원본이 수정·삭제되어도 확정 Journey의 화면 표시와 사진-장소 거리 매칭이 깨지지 않도록 스냅샷으로 저장했다. 반대로 `user_profile.past_trips`는 `WHERE user_id = :id` 조회로 대체 가능해져 제거했다. v4에서는 스냅샷 원칙을 이동시간에도 적용해 `journey_item.travel_estimated`와 `journey.origin_travel_estimated`·`return_travel_estimated`를 추가했고, 근사치 구간은 B-5 지도에서 점선으로 표시한다.

## 3. 테이블별 명세와 설계 설명

각 테이블은 명세서의 요구사항 ID·설명·세부사항, 설계 설명서의 설계 의도와 RAG 관점, 필드 표(명세서 전체 필드), DDL 기준 SQL 구현 순서로 정리한다.

### 3.1 `app_user`

- **요구사항 ID:** F12
- **테이블 설명:** 게스트 세션 및 회원 계정 통합 식별자 관리

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** 게스트 세션 UUID와 향후 정식 계정 식별자를 모두 담는 최소 테이블이다. F12(로그인 없이도 여행 기록 조회)를 만족하면서 다른 테이블이 `user_id`로 FK를 걸 수 있는 공용 앵커 역할을 한다. 로그인 정책(TBD-008)이 미확정이라 `user_id`를 공용 TEXT로 두었다.

**RAG 관점:** 검색·생성에 직접 관여하지 않는다. Step A가 조건을 추출할 때 이 사용자의 과거 여행이 있는지 판단하는 시작점이며, 회원 전환 시에도 `user_id`가 유지되어 LLM 컨텍스트(재방문 여부)가 끊기지 않는다.

**필드 명세** (필드 수: 3)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | user_id | text | Y | Y |  |  |  | PRIMARY KEY | 게스트: UUID 형식 / 회원: 계정 식별자 형식 |
| 게스트 여부 | is_guest | boolean | Y |  |  |  | TRUE |  | - |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `user_id`만 있다.

### 3.2 `user_profile`

- **요구사항 ID:** F02
- **테이블 설명:** 개인화 프로필(체력·성향·음식·이동선호) 저장

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** `app_user`와 PK=FK인 1:1 테이블이다. `stamina_level`, `mobility_pref`는 값이 고정적이라 CHECK를 걸었고, `travel_style`, `food_pref`, `interests`는 문서마다 표현이 달라 자유 텍스트(콤마 구분 태그)로 두었다(RAG 구현방안 12.4절, 팀 표기 규칙 통일 필요). v5에서 `interests`를 추가했다. Figma R-4 화면의 관심사 섹션과 스키마가 어긋나 있었고(설계 충족도 분석 2026.09.27), 요구사항정리서 2.4절의 '선호활동'과 3.1절(F02)의 '관심사'를 이 컬럼 하나로 통일한다. RAG 구현방안 원안의 `past_trips`는 journey 테이블이 생기면서 `WHERE user_id = :id` 조회로 대체 가능해 제거했다.

**RAG 관점:** Step A 입력을 보강하는 컨텍스트다. Spring 백엔드가 Step A 호출 전에 이 테이블을 조회해 system 메시지에 '이 사용자는 평소 완경사·힐링 위주를 선호함'처럼 주입할 수 있다. `travel_style`, `suitable_for` 계열의 허용 태그를 팀이 먼저 확정해야 프롬프트 주입과 Step B의 SQL 필터가 같은 어휘로 맞물린다.

**필드 명세** (필드 수: 8)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 회원 ID | user_id | text | Y | Y | Y | one to one |  | REFERENCES app_user(user_id) ON DELETE CASCADE | app_user에 존재하는 회원 ID인지 확인 |
| 체력 수준 | stamina_level | text |  |  |  |  |  | CHECK IN ('가볍게','보통','적극적') | 가볍게/보통/적극적 중 하나 |
| 여행 성향 | travel_style | text |  |  |  |  |  | 콤마구분 자유텍스트 | 콤마(,)로 구분된 텍스트, 팀이 정한 허용 태그 목록 준수 권장 |
| 음식 취향 | food_pref | text |  |  |  |  |  |  | 자유 텍스트, 최대 255자 권장 |
| 이동 선호 | mobility_pref | text |  |  |  |  |  | CHECK IN ('자차','대중교통','단체버스') | 자차/대중교통/단체버스 중 하나 |
| 관심사 | interests | text |  |  |  |  |  | v5 추가 | 콤마구분 태그(역사,문화,사진 등). Figma R-4 "관심사" 섹션과 매핑. 요구사항정리서 2.4·F02의 "선호활동"·"관심 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `user_id`. 트리거 `trg_user_profile_updated_at`이 수정 시 `updated_at`을 갱신한다.

### 3.3 `session_condition`

- **요구사항 ID:** F01
- **테이블 설명:** 이번 여행에서만 적용되는 세션 조건 저장

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** F01이 요구하는 9개 항목(목적·날짜·동반자·출발지·가용시간·이동수단·예산·숙박·취향)을 모두 담는다. `theme_id`로 테마 카드 시작 여부를 추적하고 `user_id`는 게스트 최초 진입 시 NULL을 허용한다. v3에서 출발지 좌표를 추가해 Journey Engine이 출발지에서 첫 방문 장소까지의 이동시간을 계산하게 했다. 예산·숙박(`budget`, `accommodation_needed`, `accommodation_type`)은 입력 화면에서 빼는 방안을 검토하다가 요구사항정리서 F01·2.4에 명시되어 있어 유지로 재결정했다(입력 화면은 D-3a·D-3b). v4에서 D-4 보완 입력용 `travel_style`, `rest_level`, `refine_text`를 추가했다. v4부터 D-3 폼 값이 1차 입력원이고, D-4 자유 텍스트(Step A) 결과는 비어 있는 항목만 채우며 폼 값과 다르면 `event_log`(condition_conflict)에만 남긴다(ConditionMergePolicy).

**RAG 관점:** Step A의 출력 그 자체다. Step A 프롬프트가 반환하는 JSON(region, companion, duration_type, transport, max_walk_level, food_pref, travel_style, rest_level, budget)이 이 테이블의 컬럼과 거의 그대로 대응해 Spring이 응답을 파싱해 바로 INSERT할 수 있다. `region`, `transport`, `duration_type`, `max_walk_level`에 CHECK를 건 이유는 Step A가 허용값 밖의 값을 내보내면 INSERT 시점에 걸러내는 환각 방어의 마지막 방어선이 되기 때문이다. 이 테이블의 값은 Step B의 SQL WHERE 절 파라미터로 그대로 바인딩된다. `travel_style`, `rest_level`은 D-4 빠른 답변 칩(예: '휴식은 자주')이 LLM 호출 없이 코드로 매핑되는 경로로도 채워진다. 출발지 좌표는 Step A 출력 JSON에 없으며, 프론트 장소 검색에서 선택한 좌표를 우선 쓰고 없으면 백엔드가 지오코딩으로 채운다(실패 시 NULL).

**필드 명세** (필드 수: 23)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 세션 ID | session_id | text | Y | Y |  |  |  |  | UUID 형식 권장 |
| 회원 ID | user_id | text |  |  | Y | many to one |  | REFERENCES app_user(user_id) ON DELETE SET NULL | app_user에 존재하는 회원 ID인지 확인 (게스트는 NULL 허용) |
| 테마 ID | theme_id | bigint |  |  | Y | many to one |  | REFERENCES theme_card(theme_id) ON DELETE SET NULL | theme_card에 존재하는 테마 ID인지 확인 (NULL 허용) |
| 권역 | region | text |  |  |  |  |  | CHECK IN ('내장산','덕유산') | 내장산/덕유산 중 하나 |
| 목적 | purpose | text |  |  |  |  |  |  | 최소 1자 이상 |
| 동반자 | companion | text |  |  |  |  |  |  | 최소 1자 이상 |
| 음식 취향(세션) | food_pref | text |  |  |  |  |  | v2 추가 | 자유 텍스트 |
| 날짜 | date | date |  |  |  |  |  |  | YYYY-MM-DD 형식, 과거 날짜 불가 권장 |
| 여행 유형 | duration_type | text |  |  |  |  |  | CHECK IN ('당일','1박2일') | 당일/1박2일 중 하나 |
| 출발지 | departure_point | text |  |  |  |  |  |  | 최소 1자 이상 |
| 출발지 위도 | departure_lat | double precision |  |  |  |  |  | v3 추가 | -90 이상 90 이하 실수 (NULL 허용) |
| 출발지 경도 | departure_lng | double precision |  |  |  |  |  | v3 추가 | -180 이상 180 이하 실수 (NULL 허용) |
| 가용시간 시작 | available_time_start | time |  |  |  |  |  |  | HH:MM 형식, available_time_end보다 이전 |
| 가용시간 종료 | available_time_end | time |  |  |  |  |  |  | HH:MM 형식, available_time_start보다 이후 |
| 이동수단 | transport | text |  |  |  |  |  | CHECK IN ('자차','대중교통','단체버스') | 자차/대중교통/단체버스 중 하나 |
| 보행 선호 | max_walk_level | text |  |  |  |  |  | CHECK IN ('쉬움','보통','어려움') | 쉬움/보통/어려움 중 하나 |
| 예산 | budget | integer |  |  |  |  |  |  | 0 이상 정수 |
| 숙박 필요 여부 | accommodation_needed | boolean | Y |  |  |  | FALSE |  | - |
| 숙박 유형 | accommodation_type | text |  |  |  |  |  |  | accommodation_needed=TRUE일 때 필수 입력 권장 |
| 여행 성향(세션) | travel_style | text |  |  |  |  |  | 콤마구분 자유텍스트 | 이번 여행 한정 성향 태그(D-4 칩·Step A). user_profile.travel_style과 같은 어휘, 콤마(,)로 구분 (v4 추가) |
| 휴식 빈도 | rest_level | text |  |  |  |  |  | CHECK IN ('보통','자주') | 보통/자주 중 하나 (D-4 '휴식은 자주') (v4 추가) |
| 보완 입력 원문 | refine_text | text |  |  |  |  |  | v4 추가 | D-4 자유 텍스트 원문(선택), 최대 500자 권장 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `session_id`. 인덱스 `idx_session_condition_user_id`(user_id). `theme_id` FK `fk_session_condition_theme`은 theme_card 생성 후 ALTER TABLE로 추가된다(ON DELETE SET NULL).

### 3.4 `group_meta`

- **요구사항 ID:** F01, F07
- **테이블 설명:** 단체버스 이동 시 하위 입력값 저장

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** `session_condition`과 1:1(PK=FK)이며 단체버스를 선택한 세션에만 행이 생긴다. 대다수 세션에 불필요한 컬럼을 여러 개 추가하는 대신 테이블을 분리했다(화면정의서 D-3c).

**RAG 관점:** Step D(Journey Engine)가 순서 배치·시간 검증을 할 때 집결지·인원 같은 제약을 반영하는 입력이다. LLM(Step A/E/F) 어느 단계에도 노출되지 않는 순수 규칙 기반 계층의 입력이며, 'AI가 건드리지 않는 영역'을 스키마로 표시하는 역할도 한다.

**필드 명세** (필드 수: 6)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 세션 ID | session_id | text | Y | Y | Y | one to one |  | REFERENCES session_condition(session_id) ON DELETE CASCADE | session_condition에 존재하는 세션 ID인지 확인, transport='단체버스'인 세션만 등록 권장 |
| 집결 장소 | gather_point | text |  |  |  |  |  |  | 최소 1자 이상 |
| 주차 가능 여부 | parking_available | boolean |  |  |  |  |  |  | - |
| 예상 인원 | expected_headcount | integer |  |  |  |  |  |  | 1 이상 정수 |
| 단체식사 필요 | needs_group_meal | boolean | Y |  |  |  | FALSE |  | - |
| 단체예약 필요 | needs_reservation | boolean | Y |  |  |  | FALSE |  | - |

**SQL 구현:** PK `session_id`.

### 3.5 `national_park_course`

- **요구사항 ID:** F05
- **테이블 설명:** 국립공원 탐방코스 원본 데이터 관리

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** RAG 구현방안 3.1절 원안을 바탕으로 한다. v3에서 적재 경로(`provider`)와 원천 시스템 식별자(`external_id`)를 추가해 재적재 시 (provider, external_id) 기준 upsert가 가능하다. `park_name`(내장산/덕유산)과 `region`(정읍/무주)을 모두 두어 권역이 늘어나도 스키마 변경 없이 확장할 수 있다. v4에서 화면 표시용 `operating_hours`(B-5 카드), `image_url`(D-1a·B-5), `description`(B-3)을 추가했다. `description`은 원천 데이터의 소개를 그대로 옮기며 AI가 생성하지 않는다. `source`는 NOT NULL이다. 출처 없는 레코드가 섞이면 F05/F11이 조용히 깨지기 때문이다.

**RAG 관점:** Retrieval이 이뤄지는 대상이며 전통적 RAG의 벡터 인덱스 자리를 컬럼과 인덱스가 대신한다. (park_name, difficulty, slope_type) 복합 인덱스는 Step B의 WHERE 절이 그대로 쓰고, source 우선순위(F05)는 Step B의 `ORDER BY CASE source ...`가 참조한다. `search_vector`는 '완경사 산책로' 같은 키워드 부가 검색용 보조 수단이다(RAG 구현방안 4.4절, 필수 아님). 컬럼 하나하나가 Step E 프롬프트의 근거 문서가 되므로 이 테이블에 없는 정보는 Step E가 근거로 쓸 수 없다. `provider`, `external_id`는 적재 관리용이라 프롬프트에 넣지 않는다.

**필드 명세** (필드 수: 21)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | course_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| 공원명 | park_name | text | Y |  |  |  |  | CHECK IN ('내장산','덕유산') | 내장산/덕유산 중 하나 |
| 권역 | region | text | Y |  |  |  |  | CHECK IN ('정읍','무주') | 정읍/무주 중 하나 |
| 코스명 | course_name | text | Y |  |  |  |  |  | 최소 1자 이상, 최대 255자 |
| 난이도 | difficulty | text | Y |  |  |  |  | CHECK IN ('쉬움','보통','어려움') | 쉬움/보통/어려움 중 하나 |
| 거리(km) | distance_km | real |  |  |  |  |  |  | 0보다 큰 양수 |
| 소요시간(분) | duration_min | integer |  |  |  |  |  |  | 0보다 큰 정수 |
| 경사 유형 | slope_type | text |  |  |  |  |  | CHECK IN ('평지','완경사','급경사') | 평지/완경사/급경사 중 하나 |
| 위도 | lat | double precision | Y |  |  |  |  |  | -90 이상 90 이하 실수 |
| 경도 | lng | double precision | Y |  |  |  |  |  | -180 이상 180 이하 실수 |
| 편의시설 | facilities | text |  |  |  |  |  |  | - |
| 통제/안전정보 | restrictions | text |  |  |  |  |  |  | - |
| 이용시간 | operating_hours | text |  |  |  |  |  | v4 추가 | 이용시간 텍스트(B-5 카드 표시용). NULL 허용 |
| 대표 이미지 URL | image_url | text |  |  |  |  |  | v4 추가 | 표시용 이미지 URL(http/https). 이용범위 확인 필요 |
| 소개글 | description | text |  |  |  |  |  | v4 추가 | 표시용 소개글. 원천 데이터의 소개를 그대로 사용, AI 생성 금지 |
| 적재 경로 | provider | text | Y |  |  |  | 'MANUAL' | v3 추가 | 적재 경로 구분 문자열 (예: KNPS_FILE / TEAM_SHEET / MANUAL) |
| 원천 ID | external_id | text |  |  |  |  |  | UNIQUE(provider, external_id) WHERE external_id IS NOT NULL | 원천 시스템의 식별자, 없으면 NULL (v3 추가) |
| 출처 | source | text | Y |  |  |  |  | CHECK IN ('PLAN_A_공단','PLAN_B_공공','PLAN_B_팀조사') | PLAN_A_공단/PLAN_B_공공/PLAN_B_팀조사 중 하나 |
| 출처 URL | source_url | text |  |  |  |  |  |  | URL 형식 (http/https로 시작) |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |
| 검색벡터 | search_vector | tsvector |  |  |  |  |  | GENERATED ALWAYS STORED (course_name) | 자동 생성 컬럼 (직접 입력 불가) |

**SQL 구현:** PK `course_id`. 인덱스 `idx_npc_filter`(park_name, difficulty, slope_type), `idx_npc_search`(GIN, search_vector), 부분 UNIQUE `uq_npc_provider_external`(provider, external_id) WHERE external_id IS NOT NULL. `search_vector`는 `to_tsvector('simple', course_name)` 생성 컬럼이다.

### 3.6 `local_poi`

- **요구사항 ID:** F05, F06
- **테이블 설명:** 정읍·무주 지역 콘텐츠(식음·관광·체험·숙박·상권) 원본 데이터 관리

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** 카테고리(식음·관광·체험·숙박·상권) 5종을 CHECK로 고정한다. lat/lng 인덱스는 Journey 좌표 기준 반경 필터링(bounding box, RAG 구현방안 Step B-1)의 1차 필터로 쓰인다. v3에서 `address`(좌표 확보용 입력값·화면 표시용), `provider`, `external_id`(재적재 upsert 키)를 추가했고, v4에서 `image_url`(B-2·B-3·B-5), `description`(B-3, 원천 데이터 그대로)을 추가했다.

**RAG 관점:** national_park_course와 대칭인 지역 콘텐츠 쪽 Retrieval 대상이다. `suitable_for`(고령자/유아/단체 태그)는 Step B가 `session_condition.companion`과 매칭하는 컬럼이므로 허용값을 companion 값과 미리 맞춰야 SQL 필터가 실제로 걸린다. 현재 둘 다 자유 텍스트라 팀 표기 규칙 통일이 선행되어야 한다(6장 14번). Step B-2의 조건 완화는 반경을 넓히지 않고 보행 수준, 동반유형 조건을 차례로 제거한 뒤 후보가 없으면 테마 카드로 폴백하므로 lat/lng 인덱스와는 직접 관련이 없다.

**필드 명세** (필드 수: 19)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | poi_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| 권역 | region | text | Y |  |  |  |  | CHECK IN ('정읍','무주') | 정읍/무주 중 하나 |
| 카테고리 | category | text | Y |  |  |  |  | CHECK IN ('식음','관광','체험','숙박','상권') | 식음/관광/체험/숙박/상권 중 하나 |
| 이름 | name | text | Y |  |  |  |  |  | 최소 1자 이상, 최대 255자 |
| 주소 | address | text |  |  |  |  |  | v3 추가 | 도로명 또는 지번 주소 (NULL 허용) |
| 태그 | tags | text |  |  |  |  |  | 콤마구분 자유텍스트 | 콤마(,)로 구분된 텍스트, 팀이 정한 허용 태그 목록 준수 권장 |
| 위도 | lat | double precision | Y |  |  |  |  |  | -90 이상 90 이하 실수 |
| 경도 | lng | double precision | Y |  |  |  |  |  | -180 이상 180 이하 실수 |
| 영업시간 | business_hours | text |  |  |  |  |  |  | - |
| 가격대 | price_level | smallint |  |  |  |  |  | CHECK BETWEEN 1 AND 3 | 정수 1~3만 입력 가능 |
| 적합 동반유형 | suitable_for | text |  |  |  |  |  |  | 콤마(,)로 구분된 텍스트, session_condition.companion과 어휘 통일 권장 |
| 대표 이미지 URL | image_url | text |  |  |  |  |  | v4 추가 | 표시용 이미지 URL(http/https). 이용범위 확인 필요 |
| 소개글 | description | text |  |  |  |  |  | v4 추가 | 표시용 소개글(B-3). 원천 데이터의 소개를 그대로 사용, AI 생성 금지 |
| 적재 경로 | provider | text | Y |  |  |  | 'MANUAL' | v3 추가 | 적재 경로 구분 문자열 (예: TOURAPI / DATA_GO_KR / TEAM_SHEET / MANUAL) |
| 원천 ID | external_id | text |  |  |  |  |  | UNIQUE(provider, external_id) WHERE external_id IS NOT NULL | 원천 시스템의 식별자, 없으면 NULL (v3 추가) |
| 출처 | source | text | Y |  |  |  |  | CHECK IN ('PLAN_A_공단','PLAN_B_공공','PLAN_B_팀조사') | PLAN_A_공단/PLAN_B_공공/PLAN_B_팀조사 중 하나 |
| 출처 URL | source_url | text |  |  |  |  |  |  | URL 형식 (http/https로 시작) |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |
| 검색벡터 | search_vector | tsvector |  |  |  |  |  | GENERATED ALWAYS STORED (name+tags) | 자동 생성 컬럼 (직접 입력 불가) |

**SQL 구현:** PK `poi_id`. 인덱스 `idx_local_poi_region_category`(region, category), `idx_local_poi_coords`(lat, lng), `idx_local_poi_search`(GIN, search_vector), 부분 UNIQUE `uq_local_poi_provider_external`(provider, external_id) WHERE external_id IS NOT NULL. `search_vector`는 name과 tags 기반 생성 컬럼이다.

### 3.7 `theme_card`

- **요구사항 ID:** F03
- **테이블 설명:** 목적지 미정 사용자를 위한 테마 카드 정보

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** 목적지를 정하지 않은 사용자에게 제시할 테마(예: '혼자 힐링')와 소개 스토리, 미리보기 일정을 담는다(F03). `intro_story`는 팀이 정한 장소 범위 안에서 생성형 AI가 소개 문구만 보강하는 필드(화면정의서 D-1a)이고, 장소·구성은 `theme_card_item`으로 팀이 사전 큐레이션한다. v4에서 `image_url`(D-1·D-1a)을 추가했다. V11에서 D-1·D-1a 표시용 `title_emoji`, `summary`, `tags`, `estimated_duration_label`, `difficulty_label`을 추가했다. `summary`는 D-1 카드의 한 줄 설명으로, D-1a 상세 스토리(`intro_story`)와 문구가 달라 별도 컬럼으로 둔다. `tags`는 카드 칩(조각공원 길 등)으로 미니 일정의 장소명과 별개로 팀이 큐레이션하며, 두 라벨은 식음·관광의 소요시간·난이도 근거가 약해 자동 집계 대신 큐레이션 문구로 저장한다(API 설계서 AT-19의 해소 방향. API 설계서에는 아직 반영 전). `mini_timeline`은 `theme_card_item`에서 만들 수 있어 중복이므로 폐기 후보이나, API 설계서 DTO(`miniTimeline`)가 아직 참조하므로 컬럼은 유지한다.

**RAG 관점:** theme_card와 theme_card_item은 Step B-2(후보 0건 시 단계적 완화)의 최종 폴백 경로다. 1~3차 완화 후에도 0건이면 4차로 이 매핑을 조회하므로 Journey 생성이 '후보 없음'으로 완전히 실패하지 않는 안전망이다. `intro_story`의 AI 보강은 Step E와 별개의 가벼운 LLM 호출(또는 팀이 사전 작성한 정적 문구)로 처리할 수 있어 Step A/E/F 3곳 호출 제한과는 별도 트랙으로 본다.

**필드 명세** (필드 수: 13)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | theme_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| 테마명 | theme_name | text | Y |  |  |  |  |  | 최소 1자 이상, 최대 100자 권장 |
| 권역 | region | text |  |  |  |  |  | CHECK IN ('내장산','덕유산'), NULL=권역무관 | 내장산/덕유산 중 하나 또는 NULL |
| 소개 스토리 | intro_story | text |  |  |  |  |  | 생성형 AI 보강 필드 | 최대 500자 권장 |
| 미니 타임라인 | mini_timeline | text |  |  |  |  |  |  | 표시용 요약 문자열. theme_card_item으로 대체 가능(폐기 후보, 3.7 설명 참조) |
| 대표 이미지 URL | image_url | text |  |  |  |  |  | v4 추가 | D-1·D-1a 카드 대표 이미지 URL(http/https) |
| 제목 이모지 | title_emoji | text |  |  |  |  |  | V11 추가 | D-1a 제목 옆 이모지(예: 🌿). NULL 허용 |
| 카드 요약 | summary | text |  |  |  |  |  | V11 추가 | D-1 카드의 한 줄 설명. D-1a 상세 스토리는 intro_story |
| 태그 | tags | text |  |  |  |  |  | 콤마구분 자유텍스트, V11 추가 | D-1·D-1a 카드 칩 태그. 콤마(,)로 구분(예: 조각공원 길,단풍 탐방로,휴식 공간) |
| 예상 소요시간 라벨 | estimated_duration_label | text |  |  |  |  |  | V11 추가 | D-1a '예상 소요시간' 표시 문구(예: 약 5시간). 팀 큐레이션 값 |
| 난이도 라벨 | difficulty_label | text |  |  |  |  |  | CHECK IN ('쉬움','보통','어려움'), V11 추가 | D-1a '난이도' 표시값. national_park_course.difficulty와 같은 어휘 |
| 정렬 순서 | sort_order | integer | Y |  |  |  | 0 |  | 0 이상 정수 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `theme_id`. `sort_order`는 NOT NULL DEFAULT 0이다. V11에서 `title_emoji`, `summary`, `tags`, `estimated_duration_label`, `difficulty_label`을 ALTER TABLE로 추가했다. 초기 데이터는 V12 시드(테마 5종, 미니 일정은 '느긋한 힐링'만)로 적재한다.

### 3.8 `theme_card_item`

- **요구사항 ID:** F03
- **테이블 설명:** 테마 카드의 순서 있는 일정 구성. 국립공원 코스와 지역 콘텐츠(식음·관광 등)를 함께 담는다.

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** V11에서 기존 `theme_card_course`(국립공원 코스 전용 N:N 매핑, 순서·체류시간 없음)를 대체했다. Figma D-1a의 '미니 일정 미리보기'는 내장산국립공원 탐방 → 정읍 산채한정식 → 정읍 쌍화차거리처럼 탐방·식음·관광이 섞인 순서 목록이고 장소별 체류시간을 보여주는데, 기존 구조로는 코스 외 장소와 순서를 담을 수 없었다. 한 행은 `place_type`에 따라 `course_id` 또는 `poi_id` 중 **정확히 하나**만 채우며 CHECK로 강제한다. `journey_item`은 다형 참조(`place_ref_id`, DB FK 없음)를 쓰지만, 테마 일정은 팀이 사전 큐레이션하는 소량 데이터이고 원본 삭제 시 함께 정리돼야 하므로 두 FK를 분리해 참조 무결성과 `ON DELETE CASCADE`를 DB가 지키게 했다. `place_type` 값은 `journey_item.place_type`과 같은 `park_course`/`local_poi`를 쓴다. `stay_minutes`는 코스의 `duration_min`과 달리 POI에는 체류시간이 없어(6.2절 11번) 테마 일정에서 직접 지정한다. 화면의 카테고리 라벨(탐방·자연, 식음, 관광)은 `place_type`과 `local_poi.category`에서 얻는다.

**RAG 관점:** theme_card와 함께 Step B-2 최종 폴백 경로를 이룬다.

**필드 명세** (필드 수: 7)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | item_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| 테마 ID | theme_id | bigint | Y |  | Y | many to one |  | REFERENCES theme_card(theme_id) ON DELETE CASCADE | theme_card에 존재하는 테마 ID인지 확인 |
| 순서 | seq_no | integer | Y |  |  |  |  | CHECK (seq_no >= 1), UNIQUE(theme_id, seq_no) | 1 이상 정수, 같은 테마 안에서 중복 불가 |
| 장소 유형 | place_type | text | Y |  |  |  |  | CHECK IN ('park_course','local_poi') | park_course/local_poi 중 하나 |
| 코스 ID | course_id | bigint |  |  | Y | many to one |  | REFERENCES national_park_course(course_id) ON DELETE CASCADE | place_type='park_course'일 때만 필수, 그 외에는 NULL |
| 지역 콘텐츠 ID | poi_id | bigint |  |  | Y | many to one |  | REFERENCES local_poi(poi_id) ON DELETE CASCADE | place_type='local_poi'일 때만 필수, 그 외에는 NULL |
| 체류시간(분) | stay_minutes | integer |  |  |  |  |  | CHECK (stay_minutes > 0) | 0보다 큰 정수. NULL이면 화면에서 숨김 |

**SQL 구현:** PK `item_id`. `ck_theme_card_item_place`(place_type과 course_id·poi_id가 정확히 하나만 대응), `uq_theme_card_item_seq`(theme_id, seq_no). 기존 `theme_card_course` 행은 테마별 course_id 순으로 seq_no를 매기고 `stay_minutes`에 코스 `duration_min`(0 이하면 NULL)을 옮긴 뒤 테이블을 삭제했다.

### 3.9 `journey`

- **요구사항 ID:** F04, F07, F08, F12
- **테이블 설명:** 확정된 Journey(여행 일정)의 헤더 정보

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** 확정된 여행의 헤더다. `journey_id`가 URL(/journey/:journeyId)에 노출되므로 추측 불가능한 UUID를 쓴다. `status`는 R-3 화면의 계획중/진행중/종료 3탭과 1:1 대응한다. `user_id`, `session_id`는 둘 다 SET NULL이라 탈퇴나 세션 만료에도 Journey 기록이 보존된다. v4에서 출발·귀가 구간을 헤더에 담았다. `origin_name`, `origin_lat`, `origin_lng`(출발지 스냅샷), `departure_time`, `origin_travel_min`, `origin_travel_estimated`, `return_travel_min`, `return_travel_estimated`는 출발·귀가가 방문 장소가 아니므로 journey_item이 아니라 헤더에 둔다. 귀가지는 별도 입력이 없으면 출발지로 가정하고, 예상 귀가 시각은 '마지막 장소 출발 시각 + return_travel_min'으로 저장하지 않고 계산한다(M-2 변경사항 확인, B-3 가용시간 초과 판단). `memo`(R-1 '오늘 기억하고 싶은 순간')와 `reason_status`(PENDING·DONE·FAILED)도 v4에서 추가했다. 로컬 LLM 응답이 늦을 수 있어 Journey를 먼저 저장·반환하고(PENDING) 추천 이유를 후속으로 채우는 비동기 방식을 응답 계약 수준에서 반영한 것이며, 3주차 실측 후 동기/비동기를 최종 결정한다. 채우기 전에는 `recommend_reason`이 NULL이고 화면은 '준비 중'을 표시한다.

**RAG 관점:** RAG의 Generation 결과 전체를 아우르는 헤더다. Step E/F 최종 응답 JSON({journey_id, region, items[...], map_route[...]}) 중 journey_id, region이 이 테이블에 대응한다. items[]는 journey_item에 대응하고 map_route[]는 journey_item 좌표를 seq_no 순으로 이어 조립하므로 별도 컬럼이 없다(현재 방침은 실제 경로 대신 좌표 직선 동선).

**필드 명세** (필드 수: 21)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | journey_id | uuid | Y | Y |  |  | gen_random_uuid() |  | UUID 형식 |
| 회원 ID | user_id | text |  |  | Y | many to one |  | REFERENCES app_user(user_id) ON DELETE SET NULL | app_user에 존재하는 회원 ID인지 확인 (NULL 허용) |
| 세션 ID | session_id | text |  |  | Y | many to one |  | REFERENCES session_condition(session_id) ON DELETE SET NULL | session_condition에 존재하는 세션 ID인지 확인 (NULL 허용) |
| 권역 | region | text | Y |  |  |  |  | CHECK IN ('내장산','덕유산') | 내장산/덕유산 중 하나 |
| 제목 | title | text |  |  |  |  |  |  | 최대 255자 권장 |
| 상태 | status | text | Y |  |  |  | '계획중' | CHECK IN ('계획중','진행중','종료') | 계획중/진행중/종료 중 하나 |
| 여행 유형 | duration_type | text |  |  |  |  |  | CHECK IN ('당일','1박2일') | 당일/1박2일 중 하나 |
| 이동수단 | transport | text |  |  |  |  |  | CHECK IN ('자차','대중교통','단체버스') | 자차/대중교통/단체버스 중 하나 |
| 시작일 | start_date | date |  |  |  |  |  |  | YYYY-MM-DD 형식 |
| 출발지 이름 | origin_name | text |  |  |  |  |  | v4 추가 | 출발지 이름 스냅샷(세션 삭제 후에도 유지). NULL 허용 |
| 출발지 위도 | origin_lat | double precision |  |  |  |  |  | v4 추가 | -90 이상 90 이하 실수(NULL 허용). session_condition.departure_la에t서 복사 |
| 출발지 경도 | origin_lng | double precision |  |  |  |  |  | v4 추가 | -180 이상 180 이하 실수(NULL 허용). session_condition.departure_lng에서 복사 |
| 출발 시각 | departure_time | timestamptz |  |  |  |  |  | v4 추가 | Step D가 정한 출발 시각(NULL 허용) |
| 출발지→첫 장소 이동시 | origin_travel_min | integer |  |  |  |  |  | v4 추가 | 0 이상 정수(NULL 허용) |
| 출발 구간 근사치 여부 | origin_travel_estimated | boolean | Y |  |  |  | FALSE | v4 추가 | TRUE이면 지도 API 값이 아닌 근사치(B-5 점선) |
| 마지막 장소→귀가 이동 | return_travel_min | integer |  |  |  |  |  | v4 추가 | 0 이상 정수(NULL 허용). 예상 귀가 시각 = 마지막 장소 출발시간 + 이 값(저장하지 않고 계산) |
| 귀가 구간 근사치 여부 | return_travel_estimated | boolean | Y |  |  |  | FALSE | v4 추가 | TRUE이면 지도 API 값이 아닌 근사치 |
| 여행 메모 | memo | text |  |  |  |  |  | v4 추가 | R-1 '오늘 기억하고 싶은 순간'. Step F 입력에 포함. 최대 500자 권장 |
| 추천 이유 생성 상태 | reason_status | text | Y |  |  |  | 'DONE' | CHECK IN ('PENDING','DONE','FAILED') | Step E 추천 이유 생성 상태. 후속(비동기) 실행 중에는 PENDING (v4 추가) |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `journey_id`(UUID, gen_random_uuid()). 인덱스 `idx_journey_user_id`(user_id), `idx_journey_status`(status). 트리거 `trg_journey_updated_at`.

### 3.10 `journey_item`

- **요구사항 ID:** F04, F07, F08, F09, F10, F11
- **테이블 설명:** Journey에 포함된 개별 방문 장소(일정표 한 줄)

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** 일정표(B-1) 카드 하나가 이 테이블의 한 행이다. `is_completed`는 F10 재계획 시 완료 구간은 그대로 두고 남은 구간만 재계산하는 판단 기준이다. `added_via`는 initial·local_add(B-3)·edit(M-2)·replan(M-3/M-4) 중 어느 경로로 들어왔는지 추적한다. v3에서 원본 좌표를 `lat`, `lng`로 스냅샷 저장하고 (journey_id, seq_no)에 UNIQUE(DEFERRABLE INITIALLY DEFERRED)를 두었다. F09·F10에서 순서를 바꾸거나 뒤 구간을 재배치할 때의 일시적 중복은 트랜잭션 중에는 허용하고 커밋 시점에 검사한다. v4에서 `travel_estimated`(NOT NULL, 기본 false)를 추가해 다음 장소까지 이동시간이 지도 API 실측값인지 근사치인지 표시한다. 마지막 장소는 다음 구간이 없어 NULL이고 귀가 구간의 근사치 여부는 `journey.return_travel_estimated`로 표현한다. `place_type` + `place_ref_id`는 다형 참조이며 DB FK가 없고 Spring 백엔드가 검증한다. `place_name`, `lat`, `lng`는 표시 안정성을 위한 의도적 스냅샷이다.

**RAG 관점:** Step E의 출력이 영속화되는 자리다. Step E 응답 JSON items[]의 각 원소(time, place_name, category, reason, source, source_url)가 이 테이블의 한 행과 1:1로 대응하도록 컬럼을 맞췄다(reason은 `recommend_reason`). `lat`/`lng`는 응답 JSON에 없고 백엔드가 후보 확정 시 원천 레코드에서 복사한다. `travel_estimated=true` 구간은 B-5 지도에서 점선으로 그린다. 이 값은 Step C가 Haversine 근사치를 썼는지 지도 API 호출에 성공했는지에 따라 백엔드가 채운다. `added_via`가 edit/replan인 행은 Step E가 재호출된 결과라 'Journey 1회당 LLM 호출 횟수'(SDP 8.1절) 산출에도 쓸 수 있다.

**필드 명세** (필드 수: 21)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | item_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| Journey ID | journey_id | uuid | Y |  | Y | many to one |  | REFERENCES journey(journey_id) ON DELETE CASCADE | journey에 존재하는 Journey ID인지 확인 |
| 방문 순서 | seq_no | integer | Y |  |  |  |  | UNIQUE(journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED | 1 이상 정수, 동일 Journey 내 중복 불가 |
| 장소 유형 | place_type | text | Y |  |  |  |  | CHECK IN ('park_course','local_poi') | park_course/local_poi 중 하나 |
| 원본 장소 ID | place_ref_id | bigint | Y |  |  |  |  | 다형참조 — DB FK 없음, place_type으로 앱에서 분기 | place_type에 해당하는 테이블(national_park_course또 는 local_poi)에 존재하는 ID인지 앱에서 확인 |
| 장소명(스냅샷) | place_name | text | Y |  |  |  |  |  | 최소 1자 이상 |
| 위도(스냅샷) | lat | double precision | Y |  |  |  |  | v3 추가 | -90 이상 90 이하 실수, 생성 시점에 원본 장소의 좌표를 복사 |
| 경도(스냅샷) | lng | double precision | Y |  |  |  |  | v3 추가 | -180 이상 180 이하 실수, 생성 시점에 원본 장소의 좌표를 복사 |
| 카테고리 | category | text | Y |  |  |  |  | CHECK IN ('탐방','식음','관광','체험','숙박','상권') | 탐방/식음/관광/체험/숙박/상권 중 하나 |
| 도착시간 | arrival_time | timestamptz |  |  |  |  |  |  | departure_time보다 이전이어야 함 |
| 출발시간 | departure_time | timestamptz |  |  |  |  |  |  | arrival_time보다 이후여야 함 |
| 체류시간(분) | duration_min | integer |  |  |  |  |  |  | 0 이상 정수 |
| 다음장소 이동시간(분) | travel_time_to_next_min | integer |  |  |  |  |  |  | 0 이상 정수 |
| 다음장소 이동시간 근사 | travel_estimated | boolean | Y |  |  |  | FALSE | v4 추가 | TRUE이면 다음 장소까지 이동시간이 근사치(B-5 점선 표시 근거) |
| 완료 여부 | is_completed | boolean | Y |  |  |  | FALSE |  | - |
| 추천 이유 | recommend_reason | text |  |  |  |  |  | Step E 생성 | 최대 500자 권장 (Step E 후속 실행 중에는 NULL, 상태는 journey.reason_status) |
| 출처 | source | text |  |  |  |  |  | CHECK IN ('PLAN_A_공단','PLAN_B_공공','PLAN_B_팀조사') | PLAN_A_공단/PLAN_B_공공/PLAN_B_팀조사 중 하나 또는 NULL |
| 출처 URL | source_url | text |  |  |  |  |  |  | URL 형식 |
| 생성 경로 | added_via | text | Y |  |  |  | 'initial' | CHECK IN ('initial','local_add','edit','replan') | initial/local_add/edit/replan중 하나 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `item_id`. UNIQUE 제약 `uq_journey_item_seq`(journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED가 인덱스 역할까지 하므로 별도 일반 인덱스는 없다. 트리거 `trg_journey_item_updated_at`. 구간 경로 컬럼 `route_path_to_next`(JSONB)는 지도 API 약관 확인 전까지 주석 처리된 보류 옵션이다(TBD-013).

### 3.11 `journey_edit_log`

- **요구사항 ID:** F09, F10
- **테이블 설명:** Journey 수정·재계획 이력 저장 (선택적 테이블)

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** F09(수정)·F10(재계획) 발생 시 변경 전/후 스냅샷을 JSONB로 남긴다. M-4 화면의 '기존 일정 vs 변경 제안' 비교와 파일럿 분석에 쓰인다. v4에서 `reason_codes`(ReplanReason 상수 이름을 콤마로 구분)를 추가했다. 이 테이블은 선택적이다. 화면에서만 비교하고 이력을 남기지 않기로 하면 제외해도 나머지 스키마는 그대로 동작한다. F09는 사용자가 지목한 슬롯만 바꾸고(부분 Step B 재실행) F10은 완료되지 않은 모든 구간을 다시 계산하므로(부분 Step D 재실행) `edit_type`으로 구분해 남겨야 SDP 7.4.2 행동지표 분석이 가능하다.

**RAG 관점:** `reason_text`는 M-3에서 사용자가 입력한 자유 텍스트 원문이며 F10 재계획 시 Journey Engine 재실행의 입력이자 Step E 재호출 프롬프트의 맥락으로 넘길 수 있다. `before_snapshot`/`after_snapshot`은 수정 전후로 LLM 추천 이유가 어떻게 달라졌는지 보존해 Step E 프롬프트 품질 개선의 평가 데이터로 재사용할 수 있다(v3 lat/lng 포함, 경로 컬럼은 용량 때문에 제외). `reason_codes`는 M-3의 사유 칩(예: REDUCE_WALK, ADD_REST)을 코드값으로 담는다. 자유 텍스트 해석에도 Step A 호출 지점을 재사용해 같은 코드값으로만 추출하므로 항상 ReplanReason 허용값 안에서만 채워진다.

**필드 명세** (필드 수: 8)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | log_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| Journey ID | journey_id | uuid | Y |  | Y | many to one |  | REFERENCES journey(journey_id) ON DELETE CASCADE | journey에 존재하는 Journey ID인지 확인 |
| 변경 유형 | edit_type | text | Y |  |  |  |  | CHECK IN ('manual_edit','replan','local_add') | manual_edit/replan/local_add중 하나 |
| 변경 사유 | reason_text | text |  |  |  |  |  |  | 최대 500자 권장 |
| 변경 사유 코드 | reason_codes | text |  |  |  |  |  | ReplanReason 상수 이름을 콤마로 구분 | REDUCE_WALK, ADD_REST 등 코드값(콤마 구분). NULL 허용 (v4 추가) |
| 변경 전 스냅샷 | before_snapshot | jsonb |  |  |  |  |  |  | JSON 형식(journey_item 직렬화. 출발·귀가 값 포함 가능) |
| 변경 후 스냅샷 | after_snapshot | jsonb |  |  |  |  |  |  | JSON 형식(journey_item 직렬화. 출발·귀가 값 포함 가능) |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `log_id`. 인덱스 `idx_journey_edit_log_journey_id`(journey_id).

### 3.12 `photo`

- **요구사항 ID:** F13
- **테이블 설명:** 여행 중 업로드한 사진과 방문 기록 매칭

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** F13. `taken_at`, `gps_lat`, `gps_lng`는 EXIF 메타데이터이며 `match_status`로 자동매칭(auto)·수동태깅(manual)·매칭실패(unmatched)를 구분한다. 자동 매칭은 촬영시간·GPS를 journey_item의 도착·출발시간, 좌표 스냅샷과 시간창+거리 임계값으로 비교해 이뤄진다(RAG 구현방안 7장 F13). `file_url`은 서버가 업로드 파일(multipart)을 저장한 뒤 발급한 값이다(v4).

**RAG 관점:** `journey_item_id` + `taken_at` + `memo` 조합이 Step F(AI 여행기 생성)의 입력 원문이다. Step F의 USER 메시지('10:30 내장산 단풍터널 코스 도착(사진 2장) / 12:30 OO 한식당 점심(사진 1장, 메모: ...)')는 이 테이블을 journey_item_id로 GROUP BY해 만든 문자열이다. `match_status='unmatched'` 사진은 방문기록에 없는 사건을 지어내지 않는다는 제약을 지키기 위해 Step F 입력에서 제외해야 하며 이 컬럼이 필터 조건이다.

**필드 명세** (필드 수: 10)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | photo_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| Journey ID | journey_id | uuid | Y |  | Y | many to one |  | REFERENCES journey(journey_id) ON DELETE CASCADE | journey에 존재하는 Journey ID인지 확인 |
| 일정 항목 ID | journey_item_id | bigint |  |  | Y | many to one |  | REFERENCES journey_item(item_id) ON DELETE SET NULL | journey_item에 존재하는 일정 항목 ID인지 확인 (NULL 허용) |
| 파일 URL | file_url | text | Y |  |  |  |  |  | URL 형식(서버가 저장 후 발급) |
| 촬영시간(EXIF) | taken_at | timestamptz |  |  |  |  |  |  | - |
| 촬영 위도(EXIF) | gps_lat | double precision |  |  |  |  |  |  | -90 이상 90 이하 실수 |
| 촬영 경도(EXIF) | gps_lng | double precision |  |  |  |  |  |  | -180 이상 180 이하 실수 |
| 매칭 상태 | match_status | text | Y |  |  |  | 'unmatched' | CHECK IN ('auto','manual','unmatched') | auto/manual/unmatched중 하나 |
| 메모 | memo | text |  |  |  |  |  |  | 최대 255자 권장 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `photo_id`. 인덱스 `idx_photo_journey_id`(journey_id).

### 3.13 `travel_story`

- **요구사항 ID:** F14, F15
- **테이블 설명:** AI가 생성한 여행기와 평가 저장

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** F14(AI 여행기)와 F15 일부(평점·재사용의향)를 함께 담는다. `journey_id`에 UNIQUE 제약을 걸어 Journey당 여행기가 하나임을 보장한다.

**RAG 관점:** `content`는 Step F의 출력 그 자체다. 사용자가 저장 후 수정할 수 있어(화면정의서 R-2) LLM 원본과 사용자 최종 수정본이 구분 없이 같은 값으로 덮어써진다. LLM 정확도를 따로 평가하려면 덮어쓰기 전에 원본을 event_log에 스냅샷으로 남기는 방식을 권장하며 현재 스키마는 원본을 별도 보존하지 않는다.

**필드 명세** (필드 수: 7)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | story_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| Journey ID | journey_id | uuid | Y |  | Y | one to one |  | UNIQUE, REFERENCES journey(journey_id) ON DELETE CASCADE | journey에 존재하는 Journey ID인지 확인, Journey당 1건만 허용(중복 불가) |
| 여행기 본문 | content | text | Y |  |  |  |  | Step F 생성 | 최소 1자 이상 |
| 별점 | rating | smallint |  |  |  |  |  | CHECK BETWEEN 1 AND 5 | 정수 1~5만 입력 가능 |
| 재사용 의향 | reuse_intent | boolean |  |  |  |  |  |  | - |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |
| 수정시간 | updated_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `story_id`, UNIQUE `journey_id`. 트리거 `trg_travel_story_updated_at`.

### 3.14 `event_log`

- **요구사항 ID:** F15
- **테이블 설명:** 사용자 행동/평가 이벤트 로그

**명세서 세부사항:** 테이블 세부사항

**설계 설명:** F15 행동 로그다. `event_type` + `payload`(JSONB)의 느슨한 구조라 파일럿 중 새 이벤트 종류가 추가돼도 스키마 변경이 필요 없다. `user_id`, `session_id`, `journey_id`는 모두 nullable이며 세 축 중 하나만 채워져도 분석할 수 있다.

**RAG 관점:** F15 본연의 역할(선택·조회·만족도 로그) 외에 SDP 8.1절의 AI 성능지표(Journey 생성 평균 응답시간, LLM 호출 횟수, 외부 API 호출 횟수)를 기록하는 자리로도 쓸 수 있다. 예: `event_type='llm_call'`, `payload={"step":"A","latency_ms":842,"model":"EXAONE-3.5-7.8B"}`. 스키마 변경이 필요 없는 활용 제안이며 채택 여부는 AI 트랙과 협의가 필요하다.

**필드 명세** (필드 수: 7)

| 컬럼명 | 컬럼 ID | 타입 및 길이 | Not null | PK | FK | IDX | 기본값 | 제약조건 | 유효성 조건 |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| ID | event_id | bigint | Y | Y |  |  | IDENTITY |  | - |
| 회원 ID | user_id | text |  |  | Y | many to one |  | REFERENCES app_user(user_id) ON DELETE SET NULL | app_user에 존재하는 회원 ID인지 확인 (NULL 허용) |
| 세션 ID | session_id | text |  |  | Y | many to one |  | REFERENCES session_condition(session_id) ON DELETE SET NULL | session_condition에 존재하는 세션 ID인지 확인 (NULL 허용) |
| Journey ID | journey_id | uuid |  |  | Y | many to one |  | REFERENCES journey(journey_id) ON DELETE SET NULL | journey에 존재하는 Journey ID인지 확인 (NULL 허용) |
| 이벤트 유형 | event_type | text | Y |  |  |  |  |  | 최소 1자 이상 |
| 부가 데이터 | payload | jsonb |  |  |  |  |  | 자유 스키마 | JSON 형식 |
| 생성시간 | created_at | timestamptz | Y |  |  |  | now() |  | - |

**SQL 구현:** PK `event_id`. 인덱스 `idx_event_log_journey_id`(journey_id), `idx_event_log_event_type`(event_type).

## 4. 관계와 데이터 흐름

### 4.1 관계도

```mermaid
flowchart LR
  app_user -->|1:1| user_profile
  app_user -->|1:N| session_condition
  session_condition -->|1:1| group_meta
  theme_card -->|1:N| theme_card_item
  national_park_course -->|1:N| theme_card_item
  local_poi -->|1:N| theme_card_item
  theme_card -->|1:N| session_condition
  session_condition -->|1:N| journey
  app_user -->|1:N| journey
  journey -->|1:N| journey_item
  journey -->|1:N| journey_edit_log
  journey -->|1:N| photo
  journey_item -->|1:N| photo
  journey -->|1:1| travel_story
  journey -->|1:N| event_log
  national_park_course -.다형참조.-> journey_item
  local_poi -.다형참조.-> journey_item
```

### 4.2 FK 관계표

| FK 방향 | 관계 | 비고 |
| --- | --- | --- |
| `user_profile.user_id` → `app_user.user_id` | 1:1 | ON DELETE CASCADE |
| `session_condition.user_id` → `app_user.user_id` | N:1 | 게스트는 NULL 허용, ON DELETE SET NULL |
| `session_condition.theme_id` → `theme_card.theme_id` | N:1 | 테마로 시작하지 않으면 NULL |
| `group_meta.session_id` → `session_condition.session_id` | 1:1 | PK=FK, ON DELETE CASCADE |
| `theme_card_item.theme_id` → `theme_card.theme_id` | N:1 | ON DELETE CASCADE |
| `theme_card_item.course_id` / `poi_id` | N:1 | 각각 `national_park_course`, `local_poi` 참조(ON DELETE CASCADE). 둘 중 정확히 하나만 채워짐(CHECK) |
| `journey.user_id` / `session_id` | N:1 | 둘 다 SET NULL (탈퇴/세션만료에도 Journey 기록 보존) |
| `journey_item.journey_id` → `journey.journey_id` | N:1 | ON DELETE CASCADE |
| `journey_item.place_ref_id` | 다형 참조 | `place_type`으로 대상 테이블 분기, DB FK 없음 |
| `journey_edit_log.journey_id` → `journey.journey_id` | N:1 | ON DELETE CASCADE |
| `photo.journey_id` → `journey.journey_id` | N:1 | ON DELETE CASCADE |
| `photo.journey_item_id` → `journey_item.item_id` | N:1 | 매칭 실패 시 NULL, ON DELETE SET NULL |
| `travel_story.journey_id` → `journey.journey_id` | 1:1 | UNIQUE + ON DELETE CASCADE |
| `event_log.user_id` / `session_id` / `journey_id` | N:1 (모두 nullable) | 세 축 중 하나만 채워져도 분석 가능 |

**CASCADE와 SET NULL을 구분한 기준:** Journey 자체에 속한 하위 데이터(journey_item, photo, journey_edit_log, travel_story)는 Journey가 삭제되면 함께 삭제(CASCADE)한다. Journey를 만든 주체를 가리키는 링크(user_id, session_id)는 사용자가 탈퇴하거나 세션이 만료돼도 과거 여행 기록이 보존되도록 SET NULL로 뒀다. `event_log`의 세 FK도 DDL상 ON DELETE SET NULL이다.

### 4.3 RAG 파이프라인 흐름과 테이블 관계의 대응

관계도를 '어느 테이블이 언제 관여하는가'의 시간순으로 읽으면 RAG 구현방안의 Step A~F와 겹친다.

| 단계 | 관여 테이블 | 관계 관점에서 하는 일 |
| --- | --- | --- |
| Step A (조건추출) | `user_profile` → `session_condition` | 프로필을 조회해 프롬프트에 주입하고 LLM 응답을 세션 조건에 기록 |
| Step B/B-1 (검색) | `session_condition` → `national_park_course`, `local_poi` | 세션 조건 컬럼값이 그대로 WHERE 절 파라미터가 됨(FK 관계가 아니라 값 기준 조회) |
| Step C (이동시간) | `session_condition`(출발 좌표, 조회만) | DB를 갱신하지 않음. 지도 API 결과가 곧바로 Step D 입력이 됨. 출발지 → 첫 장소 구간은 `departure_lat`/`departure_lng`를 사용하며 근사치이면 `travel_estimated`·`origin_travel_estimated`에 표시 |
| Step D (Journey Engine) | `group_meta` + 검색결과 → `journey`, `journey_item` | 제약조건을 검증해 헤더·아이템을 확정 저장(`place_name`·`lat`·`lng`는 원천 레코드에서 복사). 확정 즉시 `journey.reason_status`를 PENDING으로 두고 저장·반환 |
| Step E (추천사유) | `national_park_course`/`local_poi`(source) → `journey_item.recommend_reason` | 다형참조로 원본 테이블을 조회해 프롬프트를 구성하고 결과를 journey_item에 기록. 완료되면 `reason_status`를 DONE(실패 시 FAILED)으로 갱신 |
| Step F (여행기) | `photo` → `travel_story` | journey_item으로 그룹화된 사진·메모가 입력, 여행기 본문이 출력 |

국립공원/지역 데이터 테이블이 journey_item과 정식 FK로 묶이지 않는 것은 설계 실수가 아니라 의도적 선택이다(2장 원칙 4). Retrieval 대상과 Generation 결과 사이를 강한 FK로 묶으면 원본이 갱신·삭제될 때마다 이미 확정된 과거 Journey까지 영향을 받는다. 스냅샷 컬럼으로 느슨하게 연결한 것은 '검색 시점의 사실'과 '그 결과로 확정된 과거 기록'을 분리해 다뤄야 한다는 원칙을 관계 설계에도 반영한 것이다.

## 5. F01~F15 기능별 테이블 역할

요구사항정리서의 15개 필수기능을 서비스 생애주기 순서로 정리했다. '관여 단계'는 RAG 구현방안 Step A~F 중 어디에 해당하는지, 또는 순수 규칙 기반인지를 나타낸다.

### 5.1 DISCOVER (F01~F03)

| F-ID | 기능명 | 관련 테이블 | 관여 단계 | 역할 |
| --- | --- | --- | --- | --- |
| F01 | 여행 요구 파악 | `session_condition`, `group_meta` | Step A 출력 | LLM이 자연어에서 뽑은 조건 JSON을 그대로 받아 저장 |
| F02 | 개인화 프로필 | `user_profile`, `user_profile.interests` | Step A 입력 보강 | 재방문 시 이 테이블 값을 Step A 프롬프트에 주입 |
| F03 | 여행 발견 | `theme_card`, `theme_card_item` | Step B-2 폴백 | region이 null일 때, 그리고 조건완화 4단계에서도 후보가 없을 때 조회 |

F01~F03은 아직 Journey가 없는 단계다. 필수 컬럼 누락이나 CHECK 위반이 생기면 Step B 이후 전체가 시작하지 못하므로 단위 테스트(SDP 7.1절)에서 '조건 누락 시 기본값 처리'를 가장 먼저 검증해야 한다.

### 5.2 BUILD (F04~F06)

| F-ID | 기능명 | 관련 테이블 | 관여 단계 | 역할 |
| --- | --- | --- | --- | --- |
| F04 | Journey 자동 생성 | `journey`, `journey_item` | Step B~E 전체 결과물 | 검색·이동시간·순서배치·추천사유가 합쳐진 최종 저장물 |
| F05 | 공식 탐방정보 활용 | `national_park_course.source`, `local_poi.source` | Step B 정렬 기준 | `ORDER BY CASE source ...`로 공단 데이터를 항상 앞에 배치 |
| F06 | 지역 콘텐츠 연계 | `local_poi` | Step B-1 (반경검색) | Journey 좌표 기준 bounding box로 1차 필터 후 지도 API로 정밀화 |

F04는 단일 테이블이 아니라 Step B~E 전체 파이프라인의 결과다. 실패 시점을 진단하려면 앞단인 F05(검색 정렬)·F06(반경 필터)까지 함께 봐야 한다.

### 5.3 JOURNEY (F07~F08)

| F-ID | 기능명 | 관련 테이블 | 관여 단계 | 역할 |
| --- | --- | --- | --- | --- |
| F07 | 이동방식별 일정 | `session_condition.transport`, `group_meta` | Step D 입력 제약 | 이동수단에 따라 Journey Engine의 시간 계산식이 달라짐 |
| F08 | 지도 기반 동선 | `journey_item.travel_time_to_next_min`·`travel_estimated`, `journey_item.lat/lng`, `journey.origin_*`·`return_*` | Step C 결과 저장 | 지도 API가 계산한 구간별 이동시간을 확정 Journey에 반영하고, 지도에는 방문 장소 좌표를 순서대로 이은 직선 동선을 표시(실제 경로 폴리라인은 저장하지 않음, 6장 10번). `travel_estimated`·`origin_travel_estimated`·`return_travel_estimated`가 점선 표시 여부를 결정 |

F07~F08은 LLM이 전혀 관여하지 않는 구간이다(Step C는 지도 API 호출, Step D는 규칙 코드). 이동시간·순서를 LLM에게 계산시키면 환각이 생기므로 RAG 구현방안 5.1절이 코드화를 명시했다. 다만 RAG 구현방안 7장은 F08을 실제 polyline·이동시간 연결로 기술하는데, 지도 API가 돌려주는 경로 좌표는 저장 가능 여부가 불확실해 v3에서는 저장하지 않고 좌표 직선 동선으로 표시한다(6장 10번·13번).

### 5.4 MANAGE (F09~F11)

| F-ID | 기능명 | 관련 테이블 | 관여 단계 | 역할 |
| --- | --- | --- | --- | --- |
| F09 | Journey 협의·수정 | `journey_item`(수정), `journey_edit_log`(edit_type='manual_edit'), `journey_edit_log.reason_codes` | Step B 재실행 + Step E 재호출 | 대체 후보를 다시 검색하고 바뀐 장소의 추천 이유를 다시 생성 |
| F10 | 여행 중 재계획 | `journey_item.is_completed`, `journey_edit_log`(edit_type='replan'), `journey_edit_log.reason_codes` | Step D 부분 재실행 + Step E 재호출 | 완료 구간(is_completed=true)을 고정하고 남은 구간만 재계산. 사유 칩은 `reason_codes`(ReplanReason)로 저장되어 Journey Engine 입력 조정에 쓰임 |
| F11 | 추천 근거 설명 | `journey_item.recommend_reason`/`source`/`source_url` | Step E 출력 | 조건+출처를 근거로 한 설명 문구 |

F09와 F10은 비슷해 보이지만 재검색 범위가 다르다. F09는 사용자가 지목한 슬롯만 바꾸고(부분 Step B 재실행), F10은 완료되지 않은 모든 구간을 다시 계산한다(부분 Step D 재실행). `journey_edit_log.edit_type`으로 구분해 남기지 않으면 파일럿 이후 어느 재계획이 더 자주 발생했는지 분석(SDP 7.4.2 행동지표)이 불가능하다.

### 5.5 RECORD/LEARN (F12~F15)

| F-ID | 기능명 | 관련 테이블 | 관여 단계 | 역할 |
| --- | --- | --- | --- | --- |
| F12 | 저장·불러오기 | `journey`, `user_profile`, `session_condition` | 영속화(AI 비관여) | 로그인 없이도 세션/계정 기준 조회 가능하게 함 |
| F13 | 사진 기반 여행기록 | `photo`, `journey_item`(좌표) | Step F 입력 준비 | EXIF 시간·GPS를 journey_item의 시간·좌표와 비교해 매칭하고 그 결과가 Step F 프롬프트의 원재료가 됨 |
| F14 | AI 여행기 생성 | `travel_story.content` | Step F 출력 | 방문기록만을 근거로 한 여행기 본문 |
| F15 | 평가·행동 수집 | `event_log`, `travel_story.rating`/`reuse_intent` | 분석용(AI 비관여) | 파일럿 6가지 가치 검증의 원천 데이터 |

F13→F14는 매칭 없이는 생성이 근거를 가질 수 없다는 순서 종속이 있다. `photo.match_status='unmatched'` 레코드를 Step F 입력에서 제외하는 필터링이 '방문기록에 없는 사건을 지어내지 않는다'는 제약을 DB 레벨에서 뒷받침한다.

### 5.6 AI 트랙 vs 백엔드 트랙 담당 컬럼

| 트랙 | 주로 다루는 컬럼 |
| --- | --- |
| AI 트랙 | `journey_item.recommend_reason`(F11, Step E), `travel_story.content`(F14, Step F), `theme_card.intro_story`(F03), `session_condition`의 각 컬럼(F01, Step A 출력을 파싱해 채움) |
| 백엔드 트랙 | 그 외 전부. 특히 `journey_item`의 시간·순서 컬럼(`arrival_time`, `departure_time`, `travel_time_to_next_min`)과 원천 레코드에서 복사하는 스냅샷 컬럼(`place_name`, `lat`, `lng`), 인덱스·CHECK 제약, FK 무결성 |

AI 트랙이 손대는 컬럼은 모두 텍스트 생성 결과가 담기는 자리이고, 백엔드 트랙이 손대는 컬럼은 모두 계산·검증 결과가 담기는 자리다. 이는 2장 원칙 3과 대응한다.

## 6. 설계 결정 근거와 버전 이력

### 6.1 버전별 변경

- **v2:** RAG 파이프라인 관점 재검토 결과 `session_condition.food_pref`를 추가해 Step A 조건추출 스키마와의 불일치를 해소했다.
- **v3:** 좌표 스냅샷(`journey_item.lat/lng`), 출발지 좌표(`session_condition.departure_lat/departure_lng`), 장소 적재 키(`provider`, `external_id`), `local_poi.address`를 추가하고 `journey_item`의 (journey_id, seq_no)에 UNIQUE(DEFERRABLE) 제약을 두었다.
- **v4:** 예산·숙박 입력을 빼는 방안을 검토하며 `budget`, `accommodation_needed`, `accommodation_type`을 한때 삭제했으나 요구사항정리서 F01·2.4에 명시되어 있어 유지로 재결정하고 복원했다(입력 화면 D-3a·D-3b 신규 설계). D-4 보완 입력용 `travel_style`, `rest_level`, `refine_text`, 화면 표시용 컬럼(`national_park_course.operating_hours/image_url/description`, `local_poi.image_url/description`, `theme_card.image_url`), `journey`의 출발·귀가 구간·`memo`·`reason_status`, `journey_item.travel_estimated`, `journey_edit_log.reason_codes`를 추가했다.
- **v5:** 요구사항 설계 충족도 분석(2026.09.27)에서 R-4 화면과 스키마가 맞지 않는다고 지적된 `user_profile.interests`를 추가했다. '과거여행 활용'은 컬럼 추가 없이 `event_log`(rating·reuse_intent) 조회로 해소하기로 했다(클래스설계서 CandidateSearchService). '체력(staminaLevel) 반영 불명확'은 DB가 아니라 Journey Engine 입력 DTO(PlanInputDto) 보완 사항이라 이 문서 범위 밖이다.
- **V11(테마 카드 확장):** 테마 카드에 식음·관광 같은 지역 콘텐츠를 담기 위해 `theme_card_course`를 순서·체류시간이 있는 `theme_card_item`(코스 또는 POI 중 하나를 가리킴)으로 대체했다. `theme_card`에는 D-1·D-1a 표시용 `title_emoji`, `summary`, `tags`, `estimated_duration_label`, `difficulty_label`을 추가했다. 이 문서의 필드 수·테이블 대조는 v5 기준이며 V11 이후 `theme_card` 13개, `theme_card_item` 7개로 합계 174개다.
- **V12(테마 카드 시드):** 테마 5종을 적재한다. '느긋한 힐링'만 Figma D-1a 문구와 미니 일정(내장산 전망대코스 → 정원한정식 → 정읍 쌍화차거리)을 담고, 나머지 4종은 목업의 임시 문구·태그를 옮기고, 미니 일정은 실제 `local_poi`·코스 초안(트레킹·사진=덕유산, 가족·역사=내장산)으로 채우고 `region`도 그 권역으로 지정했다. 소개 문구와 두 라벨(소요시간·난이도)은 확정 전이라 임시값 또는 NULL이다. 장소는 `(provider, external_id)`로 찾으며, 찾지 못하면 마이그레이션이 실패한다.
- **V13(테마 카드 문구·사진):** V12가 적용된 DB가 있어 V12를 고치지 않고 값만 갱신했다. 4개 테마 문구에서 '(임시 문구)' 표시를 지우고 `image_url`에 `web/public/images/d1/`의 대표 사진 경로(트레킹·사진·가족·역사)를 채웠다. 스키마 변경은 없다.

### 6.2 설계 판단 15가지 (팀 확인 필요)

아래 항목은 요구사항정리서·SDP·RAG 구현방안·IA 문서 어디에도 확정 근거가 없어 구현 리스크가 가장 적은 방향으로 판단했거나 팀 확인이 필요한 것들이다(9~15번은 v3에서 추가). 팀 논의 후 달라지면 해당 부분만 바꾸면 되고 나머지 스키마는 영향받지 않는다.

| # | 이슈 | 선택한 방향 | 이유 | 바뀌면 영향받는 범위 |
| --- | --- | --- | --- | --- |
| 1 | journey_item의 장소 참조 방식 | `place_type` + `place_ref_id` 다형 참조, DB FK 없음 | 국립공원코스/지역콘텐츠 통합 테이블을 새로 만들면 기존 데이터 이전 비용이 큼 | journey_item 테이블 하나 |
| 2 | 재계획·수정 이력 보관 | `journey_edit_log` 신설 | M-4 '기존 vs 변경' 비교 화면과 F15 분석 근거 확보 | 필요 없으면 이 테이블만 제외 가능 |
| 3 | 단체버스 메타데이터 위치 | `session_condition`과 분리한 `group_meta` | 대다수 세션에 불필요한 컬럼을 두지 않기 위함 | group_meta 테이블 하나 |
| 4 | source/category/status 값 체계 | ENUM 대신 TEXT + CHECK | 파일럿 기간 중 값 추가가 잦을 것으로 예상, ALTER TYPE보다 CHECK 수정이 가벼움 | CHECK 제약 재정의만 필요 |
| 5 | 좌표 처리 | PostGIS 없이 DOUBLE PRECISION + bounding box | 이번 문서들에 PostGIS 도입 근거가 없고 RAG 구현방안 Step B-1 방식으로 파일럿 범위(2개 권역)는 충분 | 좌표 검색 정확도가 부족하면 재검토 필요 |
| 6 | 한글 전문검색(tsvector) 설정 | `to_tsvector('simple', ...)` | 형태소 분석기(pg_bigm 등) 설치를 전제하지 않음 | 검색 품질 부족 시 확장 설치로 대응 가능, 컬럼 구조는 안 바뀜 |
| 7 | 로그인 정책(TBD-008 미확정) | `app_user.user_id`를 게스트 UUID/계정 ID 공용 TEXT로 | F12 '로그인 없이도 조회 가능' 요건 충족 | 정식 로그인 정책이 확정되면 app_user에 인증 관련 컬럼 추가 |
| 8 | 평점·재사용의향 저장 위치 | `travel_story` 컬럼 + `event_log`에도 이벤트 기록 | 조회 편의(story에서 즉시 조회)와 파일럿 행동분석(event_log) 둘 다 필요 | 중복 기록이 부담되면 한쪽으로 통일 가능 |
| 9 | 장소 좌표 스냅샷·출발지 좌표 | `journey_item.lat/lng`는 원천 좌표를 복사(NOT NULL), `session_condition.departure_lat/departure_lng`는 NULL 허용 | 원본 수정·삭제와 무관하게 지도 동선·사진 거리 매칭을 유지하고, Step C가 출발지 → 첫 장소 이동시간을 계산하려면 출발 좌표가 필요 | journey_item, session_condition |
| 10 | 실제 경로(폴리라인) 저장 | 저장하지 않고 좌표 직선 동선으로 표시 | 직선 동선은 저장할 데이터가 없고 지도 API 경로 좌표의 저장 가능 여부가 불확실(13번) | journey_item에 경로 컬럼(예: `route_path_to_next` JSONB) 추가. SQL에 주석 옵션으로 준비 |
| 11 | 장소별 체류시간 | local_poi에 컬럼을 두지 않고 카테고리별 기본값을 코드 설정으로 관리(코스는 `duration_min` 사용) | 지도·공공 API에서 보통 체류시간이 없어 수기 입력 부담이 크고, Journey Engine은 카테고리 기본값과 최소 체류시간으로 충분. 확정값은 `journey_item.duration_min`에 저장 | 필요해지면 local_poi에 NULL 허용 컬럼 1개 추가 |
| 12 | 장소 데이터 적재 키·좌표 확보 | `provider` + `external_id`로 upsert, 좌표는 적재 시점에 확보하고 런타임에는 DB 값을 복사, `local_poi.address` 추가 | 재적재 시 중복을 막고 Journey 생성 중 외부 좌표 조회 호출을 최소화 | 두 원천 테이블과 적재 로직 |
| 13 | 지도 API 결과의 DB 저장 가능 여부(약관 미확정) | 지도 API 확정(6~7주차) 전에 약관으로 확인 | 카카오 개발자 포럼의 카카오 측 답변에서 길찾기·로컬 검색 결과의 DB 저장은 불허로 안내(네이버는 미확인, 약관 원문은 미확인) | 이동시간 저장 방식(`travel_time_to_next_min`), 경로 좌표 저장, local_poi 적재 원천 |
| 14 | `companion` / `suitable_for` 어휘 처리 | 처리 로직이 정해질 때까지 자유 TEXT 유지 | 허용 태그와 매칭 규칙이 미확정이라 CHECK나 별도 테이블로 고정하기에는 이르다. 매칭 로직을 한 곳에 모아 나중에 교체할 수 있게 함 | 두 컬럼과 Step B 매칭 로직 |
| 15 | `journey_item.source`의 NULL 허용 | 현재 NULL 허용(원천 레코드에서 복사) | 원천 테이블의 source가 항상 NOT NULL이라 복사할 값이 항상 있으므로 NOT NULL 전환도 가능(원칙 2와 정합) | journey_item.source, 명세서, SQL |

이 중 1번(다형 참조)과 7번(로그인 정책)이 구현 난이도에 가장 큰 영향을 주므로 AI FOUNDATION·ARCHITECTURE 단계(SDP 3주차 전후)에서 우선 확정하는 것을 권장한다. 지도 API를 확정하기 전에는 13번(지도 API 결과 저장 약관)도 함께 확인해야 한다.

## 7. 명세서와 SQL 대조 결과

테이블명세서v3.pdf의 14개 테이블 전체 필드와 `db_schema_v5.sql`의 컬럼을 대조한 결과는 다음과 같다.

- **컬럼 일치:** 14개 테이블 모두 명세서와 DDL의 컬럼 집합이 일치한다. 누락과 초과는 없다.
- **타입과 Not null:** 불일치가 없다.
- **필드 수:** app_user 3, user_profile 8, session_condition 23, group_meta 6, national_park_course 21, local_poi 19, theme_card 8, theme_card_course 2, journey 21, journey_item 21, journey_edit_log 8, photo 10, travel_story 7, event_log 7이며 합계는 164개다.
- **명세서 원문의 표기 문제(원문 그대로 보존):**
  - `user_profile.interests`의 유효성 조건이 PDF에서 중간에 잘려 있다.
  - `journey.origin_lat`의 유효성 조건에 `departure_la에t서` 오타가 있다.
  - `journey.origin_travel_min`, `return_travel_min`의 컬럼명이 PDF에서 잘려 있다.
  - `journey_item.place_ref_id`의 유효성 조건에 띄어쓰기가 깨진 부분이 있다.
- **설계 설명서의 구버전 안내:** 6장 본문이 `db_schema_v3.sql`, `db_schema_v4.sql`을 최신본으로 안내하는 문구를 포함한다. 현재 최신 스키마는 `db_schema_v5.sql`이다.
- **SQL 주석:** 8장 F-ID 추적 주석에 F02 줄이 중복되어 있다.
- **보류 컬럼:** `journey_item.route_path_to_next`(JSONB)는 지도 API 약관 확인 전까지 주석 처리되어 있고 명세서에도 없다.
