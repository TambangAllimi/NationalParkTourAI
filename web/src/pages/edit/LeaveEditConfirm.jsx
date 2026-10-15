import { useEffect } from 'react'

/*
  M-2 나가기 확인 창
  수정한 내용이 있는데 뒤로가기를 누르면 바로 나가지 않고 이 창을 먼저 보여줘요.
  '나가기'를 누르면 수정본은 버리고 원래 Journey 그대로 B-1로 돌아가요.
  모양은 M-1 여행 종료 확인 창(.m1-confirm-*)과 같은 스타일을 써요.

  props: open, onStay(계속 수정), onLeave(나가기)
*/
function LeaveEditConfirm({ open, onStay, onLeave }) {
  useEffect(() => {
    if (!open) return undefined
    const handleKey = (event) => {
      if (event.key === 'Escape') onStay()
    }
    window.addEventListener('keydown', handleKey)
    return () => window.removeEventListener('keydown', handleKey)
  }, [open, onStay])

  if (!open) return null

  return (
    <div className="m1-confirm-layer">
      <div className="m1-confirm-scrim" onClick={onStay} aria-hidden="true" />
      <section
        className="m1-confirm"
        role="alertdialog"
        aria-modal="true"
        aria-labelledby="m2-leave-title"
        aria-describedby="m2-leave-text"
      >
        <h2 id="m2-leave-title" className="m1-confirm-title">
          변경사항을 저장하지 않고 나갈까요?
        </h2>
        <p id="m2-leave-text" className="m1-confirm-text">
          나가면 지금까지 수정한 내용은 사라지고 원래 일정이 그대로 남아요.
        </p>
        <div className="m1-confirm-actions">
          <button type="button" className="m1-confirm-cancel" onClick={onStay}>
            계속 수정
          </button>
          <button type="button" className="m1-confirm-ok" onClick={onLeave}>
            나가기
          </button>
        </div>
      </section>
    </div>
  )
}

export default LeaveEditConfirm
