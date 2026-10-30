import { useState } from 'react'

import { KKOMI_ICON_IMAGE } from './storyCopy.js'

/*
  R-2 꼬미 안내 (Figma R-2 34:687: 왼쪽 작은 꼬미 + 오른쪽 말풍선)
  본문이 주인공이라 꼬미는 작게(44px) 둬요. 말풍선 글자만 꼬미 글꼴(.r2-kkomi-text)을 쓸 수 있어요.
*/
function StoryKkomiGuide({ message }) {
  const [failed, setFailed] = useState(false)
  return (
    <section className="r2-kkomi" aria-label="꼬미 안내">
      <span className="r2-kkomi-avatar" aria-hidden="true">
        {KKOMI_ICON_IMAGE && !failed ? (
          <img src={KKOMI_ICON_IMAGE} alt="" onError={() => setFailed(true)} />
        ) : (
          <span className="r2-kkomi-placeholder">꼬미</span>
        )}
      </span>
      <p className="r2-kkomi-bubble">
        <strong className="r2-kkomi-name">꼬미</strong>
        <span className="r2-kkomi-text">{message}</span>
      </p>
    </section>
  )
}

export default StoryKkomiGuide
