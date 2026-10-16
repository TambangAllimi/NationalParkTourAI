import { USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'
import { assertSessionRequestSupported } from './sessionAdapters.js'

/*
  세션(여행 조건) API

  SES-01 POST /api/v1/sessions          body: sessionAdapters.toSessionRequest() 결과
         → data: SessionConditionResponseDto (sessionId 포함)
  SES-02 POST /api/v1/sessions/extract  body: { sessionId, userText, quickAnswers }
         → data: SessionConditionResponseDto
  둘 다 Bearer 토큰 필요 → 부르기 전에 ensureGuestSession()

  mock 모드(VITE_USE_MSW=true)는 서버 없이 같은 모양으로 돌려줘요.
*/
let mockSessionCount = 0

export async function createSession(body) {
  if (USE_MOCK_API) {
    await mockDelay()
    mockSessionCount += 1
    return { ...body, sessionId: `mock-session-${mockSessionCount}` }
  }

  assertSessionRequestSupported(body)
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
