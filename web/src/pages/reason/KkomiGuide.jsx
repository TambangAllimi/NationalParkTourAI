/*
  추천 이유 카드 오른쪽의 꼬미 안내 (말풍선 + 꼬미)

  꼬미 이미지는 M-5 전용 KKOMI_REASON_IMAGE (pages/record/recordCharacters.js)를 써요.
  이미지를 못 불러오면 자동으로 placeholder로 돌아가요. (M-3 반달이와 같은 방식)
  말풍선 글꼴: 꼬미체 .kkomi-speech (styles/character-fonts.css)
*/
import { useState } from 'react'

import { KKOMI_REASON_IMAGE } from '../record/recordCharacters.js'
import { REASON_COPY } from './reasonCopy.js'

function KkomiGuide() {
  const [failed, setFailed] = useState(false)
  const showImage = KKOMI_REASON_IMAGE && !failed

  return (
    <div className="m5-kkomi" aria-hidden="true">
      <p className="m5-kkomi-bubble kkomi-speech">{REASON_COPY.kkomiMessage}</p>
      <div className="m5-kkomi-figure">
        {showImage ? (
          <img className="m5-kkomi-image" src={KKOMI_REASON_IMAGE} alt="" onError={() => setFailed(true)} />
        ) : (
          <span className="m5-kkomi-placeholder">꼬미</span>
        )}
      </div>
    </div>
  )
}

export default KkomiGuide
