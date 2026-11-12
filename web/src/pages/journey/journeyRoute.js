/*
  Journey 응답 → 화면에서 쓰기 쉬운 '경로' 모양으로 바꾸는 함수들

  B-1 일정표와 B-5 지도가 같은 순서·같은 이동 정보를 쓰도록 여기서 한 번만 만들어요.
  B-5 담당자는 buildJourneyRoute()의 stops(마커)·legs(구간)를 그대로 지도에 쓰면 돼요.

  stops: 방문 순서대로 [출발지, 장소1, 장소2, ..., 귀가]
    { key, kind: 'ORIGIN' | 'PLACE' | 'RETURN', markerNo, name, point, time, dayNo, item }
    - markerNo: 지도 번호 핀 (Figma B-5: ① = 출발지). 귀가는 핀 없음(null)
    - point: { lat, lng } 또는 null (좌표가 없으면 지도에서 그리지 않음)
    - item: PLACE일 때 원래 JourneyItemResponseDto
  legs: 이웃한 두 stop 사이 이동
    { key, fromKey, toKey, transport, travelMin, estimated }
    - estimated: true면 지도 API 근사치 (B-5에서 점선)

  출발지·귀가는 일정 장소(journey_item)가 아니라 별도 노드예요. (기능 정의서 B-1)
*/

// '2026-10-24T10:30:00+09:00' → '10:30' (서버가 준 현지 시각 그대로 써요)
export function formatTime(dateTime) {
  return dateTime ? dateTime.slice(11, 16) : ''
}

// '2026-10-24T10:30:00+09:00' → '2026-10-24'
function toDate(dateTime) {
  return dateTime ? dateTime.slice(0, 10) : null
}

function toPoint(lat, lng) {
  return lat != null && lng != null ? { lat, lng } : null
}

export function buildJourneyRoute(journey) {
  const { origin, timing, transport } = journey
  const items = [...journey.items].sort((a, b) => a.seqNo - b.seqNo)

  const dates = [...new Set(items.map((item) => toDate(item.arrivalTime)).filter(Boolean))].sort()
  const dayNoOf = (dateTime) => {
    const index = dates.indexOf(toDate(dateTime))
    return index === -1 ? 1 : index + 1
  }

  const originStop = {
    key: 'origin',
    kind: 'ORIGIN',
    markerNo: 1,
    name: origin?.name ?? '출발지',
    point: origin?.point ?? null,
    time: timing?.departureTime ?? null,
    dayNo: 1,
    item: null,
  }

  // viewKey: M-4 재계획 비교에서만 붙이는 표시용 키 (서버 새 항목은 itemId가 null이라서). 서버로 보내지 않아요.
  const placeStops = items.map((item, index) => ({
    key: item.viewKey ?? `item-${item.itemId}`,
    kind: 'PLACE',
    markerNo: index + 2,
    name: item.placeName,
    point: toPoint(item.lat, item.lng),
    time: item.arrivalTime,
    dayNo: dayNoOf(item.arrivalTime),
    item,
  }))

  const returnStop = {
    key: 'return',
    kind: 'RETURN',
    markerNo: null,
    name: origin?.name ?? '귀가',
    point: origin?.point ?? null,
    time: timing?.returnArrivalTime ?? null,
    dayNo: Math.max(dates.length, 1),
    item: null,
  }

  const stops = [originStop, ...placeStops, returnStop]

  // 각 구간 이동시간: 출발→첫 장소는 timing, 장소→다음 장소는 item, 마지막→귀가는 timing
  const legs = stops.slice(0, -1).map((from, index) => {
    const to = stops[index + 1]
    let travelMin
    let estimated
    // 구간별 교통수단이 따로 있으면 그걸 쓰고, 없으면 Journey 전체 교통수단을 써요.
    // (M-4 재계획 '대중교통 위주로 변경' mock이 남은 구간만 바꿀 때 써요. 기존 데이터에는 없는 값이라 B-1은 그대로예요)
    // TODO(백엔드 확인): 설계서 JourneyResponseDto에는 구간별 교통수단 필드가 없어요. 이름·위치 확정 필요
    let legTransport = null

    if (from.kind === 'ORIGIN') {
      travelMin = timing?.originTravelMin ?? null
      estimated = timing?.originTravelEstimated ?? false
    } else if (to.kind === 'RETURN') {
      travelMin = timing?.returnTravelMin ?? null
      estimated = timing?.returnTravelEstimated ?? false
      legTransport = timing?.returnTransport ?? null
    } else {
      travelMin = from.item.travelTimeToNextMin ?? null
      estimated = from.item.travelEstimated ?? false
      legTransport = from.item.transportToNext ?? null
    }

    return {
      key: `${from.key}->${to.key}`,
      fromKey: from.key,
      toKey: to.key,
      transport: legTransport ?? transport,
      travelMin,
      estimated,
    }
  })

  return { stops, legs, dayCount: Math.max(dates.length, 1), dates }
}

/*
  하루치 일정표 줄 만들기: [시작 노드, 이동, 장소, 이동, 장소, ..., (마지막 날이면) 이동, 귀가]
  2일차부터는 전날 마지막 장소(보통 숙소)를 시작 노드로 보여줘요.
  줄 모양: { type: 'stop', stop, isCarryOver } 또는 { type: 'leg', leg }
*/
export function buildDayRows(route, dayNo) {
  const { stops, legs } = route
  const legByFrom = new Map(legs.map((leg) => [leg.fromKey, leg]))

  const dayStops = stops.filter((stop) => stop.dayNo === dayNo)
  const firstIndex = stops.indexOf(dayStops[0])
  const carryOver = dayNo > 1 && firstIndex > 0 ? stops[firstIndex - 1] : null

  const ordered = carryOver ? [carryOver, ...dayStops] : dayStops
  const rows = []

  ordered.forEach((stop, index) => {
    rows.push({ type: 'stop', stop, isCarryOver: stop === carryOver })

    const next = ordered[index + 1]
    const leg = legByFrom.get(stop.key)
    if (next && leg && leg.toKey === next.key) {
      rows.push({ type: 'leg', leg })
    }
  })

  return rows
}
