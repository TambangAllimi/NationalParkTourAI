import { EMPTY_PROFILE, MOCK_SAVED_PROFILE, readUserProfile, writeUserProfile } from '../mocks/data/userProfile.js'
import { readJourneyStory } from '../mocks/data/journeyStories.js'
import { peekJourneyRecord } from './journeyRecordApi.js'
import { getMyJourneys } from './journeyListApi.js'
import { getJourneyRuntime } from '../pages/manage/journeyRuntimeStore.js'
import { computeSuggestions } from '../pages/profile/profileHelpers.js'
import { getVisitedStops } from '../pages/record/recordHelpers.js'
import { getStoryPhotos, splitParagraphs } from '../pages/story/storyHelpers.js'

/*
  R-4 내 여행 프로필 API 자리 (지금은 mock)

  API 설계서 v1.2
  - USR-02 GET /api/v1/users/{userId}/profile → ApiResultDto<UserProfileResponseDto>
      처음 방문이면 모든 값이 null (예외 아님) → 화면은 '아직 없음'
  - USR-03 PUT /api/v1/users/{userId}/profile
      body UserProfileRequestDto { staminaLevel, travelStyle, foodPref, mobilityPref, interests }
      staminaLevel: LIGHT/NORMAL/ACTIVE/null, mobilityPref: PRIVATE_CAR/PUBLIC_TRANSPORT/null
      (설계서 v1.2 mobilityPref에는 GROUP_BUS도 적혀 있지만, 단체버스는 삭제된 기능이라 쓰지 않아요)
      travelStyle·interests: 콤마 구분 글자
  → body는 설계서 5개 필드 그대로만 보내요(반달이 대표 스타일·추천은 보내지 않아요).

  TODO(백엔드 확인)
  - 주소에 userId가 들어가요. 게스트 userId 보관 규칙(USR-01, AT-14/AT-16)이 정해지면 넣어요. 지금은 'me' 자리.
  - foodPref 형식(값 하나 / 콤마)은 설계서에 안 보여요. 지금은 하나만 보내요.
  - 저장한 프로필을 D-3 기본값으로 쓰는 건 USR-04 프리필(GET /users/{userId}/prefill)이 맡아요.
    지금 D-3는 mocks/data/sessionPrefill.js 고정값을 써서 R-4 저장값과 아직 연결하지 않았어요.
  - 저장해도 진행 중인 Journey는 다시 계산하지 않아요(이 파일은 Journey 보관함을 건드리지 않아요).

  주소 뒤 임시 확인용(화면에는 안 보여요)
  - ?profile=ERROR : 취향 불러오기 실패,  ?profile=EMPTY : 처음 방문(모든 값 없음)
  - ?profileSave=ERROR : 저장 실패 (고른 값은 그대로 남아요)
  - ?profileStories=ERROR : 저장한 AI 여행기 불러오기 실패,  ?profileStories=EMPTY : 저장한 여행기 없음
*/
const MOCK_DELAY_MS = 400
const SAVE_DELAY_MS = 600

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const isScenario = (scenario, value) => scenario?.toUpperCase() === value

const copyProfile = (profile) => ({
  ...profile,
  travelStyle: [...(profile.travelStyle ?? [])],
  interests: [...(profile.interests ?? [])],
})

// 화면 값 → UserProfileRequestDto (배열은 콤마 글자로)
export function toProfileRequest(profile) {
  const joinOrNull = (list) => (list?.length ? list.join(',') : null)
  return {
    staminaLevel: profile.staminaLevel ?? null,
    travelStyle: joinOrNull(profile.travelStyle),
    foodPref: profile.foodPref ?? null,
    mobilityPref: profile.mobilityPref ?? null,
    interests: joinOrNull(profile.interests),
  }
}

// UserProfileResponseDto → 화면 값
export function fromProfileResponse(dto) {
  const splitOrEmpty = (text) => (text ? text.split(',').map((item) => item.trim()).filter(Boolean) : [])
  return {
    staminaLevel: dto?.staminaLevel ?? null,
    travelStyle: splitOrEmpty(dto?.travelStyle),
    foodPref: dto?.foodPref ?? null,
    mobilityPref: dto?.mobilityPref ?? null,
    interests: splitOrEmpty(dto?.interests),
  }
}

// USR-02 자리
export async function getMyProfile({ scenario } = {}) {
  // TODO(USR-02): const response = await fetch(`/api/v1/users/${userId}/profile`)
  //               const savedProfile = fromProfileResponse((await response.json()).data)
  await wait(MOCK_DELAY_MS)
  if (isScenario(scenario, 'ERROR')) throw new Error('PROFILE_LOAD_FAILED')

  let stored = readUserProfile()
  if (!stored) {
    const savedProfile = isScenario(scenario, 'EMPTY') ? EMPTY_PROFILE : MOCK_SAVED_PROFILE
    writeUserProfile({
      savedProfile: copyProfile(savedProfile),
      draftProfile: null,
      suggestedPreferences: [],
      representativeStyle: null,
      savedAt: null,
    })
    stored = readUserProfile()
  }
  return {
    savedProfile: copyProfile(stored.savedProfile),
    draftProfile: copyProfile(stored.draftProfile ?? stored.savedProfile),
    representativeStyle: stored.representativeStyle ?? null,
    draftRepresentativeStyle: stored.draftRepresentativeStyle ?? stored.representativeStyle ?? null,
    savedAt: stored.savedAt,
  }
}

// 저장 전 고치는 중인 값 보관 (mock 전용: 다른 화면에 갔다 와도 유지). 서버로 보내지 않아요.
export function keepProfileDraft(draftProfile, draftRepresentativeStyle) {
  writeUserProfile({ draftProfile: copyProfile(draftProfile), draftRepresentativeStyle })
}

// USR-03 자리
export async function saveMyProfile(draftProfile, { representativeStyle = null, scenario } = {}) {
  const body = toProfileRequest(draftProfile)
  // TODO(USR-03): await fetch(`/api/v1/users/${userId}/profile`, { method: 'PUT', body: JSON.stringify(body) })
  await wait(SAVE_DELAY_MS)
  if (isScenario(scenario, 'ERROR')) throw new Error('PROFILE_SAVE_FAILED')

  const savedProfile = fromProfileResponse(body)
  const savedAt = new Date().toISOString()
  writeUserProfile({
    savedProfile,
    draftProfile: null,
    representativeStyle, // 반달이 대표 스타일은 프론트 보관함에만 (서버 필드 없음)
    draftRepresentativeStyle: null,
    savedAt,
  })
  return { savedProfile: copyProfile(savedProfile), representativeStyle, savedAt }
}

/*
  과거 여정 + 추천 계산용 데이터 (mock 전용 조합)
  - 내 여행 목록(JRN-03 자리)을 그대로 쓰고, 종료 여행은 진행 상태 보관함에서 실제 방문 장소 수·종류·이동수단을 붙여요.
  TODO(백엔드 확인): 서버에서는 JourneySummaryResponseDto에 transport·방문 수가 없어서
                     JRN-02를 여행마다 부르거나(N+1) 집계 API가 필요해요. 팀 결정 전까지 mock으로만 계산해요.
*/
export async function getProfileHistory() {
  const summaries = await getMyJourneys()
  const journeys = summaries.map((summary) => {
    if (summary.status !== 'COMPLETED') return summary
    const runtime = getJourneyRuntime(summary.journeyId)
    if (!runtime) return { ...summary, visitedCount: null, visitedCategories: [], transport: null }
    const visited = getVisitedStops(runtime.journey, runtime.completedKeys)
    return {
      ...summary,
      visitedCount: visited.length,
      visitedCategories: [...new Set(visited.map((stop) => stop.item?.category).filter(Boolean))],
      transport: runtime.journey.transport ?? null,
    }
  })
  const suggestions = computeSuggestions(journeys.filter((journey) => journey.status === 'COMPLETED'))
  writeUserProfile({ suggestedPreferences: suggestions })
  return { journeys, suggestions }
}

/*
  저장한 AI 여행기 목록 (AI 여행기 탭)
  - R-2 여행기 보관함(journeyStories.js)에서 saved === true 인 것만. 새로 만들지 않아요.
  - 대표 사진: 여행기에 연결된 R-1 실제 방문 사진 중 첫 장 (없으면 null → 화면에서 자리 표시)
  TODO(백엔드 확인): 저장한 여행기 목록 API가 설계서에 없어요(STY-02는 여행 하나씩).
                     목록 API를 만들지, JRN-03 + STY-02(N+1)로 할지 팀 결정 필요(AT-09).
*/
export async function getSavedStories({ scenario } = {}) {
  const summaries = await getMyJourneys()
  if (isScenario(scenario, 'ERROR')) throw new Error('SAVED_STORIES_FAILED')
  if (isScenario(scenario, 'EMPTY')) return []

  return summaries
    .map((journey) => ({ journey, story: readJourneyStory(journey.journeyId) }))
    .filter(({ story }) => story?.saved === true)
    .map(({ journey, story }) => {
      const recordPhotos = peekJourneyRecord(journey.journeyId)?.photos ?? []
      const [coverPhoto] = getStoryPhotos(story.storyInput, recordPhotos)
      const [firstParagraph] = splitParagraphs(story.savedBody ?? story.body)
      return {
        journeyId: journey.journeyId,
        title: story.storyInput?.title ?? journey.title,
        tripDate: story.storyInput?.tripDate ?? journey.startDate,
        region: journey.region,
        rating: story.rating ?? null,
        excerpt: firstParagraph ?? '',
        coverPhoto: coverPhoto ?? null,
        generatedAt: story.generatedAt ?? null,
      }
    })
    .sort((a, b) => String(b.generatedAt ?? b.tripDate).localeCompare(String(a.generatedAt ?? a.tripDate)))
}
