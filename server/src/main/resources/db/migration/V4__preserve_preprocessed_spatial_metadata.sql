-- CSV supplies plain WKB, while the previous GPKG import stored GeoPackageBinary.
-- Retain this distinction and every CSV preprocessing field without changing table count.
ALTER TABLE public.national_park_boundary
    ADD COLUMN original_geometry_format TEXT NOT NULL DEFAULT 'GeoPackageBinary'
        CHECK (original_geometry_format IN ('GeoPackageBinary','WKB')),
    ADD COLUMN preprocessed_metadata JSONB;
ALTER TABLE public.national_park_trail
    ADD COLUMN original_geometry_format TEXT NOT NULL DEFAULT 'GeoPackageBinary'
        CHECK (original_geometry_format IN ('GeoPackageBinary','WKB')),
    ADD COLUMN preprocessed_metadata JSONB;
ALTER TABLE public.national_park_facility
    ADD COLUMN original_geometry_format TEXT NOT NULL DEFAULT 'GeoPackageBinary'
        CHECK (original_geometry_format IN ('GeoPackageBinary','WKB')),
    ADD COLUMN preprocessed_metadata JSONB;
COMMENT ON COLUMN public.national_park_boundary.original_geometry IS '원본 도형 바이트. original_geometry_format으로 GPKG 헤더 포함 여부 구분';
COMMENT ON COLUMN public.national_park_trail.original_geometry IS '원본 도형 바이트. original_geometry_format으로 GPKG 헤더 포함 여부 구분';
COMMENT ON COLUMN public.national_park_facility.original_geometry IS '원본 도형 바이트. original_geometry_format으로 GPKG 헤더 포함 여부 구분';
COMMENT ON COLUMN public.national_park_boundary.preprocessed_metadata IS '사용자 제공 전처리 CSV의 모든 열 값을 원문 문자열로 보존';
COMMENT ON COLUMN public.national_park_trail.preprocessed_metadata IS '사용자 제공 전처리 CSV의 모든 열 값을 원문 문자열로 보존';
COMMENT ON COLUMN public.national_park_facility.preprocessed_metadata IS '사용자 제공 전처리 CSV의 모든 열 값을 원문 문자열로 보존';
