import {
  DEFAULT_WEATHER_SCENARIO,
  MOCK_WEATHER,
  WEATHER_ERROR_SCENARIO,
} from '../mocks/data/journeyWeather.js'

/*
  M-1 여행 중 진행 화면용 API 자리

  설계서 JRN-06 GET /api/v1/journeys/{id}/live → { journey, currentItem, nextItem, weather }
  지금은 백엔드가 없어서 이렇게 나눠 써요.
  - journey: B-1과 같은 getJourney() (api/journeyApi.js, JRN-02 임시 데이터)
  - currentItem / nextItem: 화면에서 수동 완료 체크로 계산 (pages/manage/progressStatus.js)
  - weather: 아래 getJourneyWeather() 임시 데이터

  TODO: JRN-06을 연결하면 getJourneyWeather 안의 mock 호출을 아래 주석 fetch로 바꾸고
  응답의 weather만 돌려줘요. 화면 쪽 처리(성공/실패)는 그대로 써요.

  scenario는 임시 데이터 고르기용이에요. 실제 API에서는 쓰지 않아요.
*/
export async function getJourneyWeather(journeyId, { scenario } = {}) {
  const result = await fetchWeatherMock(scenario)

  // API 연결 시 위 한 줄 대신:
  // const response = await fetch(`/api/v1/journeys/${journeyId}/live`)
  // const live = await response.json()
  // const result = { ...live, data: live.data?.weather ?? null }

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
