/*
  글씨 크기 설정 (기본 / 큰글씨) — 앱 전체 공통

  - 상태는 <html data-text-size="large"> 속성 하나로 화면에 적용해요.
    styles/tokens.css 의 --text-scale(기본 1, 큰글씨 1.3)을 모든 글씨 크기가 곱해요.
    그래서 크기를 바꿔도 페이지를 다시 불러오거나 컴포넌트를 다시 만들지 않아요(입력값 · 시트 · 지도 상태 유지).
  - 저장: localStorage 'npjourney.textSize' = 'large' | 'default'.
    로그아웃(apiClient.clearAuth)은 이 키를 지우지 않아서 로그인 상태와 관계없이 유지돼요.
  - 저장값이 없거나 잘못됐거나 localStorage 를 쓸 수 없으면 기본 크기로 시작해요(오류를 내지 않아요).
  - index.html 의 첫 스크립트가 React 보다 먼저 같은 키를 읽어 속성을 붙여요(늦게 커지는 깜빡임 방지).
  - 다른 탭에서 바꾸면 storage 이벤트로 이 탭에도 반영돼요.
*/

export const TEXT_SIZE_STORAGE_KEY = 'npjourney.textSize'
export const TEXT_SIZE = { DEFAULT: 'default', LARGE: 'large' }

const ATTRIBUTE = 'data-text-size'
const listeners = new Set()

function normalize(value) {
  return value === TEXT_SIZE.LARGE ? TEXT_SIZE.LARGE : TEXT_SIZE.DEFAULT
}

function readStored() {
  try {
    return normalize(window.localStorage.getItem(TEXT_SIZE_STORAGE_KEY))
  } catch {
    return TEXT_SIZE.DEFAULT
  }
}

function applyToDocument(size) {
  const root = document.documentElement
  if (size === TEXT_SIZE.LARGE) root.setAttribute(ATTRIBUTE, TEXT_SIZE.LARGE)
  else root.removeAttribute(ATTRIBUTE)
}

let current = readStored()
applyToDocument(current)

function emit() {
  listeners.forEach((listener) => listener())
}

export function getTextSize() {
  return current
}

export function setTextSize(next) {
  const size = normalize(next)
  if (size === current) return
  current = size
  applyToDocument(size)
  try {
    window.localStorage.setItem(TEXT_SIZE_STORAGE_KEY, size)
  } catch {
    // 저장할 수 없어도(사생활 보호 모드 등) 지금 화면에는 그대로 적용해요.
  }
  emit()
}

export function subscribeTextSize(listener) {
  listeners.add(listener)
  return () => listeners.delete(listener)
}

// 다른 탭에서 바꾼 값을 이 탭에도 반영해요.
if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key !== null && event.key !== TEXT_SIZE_STORAGE_KEY) return
    const next = readStored()
    if (next === current) return
    current = next
    applyToDocument(next)
    emit()
  })
}
