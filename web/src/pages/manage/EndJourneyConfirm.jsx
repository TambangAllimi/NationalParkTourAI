import { useEffect } from 'react'

/*
  M-1 여행 종료 확인 창
  '여행 종료'를 누르면 바로 끝내지 않고 이 창을 먼저 보여줘요.
  예정 종료 시각 전이어도, 남은 일정이 있어도 종료할 수 있어요.

  props
  - open: 열림 여부
  - remainingCount: 아직 완료하지 않은 일정 수
  - onCancel / onConfirm
  - pending: 종료 요청(JRN-04) 중 → 두 버튼을 잠그고 닫히지 않게 해요 (실제 모드)
  - error: 종료 실패 문구 (실제 모드). 실패하면 창을 그대로 두고 다시 누를 수 있어요.
*/
function EndJourneyConfirm({ open, remainingCount, onCancel, onConfirm, pending = false, error = '' }) {
  useEffect(() => {
    if (!open || pending) return undefined
    const handleKey = (event) => {
      if (event.key === 'Escape') onCancel()
    }
    window.addEventListener('keydown', handleKey)
    return () => window.removeEventListener('keydown', handleKey)
  }, [open, pending, onCancel])

  if (!open) return null

  return (
    <div className="m1-confirm-layer">
      <div className="m1-confirm-scrim" onClick={pending ? undefined : onCancel} aria-hidden="true" />
      <section
        className="m1-confirm"
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="m1-confirm-title"
        aria-describedby="m1-confirm-text"
      >
        <h2 id="m1-confirm-title" className="m1-confirm-title">
          여행을 종료할까요?
        </h2>
        <p id="m1-confirm-text" className="m1-confirm-text">
          {remainingCount > 0
            ? `아직 남은 일정이 ${remainingCount}곳 있어요. 종료하면 남은 일정은 진행하지 않아요.`
            : '오늘 일정을 모두 마쳤어요. 여행을 마무리할게요.'}
        </p>
        {error && (
          <p className="m1-confirm-error" role="alert">
            {error}
          </p>
        )}
        <div className="m1-confirm-actions">
          <button type="button" className="m1-confirm-cancel" onClick={onCancel} disabled={pending}>
            계속 여행하기
          </button>
          <button type="button" className="m1-confirm-ok" onClick={onConfirm} disabled={pending}>
            {pending ? '종료하는 중…' : '여행 종료'}
          </button>
        </div>
      </section>
    </div>
  )
}

export default EndJourneyConfirm
