import { TEXT_SIZE } from './textSizeStore.js'
import { useTextSize } from './useTextSize.js'

import './TextSizeToggle.css'

/*
  '기본 / 큰글씨' 전환 버튼 (헤더 오른쪽 · 로그인 화면 오른쪽 위에 같은 모양으로 둬요)
  - 두 버튼 중 지금 켜진 쪽이 초록으로 채워지고 aria-pressed="true" 예요. '기본'을 누르면 원래 크기로 돌아가요.
  - 키보드: Tab 으로 이동, Enter · Space 로 선택, 포커스 테두리가 보여요.
*/
function TextSizeToggle({ className = '' }) {
  const { size, setTextSize } = useTextSize()

  return (
    <div className={`text-size-toggle ${className}`.trim()} role="group" aria-label="글씨 크기">
      <button
        type="button"
        className="text-size-toggle-option"
        aria-pressed={size === TEXT_SIZE.DEFAULT}
        onClick={() => setTextSize(TEXT_SIZE.DEFAULT)}
      >
        기본
      </button>
      <button
        type="button"
        className="text-size-toggle-option"
        aria-pressed={size === TEXT_SIZE.LARGE}
        onClick={() => setTextSize(TEXT_SIZE.LARGE)}
      >
        큰글씨
      </button>
    </div>
  )
}

export default TextSizeToggle
