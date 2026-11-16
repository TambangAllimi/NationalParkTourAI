import { legText } from '../manage/progressStatus.js'
import { formatTime } from '../journey/journeyRoute.js'
import EditableJourneyCard from './EditableJourneyCard.jsx'
import { getEditLimits } from './journeyEdit.js'

/*
  M-2 수정 중인 일정 목록 (출발지 → 장소들 → 귀가)

  props
  - route: 수정본 Journey로 만든 buildJourneyRoute() 결과 (B-1·M-1과 같은 모양)
  - draft: 수정본 items (빼기·순서 제한 계산용)
  - marks: itemId → 변경 표시 목록
  - onMove(itemId, direction) / onRemove(itemId) / onReplace(itemId)

  출발지·귀가는 고정 카드예요. 빼기·바꾸기·순서 변경을 할 수 없어요.
  1박 2일이면 일자가 바뀌는 곳에 '2일차' 제목을 넣어요.
*/
function dayLabel(dates, dayNo) {
  const date = dates[dayNo - 1]
  if (!date) return `${dayNo}일차`
  return `${dayNo}일차 · ${Number(date.slice(5, 7))}/${Number(date.slice(8, 10))}`
}

function EditableJourneyList({ route, draft, marks, onMove, onRemove, onReplace }) {
  const legByFrom = new Map(route.legs.map((leg) => [leg.fromKey, leg]))
  const showDays = route.dayCount > 1

  return (
    <ol className="m2-list" aria-label="수정 중인 일정">
      {route.stops.map((stop, index) => {
        const prev = route.stops[index - 1]
        // 그날 첫 장소 위에 일자 제목
        const isNewDay = showDays && stop.kind === 'PLACE' && (prev.kind === 'ORIGIN' || prev.dayNo !== stop.dayNo)
        const leg = legByFrom.get(stop.key)

        return (
          <li key={stop.key} className="m2-list-item">
            {isNewDay && <p className="m2-day-title">{dayLabel(route.dates, stop.dayNo)}</p>}

            <div className="m2-row">
              <span className="m2-row-time">{formatTime(stop.time)}</span>

              {stop.kind === 'PLACE' ? (
                <EditableJourneyCard
                  item={stop.item}
                  marks={marks.get(stop.item.itemId) ?? []}
                  limits={getEditLimits(draft, stop.item.itemId)}
                  onMove={(direction) => onMove(stop.item.itemId, direction)}
                  onRemove={() => onRemove(stop.item.itemId)}
                  onReplace={() => onReplace(stop.item.itemId)}
                />
              ) : (
                <div className="m2-fixed">
                  <div className="m2-fixed-text">
                    <strong className="m2-fixed-name">
                      {stop.name} {stop.kind === 'ORIGIN' ? '출발' : '귀가'}
                    </strong>
                    <span className="m2-fixed-help">고정 · 편집 불가</span>
                  </div>
                  <span className="m2-fixed-badge">{stop.kind === 'ORIGIN' ? '출발' : '귀가'}</span>
                </div>
              )}
            </div>

            {leg && (
              <p className={`m2-leg${leg.estimated ? ' is-estimated' : ''}`}>{legText(leg)}</p>
            )}
          </li>
        )
      })}
    </ol>
  )
}

export default EditableJourneyList
