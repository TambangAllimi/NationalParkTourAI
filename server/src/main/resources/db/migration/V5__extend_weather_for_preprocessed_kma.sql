-- Flyway migration: extend the existing table; do not create another weather table.
ALTER TABLE public.weather_forecast
    ADD COLUMN provider TEXT NOT NULL DEFAULT 'KMA',
    ADD COLUMN service_type TEXT NOT NULL DEFAULT 'legacy',
    ADD COLUMN region TEXT,
    ADD COLUMN base_datetime TIMESTAMPTZ,
    ADD COLUMN request_base_datetime TIMESTAMPTZ,
    ADD COLUMN valid_datetime TIMESTAMPTZ,
    ADD COLUMN category_name TEXT,
    ADD COLUMN value_type TEXT,
    ADD COLUMN value_numeric NUMERIC,
    ADD COLUMN value_code TEXT,
    ADD COLUMN value_label TEXT,
    ADD COLUMN unit TEXT,
    ADD COLUMN forecast_interval_min INTEGER,
    ADD COLUMN source_url TEXT,
    ADD COLUMN source_file TEXT,
    ADD COLUMN source_item_index INTEGER,
    ADD COLUMN retrieved_at TIMESTAMPTZ,
    ADD COLUMN quality_flags JSONB,
    ADD COLUMN source_record JSONB;

-- Retain meaningful timestamps for legacy data until the separate replacement runs.
UPDATE public.weather_forecast SET
    base_datetime=(base_date+base_time) AT TIME ZONE 'Asia/Seoul',
    valid_datetime=(fcst_date+fcst_time) AT TIME ZONE 'Asia/Seoul';

-- The same category/grid/timestamps may occur in different KMA services.
ALTER TABLE public.weather_forecast
    DROP CONSTRAINT uq_weather_forecast_issue_grid_category;
ALTER TABLE public.weather_forecast
    ADD CONSTRAINT uq_weather_forecast_issue_grid_category
    UNIQUE(provider,service_type,region,base_date,base_time,nx,ny,fcst_date,fcst_time,category);
ALTER TABLE public.weather_forecast
    ADD CONSTRAINT uq_weather_forecast_source_record
    UNIQUE(provider,service_type,region,source_file,source_item_index);

CREATE INDEX idx_weather_region_service_time
    ON public.weather_forecast(region,service_type,valid_datetime,base_datetime DESC);
CREATE INDEX idx_weather_grid_service_time
    ON public.weather_forecast(nx,ny,service_type,valid_datetime,base_datetime DESC);

COMMENT ON COLUMN public.weather_forecast.source_record IS '사용자 CSV 22개 열의 원문 문자열 전체';
COMMENT ON COLUMN public.weather_forecast.fcst_value IS '원본 value_raw. 실황과 예보 값을 service_type으로 구분';
COMMENT ON COLUMN public.weather_forecast.base_datetime IS '응답에 기록된 발표/실황 기준시각';
COMMENT ON COLUMN public.weather_forecast.request_base_datetime IS 'API 요청 기준시각. 응답 기준시각과 다를 수 있어 별도 보존';
COMMENT ON COLUMN public.weather_forecast.valid_datetime IS '기상 값의 대상시각. 예보와 실황의 구분은 service_type 사용';
COMMENT ON COLUMN public.weather_forecast.quality_flags IS 'CSV의 품질 표기 원문을 JSON 배열로 보존';
