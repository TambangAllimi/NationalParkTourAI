/*
  B-3 'Journey에 추가하면' 영향 안내 (Figma Impact 11:1168)
  preview: EDT-01 미리보기 결과 { deltaReturnMin, overAvailableTime }
*/
function AddImpact({ preview, isLoading }) {
  if (isLoading) {
    return <div className="b3-impact">추가했을 때 일정이 얼마나 늘어나는지 계산하고 있어요.</div>
  }

  if (!preview) return null

  const { deltaReturnMin, overAvailableTime } = preview

  return (
    <div className={`b3-impact ${overAvailableTime ? 'over' : ''}`}>
      <div className="b3-impact-header">
        <span className="b3-impact-time">+{deltaReturnMin}분</span>
        <strong className="b3-impact-title">
          {overAvailableTime ? '가용시간을 넘어서 바로 넣기 어려워요.' : '현재 일정 안에 추가할 수 있어요.'}
        </strong>
      </div>
      <p className="b3-impact-detail">
        {overAvailableTime
          ? '현재 일정 중 하나를 빼야 넣을 수 있어요. 대체 또는 시간 조정이 필요합니다.'
          : `추가하면 예상 귀가가 약 ${deltaReturnMin}분 늦어져요.`}
      </p>
    </div>
  )
}

export default AddImpact
