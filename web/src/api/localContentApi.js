import { LOCAL_CONTENTS, ADD_PREVIEWS, DEFAULT_ADD_PREVIEW } from '../mocks/data/localContents.js'
import { ApiError, USE_MOCK_API } from './apiClient.js'
import { getJourney } from './journeyApi.js'
import { lastSeqNoOf, toAddPlaceRequest } from './journeyEditAdapters.js'
import { sendJourneyEdit } from './journeyEditApi.js'

/*
  B-2 / B-3에서 쓰는 API 자리. 지금은 전부 임시 데이터를 돌려줘요. (themeApi.js와 같은 방식)
  응답 모양은 공통 규약 ApiResultDto { success, data, error } 그대로예요.
  API를 연결할 때는 각 함수의 mock 호출 한 줄을 주석의 fetch 코드로 바꾸면 돼요.
*/

function unwrap(result) {
  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

/*
  PLC-01 지역 콘텐츠 목록: GET /api/v1/places/local?journeyId=&category=
  region은 임시 데이터 고르기용이에요. 실제 API는 journeyId로 권역을 알아서 걸러줘요.
*/
// 실제 API로 바꿀 때는 { journeyId, category }를 받아요.
export async function getLocalContents({ region }) {
  const result = { success: true, data: mockLocalContents(region), error: null }

  // API 연결 시 위 한 줄 대신:
  // const response = await fetch(`/api/v1/places/local?journeyId=${journeyId}`)
  // const result = await response.json()

  return unwrap(result)
}

function mockLocalContents(region) {
  const inRegion = LOCAL_CONTENTS.filter((content) => content.region === region)
  return inRegion.length > 0 ? inRegion : LOCAL_CONTENTS.filter((c) => c.region === 'NAEJANGSAN')
}

/*
  EDT-01 추가 미리보기(저장 없음): POST /api/v1/journeys/{journeyId}/edit/preview
  body (서버 DTO 기준, add 객체 안에 넣어요):
    { operations: [{ type: 'ADD', add: { placeType: 'LOCAL_POI', placeRefId: poiId, afterSeqNo } }] }
  실제 모드
  - JRN-02로 지금 일정을 읽고, 마지막 장소의 seqNo를 afterSeqNo로 써요(빈 일정이면 0) → 맨 뒤에 추가.
  - 응답(JourneyEditPreviewResponseDto)에 보낸 body를 request로 붙여 돌려줘요.
    적용(addToJourney)은 이 request를 그대로 다시 보내요. (미리보기와 같은 본문)
  - 실패는 ApiError 그대로 던져요.
  mock 모드: 아래 임시 데이터.
*/
export async function previewAddToJourney({ journeyId, poiId, signal }) {
  if (!USE_MOCK_API) {
    if (!journeyId) throw new ApiError('일정 ID가 없어요.', { code: 'JOURNEY_ID_REQUIRED' })
    const journey = await getJourney(journeyId)
    if (signal?.aborted) throw new DOMException('Aborted', 'AbortError')
    const request = toAddPlaceRequest({ placeRefId: poiId, afterSeqNo: lastSeqNoOf(journey?.items) })
    const data = await sendJourneyEdit({ journeyId, action: 'preview', body: request })
    return { ...data, request }
  }

  const result = { success: true, data: ADD_PREVIEWS[poiId] ?? DEFAULT_ADD_PREVIEW, error: null }

  // API 연결 시 위 한 줄 대신 fetch(`/api/v1/journeys/${journeyId}/edit/preview`, { method: 'POST', ... })

  return unwrap(result)
}

/*
  EDT-02 추가 적용(저장): POST /api/v1/journeys/{journeyId}/edit/apply
  실제 모드: 미리보기 때 만든 request를 그대로 보내요. 응답은 저장된 JourneyResponseDto.
    B-1로 돌아가면 B-1이 getJourney로 서버 일정을 다시 읽어요(여기서 로컬 덮어쓰기 없음).
  mock 모드: 서버를 바꾸지 않고 성공만 돌려줘요.
*/
export async function addToJourney({ journeyId, poiId, request }) {
  if (!USE_MOCK_API) {
    if (!request) throw new ApiError('미리보기를 먼저 확인해 주세요.', { code: 'ADD_PREVIEW_REQUIRED', userFacing: true })
    return sendJourneyEdit({ journeyId, action: 'apply', body: request })
  }

  const result = { success: true, data: { journeyId, addedPoiId: poiId }, error: null }

  // API 연결 시 위 한 줄 대신 fetch(`/api/v1/journeys/${journeyId}/edit/apply`, { method: 'POST', ... })

  return unwrap(result)
}
