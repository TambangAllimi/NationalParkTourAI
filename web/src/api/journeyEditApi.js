import { REPLACEMENT_CANDIDATES } from '../mocks/data/replacementCandidates.js'
import { diffMinutes } from '../pages/edit/journeyEdit.js'

/*
  M-2 Journey 수정에서 쓰는 API 자리. 지금은 전부 임시 데이터를 돌려줘요. (journeyApi.js와 같은 방식)
  응답 모양은 공통 규약 ApiResultDto { success, data, error } 그대로예요.
  API를 연결할 때는 각 함수의 mock 한 줄을 주석의 fetch 코드로 바꾸면 돼요.

  - EDT-03 getReplacementCandidates: '바꾸기' → 장소 바꾸기 시트 후보
  - EDT-01 previewJourneyEdit:       '변경사항 확인' → 귀가 시각 변화 (저장 안 함)
  - EDT-02 applyJourneyEdit:         '적용' → 저장
  되돌리기는 API 없이 화면에서 operations만 비워요.
*/

function unwrap(result) {
  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

/*
  EDT-03 대체 후보: GET /api/v1/journeys/{journeyId}/items/{itemId}/candidates
  region·category·currentPlaceRefId는 임시 데이터 고르기용이에요. 실제 API는 itemId로 서버가 알아서 찾아요.
*/
export async function getReplacementCandidates({ region, category, currentPlaceRefId }) {
  const list = REPLACEMENT_CANDIDATES[region]?.[category] ?? []
  const result = {
    success: true,
    data: list.filter((candidate) => candidate.placeRefId !== currentPlaceRefId),
    error: null,
  }

  // API 연결 시 위 대신:
  // const response = await fetch(`/api/v1/journeys/${journeyId}/items/${itemId}/candidates`)
  // const result = await response.json()

  return unwrap(result)
}

/*
  EDT-01 수정 미리보기(저장 없음): POST /api/v1/journeys/{journeyId}/edit/preview
  body: { operations }
  응답: JourneyEditPreviewResponseDto { deltaReturnMin, overAvailableTime, alternatives }

  지금은 화면에서 임시로 다시 계산한 Journey(editedJourney)를 받아 귀가 시각 차이만 돌려줘요.
  conditionChanges: M-2에서 바꾼 조건만 모은 값 (예: { walkLevel: 'NORMAL', availableTimeEnd: '19:00' })
    TODO(백엔드 계약 확인 필요): JourneyEditRequestDto에는 operations만 있어요.
    장소 operations와 조건 변경을 한 요청에 어떤 모양으로 보낼지(별도 필드 / 연산 type / SES-01 선반영) 정해야 해요.
    mock은 availableTimeEnd만 가용시간 초과 판단에 쓰고, 보행·음식 조건으로 일정을 다시 계산하지 않아요.
  실제 API는 operations만 보내고, 서버가 Step B~D로 다시 계산해요.
  availableTimeEnd('20:00')는 D-3 조건의 '귀가 도착 마감'이에요. 실제로는 서버가 세션 조건으로 판단해요.
*/
export async function previewJourneyEdit({ originalJourney, editedJourney, availableTimeEnd }) {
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

  // API 연결 시 위 대신: (조건 변경 전달 방식은 백엔드 확인 후 body에 추가)
  // const response = await fetch(`/api/v1/journeys/${journeyId}/edit/preview`, {
  //   method: 'POST',
  //   headers: { 'Content-Type': 'application/json' },
  //   body: JSON.stringify({ operations, conditionChanges }),
  // })
  // const result = await response.json()

  return unwrap(result)
}

/*
  EDT-02 수정 적용(저장): POST /api/v1/journeys/{journeyId}/edit/apply
  body: { operations } → 응답: 바뀐 JourneyResponseDto

  지금은 서버도 임시 데이터도 바꾸지 않고 성공만 돌려줘요.
  TODO: 실제 API를 연결하면 B-1이 돌아갈 때 바뀐 Journey를 다시 불러와(JRN-02) 수정본이 보이게 해요.
*/
// conditionChanges도 EDT-01과 같은 방식으로 함께 보내요. (TODO: 백엔드 계약 확인)
export async function applyJourneyEdit({ journeyId, operations, conditionChanges = {} }) {
  const result = {
    success: true,
    data: { journeyId, appliedCount: operations.length, appliedConditions: Object.keys(conditionChanges) },
    error: null,
  }

  // API 연결 시 위 대신 fetch(`/api/v1/journeys/${journeyId}/edit/apply`, { method: 'POST', body: JSON.stringify({ operations }) })

  return unwrap(result)
}
