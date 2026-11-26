import Button from '../../components/common/Button.jsx'
import { legText } from '../manage/progressStatus.js'
import { formatTime } from '../journey/journeyRoute.js'
import EditChangeSummary from './EditChangeSummary.jsx'
import { EDIT_TYPE, EDIT_TYPE_LABELS, diffMinutes, formatDelta, formatDuration } from './journeyEdit.js'

/*
  M-2 변경사항 확인 화면 (Figma node 26:1277)
  수정 화면과 같은 주소(/journey/edit)에서 단계만 바꿔 보여줘요.

  props
  - originalRoute / editedRoute: 원본 · 수정본 buildJourneyRoute() 결과
      실제 모드는 EDT-01 응답(before / items · after)으로 만든 값이고, 응답 전·실패면 editedRoute가 null이에요
  - serverPreview: true면 실제 서버 미리보기 (안내 문구만 달라져요)
  - changes, marks: 변경 목록 · itemId별 변경 표시
  - conditionChanges: 바뀐 조건 목록 (보행 선호 · 음식 요청 · 집 도착 희망 시각)
  - availableTimeEnd: 수정 중인 집 도착 희망 시각
  - preview: { state: 'loading' | 'ready' | 'error', data, message } ← EDT-01 응답 (message: 오류 안내)
  - applying: 적용 중이면 버튼을 막아요
  - onBack(): 수정 화면으로 돌아가기 (수정 상태는 그대로)
  - onApply(): 적용(EDT-02)

  여기서는 아무것도 저장하지 않아요. '적용'을 눌러야 저장(EDT-02) 단계로 가요.
*/
function stopName(stop) {
  if (stop.kind === 'ORIGIN') return `${stop.name} 출발`
  if (stop.kind === 'RETURN') return `${stop.name} 귀가`
  return stop.name
}

function EditPreview({
  originalRoute,
  editedRoute,
  serverPreview = false,
  changes,
  conditionChanges = [],
  availableTimeEnd,
  marks,
  preview,
  applying,
  onBack,
  onApply,
}) {
  const departure = originalRoute.stops[0].time
  const beforeReturn = originalRoute.stops[originalRoute.stops.length - 1].time
  const afterReturn = editedRoute ? editedRoute.stops[editedRoute.stops.length - 1].time : null
  const deltaMin = preview.data?.deltaReturnMin ?? diffMinutes(beforeReturn, afterReturn)
  // 결과를 보여줄 수 있는 상태 (실제 모드에서 응답에 일정이 없으면 오류처럼 보여줘요)
  const isReady = preview.state === 'ready' && Boolean(editedRoute)
  const isError = preview.state === 'error' || (preview.state === 'ready' && !editedRoute)
  const isDayTrip = originalRoute.dayCount === 1
  const removed = changes.filter((change) => change.type === EDIT_TYPE.REMOVE)
  const legByFrom = new Map((editedRoute?.legs ?? []).map((leg) => [leg.fromKey, leg]))

  return (
    <>
      <section className="m2-heading">
        <h1 className="m2-title">변경사항 확인</h1>
        <p className="m2-subtitle">적용하기 전에 바뀐 일정과 귀가 시간을 확인해 주세요.</p>
      </section>

      {/* 귀가 시간 변화 (EDT-01 미리보기) */}
      <section className={`m2-impact${preview.data?.overAvailableTime ? ' is-over' : ''}`} aria-live="polite">
        {preview.state === 'loading' && <p className="m2-impact-text">변경 결과를 계산하는 중이에요.</p>}
        {isError && <p className="m2-impact-text">{preview.message || '변경 결과를 불러오지 못했어요.'}</p>}
        {isReady && (
          <>
            <p className="m2-impact-text">
              {deltaMin === 0 ? '예상 귀가 시간은 그대로예요.' : '예상 귀가 시간이 바뀌어요.'}
              <br />
              <strong>{formatTime(beforeReturn)}</strong> → <strong>{formatTime(afterReturn)}</strong>
            </p>
            <span className="m2-impact-delta">{formatDelta(deltaMin)}</span>
            {availableTimeEnd && <p className="m2-impact-detail">집 도착 희망 {availableTimeEnd}</p>}
            {isDayTrip && (
              <p className="m2-impact-detail">
                전체 일정 {formatDuration(diffMinutes(departure, beforeReturn))} →{' '}
                {formatDuration(diffMinutes(departure, afterReturn))}
              </p>
            )}
            {preview.data.overAvailableTime && (
              <p className="m2-impact-warning">집 도착 희망 시각보다 늦어요. 장소를 빼거나 다른 곳으로 바꿔 보세요.</p>
            )}
          </>
        )}
      </section>

      <EditChangeSummary
        title="바뀐 내용"
        changes={changes}
        conditionChanges={conditionChanges}
        beforeReturn={beforeReturn}
        afterReturn={afterReturn}
        deltaMin={deltaMin}
        showReturn={Boolean(editedRoute)}
        note={serverPreview ? '서버가 다시 계산한 미리보기예요. 아직 저장되지 않았어요.' : undefined}
      />

      {!serverPreview && conditionChanges.some((change) => change.key !== 'availableTimeEnd') && (
        <p className="m2-condition-note">
          보행 선호 · 음식 요청 변경은 지금 미리보기 시간에 반영되지 않았어요. 서버 재계산(EDT-01)을 연결하면 바뀐 조건에 맞춘 일정이 보여요.
        </p>
      )}
      {/* TODO(백엔드 계약): EDT-01 요청에 조건 변경 자리가 없어서 실제 모드에서는 보내지 않아요 */}
      {serverPreview && conditionChanges.length > 0 && (
        <p className="m2-condition-note">
          조건 변경(보행 선호 · 음식 요청 · 집 도착 희망 시각)은 아직 서버로 보내지 않아서 이 미리보기에 반영되지 않았어요.
        </p>
      )}

      {/* 수정 후 일정: 바뀐 장소는 주황 표시 (실제 모드는 서버 응답이 오면 보여줘요) */}
      {editedRoute && (
        <section className="m2-compare">
          <h2 className="m2-section-title">수정 후 일정</h2>
          <ol className="m2-compare-list">
            {editedRoute.stops.map((stop) => {
              const itemMarks = stop.item ? marks.get(stop.item.itemId) ?? [] : []
              const leg = legByFrom.get(stop.key)
              return (
                <li key={stop.key}>
                  <div className={`m2-compare-row${itemMarks.length > 0 ? ' is-changed' : ''}`}>
                    <span className="m2-compare-time">{formatTime(stop.time)}</span>
                    <span className="m2-compare-name">
                      {stopName(stop)}
                      {stop.item?.replaced && (
                        <span className="m2-compare-original">원래 · {stop.item.original.placeName}</span>
                      )}
                    </span>
                    {itemMarks.map((type) => (
                      <span key={type} className="m2-mark">
                        {EDIT_TYPE_LABELS[type]}
                      </span>
                    ))}
                  </div>
                  {leg && <p className={`m2-leg${leg.estimated ? ' is-estimated' : ''}`}>{legText(leg)}</p>}
                </li>
              )
            })}
          </ol>

          {removed.length > 0 && (
            <p className="m2-removed-title">빠진 장소</p>
          )}
          {removed.length > 0 && (
            <ul className="m2-removed-list" aria-label="빠진 장소">
              {removed.map((change) => (
                <li key={change.itemId} className="m2-compare-row is-removed">
                  <span className="m2-compare-time">{formatTime(change.before.arrivalTime)}</span>
                  <span className="m2-compare-name">{change.before.placeName}</span>
                  <span className="m2-mark">{EDIT_TYPE_LABELS.REMOVE}</span>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}

      {/* 원래 일정: 접어 두고 필요할 때만 펼쳐 봐요 */}
      <details className="m2-original">
        <summary className="m2-original-summary">원래 일정 보기</summary>
        <ol className="m2-compare-list">
          {originalRoute.stops.map((stop) => (
            <li key={stop.key} className="m2-compare-row is-original">
              <span className="m2-compare-time">{formatTime(stop.time)}</span>
              <span className="m2-compare-name">{stopName(stop)}</span>
            </li>
          ))}
        </ol>
      </details>

      <div className="m2-footer">
        {/* 공통 Button에 disabled가 없어서 이 화면 버튼(.m2-cta)으로 만들었어요 */}
        <button
          type="button"
          className="m2-cta"
          onClick={onApply}
          disabled={applying || !isReady}
        >
          {applying ? '적용하는 중이에요…' : '적용'}
        </button>
        <Button variant="secondary" onClick={onBack}>
          수정 화면으로 돌아가기
        </Button>
      </div>
    </>
  )
}

export default EditPreview
