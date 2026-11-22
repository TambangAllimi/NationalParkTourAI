-- 테마 카드 5종 시드(F03). 원본: web/src/mocks/data/themeDetails.js, web/src/pages/HomePage.jsx, Figma D-1·D-1a.
-- 선행: V8(참조 데이터 적재)·V11(theme_card_item). 장소는 자동 증가 ID가 아니라 (provider, external_id)로 찾는다.
--
-- 범위
--   '느긋한 힐링'만 Figma D-1a 문구·미니 일정 그대로다.
--   나머지 4개(트레킹·사진·가족·역사)는 목업의 임시 문구와 태그를 옮기고, 미니 일정은 실제 local_poi·코스에서 골랐다.
--   소개 문구와 태그는 임시값이라 팀 확정 시 교체하고, 예상 소요시간·난이도 라벨은 근거가 없어 비워 둔다(화면에서 숨겨짐).
--   미니 일정의 장소가 한 권역에 모여 있으므로 region도 그 권역으로 채웠다(NULL이면 프런트가 시작을 막는다).
--
-- 값 선택 메모(팀 확인 필요)
--   image_url: 프런트 정적 경로(web/public/images/d1/). 사진이 없는 테마는 NULL.
--   미니 일정 01 '내장산국립공원 탐방' → 내장산 '전망대코스'(쉬움, 1.81km). 화면에는 코스명이 그대로 나온다.
--   미니 일정 02 '정읍 산채한정식'은 local_poi에 같은 이름이 없어 내장산 입구의 '정원한정식'(TOURAPI, 산나물 한정식 소개글 있음)으로 대체했다.
--   stay_minutes(40·60·50분)는 Figma D-1a 값이며 코스 duration_min(50분)과는 별개다.
--   나머지 4개 테마의 장소·체류시간은 초안이다. 코스는 duration_min 그대로(향적봉 1코스만 20분이라 40분), 장소는 설명문이 있는 TOURAPI 항목을
--   코스 입구에서 가까운 순(대부분 반경 2km 안, 정읍시립박물관 4.6km)으로 골랐고, 체류시간은 임의 추정이다.

-- 이미 같은 이름의 테마가 있으면 중복 삽입 대신 실패시킨다.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM theme_card
               WHERE theme_name IN ('느긋한 힐링', '가벼운 트레킹', '사진 명소 산책', '가족과 함께', '역사·문화 탐방')) THEN
        RAISE EXCEPTION 'V12 시드: 같은 이름의 theme_card가 이미 있습니다. 중복 적재를 막기 위해 중단합니다.';
    END IF;
END $$;

INSERT INTO theme_card
    (theme_name, title_emoji, region, summary, intro_story, image_url, tags,
     estimated_duration_label, difficulty_label, sort_order)
VALUES
    ('느긋한 힐링', '🌿', '내장산',
     '서두르지 않고, 가을 숲의 결을 따라 머무는 여행',
     '많이 걷지 않아도 괜찮은 완경사 길을 천천히 걸으며 풍경을 만나요. 조용한 찻집에서 여유롭게 하루를 마무리해요.',
     '/images/d1/theme_healing.png', '조각공원 길,단풍 탐방로,휴식 공간',
     '약 5시간', '쉬움', 1),
    ('가벼운 트레킹', NULL, '덕유산',
     '(임시 문구) 무리 없는 코스로 숲길을 걷는 여행',
     '(임시 문구) 무리 없는 코스로 숲길을 걷는 여행',
     NULL, '탐방로 입구,전망대',
     NULL, NULL, 2),
    ('사진 명소 산책', NULL, '덕유산',
     '(임시 문구) 계절 풍경을 사진으로 남기는 여행',
     '(임시 문구) 계절 풍경을 사진으로 남기는 여행',
     NULL, '포토 스팟,계곡',
     NULL, NULL, 3),
    ('가족과 함께', NULL, '내장산',
     '(임시 문구) 아이와 어르신도 편하게 즐기는 여행',
     '(임시 문구) 아이와 어르신도 편하게 즐기는 여행',
     NULL, '평탄한 길,쉼터',
     NULL, NULL, 4),
    ('역사·문화 탐방', NULL, '내장산',
     '(임시 문구) 사찰과 문화유산을 둘러보는 여행',
     '(임시 문구) 사찰과 문화유산을 둘러보는 여행',
     NULL, '사찰,문화유산',
     NULL, NULL, 5);

-- 미니 일정: '느긋한 힐링' 01 탐방 → 02 식음 → 03 관광, 나머지 테마는 아래 주석 참고
CREATE TEMP TABLE seed_theme_item (
    theme_name   TEXT,
    seq_no       INTEGER,
    place_type   TEXT,
    provider     TEXT,
    external_id  TEXT,
    stay_minutes INTEGER
) ON COMMIT DROP;

INSERT INTO seed_theme_item VALUES
    ('느긋한 힐링', 1, 'park_course', 'DATA_GO_KR', 'DATA_GO_KR:15165516:e0205a7bb0f7d3103b546a545f246dcf', 40), -- 내장산 전망대코스
    ('느긋한 힐링', 2, 'local_poi',   'TOURAPI',    '133222',  60),                                            -- 정원한정식
    ('느긋한 힐링', 3, 'local_poi',   'TOURAPI',    '2047242', 50),                                            -- 정읍 쌍화차거리
    -- 가벼운 트레킹(덕유산): 구천동 어사길 코스(쉬움) → 청기와한식 → 인월담
    ('가벼운 트레킹', 1, 'park_course', 'DATA_GO_KR', 'DATA_GO_KR:15165516:694ef158d508eb583025c3e955d65da8', 90),
    ('가벼운 트레킹', 2, 'local_poi',   'TOURAPI',    '1590658', 60),
    ('가벼운 트레킹', 3, 'local_poi',   'TOURAPI',    '2606128', 40),
    -- 사진 명소 산책(덕유산): 설천봉 → 향적봉 1코스 → 정원산책(전망 카페)
    ('사진 명소 산책', 1, 'local_poi',   'TOURAPI',    '2704644', 30),
    ('사진 명소 산책', 2, 'park_course', 'DATA_GO_KR', 'DATA_GO_KR:15165516:1b28bc471281e3fca24af1a0811c9608', 40),
    ('사진 명소 산책', 3, 'local_poi',   'TOURAPI',    '2877560', 60),
    -- 가족과 함께(내장산): 자연관찰로코스(쉬움) → 명인관(산나물 한정식) → 내장산 생태탐방원
    ('가족과 함께', 1, 'park_course', 'DATA_GO_KR', 'DATA_GO_KR:15165516:05dd8e81794908fd0df3fe5441e2a7eb', 80),
    ('가족과 함께', 2, 'local_poi',   'TOURAPI',    '1608666', 60),
    ('가족과 함께', 3, 'local_poi',   'TOURAPI',    '3403800', 60),
    -- 역사·문화 탐방(내장산): 내장사 → 벽련암 → 한국관(토속 한정식) → 정읍시립박물관
    ('역사·문화 탐방', 1, 'local_poi',   'TOURAPI',    '126343',  40),
    ('역사·문화 탐방', 2, 'local_poi',   'TOURAPI',    '252597',  30),
    ('역사·문화 탐방', 3, 'local_poi',   'TOURAPI',    '133572',  60),
    ('역사·문화 탐방', 4, 'local_poi',   'TOURAPI',    '4071803', 60);

INSERT INTO theme_card_item (theme_id, seq_no, place_type, course_id, poi_id, stay_minutes)
SELECT t.theme_id, s.seq_no, s.place_type, c.course_id, p.poi_id, s.stay_minutes
FROM seed_theme_item s
JOIN theme_card t ON t.theme_name = s.theme_name
LEFT JOIN national_park_course c
       ON s.place_type = 'park_course' AND c.provider = s.provider AND c.external_id = s.external_id
LEFT JOIN local_poi p
       ON s.place_type = 'local_poi' AND p.provider = s.provider AND p.external_id = s.external_id;

-- 찾지 못한 장소가 있으면(CHECK 위반 또는 누락) 조용히 넘어가지 않고 실패시킨다.
DO $$
DECLARE
    expected INTEGER;
    actual   INTEGER;
BEGIN
    SELECT count(*) INTO expected FROM seed_theme_item;
    SELECT count(*) INTO actual
    FROM theme_card_item i JOIN theme_card t ON t.theme_id = i.theme_id
    WHERE t.theme_name IN (SELECT theme_name FROM seed_theme_item);
    IF actual <> expected THEN
        RAISE EXCEPTION 'V12 시드: 미니 일정 % 건 중 % 건만 적재됨. local_poi/national_park_course 적재 여부를 확인하세요.', expected, actual;
    END IF;
END $$;
