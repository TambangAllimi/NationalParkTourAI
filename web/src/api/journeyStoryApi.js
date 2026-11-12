import { readJourneyStory, writeJourneyStory } from '../mocks/data/journeyStories.js'
import { buildMockStory } from '../pages/story/storyHelpers.js'
import { USE_MOCK_API, apiRequest } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'

/*
  R-2 AI 여행기·평가 API (VITE_USE_MSW로 mock / 실제 전환, 2026-11-13)

  실제 모드 — 백엔드 PR #14 feature/ai-travel-story, docs/contracts/story.*.json
  - STY-01 POST /story   본문 없음 → 201 여행기. 409 DUPLICATE_STORY면 STY-02로 기존 여행기를 열어요.
                         LLM이 동기라 10~30초 걸릴 수 있어요(화면은 로딩). 502 LLM_CALL_FAILED는 저장 안 됨 → 다시 시도.
  - STY-02 GET  /story   404 TRAVEL_STORY_NOT_FOUND 또는 content null(일기만 있음) → '여행기 없음'(null)
  - STY-03 PUT  /story   { content } → 여행기
  - STY-04 PUT  /story/rating { rating, reuseIntent } → 여행기
  응답 TravelStory { storyId, journeyId, content, diaryContent, rating, reuseIntent, createdAt, updatedAt }
  → toStoryView()로 화면 모양(body, saved, rating …)으로 바꿔요. storyInput(제목·사진)은 서버에 없어서 null.
  saved: 서버 저장(PUT)에 성공한 응답만 true예요. 생성·조회 직후에는 false라 '저장' 버튼이 켜져 있어요.

  아래 설명은 mock 모드 기준이에요.

  API 설계서 v1.2 기준
  - STY-01 AI 여행기 생성   POST /api/v1/journeys/{id}/story          body StoryGenerateRequestDto { journeyId }   → 201
  - STY-02 여행기 조회      GET  /api/v1/journeys/{id}/story                                                     → 200
  - STY-03 여행기 본문 수정 PUT  /api/v1/journeys/{id}/story          body StoryUpdateRequestDto { content }       (최소 1자)
  - STY-04 별점·재사용 의향 PUT  /api/v1/journeys/{id}/story/rating   body StoryRatingRequestDto { rating, reuseIntent }
  응답은 모두 ApiResultDto<TravelStoryResponseDto> { success, data, error }

  TODO(백엔드 계약 확인)
  - STY-01 body는 { journeyId }뿐이에요. 서버 VisitLogAssembler가 사진(match_status≠unmatched)·journey.memo를
    직접 모아요. 그래서 실제 연동 때는 아래 storyInput을 보내지 않을 수 있어요(화면 확인·mock 생성용).
  - 이미 여행기가 있으면 STY-01은 DUPLICATE_STORY(409) → STY-02 조회로 바꿔요. mock도 같은 방식이에요.
  - STY-01 실패(LLM_CALL_FAILED 502)는 결과물이 없어서 '다시 시도'를 보여줘야 해요(05_에러코드).
  - STY-03은 LLM 원본과 사용자 수정본을 같은 칸에 덮어써요(원본 보존 없음).
  - STY-04 rating은 '1~5 또는 null', reuseIntent는 필수 아님(N)이에요.
    화면에서 둘 다 골라야 '확인'이 켜지는 건 프론트 임시 UX 정책이에요(팀 결정 필요).
  - 아직 여행기가 없을 때 STY-02 404 코드(TRAVEL_STORY_NOT_FOUND)는 설계서에 '보완 제안' 상태예요.
  - 다른 문서의 POST/PUT /api/v1/journeys/{journeyId}/story 와 주소는 같아요. 평가는 /story/rating(설계서) 기준.

  주소 뒤 임시 확인용: ?story=ERROR (생성 실패) / ?storySave=ERROR (저장 실패) / ?rating=ERROR (평가 실패)
*/
const GENERATE_DELAY_MS = 1200
const SAVE_DELAY_MS = 600

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))
const isError = (scenario) => scenario?.toUpperCase() === 'ERROR'

const storyPath = (journeyId, suffix = '') => `/api/v1/journeys/${encodeURIComponent(journeyId)}/story${suffix}`

// 서버 여행기 → 화면 모양 (mock 보관함과 같은 키). AI 본문이 없으면 null(여행기 없음)
export function toStoryView(dto, { saved = false } = {}) {
  if (!dto || dto.content == null) return null
  return {
    storyId: dto.storyId ?? null,
    journeyId: dto.journeyId ?? null,
    body: dto.content,
    savedBody: saved ? dto.content : null,
    saved,
    editedByUser: false,
    rating: dto.rating ?? null,
    reuseIntent: dto.reuseIntent ?? null,
    evaluated: dto.rating != null || dto.reuseIntent != null,
    generatedAt: dto.createdAt ?? null,
    updatedAt: dto.updatedAt ?? null,
    diaryContent: dto.diaryContent ?? null,
    storyInput: null,
  }
}

// STY-02 실제: 없으면 null. 인증·서버 오류는 ApiError를 그대로 던져요(화면의 오류 UI).
async function fetchServerStory(journeyId, { signal } = {}) {
  await ensureGuestSession()
  try {
    const dto = await apiRequest(storyPath(journeyId), { signal })
    return toStoryView(dto)
  } catch (error) {
    if (error?.status === 404 && error.code === 'TRAVEL_STORY_NOT_FOUND') return null
    throw error
  }
}

/*
  여러 Journey의 여행기를 한 번씩만 조회해요 (R-3 목록 · R-4 AI 여행기 탭, 실제 모드 전용)
  같은 journeyId가 여러 번 와도 요청은 1번. 결과 Map<journeyId, story | null>
  하나라도 인증·서버 오류면 그 오류를 던져요(화면은 기존 오류 UI).
*/
export async function getStoriesByJourneyIds(journeyIds) {
  const ids = [...new Set(journeyIds.filter(Boolean))]
  const stories = await Promise.all(ids.map((journeyId) => fetchServerStory(journeyId)))
  return new Map(ids.map((journeyId, index) => [journeyId, stories[index]]))
}

// STY-01 자리: R-1에서 확인한 기록(storyInput)만으로 mock 초안을 만들어요.
export async function generateJourneyStory(journeyId, storyInput, { scenario } = {}) {
  if (!USE_MOCK_API) {
    await ensureGuestSession()
    try {
      const dto = await apiRequest(storyPath(journeyId), { method: 'POST' })
      return toStoryView(dto)
    } catch (error) {
      // 이미 AI 본문이 있어요 → 새로 만들지 않고 기존 여행기를 열어요.
      if (error?.status === 409 && error.code === 'DUPLICATE_STORY') {
        const existing = await fetchServerStory(journeyId)
        if (existing) return existing
      }
      throw error
    }
  }
  // TODO(STY-01): const response = await fetch(`/api/v1/journeys/${journeyId}/story`,
  //   { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ journeyId }) })
  await wait(GENERATE_DELAY_MS)
  if (isError(scenario)) {
    throw new Error('LLM_CALL_FAILED')
  }
  // 이미 있으면 새로 만들지 않아요(DUPLICATE_STORY → STY-02). 사용자가 고친 본문을 덮어쓰지 않아요.
  const existing = readJourneyStory(journeyId)
  if (existing) return existing

  const body = buildMockStory(storyInput)
  const story = {
    body,
    savedBody: null,
    saved: false,
    editedByUser: false,
    rating: null,
    reuseIntent: null,
    evaluated: false,
    generatedAt: new Date().toISOString(),
    storyInput,
  }
  writeJourneyStory(journeyId, story)
  return story
}

// STY-02 자리: 없으면 null (서버는 404 TRAVEL_STORY_NOT_FOUND 예정)
export async function getJourneyStory(journeyId, { signal } = {}) {
  if (!USE_MOCK_API) return fetchServerStory(journeyId, { signal })
  // TODO(STY-02): GET /api/v1/journeys/{id}/story
  return readJourneyStory(journeyId)
}

// R-1 버튼 문구용 동기 조회 (mock 전용). 실제 모드는 R-1이 getJourneyStory로 따로 확인해요.
export function peekJourneyStory(journeyId) {
  if (!USE_MOCK_API) return null
  return readJourneyStory(journeyId)
}

// STY-03 자리: 본문 저장. 저장해도 R-3/R-5로 이동하지 않아요.
export async function saveJourneyStoryBody(journeyId, content, { scenario } = {}) {
  if (!USE_MOCK_API) {
    await ensureGuestSession()
    const dto = await apiRequest(storyPath(journeyId), { method: 'PUT', body: { content } })
    return toStoryView(dto, { saved: true })
  }
  // TODO(STY-03): PUT /api/v1/journeys/{id}/story { content }
  // TODO(R-5): 저장 성공 후 R-5 저장된 여행기 목록을 다시 불러오는 자리
  await wait(SAVE_DELAY_MS)
  const story = readJourneyStory(journeyId)
  if (!story) throw new Error('TRAVEL_STORY_NOT_FOUND')
  if (!content.trim()) throw new Error('INVALID_REQUEST')
  if (isError(scenario)) throw new Error('STORY_SAVE_FAILED')

  const saved = {
    ...story,
    body: content,
    savedBody: content,
    saved: true,
    editedByUser: story.editedByUser || content !== story.body,
  }
  writeJourneyStory(journeyId, saved)
  return saved
}

// STY-04 자리: 별점·재사용 의향. 여행기 저장과 따로예요(평가 안 해도 여행기는 남아요).
export async function rateJourneyStory(journeyId, { rating, reuseIntent }, { scenario, saved = false } = {}) {
  if (!USE_MOCK_API) {
    await ensureGuestSession()
    const dto = await apiRequest(storyPath(journeyId, '/rating'), { method: 'PUT', body: { rating, reuseIntent } })
    // 평가는 본문 저장 상태를 바꾸지 않아요(화면의 '저장했어요' 표시는 그대로)
    return toStoryView(dto, { saved })
  }
  // TODO(STY-04): PUT /api/v1/journeys/{id}/story/rating { rating, reuseIntent }
  // TODO(EVT-01): story_rated 이벤트도 남길지 팀 확인 필요(09_이벤트카탈로그 '제안')
  await wait(SAVE_DELAY_MS)
  const story = readJourneyStory(journeyId)
  if (!story) throw new Error('TRAVEL_STORY_NOT_FOUND')
  if (isError(scenario)) throw new Error('RATING_SAVE_FAILED')

  const rated = { ...story, rating, reuseIntent, evaluated: true }
  writeJourneyStory(journeyId, rated)
  return rated
}
