import { toConfirmView } from './refineConfirm.js'

/*
  D-4 조건 확인 카드
  condition: 서버가 최종 반영한 세션 조건 (refineConfirm.js 설명 참고)
  sentRequest: 이번에 자연어·빠른 답변을 보냈는지 (안내 문구만 달라져요)
*/
function RefineConfirmCard({ condition, sentRequest }) {
  const { rows, chips } = toConfirmView(condition)

  return (
    <section className="d4-confirm" aria-labelledby="d4-confirm-title">
      <h2 id="d4-confirm-title" className="d4-confirm-title">이 조건으로 여행을 만들까요?</h2>
      <p className="d4-confirm-source">
        {sentRequest ? '추가 요청까지 반영해 저장된 여행 조건이에요.' : '추가 요청 없이 지금 입력한 조건이에요.'}
      </p>

      {rows.length > 0 && (
        <dl className="d4-confirm-rows">
          {rows.map((row) => (
            <div key={row.label} className="d4-confirm-row">
              <dt>{row.label}</dt>
              <dd>{row.value}</dd>
            </div>
          ))}
        </dl>
      )}

      {chips.length > 0 && (
        <ul className="d4-confirm-chips" aria-label="여행 취향">
          {chips.map((label) => (
            <li key={label} className="d4-confirm-chip">{label}</li>
          ))}
        </ul>
      )}

      {sentRequest && (
        <p className="d4-confirm-note">
          자유 입력 문장은 비어 있던 조건만 채우고, 이미 입력한 조건은 바꾸지 않아요.
          이미 입력한 조건을 바꾸려면 &lsquo;기본 조건 수정&rsquo;을 눌러 주세요.
        </p>
      )}
    </section>
  )
}

export default RefineConfirmCard
