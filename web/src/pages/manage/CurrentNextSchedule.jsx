import { PROGRESS_LABELS, entryName, entryTime, entryTimeRange } from './progressStatus.js'

/*
  M-1 '현재' / '다음' 일정 카드 (Figma 현재 섹션 2038:75, 다음 섹션 2038:83)

  props
  - current, next: journeyRoute.js의 stop (없으면 null)
  - dayCount: 1박 2일이면 다른 날 일정에 'N일차'를 붙여요
  - onComplete(stop): 현재 일정 완료 체크 (여행 종료 후에는 null)
  - 실제 모드(JRN-06)에서만 넘기는 값 (생략하면 mock 화면과 같아요)
    · emptyCurrentText / emptyNextText: 현재·다음이 없을 때 문구
      (서버 currentItem=null은 출발 전·이동 중에도 정상이라 '모든 일정을 마쳤어요'로 보이면 안 돼요)
    · busy: 저장 요청 중이면 완료 버튼을 잠가요
*/
function CurrentNextSchedule({
  current,
  next,
  dayCount,
  onComplete,
  emptyCurrentText = '모든 일정을 마쳤어요',
  emptyNextText = '다음 일정 없음',
  busy = false,
}) {
  const dayPrefix = (stop) => (dayCount > 1 && stop.dayNo !== current?.dayNo ? `${stop.dayNo}일차 · ` : '')

  return (
    <>
      <section className="m1-slot" aria-label="현재 일정">
        <h2 className="m1-slot-label">현재</h2>
        {current ? (
          <div className="m1-card is-current">
            <div className="m1-card-head">
              <strong className="m1-card-name">{entryName(current)}</strong>
              <span className="m1-status is-progress">{PROGRESS_LABELS.IN_PROGRESS}</span>
            </div>
            <p className="m1-card-time">{entryTimeRange(current)}</p>
            {onComplete && (
              <button
                type="button"
                className="m1-complete-button"
                onClick={() => onComplete(current)}
                disabled={busy}
              >
                ✓ 완료 체크
              </button>
            )}
          </div>
        ) : (
          <div className="m1-card is-empty">
            <p className="m1-card-empty">{emptyCurrentText}</p>
          </div>
        )}
      </section>

      <section className="m1-slot" aria-label="다음 일정">
        <h2 className="m1-slot-label">다음</h2>
        {next ? (
          <div className="m1-card">
            <div className="m1-card-head">
              <strong className="m1-card-name">{entryName(next)}</strong>
              <span className="m1-status is-planned">{PROGRESS_LABELS.PLANNED}</span>
            </div>
            <p className="m1-card-time">
              {dayPrefix(next)}
              {entryTime(next)} 예정
            </p>
          </div>
        ) : (
          <div className="m1-card is-empty">
            <p className="m1-card-empty">{emptyNextText}</p>
          </div>
        )}
      </section>
    </>
  )
}

export default CurrentNextSchedule
