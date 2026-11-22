-- 테마 카드(F03)의 일정 구성에 식음·관광 같은 지역 콘텐츠(local_poi)를 포함할 수 있게 확장한다.
-- 기존 theme_card_course(국립공원 코스 전용, 순서·체류시간 없음)를 순서 있는 theme_card_item으로 대체한다.
-- 근거: Figma D-1a '미니 일정 미리보기'는 탐방·식음·관광이 섞인 01→02→03 순서 목록이고 장소별 체류시간을 보여준다.

-- 1. theme_card: D-1·D-1a 화면 표시용 컬럼 (모두 NULL 허용, 값은 팀이 사전 큐레이션)
ALTER TABLE theme_card
    ADD COLUMN title_emoji              TEXT,   -- D-1a 제목 옆 이모지(예: '🌿')
    ADD COLUMN summary                  TEXT,   -- D-1 카드의 한 줄 설명. D-1a 상세 스토리(intro_story)와 문구가 다르다
    ADD COLUMN tags                     TEXT,   -- 카드 칩 태그, 콤마 구분(예: '조각공원 길,단풍 탐방로,휴식 공간'). local_poi.tags와 같은 방식
    ADD COLUMN estimated_duration_label TEXT,   -- D-1a '예상 소요시간' 표시 문구(예: '약 5시간'). API 설계서 AT-19
    ADD COLUMN difficulty_label         TEXT CHECK (difficulty_label IN ('쉬움', '보통', '어려움')); -- D-1a '난이도'

-- 2. theme_card_item: 테마의 순서 있는 일정 구성(코스 또는 지역 콘텐츠 중 정확히 하나를 가리킨다)
CREATE TABLE theme_card_item (
    item_id      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    theme_id     BIGINT  NOT NULL REFERENCES theme_card(theme_id) ON DELETE CASCADE,
    seq_no       INTEGER NOT NULL CHECK (seq_no >= 1),                    -- 미니 일정 순서(01, 02, 03)
    place_type   TEXT    NOT NULL CHECK (place_type IN ('park_course', 'local_poi')), -- journey_item.place_type과 같은 값
    course_id    BIGINT  REFERENCES national_park_course(course_id) ON DELETE CASCADE,
    poi_id       BIGINT  REFERENCES local_poi(poi_id) ON DELETE CASCADE,
    stay_minutes INTEGER CHECK (stay_minutes > 0),                        -- '체류 약 40분'. NULL이면 화면에서 숨김
    CONSTRAINT ck_theme_card_item_place CHECK (
        (place_type = 'park_course' AND course_id IS NOT NULL AND poi_id IS NULL)
     OR (place_type = 'local_poi'   AND poi_id    IS NOT NULL AND course_id IS NULL)
    ),
    CONSTRAINT uq_theme_card_item_seq UNIQUE (theme_id, seq_no)
);

-- 3. 기존 매핑 이전: 테마별로 course_id 순서대로 seq_no를 매기고 체류시간은 코스 소요시간을 그대로 쓴다.
INSERT INTO theme_card_item (theme_id, seq_no, place_type, course_id, stay_minutes)
SELECT tcc.theme_id,
       ROW_NUMBER() OVER (PARTITION BY tcc.theme_id ORDER BY tcc.course_id),
       'park_course',
       tcc.course_id,
       CASE WHEN npc.duration_min > 0 THEN npc.duration_min END   -- 0 이하는 CHECK 위반이라 NULL 처리
FROM theme_card_course tcc
JOIN national_park_course npc ON npc.course_id = tcc.course_id;

-- 4. 대체된 테이블 제거
DROP TABLE theme_card_course;
