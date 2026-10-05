-- ============================================================================
-- AI 기반 국립공원 초개인화 여행 매니저 — PostgreSQL DDL 초안 v5
-- 근거 문서: 요구사항정리서(2026.09.14) / SDP(2026.09.14) /
--          RAG구현방안_설계문서(2026.09.17) / IA문서 v1.2(2026.09.21) /
--          화면별 기능정의서(2026.09.21) / 클래스설계서 v1.1(2026.09.21)
-- 기술스택: Spring Boot + Spring AI + PostgreSQL(+tsvector), 벡터DB 미사용
--
-- [v1 → v2 변경사항 — RAG 파이프라인 관점 재검토 결과]
--   - session_condition에 food_pref 컬럼 추가.
--     RAG구현방안 4.3절 Step A(자연어→조건JSON) 프롬프트의 출력 스키마가
--     {region, companion, duration_type, transport, max_walk_level, budget,
--      food_pref}인데, food_pref가 user_profile(지속 프로필)에만 있어
--     "이번 여행에서만 다르게 말한 음식 선호"를 세션 단위로 저장할 곳이
--     없었음. Step A 출력을 그대로 받는 컬럼이 있어야 파이프라인이 어긋나지
--     않으므로 세션 레벨에도 별도로 추가함(지속 프로필과는 별개로 둠 — 반복
--     되면 D-4 신호축적 로직을 통해 user_profile.food_pref로 승격될 수 있음).
--
-- [v2 → v3 변경사항 — 좌표 스냅샷 / 장소 데이터 적재 설계 반영]
--   1. journey_item에 lat, lng 추가 (NOT NULL).
--      place_name과 같은 스냅샷 원칙: 원본(national_park_course/local_poi)이 수정·삭제돼도
--      확정 Journey의 지도 표시(F08), 사진-장소 거리 매칭(F13), 추천사유용 거리 계산이 깨지지 않게 함.
--      두 원천 테이블의 lat/lng가 모두 NOT NULL이므로 스냅샷도 NOT NULL.
--   2. journey_item (journey_id, seq_no) UNIQUE 추가 — DEFERRABLE INITIALLY DEFERRED.
--      F09/F10에서 순서를 교환하거나 뒷 구간을 재배치할 때 트랜잭션 도중의 일시적 중복을 허용하고
--      커밋 시점에 검사한다(JPA의 쓰기 실행 순서에 의존하지 않기 위함).
--   3. session_condition에 departure_lat, departure_lng 추가 (NULL 허용).
--      Step C/D가 '출발지 → 첫 장소' 이동시간을 계산하려면 출발지 좌표가 필요한데,
--      v2에는 departure_point(텍스트)만 있었음.
--   4. national_park_course / local_poi에 provider, external_id 추가 + 부분 UNIQUE 인덱스.
--      데이터 적재(수동 import → 이후 @Scheduled)의 upsert 키. local_poi에는 address도 추가
--      (주소만 있는 조사 데이터의 지오코딩 입력값 + 화면 표시용).
--   5. [보류·주석] journey_item 구간 경로(폴리라인) 컬럼은 활성화하지 않음. journey_item 절 참고.
--   6. local_poi 체류시간 컬럼은 추가하지 않음 — 카테고리별 기본 체류시간을 코드 설정으로 관리.
--
-- [v3 → v4 변경사항 — 조건 입력 제외 결정 및 화면·클래스 설계 정합]
--   1. [v4 재수정으로 철회 — 아래 "v4 재수정" 항목 참조] session_condition에서 budget,
--      accommodation_needed, accommodation_type을 삭제했었으나, 요구사항 정리서 F01·2.4에
--      예산·숙박이 명시되어 있어 그대로 유지하기로 재결정하여 세 컬럼을 복원함.
--   2. session_condition에 travel_style, rest_level, refine_text 추가 — D-4 보완 입력 저장.
--      D-3 폼 값이 우선이며 Step A 결과는 비어 있는 항목만 채운다(ConditionMergePolicy).
--   3. national_park_course에 operating_hours, image_url, description 추가 /
--      local_poi에 image_url, description 추가 / theme_card에 image_url 추가 — 화면 표시용(NULL 허용).
--   4. journey에 출발·귀가 구간 컬럼 추가(origin_name, origin_lat, origin_lng, departure_time,
--      origin_travel_min, origin_travel_estimated, return_travel_min, return_travel_estimated).
--      출발지→첫 장소, 마지막 장소→귀가 이동시간은 journey_item 행이 아니라 헤더에 둔다.
--      예상 귀가 시각 = 마지막 장소 출발시간 + return_travel_min (저장하지 않고 계산).
--   5. journey에 memo(R-1 '오늘 기억하고 싶은 순간'), reason_status(Step E 생성 상태) 추가.
--   6. journey_item에 travel_estimated 추가 — 다음 장소까지 이동시간이 근사치인지(B-5 점선 표시 근거).
--      폴리라인 컬럼은 계속 보류(A안: 좌표 직선 동선 + estimated 플래그).
--   7. journey_edit_log에 reason_codes 추가 — 재계획 사유 코드(ReplanReason 상수 이름, 콤마 구분).
--   8. photo.file_url은 서버가 업로드 파일을 저장한 뒤 발급한 값(컬럼 정의는 변경 없음).
--
-- [v4 → v5 변경사항 — 요구사항 대비 설계 충족도 분석(2026.09.27) 반영]
--   1. user_profile에 interests 추가 — Figma R-4 "관심사" 섹션과 DB 스키마 불일치 해소.
--      요구사항정리서 2.4절 "선호활동"과 3.1절(F02) "관심사"는 이 컬럼으로 통일해 관리한다.
--   2. past_trips 재도입 없음 — 대신 journey_edit_log가 아니라 event_log(rating·reuse_intent)를
--      조회해 낮은 평점 place_ref_id/category를 다음 Journey 후보에서 제외·하향하는 방식으로
--      F15→F02 피드백 루프를 설계(클래스설계서 CandidateSearchService, 표 10.2 참고).
--      이 컬럼 자체를 추가하지 않으므로 DDL 변경은 없다.
--   3. session_condition.budget/accommodation_needed/accommodation_type의 실제 입력 화면으로
--      D-3a(예산 입력)·D-3b(숙박 입력) 신규 스텝을 설계함(화면별 기능정의서·IA 문서 참고).
--      DDL 변경은 없음(v4에서 이미 복원된 컬럼을 그대로 사용).
--
-- [v4 재수정 — 예산·숙박 입력 복원]
--   요구사항 정리서 F01·2.4에 예산·숙박이 명시되어 있어, 입력 제외 결정을 철회하고
--   session_condition에 budget, accommodation_needed, accommodation_type을 다시 추가함
--   (컬럼 정의는 v3와 동일). 이에 따라 Journey Engine의 "1박2일이면 숙박 후보를 자동으로
--   1곳 포함시키는" 대체 규칙은 취소하고, 숙박 포함 여부는 다시 accommodation_needed 값을
--   그대로 따른다(RAG구현방안 설계문서·SDP 등 문서에도 동일하게 반영 필요).
--
-- [v3 추가 확인 필요 — 외부 지도 API 결과의 DB 저장 가능 여부]
--   카카오 개발자 포럼의 카카오 측 답변 기준으로 카카오 길찾기·로컬 검색 결과는 DB 저장이 불허된다.
--   (네이버는 확인하지 못함.) 지도 API 최종 선택(6~7주차) 전에 아래를 약관으로 확인할 것:
--     - 이동시간(journey_item.travel_time_to_next_min)을 API 응답값으로 저장해도 되는지
--     - 폴리라인(경로 좌표)을 저장해도 되는지
--     - 장소 검색·지오코딩 결과(좌표, 상호명)를 local_poi에 적재해도 되는지
--
-- [팀 확인 필요 — 아직 문서상 미확정인 설계 판단]
--   1. journey_item의 장소 참조: place_type + place_ref_id 다형 참조로 구현
--      (national_park_course / local_poi 어느 쪽인지는 place_type으로 구분,
--       DB 레벨 FK 제약은 걸지 않음 — 애플리케이션에서 검증)
--   2. 재계획/수정 이력(journey_edit_log)을 보관하는 것으로 설계 —
--      필요 없다고 판단되면 이 테이블만 제외해도 나머지 스키마는 그대로 동작
--   3. 단체버스 메타데이터는 session_condition과 분리된 1:1 테이블(group_meta)
--   4. source/category/status 등은 ENUM 대신 TEXT+CHECK로 구현
--      (파일럿 기간 중 값 추가가 잦을 것으로 예상 — ALTER TYPE보다 가벼움)
--   5. 좌표는 PostGIS 없이 DOUBLE PRECISION + bounding box 방식
--   6. 한글 형태소 분석기(pg_bigm 등) 미설치 가정 → to_tsvector('simple', ...)
--      실제 검색 품질이 부족하면 pg_bigm/pgroonga 확장 도입 검토
--   7. 로그인 정책(TBD-008) 미확정 → app_user.user_id는 게스트 세션 UUID와
--      정식 계정 식별자를 모두 담을 수 있는 TEXT로 설계
-- ============================================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto; -- gen_random_uuid() 사용

-- updated_at 자동 갱신용 공용 트리거 함수
CREATE OR REPLACE FUNCTION set_updated_at()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ============================================================================
-- 1. 사용자 공통 (F12 — 로그인 없이도 조회 가능해야 함)
-- ============================================================================

-- 게스트 세션 식별자 또는 향후 정식 계정 식별자를 모두 담는 얇은 테이블.
-- 회원가입 없이도 서비스를 체험할 수 있어야 한다는 요구사항(F12)을
-- FK 무결성을 유지하면서 충족하기 위한 최소 테이블.
CREATE TABLE app_user (
    user_id     TEXT PRIMARY KEY,           -- 게스트: UUID 문자열 / 회원: 계정 식별자
    is_guest    BOOLEAN NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- ============================================================================
-- 2. 개인화 프로필 — "지속적으로 기억할 것" (F02)
-- ============================================================================

CREATE TABLE user_profile (
    user_id        TEXT PRIMARY KEY REFERENCES app_user(user_id) ON DELETE CASCADE,
    stamina_level   TEXT CHECK (stamina_level IN ('가볍게', '보통', '적극적')),
    travel_style    TEXT,     -- 예: '힐링,체험,사진' — 콤마구분 태그(팀 표기규칙 통일 필요, RAG문서 12.4)
    food_pref       TEXT,
    mobility_pref   TEXT CHECK (mobility_pref IN ('자차', '대중교통', '단체버스')),
    interests       TEXT,     -- v5 추가: 콤마구분 태그(역사,문화,사진 등). Figma R-4 "관심사" 섹션과 매핑
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
-- 비고: RAG구현방안 원안의 past_trips(TEXT/JSON) 컬럼은 아래 journey 테이블이
--       생기면서 "WHERE user_id = :user_id" 조회로 대체 가능해 컬럼에서 제외함(정규화).
--       v5: 과거 여행 선호 반영은 이 컬럼을 되살리는 대신 event_log(rating·reuse_intent)
--       조회로 구현한다(클래스설계서 CandidateSearchService 참고).

CREATE TRIGGER trg_user_profile_updated_at
    BEFORE UPDATE ON user_profile
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- ============================================================================
-- 3. 세션 조건 — "이번 여행에서만 달라지는 것" (F01)
-- ============================================================================

CREATE TABLE session_condition (
    session_id          TEXT PRIMARY KEY,   -- 게스트도 세션 단위로 즉시 생성 가능
    user_id             TEXT REFERENCES app_user(user_id) ON DELETE SET NULL, -- 게스트 최초 진입 시 NULL 허용
    theme_id            BIGINT,             -- F03 테마 카드로 시작한 경우(FK는 5번 섹션에서 추가)
    region              TEXT CHECK (region IN ('내장산', '덕유산')),
    purpose             TEXT,               -- F01의 '목적' 자유 서술 또는 테마명
    companion           TEXT,               -- 혼자/친구연인/부모님/단체/유아가족 등 (문서 간 표기 상이, 자유텍스트로 둠)
    food_pref           TEXT,               -- v2 추가: RAG구현방안 Step A 조건추출 스키마의 food_pref와 1:1 대응
                                             -- (이번 여행 한정 음식 선호 — user_profile.food_pref와는 별개)
    date                DATE,
    duration_type       TEXT CHECK (duration_type IN ('당일', '1박2일')),
    departure_point     TEXT,               -- 출발지 (예: '전주시 덕진구')
    departure_lat       DOUBLE PRECISION,   -- v3 추가: 출발지 좌표. 프론트 장소검색에서 선택한 값을 우선 사용,
    departure_lng       DOUBLE PRECISION,   --          없으면 백엔드가 지오코딩해 채움(실패 시 NULL)
    available_time_start TIME,
    available_time_end   TIME,
    transport           TEXT CHECK (transport IN ('자차', '대중교통', '단체버스')),
    max_walk_level      TEXT CHECK (max_walk_level IN ('쉬움', '보통', '어려움')), -- 보행량 슬라이더
    budget              INTEGER,            -- v4 재수정으로 복원(요구사항 정리서 F01·2.4). 한때 삭제했다가 되돌림
    accommodation_needed BOOLEAN NOT NULL DEFAULT FALSE, -- v4 재수정으로 복원
    accommodation_type  TEXT,               -- v4 재수정으로 복원
    travel_style        TEXT,               -- v4 추가: D-4 이번 여행 한정 성향 태그(예: '사진,한적'). user_profile.travel_style과 같은 어휘, 콤마 구분
    rest_level          TEXT CHECK (rest_level IN ('보통', '자주')), -- v4 추가: D-4 '휴식은 자주' 칩
    refine_text         TEXT,               -- v4 추가: D-4 자유 텍스트 원문(선택)
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_session_condition_user_id ON session_condition(user_id);

-- 단체버스 하위 입력 — D-3c 보완 (F07)
CREATE TABLE group_meta (
    session_id          TEXT PRIMARY KEY REFERENCES session_condition(session_id) ON DELETE CASCADE,
    gather_point        TEXT,
    parking_available   BOOLEAN,
    expected_headcount  INTEGER,
    needs_group_meal    BOOLEAN NOT NULL DEFAULT FALSE,
    needs_reservation   BOOLEAN NOT NULL DEFAULT FALSE
);

-- ============================================================================
-- 4. 국립공원 코스 & 지역 콘텐츠 (F05, F06) — RAG구현방안 3.1절 원안 기반
-- ============================================================================

CREATE TABLE national_park_course (
    course_id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    park_name     TEXT NOT NULL CHECK (park_name IN ('내장산', '덕유산')),
    region        TEXT NOT NULL CHECK (region IN ('정읍', '무주')),
    course_name   TEXT NOT NULL,
    difficulty    TEXT NOT NULL CHECK (difficulty IN ('쉬움', '보통', '어려움')),
    distance_km   REAL,
    duration_min  INTEGER,
    slope_type    TEXT CHECK (slope_type IN ('평지', '완경사', '급경사')),
    lat           DOUBLE PRECISION NOT NULL,   -- 탐방로 대표 좌표 = 탐방 시작점(입구)로 통일(팀 확정 필요)
    lng           DOUBLE PRECISION NOT NULL,
    facilities    TEXT,               -- 예: '주차장, 화장실, 매점'
    restrictions  TEXT,               -- 통제/안전/입산 관련 짧은 공지
    operating_hours TEXT,             -- v4 추가: 이용시간 텍스트(B-5 카드 표시용)
    image_url     TEXT,               -- v4 추가: 표시용 대표 이미지 URL(D-1a·B-5). 이용범위 확인 필요
    description   TEXT,               -- v4 추가: 표시용 소개글. 원천 데이터의 소개를 그대로 사용(AI 생성 금지)
    provider      TEXT NOT NULL DEFAULT 'MANUAL', -- v3 추가: 적재 경로(예: 'KNPS_FILE','TEAM_SHEET','MANUAL')
    external_id   TEXT,               -- v3 추가: 원천 시스템의 식별자(upsert 키). 없으면 NULL
    source        TEXT NOT NULL CHECK (source IN ('PLAN_A_공단', 'PLAN_B_공공', 'PLAN_B_팀조사')),
    source_url    TEXT,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    search_vector tsvector GENERATED ALWAYS AS (to_tsvector('simple', coalesce(course_name, ''))) STORED
);

CREATE INDEX idx_npc_filter ON national_park_course(park_name, difficulty, slope_type);
CREATE INDEX idx_npc_search ON national_park_course USING GIN(search_vector);
CREATE UNIQUE INDEX uq_npc_provider_external ON national_park_course(provider, external_id)
    WHERE external_id IS NOT NULL;   -- v3: 재적재 시 중복 방지(upsert 기준)

CREATE TABLE local_poi (
    poi_id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    region        TEXT NOT NULL CHECK (region IN ('정읍', '무주')),
    category      TEXT NOT NULL CHECK (category IN ('식음', '관광', '체험', '숙박', '상권')),
    name          TEXT NOT NULL,
    address       TEXT,               -- v3 추가: 도로명/지번 주소(지오코딩 입력값, 화면 표시용)
    tags          TEXT,               -- 예: '한식, 가족식당, 평지주차' (허용 태그 목록 팀 사전정의 필요, RAG문서 12.4)
    lat           DOUBLE PRECISION NOT NULL,
    lng           DOUBLE PRECISION NOT NULL,
    business_hours TEXT,
    price_level   SMALLINT CHECK (price_level BETWEEN 1 AND 3),
    suitable_for  TEXT,               -- 예: '고령자, 유아, 단체' 동반유형 태그
    image_url     TEXT,               -- v4 추가: 표시용 대표 이미지 URL(B-2·B-3·B-5). 이용범위 확인 필요
    description   TEXT,               -- v4 추가: 표시용 소개글(B-3). 원천 데이터의 소개를 그대로 사용(AI 생성 금지)
    provider      TEXT NOT NULL DEFAULT 'MANUAL', -- v3 추가: 적재 경로(예: 'TOURAPI','DATA_GO_KR','TEAM_SHEET','MANUAL')
    external_id   TEXT,               -- v3 추가: 원천 시스템의 식별자(upsert 키). 없으면 NULL
    source        TEXT NOT NULL CHECK (source IN ('PLAN_A_공단', 'PLAN_B_공공', 'PLAN_B_팀조사')),
    source_url    TEXT,
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    search_vector tsvector GENERATED ALWAYS AS (
                      to_tsvector('simple', coalesce(name, '') || ' ' || coalesce(tags, ''))
                  ) STORED
);

CREATE INDEX idx_local_poi_region_category ON local_poi(region, category);
CREATE INDEX idx_local_poi_coords ON local_poi(lat, lng);          -- bounding box 1차 필터(Step B-1)
CREATE INDEX idx_local_poi_search ON local_poi USING GIN(search_vector);
CREATE UNIQUE INDEX uq_local_poi_provider_external ON local_poi(provider, external_id)
    WHERE external_id IS NOT NULL;   -- v3: 재적재 시 중복 방지(upsert 기준)

-- ============================================================================
-- 5. 테마 카드 — 목적지 미정 사용자 대상 (F03)
-- ============================================================================

CREATE TABLE theme_card (
    theme_id     BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    theme_name   TEXT NOT NULL,             -- 예: '혼자 힐링', '아이와 걷기 좋은 당일코스'
    region       TEXT CHECK (region IN ('내장산', '덕유산')), -- 특정 권역 전용이 아니면 NULL
    intro_story  TEXT,                      -- D-1a 감성 스토리 문구(생성형 AI로 보강되는 필드)
    mini_timeline TEXT,                     -- 예: '탐방 40분 → 지역 한정식 → 전통찻집' (표시용 요약)
    image_url    TEXT,                      -- v4 추가: 카드 대표 이미지 URL(D-1·D-1a)
    sort_order   INTEGER NOT NULL DEFAULT 0,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- theme_card와 national_park_course의 매핑(팀이 사전 큐레이션)
CREATE TABLE theme_card_course (
    theme_id   BIGINT NOT NULL REFERENCES theme_card(theme_id) ON DELETE CASCADE,
    course_id  BIGINT NOT NULL REFERENCES national_park_course(course_id) ON DELETE CASCADE,
    PRIMARY KEY (theme_id, course_id)
);

ALTER TABLE session_condition
    ADD CONSTRAINT fk_session_condition_theme
    FOREIGN KEY (theme_id) REFERENCES theme_card(theme_id) ON DELETE SET NULL;

-- ============================================================================
-- 6. Journey — 파이프라인 최종 결과물 (F04, F07, F08)
-- ============================================================================

CREATE TABLE journey (
    journey_id    UUID PRIMARY KEY DEFAULT gen_random_uuid(), -- URL(/journey/:journeyId)에 노출되므로 UUID
    user_id       TEXT REFERENCES app_user(user_id) ON DELETE SET NULL,
    session_id    TEXT REFERENCES session_condition(session_id) ON DELETE SET NULL,
    region        TEXT NOT NULL CHECK (region IN ('내장산', '덕유산')),
    title         TEXT,               -- 예: '부모님과 함께하는 편안한 하루 / 내장산 국립공원 당일여행'
    status        TEXT NOT NULL DEFAULT '계획중' CHECK (status IN ('계획중', '진행중', '종료')), -- R-3 3탭
    duration_type TEXT CHECK (duration_type IN ('당일', '1박2일')),
    transport     TEXT CHECK (transport IN ('자차', '대중교통', '단체버스')),
    start_date    DATE,
    -- v4 추가: 출발·귀가 구간(journey_item 행이 아니라 헤더에 둔다). 귀가지는 출발지로 가정.
    origin_name             TEXT,                       -- 출발지 이름 스냅샷(세션 삭제 후에도 유지)
    origin_lat              DOUBLE PRECISION,           -- 출발지 좌표 스냅샷(session_condition.departure_lat에서 복사)
    origin_lng              DOUBLE PRECISION,
    departure_time          TIMESTAMPTZ,                -- Step D가 정한 출발 시각
    origin_travel_min       INTEGER,                    -- 출발지 → 첫 장소 이동시간(분, Step C)
    origin_travel_estimated BOOLEAN NOT NULL DEFAULT FALSE, -- TRUE이면 근사치(B-5 점선)
    return_travel_min       INTEGER,                    -- 마지막 장소 → 귀가지 이동시간(분). 예상 귀가 시각 = 마지막 장소 출발시간 + 이 값
    return_travel_estimated BOOLEAN NOT NULL DEFAULT FALSE,
    memo          TEXT,               -- v4 추가: R-1 '오늘 기억하고 싶은 순간'(Step F 입력에 포함)
    reason_status TEXT NOT NULL DEFAULT 'DONE'
                       CHECK (reason_status IN ('PENDING', 'DONE', 'FAILED')), -- v4 추가: Step E 추천 이유 생성 상태(후속 실행 중 PENDING)
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_journey_user_id ON journey(user_id);
CREATE INDEX idx_journey_status ON journey(status);

CREATE TRIGGER trg_journey_updated_at
    BEFORE UPDATE ON journey
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- Journey 상세 일정 — 일정표(B-1) 카드 하나가 이 테이블의 한 행
CREATE TABLE journey_item (
    item_id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journey_id          UUID NOT NULL REFERENCES journey(journey_id) ON DELETE CASCADE,
    seq_no              INTEGER NOT NULL,        -- 방문 순서
    place_type          TEXT NOT NULL CHECK (place_type IN ('park_course', 'local_poi')),
    place_ref_id        BIGINT NOT NULL,         -- place_type에 따라 national_park_course.course_id
                                                  -- 또는 local_poi.poi_id를 가리킴 (DB 레벨 FK 미지정 — 앱에서 검증)
    place_name          TEXT NOT NULL,           -- 표시용 비정규화 스냅샷(원본 삭제/변경에도 화면 안정성 유지)
    lat                 DOUBLE PRECISION NOT NULL, -- v3 추가: 좌표 스냅샷(place_name과 동일 원칙). 원천 테이블 lat/lng 복사
    lng                 DOUBLE PRECISION NOT NULL, --   지도 직선 동선(F08), 사진 거리 매칭(F13)에 사용
    category            TEXT NOT NULL CHECK (category IN ('탐방', '식음', '관광', '체험', '숙박', '상권')), -- B-4 배지
    arrival_time        TIMESTAMPTZ,
    departure_time      TIMESTAMPTZ,
    duration_min        INTEGER,
    travel_time_to_next_min INTEGER,             -- 다음 장소까지 이동시간(Step C 지도API 결과). 마지막 장소는 NULL, 귀가 구간은 journey.return_travel_min
    travel_estimated    BOOLEAN NOT NULL DEFAULT FALSE, -- v4 추가: TRUE이면 위 이동시간이 근사치(B-5 점선 표시 근거)
    is_completed        BOOLEAN NOT NULL DEFAULT FALSE, -- F10 재계획 시 완료 구간 고정 판단 기준
    recommend_reason     TEXT,                    -- Step E 생성 문구 (F11)
    source              TEXT CHECK (source IN ('PLAN_A_공단', 'PLAN_B_공공', 'PLAN_B_팀조사')),
    source_url          TEXT,
    added_via           TEXT NOT NULL DEFAULT 'initial'
                             CHECK (added_via IN ('initial', 'local_add', 'edit', 'replan')), -- 추적성(B-3/M-2/M-3 구분)
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- v3: (journey_id, seq_no) UNIQUE 제약이 같은 컬럼의 인덱스 역할까지 하므로 별도 일반 인덱스는 두지 않음.
-- DEFERRABLE INITIALLY DEFERRED: 순서 교환/재배치 중 일시적 중복을 허용하고 커밋 시점에 검사.
ALTER TABLE journey_item
    ADD CONSTRAINT uq_journey_item_seq UNIQUE (journey_id, seq_no) DEFERRABLE INITIALLY DEFERRED;

-- [보류 — 옵션] 구간 경로(폴리라인) 저장.
--   기본 방침: 지도에는 journey_item의 (lat, lng)를 seq_no 순으로 잇는 직선 동선을 그린다 → 저장할 데이터가 없음.
--   v4: 실제 경로 표시 여부(A안 직선 동선 / B안 조회 시 API 호출 / C안 저장)는 약관 확인 후 결정(TBD-013).
--   지도 API가 돌려준 경로 좌표를 저장하는 컬럼이므로, 선택한 API 약관에서 저장이 허용됨을 확인한 뒤에만 활성화할 것.
--   (카카오 길찾기는 카카오 측 답변상 저장 불허.) 활성화 시: NULL이면 프론트가 직선으로 대체.
--   형식: [[lat,lng],[lat,lng],...] — 이 아이템에서 '다음 아이템'까지의 구간. 마지막 아이템은 NULL.
--   before/after_snapshot(journey_edit_log)에는 이 컬럼을 포함하지 않는다(용량).
-- ALTER TABLE journey_item ADD COLUMN route_path_to_next JSONB;

CREATE TRIGGER trg_journey_item_updated_at
    BEFORE UPDATE ON journey_item
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 수정(F09)·재계획(F10) 이력 — M-4 "기존 vs 변경 제안" 비교 근거 + 분석용
CREATE TABLE journey_edit_log (
    log_id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journey_id      UUID NOT NULL REFERENCES journey(journey_id) ON DELETE CASCADE,
    edit_type       TEXT NOT NULL CHECK (edit_type IN ('manual_edit', 'replan', 'local_add')),
    reason_text     TEXT,               -- M-3 자유입력/사유 칩 텍스트
    reason_codes    TEXT,               -- v4 추가: 재계획 사유 코드(ReplanReason 상수 이름, 콤마 구분. 예: 'REDUCE_WALK,ADD_REST')
    before_snapshot JSONB,              -- 영향받은 구간의 변경 전 journey_item 스냅샷(v3: lat/lng 포함)
    after_snapshot  JSONB,              -- 변경 후 스냅샷
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_journey_edit_log_journey_id ON journey_edit_log(journey_id);

-- ============================================================================
-- 7. 기록 및 학습 (F12~F15)
-- ============================================================================

-- 사진 기반 여행기록 (F13)
CREATE TABLE photo (
    photo_id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journey_id      UUID NOT NULL REFERENCES journey(journey_id) ON DELETE CASCADE,
    journey_item_id BIGINT REFERENCES journey_item(item_id) ON DELETE SET NULL, -- 매칭된 장소 (실패 시 NULL)
    file_url        TEXT NOT NULL,        -- v4: 서버가 업로드 파일(multipart)을 저장한 뒤 발급한 URL
    taken_at        TIMESTAMPTZ,          -- EXIF 촬영시간
    gps_lat         DOUBLE PRECISION,     -- EXIF GPS (없을 수 있음)
    gps_lng         DOUBLE PRECISION,
    match_status    TEXT NOT NULL DEFAULT 'unmatched'
                         CHECK (match_status IN ('auto', 'manual', 'unmatched')),
    memo            TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_photo_journey_id ON photo(journey_id);

-- AI 여행기 + 평가 (F14, F15 일부)
CREATE TABLE travel_story (
    story_id      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    journey_id    UUID NOT NULL UNIQUE REFERENCES journey(journey_id) ON DELETE CASCADE,
    content       TEXT NOT NULL,          -- Step F 생성 결과(사용자 수정 가능)
    rating        SMALLINT CHECK (rating BETWEEN 1 AND 5),
    reuse_intent  BOOLEAN,                -- "다시 이용하고 싶나요?"
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TRIGGER trg_travel_story_updated_at
    BEFORE UPDATE ON travel_story
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- 행동/평가 이벤트 로그 (F15) — 파일럿 6가지 가치 분석의 원천 데이터
CREATE TABLE event_log (
    event_id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id     TEXT REFERENCES app_user(user_id) ON DELETE SET NULL,
    session_id  TEXT REFERENCES session_condition(session_id) ON DELETE SET NULL,
    journey_id  UUID REFERENCES journey(journey_id) ON DELETE SET NULL,
    event_type  TEXT NOT NULL,           -- 예: 'journey_saved','local_poi_viewed','story_rated','replan_requested' 등
    payload     JSONB,                   -- 이벤트별 부가 데이터(자유 스키마)
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_event_log_journey_id ON event_log(journey_id);
CREATE INDEX idx_event_log_event_type ON event_log(event_type);

-- ============================================================================
-- 8. F-ID ↔ 테이블 추적 매핑 (주석 — 실제 스키마 오브젝트 아님)
-- ============================================================================
-- F01 session_condition(D-3 폼 값 우선, D-4 travel_style/rest_level), group_meta
-- F02 user_profile(interests 포함)
-- F02 user_profile
-- F03 theme_card, theme_card_course
-- F04 journey, journey_item
-- F05 national_park_course.source, local_poi.source
-- F06 local_poi
-- F07 session_condition.transport, group_meta
-- F08 journey_item(travel_time_to_next_min, travel_estimated, lat/lng — 좌표 직선 동선), journey(origin_*, return_*)
-- F09 journey_item(수정), journey_edit_log(edit_type='manual_edit')
-- F10 journey_item(is_completed 기준 재계획), journey_edit_log(edit_type='replan')
-- F11 journey_item.recommend_reason / source / source_url, journey.reason_status
-- F12 journey, user_profile, session_condition
-- F13 photo (gps_lat/gps_lng ↔ journey_item.lat/lng 거리 비교)
-- F14 travel_story.content, journey.memo
-- F15 event_log, travel_story.rating/reuse_intent
-- ============================================================================
