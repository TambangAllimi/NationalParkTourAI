import Button from '../../components/common/Button.jsx'

/*
  M-1 '상황이 달라졌나요?' 재계획 진입 (Figma 2038:130)
  onReplan: M-3 재계획 요청 바텀시트를 열어요 (JourneyProgressPage가 처리)
*/
function ReplanEntry({ onReplan }) {
  return (
    <section className="m1-replan" aria-label="상황 변경">
      <h2 className="m1-replan-title">상황이 달라졌나요?</h2>
      <p className="m1-replan-text">
        피곤하거나 일정이 늦어졌다면
        <br />
        남은 Journey를 조정할 수 있어요.
      </p>
      <Button onClick={onReplan}>남은 일정 조정</Button>
    </section>
  )
}

export default ReplanEntry
