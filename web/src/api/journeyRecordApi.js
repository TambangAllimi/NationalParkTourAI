import { readJourneyRecord, writeJourneyRecord } from '../mocks/data/journeyRecords.js'

/*
  R-1 오늘의 여행기록 API 자리 (지금은 전부 mock, 서버 업로드·자동 매칭 없음)

  API 설계서 v1.2 기준 연결 대상
  - PHO-01 사진 업로드     POST  /api/v1/journeys/{id}/photos            (multipart/form-data, file + memo + takenAtOverride)
                           서버가 EXIF 촬영시각·GPS를 읽고 match_status=unmatched로 저장
  - PHO-02 사진 자동 매칭  POST  /api/v1/journeys/{id}/photos/auto-match  (R-1 진입 시·업로드 후 일괄)
  - PHO-03 사진 수동 매칭  PUT   /api/v1/photos/{photoId}/match           PhotoMatchRequestDto{journeyItemId}
  - PHO-04 사진 메모 수정  PATCH /api/v1/photos/{photoId}/memo            (사진 한 장 메모, 최대 255자)
  - JRN-05 여행 메모 저장  PUT   /api/v1/journeys/{id}/memo               JourneyMemoUpdateRequestDto{memo} (최대 500자 권장)

  TODO(문서 차이 확인)
  - '오늘 기억하고 싶은 순간'(여행 단위 메모)은 설계서상 PHO-04가 아니라 JRN-05예요. PHO-04는 사진 한 장 메모예요.
  - RESTful 설계 문서에는 R-1 기록 저장 POST /api/v1/journeys/{journeyId}/records 가 있는데,
    API 설계서 v1.2에는 없고 사진(PHO-01~04) + 메모(JRN-05)로 나눠 저장해요. 어느 쪽으로 갈지 팀 결정 필요.
    → 그래서 saveJourneyRecord()는 지금 한 함수로 두고, 결정되면 안쪽만 바꿔요.
  - matchStatus 값: 설계서는 unmatched / auto / manual. 화면 mock은 MATCHED / NEEDS_CHECK / MANUAL / UNMATCHED를 써요.
    (NEEDS_CHECK = 올렸지만 아직 자동 매칭 결과가 없는 사진 = 서버 unmatched)

  임시 확인용 scenario (R-1 주소 뒤에 붙여요)
  - ?photoUpload=ERROR  사진 업로드 실패 (고른 사진은 '업로드 실패'로 남고 다시 시도 가능)
  - ?recordSave=ERROR   기록 저장 실패 (사진·메모는 그대로 남아요)
*/
const MOCK_DELAY_MS = 700

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

// 기록 불러오기. TODO: 서버 기록 조회(사진 목록 + journey.memo)로 바꿔요. 진입 시 PHO-02 자동 매칭도 여기서 호출 예정
export async function getJourneyRecord(journeyId) {
  return readJourneyRecord(journeyId)
}

/*
  사진 업로드 (PHO-01 자리)
  files: input type="file"에서 고른 File 목록
  돌려주는 값: 사진마다 { clientId, photoId, takenAt }
    - takenAt은 서버가 EXIF로 읽어 줄 값이라 지금은 null이에요. 브라우저에서 EXIF를 읽거나 시각을 지어내지 않아요.
  TODO(PHO-01): 파일마다 FormData로 POST /api/v1/journeys/{id}/photos 호출
  TODO(PHO-02): 업로드가 끝나면 POST /api/v1/journeys/{id}/photos/auto-match 결과로 matchStatus·journeyItemId를 받아요.
                지금은 자동 매칭을 하지 않아서 새 사진은 모두 '연결 확인 필요'로 남아요.
*/
export async function uploadJourneyPhotos(journeyId, uploads, { scenario } = {}) {
  await wait(MOCK_DELAY_MS)
  if (scenario?.toUpperCase() === 'ERROR') {
    throw new Error('PHOTO_UPLOAD_FAILED')
  }
  return uploads.map((upload, index) => ({
    clientId: upload.clientId,
    photoId: `mock-${Date.now()}-${index}`,
    takenAt: null,
  }))
}

// 사진 수동 연결 (PHO-03 자리). journeyItemId가 null이면 '미연결로 두기'
// TODO(PHO-03): PUT /api/v1/photos/{photoId}/match { journeyItemId }. 연결 해제 API는 설계서에 없어 확인 필요
export async function matchJourneyPhoto(photoId, journeyItemId) {
  return { photoId, journeyItemId }
}

/*
  기록 저장 (사진 연결 상태 + 여행 메모)
  TODO: 팀 결정에 따라 아래 중 하나로 바꿔요.
    A) JRN-05 PUT /api/v1/journeys/{id}/memo (메모) — 사진은 PHO-01/03에서 이미 저장됨
    B) RESTful 문서의 POST /api/v1/journeys/{journeyId}/records
*/
export async function saveJourneyRecord(journeyId, record, { scenario } = {}) {
  await wait(MOCK_DELAY_MS)
  if (scenario?.toUpperCase() === 'ERROR') {
    throw new Error('RECORD_SAVE_FAILED')
  }
  const saved = { ...record, savedAt: new Date().toISOString() }
  writeJourneyRecord(journeyId, saved)
  return saved
}

// M-1 '오늘의 추억' 미리보기용 동기 조회 (mock 전용)
// TODO(JRN-02/PHO): 실제 API가 생기면 M-1도 getJourneyRecord()처럼 비동기로 읽어요.
export function peekJourneyRecord(journeyId) {
  if (!journeyId) return null
  return readJourneyRecord(journeyId)
}
