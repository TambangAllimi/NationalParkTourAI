import { useRef } from 'react'

import PhotoRecordCard from './PhotoRecordCard.jsx'
import { takenAtText } from './recordHelpers.js'

/*
  장소별 사진 기록 + 사진 추가
  - 연결된 사진은 실제 방문 장소별로 묶어요 (Figma: 📍 장소 · 촬영 시각 · 사진 칸)
  - 연결이 안 된 사진(연결 확인 필요·미연결·업로드 실패)은 아래 '연결이 필요한 사진'에 모아요
  - 사진 추가: input type="file" multiple (서버 업로드 없음, 브라우저 미리보기만)

  props
  - groups / unlinked: recordHelpers.groupPhotos() 결과
  - uploading: 업로드 진행 중
  - error: 업로드 실패 문구 / note: 업로드 뒤 안내(자동 연결 실패 등)
  - loadState: 실제 모드 서버 사진 목록 { status: 'loading' | 'ready' | 'error', onRetry } (mock은 null)
  - canAdd: 사진 추가 가능 여부 (실제 모드는 목록을 받은 뒤에만)
  - accept: 고를 수 있는 파일 형식
  - onAddFiles(files) / onEditMatch(photoId) / onRetryUpload(photoId) / onRemoveFailed(photoId | 없음)
*/
function PhotoRecordSection({
  groups,
  unlinked,
  uploading,
  error,
  note = '',
  loadState = null,
  canAdd = true,
  accept = 'image/*',
  onAddFiles,
  onEditMatch,
  onRetryUpload,
  onRemoveFailed = null,
}) {
  const inputRef = useRef(null)
  const isEmpty = groups.length === 0 && unlinked.length === 0
  const listStatus = loadState?.status ?? 'ready'

  const handleChange = (event) => {
    const files = Array.from(event.target.files ?? [])
    if (files.length > 0) onAddFiles(files)
    // 같은 사진을 다시 골라도 change가 일어나게 비워요
    event.target.value = ''
  }

  return (
    <section className="r1-section" aria-labelledby="r1-photo-title">
      <div className="r1-section-head">
        <h2 id="r1-photo-title" className="r1-section-title">
          <span aria-hidden="true">📷</span> 사진 기록
        </h2>
        <button
          type="button"
          className="r1-add-photo"
          onClick={() => inputRef.current?.click()}
          disabled={uploading || !canAdd}
        >
          {uploading ? '올리는 중…' : '+ 사진 추가'}
        </button>
        <input
          ref={inputRef}
          className="r1-file-input"
          type="file"
          accept={accept}
          multiple
          onChange={handleChange}
          aria-label="사진 고르기"
        />
      </div>

      {error && (
        <p className="r1-error" role="alert">
          {error}
        </p>
      )}

      {note && (
        <p className="r1-note" role="status">
          {note}
        </p>
      )}

      {listStatus === 'loading' && <p className="r1-empty">사진을 불러오는 중이에요.</p>}
      {listStatus === 'error' && (
        <div className="r1-load-error">
          <p className="r1-empty">사진을 불러오지 못했어요.</p>
          <button type="button" className="b1-plain-button" onClick={loadState.onRetry}>
            다시 시도
          </button>
        </div>
      )}

      {listStatus === 'ready' && isEmpty && (
        <p className="r1-empty">아직 사진이 없어요. 사진을 추가하면 방문한 장소와 연결할 수 있어요.</p>
      )}

      {groups.map(({ stop, photos }) => (
        <div key={stop.key} className="r1-place-group">
          <div className="r1-place-head">
            <strong className="r1-place-name">📍 {stop.name}</strong>
            <span className="r1-place-sub">
              {takenAtText(photos.find((photo) => photo.takenAt)?.takenAt ?? null)} · 사진 {photos.length}장
            </span>
          </div>
          <ul className="r1-photo-grid">
            {photos.map((photo) => (
              <PhotoRecordCard
                key={photo.id}
                photo={photo}
                onEditMatch={onEditMatch}
                onRetryUpload={onRetryUpload}
                onRemoveFailed={onRemoveFailed}
              />
            ))}
          </ul>
        </div>
      ))}

      {unlinked.length > 0 && (
        <div className="r1-place-group is-unlinked">
          <div className="r1-place-head">
            <strong className="r1-place-name">연결이 필요한 사진</strong>
            <span className="r1-place-sub">자동으로 연결되지 않은 사진이에요. 방문한 장소를 직접 골라 주세요.</span>
          </div>
          <ul className="r1-photo-grid">
            {unlinked.map((photo) => (
              <PhotoRecordCard
                key={photo.id}
                photo={photo}
                onEditMatch={onEditMatch}
                onRetryUpload={onRetryUpload}
                onRemoveFailed={onRemoveFailed}
              />
            ))}
          </ul>
        </div>
      )}
    </section>
  )
}

export default PhotoRecordSection
