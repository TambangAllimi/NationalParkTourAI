/*
  M-1 오늘 날씨 카드 (Figma 날씨카드_맑음/흐림/비/눈/조회실패, node 2038:32~2038:64)

  props
  - state: 'loading' | 'ready' | 'error'
  - weather: { condition, temperature, maxTemperature, checkedAt }  (ready일 때만)
  - attemptedAt: 마지막으로 확인을 시도한 시각 (Date, error일 때)
  - onRetry: '다시 확인' 버튼

  실패하면 예전 날씨 값을 최신처럼 보여주지 않아요. 오류 문구와 확인 시도 시각만 보여줘요.
*/
// TODO: 반달이 날씨 이미지(맑음·흐림·비·눈)가 생기면 icon 대신 이미지로 바꿔요.
const WEATHER_META = {
  SUNNY: { label: '맑음', icon: '☀️' },
  CLOUDY: { label: '흐림', icon: '☁️' },
  RAIN: { label: '비', icon: '🌧️' },
  SNOW: { label: '눈', icon: '❄️' },
}

// '2026-10-24T10:45:00+09:00' → '오전 10:45' (서버가 준 현지 시각 그대로)
function formatCheckedAt(dateTime) {
  const hour = Number(dateTime.slice(11, 13))
  const minute = dateTime.slice(14, 16)
  return formatClock(hour, minute)
}

function formatClock(hour, minute) {
  const period = hour < 12 ? '오전' : '오후'
  const hour12 = hour % 12 === 0 ? 12 : hour % 12
  return `${period} ${hour12}:${minute}`
}

function formatAttempt(date) {
  return formatClock(date.getHours(), String(date.getMinutes()).padStart(2, '0'))
}

function WeatherSummary({ state, weather, attemptedAt, onRetry }) {
  if (state === 'loading') {
    return (
      <section className="m1-weather" aria-label="오늘 날씨">
        <p className="m1-weather-loading">날씨를 확인하는 중이에요.</p>
      </section>
    )
  }

  if (state === 'error' || !weather) {
    return (
      <section className="m1-weather is-error" aria-label="오늘 날씨">
        <span className="m1-weather-icon" aria-hidden="true">
          ⚠️
        </span>
        <div className="m1-weather-text">
          <p className="m1-weather-error" role="alert">
            날씨 정보를 불러오지 못했어요
          </p>
          {attemptedAt && (
            <p className="m1-weather-time">확인 시도 · {formatAttempt(attemptedAt)}</p>
          )}
        </div>
        <button type="button" className="m1-weather-retry" onClick={onRetry}>
          다시 확인
        </button>
      </section>
    )
  }

  const meta = WEATHER_META[weather.condition] ?? { label: weather.condition, icon: '🌤️' }

  return (
    <section className="m1-weather" aria-label="오늘 날씨">
      <span className="m1-weather-icon" aria-hidden="true">
        {meta.icon}
      </span>
      <div className="m1-weather-text">
        <p className="m1-weather-row">
          <strong className="m1-weather-label">{meta.label}</strong>
          <span className="m1-weather-temp">
            현재 {weather.temperature}° · 최고 {weather.maxTemperature}°
          </span>
        </p>
        <p className="m1-weather-time">오늘 · {formatCheckedAt(weather.checkedAt)} 기준</p>
      </div>
    </section>
  )
}

export default WeatherSummary
