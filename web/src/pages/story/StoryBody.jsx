import { splitParagraphs } from './storyHelpers.js'

/*
  R-2 AI 여행 일기 본문 카드 (Figma: '🌿 AI 여행 일기 초안' 카드 + 아래 [저장][공유])
  - 읽기: 문단별로 보여줘요
  - 수정: textarea (draft는 페이지가 들고 있어요 → 저장 실패해도 남아요)
  - canEdit이 false(READ_ONLY)면 '내용 수정' 대신 '수정하기'로 수정 모드를 열 수 있어요

  props
  - body, isEditing, draft, onDraftChange(value)
  - editLabel: '내용 수정' | '수정하기'
  - onStartEdit()
  - children: 카드 아래쪽 버튼 줄 (StoryActions)
*/
function StoryBody({ body, isEditing, draft, onDraftChange, editLabel, onStartEdit, children }) {
  const paragraphs = splitParagraphs(body)
  return (
    <section className="r2-card r2-story" aria-labelledby="r2-story-title">
      <div className="r2-story-head">
        <h2 id="r2-story-title" className="r2-story-title">
          <span aria-hidden="true">🌿</span> AI 여행 일기 초안
        </h2>
        {!isEditing && (
          <button type="button" className="r2-text-button" onClick={onStartEdit}>
            {editLabel}
          </button>
        )}
      </div>

      {isEditing ? (
        <label className="r2-edit">
          <span className="r2-sr-only">여행기 본문 수정</span>
          <textarea
            className="r2-textarea"
            value={draft}
            rows={14}
            onChange={(event) => onDraftChange(event.target.value)}
          />
          <span className="r2-edit-hint">문단 사이는 빈 줄로 나눠요.</span>
        </label>
      ) : (
        <div className="r2-story-text">
          {paragraphs.map((paragraph, index) => (
            <p key={index}>{paragraph}</p>
          ))}
        </div>
      )}

      {children}
    </section>
  )
}

export default StoryBody
