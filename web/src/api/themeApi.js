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
