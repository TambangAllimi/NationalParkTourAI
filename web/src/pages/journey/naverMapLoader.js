/*
  네이버 Maps JavaScript SDK(v3) 불러오기 — B-1 일정 지도 전용

  - Client ID: 로컬 Vite 환경 변수 VITE_NAVER_MAP_CLIENT_ID (NCP 콘솔 Maps 애플리케이션의 Client ID)
    네이버 '장소 검색'용 자격 정보와는 다른 값이에요. 여기에는 지도(Web Dynamic Map) Client ID만 넣어요.
  - 스크립트는 화면에서 처음 필요할 때 한 번만 넣고, 그 뒤로는 같은 결과를 재사용해요.
  - 실패로 보는 경우 (B-1은 이때 B-5 대체 지도를 보여줘요)
      NO_CLIENT_ID   환경 변수가 비어 있음
      LOAD_FAILED    스크립트를 못 받음(네트워크 등)
      TIMEOUT        LOAD_TIMEOUT_MS 안에 naver.maps가 준비되지 않음
      AUTH_FAILED    Client ID·서비스 URL 인증 실패 (SDK가 window.navermap_authFailure를 불러요)
    인증 실패는 스크립트가 다 받아진 뒤에 따로 알려올 수 있어서 onNaverMapAuthFailure로도 들을 수 있어요.
*/
export const NAVER_MAP_CLIENT_ID = (import.meta.env.VITE_NAVER_MAP_CLIENT_ID ?? '').trim()

const SDK_URL = 'https://oapi.map.naver.com/openapi/v3/maps.js'
const LOAD_TIMEOUT_MS = 10000

let loadPromise = null
let authFailed = false
const authListeners = new Set()

export class NaverMapError extends Error {
  constructor(code, message) {
    super(message)
    this.name = 'NaverMapError'
    this.code = code
  }
}

export function isNaverMapAuthFailed() {
  return authFailed
}

// 인증 실패를 들을 함수 등록. 돌려주는 함수를 부르면 해제돼요.
export function onNaverMapAuthFailure(listener) {
  authListeners.add(listener)
  return () => authListeners.delete(listener)
}

function handleAuthFailure() {
  authFailed = true
  authListeners.forEach((listener) => listener())
}

export function loadNaverMaps() {
  if (!NAVER_MAP_CLIENT_ID) {
    return Promise.reject(new NaverMapError('NO_CLIENT_ID', '지도 Client ID가 설정되지 않았어요.'))
  }
  if (authFailed) {
    return Promise.reject(new NaverMapError('AUTH_FAILED', '지도 인증에 실패했어요.'))
  }
  if (window.naver?.maps?.Map) return Promise.resolve(window.naver.maps)
  if (loadPromise) return loadPromise

  // SDK가 인증 실패 때 부르는 전역 함수 (이름은 SDK가 정해요)
  window.navermap_authFailure = handleAuthFailure

  loadPromise = new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = `${SDK_URL}?ncpKeyId=${encodeURIComponent(NAVER_MAP_CLIENT_ID)}`
    script.async = true

    const fail = (error) => {
      window.clearTimeout(timer)
      script.remove()
      loadPromise = null // 다음에 화면에 다시 들어오면 새로 시도해요
      reject(error)
    }
    const timer = window.setTimeout(
      () => fail(new NaverMapError('TIMEOUT', '지도를 불러오는 시간이 너무 오래 걸려요.')),
      LOAD_TIMEOUT_MS,
    )

    script.onload = () => {
      window.clearTimeout(timer)
      if (authFailed) {
        reject(new NaverMapError('AUTH_FAILED', '지도 인증에 실패했어요.'))
      } else if (window.naver?.maps?.Map) {
        resolve(window.naver.maps)
      } else {
        fail(new NaverMapError('LOAD_FAILED', '지도 스크립트가 올바르지 않아요.'))
      }
    }
    script.onerror = () => fail(new NaverMapError('LOAD_FAILED', '지도 스크립트를 불러오지 못했어요.'))

    document.head.appendChild(script)
  })

  return loadPromise
}
