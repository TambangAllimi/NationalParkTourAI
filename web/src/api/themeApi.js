import { ApiError, USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { THEME_DETAILS } from '../mocks/data/themeDetails.js'

/*
  테마 카드 API (둘 다 공개 API라 토큰 없이 불러요)

  THM-01 GET /api/v1/themes?region=NAEJANGSAN|DEOGYUSAN
         → data: ThemeCardResponseDto[]  (sort_order 순. region을 주면 그 권역 + 권역 미정 테마만)
  THM-02 GET /api/v1/themes/{themeId}
         → data: ThemeCardResponseDto

  ThemeCardResponseDto
    themeId(숫자) · themeName · titleEmoji · region(NAEJANGSAN|DEOGYUSAN|null) · summary · introStory
    imageUrl · tags(글자 배열) · estimatedDurationLabel · difficultyLabel
    items: [{ seqNo, placeType, placeRefId, name, category, stayMinutes }]  ← 미니 일정(D-1a)
  값이 없는 필드도 키는 null로 와요. 화면은 null이면 그 부분을 숨겨요.

  mock 모드(VITE_USE_MSW=true)는 서버 없이 같은 모양(mocks/data/themeDetails.js)으로 돌려줘요.
*/
export async function getThemeList({ region, signal } = {}) {
  if (USE_MOCK_API) {
    await mockDelay()
    return Object.values(THEME_DETAILS).filter((theme) => !region || !theme.region || theme.region === region)
  }

  const query = region ? `?region=${encodeURIComponent(region)}` : ''
  return apiRequest(`/api/v1/themes${query}`, { auth: false, signal })
}

export async function getThemeDetail(themeId, { signal } = {}) {
  if (USE_MOCK_API) {
    await mockDelay()
    const theme = THEME_DETAILS[themeId]
    if (!theme) {
      throw new ApiError('대상 테마가 없어요.', { code: 'THEME_NOT_FOUND', status: 404, userFacing: true })
    }
    return theme
  }

  return apiRequest(`/api/v1/themes/${encodeURIComponent(themeId)}`, { auth: false, signal })
}

/*
  테마로 여행을 시작할 수 있는지 (D-1 '이 카드로 시작하기' · D-1a '이 테마로 시작하기' 공통 정책)
  테마 데이터에 목적지 권역(region)이 있어야 D-3로 넘어가요.
  region이 null인 테마는 권역을 임의로 정하지 않고, 화면에 THEME_NOT_READY_MESSAGE를 보여줘요.
  (실제 서버에서 region 없이 Journey를 만들면 '후보 장소를 찾을 수 없습니다' 400이 나요)
  TODO(팀 결정 후): region 없는 테마의 목적지 정책이 정해지면 이 함수만 바꿔요.
*/
export const THEME_NOT_READY_MESSAGE = '이 테마는 아직 목적지 연결이 준비되지 않았습니다.'

export function canStartWithTheme(theme) {
  return Boolean(theme?.region)
}
