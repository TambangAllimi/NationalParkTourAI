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

  SES-02 응답(ConditionExtractResponseDto) = 위 17필드(평면) + extractionFailed(boolean)
    - extractionFailed=true: 자유 텍스트 해석(Step A)만 실패. 빠른 답변은 이미 저장된 뒤라 응답 조건에 들어 있어요.
    - 서버는 이미 있는 조건을 자연어 추출값으로 덮어쓰지 않아요(빈 칸만 채움, ConditionMergePolicy).

  mock 모드(VITE_USE_MSW=true)는 서버 없이 같은 모양으로 돌려줘요.
    SES-02 mock은 빠른 답변만 서버 규칙대로 반영하고, 자유 텍스트는 해석하지 않아요(LLM 없음).
*/
let mockSessionCount = 0
// mock 세션 저장소 (sessionId → 조건). 새로고침하면 비어요.
const mockSessions = new Map()

// 서버 QuickAnswer enum과 같은 효과 (session/policy/QuickAnswer.java)
const MOCK_QUICK_ANSWER_EFFECTS = {
  PHOTO_FOCUS: { travelStyleTag: '사진 위주' },
  QUIET_SCENERY: { travelStyleTag: '경치는 한적' },
  REST_OFTEN: { restLevel: 'OFTEN' },
  LUNCH_KOREAN: { foodPref: '한식' },
}

function addMockTravelStyleTag(travelStyle, tag) {
  const tags = (travelStyle ?? '').split(',').map((item) => item.trim()).filter(Boolean)
  return tags.includes(tag) ? tags.join(',') : [...tags, tag].join(',')
}

// 서버 SessionCondition.applyQuickAnswers와 같은 규칙: 태그는 중복 없이 덧붙이고, 휴식은 덮어쓰고, 음식은 빈 칸만 채워요.
function applyMockQuickAnswers(session, quickAnswers) {
  return quickAnswers.reduce((next, code) => {
    const effect = MOCK_QUICK_ANSWER_EFFECTS[code] ?? {}
    return {
      ...next,
      travelStyle: effect.travelStyleTag ? addMockTravelStyleTag(next.travelStyle, effect.travelStyleTag) : next.travelStyle,
      restLevel: effect.restLevel ?? next.restLevel,
      foodPref: effect.foodPref && !next.foodPref ? effect.foodPref : next.foodPref,
    }
  }, session)
}

export async function createSession(body) {
  if (USE_MOCK_API) {
    await mockDelay()
    mockSessionCount += 1
    const session = { travelStyle: null, restLevel: null, ...body, sessionId: `mock-session-${mockSessionCount}` }
    mockSessions.set(session.sessionId, session)
    return session
  }

  await ensureGuestSession()
  return apiRequest('/api/v1/sessions', { method: 'POST', body })
}

export async function refineSession(body) {
  if (USE_MOCK_API) {
    await mockDelay()
    const saved = mockSessions.get(body.sessionId) ?? { sessionId: body.sessionId }
    const next = applyMockQuickAnswers(saved, body.quickAnswers ?? [])
    mockSessions.set(body.sessionId, next)
    return { ...next, extractionFailed: false }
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
