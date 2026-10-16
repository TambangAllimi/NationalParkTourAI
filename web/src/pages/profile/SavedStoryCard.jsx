import { useState } from 'react'

import { regionText } from '../journey-list/journeyListHelpers.js'
import { tripDateText } from '../record/recordHelpers.js'
import { STORIES_COPY } from './profileOptions.js'

/*
  저장한 AI 여행기 카드 (Figma 4015:915)
  - 대표 사진: 여행기에 연결된 실제 방문 사진 첫 장. 없으면 중립 자리 표시(가짜 풍경 사진 안 써요).
  - 별점은 평가했을 때만 보여요.
*/
function SavedStoryCard({ story, onOpen }) {
  const [photoFailed, setPhotoFailed] = useState(false)
  const showPhoto = story.coverPhoto?.previewUrl && !photoFailed
  const meta = [tripDateText(story.tripDate), regionText(story.region)].filter(Boolean).join(' · ')

  return (
    <li className="r4-story-card">
      <div className="r4-story-cover">
        {showPhoto ? (
          <img src={story.coverPhoto.previewUrl} alt={`${story.coverPhoto.placeName ?? ''} 방문 사진`} onError={() => setPhotoFailed(true)} />
        ) : (
          <span className="r4-story-cover-empty">연결된 사진이 없어요</span>
        )}
      </div>
      <div className="r4-story-body">
        <strong className="r4-story-title">{story.title}</strong>
        <span className="r4-story-meta">{meta}</span>
        {story.rating != null && (
          <span className="r4-story-rating" aria-label={`별점 ${story.rating}점`}>
            {'★'.repeat(story.rating)}
            <span className="r4-story-rating-off">{'★'.repeat(5 - story.rating)}</span>
          </span>
        )}
        {story.excerpt && <p className="r4-story-excerpt">{story.excerpt}</p>}
        <button type="button" className="r3-card-action" onClick={() => onOpen(story)}>
          {STORIES_COPY.open}
        </button>
      </div>
    </li>
  )
}

export default SavedStoryCard
