/*
  M-3 시트 뒤에서 올라오는 반달이 (Figma M-3: 어두운 배경 위, 시트 뒤)

  - 이미지: manage.png (반달이 상반신). 아랫부분은 시트가 가려요.
  - 이 칸(.m3-bandali)은 예전 placeholder와 같은 높이를 그대로 차지해서 시트 위치·높이는 바뀌지 않아요.
    큰 이미지는 칸 밖으로 넘쳐서 그려져요. (CSS .m3-bandali.has-image)
  - 이미지를 못 불러오면 예전 원형 '반달이' placeholder로 돌아가요.
*/
import { useState } from 'react'

export const BANDALI_IMAGE = '/images/characters/bandali/manage.png'

function ReplanBandali({ compact }) {
  const [failed, setFailed] = useState(false)
  const showImage = BANDALI_IMAGE && !failed

  return (
    <div
      className={`m3-bandali${compact ? ' is-compact' : ''}${showImage ? ' has-image' : ''}`}
      aria-hidden="true"
    >
      {showImage ? (
        <img className="m3-bandali-image" src={BANDALI_IMAGE} alt="" onError={() => setFailed(true)} />
      ) : (
        <span className="m3-bandali-placeholder">반달이</span>
      )}
    </div>
  )
}

export default ReplanBandali
