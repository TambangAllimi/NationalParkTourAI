import { ApiError } from './apiClient.js'

/*
  M-2 화면 값 ↔ 실제 서버 DTO 변환 (EDT-01 미리보기 · EDT-02 적용 공용)

  화면은 지금처럼 operations(↑/↓ 한 번마다 REORDER, 빼기, 바꾸기)를 쌓아요.
  서버로 보낼 때만, 쌓인 operations가 아니라 '원본과 최종 수정본의 실제 차이'(getEditChanges 결과)로
  서버 JourneyEditOperationDto 목록을 새로 만들어요. → ↑/↓를 여러 번 눌러도 REORDER는 최대 1건.

  서버 규칙 (operations는 배열 순서대로 적용, 1~20건)
    REMOVE  { type, itemId, add: null, replace: null, reorder: null }
    REPLACE { type, itemId, add: null, replace: { placeType, placeRefId }, reorder: null }
    REORDER { type, itemId: null, add: null, replace: null, reorder: { orderedItemIds } }
      orderedItemIds = 그 시점 일정의 모든 itemId를 한 번씩 (전체 순서)
  보내는 순서: REMOVE → REORDER → REPLACE
    - REMOVE를 먼저 해야 REORDER가 '남은 항목 전체'를 정확히 담을 수 있어요.
    - 서버는 REPLACE 뒤에도 같은 자리(itemId)를 유지하지만, 순서를 고정해 두면 헷갈리지 않아요.
  REPLACE에는 placeType · placeRefId만 보내요. (이름·카테고리·체류시간 등 화면용 값은 보내지 않아요)
  EDT-01과 EDT-02는 같은 JourneyEditRequestDto { operations }를 받고 서버도 같은 연산 규칙을 써요.
  → 두 요청 모두 toJourneyEditRequest() 하나로 만들어요.
*/
const MAX_OPERATIONS = 20

const operation = (type, fields) => ({ type, itemId: null, add: null, replace: null, reorder: null, ...fields })

export function toJourneyEditRequest({ changes, draft }) {
  const removes = changes
    .filter((change) => change.type === 'REMOVE')
    .map((change) => operation('REMOVE', { itemId: change.itemId }))

  const reorders = changes.some((change) => change.type === 'REORDER')
    ? [operation('REORDER', { reorder: { orderedItemIds: draft.map((entry) => entry.itemId) } })]
    : []

  const replaces = changes
    .filter((change) => change.type === 'REPLACE')
    .map((change) =>
      operation('REPLACE', {
        itemId: change.itemId,
        replace: { placeType: change.after.placeType, placeRefId: change.after.placeRefId },
      }),
    )

  const operations = [...removes, ...reorders, ...replaces]

  // 조건만 바꾼 경우: 서버 EDT-01은 operations만 받고 1건 이상이어야 해요 → 보내지 않고 화면에 알려줘요
  if (operations.length === 0) {
    throw new ApiError(
      '조건 변경만으로는 아직 서버 미리보기를 계산할 수 없어요. 장소를 빼거나 바꾸거나 순서를 바꿔 주세요.',
      { code: 'EDIT_CONDITIONS_ONLY', userFacing: true },
    )
  }
  if (operations.length > MAX_OPERATIONS) {
    throw new ApiError(`한 번에 바꿀 수 있는 장소는 ${MAX_OPERATIONS}건까지예요.`, {
      code: 'EDIT_TOO_MANY_OPERATIONS',
      userFacing: true,
    })
  }

  return { operations }
}

/*
  EDT-01 응답(JourneyEditPreviewResponseDto) → 확인 화면용 Journey 2개
    previewJourney  : 서버가 다시 계산한 수정 후 일정 (items + after)
    previewOriginal : 비교용 원래 일정 (원본 items + before)
  응답 값은 그대로 써요. 시각·이동시간을 프론트에서 다시 만들지 않아요.

  화면 표시용으로만 붙이는 값 (서버로 다시 보내지 않아요)
  - 서버 응답에서 바뀐 항목의 itemId는 null이에요. 같은 순서의 수정본 자리(draft)와 장소가 같으면
    그 자리의 itemId · replaced · original을 붙여서 '바뀜' 표시와 '원래 · 장소명'을 보여줘요.
  - 자리가 맞지 않으면 이 값들을 붙이지 않고, 목록 key만 순서 번호로 써요.
*/
export function toPreviewJourneys(journey, draft, data) {
  if (!journey || !Array.isArray(data?.items)) return null

  const items = data.items.map((item, index) => {
    const entry = draft[index]
    const sameSlot = entry && entry.placeType === item.placeType && entry.placeRefId === item.placeRefId
    if (sameSlot) {
      return { ...item, itemId: item.itemId ?? entry.itemId, replaced: entry.replaced, original: entry.original }
    }
    return { ...item, itemId: item.itemId ?? `preview-${index}` }
  })

  return {
    previewJourney: { ...journey, items, timing: data.after ?? journey.timing },
    previewOriginal: { ...journey, timing: data.before ?? journey.timing },
  }
}

/*
  B-3 '일정에 추가' 요청 본문 (EDT-01 미리보기 · EDT-02 적용 공용)
  서버 JourneyEditOperationDto의 ADD는 add 객체 안에 값을 넣어요(평평한 필드가 아니에요).
    { operations: [{ type: 'ADD', add: { placeType, placeRefId, afterSeqNo } }] }
  afterSeqNo = 이 seqNo 항목 뒤에 넣기(0이면 맨 앞). 서버 허용 범위: 완료 항목 수 이상 ~ 현재 항목 수 이하.
*/
export function toAddPlaceRequest({ placeType = 'LOCAL_POI', placeRefId, afterSeqNo }) {
  return { operations: [{ type: 'ADD', add: { placeType, placeRefId, afterSeqNo } }] }
}

// 현재 일정의 마지막 장소 seqNo (항목이 없으면 0) → 그 뒤에 새 장소를 넣어요
export function lastSeqNoOf(items) {
  if (!Array.isArray(items) || items.length === 0) return 0
  return items.reduce((max, item) => (Number.isInteger(item?.seqNo) && item.seqNo > max ? item.seqNo : max), 0)
}
