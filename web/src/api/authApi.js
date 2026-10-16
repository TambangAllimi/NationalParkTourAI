import { USE_MOCK_API, apiRequest, getAccessToken, getStoredUserId, saveAuth } from './apiClient.js'

/*
  USR-01 게스트 사용자 생성
  POST /api/v1/users/guest   body 없음, Authorization 없음
  → data: { userId, guest, accessToken }

  지금은 LoginPage(S-001) 인증 구조는 바꾸지 않아요.
  세션·Journey API를 부르기 직전에 ensureGuestSession()으로 토큰이 있는지만 확인해요.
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
