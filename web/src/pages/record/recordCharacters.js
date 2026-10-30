/*
  반달이·꼬미 캐릭터 이미지 경로 (R-1에서 시작해서 R-2 · R-3 · R-4 · M-5가 같이 써요)
  캐릭터 이미지는 public/images/characters/{bandali,kkomi}/ 에 모아요.

    BANDALI_IMAGE        반달이 작은 대화 아이콘: R-1 안내
    KKOMI_ICON_IMAGE     꼬미 작은 대화 아이콘: R-1 안내 · R-2 안내
    KKOMI_REASON_IMAGE   꼬미 전신: M-5 추천 이유 카드 전용
    KKOMI_MAP_IMAGE      지도 든 꼬미: R-3 빈 목록 · R-4 저장한 여행기 없음

  이미지를 못 불러오면 각 화면에서 자동으로 placeholder로 돌아가요.
*/
export const BANDALI_IMAGE = '/images/characters/bandali/icon.png'
export const KKOMI_ICON_IMAGE = '/images/characters/kkomi/kkomi_icon.png'
export const KKOMI_REASON_IMAGE = '/images/characters/kkomi/kkomi.png'
export const KKOMI_MAP_IMAGE = '/images/characters/kkomi/kkomi_map.png'

// 여행 종료 후 첫 진입 인사 (Figma R-1 34:610)
export const RECORD_INTRO = {
  bandali: '오늘 여행 수고했어요! 이제 꼬미가 기록을 도와줄게요.',
  kkomi: '사진과 방문한 곳을 함께 정리해봐요.',
  // 여행 중(IN_PROGRESS) 안내: 종료 인사는 하지 않아요
  inProgress: '사진과 메모를 남겨 두면 여행이 끝난 뒤 정리하기 쉬워요.',
}
