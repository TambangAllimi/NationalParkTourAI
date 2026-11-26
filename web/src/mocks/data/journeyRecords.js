/*
  R-1 오늘의 여행기록 임시 보관함 (journeyId 기준, 브라우저 실행 중에만 유지)

  여행 중 R-1에서 남긴 사진·메모가 M-1로 돌아갔다가 여행 종료 후 R-1에 다시 들어와도 남아 있게 해요.
  새로고침하면 처음 상태로 돌아가요(mock 단계라 괜찮아요).
  TODO(API 연동): 서버 기록 조회/저장(PHO-01~04, JRN-05, 또는 RESTful 문서의 records API)으로 바꿔요.

  record 모양 (프론트 mock 전용)
  {
    photos: [photo],         // 아래 사진 모양
    memo: '',                // 여행 단위 메모 ('오늘 기억하고 싶은 순간')
    introSeen: false,        // 여행 종료 후 반달이·꼬미 인사를 확인했는지
    savedAt: null,           // 마지막 '저장' 시각 (mock)
    storyInput: null,        // 'AI 여행기 만들기' 때 준비한 R-2 입력 자료
  }

  photo 모양 (프론트 mock 전용. TODO(백엔드 확인): PhotoResponseDto 필드 이름 확정 후 맞추기)
  {
    id,             // 화면용 id (서버 photoId가 생기면 그 값)
    previewUrl,     // 화면 미리보기 주소 (지금은 브라우저 object URL, 예시 사진은 null)
    takenAt,        // 촬영 시각. 모르면 null → '촬영 시각 확인 필요' (임의로 만들지 않아요)
    journeyItemId,  // 연결된 실제 방문 장소. 없으면 null
    matchStatus,    // MATCHED(자동 연결) | NEEDS_CHECK(연결 확인 필요) | MANUAL(직접 연결) | UNMATCHED(미연결)
    matchMethod,    // 'AUTO' | 'MANUAL' | null
    uploadStatus,   // 'UPLOADING' | 'DONE' | 'FAILED'
    isSample,       // mock에 미리 넣어 둔 예시 사진 여부
  }
*/

// mock 예시 사진: Figma R-1처럼 '내장산국립공원 탐방(itemId 1)'에 자동 연결된 사진 한 장.
// 이미지 파일은 없어서 화면에는 '예시 사진' 자리로 보여요.
// 이 장소를 아직 완료하지 않았으면 화면에서는 '연결 확인 필요'로 보여요(미방문 장소에 연결된 걸로 치지 않아요).
const SAMPLE_PHOTOS = {
  'mock-day-trip': [
    {
      id: 'sample-1',
      previewUrl: null,
      takenAt: '2026-10-24T10:32:00+09:00',
      journeyItemId: 1,
      matchStatus: 'MATCHED',
      matchMethod: 'AUTO',
      uploadStatus: 'DONE',
      isSample: true,
    },
  ],
}

const recordsByJourney = new Map()

export function readJourneyRecord(journeyId) {
  if (!recordsByJourney.has(journeyId)) {
    recordsByJourney.set(journeyId, {
      photos: (SAMPLE_PHOTOS[journeyId] ?? []).map((photo) => ({ ...photo })),
      memo: '',
      introSeen: false,
      savedAt: null,
      storyInput: null,
    })
  }
  return recordsByJourney.get(journeyId)
}

export function writeJourneyRecord(journeyId, record) {
  recordsByJourney.set(journeyId, record)
}
