// 반달이 결과 안내. 이미지 파일이 없으면 이미지만 숨기고 동그라미 자리만 남아요.
// 이미지 자리: D-1 / D-1a와 같은 공통 반달이 아이콘 (public/images/characters/bandali/)
const BANDALI_IMAGE = '/images/characters/bandali/icon.png'

function hideOnError(event) {
  event.currentTarget.style.display = 'none'
}

function BandaliMessage({ message }) {
  return (
    <section className="b1-bandali">
      <div className="b1-bandali-avatar">
        <img src={BANDALI_IMAGE} alt="반달이" onError={hideOnError} />
      </div>

      <div className="b1-bandali-bubble">
        <span className="b1-bandali-name">반달이</span>
        {/* 반달이체: .bandali-speech (styles/character-fonts.css) */}
        <p className="b1-bandali-message bandali-speech">{message}</p>
      </div>
    </section>
  )
}

export default BandaliMessage
