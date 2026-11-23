/*
  D-4 '기본 조건 수정' → D-3로 돌아갈 때 넘겨줄 값 (앱 메모리에만 잠깐 보관)

  D-4는 navigate(-1)로 D-3 기록에 돌아가서 router state를 새로 넣을 수 없어요.
  그래서 돌아가기 직전에 여기에 넣고, D-3가 처음 그릴 때 읽은 뒤 비워요.
  새로고침하면 사라지고, 그때는 D-3 기록에 남아 있던 값(D-3 입력값)으로 복원돼요.

  { conditions: D-3 화면 값, refineInput: { quickAnswers, userText, noExtraRequest } }
*/
let pendingReturn = null

export function setDiscoverReturn(value) {
  pendingReturn = value
}

// React 개발 모드는 초기값 함수를 두 번 부를 수 있어서, 읽기와 비우기를 나눠요.
export function peekDiscoverReturn() {
  return pendingReturn
}

export function clearDiscoverReturn() {
  pendingReturn = null
}
