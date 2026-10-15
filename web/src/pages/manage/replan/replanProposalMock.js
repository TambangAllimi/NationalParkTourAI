import { REPLACEMENT_CANDIDATES } from '../../../mocks/data/replacementCandidates.js'

/*
  M-4 재계획 변경안 mock 만들기 (EDT-05 응답 대신 쓰는 임시 계산)

  실제로는 서버(Journey Step C/D 결정론 엔진)가 변경안을 만들어요. 지금은 화면·상태 연결 확인용이에요.
  LLM 없이 규칙(템플릿)으로만 만들어요.

  지키는 것
  - 고정(locked): 완료한 장소 + 지금 진행 중인 장소 → 장소·시각을 바꾸지 않아요. (설계서 lockedItems)
  - 남은(예정) 장소만 최소한으로 바꿔요. itemId는 그대로 둬요 → M-1 완료 목록(completedKeys)이 그대로 맞아요.
  - 실제 업체를 지어내지 않아요. 대체 장소는 M-2와 같은 화면 확인용 후보('B 지역 전시관' 같은 일반 이름)만 써요.

  규칙 (여러 개 고르면 아래 순서대로 같이 적용)
  - REDUCE_WALK   : 남은 장소 중 첫 탐방(TRAIL) — 없으면 첫 관광(SIGHTSEEING) — 하나를
                    같은 종류 후보 중 체류가 가장 짧은 후보로 대체
  - ADD_REST      : 남은 장소 중 첫 장소(숙소·방금 대체한 장소 제외) 체류시간 +20분 → 뒤 일정이 밀려요
  - PREFER_TRANSIT: 지금 장소에서 나가는 구간부터 귀가까지 이동을 '대중교통(추정)'으로 바꿔요
  칩 없이 글만 적었으면 글의 낱말로 규칙을 고르고, 못 고르면 '휴식 추가'로 봐요. (임시 규칙)
*/

const REST_EXTRA_MIN = 20

const TEXT_RULES = [
  { code: 'ADD_REST', words: ['쉬', '휴식', '피곤', '지쳐'] },
  { code: 'REDUCE_WALK', words: ['걷', '다리', '무릎', '보행', '계단'] },
  { code: 'PREFER_TRANSIT', words: ['버스', '대중교통', '기차', '운전'] },
]

const MINUTE_MS = 60 * 1000
const KST_OFFSET_MS = 9 * 60 * MINUTE_MS
const toMs = (dateTime) => Date.parse(dateTime)
const toKstString = (ms) => `${new Date(ms + KST_OFFSET_MS).toISOString().slice(0, 19)}+09:00`

function sortBySeq(items) {
  return [...items].sort((a, b) => a.seqNo - b.seqNo)
}

// 대중교통 이동시간 임시 계산: 자차 시간 × 1.5 + 10분, 5분 단위 (화면에는 '추정'으로 보여요)
function transitMin(min) {
  if (min == null) return null
  return Math.round((min * 1.5 + 10) / 5) * 5
}

// 실제로 적용할 규칙 code 목록
export function resolveReasonCodes(request) {
  if (request.reasonCodes?.length) return request.reasonCodes
  const text = request.reasonText ?? ''
  const found = TEXT_RULES.filter((rule) => rule.words.some((word) => text.includes(word))).map(
    (rule) => rule.code,
  )
  return found.length > 0 ? found : ['ADD_REST']
}

/*
  journey: 지금 M-1이 보여주는 Journey (activeJourney)
  lockedKeys: 고정할 지점 key 목록 ('item-1' 같은 M-1 체크리스트 key)
  request: EDT-05 ReplanRequestDto 모양

  결과: ReplanProposalResponseDto 모양 { before, after, reasonText } + mock 전용 값
    proposedJourney: 변경안을 적용하면 될 Journey (실제는 EDT-06 응답으로 받아요)
    appliedReasonCodes: 실제로 적용한 규칙
*/
export function buildReplanProposal({ journey, lockedKeys, request }) {
  const locked = new Set(lockedKeys)
  const isLocked = (item) => locked.has(`item-${item.itemId}`)

  const originals = sortBySeq(journey.items)
  const items = originals.map((item) => ({ ...item }))
  const timing = { ...journey.timing }
  const firstOpen = items.findIndex((item) => !isLocked(item))
  const openItems = firstOpen === -1 ? [] : items.slice(firstOpen)
  const replacedIds = new Set()
  const codes = resolveReasonCodes(request)
  const lines = []

  if (codes.includes('REDUCE_WALK')) {
    const target =
      openItems.find((item) => item.category === 'TRAIL') ??
      openItems.find((item) => item.category === 'SIGHTSEEING')
    const usedRefIds = new Set(items.map((item) => item.placeRefId))
    const candidates = (REPLACEMENT_CANDIDATES[journey.region]?.[target?.category] ?? [])
      .filter((candidate) => !usedRefIds.has(candidate.placeRefId))
      .sort((a, b) => a.durationMin - b.durationMin)
    const pick = candidates[0]

    if (target && pick) {
      const before = target.placeName
      Object.assign(target, {
        placeType: pick.placeType,
        placeRefId: pick.placeRefId,
        placeName: pick.placeName,
        category: pick.category,
        durationMin: pick.durationMin,
        source: pick.source,
        sourceUrl: null,
        recommendReason: null, // 추천 이유는 적용(EDT-06) 후 서버가 새로 만들어요
        travelEstimated: target.travelTimeToNextMin != null ? true : target.travelEstimated,
      })
      // 대체 장소로 가는 이동시간은 아직 몰라서 원래 값을 쓰고 '추정'으로 표시해요.
      const prev = items[items.indexOf(target) - 1]
      if (prev) prev.travelEstimated = true
      if (items.indexOf(target) === items.length - 1) timing.returnTravelEstimated = true
      replacedIds.add(target.itemId)
      lines.push(`걷는 시간을 줄이려고 '${before}' 대신 '${pick.placeName}'(${pick.summary}) 일정을 넣었어요.`)
    } else {
      lines.push('남은 일정에서 걷는 장소를 더 줄일 곳을 찾지 못했어요.')
    }
  }

  if (codes.includes('ADD_REST')) {
    const target = openItems.find(
      (item) => item.durationMin != null && item.category !== 'LODGING' && !replacedIds.has(item.itemId),
    )
    if (target) {
      target.durationMin += REST_EXTRA_MIN
      lines.push(`'${target.placeName}'에서 ${REST_EXTRA_MIN}분 더 쉬어 갈 수 있게 머무는 시간을 늘렸어요.`)
    } else {
      lines.push('쉬는 시간을 더할 남은 장소가 없어요.')
    }
  }

  if (codes.includes('PREFER_TRANSIT')) {
    if (journey.transport === 'PUBLIC_TRANSPORT') {
      lines.push('이미 대중교통 일정이라 이동 방법은 그대로예요.')
    } else {
      // 지금 장소(고정된 마지막 장소)에서 나가는 구간부터 바꿔요. 이미 지나온 구간은 그대로예요.
      const startIndex = firstOpen === -1 ? items.length - 1 : Math.max(firstOpen - 1, 0)
      items.slice(startIndex).forEach((item) => {
        if (item.travelTimeToNextMin == null) return // 마지막 장소 → 귀가는 timing에서 바꿔요
        item.transportToNext = 'PUBLIC_TRANSPORT'
        item.travelTimeToNextMin = transitMin(item.travelTimeToNextMin)
        item.travelEstimated = true
      })
      timing.returnTransport = 'PUBLIC_TRANSPORT'
      timing.returnTravelMin = transitMin(timing.returnTravelMin)
      timing.returnTravelEstimated = true
      lines.push('남은 이동을 대중교통 기준으로 다시 계산했어요. 이동시간은 추정이에요.')
    }
  }

  const proposedJourney = retime(journey, originals, items, timing, isLocked)

  return {
    before: journey.items,
    after: proposedJourney.items,
    reasonText: lines.join('\n'),
    proposedJourney,
    appliedReasonCodes: codes,
  }
}

/*
  시각 다시 계산 (M-2 buildEditedJourney와 같은 방식: 원래 일정의 여유시간은 그대로 둬요)
  - 고정 장소: 원래 시각 그대로
  - 남은 장소: 도착 = 앞 장소 출발 + 이동시간 + 원래 여유시간, 출발 = 도착 + 체류시간
  - 숙소: 체크아웃(출발) 시각은 원래대로
  - 귀가: 마지막 장소 출발 + 귀가 이동시간 + 원래 여유시간
*/
function retime(journey, originals, items, timing, isLocked) {
  const gapById = new Map(
    originals.map((item, i) => {
      const prevDepart = i === 0 ? toMs(journey.timing.departureTime) : toMs(originals[i - 1].departureTime)
      const travel = (i === 0 ? journey.timing.originTravelMin : originals[i - 1].travelTimeToNextMin) ?? 0
      return [item.itemId, Math.max(0, (toMs(item.arrivalTime) - prevDepart) / MINUTE_MS - travel)]
    }),
  )
  const lastOriginal = originals[originals.length - 1]
  const returnGap = Math.max(
    0,
    (toMs(journey.timing.returnArrivalTime) - toMs(lastOriginal.departureTime)) / MINUTE_MS -
      (journey.timing.returnTravelMin ?? 0),
  )

  let cursor = toMs(timing.departureTime)
  let travelIn = timing.originTravelMin ?? 0

  const retimed = items.map((item, i) => {
    const original = originals[i]
    let arrival
    let departure

    if (isLocked(item)) {
      arrival = toMs(item.arrivalTime)
      departure = toMs(item.departureTime)
    } else {
      arrival = cursor + (travelIn + gapById.get(item.itemId)) * MINUTE_MS
      departure =
        item.durationMin == null
          ? Math.max(arrival, toMs(original.departureTime))
          : arrival + item.durationMin * MINUTE_MS
    }

    cursor = departure
    travelIn = item.travelTimeToNextMin ?? 0
    return { ...item, arrivalTime: toKstString(arrival), departureTime: toKstString(departure) }
  })

  const returnArrival = cursor + ((timing.returnTravelMin ?? 0) + returnGap) * MINUTE_MS

  return {
    ...journey,
    items: retimed,
    timing: { ...timing, returnArrivalTime: toKstString(returnArrival) },
  }
}
