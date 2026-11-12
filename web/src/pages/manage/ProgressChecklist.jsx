import { PROGRESS_LABELS, PROGRESS_STATUS, entryName, entryTime, legText } from './progressStatus.js'

/*
  M-1 오늘 전체 Journey 체크리스트 (Figma 2038:91)

  props
  - entries: 오늘 체크할 지점 (출발지 + 장소)
  - legs: 이동 구간 (journeyRoute.js legs) — 이웃한 두 지점 사이에 '🚗 자차 · 60분' 줄로 보여줘요
  - statusByKey: { [stop.key]: 'DONE' | 'IN_PROGRESS' | 'PLANNED' }
  - onComplete: 진행 중 항목의 체크를 눌렀을 때 (여행 종료 후에는 null)
  - undoKey / onUndo: 가장 최근에 완료한 항목의 key와 완료 취소 (여행 종료 후에는 null)

  수동 체크는 '진행 중' 항목에서만 돼요. 순서를 건너뛰어 체크하지 않게 했어요.
  완료 취소는 가장 최근 완료 항목에서만 돼요(그 칸의 ✓를 다시 누름).

  실제 모드(JRN-06)에서만 넘기는 값 (생략하면 위 mock 규칙 그대로예요)
  - getAction(stop): 'complete' | 'undo' | null — 이 줄에서 할 수 있는 동작
      실제 모드는 순서와 상관없이 미완료 장소 어디든 완료, 완료 장소는 완료 취소할 수 있어요.
  - onAction(stop, action): 누른 줄의 stop을 그대로 넘겨요(itemId를 화면 순서로 추측하지 않게)
  - busy: 저장 요청 중이면 모든 체크 버튼을 잠가요
  - title / showDayNo: 1박 2일 전체 일정을 한 목록에 보여줄 때 제목과 'N일차' 표시
*/
const CHECK_MARK = {
  [PROGRESS_STATUS.DONE]: '✓',
  [PROGRESS_STATUS.IN_PROGRESS]: '●',
  [PROGRESS_STATUS.PLANNED]: '☐',
}

function ProgressChecklist({ entries, legs, statusByKey, onComplete, undoKey, onUndo, getAction, onAction, busy = false, title = '오늘 전체 Journey', showDayNo = false }) {
  const legByFrom = new Map(legs.map((leg) => [leg.fromKey, leg]))

  return (
    <section className="m1-checklist" aria-label={title}>
      <h2 className="m1-section-title">{title}</h2>
      <p className="m1-section-help">완료 여부는 직접 체크할 수 있어요.</p>

      <ol className="m1-check-list">
        {entries.map((stop, index) => {
          const status = statusByKey[stop.key]
          const liveAction = getAction && onAction ? getAction(stop) : null
          const isCurrent = getAction ? liveAction === 'complete' : status === PROGRESS_STATUS.IN_PROGRESS
          const canUndo = getAction ? liveAction === 'undo' : onUndo && stop.key === undoKey
          const handleComplete = getAction ? () => onAction(stop, 'complete') : onComplete
          const handleUndo = getAction ? () => onAction(stop, 'undo') : onUndo
          const leg = legByFrom.get(stop.key)
          const nextStop = entries[index + 1]
          const showLeg = nextStop && leg && leg.toKey === nextStop.key

          return (
            <li key={stop.key} className="m1-check-item">
              <div className={`m1-check-row is-${status.toLowerCase()}`}>
                {isCurrent && handleComplete ? (
                  <button
                    type="button"
                    className="m1-check-mark is-button"
                    onClick={handleComplete}
                    disabled={busy}
                    aria-label={`${entryName(stop)} 완료 체크`}
                  >
                    {CHECK_MARK[status]}
                  </button>
                ) : canUndo ? (
                  <button
                    type="button"
                    className="m1-check-mark is-button is-undo"
                    onClick={handleUndo}
                    disabled={busy}
                    aria-label={`${entryName(stop)} 완료 취소`}
                  >
                    {CHECK_MARK[status]}
                  </button>
                ) : (
                  <span className="m1-check-mark" aria-hidden="true">
                    {CHECK_MARK[status]}
                  </span>
                )}
                <span className="m1-check-time">{entryTime(stop)}</span>
                <span className="m1-check-name">
                  {showDayNo && <span className="m1-check-day">{stop.dayNo}일차 · </span>}
                  {entryName(stop)}
                </span>
                <span className={`m1-status is-${status === PROGRESS_STATUS.IN_PROGRESS ? 'progress' : status.toLowerCase()}`}>
                  {PROGRESS_LABELS[status]}
                </span>
              </div>
              {showLeg && <p className="m1-check-leg">{legText(leg)}</p>}
            </li>
          )
        })}
      </ol>
    </section>
  )
}

export default ProgressChecklist
