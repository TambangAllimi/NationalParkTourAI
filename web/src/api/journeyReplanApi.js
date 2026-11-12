import { buildReplanProposal } from '../pages/manage/replan/replanProposalMock.js'
import { ApiError, USE_MOCK_API, apiRequest } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'

/*
  M-3 / M-4 재계획 API (VITE_USE_MSW로 mock / 실제 전환, 2026-11-12)

  실제 모드 (백엔드 docs/contracts/replan.propose.json · replan.confirm.json 기준)
  - EDT-05 응답: { before, after, beforeTiming, afterTiming, reasonText, reasonCodes }
      읽기 전용이에요. 새 항목은 itemId가 null이에요(여러 개일 수 있어요).
      reasonText는 서버가 만든 '변경 이유' 문장, reasonCodes는 서버가 실제로 쓴 사유 코드예요.
  - EDT-06 body: EDT-05 응답의 reasonCodes + 처음 보낸 사용자 reasonText + 제안 때와 같은 currentTime·좌표
      (서버는 제안을 보관하지 않고 같은 입력으로 다시 계산해요) → 응답은 JRN-02 모양 Journey
  - 409: INVALID_STATUS_TRANSITION(종료된 여행) / EDIT_CONFLICT(다른 요청이 먼저 일정을 바꿈)

  아래 설명은 mock 모드 기준이에요.

  1) EDT-05 POST /api/v1/journeys/{journeyId}/replan            ← M-3 '변경안 확인'
     body: ReplanRequestDto { reasonCodes, targetItemId, reasonText, currentTime, currentLat, currentLng }
     응답: ReplanProposalResponseDto { before, after, reasonText } → M-4 비교 화면에서 써요
     설계서: 저장하지 않는 '제안' 단계예요. Journey는 여기서 바뀌지 않아요.

  2) EDT-06 POST /api/v1/journeys/{journeyId}/replan/confirm    ← M-4 '변경안 적용'
     body: ReplanConfirmRequestDto (설계서: EDT-05와 같은 구조)
     응답: JourneyResponseDto (남은 일정이 바뀐 Journey 전체)
     설계서 AT-02: 같은 입력으로 엔진을 다시 돌려 남은 일정을 교체해요.

  TODO(백엔드 계약 확인)
  - ReplanConfirmRequestDto 최종 필드 (EDT-05와 정말 같은지, proposalId 같은 값이 필요한지)
  - reasonCodes를 confirm에도 그대로 보내는지
  - currentTime 형식(ISO, +09:00 여부)과 currentLat/currentLng(위치 사용 여부)
  - EDT-05에서 본 변경안과 EDT-06 적용 결과가 똑같다는 걸 어떻게 보장하는지
    (같은 입력 재실행인지, 제안을 서버에 잠깐 저장하는지)
  - 실제 적용 후에는 EDT-06 응답(또는 JRN-06 다시 조회)으로 M-1 Journey를 바꿔요.
  지금 mock 변경안은 서버에 저장된 확정안이 아니에요. 화면 확인용 계산 결과예요.

  임시 확인용 scenario (M-1 주소 뒤에 붙여요)
  - ?replan=ERROR           변경안 요청 실패
  - ?replanApply=ERROR      변경안 적용 항상 실패
  - ?replanApply=ERROR_ONCE 첫 적용만 실패 (다시 시도하면 성공)
*/
const MOCK_DELAY_MS = 800

// mockContext: 서버가 없어서 mock 계산에만 쓰는 값 { journey, lockedKeys }. 실제 API에는 보내지 않아요.
export async function requestReplanProposal(journeyId, request, { scenario, mockContext } = {}) {
  if (!USE_MOCK_API) return postReplan(journeyId, '/replan', request)

  const result = await fetchReplanMock(request, scenario, mockContext)

  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

// mockJourney: M-4에서 본 변경안 Journey. 실제 API에서는 서버 응답 Journey를 써요.
export async function confirmReplan(journeyId, request, { scenario, mockJourney } = {}) {
  if (!USE_MOCK_API) return postReplan(journeyId, '/replan/confirm', request)

  const result = await fetchConfirmMock(scenario, mockJourney)

  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

// 실제 모드: 오류는 ApiError로 던져요 (화면은 getErrorMessage로 서버 문구를 보여줘요)
async function postReplan(journeyId, suffix, body) {
  if (!journeyId) throw new ApiError('Journey id가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
  await ensureGuestSession()
  return apiRequest(`/api/v1/journeys/${encodeURIComponent(journeyId)}${suffix}`, { method: 'POST', body })
}

function fetchReplanMock(request, scenario, mockContext) {
  return new Promise((resolve) => {
    setTimeout(() => {
      if (scenario?.toUpperCase() === 'ERROR' || !mockContext?.journey) {
        resolve({ success: false, data: null, error: { code: 'REPLAN_FAILED' } })
        return
      }
      const data = buildReplanProposal({ ...mockContext, request })
      resolve({ success: true, data, error: null })
    }, MOCK_DELAY_MS)
  })
}

let confirmAttempts = 0

function fetchConfirmMock(scenario, mockJourney) {
  return new Promise((resolve) => {
    setTimeout(() => {
      const mode = scenario?.toUpperCase()
      confirmAttempts += 1
      const fail = mode === 'ERROR' || (mode === 'ERROR_ONCE' && confirmAttempts === 1)
      if (fail || !mockJourney) {
        resolve({ success: false, data: null, error: { code: 'REPLAN_CONFIRM_FAILED' } })
        return
      }
      resolve({ success: true, data: mockJourney, error: null })
    }, MOCK_DELAY_MS)
  })
}
