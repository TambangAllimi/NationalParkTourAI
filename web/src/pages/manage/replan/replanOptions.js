/*
  M-3 재계획 요청 선택지와 문구 (Figma M-3_재계획요청_Modal 47:284)

  빠른 사유 칩: label(화면 문구)과 code(API에 보낼 값)를 나눠 뒀어요.
  code는 API 설계서 04_코드값 ReplanReason을 따랐어요.
    REDUCE_WALK / ADD_REST / PREFER_TRANSIT  ← 일반 사용자 칩 (이번 범위)
    KEEP_GROUP_BUS / SWITCH_INDIVIDUAL       ← 단체버스 Journey 전용 (단체버스는 삭제된 기능이라 넣지 않음)
    DELAY / WEATHER                          ← 시스템 판단용 (칩 아님)
    UNAVAILABLE                              ← 후순위 (대상 장소 지정 UI 필요, AT-15)
  TODO(백엔드 확인): 코드값이 바뀌면 code만 고치면 돼요. 화면 문구는 그대로예요.

  여러 개 고를 수 있어요. (설계서 reasonCodes가 List<ReplanReason>)
*/
export const REPLAN_REASON_OPTIONS = [
  { code: 'REDUCE_WALK', label: '보행 줄이기' },
  { code: 'ADD_REST', label: '휴식 추가' },
  { code: 'PREFER_TRANSIT', label: '대중교통 위주로 변경' },
]

export const REPLAN_TEXT_MAX = 200

export const REPLAN_COPY = {
  title: '남은 일정을 함께 조정해볼까요?',
  description: '현재 진행 위치와 완료 일정은 그대로 유지하고, 아직 방문하지 않은 일정만 조정해요.',
  placeholder: '부모님이 피곤해하셔서 잠깐 쉬고 싶어요.',
  emptyHint: '빠른 사유를 고르거나 지금 상황을 적어 주세요.',
  applyNotice: '지금 바로 Journey가 바뀌지 않아요.\n변경안을 확인한 뒤 적용해요.',
}

// 칩 code → 화면 문구 (요약·디버그용)
// 칩에는 없지만 서버(EDT-05)가 자유 텍스트를 해석해 돌려줄 수 있는 코드
const EXTRA_REASON_LABELS = { DELAY: '일정 지연', WEATHER: '날씨 변화' }

export function reasonLabel(code) {
  return REPLAN_REASON_OPTIONS.find((option) => option.code === code)?.label ?? EXTRA_REASON_LABELS[code] ?? code
}
