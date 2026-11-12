import { MEMO_MAX } from './recordHelpers.js'

/*
  오늘 기억하고 싶은 순간 (여행 단위 메모)
  설계서: JRN-05 PUT /api/v1/journeys/{id}/memo, journey.memo → AI 여행기 입력 tripMemo
  글자 수 제한 MEMO_MAX는 recordHelpers.js에 있어요.
  disabled: 저장 요청 중이거나 저장할 수 없는 화면(여행기가 이미 있음)에서 입력을 잠가요
  hint: 잠근 이유 안내 (없으면 안 보여요)
*/

function MemoryNote({ value, onChange, disabled = false, hint = '' }) {
  return (
    <section className="r1-section" aria-labelledby="r1-memo-title">
      <h2 id="r1-memo-title" className="r1-section-title">
        <span aria-hidden="true">✍️</span> 오늘 기억하고 싶은 순간
      </h2>
      <textarea
        className="r1-memo"
        value={value}
        maxLength={MEMO_MAX}
        rows={4}
        placeholder="오늘 가장 기억에 남는 순간을 적어 보세요."
        onChange={(event) => onChange(event.target.value)}
        disabled={disabled}
        aria-describedby="r1-memo-count"
      />
      <div className="r1-memo-foot">
        <button type="button" className="r1-memo-reset" onClick={() => onChange('')} disabled={!value || disabled}>
          초기화
        </button>
        <span id="r1-memo-count" className="r1-memo-count">
          {value.length} / {MEMO_MAX}
        </span>
      </div>
      {hint && <p className="r1-cta-hint">{hint}</p>}
    </section>
  )
}

export default MemoryNote
