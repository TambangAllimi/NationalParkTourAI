-- Schema migration: put in server/src/main/resources/db/migration.
-- Flyway applies this after the existing V1; do not run manually with psql.
-- nx/ny are KMA grid indices, not latitude/longitude.
-- All base/forecast dates and times represent Korea Standard Time.
CREATE TABLE public.weather_forecast (
    weather_forecast_id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    base_date DATE NOT NULL,
    base_time TIME(0) WITHOUT TIME ZONE NOT NULL,
    category TEXT NOT NULL CHECK (btrim(category) <> ''),
    fcst_date DATE NOT NULL,
    fcst_time TIME(0) WITHOUT TIME ZONE NOT NULL,
    fcst_value TEXT NOT NULL CHECK (btrim(fcst_value) <> ''),
    nx INTEGER NOT NULL CHECK (nx > 0),
    ny INTEGER NOT NULL CHECK (ny > 0),
    imported_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_weather_forecast_issue_grid_category
        UNIQUE (base_date, base_time, nx, ny, fcst_date, fcst_time, category)
);

CREATE INDEX idx_weather_forecast_grid_target_latest
    ON public.weather_forecast
       (nx, ny, fcst_date, fcst_time, base_date DESC, base_time DESC);

COMMENT ON TABLE public.weather_forecast IS '기상청 격자별 예보 원천 데이터. 발표 시각과 예보 시각을 구분해 보관';
COMMENT ON COLUMN public.weather_forecast.base_date IS '발표일(KST), 원본 baseDate';
COMMENT ON COLUMN public.weather_forecast.base_time IS '발표시각(KST), 원본 baseTime';
COMMENT ON COLUMN public.weather_forecast.category IS '기상 요소 코드: TMP, SKY, PTY 등';
COMMENT ON COLUMN public.weather_forecast.fcst_date IS '예보 대상일(KST), 원본 fcstDate';
COMMENT ON COLUMN public.weather_forecast.fcst_time IS '예보 대상시각(KST), 원본 fcstTime';
COMMENT ON COLUMN public.weather_forecast.fcst_value IS '예보 원문 값. 강수없음·1mm 미만 등 문자형 값 포함';
COMMENT ON COLUMN public.weather_forecast.nx IS '기상청 격자 X 좌표';
COMMENT ON COLUMN public.weather_forecast.ny IS '기상청 격자 Y 좌표';
COMMENT ON COLUMN public.weather_forecast.imported_at IS '이 행의 최근 CSV 적재 시각';
