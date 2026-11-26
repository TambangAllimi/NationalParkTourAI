/*
  M-1 오늘 날씨 임시 데이터

  설계서 JRN-06(GET /api/v1/journeys/{id}/live)의 응답 중 weather 부분 자리예요.
  TODO: weather 필드 이름·구성(DTO)은 설계서에 정해져 있지 않아요. 백엔드와 확인 필요.
    지금 모양: { condition, temperature, maxTemperature, checkedAt }
    - condition: 'SUNNY' | 'CLOUDY' | 'RAIN' | 'SNOW' (Figma 날씨 카드 4종)
    - checkedAt: 날씨를 확인한 시각 (화면에 꼭 보여줘요)

  시나리오 이름으로 고르고, 'ERROR'는 날씨 조회 실패를 흉내 내요.
  화면 주소 뒤에 ?weather=RAIN, ?weather=ERROR 처럼 붙이면 바꿔 볼 수 있어요.
*/
const CHECKED_AT = '2026-10-24T10:45:00+09:00'

export const MOCK_WEATHER = {
  SUNNY: { condition: 'SUNNY', temperature: 18, maxTemperature: 22, checkedAt: CHECKED_AT },
  CLOUDY: { condition: 'CLOUDY', temperature: 16, maxTemperature: 19, checkedAt: CHECKED_AT },
  RAIN: { condition: 'RAIN', temperature: 14, maxTemperature: 16, checkedAt: CHECKED_AT },
  SNOW: { condition: 'SNOW', temperature: -2, maxTemperature: 1, checkedAt: CHECKED_AT },
}

export const WEATHER_ERROR_SCENARIO = 'ERROR'
export const DEFAULT_WEATHER_SCENARIO = 'SUNNY'
