/*
  M-2 Journey 수정 helper (화면 없이 계산만 해요)

  원본 Journey는 그대로 두고, 사용자가 누른 편집을 operations 목록에만 쌓아요.
  화면에 보이는 수정본(draft)은 '원본 items + operations'로 매번 다시 계산해요.
  → 되돌리기는 operations를 비우기만 하면 원본으로 돌아가요. (API 호출 없음)

  operation 모양 (설계서 JourneyEditOperationDto: type = REMOVE / REPLACE / REORDER / ADD)
    { type: 'REMOVE', itemId }
    { type: 'REPLACE', itemId, placeType, placeRefId, placeName, category, durationMin, source }
    { type: 'REORDER', itemId, direction: 'UP' | 'DOWN' }
  화면 안에서만 쓰는 모양이에요. 실제 서버(EDT-01)로 보낼 때는 api/journeyEditAdapters.js가
  원본과 최종 수정본의 차이로 서버 모양(REORDER는 orderedItemIds 전체 순서)을 새로 만들어요.
*/

export const EDIT_TYPE = {
  REMOVE: 'REMOVE',
  REPLACE: 'REPLACE',
  REORDER: 'REORDER',
}

// 화면 표시용 이름 (변경된 항목 주황 표시)
export const EDIT_TYPE_LABELS = {
  REMOVE: '빠짐',
  REPLACE: '바뀜',
  REORDER: '순서 변경',
}

// 원래 이웃이 아니던 두 장소 사이 이동시간을 모를 때 쓰는 임시 값(분). 화면에는 '추정'으로 보여줘요.
// TODO: EDT-01 미리보기를 연결하면 서버가 계산한 이동시간을 써요.
const MOCK_TRAVEL_MIN = 20

const MINUTE_MS = 60 * 1000
const KST_OFFSET_MS = 9 * 60 * MINUTE_MS

// 서버 시각(Java OffsetDateTime) 문자열 → ms. 형식이 다르거나 비어 있으면 null이에요.
//   예) 2026-11-07T09:00:00+09:00, 2026-11-07T00:00:00.123456789Z
//   소수점 초는 브라우저마다 받아들이는 자릿수가 달라서 3자리(ms)로 맞춘 뒤 읽어요.
const OFFSET_DATE_TIME = /^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2})(?::(\d{2})(?:\.(\d+))?)?(Z|[+-]\d{2}:\d{2})$/
const toMs = (dateTime) => {
  if (typeof dateTime !== 'string') return null
  const match = OFFSET_DATE_TIME.exec(dateTime.trim())
  if (!match) return null
  const [, minute, second = '00', fraction = '', offset] = match
  const ms = Date.parse(`${minute}:${second}.${fraction.padEnd(3, '0').slice(0, 3)}${offset}`)
  return Number.isFinite(ms) ? ms : null
}
// ms에 분을 더해요. 어느 한쪽이라도 모르면 시각을 지어내지 않고 null로 둬요.
const addMinutes = (ms, minutes) => (ms == null || minutes == null ? null : ms + minutes * MINUTE_MS)
// 시각 문자열은 서버 형식(+09:00) 그대로 만들어요. 모르는 시각(null)은 null로 둬요. (화면에는 빈칸)
const toKstString = (ms) =>
  Number.isFinite(ms) ? `${new Date(ms + KST_OFFSET_MS).toISOString().slice(0, 19)}+09:00` : null
const dateOf = (dateTime) => dateTime?.slice(0, 10) ?? null

function sortBySeq(items) {
  return [...items].sort((a, b) => a.seqNo - b.seqNo)
}

/*
  원본 items + operations → 수정본 items (순서만 바뀐 상태, 시각은 아직 원래 값)
  각 항목에 original(원래 항목)과 replaced(바꾸기 여부)를 붙여 둬요.
  자리(itemId)는 바꾸기를 해도 그대로예요. (EDT-03도 itemId 자리를 대체해요)
*/
export function applyOperations(originalItems, operations) {
  let draft = sortBySeq(originalItems).map((item) => ({ ...item, original: item, replaced: false }))

  operations.forEach((op) => {
    const index = draft.findIndex((entry) => entry.itemId === op.itemId)
    if (index === -1) return

    if (op.type === EDIT_TYPE.REMOVE) {
      draft = draft.filter((_, i) => i !== index)
    }

    if (op.type === EDIT_TYPE.REPLACE) {
      draft = draft.map((entry, i) =>
        i === index
          ? {
              ...entry,
              placeType: op.placeType,
              placeRefId: op.placeRefId,
              placeName: op.placeName,
              category: op.category,
              durationMin: op.durationMin,
              source: op.source ?? null,
              sourceUrl: null,
              recommendReason: null, // 추천 이유는 적용(EDT-02) 후 서버가 새로 만들어요
              replaced: true,
            }
          : entry,
      )
    }

    if (op.type === EDIT_TYPE.REORDER) {
      const target = index + (op.direction === 'UP' ? -1 : 1)
      if (!canSwap(draft, index, target)) return
      const next = [...draft]
      ;[next[index], next[target]] = [next[target], next[index]]
      draft = next
    }
  })

  return draft
}

// 순서 바꾸기는 같은 날 안에서만, 숙소는 움직이지 않아요.
function canSwap(draft, index, target) {
  const a = draft[index]
  const b = draft[target]
  if (!a || !b) return false
  if (a.category === 'LODGING' || b.category === 'LODGING') return false
  return dateOf(a.original.arrivalTime) === dateOf(b.original.arrivalTime)
}

/*
  카드별로 누를 수 있는 버튼 계산
  - 숙소(LODGING): 바꾸기만 가능 (빼거나 옮기면 1박 2일 일정이 성립하지 않아요)
  - 빼기: 그날 장소가 하나만 남았으면 막아요
  - 순서: 같은 날 이웃과만 바꿀 수 있어요
*/
export function getEditLimits(draft, itemId) {
  const index = draft.findIndex((entry) => entry.itemId === itemId)
  const entry = draft[index]
  if (!entry) return { canMoveUp: false, canMoveDown: false, canRemove: false }

  const day = dateOf(entry.original.arrivalTime)
  const sameDayPlaces = draft.filter(
    (other) => dateOf(other.original.arrivalTime) === day && other.category !== 'LODGING',
  )

  return {
    canMoveUp: canSwap(draft, index, index - 1),
    canMoveDown: canSwap(draft, index, index + 1),
    canRemove: entry.category !== 'LODGING' && sameDayPlaces.length > 1,
  }
}

/*
  수정본 items → 시각을 다시 계산한 수정본 Journey (임시 미리보기 계산)

  서버(EDT-01)처럼 경로를 다시 찾지 않고, 원본 시간표를 최대한 그대로 이어 붙여요.
  - 도착 = 앞 장소 출발 + 이동시간 + (원래 일정에 있던 여유시간)
  - 출발 = 도착 + 체류시간. 숙소는 원래 체크아웃 시각 그대로
  - 이동시간: 원래도 이웃이던 두 지점이면 원래 값, 새로 이웃이 된 지점이면 임시 20분(추정)
  - 귀가 = 마지막 장소 출발 + 귀가 이동시간 + 원래 여유시간
  편집이 없으면(순서·장소가 원본과 같으면) 다시 계산하지 않고 원본 Journey 시각을 그대로 써요.

  결과는 JourneyResponseDto 모양이라 buildJourneyRoute()에 그대로 넣을 수 있어요.
  TODO: EDT-01 연결 후에는 서버가 다시 계산한 값으로 바꿔요. (지금 값은 화면 확인용)
*/
export function buildEditedJourney(journey, draft) {
  const { timing } = journey
  const originals = sortBySeq(journey.items)
  const lastOriginal = originals[originals.length - 1]

  // 순서·장소가 원본과 같으면(처음 진입, 되돌리기 후) 다시 계산하지 않고 원본 시각을 그대로 써요.
  const unchanged =
    draft.length === originals.length &&
    draft.every((entry, i) => entry.itemId === originals[i].itemId && !entry.replaced)
  if (unchanged) return { ...journey, items: draft }

  // 읽을 수 없는 시각은 개발 모드에서만 어떤 값인지 콘솔에 알려 줘요.
  const invalid = []
  const readTime = (value, label) => {
    const ms = toMs(value)
    if (ms == null) invalid.push(`${label}=${JSON.stringify(value)}`)
    return ms
  }
  const departureMs = readTime(timing.departureTime, 'timing.departureTime')
  const departOf = new Map(originals.map((item) => [item.itemId, readTime(item.departureTime, `item ${item.itemId} departureTime`)]))

  // 원래 일정에서 '각 장소 바로 앞에 있던 여유시간' (계산할 수 없으면 null)
  const gapById = new Map(
    originals.map((item, i) => {
      const prevDepart = i === 0 ? departureMs : departOf.get(originals[i - 1].itemId)
      const arrival = readTime(item.arrivalTime, `item ${item.itemId} arrivalTime`)
      const travel = (i === 0 ? timing.originTravelMin : originals[i - 1].travelTimeToNextMin) ?? 0
      const gap = prevDepart == null || arrival == null ? null : Math.max(0, (arrival - prevDepart) / MINUTE_MS - travel)
      return [item.itemId, gap]
    }),
  )
  const returnArrivalMs = readTime(timing.returnArrivalTime, 'timing.returnArrivalTime')
  const lastDepart = departOf.get(lastOriginal.itemId)
  const returnGap =
    returnArrivalMs == null || lastDepart == null
      ? null
      : Math.max(0, (returnArrivalMs - lastDepart) / MINUTE_MS - (timing.returnTravelMin ?? 0))
  const originalNextId = new Map(originals.map((item, i) => [item.itemId, originals[i + 1]?.itemId ?? null]))

  if (import.meta.env.DEV && invalid.length > 0) {
    console.warn('[M-2] 읽을 수 없는 시각이 있어 해당 시각은 빈칸으로 둬요:', invalid)
  }

  // 출발지 → 첫 장소
  const first = draft[0]
  const sameFirst = first?.itemId === originals[0]?.itemId
  const originTravelMin = timing.originTravelMin ?? 0
  const originTravelEstimated = Boolean(timing.originTravelEstimated || !sameFirst || first?.replaced)

  let cursor = departureMs
  let travelIn = originTravelMin

  const items = draft.map((entry, i) => {
    const next = draft[i + 1]
    const gap = gapById.get(entry.itemId)
    const arrival = addMinutes(cursor, gap == null ? null : travelIn + gap)
    const originalDepart = departOf.get(entry.itemId) ?? null
    const departure =
      entry.durationMin == null
        ? arrival == null
          ? originalDepart
          : Math.max(arrival, originalDepart ?? arrival) // 숙소: 원래 체크아웃
        : addMinutes(arrival, entry.durationMin)

    let travelTimeToNextMin = null
    let travelEstimated = false
    if (next) {
      const wasNeighbor = originalNextId.get(entry.itemId) === next.itemId
      travelTimeToNextMin = wasNeighbor ? entry.original.travelTimeToNextMin ?? MOCK_TRAVEL_MIN : MOCK_TRAVEL_MIN
      travelEstimated = !wasNeighbor || entry.replaced || next.replaced || entry.original.travelEstimated
    }

    cursor = departure
    travelIn = travelTimeToNextMin ?? 0

    return {
      ...entry,
      seqNo: i + 1,
      arrivalTime: toKstString(arrival),
      departureTime: toKstString(departure),
      travelTimeToNextMin,
      travelEstimated,
    }
  })

  // 마지막 장소 → 귀가
  const last = draft[draft.length - 1]
  const sameLast = last?.itemId === lastOriginal?.itemId
  const returnTravelMin = timing.returnTravelMin ?? 0
  const returnArrival = addMinutes(cursor, returnGap == null ? null : returnTravelMin + returnGap)

  return {
    ...journey,
    items,
    timing: {
      ...timing,
      originTravelEstimated,
      returnTravelEstimated: Boolean(timing.returnTravelEstimated || !sameLast || last?.replaced),
      returnArrivalTime: toKstString(returnArrival),
    },
  }
}

/*
  원본과 수정본을 비교한 변경 목록 (operations 개수가 아니라 실제 차이로 계산해요)
  위↑ 아래↓를 한 번씩 눌러 제자리로 오면 변경 없음 → '변경사항 확인' 버튼이 다시 꺼져요.
  [{ type: 'REMOVE' | 'REPLACE' | 'REORDER', itemId, before, after }]
*/
export function getEditChanges(originalItems, draft) {
  const originals = sortBySeq(originalItems)
  const draftIds = draft.map((entry) => entry.itemId)
  const keptOrder = originals.map((item) => item.itemId).filter((id) => draftIds.includes(id))
  const changes = []

  originals.forEach((item) => {
    const after = draft.find((entry) => entry.itemId === item.itemId)
    if (!after) {
      changes.push({ type: EDIT_TYPE.REMOVE, itemId: item.itemId, before: item, after: null })
      return
    }
    if (after.placeRefId !== item.placeRefId || after.placeType !== item.placeType) {
      changes.push({ type: EDIT_TYPE.REPLACE, itemId: item.itemId, before: item, after })
    }
    if (keptOrder.indexOf(item.itemId) !== draftIds.indexOf(item.itemId)) {
      changes.push({ type: EDIT_TYPE.REORDER, itemId: item.itemId, before: item, after })
    }
  })

  return changes
}

// 변경 한 줄 문구: '정읍 산채한정식 → A 한정식' / '정읍 쌍화차거리'
export function changeText(change) {
  if (change.type === EDIT_TYPE.REPLACE) return `${change.before.placeName} → ${change.after.placeName}`
  return change.before.placeName
}

// itemId → ['REPLACE', 'REORDER'] (카드 주황 표시용)
export function getChangeMarks(changes) {
  const marks = new Map()
  changes.forEach((change) => {
    marks.set(change.itemId, [...(marks.get(change.itemId) ?? []), change.type])
  })
  return marks
}

// 두 시각 차이(분): 귀가 시각 변화 계산용
export function diffMinutes(fromDateTime, toDateTime) {
  const from = toMs(fromDateTime)
  const to = toMs(toDateTime)
  if (from == null || to == null) return 0
  return Math.round((to - from) / MINUTE_MS)
}

// 25 → '25분', 95 → '1시간 35분'
export function formatDuration(minutes) {
  const abs = Math.abs(minutes)
  const hours = Math.floor(abs / 60)
  const mins = abs % 60
  if (hours === 0) return `${mins}분`
  return mins === 0 ? `${hours}시간` : `${hours}시간 ${mins}분`
}

// +25 → '25분 늘어나요', -95 → '1시간 35분 줄어요'
export function formatDelta(minutes) {
  if (minutes === 0) return '변화 없음'
  return minutes > 0 ? `${formatDuration(minutes)} 늘어나요` : `${formatDuration(minutes)} 줄어요`
}
