import Button from '../../components/common/Button.jsx'

/*
  일정표 아래 버튼 묶음 (Figma Recommendations 13:109 + Actions 13:122)
  버튼이 눌렸을 때 할 일은 JourneyPage에서 정해서 넘겨줘요.
*/
function JourneyActions({ areaName, onNearby, onStart, onSave, onEdit }) {
  return (
    <>
      <section className="b1-nearby">
        <h2 className="b1-nearby-title">{areaName ? `${areaName}에서 더 둘러볼까요?` : '주변에서 더 둘러볼까요?'}</h2>
        <Button variant="secondary" onClick={onNearby}>
          주변 지역 콘텐츠 더보기 →
        </Button>
      </section>

      <div className="b1-actions">
        <Button onClick={onStart}>여행 시작</Button>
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
