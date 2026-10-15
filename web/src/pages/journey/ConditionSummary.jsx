import Badge from '../../components/common/Badge.jsx'
import { formatTime } from './journeyRoute.js'

// 주요 조건 칩 + 예상 귀가 시각
function ConditionSummary({ labels, returnArrivalTime, returnPlace, showReturnDate }) {
  const returnDate = showReturnDate && returnArrivalTime
    ? `${Number(returnArrivalTime.slice(5, 7))}/${Number(returnArrivalTime.slice(8, 10))} `
    : ''

  return (
    <section className="b1-conditions" aria-label="주요 조건">
      {labels.length > 0 && (
        <ul className="b1-condition-chips">
          {labels.map((label) => (
            <li key={label}>
              <Badge className="b1-condition-chip">✓ {label}</Badge>
            </li>
          ))}
        </ul>
      )}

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
