import { formatTime } from './journeyRoute.js'

/*
  출발지 · 귀가 노드 (Figma Departure info 13:40)
  일정 장소(journey_item)가 아니라서 장소 카드와 모양을 다르게 해요.
  - ORIGIN: '출발지 · 전주 / 출발 시각 09:30'
  - RETURN: '귀가 · 전주 / 예상 도착 16:45'
  - isCarryOver: 2일차 시작점(전날 숙소)에서 출발
*/
function EndpointNode({ stop, isCarryOver }) {
  let title = `출발지 · ${stop.name}`
  let detail = `출발 시각 ${formatTime(stop.time)}`

  if (stop.kind === 'RETURN') {
    title = `귀가 · ${stop.name}`
    detail = `예상 도착 ${formatTime(stop.time)}`
  } else if (isCarryOver) {
    title = `숙소에서 출발 · ${stop.name}`
    detail = `출발 시각 ${formatTime(stop.item?.departureTime)}`
  }

  return (
    <div className={`b1-endpoint ${stop.kind === 'RETURN' ? 'return' : ''}`}>
      <p className="b1-endpoint-title">{title}</p>
      <p className="b1-endpoint-detail">{detail}</p>
    </div>
  )
}

export default EndpointNode
