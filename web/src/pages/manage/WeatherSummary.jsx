/*
  M-1 오늘 날씨 카드 (Figma 날씨카드_맑음/흐림/비/눈/조회실패, node 2038:32~2038:64)

  props
  - state: 'loading' | 'ready' | 'error' | 'none'
  - weather: { condition, temperature, maxTemperature, checkedAt }  (ready일 때만, mock 모양)
             실제 JRN-06 모양 { condition, temperatureCelsius }도 그대로 받아요.
             없는 값(최고기온·관측 시각)은 만들지 않고 그 부분만 빼요.
  - attemptedAt: 마지막으로 확인을 시도한 시각 (Date, error일 때)
  - fetchedAt: 화면이 서버에서 받아 온 시각 (Date, 실제 모드). 관측 시각이 아니라서 '불러온 시각'으로 표시해요.
  - onRetry: '다시 확인' 버튼 (없으면 버튼을 숨겨요)
  state 'none': 서버가 weather=null을 준 정상 상태 → '날씨 정보 없음'만 작게 보여줘요(오류 아님).

  실패하면 예전 날씨 값을 최신처럼 보여주지 않아요. 오류 문구와 확인 시도 시각만 보여줘요.
*/
import { useState } from 'react'

// 날씨별 반달이 이미지는 이 맵 한 곳에서 관리해요. (public/images/characters/bandali/)
// condition 값은 mock·화면에서 쓰는 SUNNY / CLOUDY / RAIN / SNOW 4개예요.
// 실제 서버(JourneyWeatherDto)는 맑음을 CLEAR로 보내서 SUNNY와 같은 값으로 이어 줘요.
// 모르는 값이거나 이미지를 못 불러오면 icon(이모지)을 그대로 보여줘요.
const WEATHER_META = {
  SUNNY: { label: '맑음', icon: '☀️', image: '/images/characters/bandali/sunny.png' },
  CLOUDY: { label: '흐림', icon: '☁️', image: '/images/characters/bandali/cloudy.png' },
  RAIN: { label: '비', icon: '🌧️', image: '/images/characters/bandali/rain.png' },
  SNOW: { label: '눈', icon: '❄️', image: '/images/characters/bandali/snow.png' },
}
WEATHER_META.CLEAR = WEATHER_META.SUNNY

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

function WeatherSummary({ state, weather, attemptedAt, fetchedAt, onRetry }) {
  if (state === 'loading') {
    return (
      <section className="m1-weather" aria-label="오늘 날씨">
        <p className="m1-weather-loading">날씨를 확인하는 중이에요.</p>
      </section>
    )
  }

  if (state === 'none') {
    return (
      <section className="m1-weather is-none" aria-label="오늘 날씨">
        <p className="m1-weather-loading">날씨 정보 없음</p>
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
        {onRetry && (
          <button type="button" className="m1-weather-retry" onClick={onRetry}>
            다시 확인
          </button>
        )}
      </section>
    )
  }

  const meta = WEATHER_META[weather.condition] ?? { label: weather.condition, icon: '🌤️', image: null }
  const temperature = weather.temperature ?? weather.temperatureCelsius ?? null
  const tempParts = [
    temperature != null ? `현재 ${temperature}°` : null,
    weather.maxTemperature != null ? `최고 ${weather.maxTemperature}°` : null,
  ].filter(Boolean)

  return (
    <section className="m1-weather" aria-label="오늘 날씨">
      <span className="m1-weather-icon" aria-hidden="true">
        <WeatherIcon key={meta.image} image={meta.image} icon={meta.icon} />
      </span>
      <div className="m1-weather-text">
        <p className="m1-weather-row">
          <strong className="m1-weather-label">{meta.label}</strong>
          {tempParts.length > 0 && <span className="m1-weather-temp">{tempParts.join(' · ')}</span>}
        </p>
        {weather.checkedAt ? (
          <p className="m1-weather-time">오늘 · {formatCheckedAt(weather.checkedAt)} 기준</p>
        ) : (
          fetchedAt && <p className="m1-weather-time">{formatAttempt(fetchedAt)}에 불러온 정보</p>
        )}
      </div>
    </section>
  )
}

export default WeatherSummary
