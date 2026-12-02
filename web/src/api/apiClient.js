/*
  공통 API 호출 도우미 (Spring Boot 백엔드 연동용)

  mock / 실제 API 전환
  - web/.env.development 의 VITE_USE_MSW 값으로 정해요.
      VITE_USE_MSW=true  → MSW를 켜고, api 파일들은 지금까지처럼 mock 데이터를 돌려줘요 (백엔드 없이 개발)
      VITE_USE_MSW=false → MSW를 켜지 않고, api 파일들이 실제 /api/v1/... 로 요청해요 (Spring Boot 연동)
  - 화면 코드는 mock인지 실제인지 몰라요. 전환은 api 파일 안의 if (USE_MOCK_API) 에서만 해요.
  - 주소는 항상 상대경로(/api/v1/...)로 써요. 개발 중에는 vite.config.js proxy가 localhost:8080으로 넘겨요.

  응답 규약 (API 설계서 01_공통규약)
    성공: { success: true,  data: T,    error: null }
    실패: { success: false, data: null, error: { code, message } }
  apiRequest()가 이 껍데기를 벗겨서 data만 돌려주고, 실패면 ApiError를 던져요.
  → 화면에서 result.success를 매번 검사하지 않아도 돼요.

  로그인 정보 (지금은 프로토타입이라 localStorage에 저장)
    npjourney.accessToken : Bearer 토큰
    npjourney.userId      : 게스트 userId
  TODO(보안·인증 정책 확정 후): 저장 위치(쿠키 등)·만료 처리 다시 정하기 (AT-14)
*/
// 배포 빌드(PROD)에서는 값과 상관없이 항상 실제 API를 써요. (main.jsx의 MSW 조건과 같음)
export const USE_MOCK_API = import.meta.env.DEV && import.meta.env.VITE_USE_MSW === 'true'

export const AUTH_TOKEN_KEY = 'npjourney.accessToken'
export const USER_ID_KEY = 'npjourney.userId'

// 서버 오류 · 네트워크 오류 · 화면 검증 오류를 모두 이 모양으로 던져요
// userFacing: true면 message를 사용자에게 그대로 보여줘도 되는 문구예요
//   (서버가 ApiResultDto error.message로 보낸 업무 오류)
export class ApiError extends Error {
  constructor(message, { code = 'UNKNOWN_ERROR', status = null, details = null, userFacing = false } = {}) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
    this.details = details
    this.userFacing = userFacing
  }
}

export const NETWORK_ERROR_MESSAGE = '서버에 연결하지 못했어요. 잠시 후 다시 시도해 주세요.'

// 서버가 꺼져 있을 때 개발 proxy(vite)는 본문 없이 502를 돌려줘요 → 연결 실패로 봐요
const GATEWAY_STATUSES = [502, 503, 504]

/*
  화면에 보여줄 오류 문구 고르기 (D-3 · D-4 공통)
  1) 서버에 연결하지 못함 → NETWORK_ERROR_MESSAGE
  2) 서버 업무 오류 · 화면 검증 오류 → 그 message
  3) 그 밖의 예상 못 한 오류 → 화면별 fallback 문구
*/
export function getErrorMessage(error, fallback) {
  if (error?.code === 'NETWORK_ERROR') return NETWORK_ERROR_MESSAGE
  if (error?.userFacing && error.message) return error.message
  if (GATEWAY_STATUSES.includes(error?.status)) return NETWORK_ERROR_MESSAGE
  return fallback
}

// localStorage가 막힌 브라우저(사생활 보호 모드 등)에서도 화면이 멈추지 않게 감싸요
function readStorage(key) {
  try {
    return window.localStorage.getItem(key)
  } catch {
    return null
  }
}

function writeStorage(key, value) {
  try {
    if (value == null) window.localStorage.removeItem(key)
    else window.localStorage.setItem(key, value)
  } catch {
    // 저장 못 해도 이번 화면 흐름은 계속 가요
  }
}

export function getAccessToken() {
  return readStorage(AUTH_TOKEN_KEY)
}

export function getStoredUserId() {
  return readStorage(USER_ID_KEY)
}

export function saveAuth({ userId, accessToken }) {
  writeStorage(USER_ID_KEY, userId ?? null)
  writeStorage(AUTH_TOKEN_KEY, accessToken ?? null)
}

export function clearAuth() {
  writeStorage(USER_ID_KEY, null)
  writeStorage(AUTH_TOKEN_KEY, null)
}

async function readBody(response) {
  const text = await response.text()
  if (!text) return null
  try {
    return JSON.parse(text)
  } catch {
    return text
  }
}

function isApiResult(payload) {
  return payload !== null && typeof payload === 'object' && 'success' in payload
}

/*
  apiRequest(path, options)
  - path: '/api/v1/...' 상대경로
  - method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE' (기본 GET)
  - body: 객체를 넘기면 JSON으로 보내요 (없으면 body 없이)
          FormData를 넘기면 multipart로 그대로 보내요(사진 업로드 PHO-01). Content-Type은 브라우저가 정해요.
  - auth: true(기본)면 저장된 accessToken을 Authorization: Bearer ... 로 붙여요.
          공개 API(예: POST /api/v1/users/guest)는 auth: false
  반환: ApiResultDto의 data
*/
export async function apiRequest(path, { method = 'GET', body, auth = true, signal } = {}) {
  const headers = { Accept: 'application/json' }
  const isFormData = typeof FormData !== 'undefined' && body instanceof FormData
  if (body !== undefined && !isFormData) headers['Content-Type'] = 'application/json'
  if (auth) {
    const token = getAccessToken()
    if (token) headers.Authorization = `Bearer ${token}`
  }

  let response
  try {
    response = await fetch(path, {
      method,
      headers,
      body: body === undefined ? undefined : isFormData ? body : JSON.stringify(body),
      signal,
    })
  } catch (error) {
    if (error?.name === 'AbortError') throw error
    throw new ApiError('서버에 연결하지 못했어요.', { code: 'NETWORK_ERROR', details: error })
  }

  const payload = await readBody(response)

  if (isApiResult(payload) && payload.success === false) {
    const serverMessage = payload.error?.message
    throw new ApiError(serverMessage ?? '요청을 처리하지 못했어요.', {
      code: payload.error?.code ?? `HTTP_${response.status}`,
      status: response.status,
      details: payload.error,
      // 5xx 서버 내부 오류 문구는 그대로 보여주지 않고 화면별 공통 문구를 써요
      userFacing: Boolean(serverMessage) && response.status < 500,
    })
  }

  if (!response.ok) {
    throw new ApiError(`요청을 처리하지 못했어요. (HTTP ${response.status})`, {
      code: `HTTP_${response.status}`,
      status: response.status,
      details: payload,
    })
  }

  return isApiResult(payload) ? payload.data : payload
}

// mock 응답이 바로 오면 로딩 화면을 확인하기 어려워서 조금 기다려요 (mock 전용)
export const mockDelay = (ms = 300) => new Promise((resolve) => setTimeout(resolve, ms))
