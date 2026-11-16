/*
  B-3 'Journey에 추가하면' 영향 안내 (Figma Impact 11:1168)
  preview: EDT-01 미리보기 결과 { deltaReturnMin, overAvailableTime, before?, after? }
  실제 응답이면 before/after.returnArrivalTime(서버 계산)으로 예상 귀가 시각 변화도 보여줘요.
  deltaReturnMin은 음수일 수도 있어요(서버 계약).
*/
const toClock = (iso) => (typeof iso === 'string' && iso.length >= 16 ? iso.slice(11, 16) : null)

function AddImpact({ preview, isLoading }) {
  if (isLoading) {
    return <div className="b3-impact">추가했을 때 일정이 얼마나 늘어나는지 계산하고 있어요.</div>
  }

  if (!preview) return null

  const { deltaReturnMin, overAvailableTime } = preview
  const minutes = Math.abs(deltaReturnMin ?? 0)
  const sign = deltaReturnMin < 0 ? '−' : '+'
  const beforeClock = toClock(preview.before?.returnArrivalTime)
  const afterClock = toClock(preview.after?.returnArrivalTime)
  let detail = `추가하면 예상 귀가가 약 ${minutes}분 늦어져요.`
  if (deltaReturnMin < 0) detail = `추가해도 예상 귀가가 약 ${minutes}분 빨라져요.`
  else if (deltaReturnMin === 0) detail = '추가해도 예상 귀가 시각은 그대로예요.'

  return (
    <div className={`b3-impact ${overAvailableTime ? 'over' : ''}`}>
      <div className="b3-impact-header">
        <span className="b3-impact-time">{sign}{minutes}분</span>
        <strong className="b3-impact-title">
          {overAvailableTime ? '가용시간을 넘어서 바로 넣기 어려워요.' : '현재 일정 안에 추가할 수 있어요.'}
        </strong>
      </div>
      <p className="b3-impact-detail">
        {overAvailableTime
          ? afterClock
            ? '예상 귀가가 가용 시간을 넘어요. 시간 변화를 확인한 뒤 적용할지 정해 주세요.'
            : '현재 일정 중 하나를 빼야 넣을 수 있어요. 대체 또는 시간 조정이 필요합니다.'
          : detail}
      </p>
      {beforeClock && afterClock && (
        <p className="b3-impact-detail">예상 귀가 {beforeClock} → {afterClock}</p>
      )}
    </div>
  )
}

export default AddImpact
