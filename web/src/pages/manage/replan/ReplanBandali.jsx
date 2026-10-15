/*
  M-3 시트 위(어두운 배경 위)에 서 있는 반달이

  지금은 M-3용 공식 반달이 이미지가 없어서 같은 크기의 자리(placeholder)만 보여줘요.
  TODO(디자인 자산): 이미지 파일이 생기면 아래 BANDALI_IMAGE에 경로만 넣어요.
    예) web/public/images/m3/bandali_replan.png → '/images/m3/bandali_replan.png'
  이미지를 못 불러오면 자동으로 placeholder로 돌아가요.
*/
import { useState } from 'react'

export const BANDALI_IMAGE = null

function ReplanBandali({ compact }) {
  const [failed, setFailed] = useState(false)
  const showImage = BANDALI_IMAGE && !failed

  return (
    <div className={`m3-bandali${compact ? ' is-compact' : ''}`} aria-hidden="true">
      {showImage ? (
        <img className="m3-bandali-image" src={BANDALI_IMAGE} alt="" onError={() => setFailed(true)} />
      ) : (
        <span className="m3-bandali-placeholder">반달이</span>
      )}
    </div>
  )
}

export default ReplanBandali
