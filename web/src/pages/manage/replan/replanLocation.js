/*
  M-3 재계획 (실제 모드): '변경안 확인'을 누른 순간의 시각·위치

  - currentTime: 오프셋이 있는 ISO 시각 '2026-10-17T11:50:00+09:00'
      서버(EDT-05)는 서버 시계를 쓰지 않고 이 값으로 일정 날짜·완료 시각을 확인해요.
  - currentLat / currentLng: 브라우저 위치(Geolocation). 서버 필수값이에요.
      권한을 거절하거나 위치를 못 찾으면 ReplanLocationError를 던지고, M-3는 입력을 그대로 둔 채 안내만 보여줘요.
  - EDT-06(적용)에는 여기서 만든 값을 그대로 다시 보내요. (적용할 때 위치를 다시 묻지 않아요)
*/
const LOCATION_TIMEOUT_MS = 10000

export class ReplanLocationError extends Error {
  constructor(code, message) {
    super(message)
    this.name = 'ReplanLocationError'
    this.code = code
  }
}

const MESSAGES = {
  DENIED: '위치 권한이 꺼져 있어 변경안을 만들 수 없어요. 브라우저 설정에서 위치 권한을 허용한 뒤 다시 눌러 주세요.',
  UNSUPPORTED: '이 브라우저에서는 현재 위치를 확인할 수 없어요. 다른 브라우저에서 다시 시도해 주세요.',
  FAILED: '현재 위치를 확인하지 못했어요. 위치 서비스가 켜져 있는지 확인한 뒤 다시 눌러 주세요.',
}

const pad = (value) => String(value).padStart(2, '0')

// 화면 시계 기준 현지 시각 + 오프셋 (toISOString()은 항상 Z라서 직접 만들어요)
export function toOffsetIso(date = new Date()) {
  const offsetMin = -date.getTimezoneOffset()
  const sign = offsetMin >= 0 ? '+' : '-'
  const abs = Math.abs(offsetMin)
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}` +
    `${sign}${pad(Math.floor(abs / 60))}:${pad(abs % 60)}`
  )
}

export function getCurrentPosition() {
  return new Promise((resolve, reject) => {
    if (!navigator.geolocation) {
      reject(new ReplanLocationError('UNSUPPORTED', MESSAGES.UNSUPPORTED))
      return
    }
    navigator.geolocation.getCurrentPosition(
      (position) => resolve({ lat: position.coords.latitude, lng: position.coords.longitude }),
      (error) => {
        const denied = error?.code === 1 // PERMISSION_DENIED
        reject(new ReplanLocationError(denied ? 'DENIED' : 'FAILED', denied ? MESSAGES.DENIED : MESSAGES.FAILED))
      },
      { enableHighAccuracy: false, timeout: LOCATION_TIMEOUT_MS, maximumAge: 60000 },
    )
  })
}

// '변경안 확인' 때 한 번: 위치를 먼저 받고, 그 순간 시각을 찍어요.
export async function captureReplanContext() {
  const { lat, lng } = await getCurrentPosition()
  return { currentTime: toOffsetIso(new Date()), currentLat: lat, currentLng: lng }
}
