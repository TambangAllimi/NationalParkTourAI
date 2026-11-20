import { useSyncExternalStore } from 'react'

import { TEXT_SIZE, getTextSize, setTextSize, subscribeTextSize } from './textSizeStore.js'

// 현재 글씨 크기와 바꾸는 함수. 상태는 textSizeStore 한 곳에만 있어요.
export function useTextSize() {
  const size = useSyncExternalStore(subscribeTextSize, getTextSize, () => TEXT_SIZE.DEFAULT)
  return { size, isLarge: size === TEXT_SIZE.LARGE, setTextSize }
}
