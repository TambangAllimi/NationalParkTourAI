import { ApiError, USE_MOCK_API, apiRequest, getAccessToken, getStoredUserId, mockDelay, saveAuth } from './apiClient.js'

/*
  USR-01 게스트 사용자 생성
  POST /api/v1/users/guest   body 없음, Authorization 없음
  → data: { userId, guest, accessToken }

  세션·Journey API를 부르기 직전에 ensureGuestSession()으로 토큰이 있는지만 확인해요.
  (로그인 없이 '게스트로 둘러보기'를 고른 사람도 이 흐름으로 이용해요.)
  TODO(AT-14): 토큰 만료·정식 계정 전환 정책이 정해지면 401 처리(토큰 지우고 다시 발급 등)를 추가해요.
*/
export async function createGuestSession() {
  const data = await apiRequest('/api/v1/users/guest', { method: 'POST', auth: false })
  saveAuth({ userId: data?.userId, accessToken: data?.accessToken })
  return data
}

// 같은 순간에 두 번 불려도 게스트는 한 번만 만들어요
let pendingGuest = null

/*
  토큰이 없을 때만 게스트를 1회 발급받아요.
  mock 모드에서는 서버를 부르지 않아요(null 반환).
*/
export async function ensureGuestSession() {
  if (USE_MOCK_API) return null

  const accessToken = getAccessToken()
  if (accessToken) return { userId: getStoredUserId(), accessToken }

  if (!pendingGuest) {
    pendingGuest = createGuestSession().finally(() => {
      pendingGuest = null
    })
  }
  return pendingGuest
}

/*
  S-001 로그인 · 회원가입 (백엔드 docs/contracts/auth.*.json, 2026-11-12)

  AUTH-02 POST /api/v1/auth/login   { loginId, password } → { userId, guest:false, loginId, accessToken }
    Authorization은 보내지 않아요(서버도 무시). 아이디 없음·비밀번호 틀림은 같은 401.
  AUTH-01 POST /api/v1/auth/signup  { loginId, password } → 201 같은 모양
    저장된 게스트 토큰이 있으면 붙여서 보내요 → 같은 userId가 회원으로 바뀌어요(기존 Journey 유지).
    토큰이 없으면 새 회원이에요.
    토큰이 만료·위조면 401 → 새 회원가입으로 자동 재시도하지 않고 GUEST_TOKEN_EXPIRED로 알려요.
    이미 회원 토큰이면 403, 아이디 중복이면 409 (서버 문구를 그대로 보여줘요).
  AUTH-03 GET /api/v1/auth/me → { userId, guest, loginId } 게스트 토큰도 돼요.

  성공하면 기존 saveAuth()로 토큰·userId를 저장해요(게스트 토큰을 덮어써요).
  mock 모드: 서버를 부르지 않고 저장도 안 해요(기존처럼 /home으로만 가요).
*/
export const GUEST_TOKEN_EXPIRED = 'GUEST_TOKEN_EXPIRED'

export function hasStoredSession() {
  return Boolean(getAccessToken())
}

export async function loginMember({ loginId, password }) {
  if (USE_MOCK_API) {
    await mockDelay()
    return { userId: null, guest: false, loginId, accessToken: null }
  }
  const data = await apiRequest('/api/v1/auth/login', {
    method: 'POST',
    body: { loginId, password },
    auth: false,
  })
  saveAuth({ userId: data?.userId, accessToken: data?.accessToken })
  return data
}

/*
  withGuestToken: 기본은 저장된 토큰이 있으면 붙여요(회원 전환).
                  false면 토큰 없이 새 회원으로 가입해요 — 게스트 토큰이 만료됐다는 안내를 본 사용자가 직접 고를 때만 써요.
  결과: { ...서버 data, convertedGuest } (convertedGuest = 게스트 토큰을 붙여 보냈는지)
*/
export async function signupMember({ loginId, password }, { withGuestToken = true } = {}) {
  if (USE_MOCK_API) {
    await mockDelay()
    return { userId: null, guest: false, loginId, accessToken: null, convertedGuest: false }
  }
  const sendToken = withGuestToken && hasStoredSession()
  try {
    const data = await apiRequest('/api/v1/auth/signup', {
      method: 'POST',
      body: { loginId, password },
      auth: sendToken,
    })
    saveAuth({ userId: data?.userId, accessToken: data?.accessToken })
    return { ...data, convertedGuest: sendToken }
  } catch (error) {
    if (sendToken && error?.status === 401) {
      throw new ApiError(
        '게스트 이용 정보가 만료돼 지금 기록을 회원 계정으로 옮길 수 없어요.',
        { code: GUEST_TOKEN_EXPIRED, status: 401, details: error.details, userFacing: true },
      )
    }
    throw error
  }
}

// 지금 저장된 토큰의 계정 확인 (게스트면 loginId null)
export async function getMe({ signal } = {}) {
  if (USE_MOCK_API) return null
  return apiRequest('/api/v1/auth/me', { signal })
}
