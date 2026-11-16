-- Keep national_park_course, its primary key, existing column names/types and references.
-- The CSV has no region/entrance coordinates. Missing values must remain NULL.
ALTER TABLE public.national_park_course
    ALTER COLUMN region DROP NOT NULL,
    ALTER COLUMN lat DROP NOT NULL,
    ALTER COLUMN lng DROP NOT NULL,
    ADD COLUMN distance_type TEXT,
    ADD COLUMN transport TEXT,
    ADD COLUMN itinerary_type TEXT,
    ADD COLUMN start_point TEXT,
    ADD COLUMN end_point TEXT,
    ADD COLUMN via_points TEXT,
    ADD COLUMN parking_name TEXT,
    ADD COLUMN course_class TEXT,
    ADD COLUMN course_type TEXT,
    ADD COLUMN source_dataset TEXT,
    ADD COLUMN dataset_reference_date DATE;

COMMENT ON COLUMN public.national_park_course.region IS '실제 코스 지역. 원본 미제공 시 NULL이며 공원명만으로 추정하지 않음';
COMMENT ON COLUMN public.national_park_course.lat IS '탐방 시작점 위도. 원본 미제공 시 NULL이며 대표점으로 대체하지 않음';
COMMENT ON COLUMN public.national_park_course.lng IS '탐방 시작점 경도. 원본 미제공 시 NULL이며 대표점으로 대체하지 않음';
COMMENT ON COLUMN public.national_park_course.distance_type IS 'CSV distance_type 원문';
COMMENT ON COLUMN public.national_park_course.transport IS 'CSV transport 원문';
COMMENT ON COLUMN public.national_park_course.itinerary_type IS 'CSV itinerary_type 원문';
COMMENT ON COLUMN public.national_park_course.start_point IS 'CSV 시작점 명칭. 빈 값은 NULL';
COMMENT ON COLUMN public.national_park_course.end_point IS 'CSV 종료점 명칭. 빈 값은 NULL';
COMMENT ON COLUMN public.national_park_course.via_points IS 'CSV 경유지 원문';
COMMENT ON COLUMN public.national_park_course.parking_name IS 'CSV 주차장명 원문';
COMMENT ON COLUMN public.national_park_course.course_class IS 'CSV course_class 원문';
COMMENT ON COLUMN public.national_park_course.course_type IS 'CSV course_type 원문';
COMMENT ON COLUMN public.national_park_course.source_dataset IS '출처 데이터셋 이름';
COMMENT ON COLUMN public.national_park_course.dataset_reference_date IS '출처 데이터셋 기준일';
