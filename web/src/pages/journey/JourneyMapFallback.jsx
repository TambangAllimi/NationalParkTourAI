import { TRANSPORT_META } from './journeyOptions.js'
import { getFallbackSlots } from './journeyMapFallback.js'

/*
  B-5 지도 Fallback (Figma node 22:39)
  실제 지도를 못 쓸 때 B-1 지도 영역에 보여줘요. 별도 화면(route)·탭이 아니에요.

  props: JourneyMapPlaceholder와 같아요 (journeyRoute.js의 stops·legs를 선택한 일자만큼 잘라서 받아요)
  - stops: 방문 순서대로 { key, kind, markerNo, name, ... }
  - legs:  { key, fromKey, toKey, transport, travelMin, estimated }

  - 마커 자리는 방문 순서로만 정해요(journeyMapFallback.js). 좌표(point)는 쓰지 않아요.
  - 지점 사이는 모두 점선이에요. 실제 길을 따라간 선이 아니라 순서만 이은 선이라서요.
  - estimated === true 구간은 더 촘촘한 점선 + '추정' 표시로 구분해요.
*/
function stopLabel(stop) {
  if (stop.kind === 'ORIGIN') return `출발지 · ${stop.name}`
  if (stop.kind === 'RETURN') return `귀가 · ${stop.name}`
  return stop.name
}

function legLabel(leg) {
  const meta = TRANSPORT_META[leg.transport]
  const transport = meta ? `${meta.icon} ${meta.label}` : '이동'
  return leg.travelMin != null ? `${transport} · ${leg.travelMin}분` : transport
}

function JourneyMapFallback({ stops, legs }) {
  const slots = getFallbackSlots(stops.length)
  const slotByKey = new Map(stops.map((stop, index) => [stop.key, slots[index]]))

  // 이 일자의 두 지점을 잇는 구간만 그려요.
  const lines = legs
    .map((leg) => ({ leg, from: slotByKey.get(leg.fromKey), to: slotByKey.get(leg.toKey) }))
    .filter((line) => line.from && line.to)

  const hasEstimated = lines.some((line) => line.leg.estimated)

  return (
    <section className="b1-map-fallback" aria-label="지도 (간단 보기)">
      <div className="b1-fallback-head">
        <p className="b1-fallback-title">
          방문 순서 연결선{hasEstimated && ' · 일부 추정'}
        </p>
        <p className="b1-fallback-notice" role="note">
          실제 탐방 경로가 아닌 추정 연결선입니다
        </p>
      </div>

      <div className="b1-fallback-canvas">
        <svg
          className="b1-fallback-lines"
          viewBox="0 0 100 100"
          preserveAspectRatio="none"
          aria-hidden="true"
        >
          {lines.map(({ leg, from, to }) => (
            <line
              key={leg.key}
              className={`b1-fallback-line${leg.estimated ? ' is-estimated' : ''}`}
              x1={from.x}
              y1={from.y}
              x2={to.x}
              y2={to.y}
              vectorEffect="non-scaling-stroke"
            />
          ))}
        </svg>

        {lines.map(({ leg, from, to }) => (
          <span
            key={leg.key}
            className={`b1-fallback-leg${leg.estimated ? ' is-estimated' : ''}`}
            // left는 CSS에서 --leg-x로 계산해요. 큰글씨 모드에서 이동 정보가 지도 끝에 잘리지 않게 안쪽으로 당겨요
            style={{ '--leg-x': (from.x + to.x) / 2, top: `${(from.y + to.y) / 2}%` }}
          >
            {leg.estimated && <em className="b1-fallback-estimated">추정</em>}
            {legLabel(leg)}
          </span>
        ))}

        {stops.map((stop, index) => (
          <div
            key={stop.key}
            // 이름표는 지도 안쪽으로: 왼쪽 마커는 오른쪽에, 오른쪽 마커는 왼쪽에 붙여요.
            className={`b1-fallback-stop ${slots[index].x < 50 ? 'name-right' : 'name-left'}`}
            // --stop-x: 큰글씨 모드에서 이름표 최대 폭을 정할 때 써요 (지도 밖으로 잘리지 않게)
            style={{ left: `${slots[index].x}%`, top: `${slots[index].y}%`, '--stop-x': slots[index].x }}
          >
            <span
              className={`b1-fallback-marker${stop.kind === 'RETURN' ? ' is-return' : ''}`}
              aria-hidden="true"
            >
              {stop.markerNo ?? '🏠'}
            </span>
            <span className="b1-fallback-name">{stopLabel(stop)}</span>
          </div>
        ))}
      </div>

      <p className="b1-fallback-legend">
        <span className="b1-legend-item">
          <span className="b1-legend-line" aria-hidden="true" />
          방문 순서 연결
        </span>
        <span className="b1-legend-item">
          <span className="b1-legend-line is-estimated" aria-hidden="true" />
          추정 구간
        </span>
      </p>
    </section>
  )
}

export default JourneyMapFallback
