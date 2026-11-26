import { readJourneyRecord, writeJourneyRecord } from '../mocks/data/journeyRecords.js'
import { USE_MOCK_API, apiRequest } from './apiClient.js'
import { ensureGuestSession } from './authApi.js'

/*
  R-1 오늘의 여행기록 사진 API (VITE_USE_MSW로 mock / 실제 전환, 2026-11-19)

  실제 모드 — 서버 PhotoController (docs/contracts/photo.*.json)
  - PHO-05 사진 목록    GET   /api/v1/journeys/{id}/photos              → PhotoResponseDto[] (읽기만, 매칭 안 함)
           ※ develop에는 없고 feature/server-photo-list 브랜치에 추가한 API예요.
  - PHO-01 사진 업로드  POST  /api/v1/journeys/{id}/photos              multipart: file (jpg·jpeg·png, 10MB 이하) → 201 사진 1장
  - PHO-02 자동 매칭    POST  /api/v1/journeys/{id}/photos/auto-match   본문 없음 → 사진 전체 (업로드가 성공한 뒤에만 불러요)
  - PHO-03 수동 연결    PUT   /api/v1/photos/{photoId}/match            { journeyItemId } → 사진 (MANUAL)
  - PHO-04 사진 메모    PATCH /api/v1/photos/{photoId}/memo             { memo: 문자열 | null } → 사진
  PhotoResponseDto { photoId, journeyId, journeyItemId, fileUrl, takenAt, gpsAvailable, matchStatus(AUTO|MANUAL|UNMATCHED), memo, createdAt }
  → toPhotoView()로 화면 모양으로 바꿔요. 사진 삭제 · 연결 해제 API는 서버에 없어요(화면에서도 성공처럼 보이지 않게 막아요).

  아래 설명은 mock 모드 기준이에요.

  R-1 오늘의 여행기록 API 자리 (mock: 서버 업로드·자동 매칭 없음)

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

// 실제 모드에서 고를 수 있는 사진 형식 (서버는 파일 이름 확장자 jpg·jpeg·png만 받아요)
export const SERVER_PHOTO_ACCEPT = '.jpg,.jpeg,.png,image/jpeg,image/png'
// 사진 메모 최대 글자 수 (서버 PhotoService.MEMO_MAX_LENGTH)
export const PHOTO_MEMO_MAX = 255
// 연결 해제 API가 없어서 실제 모드에서는 '미연결로 두기'를 저장할 수 없어요
export const CAN_UNLINK_PHOTO = USE_MOCK_API

const SERVER_MATCH_STATUS = { AUTO: 'MATCHED', MANUAL: 'MANUAL', UNMATCHED: 'NEEDS_CHECK' }

const journeyPhotosPath = (journeyId, suffix = '') =>
  `/api/v1/journeys/${encodeURIComponent(journeyId)}/photos${suffix}`
const photoPath = (photoId, suffix) => `/api/v1/photos/${encodeURIComponent(photoId)}${suffix}`

// '2026-10-17T00:40:00Z' 같은 서버 시각 → 한국 시각 '2026-10-17T09:40:00+09:00' (화면 helper가 문자열을 잘라 써요)
export function toKstIso(dateTime) {
  if (!dateTime) return null
  const time = Date.parse(dateTime)
  if (Number.isNaN(time)) return null
  return `${new Date(time + 9 * 60 * 60 * 1000).toISOString().slice(0, 19)}+09:00`
}

// 서버 사진 → 화면 사진 모양 (mocks/data/journeyRecords.js의 photo 모양과 같은 키 + 서버 값)
export function toPhotoView(dto) {
  return {
    id: dto.photoId,
    photoId: dto.photoId,
    journeyId: dto.journeyId ?? null,
    previewUrl: dto.fileUrl ?? null, // 서버에 저장된 이미지 주소 (/uploads/photos/...)
    takenAt: toKstIso(dto.takenAt),
    journeyItemId: dto.journeyItemId ?? null,
    matchStatus: SERVER_MATCH_STATUS[dto.matchStatus] ?? 'NEEDS_CHECK',
    matchMethod: dto.matchStatus === 'AUTO' ? 'AUTO' : dto.matchStatus === 'MANUAL' ? 'MANUAL' : null,
    memo: dto.memo ?? '',
    gpsAvailable: Boolean(dto.gpsAvailable),
    uploadStatus: 'DONE',
    isSample: false,
    saved: true, // 서버에 저장된 사진
  }
}

const toPhotoList = (list) => (Array.isArray(list) ? list.map(toPhotoView) : [])

/*
  사진 목록 (R-1 · M-1 · R-2 공통)
  - 실제: PHO-05 GET. 자동 매칭(PHO-02)처럼 값을 바꾸는 API를 조회용으로 부르지 않아요.
  - mock: R-1 임시 보관함의 사진 (복사본)
*/
export async function listJourneyPhotos(journeyId, { signal } = {}) {
  if (!USE_MOCK_API) {
    await ensureGuestSession()
    return toPhotoList(await apiRequest(journeyPhotosPath(journeyId), { signal }))
  }
  return readJourneyRecord(journeyId).photos.map((photo) => ({ ...photo }))
}

// 실제 PHO-01: 사진 한 장 업로드 → 서버에 저장된 사진 (서버 photoId · fileUrl · EXIF 촬영 시각)
export async function uploadServerPhoto(journeyId, file) {
  await ensureGuestSession()
  const form = new FormData()
  form.append('file', file, file.name)
  return toPhotoView(await apiRequest(journeyPhotosPath(journeyId), { method: 'POST', body: form }))
}

// 실제 PHO-02: 업로드 성공 뒤 자동 연결 → 이 여행의 사진 전체
export async function autoMatchServerPhotos(journeyId) {
  await ensureGuestSession()
  return toPhotoList(await apiRequest(journeyPhotosPath(journeyId, '/auto-match'), { method: 'POST' }))
}

// 사진 메모 (PHO-04). 빈 글은 null로 지워요. mock은 그대로 돌려줘요(화면이 임시 보관함에 반영).
export async function updateJourneyPhotoMemo(photoId, memo) {
  const value = memo.trim() === '' ? null : memo
  if (!USE_MOCK_API) {
    await ensureGuestSession()
    return toPhotoView(await apiRequest(photoPath(photoId, '/memo'), { method: 'PATCH', body: { memo: value } }))
  }
  await wait(300)
  return { photoId, memo: value ?? '' }
}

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

// 사진 수동 연결 (PHO-03). journeyItemId가 null이면 '미연결로 두기'(mock만. 서버에는 연결 해제 API가 없어요)
export async function matchJourneyPhoto(photoId, journeyItemId) {
  if (!USE_MOCK_API) {
    if (journeyItemId == null) throw new Error('PHOTO_UNLINK_NOT_SUPPORTED')
    await ensureGuestSession()
    return toPhotoView(await apiRequest(photoPath(photoId, '/match'), { method: 'PUT', body: { journeyItemId } }))
  }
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

// M-1 '오늘의 추억' 미리보기용 동기 조회 (mock 전용. 실제 모드는 useJourneyPhotos → listJourneyPhotos)
export function peekJourneyRecord(journeyId) {
  if (!journeyId) return null
  return readJourneyRecord(journeyId)
}
