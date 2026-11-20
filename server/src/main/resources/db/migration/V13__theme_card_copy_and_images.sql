-- 테마 카드 4종(트레킹·사진·가족·역사)의 '(임시 문구)' 표시를 지우고 대표 사진 경로를 채운다.
-- V12는 이미 적용된 DB가 있어 수정하지 않고 값만 갱신한다. 테마는 자동 증가 ID가 아니라 이름으로 찾는다.
-- 사진 파일: web/public/images/d1/ (프런트 정적 경로)
--   '느긋한 힐링'은 V12에서 theme_healing.png로 이미 채웠다.

-- 1. 문구에서 '(임시 문구) ' 표시만 제거 (본문은 그대로)
UPDATE theme_card
SET summary     = REPLACE(summary,     '(임시 문구) ', ''),
    intro_story = REPLACE(intro_story, '(임시 문구) ', '')
WHERE summary LIKE '(임시 문구)%' OR intro_story LIKE '(임시 문구)%';

-- 2. 대표 사진
UPDATE theme_card SET image_url = '/images/d1/theme_tracking.png' WHERE theme_name = '가벼운 트레킹';
UPDATE theme_card SET image_url = '/images/d1/theme_photo.png'    WHERE theme_name = '사진 명소 산책';
UPDATE theme_card SET image_url = '/images/d1/theme_family.png'   WHERE theme_name = '가족과 함께';
UPDATE theme_card SET image_url = '/images/d1/theme_history.png'  WHERE theme_name = '역사·문화 탐방';
