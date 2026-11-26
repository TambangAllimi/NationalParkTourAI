import { useEffect, useState } from 'react'

import { getSavedStories } from '../../api/userProfileApi.js'
import SavedStoriesEmpty from './SavedStoriesEmpty.jsx'
import SavedStoryCard from './SavedStoryCard.jsx'
import { PROFILE_VIEW } from './profileHelpers.js'
import { STORIES_COPY } from './profileOptions.js'

/*
  R-4 AI 여행기 탭 (예전 R-5 '저장된 AI 여행기' 역할을 이 탭으로 합쳤어요)
  - 상태: LOADING / READY / EMPTY / ERROR (오류와 빈 상태는 같이 안 보여요)
  - 여행기를 새로 만들지 않아요. 저장된 것(saved === true)만 R-2 보관함에서 읽어요.
  - 탭을 열 때마다 다시 불러와요(R-2에서 방금 저장한 것도 보이게).
*/
function SavedStoriesPanel({ scenario, onOpenStory, onGoJourneys }) {
  const [result, setResult] = useState({ status: PROFILE_VIEW.LOADING, stories: [] })
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let ignore = false
    getSavedStories({ scenario })
      .then((stories) => {
        if (!ignore) setResult({ status: stories.length ? PROFILE_VIEW.READY : PROFILE_VIEW.EMPTY, stories })
      })
      .catch(() => {
        if (!ignore) setResult({ status: PROFILE_VIEW.ERROR, stories: [] })
      })
    return () => {
      ignore = true
    }
  }, [scenario, reloadCount])

  const handleRetry = () => {
    setResult({ status: PROFILE_VIEW.LOADING, stories: [] })
    setReloadCount((count) => count + 1)
  }

  return (
    <div
      className="r4-panel"
      id="r4-panel-stories"
      role="tabpanel"
      aria-labelledby="r4-tab-stories"
      aria-busy={result.status === PROFILE_VIEW.LOADING}
    >
      {result.status === PROFILE_VIEW.LOADING && <p className="b1-status">{STORIES_COPY.loading}</p>}

      {result.status === PROFILE_VIEW.ERROR && (
        <div className="r3-error" role="alert">
          <p>{STORIES_COPY.error}</p>
          <button type="button" className="r3-retry" onClick={handleRetry}>
            {STORIES_COPY.retry}
          </button>
        </div>
      )}

      {result.status === PROFILE_VIEW.EMPTY && <SavedStoriesEmpty onGoJourneys={onGoJourneys} />}

      {result.status === PROFILE_VIEW.READY && (
        <>
          <div className="r4-stories-head">
            <h2 className="r4-section-title">{STORIES_COPY.title}</h2>
            <p className="r4-section-sub">{STORIES_COPY.subtitle}</p>
          </div>
          <ul className="r4-story-list">
            {result.stories.map((story) => (
              <SavedStoryCard key={story.journeyId} story={story} onOpen={onOpenStory} />
            ))}
          </ul>
        </>
      )}
    </div>
  )
}

export default SavedStoriesPanel
