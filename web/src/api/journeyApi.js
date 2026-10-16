import { PAST_MOCK_JOURNEYS } from '../mocks/data/journeyList.js'
import { MOCK_JOURNEYS } from '../mocks/data/journeys.js'
import { ApiError, USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'

/*
  Journey API (mock / 실제 전환은 이 파일 안에서만 해요. 화면은 고칠 필요 없어요)

  JRN-01 Journey 자동 생성: POST /api/v1/journeys  body { sessionId }  → data: JourneyResponseDto 전체
  JRN-02 Journey 상세 조회: GET  /api/v1/journeys/{journeyId}          → data: JourneyResponseDto
  둘 다 Bearer 토큰 필요. 응답 껍데기(ApiResultDto)는 apiClient.apiRequest가 벗겨요.

  mock 모드(VITE_USE_MSW=true): mocks/data/journeys.js 임시 Journey
  - durationType은 mock Journey 고르기용이에요. 실제 API에서는 쓰지 않아요.

  참고: getJourney는 M-1·M-2·R-1도 같이 써요. 실제 모드에서는 그 화면들도 같은 journeyId로 JRN-02를 읽기만 해요.
        (M-1 이후 상태 변경·기록 API는 이번에 연결하지 않았어요)
*/
export async function createJourney(sessionId, { durationType } = {}) {
  if (USE_MOCK_API) {
    await mockDelay()
    return MOCK_JOURNEYS[durationType] ?? MOCK_JOURNEYS.DAY_TRIP
  }

  if (!sessionId) throw new ApiError('여행 조건(sessionId)이 없어요.', { code: 'SESSION_ID_REQUIRED' })
  await ensureGuestSession()
  return apiRequest('/api/v1/journeys', { method: 'POST', body: { sessionId } })
}

export async function getJourney(journeyId, { durationType } = {}) {
  if (USE_MOCK_API) return getJourneyMock(journeyId, durationType)

  if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
  return apiRequest(`/api/v1/journeys/${encodeURIComponent(journeyId)}`)
}

function getJourneyMock(journeyId, durationType) {
  // R-3 지난 여행 예시(mock-past-*)도 id로 찾아요
  const byId = [...Object.values(MOCK_JOURNEYS), ...Object.values(PAST_MOCK_JOURNEYS)].find(
    (journey) => journey.journeyId === journeyId,
  )
  return Promise.resolve(byId ?? MOCK_JOURNEYS[durationType] ?? MOCK_JOURNEYS.DAY_TRIP)
}
