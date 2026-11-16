import { REPLACEMENT_CANDIDATES } from '../mocks/data/replacementCandidates.js'
import { diffMinutes } from '../pages/edit/journeyEdit.js'
import { ApiError, USE_MOCK_API, apiRequest } from './apiClient.js'
import { toJourneyEditRequest } from './journeyEditAdapters.js'

/*
  M-2 Journey 수정에서 쓰는 API 자리. 응답 모양은 공통 규약 ApiResultDto { success, data, error }예요.

  - EDT-03 getReplacementCandidates: '바꾸기' → 장소 바꾸기 시트 후보
      mock / 실제 전환됨 (VITE_USE_MSW, journeyApi.js와 같은 방식)
  - EDT-01 previewJourneyEdit:       '변경사항 확인' → 서버 재계산 미리보기 (저장 안 함)
      mock / 실제 전환됨 (2026-10-29)
  - EDT-02 applyJourneyEdit:         '적용' → 저장
      mock / 실제 전환됨 (2026-10-30)
  되돌리기는 API 없이 화면에서 operations만 비워요.
*/

/*
  EDT-01 · EDT-02 공용 실제 요청: POST /api/v1/journeys/{journeyId}/edit/{preview|apply}
  body는 이미 만들어진 JourneyEditRequestDto { operations }예요.
  M-2(변경 diff로 만든 body)와 B-3(ADD body)가 같이 써요.
*/
export function sendJourneyEdit({ journeyId, action, body }) {
  if (!journeyId) return Promise.reject(new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' }))
  return apiRequest(`/api/v1/journeys/${encodeURIComponent(journeyId)}/edit/${action}`, {
    method: 'POST',
    body,
  })
}

function unwrap(result) {
  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

/*
  EDT-03 대체 후보: GET /api/v1/journeys/{journeyId}/items/{itemId}/candidates (Bearer)
  → data: ReplacementCandidateResponseDto[]
     { placeType, placeRefId, placeName, category, lat, lng, source, sourceUrl }

  - 실제 모드: journeyId · itemId만 써요. 인증·ApiResultDto 껍데기·오류는 apiClient.apiRequest가 맡아요.
    실제 응답에는 summary · durationMin이 없어요. 프론트에서 만들어 넣지 않아요 (시트는 있을 때만 보여줘요).
    실패하면 ApiError를 그대로 던져요. 임시 후보로 바꿔치기하지 않아요.
  - mock 모드: region · category · currentPlaceRefId로 mocks/data/replacementCandidates.js에서 골라요.
*/
export const REPLACEMENT_CANDIDATES_ARE_MOCK = USE_MOCK_API

export async function getReplacementCandidates({ journeyId, itemId, region, category, currentPlaceRefId }) {
  if (!USE_MOCK_API) {
    if (!journeyId || itemId == null) {
      throw new ApiError('Journey id 또는 장소 id가 없어요.', { code: 'CANDIDATE_TARGET_REQUIRED' })
    }
    const list = await apiRequest(
      `/api/v1/journeys/${encodeURIComponent(journeyId)}/items/${encodeURIComponent(itemId)}/candidates`,
    )
    return Array.isArray(list) ? list : []
  }

  const list = REPLACEMENT_CANDIDATES[region]?.[category] ?? []
  const result = {
    success: true,
    data: list.filter((candidate) => candidate.placeRefId !== currentPlaceRefId),
    error: null,
  }

  return unwrap(result)
}

/*
  EDT-01 수정 미리보기(저장 없음): POST /api/v1/journeys/{journeyId}/edit/preview (Bearer)
  body: JourneyEditRequestDto { operations }  ← journeyEditAdapters.toJourneyEditRequest()로 변환 (EDT-02와 공용)
  응답: JourneyEditPreviewResponseDto { items, before, after, deltaReturnMin, overAvailableTime, alternatives }

  실제 모드
  - changes(원본과 최종 수정본의 차이) · draft(최종 수정본 순서)로 서버 operations를 만들어 보내요.
  - conditionChanges는 보내지 않아요. 서버 DTO에 자리가 없어요.
    TODO(백엔드 계약 확인 필요): 보행 선호 · 음식 요청 · 집 도착 희망 시각 변경을 어떻게 보낼지
    (별도 필드 / 연산 type / SES-01 세션 조건 선반영) 정해지면 여기서 보내요.
  - 조건만 바꿨으면 operations가 0건이라 요청하지 않고 안내 오류를 던져요 (journeyEditAdapters).
  - 실패는 ApiError 그대로 던져요. mock 계산으로 바꿔치기하지 않아요.

  mock 모드: 화면에서 임시로 다시 계산한 Journey(editedJourney)로 귀가 시각 차이만 돌려줘요.
    availableTimeEnd만 가용시간 초과 판단에 쓰고, 보행·음식 조건으로 일정을 다시 계산하지 않아요.
*/
export const EDIT_PREVIEW_IS_MOCK = USE_MOCK_API

export async function previewJourneyEdit({
  journeyId,
  changes,
  draft,
  originalJourney,
  editedJourney,
  availableTimeEnd,
}) {
  if (!USE_MOCK_API) {
    if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
    const body = toJourneyEditRequest({ changes, draft })
    return sendJourneyEdit({ journeyId, action: 'preview', body })
  }

  const before = originalJourney.timing?.returnArrivalTime
  const after = editedJourney.timing?.returnArrivalTime
  const result = {
    success: true,
    data: {
      deltaReturnMin: diffMinutes(before, after),
      overAvailableTime: Boolean(availableTimeEnd && after && after.slice(11, 16) > availableTimeEnd),
      alternatives: [], // TODO: overAvailableTime일 때 서버가 대체 후보를 함께 줘요
    },
    error: null,
  }

  return unwrap(result)
}

/*
  EDT-02 수정 적용(저장): POST /api/v1/journeys/{journeyId}/edit/apply (Bearer)
  body: JourneyEditRequestDto { operations }  ← EDT-01과 같은 toJourneyEditRequest() 변환
  응답: JourneyResponseDto (JRN-02와 같은 모양) → 그대로 돌려줘요.

  실제 모드
  - EDT-01과 똑같이 changes · draft로 서버 operations를 만들어요. (화면의 raw operations는 보내지 않아요)
  - conditionChanges는 보내지 않아요. 서버 DTO에 자리가 없어요. (EDT-01과 같은 TODO)
  - 조건만 바꾼 경우는 operations가 0건이라 요청하지 않고 안내 오류를 던져요. (EDT-01과 같은 규칙)
  - 실패는 ApiError 그대로 던져요. 성공 처리로 바꿔치기하지 않아요.
  - 적용 후 B-1로 돌아가면 B-1이 getJourney()로 JRN-02를 다시 읽어서 저장된 수정본을 보여줘요.
    그래서 여기서 로컬 Journey를 따로 만들어 덮어쓰지 않아요.

  mock 모드: 서버를 부르지 않고 성공만 돌려줘요. (B-1은 원래 mock Journey를 다시 보여줘요)
*/
export async function applyJourneyEdit({ journeyId, changes, draft, operations, conditionChanges = {} }) {
  if (!USE_MOCK_API) {
    if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
    const body = toJourneyEditRequest({ changes, draft })
    return sendJourneyEdit({ journeyId, action: 'apply', body })
  }

  const result = {
    success: true,
    data: { journeyId, appliedCount: operations.length, appliedConditions: Object.keys(conditionChanges) },
    error: null,
  }

  return unwrap(result)
}
