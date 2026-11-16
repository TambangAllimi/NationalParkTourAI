import Button from '../../components/common/Button.jsx'

/*
  일정표 아래 버튼 묶음 (Figma Recommendations 13:109 + Actions 13:122)
  버튼이 눌렸을 때 할 일은 JourneyPage에서 정해서 넘겨줘요.

  여행 시작 버튼
  - onStart가 null이면 버튼을 숨겨요 (종료된 여행)
  - startPending: 시작 요청(JRN-04) 중 → '시작하는 중…' + 잠금
*/
function JourneyActions({ areaName, onNearby, onStart, onSave, onEdit, startPending = false }) {
  return (
    <>
      <section className="b1-nearby">
        <h2 className="b1-nearby-title">{areaName ? `${areaName}에서 더 둘러볼까요?` : '주변에서 더 둘러볼까요?'}</h2>
        <Button variant="secondary" onClick={onNearby}>
          주변 지역 콘텐츠 더보기 →
        </Button>
      </section>

      <div className="b1-actions">
        {onStart && (
          <Button onClick={onStart} disabled={startPending}>
            {startPending ? '시작하는 중…' : '여행 시작'}
          </Button>
        )}
        <Button variant="secondary" onClick={onSave}>
          Journey 저장
        </Button>
        <button type="button" className="b1-plain-button" onClick={onEdit}>
          조건 수정
        </button>
      </div>
    </>
  )
}

export default JourneyActions
