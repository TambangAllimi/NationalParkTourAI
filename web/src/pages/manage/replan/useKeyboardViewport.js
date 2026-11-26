import { useEffect, useState } from 'react'

/*
  모바일 키보드가 열리면 보이는 화면 높이(visualViewport)가 줄어들어요.
  시트 레이어를 '보이는 화면' 크기에 맞춰서 입력창과 버튼이 키보드에 가려지지 않게 해요.
  지원하지 않는 브라우저에서는 null을 돌려주고 CSS 기본값(100dvh)을 써요.

  돌려주는 값: { height, offsetTop } 또는 null
*/
export function useKeyboardViewport() {
  const [viewport, setViewport] = useState(() => readViewport())

  useEffect(() => {
    const vv = window.visualViewport
    if (!vv) return undefined
    const update = () => setViewport(readViewport())
    vv.addEventListener('resize', update)
    vv.addEventListener('scroll', update)
    return () => {
      vv.removeEventListener('resize', update)
      vv.removeEventListener('scroll', update)
    }
  }, [])

  return viewport
}

function readViewport() {
  const vv = typeof window !== 'undefined' ? window.visualViewport : null
  return vv ? { height: vv.height, offsetTop: vv.offsetTop } : null
}
