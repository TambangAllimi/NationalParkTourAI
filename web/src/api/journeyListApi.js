import { MOCK_JOURNEY_LIST, PAST_JOURNEY_WITH_STORY, PAST_MOCK_JOURNEYS } from '../mocks/data/journeyList.js'
import { readJourneyStory, writeJourneyStory } from '../mocks/data/journeyStories.js'
import { buildJourneyRoute } from '../pages/journey/journeyRoute.js'
import { getJourneyRuntime, saveJourneyRuntime } from '../pages/manage/journeyRuntimeStore.js'
import { buildProgressEntries, deriveProgress } from '../pages/manage/progressStatus.js'
import { buildStoryInput, getVisitedStops } from '../pages/record/recordHelpers.js'
import { buildMockStory } from '../pages/story/storyHelpers.js'

/*
  R-3 내 여행 목록 API 자리 (지금은 mock)

  JRN-03 내 여행 목록 조회 (API 설계서 v1.2)
  GET /api/v1/journeys?userId={userId}&status={PLANNING|IN_PROGRESS|COMPLETED}
  → ApiResultDto<List<JourneySummaryResponseDto>>  (최근 수정순, itemCount 포함)

  TODO(백엔드 계약 확인)
  - status를 빼면 전체가 와요. 탭 옆 개수용 카운트 API는 없어서
    '탭마다 3번 호출' 또는 '전체 1번 받고 프론트에서 나누기' 중 하나를 팀이 정해야 해요.
    지금 mock은 전체를 한 번 받아 화면(journeyListHelpers.splitByStatus)에서 나눠요. 화면은 둘 다 대응 가능해요.
  - userId를 query로 받는 방식은 식별 규칙 통일 필요(AT-16). 게스트/로그인 정책 미정(AT-14).
  - 카드의 title·region·startDate·durationType 필드가 JourneySummaryResponseDto에 있는지 확인 필요
    (설계서 DTO 명세에는 itemCount만 보여요).
  - 종료 여행의 '여행기 있음' 표시는 STY-02를 여행마다 호출해야 알 수 있어요(N+1, AT-09).
    지금은 mock 여행기 보관함을 봐요.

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

export async function getMyJourneys({ scenario, empty } = {}) {
  // TODO(JRN-03): const response = await fetch(`/api/v1/journeys?userId=${userId}`)  (status 없이 전체)
  //               const result = await response.json()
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
