import Badge from '../../components/common/Badge.jsx'
import { formatTime } from './journeyRoute.js'

/*
  주요 조건 칩 + 예상 귀가 시각
  status: 'ready'(기본) | 'partial' | 'loading' | 'error'  (실제 모드 조건 불러오기 상태, mock은 늘 ready)
  note:   값이 없는 항목 안내 (예: '동반자 정보는 저장된 값이 없어요.')
  onRetry: 조건을 불러오지 못했을 때 '다시 시도'
*/
function ConditionSummary({ labels, returnArrivalTime, returnPlace, showReturnDate, status = 'ready', note = '', onRetry }) {
  const returnDate = showReturnDate && returnArrivalTime
    ? `${Number(returnArrivalTime.slice(5, 7))}/${Number(returnArrivalTime.slice(8, 10))} `
    : ''

  return (
    <section className="b1-conditions" aria-label="주요 조건" aria-busy={status === 'loading'}>
      {status === 'loading' && <p className="b1-condition-note">여행 조건을 불러오는 중이에요.</p>}

      {status === 'error' && (
        <p className="b1-condition-note b1-condition-error" role="alert">
          여행 조건을 불러오지 못했어요.
          {onRetry && (
            <button type="button" className="b1-condition-retry" onClick={onRetry}>
              다시 시도
            </button>
          )}
        </p>
      )}

      {labels.length > 0 && (
        <ul className="b1-condition-chips">
          {labels.map((label) => (
            <li key={label}>
              <Badge className="b1-condition-chip">✓ {label}</Badge>
            </li>
          ))}
        </ul>
      )}

      {note && <p className="b1-condition-note">{note}</p>}

      {returnArrivalTime && (
        <p className="b1-return-summary">
          예상 귀가 <strong>{returnDate}{formatTime(returnArrivalTime)}</strong>
          {returnPlace && ` · ${returnPlace}`}
        </p>
      )}
    </section>
  )
}

export default ConditionSummary
