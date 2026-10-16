import { MEMO_MAX } from './recordHelpers.js'

/*
  오늘 기억하고 싶은 순간 (여행 단위 메모)
  설계서: JRN-05 PUT /api/v1/journeys/{id}/memo, journey.memo → AI 여행기 입력 tripMemo
  글자 수 제한 MEMO_MAX는 recordHelpers.js에 있어요.
*/

function MemoryNote({ value, onChange }) {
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
        aria-describedby="r1-memo-count"
      />
      <div className="r1-memo-foot">
        <button type="button" className="r1-memo-reset" onClick={() => onChange('')} disabled={!value}>
          초기화
        </button>
        <span id="r1-memo-count" className="r1-memo-count">
          {value.length} / {MEMO_MAX}
        </span>
      </div>
    </section>
  )
}

export default MemoryNote
