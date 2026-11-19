import { THEME_DETAILS } from '../mocks/data/themeDetails.js'
import { ApiError, USE_MOCK_API, apiRequest } from './apiClient.js'

/*
  D-1 · D-1a 테마 API (VITE_USE_MSW로 mock / 실제 전환, 2026-11-19)

  실제 모드 — 서버 ThemeController (docs/contracts/theme.list.json · theme.get.json)
  ※ develop에는 없고 feature/server-theme-api 브랜치에 추가한 API예요.
  - THM-01 GET /api/v1/themes            공개 API → ThemeCardResponseDto[] (sort_order 순, 테마가 없으면 [])
  - THM-02 GET /api/v1/themes/{themeId}  공개 API → ThemeCardResponseDto (없으면 404 THEME_NOT_FOUND)
  ThemeCardResponseDto { themeId(숫자), themeName, region(NAEJANGSAN|DEOGYUSAN|null), introStory, miniTimeline, imageUrl, courses[] }
  courses[]: CourseSummaryResponseDto { courseId, parkName, region, courseName, difficulty, distanceKm, durationMin, ... }
  → toThemeView · toThemeCard로 화면 모양으로 바꿔요. DB에 없는 소개 문구 · 소요시간 · 난이도 요약을 지어내지 않아요.
    imageUrl이 null이면 화면이 기존처럼 초록 배경만 보여줘요(이미지가 없어도 카드 · 상세는 그대로 보여요).
  실제 모드에서는 mock 테마 목록(HomePage THEME_CARDS · themeDetails.js)을 쓰지 않아요. 오류 · 빈 목록도 그대로 보여줘요.

  테마 id
  - mock: 'healing' 같은 글자 (/themes/healing). SES-01에는 보내지 않아요(sessionAdapters.toApiThemeId → null).
  - 실제: DB theme_id 숫자 (/themes/3). D-3 → SES-01 themeId로 그대로 보내요.

  mock 응답은 설계서 공통 규약(ApiResultDto) 모양 그대로예요.
*/

const DIFFICULTY_LABELS = { EASY: '쉬움', NORMAL: '보통', HARD: '어려움' }

const themesPath = (suffix = '') => `/api/v1/themes${suffix}`

// 코스 한 줄 설명: '약 90분 · 2.5km · 쉬움' (값이 없는 부분은 빼요)
function courseMeta(course) {
  const parts = []
  if (course.durationMin != null) parts.push(`약 ${course.durationMin}분`)
  if (course.distanceKm != null) parts.push(`${course.distanceKm}km`)
  if (DIFFICULTY_LABELS[course.difficulty]) parts.push(DIFFICULTY_LABELS[course.difficulty])
  return parts.join(' · ')
}

// 서버 테마 → D-1a 화면 모양 (themeDetails.js와 같은 키를 쓰되 없는 값은 비워 둬요)
export function toThemeView(dto) {
  const courses = Array.isArray(dto.courses) ? dto.courses : []
  return {
    themeId: dto.themeId,
    themeName: dto.themeName ?? '',
    titleEmoji: null,
    region: dto.region ?? null,
    introStory: dto.introStory ?? null,
    miniTimeline: dto.miniTimeline ?? null,
    imageUrl: dto.imageUrl ?? null,
    tags: [],
    courses,
    itineraryTitle: '이 테마의 탐방 코스',
    previewItems: courses.map((course) => ({
      key: `course-${course.courseId}`,
      name: course.courseName,
      meta: courseMeta(course),
    })),
    estimatedDurationLabel: null, // 서버 요약 값 없음 (API 설계서 AT-19 미결정)
    difficultyLabel: null,
  }
}

// 서버 테마 → D-1 카드 모양 (HomePage THEME_CARDS와 같은 키)
export function toThemeCard(dto) {
  const view = toThemeView(dto)
  return {
    id: view.themeId,
    title: view.themeName,
    description: view.introStory ?? '',
    places: view.courses.slice(0, 3).map((course) => course.courseName),
    imageUrl: view.imageUrl,
    region: view.region,
  }
}

// D-1 테마 목록 (실제 모드 전용. mock 화면은 HomePage의 THEME_CARDS를 그대로 써요)
export async function getThemeList({ signal } = {}) {
  const list = await apiRequest(themesPath(), { auth: false, signal })
  return Array.isArray(list) ? list.map(toThemeCard) : []
}

// 테마를 못 찾았는지 (mock은 Error('THEME_NOT_FOUND'), 실제는 ApiError code)
export function isThemeNotFound(error) {
  return error?.code === 'THEME_NOT_FOUND' || error?.message === 'THEME_NOT_FOUND'
}

/*
  THM-02 테마 상세
  - 실제: 숫자가 아닌 id(예: 예전 주소 /themes/healing)는 서버에 묻지 않고 '찾을 수 없음'으로 봐요.
  - mock: themeDetails.js 임시 데이터
*/
export async function getThemeDetail(themeId, { signal } = {}) {
  if (!USE_MOCK_API) {
    const id = String(themeId ?? '').trim()
    if (!/^\d+$/.test(id)) {
      throw new ApiError('테마를 찾을 수 없어요.', { code: 'THEME_NOT_FOUND', status: 404 })
    }
    const dto = await apiRequest(themesPath(`/${id}`), { auth: false, signal })
    if (!dto) throw new ApiError('테마 정보가 비어 있어요.', { code: 'EMPTY_THEME' })
    return toThemeView(dto)
  }

  const result = await fetchThemeDetailMock(themeId)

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
