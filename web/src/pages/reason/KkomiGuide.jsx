/*
  추천 이유 카드 오른쪽의 꼬미 안내 (말풍선 + 꼬미)

  지금은 공식 꼬미 이미지가 없어서 같은 크기의 자리(placeholder)만 보여줘요.
  TODO(디자인 자산): 이미지 파일이 생기면 아래 KKOMI_IMAGE에 경로만 넣어요.
    예) web/public/images/m5/kkomi_reason.png → '/images/m5/kkomi_reason.png'
  이미지를 못 불러오면 자동으로 placeholder로 돌아가요. (M-3 반달이와 같은 방식)
  TODO(폰트): Figma 말풍선 글꼴은 'KNPS Kkomi'
*/
import { useState } from 'react'

import { REASON_COPY } from './reasonCopy.js'

export const KKOMI_IMAGE = null

function KkomiGuide() {
  const [failed, setFailed] = useState(false)
  const showImage = KKOMI_IMAGE && !failed

  return (
    <div className="m5-kkomi" aria-hidden="true">
      <p className="m5-kkomi-bubble">{REASON_COPY.kkomiMessage}</p>
      <div className="m5-kkomi-figure">
        {showImage ? (
          <img className="m5-kkomi-image" src={KKOMI_IMAGE} alt="" onError={() => setFailed(true)} />
        ) : (
          <span className="m5-kkomi-placeholder">꼬미</span>
        )}
      </div>
    </div>
  )
}

export default KkomiGuide
