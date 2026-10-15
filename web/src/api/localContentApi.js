import { LOCAL_CONTENTS, ADD_PREVIEWS, DEFAULT_ADD_PREVIEW } from '../mocks/data/localContents.js'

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
  body: { operations: [{ type: 'ADD', placeType: 'LOCAL_POI', placeRefId: poiId, afterSeqNo }] }
  TODO: afterSeqNo(어디에 끼울지)는 서버가 정할지 화면이 정할지 확인 필요
*/
// 실제 API로 바꿀 때는 { journeyId, poiId }를 받아요.
export async function previewAddToJourney({ poiId }) {
  const result = { success: true, data: ADD_PREVIEWS[poiId] ?? DEFAULT_ADD_PREVIEW, error: null }

  // API 연결 시 위 한 줄 대신 fetch(`/api/v1/journeys/${journeyId}/edit/preview`, { method: 'POST', ... })

  return unwrap(result)
}

/*
  EDT-02 추가 적용(저장): POST /api/v1/journeys/{journeyId}/edit/apply
  지금은 서버를 바꾸지 않고 성공했다고만 돌려줘요.
  TODO: 실제로는 바뀐 JourneyResponseDto가 오니, B-1로 돌아갈 때 그 Journey를 보여줘야 해요.
*/
export async function addToJourney({ journeyId, poiId }) {
  const result = { success: true, data: { journeyId, addedPoiId: poiId }, error: null }

  // API 연결 시 위 한 줄 대신 fetch(`/api/v1/journeys/${journeyId}/edit/apply`, { method: 'POST', ... })

  return unwrap(result)
}
