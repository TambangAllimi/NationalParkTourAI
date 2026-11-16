import { useState } from 'react'

import { KKOMI_MAP_IMAGE } from '../record/recordCharacters.js'
import { STORIES_COPY } from './profileOptions.js'

/*
  저장한 AI 여행기가 없을 때 (Figma 4015:982)
  R-3 빈 상태와 같은 모양(.r3-empty)·같은 꼬미 이미지(KKOMI_MAP_IMAGE)를 써요.
  [내 여행 보기] → R-3 종료 탭
*/
function SavedStoriesEmpty({ onGoJourneys }) {
  const [failed, setFailed] = useState(false)
  return (
    <section className="r3-empty" aria-label={STORIES_COPY.emptyTitle}>
      <span className="r3-empty-figure" aria-hidden="true">
        {KKOMI_MAP_IMAGE && !failed ? (
          <img src={KKOMI_MAP_IMAGE} alt="" onError={() => setFailed(true)} />
        ) : (
          <span className="r3-empty-placeholder">꼬미</span>
        )}
      </span>
      <strong className="r3-empty-title">{STORIES_COPY.emptyTitle}</strong>
      <p className="r3-empty-text">{STORIES_COPY.emptyText}</p>
      <button type="button" className="r3-empty-action" onClick={onGoJourneys}>
        {STORIES_COPY.emptyAction}
      </button>
    </section>
  )
}

export default SavedStoriesEmpty
