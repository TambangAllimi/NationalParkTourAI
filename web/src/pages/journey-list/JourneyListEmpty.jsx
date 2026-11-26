import { useState } from 'react'

import { KKOMI_MAP_IMAGE } from '../record/recordCharacters.js'
import { EMPTY_COPY } from './journeyListOptions.js'

/*
  R-3 탭별 빈 상태 (Figma 35:893: 카드 안에 캐릭터 + 제목 + 설명 + [새 여행 만들기])
  - 꼬미는 빈 상태에서만 보여요. 이미지는 지도 든 꼬미 KKOMI_MAP_IMAGE (pages/record/recordCharacters.js)
  - '새 여행 만들기'는 계획 중 탭에만 있어요 → D-1(/home)
*/
function JourneyListEmpty({ status, onCreate }) {
  const [failed, setFailed] = useState(false)
  const copy = EMPTY_COPY[status]
  return (
    <section className="r3-empty" aria-label={copy.title}>
      <span className="r3-empty-figure" aria-hidden="true">
        {KKOMI_MAP_IMAGE && !failed ? (
          <img src={KKOMI_MAP_IMAGE} alt="" onError={() => setFailed(true)} />
        ) : (
          <span className="r3-empty-placeholder">꼬미</span>
        )}
      </span>
      <strong className="r3-empty-title">{copy.title}</strong>
      <p className="r3-empty-text">{copy.description}</p>
      {copy.action && (
        <button type="button" className="r3-empty-action" onClick={onCreate}>
          {copy.action}
        </button>
      )}
    </section>
  )
}

export default JourneyListEmpty
