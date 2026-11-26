import { useEffect } from 'react'

import { entryName, entryTimeRange } from '../progressStatus.js'
import ReplanChangeReason from './ReplanChangeReason.jsx'
import ReplanScheduleComparison from './ReplanScheduleComparison.jsx'
import { deltaText, requestSummary } from './replanCompare.js'

import './ReplanRequestSheet.css'
import './ReplanCompareSheet.css'

/*
  M-4 재계획 결과 확인 (Figma M-4 26:1108)
  별도 주소·별도 Journey 없이 M-1 위에 열리는 비교 시트예요. (M-3 시트와 같은 틀, 반달이 없음)

  위 → 아래: 현재 상황 → '완료한 일정은 그대로 유지해요' → 기존 일정 → 변경 제안
             → 귀가 시간·남은 이동/체류 비교 → 변경 이유 → [변경안 적용] [다시 요청] [취소]

  props
  - summary: M-1 진행 정보 { current }
  - proposal: useReplanFlow의 변경안 { request, reasonText, ... }
  - comparison: replanCompare.js compareJourneys() 결과
  - applyStatus / applyError: 'idle' | 'applying' | 'error' | 'conflict'
      conflict(409): 일정이 이미 바뀌었어요. 적용 버튼을 막고 '다시 요청'을 안내해요.
  - lockedNotice: 고정 구간 안내 문구 (실제 모드는 서버 동결 규칙 문구)
  - onApply / onRequestAgain / onCancel

  적용 중에는 닫기·취소·다시 요청을 막아요(결과가 오기 전에 화면이 바뀌지 않게).
*/
function ReplanCompareSheet({
  summary,
  proposal,
  comparison,
  applyStatus,
  applyError,
  lockedNotice = '✓ 완료한 일정은 그대로 유지해요. 진행 중인 일정 이후의 남은 일정만 바꿨어요.',
  onApply,
  onRequestAgain,
  onCancel,
}) {
  const isApplying = applyStatus === 'applying'
  const isConflict = applyStatus === 'conflict'
  const canApply = comparison.hasChanges && !isApplying && !isConflict

  // Esc 닫기(=취소) + 뒤 화면 스크롤 잠금
  useEffect(() => {
    const handleKeyDown = (event) => {
      if (event.key === 'Escape' && !isApplying) onCancel()
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [onCancel, isApplying])

  const handleCancel = () => {
    if (!isApplying) onCancel()
  }

  const { current } = summary
  const { returnTime, totals } = comparison
  // 글만 보냈으면 서버가 해석한 코드(EDT-05 reasonCodes)로 요약해요.
  const reasons = requestSummary(proposal.request) || requestSummary({ reasonCodes: proposal.reasonCodes })

  return (
    <div className="m3-layer m4-layer">
      <div className="m3-scrim" onClick={handleCancel} aria-hidden="true" />

      <div className="m3-group m4-group">
        <section className="m3-sheet" role="dialog" aria-modal="true" aria-labelledby="m4-title">
          <div className="m3-handle-row">
            <span className="m3-handle" aria-hidden="true" />
            <button
              type="button"
              className="m3-close"
              onClick={handleCancel}
              aria-label="닫기"
              disabled={isApplying}
            >
              ✕
            </button>
          </div>

          <div className="m3-body">
            <h2 id="m4-title" className="m3-title">
              변경안을 확인해 주세요
            </h2>

            {/* 현재 상황 요약 */}
            <section className="m3-summary" aria-label="현재 상황">
              <p className="m3-summary-row">
                <span className="m3-summary-label">현재</span>
                <span className="m3-summary-value">
                  {current ? `${entryName(current)} · ${entryTimeRange(current)}` : '모든 일정을 마쳤어요'}
                </span>
              </p>
              {reasons && (
                <p className="m3-summary-row">
                  <span className="m3-summary-label">요청</span>
                  <span className="m3-summary-value">{reasons}</span>
                </p>
              )}
            </section>

            <p className="m4-locked-notice">{lockedNotice}</p>

            {!comparison.hasChanges && (
              <p className="m4-no-change" role="status">
                바꿀 수 있는 남은 일정이 없어서 기존 일정과 같아요. 다시 요청하거나 취소해 주세요.
              </p>
            )}

            <ReplanScheduleComparison
              title="기존 일정"
              rows={comparison.beforeRows}
              dayCount={comparison.dayCount}
              side="before"
            />
            <ReplanScheduleComparison
              title="변경 제안"
              rows={comparison.afterRows}
              dayCount={comparison.dayCount}
              side="after"
            />

            {/* 귀가 시간 · 남은 이동/체류 비교 (값이 있을 때만) */}
            <section className="m4-totals" aria-label="시간 비교">
              <p className="m4-total-row">
                <span className="m4-total-label">예상 귀가</span>
                <span className="m4-total-value">
                  {returnTime.before} → <strong>{returnTime.after}</strong>
                  <span className={`m4-delta${returnTime.deltaMin ? ' is-changed' : ''}`}>
                    {deltaText(returnTime.deltaMin)}
                  </span>
                </span>
              </p>
              {totals.travel && (
                <p className="m4-total-row">
                  <span className="m4-total-label">남은 이동</span>
                  <span className="m4-total-value">
                    {totals.travel.before}분 → {totals.travel.estimated ? '추정 ' : ''}
                    {totals.travel.after}분
                  </span>
                </p>
              )}
              {totals.stay && (
                <p className="m4-total-row">
                  <span className="m4-total-label">남은 체류</span>
                  <span className="m4-total-value">
                    {totals.stay.before}분 → {totals.stay.after}분
                  </span>
                </p>
              )}
              {/* TODO: 보행 거리·시간 데이터가 생기면 여기에 '걷는 시간' 비교를 더해요. (지금 Journey 응답에 없음) */}
            </section>

            <ReplanChangeReason
              request={proposal.request}
              proposalReason={proposal.reasonText}
              interpretedCodes={proposal.reasonCodes}
            />
          </div>

          <div className="m3-footer">
            {(applyStatus === 'error' || isConflict) && (
              <p className="m3-error" role="alert">
                {applyError}
              </p>
            )}
            <button type="button" className="m3-primary" onClick={onApply} disabled={!canApply}>
              {isApplying ? '적용하는 중…' : applyStatus === 'error' ? '다시 적용' : '변경안 적용'}
            </button>
            <button
              type="button"
              className="m3-secondary m4-again"
              onClick={onRequestAgain}
              disabled={isApplying}
            >
              다시 요청
            </button>
            <button type="button" className="m4-cancel" onClick={handleCancel} disabled={isApplying}>
              취소
            </button>
          </div>
        </section>
      </div>
    </div>
  )
}

export default ReplanCompareSheet
