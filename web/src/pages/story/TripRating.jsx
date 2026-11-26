import { canSubmitRating } from './storyHelpers.js'

/*
  R-2 여행 평가 (Figma: '이번 여행은 어떠셨나요?' 별 5개 + '다시 이용하고 싶나요?' 예/아니오 + 아래 [확인])
  - 별: button + aria-label('별점 3점') + aria-pressed. 고른 점수까지 채워진 별로 보여요
  - 재사용 의향: 예/아니오 중 하나만
  - 확인: STY-04 mock 저장 → '평가를 남겼어요.'
  - readOnly(READ_ONLY 모드): 기존 평가만 보여주고 고를 수 없어요
  TODO(정책 미정): 둘 다 골라야 '확인'이 켜지는 건 임시 UX 정책 (storyHelpers.canSubmitRating)
  TODO(Figma 없음): '나중에 평가하기' 보조 버튼 자리. 여행기 저장과 평가는 따로라 평가를 안 해도 여행기는 남아요.
  평가 제출 성공 → 완료 문구를 잠깐 보여준 뒤 R-3 '종료' 탭으로 이동해요(JourneyStoryPage)

  props
  - rating(1~5|null), reuseIntent(true|false|null)
  - status: 'idle' | 'saving' | 'done' | 'error', error
  - dirty: 마지막 제출 뒤 바꾼 게 있는지
  - onRate(n), onReuse(bool), onSubmit()
*/
const STARS = [1, 2, 3, 4, 5]

function TripRating({ rating, reuseIntent, status, error, dirty, readOnly, onRate, onReuse, onSubmit }) {
  const isSaving = status === 'saving'
  const isDone = status === 'done' && !dirty
  const ready = canSubmitRating({ rating, reuseIntent })

  return (
    <>
      <section className="r2-card r2-rating" aria-labelledby="r2-rating-title">
        <h2 id="r2-rating-title" className="r2-rating-title">
          이번 여행은 어떠셨나요?
        </h2>
        <p className="r2-rating-sub">일정과 AI 여행기에 평점을 남겨주세요.</p>

        <div className="r2-stars" role="group" aria-label="별점 (5점 만점)">
          {STARS.map((value) => {
            const filled = rating != null && value <= rating
            return (
              <button
                key={value}
                type="button"
                className={`r2-star${filled ? ' is-filled' : ''}`}
                aria-label={`별점 ${value}점`}
                aria-pressed={rating === value}
                onClick={() => onRate(value)}
                disabled={readOnly || isSaving}
              >
                {filled ? '★' : '☆'}
              </button>
            )
          })}
        </div>
        <p className="r2-star-text" aria-live="polite">
          {rating ? `${rating}점을 골랐어요` : '별을 눌러 점수를 골라주세요'}
        </p>

        <h3 className="r2-reuse-title" id="r2-reuse-title">
          다시 이용하고 싶나요?
        </h3>
        <div className="r2-reuse" role="group" aria-labelledby="r2-reuse-title">
          <button
            type="button"
            className={`r2-reuse-option${reuseIntent === true ? ' is-selected' : ''}`}
            aria-pressed={reuseIntent === true}
            onClick={() => onReuse(true)}
            disabled={readOnly || isSaving}
          >
            예
          </button>
          <button
            type="button"
            className={`r2-reuse-option${reuseIntent === false ? ' is-selected' : ''}`}
            aria-pressed={reuseIntent === false}
            onClick={() => onReuse(false)}
            disabled={readOnly || isSaving}
          >
            아니오
          </button>
        </div>
      </section>

      {!readOnly && (
        <div className="r2-confirm-area">
          {status === 'error' && (
            <p className="r2-error" role="alert">
              {error}
            </p>
          )}
          {isDone && (
            <p className="r2-rating-done" role="status">
              ✓ 평가를 남겼어요.
            </p>
          )}
          <button
            type="button"
            className="r2-confirm"
            onClick={onSubmit}
            disabled={!ready || isSaving || isDone}
          >
            {isSaving ? '평가 저장 중…' : isDone ? '평가 완료' : '확인'}
          </button>
          {!ready && <p className="r2-confirm-hint">별점과 다시 이용 의향을 골라주세요.</p>}
        </div>
      )}
    </>
  )
}

export default TripRating
