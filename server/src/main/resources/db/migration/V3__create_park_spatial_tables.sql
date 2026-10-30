-- Apply with Flyway after V1 and V2. No PostGIS extension or Docker image change.
-- EPSG:4326 GeoJSON is for map display; original GPKG geometry bytes retain source Z/M.
CREATE TABLE public.national_park_boundary (
    boundary_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    provider TEXT NOT NULL DEFAULT 'KNPS_FILE',
    source TEXT NOT NULL DEFAULT 'PLAN_A_공단',
    source_name TEXT NOT NULL DEFAULT '국립공원공단',
    source_file TEXT NOT NULL,
    source_layer TEXT NOT NULL,
    source_fid BIGINT NOT NULL,
    park_name TEXT,
    park_code TEXT,
    source_attributes JSONB NOT NULL,
    original_geometry BYTEA NOT NULL,
    original_srid INTEGER NOT NULL,
    geometry_geojson JSONB NOT NULL,
    geometry_srid INTEGER NOT NULL DEFAULT 4326 CHECK (geometry_srid=4326),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_park_boundary_source UNIQUE(provider,source_file,source_layer,source_fid)
);
CREATE INDEX idx_park_boundary_name ON public.national_park_boundary(park_name);

CREATE TABLE public.national_park_trail (
    trail_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    boundary_id BIGINT REFERENCES public.national_park_boundary(boundary_id) ON DELETE SET NULL,
    course_id BIGINT REFERENCES public.national_park_course(course_id) ON DELETE SET NULL,
    provider TEXT NOT NULL DEFAULT 'KNPS_FILE',
    source TEXT NOT NULL DEFAULT 'PLAN_A_공단',
    source_name TEXT NOT NULL DEFAULT '국립공원공단',
    source_file TEXT NOT NULL,
    source_layer TEXT NOT NULL,
    source_fid BIGINT NOT NULL,
    park_name TEXT,
    park_code TEXT,
    trail_name TEXT,
    section_name TEXT,
    source_attributes JSONB NOT NULL,
    original_geometry BYTEA NOT NULL,
    original_srid INTEGER NOT NULL,
    geometry_geojson JSONB NOT NULL,
    geometry_srid INTEGER NOT NULL DEFAULT 4326 CHECK (geometry_srid=4326),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_park_trail_source UNIQUE(provider,source_file,source_layer,source_fid)
);
CREATE INDEX idx_park_trail_name ON public.national_park_trail(park_name,trail_name);
CREATE INDEX idx_park_trail_boundary ON public.national_park_trail(boundary_id);
CREATE INDEX idx_park_trail_course ON public.national_park_trail(course_id);

CREATE TABLE public.national_park_facility (
    facility_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    boundary_id BIGINT REFERENCES public.national_park_boundary(boundary_id) ON DELETE SET NULL,
    poi_id BIGINT REFERENCES public.local_poi(poi_id) ON DELETE SET NULL,
    provider TEXT NOT NULL DEFAULT 'KNPS_FILE',
    source TEXT NOT NULL DEFAULT 'PLAN_A_공단',
    source_name TEXT NOT NULL DEFAULT '국립공원공단',
    source_file TEXT NOT NULL,
    source_layer TEXT NOT NULL,
    source_fid BIGINT NOT NULL,
    park_name TEXT,
    facility_name TEXT,
    facility_type TEXT,
    facility_subtype TEXT,
    address TEXT,
    lat DOUBLE PRECISION,
    lng DOUBLE PRECISION,
    source_attributes JSONB NOT NULL,
    original_geometry BYTEA NOT NULL,
    original_srid INTEGER NOT NULL,
    geometry_geojson JSONB NOT NULL,
    geometry_srid INTEGER NOT NULL DEFAULT 4326 CHECK (geometry_srid=4326),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_park_facility_source UNIQUE(provider,source_file,source_layer,source_fid)
);
CREATE INDEX idx_park_facility_park_type ON public.national_park_facility(park_name,facility_subtype);
CREATE INDEX idx_park_facility_boundary ON public.national_park_facility(boundary_id);
CREATE INDEX idx_park_facility_poi ON public.national_park_facility(poi_id);

COMMENT ON TABLE public.national_park_boundary IS '공식 공간정보의 공원경계 전체 원본과 지도용 도형';
COMMENT ON TABLE public.national_park_trail IS '공식 탐방로 원본. 서비스 코스와 구별하며 확인 가능한 기존 코스에만 연결';
COMMENT ON TABLE public.national_park_facility IS '공식 시설물 전체 원본. 기존 local_poi에 맞는 일부 시설은 poi_id로 연결';
COMMENT ON COLUMN public.national_park_boundary.original_geometry IS 'GeoPackageBinary 전체 원본(헤더, EPSG:3857 도형 및 원본 Z/M 포함)';
COMMENT ON COLUMN public.national_park_trail.original_geometry IS 'GeoPackageBinary 전체 원본(헤더, EPSG:3857 도형 및 원본 Z/M 포함)';
COMMENT ON COLUMN public.national_park_facility.original_geometry IS 'GeoPackageBinary 전체 원본(헤더, EPSG:3857 도형 및 원본 Z/M 포함)';
COMMENT ON COLUMN public.national_park_boundary.geometry_geojson IS 'EPSG:4326의 2차원 GeoJSON. 경도,위도 순';
COMMENT ON COLUMN public.national_park_trail.geometry_geojson IS 'EPSG:4326의 2차원 GeoJSON. 경도,위도 순';
COMMENT ON COLUMN public.national_park_facility.geometry_geojson IS 'EPSG:4326의 2차원 GeoJSON. 경도,위도 순';
