/*
  R-1 반달이·꼬미 이미지 자리
  지금은 공식 캐릭터 이미지가 없어서 null → 화면에는 같은 크기의 placeholder가 보여요.
  TODO(디자인 자산): 이미지 파일이 생기면 경로만 넣어요.
    예) web/public/images/r1/bandali.png → '/images/r1/bandali.png'
  이미지를 못 불러오면 자동으로 placeholder로 돌아가요.
*/
export const BANDALI_IMAGE = null
export const KKOMI_IMAGE = null

// 여행 종료 후 첫 진입 인사 (Figma R-1 34:610)
export const RECORD_INTRO = {
  bandali: '오늘 여행 수고했어요! 이제 꼬미가 기록을 도와줄게요.',
  kkomi: '사진과 방문한 곳을 함께 정리해봐요.',
  // 여행 중(IN_PROGRESS) 안내: 종료 인사는 하지 않아요
  inProgress: '사진과 메모를 남겨 두면 여행이 끝난 뒤 정리하기 쉬워요.',
}
