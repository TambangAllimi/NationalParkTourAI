import { ApiError, USE_MOCK_API, apiRequest, mockDelay } from './apiClient.js'
import { THEME_DETAILS } from '../mocks/data/themeDetails.js'

/*
  테마 카드 API (둘 다 공개 API라 토큰 없이 불러요)

  THM-01 GET /api/v1/themes?region=NAEJANGSAN|DEOGYUSAN
         → data: ThemeCardResponseDto[]  (sort_order 순. region을 주면 그 권역 + 권역 미정 테마만, 없으면 [])
  THM-02 GET /api/v1/themes/{themeId}
         → data: ThemeCardResponseDto    (없으면 404 THEME_NOT_FOUND)
  계약 파일: docs/contracts/theme.list.json · theme.get.json

  ThemeCardResponseDto
    themeId(숫자) · themeName · titleEmoji · region(NAEJANGSAN|DEOGYUSAN|null) · summary · introStory
    imageUrl · tags(글자 배열) · estimatedDurationLabel · difficultyLabel
    items: [{ seqNo, placeType, placeRefId, name, category, stayMinutes }]  ← 미니 일정(D-1a). 탐방 코스와 식음·관광이 섞여 있어요.
  값이 없는 필드도 키는 null로 와요. 화면은 null이면 그 부분을 숨겨요. (화면용 값을 지어내지 않아요)

  테마 id는 DB 숫자(/themes/3). D-3 → SES-01 themeId로 그대로 보내요.
  mock 모드(VITE_USE_MSW=true)는 서버 없이 같은 모양(mocks/data/themeDetails.js)으로 돌려줘요.
*/

const themesPath = (suffix = '') => `/api/v1/themes${suffix}`

// D-1 테마 목록. 오류 · 빈 목록은 그대로 화면에 알려요(임시 카드로 바꾸지 않아요).
export async function getThemeList({ region, signal } = {}) {
  if (USE_MOCK_API) {
    await mockDelay()
    return Object.values(THEME_DETAILS).filter((theme) => !region || !theme.region || theme.region === region)
  }

  const query = region ? `?region=${encodeURIComponent(region)}` : ''
  const list = await apiRequest(themesPath(query), { auth: false, signal })
  return Array.isArray(list) ? list : []
}

// 테마를 못 찾았는지 (404 THEME_NOT_FOUND · 숫자가 아닌 예전 주소 /themes/healing)
export function isThemeNotFound(error) {
  return error?.code === 'THEME_NOT_FOUND'
}

// THM-02 테마 상세. 숫자가 아닌 id(예: 예전 주소 /themes/healing)는 서버에 묻지 않고 '찾을 수 없음'으로 봐요.
export async function getThemeDetail(themeId, { signal } = {}) {
  const id = String(themeId ?? '').trim()
  if (!/^\d+$/.test(id)) {
    throw new ApiError('테마를 찾을 수 없어요.', { code: 'THEME_NOT_FOUND', status: 404, userFacing: true })
  }

  if (USE_MOCK_API) {
    await mockDelay()
    const theme = THEME_DETAILS[id]
    if (!theme) {
      throw new ApiError('대상 테마가 없어요.', { code: 'THEME_NOT_FOUND', status: 404, userFacing: true })
    }
    return theme
  }

  const theme = await apiRequest(themesPath(`/${id}`), { auth: false, signal })
  if (!theme) throw new ApiError('테마 정보가 비어 있어요.', { code: 'EMPTY_THEME' })
  return theme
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
