/*
  R-2 꼬미 이미지·문구 자리
  꼬미 이미지는 R-1과 같은 값을 써요 → 바꿀 곳은 pages/record/recordCharacters.js 의 KKOMI_ICON_IMAGE 한 곳이에요.
  TODO(디자인 자산): 꼬미 전용 글꼴(KNPS Kkomi)이 생기면 JourneyStoryPage.css의 --r2-kkomi-font만 바꿔요.
                    (말풍선에만 적용, 여행기 본문은 일반 글꼴)
*/
export { KKOMI_ICON_IMAGE } from '../record/recordCharacters.js'

export const STORY_COPY = {
  kkomiReady: '여행기 초안을 정리했어요. 함께 확인해봐요.',
  kkomiReadOnly: '저장해 둔 여행기예요. 다시 읽어봐요.',
  draftLabel: '방문 기록 기반 AI 초안',
  draftHint: 'AI 초안 · 확인 후 저장해주세요',
  generating: '방문 기록으로 여행기를 정리하고 있어요.',
  generateError: '여행기를 만들지 못했어요. R-1 기록은 그대로 있어요.',
}
