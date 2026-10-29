import { formatTime } from '../journey/journeyRoute.js'
import { EDIT_TYPE_LABELS, changeText, formatDelta } from './journeyEdit.js'

/*
  M-2 변경 요약 (수정 화면 아래쪽 · 변경사항 확인 화면에서 같이 써요)

  props
  - changes: journeyEdit.js getEditChanges() 결과 (장소)
  - conditionChanges: conditionEdit.js getConditionChanges() 결과 (조건) [{ key, label, before, after }]
  - beforeReturn / afterReturn: 원래 · 수정본 예상 귀가 시각
  - deltaMin: 귀가 시각 차이(분)
  - title: 제목 (기본 '변경 요약')
  - showReturn: 귀가 시각 줄 표시 여부 (실제 서버 미리보기 응답 전에는 숨겨요)
  - note: 귀가 시각 아래 안내 (기본: 화면 임시 계산 안내)
*/
const TEMP_CALC_NOTE = '임시 계산이에요. 바뀐 구간 이동시간은 추정값이에요.'

function EditChangeSummary({
  changes,
  conditionChanges = [],
  beforeReturn,
  afterReturn,
  deltaMin,
  title = '변경 요약',
  showReturn = true,
  note = TEMP_CALC_NOTE,
}) {
  const isEmpty = changes.length === 0 && conditionChanges.length === 0

  return (
    <section className="m2-summary" aria-label={title}>
      <h2 className="m2-section-title">{title}</h2>

      {isEmpty ? (
        <p className="m2-summary-empty">아직 바뀐 내용이 없어요. 카드에서 빼기·바꾸기·순서 변경을 해 보세요.</p>
      ) : (
        <>
          <ul className="m2-summary-list">
            {changes.map((change) => (
              <li key={`${change.type}-${change.itemId}`} className="m2-summary-row">
                <span className="m2-mark">{EDIT_TYPE_LABELS[change.type]}</span>
                <span className="m2-summary-text">{changeText(change)}</span>
              </li>
            ))}
            {conditionChanges.map((change) => (
              <li key={`CONDITION-${change.key}`} className="m2-summary-row">
                <span className="m2-mark">조건 변경</span>
                <span className="m2-summary-text">
                  {change.label} · {change.before} → {change.after}
                </span>
              </li>
            ))}
          </ul>
          {/* 귀가 시각은 장소 편집으로만 바뀌어요(조건 변경은 서버 재계산 전이라 시간에 반영 안 됨) */}
          {showReturn && changes.length > 0 && (
            <>
              <p className="m2-summary-return">
                예상 귀가 {formatTime(beforeReturn)} → <strong>{formatTime(afterReturn)}</strong>
                <span className="m2-summary-delta"> ({formatDelta(deltaMin)})</span>
              </p>
              <p className="m2-summary-note">{note}</p>
            </>
          )}
        </>
      )}
    </section>
  )
}

export default EditChangeSummary
