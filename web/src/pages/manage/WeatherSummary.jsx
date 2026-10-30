/*
  M-1 오늘 날씨 카드 (Figma 날씨카드_맑음/흐림/비/눈/조회실패, node 2038:32~2038:64)

  props
  - state: 'loading' | 'ready' | 'error'
  - weather: { condition, temperature, maxTemperature, checkedAt }  (ready일 때만)
  - attemptedAt: 마지막으로 확인을 시도한 시각 (Date, error일 때)
  - onRetry: '다시 확인' 버튼

  실패하면 예전 날씨 값을 최신처럼 보여주지 않아요. 오류 문구와 확인 시도 시각만 보여줘요.
*/
import { useState } from 'react'

// 날씨별 반달이 이미지는 이 맵 한 곳에서 관리해요. (public/images/characters/bandali/)
// condition 값은 mock·화면에서 쓰는 SUNNY / CLOUDY / RAIN / SNOW 4개예요.
// 모르는 값이거나 이미지를 못 불러오면 icon(이모지)을 그대로 보여줘요.
const WEATHER_META = {
  SUNNY: { label: '맑음', icon: '☀️', image: '/images/characters/bandali/sunny.png' },
  CLOUDY: { label: '흐림', icon: '☁️', image: '/images/characters/bandali/cloudy.png' },
  RAIN: { label: '비', icon: '🌧️', image: '/images/characters/bandali/rain.png' },
  SNOW: { label: '눈', icon: '❄️', image: '/images/characters/bandali/snow.png' },
}

// 반달이 이미지 → 실패하면 이모지 아이콘
function WeatherIcon({ image, icon }) {
  const [failed, setFailed] = useState(false)
  if (image && !failed) {
    return <img className="m1-weather-image" src={image} alt="" onError={() => setFailed(true)} />
  }
  return icon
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

  const meta = WEATHER_META[weather.condition] ?? { label: weather.condition, icon: '🌤️', image: null }

  return (
    <section className="m1-weather" aria-label="오늘 날씨">
      <span className="m1-weather-icon" aria-hidden="true">
        <WeatherIcon key={meta.image} image={meta.image} icon={meta.icon} />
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
