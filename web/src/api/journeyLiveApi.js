import { ApiError, USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'
import { getJourney } from './journeyApi.js'
import {
  DEFAULT_WEATHER_SCENARIO,
  MOCK_WEATHER,
  WEATHER_ERROR_SCENARIO,
} from '../mocks/data/journeyWeather.js'

/*
  M-1 여행 중 진행 화면용 API

  [실제 모드에서 쓰는 함수] (VITE_USE_MSW=false)
  - getJourneyLive(journeyId)           JRN-06 GET   /api/v1/journeys/{id}/live
      → { journey, currentItem, nextItem, weather }  4키는 항상 있고 값이 없으면 null
        · journey: JRN-02와 같은 Journey (status, items[].completed가 진행 상태의 기준)
        · currentItem / nextItem: 서버 시각 기준. 출발 전·이동 중에는 currentItem=null,
          미완료 장소가 남아 있어도 둘 다 null일 수 있어요(시간이 지난 미완료 장소).
        · weather: { condition: CLEAR|CLOUDY|RAIN|SNOW, temperatureCelsius } 또는 null(정상 응답)
  - completeJourneyItem(journeyId, itemId)    EDT-04 PATCH .../items/{itemId}/complete   (본문 없음)
  - uncompleteJourneyItem(journeyId, itemId)  EDT-07 PATCH .../items/{itemId}/uncomplete (본문 없음)
      → JourneyItemResponseDto(18키). 종료된 Journey는 409.
  출발지·귀가는 journey_item이 아니라서 이 API를 부르지 않아요(화면에서 막아요).

  [mock 모드] M-1 mock 화면은 지금까지처럼 getJourney + 아래 getJourneyWeather + 화면 완료 체크를 써요.
  위 세 함수의 mock 경로는 혹시 불렸을 때 화면이 멈추지 않게 둔 최소 동작이에요.

  ---- 아래는 기존 mock 날씨 (mock 화면 전용) ----
  설계서 JRN-06 GET /api/v1/journeys/{id}/live → { journey, currentItem, nextItem, weather }
  지금은 백엔드가 없어서 이렇게 나눠 써요.
  - journey: B-1과 같은 getJourney() (api/journeyApi.js, JRN-02 임시 데이터)
  - currentItem / nextItem: 화면에서 수동 완료 체크로 계산 (pages/manage/progressStatus.js)
  - weather: 아래 getJourneyWeather() 임시 데이터

  실제 모드 날씨는 getJourneyLive 응답의 weather를 써요(이 함수는 mock 화면 전용).

  scenario는 임시 데이터 고르기용이에요. 실제 API에서는 쓰지 않아요.
*/
export async function getJourneyWeather(journeyId, { scenario } = {}) {
  const result = await fetchWeatherMock(scenario)

  if (!result.success || !result.data) {
    throw new Error(result.error?.code ?? 'WEATHER_UNAVAILABLE')
  }

  return result.data
}

async function fetchWeatherMock(scenario) {
  const key = (scenario ?? DEFAULT_WEATHER_SCENARIO).toUpperCase()

  if (key === WEATHER_ERROR_SCENARIO) {
    return {
      success: false,
      data: null,
      error: { code: 'WEATHER_UNAVAILABLE', message: '날씨 정보를 불러오지 못했어요.' },
    }
  }

  return { success: true, data: MOCK_WEATHER[key] ?? MOCK_WEATHER[DEFAULT_WEATHER_SCENARIO], error: null }
}

function journeyPath(journeyId) {
  if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
  return `/api/v1/journeys/${encodeURIComponent(journeyId)}`
}

// JRN-06 진행 화면 데이터. signal로 이전 요청을 취소할 수 있어요(폴링 겹침 방지).
export async function getJourneyLive(journeyId, { signal } = {}) {
  if (USE_MOCK_API) {
    const journey = await getJourney(journeyId)
    return { journey, currentItem: null, nextItem: null, weather: null }
  }

  const path = `${journeyPath(journeyId)}/live`
  await ensureGuestSession()
  return apiRequest(path, { signal })
}

// EDT-04 장소 완료 / EDT-07 완료 취소 → 바뀐 항목(JourneyItemResponseDto)
export function completeJourneyItem(journeyId, itemId) {
  return changeItemCompletion(journeyId, itemId, true)
}

export function uncompleteJourneyItem(journeyId, itemId) {
  return changeItemCompletion(journeyId, itemId, false)
}

async function changeItemCompletion(journeyId, itemId, completed) {
  if (itemId == null) throw new ApiError('일정 항목 id가 없어요.', { code: 'ITEM_ID_REQUIRED' })

  if (USE_MOCK_API) {
    await mockDelay(150)
    const journey = await getJourney(journeyId)
    const item = journey.items.find((entry) => entry.itemId === itemId)
    if (!item) throw new ApiError('일정 항목을 찾을 수 없어요.', { code: 'JOURNEY_ITEM_NOT_FOUND' })
    return { ...item, completed }
  }

  const path = `${journeyPath(journeyId)}/items/${encodeURIComponent(itemId)}/${completed ? 'complete' : 'uncomplete'}`
  await ensureGuestSession()
  return apiRequest(path, { method: 'PATCH' })
}
