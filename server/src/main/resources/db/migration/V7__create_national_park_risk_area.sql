-- New data entity: disaster-risk districts, not a course or a geometry-bearing facility.
-- Existing tables and their names/types/lengths are unchanged.
CREATE TABLE public.national_park_risk_area (
    risk_area_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    boundary_id BIGINT REFERENCES public.national_park_boundary(boundary_id) ON DELETE SET NULL,
    park_name TEXT NOT NULL CHECK (park_name IN ('내장산','덕유산')),
    district_name TEXT NOT NULL CHECK (btrim(district_name)<>''),
    location_text TEXT NOT NULL,
    facility_name TEXT NOT NULL,
    risk_factors TEXT NOT NULL,
    signboard_installation INTEGER CHECK (signboard_installation>=0),
    max_daily_visitors INTEGER CHECK (max_daily_visitors>=0),
    planned_evacuees INTEGER CHECK (planned_evacuees>=0),
    evacuation_place TEXT,
    rescue_resources TEXT,
    control_facilities TEXT,
    park_assignment_method TEXT,
    park_assignment_basis TEXT,
    park_reference_file TEXT,
    provider TEXT NOT NULL,
    source TEXT NOT NULL DEFAULT 'PLAN_B_공공',
    source_dataset TEXT NOT NULL,
    dataset_reference_date DATE NOT NULL,
    source_url TEXT,
    source_row_number INTEGER NOT NULL CHECK (source_row_number>0),
    quality_flags JSONB NOT NULL CHECK (jsonb_typeof(quality_flags)='array'),
    source_record JSONB NOT NULL,
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_park_risk_source_row UNIQUE(provider,source_dataset,source_row_number)
);
CREATE INDEX idx_park_risk_area_park_district
    ON public.national_park_risk_area(park_name,district_name);
CREATE INDEX idx_park_risk_area_boundary
    ON public.national_park_risk_area(boundary_id);

COMMENT ON TABLE public.national_park_risk_area IS '국립공원 재난위험지구 전처리 원자료. 현재 통제정보나 실시간 경보로 간주하지 않음';
COMMENT ON COLUMN public.national_park_risk_area.location_text IS '원문 위치 설명. 미확인 좌표 문자열을 수치 위경도로 해석하지 않음';
COMMENT ON COLUMN public.national_park_risk_area.signboard_installation IS 'CSV 원문 정수 값. 단위나 코드 의미를 임의로 추정하지 않음';
COMMENT ON COLUMN public.national_park_risk_area.source_record IS 'CSV 20개 열 전체를 원문 문자열로 보존';
COMMENT ON COLUMN public.national_park_risk_area.park_assignment_basis IS '사용자 전처리본의 공원 배정 근거 원문';
COMMENT ON COLUMN public.national_park_risk_area.boundary_id IS '공원명이 정확히 일치하는 경계가 하나일 때만 연결';
