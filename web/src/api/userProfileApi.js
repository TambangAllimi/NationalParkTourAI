import { EMPTY_PROFILE, MOCK_SAVED_PROFILE, readUserProfile, writeUserProfile } from '../mocks/data/userProfile.js'
import { ApiError, USE_MOCK_API, apiRequest } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'
import { readJourneyStory } from '../mocks/data/journeyStories.js'
import { peekJourneyRecord } from './journeyRecordApi.js'
import { getJourneySummariesFromServer, getMyJourneys, getMyJourneysWithStories } from './journeyListApi.js'
import { getJourney } from './journeyApi.js'
import { getJourneyRuntime } from '../pages/manage/journeyRuntimeStore.js'
import { computeSuggestions } from '../pages/profile/profileHelpers.js'
import { getVisitedStops } from '../pages/record/recordHelpers.js'
import { getStoryPhotos, splitParagraphs } from '../pages/story/storyHelpers.js'

/*
  R-4 내 여행 프로필 API
  - 취향 조회·저장(getMyProfile, saveMyProfile)은 VITE_USE_MSW=false면 실제 Spring Boot(USR-02/03)를 불러요.
  - 저장한 AI 여행기(getSavedStories) 실제 모드: JRN-03 + 종료 Journey마다 STY-02, AI 본문(content)이 있는 것만 (2026-11-13)

  실제 모드 (백엔드 docs/contracts/user.profile.get.json / user.profile.put.json)
  - userId: ensureGuestSession()이 준 게스트 userId (토큰의 본인). 없으면 오류 → 화면의 '다시 시도'
  - GET 첫 방문: data 7개 키가 모두 null (200) → 빈 선택 상태
  - PUT은 '전체 교체'예요. 안 보낸 필드는 null로 지워져서 5개 필드를 항상 모두 보내요.
    해제한 값은 null. 서버가 준 자유 텍스트(칩에 없는 값)도 화면 값에 그대로 남아 있다가 같이 다시 보내요.
  - updatedAt은 오프셋이 Z일 수 있어요. 지금은 화면에 보여주지 않고 savedAt으로 들고만 있어요.
  - 반달이 대표 스타일은 서버 필드가 없어서 프론트 보관함(mocks/data/userProfile.js)에만 둬요.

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
  - foodPref 형식(값 하나 / 콤마)은 설계서에 안 보여요. 지금은 하나만 보내요.
  - 저장한 프로필을 D-3 기본값으로 쓰는 건 USR-04 프리필(GET /users/{userId}/prefill)이 맡아요.
    지금 D-3는 mocks/data/sessionPrefill.js 고정값을 써서 R-4 저장값과 아직 연결하지 않았어요.
  - 저장해도 진행 중인 Journey는 다시 계산하지 않아요(이 파일은 Journey 보관함을 건드리지 않아요).

  주소 뒤 임시 확인용(화면에는 안 보여요, mock 모드 전용)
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
// 칩에 없는 값(서버 자유 텍스트)도 버리지 않아요. 여러 개 값은 배열에 그대로, 하나짜리는 글자 그대로 남아요.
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

// 실제 모드: 게스트 userId → 프로필 주소
async function profilePath() {
  const session = await ensureGuestSession()
  const userId = session?.userId
  if (!userId) {
    throw new ApiError('사용자 정보를 확인하지 못했어요. 다시 시도해 주세요.', { code: 'NO_USER_ID' })
  }
  return `/api/v1/users/${encodeURIComponent(userId)}/profile`
}

// 반달이 대표 스타일(프론트 전용)만 보관함에서 꺼내요. 실제 모드에서 mock 취향·초안은 쓰지 않아요.
function readRepresentativeStyle() {
  return readUserProfile()?.representativeStyle ?? null
}

// USR-02 내 취향 조회
export async function getMyProfile({ scenario } = {}) {
  if (!USE_MOCK_API) {
    const data = await apiRequest(await profilePath())
    const savedProfile = fromProfileResponse(data)
    const representativeStyle = readRepresentativeStyle()
    return {
      savedProfile,
      draftProfile: copyProfile(savedProfile), // 서버 값이 그대로 화면 초기값
      representativeStyle,
      draftRepresentativeStyle: representativeStyle,
      savedAt: data?.updatedAt ?? null,
    }
  }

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
// 실제 모드는 다시 들어오면 서버 값으로 시작해요(초안으로 덮어쓰지 않음).
export function keepProfileDraft(draftProfile, draftRepresentativeStyle) {
  if (!USE_MOCK_API) return
  writeUserProfile({ draftProfile: copyProfile(draftProfile), draftRepresentativeStyle })
}

// USR-03 내 취향 저장 (전체 교체: 5개 필드 모두 보내요)
export async function saveMyProfile(draftProfile, { representativeStyle = null, scenario } = {}) {
  const body = toProfileRequest(draftProfile)

  if (!USE_MOCK_API) {
    const data = await apiRequest(await profilePath(), { method: 'PUT', body })
    writeUserProfile({ representativeStyle }) // 반달이 대표 스타일은 서버 저장 성공 뒤 프론트에만 보관
    return {
      savedProfile: fromProfileResponse(data),
      representativeStyle,
      savedAt: data?.updatedAt ?? null,
    }
  }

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
  과거 여정 + 추천 계산용 데이터

  실제 모드 (VITE_USE_MSW=false) — 새로고침·바로 진입해도 같은 결과
  - JRN-03(GET /api/v1/journeys)로 목록을 1번 읽고, COMPLETED인 Journey만 JRN-02(getJourney)로 상세를 읽어요.
    요청 수 = 1 + 마친 여행 수 (동시에 보내요). JRN-03 요약에 transport·방문 장소가 없어서예요.
  - 상세의 transport, items 중 completed === true인 장소의 category → computeSuggestions()
  - 상세 하나가 실패해도 목록·취향 조회·저장은 그대로 써요. 실패한 여행은 추천 계산에서 빼고,
    '마친 여행 모두 ~' 같은 전체 이력 문구는 만들지 않아요(missingCount).
  - 진행 상태 보관함(journeyRuntimeStore)은 쓰지 않아요.
  TODO(백엔드 확인): 마친 여행이 많아지면 서버 집계 API로 바꾸는 게 좋아요.

  mock 모드: 내 여행 목록 mock + 진행 상태 보관함으로 방문 장소 수·종류·이동수단을 붙여요(기존 그대로).
*/
function withDetail(summary, detail) {
  const visited = (detail.items ?? []).filter((item) => item.completed === true)
  return {
    ...summary,
    durationType: summary.durationType ?? detail.durationType ?? null,
    visitedCount: visited.length,
    visitedCategories: [...new Set(visited.map((item) => item.category).filter(Boolean))],
    transport: detail.transport ?? null,
  }
}

async function getProfileHistoryFromServer() {
  // 여행기(STY-02)는 AI 여행기 탭에서만 불러요(같은 화면에서 중복 조회하지 않게).
  const summaries = await getJourneySummariesFromServer()
  const completedIds = summaries.filter((summary) => summary.status === 'COMPLETED').map((summary) => summary.journeyId)
  const results = await Promise.allSettled(completedIds.map((journeyId) => getJourney(journeyId)))
  const detailById = new Map()
  results.forEach((result, index) => {
    if (result.status === 'fulfilled' && result.value) detailById.set(completedIds[index], result.value)
  })

  const journeys = summaries.map((summary) => {
    if (summary.status !== 'COMPLETED') return summary
    const detail = detailById.get(summary.journeyId)
    if (!detail) return { ...summary, visitedCount: null, visitedCategories: [], transport: null, detailMissing: true }
    return withDetail(summary, detail)
  })

  const completed = journeys.filter((journey) => journey.status === 'COMPLETED')
  const missingCount = completed.filter((journey) => journey.detailMissing).length
  const suggestions = computeSuggestions(
    completed.filter((journey) => !journey.detailMissing),
    { missingCount },
  )
  return { journeys, suggestions }
}

export async function getProfileHistory() {
  if (!USE_MOCK_API) return getProfileHistoryFromServer()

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
  if (!USE_MOCK_API) {
    const journeys = await getMyJourneysWithStories()
    return journeys
      .filter((journey) => journey.story)
      .map(({ story, ...journey }) => {
        const [firstParagraph] = splitParagraphs(story.body)
        return {
          journeyId: journey.journeyId,
          title: journey.title,
          tripDate: journey.startDate,
          region: journey.region,
          rating: story.rating ?? null,
          excerpt: firstParagraph ?? '',
          coverPhoto: null, // 사진 업로드·매칭 API는 아직 연결 전
          generatedAt: story.generatedAt ?? null,
        }
      })
      .sort((a, b) => String(b.generatedAt ?? b.tripDate).localeCompare(String(a.generatedAt ?? a.tripDate)))
  }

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
