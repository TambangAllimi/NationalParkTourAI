import { USE_MOCK_API, apiRequest } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'
import { MOCK_JOURNEY_LIST, PAST_JOURNEY_WITH_STORY, PAST_MOCK_JOURNEYS } from '../mocks/data/journeyList.js'
import { readJourneyStory, writeJourneyStory } from '../mocks/data/journeyStories.js'
import { getStoriesByJourneyIds } from './journeyStoryApi.js'
import { buildJourneyRoute } from '../pages/journey/journeyRoute.js'
import { getJourneyRuntime, saveJourneyRuntime } from '../pages/manage/journeyRuntimeStore.js'
import { buildProgressEntries, deriveProgress } from '../pages/manage/progressStatus.js'
import { buildStoryInput, getVisitedStops } from '../pages/record/recordHelpers.js'
import { buildMockStory } from '../pages/story/storyHelpers.js'

/*
  R-3 내 여행 목록 API (mock / 실제 전환: VITE_USE_MSW, journeyApi.js와 같은 방식)

  JRN-03 내 여행 목록 조회 (서버 기준 feature/server-init)
  GET /api/v1/journeys  (Bearer, userId · status query 없음)
    - userId를 빼면 토큰 사용자, status를 빼면 전체 상태가 최근 수정순으로 와요.
  → ApiResultDto<List<JourneySummaryResponseDto>>
     { journeyId, title, region, status, startDate, itemCount }

  실제 모드
  - 전체를 한 번만 받아요. 탭 나누기·개수는 지금처럼 화면(journeyListHelpers.splitByStatus)에서 해요.
  - 서버 배열을 그대로 돌려줘요. 없는 값을 만들어 넣지 않아요.
    · durationType 없음 → 카드 날짜에서 '당일 여행/1박 2일' 문구만 빠져요 (dateText가 없는 값은 건너뛰어요).
      진행 중 카드도 durationType 없이 journeyId로 M-1이 실제 Journey를 읽어요.
    · progress 없음 → 진행 중 카드는 진행률 대신 '장소 N곳'만 보여요 (summaryText).
    · hasStory: 종료(COMPLETED) Journey마다 STY-02를 한 번씩 불러 AI 본문(content)이 있으면 true (2026-11-13).
      404 TRAVEL_STORY_NOT_FOUND·일기만 있음(content null)은 false. 인증·서버 오류는 목록 오류로 보여줘요.
      여행기 목록 API가 따로 없어서 1 + N 요청이에요(story.get.json, AT-09).
  - 실패는 ApiError 그대로 던져요. 화면은 기존 오류·다시 시도 상태를 보여줘요.
  - 아래 ?journeys=ERROR · ?empty=... 확인용 값은 mock 모드에서만 써요.

  mock 모드: 아래 MOCK_JOURNEY_LIST + 진행 상태 보정 + mock 여행기 보관함을 그대로 써요.

  화면 상태가 바뀐 Journey 반영 (mock 전용)
  - 같은 브라우저 실행 중 M-1에서 진행·종료한 Journey는 진행 상태 보관함(journeyRuntimeStore)의 journeyStatus가 우선이에요.
    예) B-1 '여행 시작' → 진행 중, M-1 '여행 종료' → 종료 탭으로 옮겨져요.
    TODO(JRN-04/JRN-03): 서버가 상태를 저장하면 이 보정은 지워요.

  주소 뒤 임시 확인용(화면에는 안 보여요)
  - ?journeys=ERROR : 불러오기 실패
  - ?empty=planned / progress / completed (쉼표로 여러 개) : 그 탭을 빈 목록으로
*/
const MOCK_DELAY_MS = 500
const EMPTY_KEYS = { planned: 'PLANNING', progress: 'IN_PROGRESS', completed: 'COMPLETED' }

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

// 지난 여행 예시를 R-1·R-2 보관함에 한 번만 넣어 둬요(이미 있으면 건드리지 않아요).
// - 진행 상태: 모든 지점 완료 + COMPLETED → R-1 종료 모드에서 방문 장소가 보여요
// - 여행기: PAST_JOURNEY_WITH_STORY 하나만, 그 Journey의 완료 장소만으로 만든 mock 초안(저장됨, 평가 전)
function ensurePastSeeds() {
  for (const journey of Object.values(PAST_MOCK_JOURNEYS)) {
    if (getJourneyRuntime(journey.journeyId)) continue
    const completedKeys = buildProgressEntries(buildJourneyRoute(journey)).map((stop) => stop.key)
    saveJourneyRuntime(journey.journeyId, { journey, completedKeys, journeyStatus: 'COMPLETED' })
  }

  const storyJourney = PAST_MOCK_JOURNEYS[PAST_JOURNEY_WITH_STORY]
  if (!readJourneyStory(storyJourney.journeyId)) {
    const runtime = getJourneyRuntime(storyJourney.journeyId)
    const visitedStops = getVisitedStops(runtime.journey, runtime.completedKeys)
    const storyInput = buildStoryInput({ journey: runtime.journey, visitedStops, resolvedPhotos: [], memo: '' })
    const body = buildMockStory(storyInput)
    writeJourneyStory(storyJourney.journeyId, {
      body,
      savedBody: body,
      saved: true,
      editedByUser: false,
      rating: null,
      reuseIntent: null,
      evaluated: false,
      generatedAt: `${storyJourney.startDate}T18:00:00+09:00`,
      storyInput,
    })
  }
}

// 진행 상태 보관함 기준으로 status·진행 정도를 보정해요
function withRuntime(summary) {
  const runtime = getJourneyRuntime(summary.journeyId)
  if (!runtime) return { ...summary, progress: null }
  const entries = buildProgressEntries(buildJourneyRoute(runtime.journey))
  const { statusByKey } = deriveProgress(entries, runtime.completedKeys)
  const places = entries.filter((stop) => stop.kind === 'PLACE')
  const doneCount = places.filter((stop) => statusByKey[stop.key] === 'DONE').length
  return {
    ...summary,
    title: runtime.journey.title,
    itemCount: runtime.journey.items.length, // M-4 재계획으로 장소 수가 바뀌었을 수 있어요
    status: runtime.journeyStatus === 'COMPLETED' ? 'COMPLETED' : 'IN_PROGRESS',
    progress: { doneCount, placeCount: places.length },
  }
}

// 실제 모드 JRN-03만 (여행기 조회 없음). R-4 과거 여정·추천처럼 여행기가 필요 없는 곳에서 써요.
export async function getJourneySummariesFromServer() {
  await ensureGuestSession()
  const result = await apiRequest('/api/v1/journeys')
  return Array.isArray(result) ? result : []
}

/*
  실제 모드: JRN-03 + 종료 Journey마다 STY-02 (같은 Journey는 한 번만)
  결과 각 줄: 서버 요약 + hasStory + story(화면 모양 여행기 또는 null)
  R-3 목록과 R-4 AI 여행기 탭이 같이 써요.
*/
export async function getMyJourneysWithStories() {
  const journeys = await getJourneySummariesFromServer()
  const completedIds = journeys.filter((journey) => journey.status === 'COMPLETED').map((journey) => journey.journeyId)
  const stories = await getStoriesByJourneyIds(completedIds)
  return journeys.map((journey) => {
    const story = stories.get(journey.journeyId) ?? null
    return { ...journey, hasStory: Boolean(story), story }
  })
}

export async function getMyJourneys({ scenario, empty } = {}) {
  if (!USE_MOCK_API) {
    const journeys = await getMyJourneysWithStories()
    return journeys.map((journey) => {
      const summary = { ...journey }
      delete summary.story
      return summary
    })
  }

  await wait(MOCK_DELAY_MS)
  if (scenario?.toUpperCase() === 'ERROR') {
    throw new Error('JOURNEY_LIST_FAILED')
  }
  ensurePastSeeds()

  const emptyStatuses = new Set(
    (empty ?? '')
      .split(',')
      .map((key) => EMPTY_KEYS[key.trim().toLowerCase()])
      .filter(Boolean),
  )
  return MOCK_JOURNEY_LIST.map(withRuntime)
    .filter((journey) => !emptyStatuses.has(journey.status))
    .map((journey) => ({ ...journey, hasStory: !!readJourneyStory(journey.journeyId) }))
}
