import { CategoryBadge } from '../journey/PlaceBadges.jsx'
import { formatTime } from '../journey/journeyRoute.js'
import { EDIT_TYPE_LABELS } from './journeyEdit.js'

/*
  M-2 수정 가능한 장소 카드 한 장 (Figma Journey 수정 26:1054의 장소 카드)

  props
  - item: 수정본 일정 항목 (원래 항목은 item.original)
  - marks: 이 카드의 변경 표시 ['REPLACE', 'REORDER'] → 주황 테두리 + 배지
  - limits: { canMoveUp, canMoveDown, canRemove } (journeyEdit.js getEditLimits)
  - onMove(direction) / onRemove() / onReplace()

  Figma는 ≡ 길게 눌러 끌기 · 왼쪽으로 밀어 빼기예요.
  입문 단계에서는 눈에 보이는 버튼(↑ ↓ · 빼기 · 바꾸기)으로 먼저 만들었어요.
  TODO: 끌어서 순서 바꾸기 · 밀어서 빼기는 나중에 추가 (버튼은 접근성 때문에 남겨 둬요)
*/
function EditableJourneyCard({ item, marks, limits, onMove, onRemove, onReplace }) {
  const isLodging = item.category === 'LODGING'
  const isChanged = marks.length > 0
  const start = formatTime(item.arrivalTime)
  const end = formatTime(item.departureTime)

  return (
    <article className={`m2-card${isChanged ? ' is-changed' : ''}`}>
      <div className="m2-card-head">
        <h3 className="m2-card-name">{item.placeName}</h3>
        {marks.map((type) => (
          <span key={type} className="m2-mark">
            {EDIT_TYPE_LABELS[type]}
          </span>
        ))}
      </div>

      <p className="m2-card-time">
        {isLodging
          ? `체크인 ${start} · 체크아웃 ${end}`
          : `${start} – ${end}${item.durationMin ? ` · 체류 약 ${item.durationMin}분` : ''}`}
      </p>

      <div className="m2-card-badges">
        <CategoryBadge category={item.category} />
      </div>

      {item.replaced && <p className="m2-card-original">원래 장소 · {item.original.placeName}</p>}
      {isLodging && <p className="m2-card-help">숙소는 바꾸기만 할 수 있어요.</p>}

      <div className="m2-card-actions">
        {!isLodging && (
          <>
            <button
              type="button"
              className="m2-icon-button"
              onClick={() => onMove('UP')}
              disabled={!limits.canMoveUp}
              aria-label={`${item.placeName} 위로 옮기기`}
            >
              ↑
            </button>
            <button
              type="button"
              className="m2-icon-button"
              onClick={() => onMove('DOWN')}
              disabled={!limits.canMoveDown}
              aria-label={`${item.placeName} 아래로 옮기기`}
            >
              ↓
            </button>
            <button
              type="button"
              className="m2-action-button is-remove"
              onClick={onRemove}
              disabled={!limits.canRemove}
            >
              빼기
            </button>
          </>
        )}
        <button type="button" className="m2-action-button is-replace" onClick={onReplace}>
          바꾸기 ›
        </button>
      </div>
    </article>
  )
}

export default EditableJourneyCard
