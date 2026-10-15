// 반달이 결과 안내. 이미지 파일이 없으면 이미지만 숨기고 동그라미 자리만 남아요.
// 이미지 자리: D-1 / D-1a와 같은 /images/d1/bandali.png
const BANDALI_IMAGE = '/images/d1/bandali.png'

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
        {/* TODO: Figma는 'KNPS Bandali' 글꼴 */}
        <p className="b1-bandali-message">{message}</p>
      </div>
    </section>
  )
}

export default BandaliMessage
