import { THEME_DETAILS } from '../mocks/data/themeDetails.js'

/*
  THM-02 테마 상세 조회: GET /api/v1/themes/{themeId}

  지금은 백엔드 없이 임시 데이터를 돌려줘요.
  응답 모양은 설계서 공통 규약(ApiResultDto)과 같게 맞춰 두었어요.
    성공: { success: true,  data: {...}, error: null }
    실패: { success: false, data: null,  error: { code, message } }

  API를 연결할 때는 fetchThemeDetailMock 호출 한 줄을
  아래 주석의 fetch 코드로 바꾸면 돼요. 화면(ThemeDetailPage)은 고칠 필요 없어요.
*/
export async function getThemeDetail(themeId) {
  const result = await fetchThemeDetailMock(themeId)

  // API 연결 시 위 한 줄 대신:
  // const response = await fetch(`/api/v1/themes/${themeId}`)
  // const result = await response.json()

  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }

  return result.data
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

async function fetchThemeDetailMock(themeId) {
  const theme = THEME_DETAILS[themeId]

  if (!theme) {
    return {
      success: false,
      data: null,
      error: { code: 'THEME_NOT_FOUND', message: '대상 테마가 없어요.' },
    }
  }

  return { success: true, data: theme, error: null }
}
