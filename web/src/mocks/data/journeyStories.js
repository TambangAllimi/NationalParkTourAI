/*
  R-2 AI 여행기 임시 보관함 (journeyId 기준, 브라우저 실행 중에만 유지)

  R-1 기록 보관함(journeyRecords.js)과 따로 있어요. R-2에서 저장·평가해도 R-1 기록은 바뀌지 않아요.
  새로고침하면 처음 상태로 돌아가요(mock 단계라 괜찮아요).
  TODO(API 연동): 서버 travel_story(STY-01~04)로 바꿔요.

  story 모양 (프론트 mock 전용. TODO(백엔드 확인): TravelStoryResponseDto 필드 이름 확정 후 맞추기
              설계서 v1.2 DTO 명세에는 content · rating · reuseIntent만 보여요)
  {
    body,         // 지금 화면에 보이는 본문 (생성 직후엔 AI 초안, 수정 저장 후엔 사용자 수정본)
    savedBody,    // 마지막으로 '저장'한 본문 (저장 전이면 null)
    saved,        // 지금 본문이 저장된 상태인지
    editedByUser, // 사용자가 직접 고친 적이 있는지 (true면 다시 생성해도 덮어쓰지 않아요)
    rating,       // 1~5 또는 null
    reuseIntent,  // true(예) | false(아니오) | null
    evaluated,    // 평가 '확인'을 마쳤는지
    generatedAt,  // AI 초안 만든 시각
    storyInput,   // 초안을 만들 때 쓴 R-1 확인 기록 (방문 장소·연결 사진 id·메모)
  }
*/
const storiesByJourney = new Map()

export function readJourneyStory(journeyId) {
  return storiesByJourney.get(journeyId) ?? null
}

export function writeJourneyStory(journeyId, story) {
  storiesByJourney.set(journeyId, story)
}
