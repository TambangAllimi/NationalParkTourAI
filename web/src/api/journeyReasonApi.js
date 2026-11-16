import { ITEM_REASON_DETAILS } from '../mocks/data/itemReasons.js'
import { MOCK_JOURNEYS } from '../mocks/data/journeys.js'
import { getSourceMeta } from '../pages/journey/journeyOptions.js'
import { ApiError, USE_MOCK_API } from './apiClient.js'
import { getJourney } from './journeyApi.js'

/*
  M-5 추천 이유·정보 출처 조회

  [실제 모드 VITE_USE_MSW=false] 설계서대로 별도 API 없이 JRN-02(getJourney)를 재사용해요.
  - journey.items에서 itemId가 같은 항목을 찾아 recommendReason · source · sourceUrl만 써요.
  - reasonStatus는 Journey 전체 값(PENDING | DONE | FAILED). PENDING이면 화면이 다시 조회해요(REASON_POLLING).
  - 서버에 없는 상세 설명(details)·조건 태그(tags)는 빈 배열로 넘겨 화면에서 생략돼요.
  - 정보 출처는 source(공식정보/참고정보) 하나 + sourceUrl(없으면 '원문 링크 준비 중').
  - 항목이 없으면 ApiError code 'ITEM_NOT_FOUND'.

  [mock 모드] 아래 기존 mock 그대로예요. (아래 설명은 mock 시절 제안 모양이에요)

  GET /api/v1/journeys/{journeyId}/items/{itemId}/reason
  응답 모양(임시 제안, ItemReasonResponseDto):
  {
    journeyId, itemId,
    placeName, category, durationMin,      // journey_item 스냅샷 값
    source,                                // DataSource (PLAN_A_OFFICIAL → 공식정보, 그 외 → 참고정보)
    reasonStatus,                          // PENDING | DONE | FAILED (Journey의 Step E 상태)
    recommendReason,                       // 추천 요약 (Step E 결과, 없으면 null)
    details: [string],                     // 상세 추천 이유
    tags: [{ icon, label }],               // 추천에 쓰인 조건
    sources: [{ title, organization, description, url }]  // 정보 출처 목록
  }

  TODO(백엔드 계약 확인)
  - API 설계서 v1.2에는 이 주소가 아직 없어요. 설계서는 "M-5는 JRN-02 응답을 별도 호출 없이 재사용"이에요.
    → 별도 API를 만들지, JRN-02 item의 recommendReason·source·sourceUrl만 쓸지 팀 결정 필요.
    → JRN-02만 쓰기로 하면 이 파일 안에서 getJourney() 결과를 같은 모양으로 바꿔 주면 화면은 그대로예요.
  - details · tags · sources(여러 개) · organization · description 필드는 설계서에 없어요(지금은 sourceUrl 하나).
  - 응답은 공통 규약 ApiResultDto { success, data, error } 를 따라요.
*/
const MOCK_DELAY_MS = 300

// 실제 모드에서만 PENDING 동안 다시 조회해요 (mock은 기존처럼 한 번만)
export const REASON_POLLING = !USE_MOCK_API

export async function getItemReason(journeyId, itemId) {
  if (!USE_MOCK_API) return getItemReasonFromJourney(journeyId, itemId)

  const result = await fetchReasonMock(journeyId, itemId)

  // API 연결 시 위 한 줄 대신:
  // const response = await fetch(`/api/v1/journeys/${journeyId}/items/${itemId}/reason`)
  // const result = await response.json()

  if (!result.success) {
    throw new Error(result.error?.code ?? 'UNKNOWN_ERROR')
  }
  return result.data
}

async function getItemReasonFromJourney(journeyId, itemId) {
  const journey = await getJourney(journeyId)
  const item = journey?.items?.find((candidate) => String(candidate.itemId) === String(itemId))
  if (!item) throw new ApiError('일정에서 이 장소를 찾지 못했어요.', { code: 'ITEM_NOT_FOUND' })

  return {
    journeyId,
    itemId: item.itemId,
    placeName: item.placeName,
    category: item.category,
    durationMin: item.durationMin,
    source: item.source,
    reasonStatus: journey.reasonStatus,
    recommendReason: item.recommendReason ?? null,
    details: [],
    tags: [],
    sources: [{ title: getSourceMeta(item.source).label, organization: null, description: null, url: item.sourceUrl ?? null }],
    // 실제 서버 링크라 '예시 주소' 안내를 띄우지 않아요
    exampleLinks: false,
  }
}

function fetchReasonMock(journeyId, itemId) {
  return new Promise((resolve) => {
    setTimeout(() => {
      const journey = Object.values(MOCK_JOURNEYS).find((mock) => mock.journeyId === journeyId)
      const item = journey?.items.find((candidate) => String(candidate.itemId) === String(itemId))

      if (!journey || !item) {
        resolve({ success: false, data: null, error: { code: 'ITEM_NOT_FOUND' } })
        return
      }

      const extra = ITEM_REASON_DETAILS[item.itemId] ?? { details: [], tags: [], sources: [] }
      // 추천 이유가 있는 장소는 Step E가 끝난 것으로 봐요. (mock은 Journey 전체가 PENDING이라 장소별로 판단)
      const reasonStatus = item.recommendReason ? 'DONE' : journey.reasonStatus

      resolve({
        success: true,
        data: {
          journeyId,
          itemId: item.itemId,
          placeName: item.placeName,
          category: item.category,
          durationMin: item.durationMin,
          source: item.source,
          reasonStatus,
          recommendReason: item.recommendReason,
          details: item.recommendReason ? extra.details : [],
          tags: item.recommendReason ? extra.tags : [],
          sources: extra.sources,
          exampleLinks: true,
        },
        error: null,
      })
    }, MOCK_DELAY_MS)
  })
}
