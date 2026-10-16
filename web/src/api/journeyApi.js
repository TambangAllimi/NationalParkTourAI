import { PAST_MOCK_JOURNEYS } from '../mocks/data/journeyList.js'
import { MOCK_JOURNEYS } from '../mocks/data/journeys.js'

/*
  JRN-02 Journey 상세 조회: GET /api/v1/journeys/{journeyId}

  지금은 백엔드 없이 임시 데이터를 돌려줘요. (themeApi.js와 같은 방식)
  응답 모양은 공통 규약 ApiResultDto { success, data, error } 그대로예요.

  API를 연결할 때는 fetchJourneyMock 호출 한 줄을 아래 주석의 fetch 코드로 바꾸면 돼요.
  화면(JourneyPage)은 고칠 필요 없어요.

  durationType은 임시 데이터 고르기용이에요. 실제 API에서는 쓰지 않아요.
*/
export async function getJourney(journeyId, { durationType } = {}) {
  const result = await fetchJourneyMock(journeyId, durationType)

  // API 연결 시 위 한 줄 대신:
  // const response = await fetch(`/api/v1/journeys/${journeyId}`)
  // const result = await response.json()

  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }

  return result.data
}

async function fetchJourneyMock(journeyId, durationType) {
  // R-3 지난 여행 예시(mock-past-*)도 id로 찾아요
  const byId = [...Object.values(MOCK_JOURNEYS), ...Object.values(PAST_MOCK_JOURNEYS)].find(
    (journey) => journey.journeyId === journeyId,
  )
  const journey = byId ?? MOCK_JOURNEYS[durationType] ?? MOCK_JOURNEYS.DAY_TRIP

  return { success: true, data: journey, error: null }
}
