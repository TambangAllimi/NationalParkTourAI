import { useState } from 'react'

/*
  D-4 반달이 대화형 보완 입력의 입력값을 한곳에서 관리하는 훅이에요.
  지금은 화면 안에서만 들고 있고, 서버로 보내지 않아요.

  - quickAnswers: 고른 빠른 답변 칩 (여러 개 선택 가능)
  - userText: 자유 텍스트
  - noExtraRequest: '추가 요청 없음' 토글

  '추가 요청 없음'을 켜면 칩과 자유 입력은 잠기고(화면), 보낼 때 값은 무시해요.
  입력해 둔 값은 지우지 않아서, 토글을 다시 끄면 그대로 돌아와요.
  (Figma 메모: 비활성화할지 값만 무시할지 미정 → 지금은 둘 다 적용)
*/
export function useRefineInput() {
  const [quickAnswers, setQuickAnswers] = useState([])
  const [userText, setUserText] = useState('')
  const [noExtraRequest, setNoExtraRequest] = useState(false)

  const toggleQuickAnswer = (value) => {
    setQuickAnswers((prev) =>
      prev.includes(value) ? prev.filter((item) => item !== value) : [...prev, value],
    )
  }

  const toggleNoExtraRequest = () => {
    setNoExtraRequest((prev) => !prev)
  }

  return {
    quickAnswers,
    userText,
    noExtraRequest,
    toggleQuickAnswer,
    setUserText,
    toggleNoExtraRequest,
  }
}

/*
  화면 값 → SES-02 요청(ConditionExtractRequestDto) 모양으로 바꾸는 함수.
  TODO: 실제 API 연결 시 POST /api/v1/sessions/extract 의 body로 써요.

  D-3 값과 D-4 답변이 겹치면(지역·동반자·이동수단·보행량 등) D-3 값이 우선이에요.
  자유 텍스트 해석 결과는 D-3에서 비어 있는 항목만 채워요. (기능 정의서 D-4)
  TODO: 이 병합은 서버(Step A)에서 할 예정이라, 화면에서는 따로 합치지 않아요.
*/
export function toExtractRequest({ sessionId, themeId, quickAnswers, userText, noExtraRequest }) {
  const text = userText.trim()

  return {
    userId: null, // TODO: USR-01 게스트 세션 / 로그인 결정 후 채우기
    sessionId, // TODO: SES-01 응답의 sessionId (지금은 SES-01을 부르지 않아서 null)
    themeId,
    userText: noExtraRequest || !text ? null : text,
    quickAnswers: noExtraRequest ? [] : quickAnswers,
  }
}
