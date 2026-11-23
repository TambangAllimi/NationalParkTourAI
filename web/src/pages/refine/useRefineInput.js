import { useState } from 'react'

/*
  D-4 반달이 대화형 보완 입력의 입력값을 한곳에서 관리하는 훅이에요.
  보낼 때는 api/sessionAdapters.js toExtractRequest()가 서버 모양으로 바꿔요.

  - quickAnswers: 고른 빠른 답변 칩의 서버 코드값 (여러 개 선택 가능, refineOptions.js)
  - userText: 자유 텍스트
  - noExtraRequest: '추가 요청 없음' 토글

  '추가 요청 없음'을 켜면 칩과 자유 입력은 잠기고(화면), 보낼 때 값은 무시해요.
  입력해 둔 값은 지우지 않아서, 토글을 다시 끄면 그대로 돌아와요.
  (Figma 메모: 비활성화할지 값만 무시할지 미정 → 지금은 둘 다 적용)

  initial: D-4 '기본 조건 수정' → D-3 → D-4로 다시 오면 그때 입력값 { quickAnswers, userText, noExtraRequest }
*/
export function useRefineInput(initial = null) {
  const [quickAnswers, setQuickAnswers] = useState(() => initial?.quickAnswers ?? [])
  const [userText, setUserText] = useState(() => initial?.userText ?? '')
  const [noExtraRequest, setNoExtraRequest] = useState(() => initial?.noExtraRequest ?? false)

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
  서버로 보내는 SES-02 body는 api/sessionAdapters.js toExtractRequest()에서 만들어요.
  D-3 값과 D-4 답변이 겹치면(지역·동반자·이동수단·보행량 등) D-3 값이 우선이에요.
  이 병합은 서버(Step A)가 해서, 화면에서는 따로 합치지 않아요. (기능 정의서 D-4)
*/
