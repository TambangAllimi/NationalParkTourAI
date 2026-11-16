/*
  R-3 탭·빈 상태·카드 문구 (Figma R-3 34:747 목록 / 35:893 빈 상태)
  상태 값은 설계서 JourneyStatus(PLANNING / IN_PROGRESS / COMPLETED)와 같아요.
*/
export const JOURNEY_TABS = [
  { status: 'PLANNING', label: '계획 중' },
  { status: 'IN_PROGRESS', label: '진행 중' },
  { status: 'COMPLETED', label: '종료' },
]

export const STATUS_LABELS = {
  PLANNING: '계획 중',
  IN_PROGRESS: '진행 중',
  COMPLETED: '종료',
}

// 탭별 빈 상태 문구. 계획 중만 '새 여행 만들기' 버튼이 있어요.
export const EMPTY_COPY = {
  PLANNING: {
    title: '현재 계획 중인 여행이 없어요.',
    description: '새로운 Journey를 만들어볼까요?',
    action: '새 여행 만들기',
  },
  IN_PROGRESS: {
    title: '현재 진행 중인 여행이 없어요.',
    description: '여행을 시작하면 여기에서 이어볼 수 있어요.',
  },
  COMPLETED: {
    title: '아직 종료한 여행이 없어요.',
    description: '여행을 마치면 기록을 다시 볼 수 있어요.',
  },
}

// 카드 버튼 문구
export const CARD_ACTIONS = {
  PLANNING: '계획 이어보기',
  IN_PROGRESS: '여행 이어보기',
  COMPLETED_WITH_STORY: '여행기 보기',
  COMPLETED_NO_STORY: '기록 정리하기',
}
