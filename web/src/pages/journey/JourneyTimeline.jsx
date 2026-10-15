import EndpointNode from './EndpointNode.jsx'
import PlaceCard from './PlaceCard.jsx'
import TransferRow from './TransferRow.jsx'
import { formatTime } from './journeyRoute.js'

/*
  시간순 일정표 (Figma Timeline 13:35)
  rows: journeyRoute.js의 buildDayRows() 결과 → 줄마다 map으로 그려요.
*/
function JourneyTimeline({ rows, reasonStatus, onOpenReason }) {
  return (
    <ol className="b1-timeline">
      {rows.map((row) => {
        if (row.type === 'leg') {
          return (
            <li key={row.leg.key} className="b1-timeline-leg">
              <TransferRow leg={row.leg} />
            </li>
          )
        }

        const { stop, isCarryOver } = row
        const time = isCarryOver ? stop.item?.departureTime : stop.time

        return (
          <li key={`${stop.key}${isCarryOver ? '-carry' : ''}`} className="b1-timeline-row">
            <span className="b1-timeline-time">{formatTime(time)}</span>
            {stop.kind === 'PLACE' && !isCarryOver ? (
              <PlaceCard item={stop.item} reasonStatus={reasonStatus} onOpenReason={onOpenReason} />
            ) : (
              <EndpointNode stop={stop} isCarryOver={isCarryOver} />
            )}
          </li>
        )
      })}
    </ol>
  )
}

export default JourneyTimeline
