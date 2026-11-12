import { PROGRESS_LABELS, PROGRESS_STATUS } from '../progressStatus.js'
import { CHANGE_LABELS, CHANGE_TYPE, changeDetail } from './replanCompare.js'

/*
  M-4 일정 목록 하나 (기존 일정 또는 변경 제안)
  390px에서는 두 칸으로 나누지 않고 '기존 일정' 위, '변경 제안' 아래로 쌓아요.

  props
  - title: '기존 일정' | '변경 제안'
  - rows: replanCompare.js compareJourneys()의 beforeRows / afterRows
  - dayCount: 1박 2일이면 '1일차 / 2일차' 구분을 넣어요
  - side: 'before' | 'after'

  바뀐 줄만 연한 초록 배경 + 배지([대체] [체류시간 변경] …)로 보여줘요.
  안 바뀐 줄은 기본 모양, 완료·진행 중(고정) 줄은 흐리게 보여줘요.
*/
function ReplanScheduleComparison({ title, rows, dayCount, side }) {
  return (
    <section className={`m4-list is-${side}`} aria-label={title}>
      <h3 className="m4-list-title">{title}</h3>
      <ol className="m4-rows">
        {rows.map((row, index) => {
          const showDay = dayCount > 1 && row.dayNo !== rows[index - 1]?.dayNo
          const removed = row.marks.some((change) => change.type === CHANGE_TYPE.REMOVE)
          // 기존 목록에서는 '삭제'만 강조하고, 대체될 자리는 작게 '바뀌어요'만 붙여요.
          const changed = side === 'after' ? row.marks.length > 0 : removed
          const className = [
            'm4-row',
            row.locked ? 'is-locked' : '',
            changed ? 'is-changed' : '',
            removed ? 'is-removed' : '',
          ]
            .filter(Boolean)
            .join(' ')

          return (
            <li key={row.key} className="m4-row-wrap">
              {showDay && <p className="m4-day">{row.dayNo}일차</p>}
              <div className={className}>
                <span className="m4-time">{row.time}</span>
                <div className="m4-main">
                  <span className="m4-name">{row.name}</span>
                  {side === 'after' && row.marks.length > 0 && (
                    <span className="m4-badges">
                      {row.marks.map((change) => (
                        <span key={change.type} className={`m4-badge is-${change.type.toLowerCase()}`}>
                          {CHANGE_LABELS[change.type]}
                        </span>
                      ))}
                    </span>
                  )}
                  {side === 'after' &&
                    row.marks
                      .map(changeDetail)
                      .filter(Boolean)
                      .map((text) => (
                        <span key={text} className="m4-detail">
                          {text}
                        </span>
                      ))}
                  {side === 'before' && removed && <span className="m4-badge is-remove">삭제</span>}
                  {side === 'before' &&
                    !removed &&
                    row.marks.some((change) => change.type === CHANGE_TYPE.REPLACE) && (
                      <span className="m4-detail">변경 제안에서 바뀌어요</span>
                    )}
                  {side === 'after' && row.marks.length === 0 && row.shiftMin !== 0 && (
                    <span className="m4-shift">
                      시간 {row.shiftMin > 0 ? '+' : '-'}
                      {Math.abs(row.shiftMin)}분
                    </span>
                  )}
                </div>
                <span className={`m4-status is-${row.status.toLowerCase()}`}>
                  {row.statusLabel ??
                    (row.status === PROGRESS_STATUS.PLANNED ? '예정' : PROGRESS_LABELS[row.status])}
                </span>
              </div>
            </li>
          )
        })}
      </ol>
    </section>
  )
}

export default ReplanScheduleComparison
