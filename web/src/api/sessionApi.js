import { ApiError, USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'

/*
  세션(여행 조건) API

  SES-01 POST /api/v1/sessions          body: sessionAdapters.toSessionRequest() 결과
         → data: SessionConditionResponseDto (sessionId 포함)
  SES-02 POST /api/v1/sessions/extract  body: { sessionId, userText, quickAnswers }
         → data: SessionConditionResponseDto
  둘 다 Bearer 토큰 필요 → 부르기 전에 ensureGuestSession()
  SES-03 GET  /api/v1/sessions/{sessionId}  (본인 세션만, 남의 세션 403 · 없으면 404)
         → data: SessionConditionResponseDto  (B-1 · M-2 조건 요약, 실제 모드만)
  USR-04 GET  /api/v1/users/{userId}/prefill
         → data: { profile: UserProfileResponseDto(7필드, 저장 전이면 모두 null), lastSession: SessionConditionResponseDto | null }
         (D-3 기본 취향, 실제 모드만. mock 모드는 mocks/data/sessionPrefill.js를 화면 훅에서 바로 써요)

  SessionConditionResponseDto 17필드:
    sessionId, themeId, region, purpose, companion, foodPref, date, durationType, departurePoint,
    departureLat, departureLng, availableTimeStart, availableTimeEnd, transport, maxWalkLevel, travelStyle, restLevel
    - D-4 빠른 답변은 따로 저장되지 않고 travelStyle(콤마 태그)·restLevel·foodPref에 반영돼요.

  mock 모드(VITE_USE_MSW=true)는 서버 없이 같은 모양으로 돌려줘요.
*/
let mockSessionCount = 0

export async function createSession(body) {
  if (USE_MOCK_API) {
    await mockDelay()
    mockSessionCount += 1
    return { ...body, sessionId: `mock-session-${mockSessionCount}` }
  }

  await ensureGuestSession()
  return apiRequest('/api/v1/sessions', { method: 'POST', body })
}

export async function refineSession(body) {
  if (USE_MOCK_API) {
    await mockDelay()
    return { sessionId: body.sessionId }
  }

  await ensureGuestSession()
  return apiRequest('/api/v1/sessions/extract', { method: 'POST', body })
}

// SES-03 세션 조건 조회 (실제 모드 전용). 화면에서 mock 모드는 부르지 않아요.
export async function getSession(sessionId, { signal } = {}) {
  if (USE_MOCK_API) throw new ApiError('mock 모드에서는 세션 조회를 쓰지 않아요.', { code: 'MOCK_MODE' })
  if (!sessionId) throw new ApiError('여행 조건(sessionId)이 없어요.', { code: 'SESSION_ID_REQUIRED' })
  return apiRequest(`/api/v1/sessions/${encodeURIComponent(sessionId)}`, { signal })
}

// USR-04 D-3 기본 취향 (실제 모드 전용). 지금 로그인한 회원 또는 게스트의 userId로 불러요.
export async function getSessionPrefill({ signal } = {}) {
  if (USE_MOCK_API) throw new ApiError('mock 모드에서는 프리필 조회를 쓰지 않아요.', { code: 'MOCK_MODE' })
  const auth = await ensureGuestSession()
  const userId = auth?.userId
  if (!userId) {
    throw new ApiError('사용자 정보를 확인하지 못했어요. 다시 시도해 주세요.', { code: 'NO_USER_ID' })
  }
  return apiRequest(`/api/v1/users/${encodeURIComponent(userId)}/prefill`, { signal })
}
