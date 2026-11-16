import { useEffect, useRef } from 'react'

import Chip from '../../../components/common/Chip.jsx'
import { entryName, entryTimeRange } from '../progressStatus.js'
import ReplanBandali from './ReplanBandali.jsx'
import { REPLAN_COPY, REPLAN_REASON_OPTIONS, REPLAN_TEXT_MAX } from './replanOptions.js'
import { useKeyboardViewport } from './useKeyboardViewport.js'

import './ReplanRequestSheet.css'

/*
  M-3 재계획 요청 바텀시트 (Figma M-3_재계획요청_Modal 47:284, 일반 사용자용)
  별도 주소 없이 M-1 화면 위에 열려요: 어두운 배경 → 반달이 → 시트

  props
  - summary: M-1이 이미 계산한 진행 정보 { current, next, doneCount, remainingCount }
  - draft: 입력값 (useReplanDraft — M-1의 useReplanFlow가 갖고 있어요)
           시트가 닫혔다 열려도(M-4 '다시 요청') 칩·글이 그대로 남아요.
  - status / error: '변경안 확인' 요청 상태 ('idle' | 'submitting' | 'error')
  - onSubmit(): '변경안 확인' → 성공하면 M-1이 M-4 비교 시트를 열어요
  - onClose(): 닫기 · 취소 · 배경 누르기 · Esc (입력도 비워요)

  M-1 진행 상태(completedKeys)는 읽기만 하고 바꾸지 않아요.
  단체버스용 M-3(빠른 사유 '단체버스 유지' 등)는 단체버스가 삭제된 기능이라 만들지 않아요.
*/
function ReplanRequestSheet({ summary, draft, status, error, onSubmit, onClose }) {
  const viewport = useKeyboardViewport()
  const textareaRef = useRef(null)

  // Esc 닫기 + 뒤 화면 스크롤 잠금 (B-3 시트와 같은 방식)
  useEffect(() => {
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') onClose()
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [onClose])

  // 키보드가 열려 보이는 높이가 작으면 반달이를 작게 줄여요.
  const compact = viewport ? viewport.height < 640 : false
  const layerStyle = viewport ? { height: `${viewport.height}px`, top: `${viewport.offsetTop}px` } : undefined

  // 입력창을 누르면 키보드가 올라온 뒤에도 입력창이 보이게 맞춰요.
  const handleFocusText = () => {
    setTimeout(() => textareaRef.current?.scrollIntoView({ block: 'nearest' }), 300)
  }

  const { current, next, doneCount, remainingCount } = summary
  const isSubmitting = status === 'submitting'
  const canSubmit = draft.hasInput && !isSubmitting

  return (
    <div className="m3-layer" style={layerStyle}>
      <div className="m3-scrim" onClick={onClose} aria-hidden="true" />

      <div className="m3-group">
        <ReplanBandali compact={compact} />

        <section className="m3-sheet" role="dialog" aria-modal="true" aria-labelledby="m3-title">
          <div className="m3-handle-row">
            <span className="m3-handle" aria-hidden="true" />
            <button type="button" className="m3-close" onClick={onClose} aria-label="닫기">
              ✕
            </button>
          </div>

          {/* 내용이 길면 이 부분만 스크롤돼요 */}
          <div className="m3-body">
            {/* TODO: Figma 제목 글꼴은 'KNPS Bandali' */}
            <h2 id="m3-title" className="m3-title">
              {REPLAN_COPY.title}
            </h2>
            <p className="m3-description">{REPLAN_COPY.description}</p>

            {/* 현재 일정 요약: M-1이 계산한 현재·다음 일정 그대로 */}
            <section className="m3-summary" aria-label="현재 일정 요약">
              <p className="m3-summary-row">
                <span className="m3-summary-label">현재</span>
                <span className="m3-summary-value">
                  {current ? `${entryName(current)} · ${entryTimeRange(current)}` : '모든 일정을 마쳤어요'}
                </span>
              </p>
              <p className="m3-summary-row">
                <span className="m3-summary-label">다음</span>
                <span className="m3-summary-value">{next ? entryName(next) : '다음 일정 없음'}</span>
              </p>
              <p className="m3-summary-count">남은 일정 {remainingCount}곳</p>
              {/* M-3는 남은 일정만 다시 짜요. 완료 상태는 여기서 바꾸지 않아요(서버도 lockedItems로 고정). */}
              <p className="m3-locked">
                {doneCount > 0 ? `완료한 일정 ${doneCount}곳은 그대로 유지돼요.` : '완료한 일정은 그대로 유지돼요.'}
              </p>
            </section>

            {/* 변경안을 받으면 이 시트는 닫히고 M-4 비교 시트가 열려요(M-1 useReplanFlow). */}
            <label className="m3-field">
              <span className="m3-field-label">지금 상황</span>
              <textarea
                ref={textareaRef}
                className="m3-textarea"
                value={draft.reasonText}
                placeholder={REPLAN_COPY.placeholder}
                maxLength={REPLAN_TEXT_MAX}
                rows={3}
                onChange={(event) => draft.setReasonText(event.target.value)}
                onFocus={handleFocusText}
                disabled={isSubmitting}
              />
            </label>

            <div className="m3-field">
              <span className="m3-field-label" id="m3-reason-label">
                빠른 사유
              </span>
              <div className="m3-chips" role="group" aria-labelledby="m3-reason-label">
                {REPLAN_REASON_OPTIONS.map((option) => (
                  <Chip
                    key={option.code}
                    selected={draft.selectedReasons.includes(option.code)}
                    onClick={() => draft.toggleReason(option.code)}
                  >
                    {option.label}
                  </Chip>
                ))}
              </div>
            </div>

            {status === 'error' && (
              <p className="m3-error" role="alert">
                {error}
              </p>
            )}
          </div>

          {/* 하단 버튼은 스크롤 영역 밖이라 항상 보여요 */}
          <div className="m3-footer">
            {!draft.hasInput && <p className="m3-hint">{REPLAN_COPY.emptyHint}</p>}
            <div className="m3-actions">
              <button type="button" className="m3-secondary" onClick={onClose}>
                취소
              </button>
              <button type="button" className="m3-primary" onClick={onSubmit} disabled={!canSubmit}>
                {isSubmitting ? '변경안을 만드는 중…' : '변경안 확인'}
              </button>
            </div>
            <p className="m3-notice">{REPLAN_COPY.applyNotice}</p>
          </div>
        </section>
      </div>
    </div>
  )
}

export default ReplanRequestSheet
