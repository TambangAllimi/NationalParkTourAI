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

  JRN-04 Journey 상태 변경: PATCH /api/v1/journeys/{journeyId}/status  body { status }
    → data: 요약 6필드 { journeyId, title, region, status, startDate, itemCount }
    PLANNING → IN_PROGRESS → COMPLETED 순서만 돼요. 건너뛰기·역행·같은 상태·'이미 진행 중인 다른 여행'은 409.

  JRN-05 여행 메모 저장: PUT /api/v1/journeys/{journeyId}/memo  body { memo }  (R-1 '오늘 기억하고 싶은 순간')
    → data: JRN-02와 같은 Journey 상세 (memo·updatedAt 갱신)
    memo가 null이면 메모를 지워요. 최대 500자(UTF-16 단위, 넘으면 400). 공백·줄바꿈은 그대로 저장돼요.

  참고: getJourney는 M-1·M-2·R-1도 같이 써요. 실제 모드에서는 그 화면들도 같은 journeyId로 JRN-02를 읽어요.
        M-1 진행 데이터(JRN-06)와 완료 체크(EDT-04/07)는 api/journeyLiveApi.js에 있어요.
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

// JRN-04 B-1 '여행 시작'(IN_PROGRESS) · M-1 '여행 종료'(COMPLETED)
export async function changeJourneyStatus(journeyId, status) {
  if (USE_MOCK_API) {
    // mock: 서버가 없어서 상태를 저장하지 않아요. 화면 흐름(이동)만 확인해요.
    // (mock 진행·종료 상태는 지금처럼 journeyRuntimeStore가 맡아요)
    await mockDelay(150)
    const journey = await getJourneyMock(journeyId)
    return {
      journeyId: journey.journeyId,
      title: journey.title,
      region: journey.region,
      status,
      startDate: journey.startDate,
      itemCount: journey.items.length,
    }
  }

  if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
  await ensureGuestSession()
  return apiRequest(`/api/v1/journeys/${encodeURIComponent(journeyId)}/status`, {
    method: 'PATCH',
    body: { status },
  })
}

// JRN-05 R-1 여행 메모 저장. 빈 입력('')은 null로 보내 메모를 지워요. 나머지는 손대지 않고 그대로 보내요.
export async function saveJourneyMemo(journeyId, memo) {
  const body = { memo: memo == null || memo === '' ? null : memo }

  if (USE_MOCK_API) {
    // mock: R-1 mock 화면은 기존 saveJourneyRecord를 써요. 혹시 불렸을 때만 쓰는 최소 동작이에요.
    await mockDelay()
    const journey = await getJourneyMock(journeyId)
    return { ...journey, memo: body.memo }
  }

  if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
  await ensureGuestSession()
  return apiRequest(`/api/v1/journeys/${encodeURIComponent(journeyId)}/memo`, { method: 'PUT', body })
}
