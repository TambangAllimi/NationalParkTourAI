/*
  테마 대표 이미지 경로 (한 곳에서 관리)

  - 키는 테마 id예요. D-1 테마 카드 id, D-1a /themes/:themeId, D-3→D-4 conditions.themeId와 같아요.
  - 이미지 파일은 web/public/images/d1/ 에 넣어요.
  - 아직 사진이 없는 테마는 null → 각 화면에서 초록 배경만 보여요.
  - 쓰는 곳: D-1(HomePage), D-1a(mocks/data/themeDetails.js), D-4(RefinePage) 상단 배경
*/
export const THEME_IMAGES = {
  healing: '/images/d1/theme_healing.png',
  trekking: null,
  photo: null,
  family: null,
  culture: null,
}
