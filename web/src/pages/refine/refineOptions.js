/*
  D-4 반달이 대화형 보완 입력의 선택지와 문구 (Figma node 3:745 기준)

  디자인에서 칩이나 문구가 바뀌면 이 파일만 고치면 돼요.
*/

// 빠른 답변 칩
// 기능 정의서: 칩은 LLM 없이 서버 코드로 매핑돼요. (SES-02 quickAnswers: List<String>)
// value = 실제 서버가 받는 코드값, label = 화면 글자 (화면은 그대로예요)
// 서버 지원 코드: PHOTO_FOCUS, QUIET_SCENERY, REST_OFTEN, LUNCH_KOREAN, SKIP_TODAY
//   SKIP_TODAY(추가 요청 없음)는 칩이 아니라 토글이라, 지금은 SES-02를 아예 부르지 않는 방식으로 처리해요.
// target은 서버가 채울 칸을 메모해 둔 것이고, 화면에서는 쓰지 않아요.
export const QUICK_ANSWER_OPTIONS = [
  { value: 'PHOTO_FOCUS', label: '사진 위주', target: 'travelStyle' },
  { value: 'QUIET_SCENERY', label: '경치는 한적', target: 'travelStyle' },
  { value: 'REST_OFTEN', label: '휴식은 자주', target: 'restLevel' },
  { value: 'LUNCH_KOREAN', label: '점심 한식', target: 'foodPref' },
]

// 코드값 목록 → 화면 글자 목록 (B-1·M-2 조건 요약 칩은 지금처럼 글자를 받아요)
export function quickAnswerLabels(codes) {
  return codes
    .map((code) => QUICK_ANSWER_OPTIONS.find((option) => option.value === code)?.label)
    .filter(Boolean)
}

// 조건 요약 칩에 보여줄 보행량 문구 (D-3 값 → 요약 문구)
export const WALK_LEVEL_SUMMARY = {
  LIGHT: '가벼운 보행',
  NORMAL: '보통 보행',
  MORE: '많이 걷기',
  CHALLENGING: '도전적인 보행',
}

export const FREE_TEXT_PLACEHOLDER = '예: 사람 많은 곳은 피하고, 중간중간 앉아서 쉴 수 있으면 좋겠어요.'
