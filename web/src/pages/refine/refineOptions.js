/*
  D-4 반달이 대화형 보완 입력의 선택지와 문구 (Figma node 3:745 기준)

  디자인에서 칩이나 문구가 바뀌면 이 파일만 고치면 돼요.
*/

// 빠른 답변 칩
// 기능 정의서: 칩은 LLM 없이 서버 코드로 매핑돼요. (SES-02 quickAnswers: List<String>)
// target은 서버가 채울 칸을 메모해 둔 것이고, 화면에서는 쓰지 않아요.
// TODO: 서버에 보낼 값(value)을 한글 그대로 보낼지, 코드값으로 보낼지 백엔드와 확인 필요
export const QUICK_ANSWER_OPTIONS = [
  { value: '사진 위주', label: '사진 위주', target: 'travelStyle' },
  { value: '경치는 한적', label: '경치는 한적', target: 'travelStyle' },
  { value: '휴식은 자주', label: '휴식은 자주', target: 'restLevel' },
  { value: '점심 한식', label: '점심 한식', target: 'foodPref' },
]

// 조건 요약 칩에 보여줄 보행량 문구 (D-3 값 → 요약 문구)
export const WALK_LEVEL_SUMMARY = {
  LIGHT: '가벼운 보행',
  NORMAL: '보통 보행',
  MORE: '많이 걷기',
  CHALLENGING: '도전적인 보행',
}

export const FREE_TEXT_PLACEHOLDER = '예: 사람 많은 곳은 피하고, 중간중간 앉아서 쉴 수 있으면 좋겠어요.'
