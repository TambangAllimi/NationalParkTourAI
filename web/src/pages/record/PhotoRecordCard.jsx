import { MATCH_LABELS, MATCH_STATUS, takenAtText } from './recordHelpers.js'

/*
  사진 한 장 카드: 이미지 · 촬영 시각 · 연결 장소 · 연결 상태 · [연결 수정]
  photo: recordHelpers.resolvePhoto() 결과 (status, stop, linked 포함)
*/
function PhotoRecordCard({ photo, onEditMatch, onRetryUpload, onRemoveFailed = null }) {
  const isUploading = photo.uploadStatus === 'UPLOADING'
  const isFailed = photo.uploadStatus === 'FAILED'

  return (
    <li className={`r1-photo-card is-${photo.status.toLowerCase()}`}>
      <div className="r1-photo-thumb">
        {photo.previewUrl ? (
          <img src={photo.previewUrl} alt={photo.stop ? `${photo.stop.name} 사진` : '여행 사진'} />
        ) : (
          <span className="r1-photo-sample">예시 사진</span>
        )}
        {isUploading && <span className="r1-photo-overlay">올리는 중…</span>}
        {isFailed && <span className="r1-photo-overlay is-failed">업로드 실패</span>}
      </div>

      <div className="r1-photo-info">
        <span className="r1-photo-time">{takenAtText(photo.takenAt)}</span>
        <span className="r1-photo-place">{photo.stop ? photo.stop.name : '연결된 장소 없음'}</span>
        <span className={`r1-match-badge is-${photo.status.toLowerCase()}`}>
          {MATCH_LABELS[photo.status] ?? MATCH_LABELS[MATCH_STATUS.NEEDS_CHECK]}
        </span>
        {photo.memo && <span className="r1-photo-memo-text">“{photo.memo}”</span>}
        {isFailed && photo.uploadError && <span className="r1-photo-fail-reason">{photo.uploadError}</span>}
        {isFailed ? (
          <>
            <button type="button" className="r1-photo-action" onClick={() => onRetryUpload(photo.id)}>
              다시 올리기
            </button>
            {onRemoveFailed && (
              <button type="button" className="r1-photo-action is-quiet" onClick={() => onRemoveFailed(photo.id)}>
                목록에서 빼기
              </button>
            )}
          </>
        ) : (
          <button
            type="button"
            className="r1-photo-action"
            onClick={() => onEditMatch(photo.id)}
            disabled={isUploading}
          >
            연결·메모 수정
          </button>
        )}
      </div>
    </li>
  )
}

export default PhotoRecordCard
