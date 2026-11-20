import Button from '../../components/common/Button.jsx'

/*
  M-1 오늘의 추억 (Figma 2038:122)
  사진 미리보기 3칸 + '사진 추가'

  - '사진 추가'를 누르면 R-1 여행 중 기록 모드(/journey/:journeyId/record)로 이동해요.
    사진 추가는 여행 종료와 상관없어요(누른다고 여행이 끝나지 않아요).
  - photos: mock은 R-1 기록 store 사진, 실제 모드는 서버에 저장된 사진(PHO-05, fileUrl). 앞의 3장만 미리 보여줘요.
  - status: 실제 모드 사진 목록 상태 'loading' | 'ready' | 'error' (mock은 'ready')
    불러오는 중 · 실패를 '사진 없음'으로 보이지 않게 따로 안내하고, 실패하면 onRetry로 다시 불러요.
  - onAddPhoto가 없으면(여행 종료 뒤) 버튼을 숨겨요.
*/
const PREVIEW_COUNT = 3

function MemorySection({ photos = [], status = 'ready', onRetry, onAddPhoto }) {
  const previews = photos.slice(0, PREVIEW_COUNT)
  const emptySlots = PREVIEW_COUNT - previews.length

  return (
    <section className="m1-memory" aria-label="오늘의 추억">
      <h2 className="m1-section-title">오늘의 추억</h2>
      <div className="m1-photo-grid">
        {previews.map((photo) => (
          <span key={photo.id} className="m1-photo-slot is-filled">
            {photo.previewUrl ? (
              <img src={photo.previewUrl} alt="" />
            ) : (
              <span className="m1-photo-sample">예시 사진</span>
            )}
          </span>
        ))}
        {Array.from({ length: emptySlots }, (_, index) => (
          <span key={`empty-${index}`} className="m1-photo-slot" aria-hidden="true" />
        ))}
      </div>
      {status === 'loading' && <p className="m1-photo-count">사진을 불러오는 중이에요.</p>}
      {status === 'error' && (
        <p className="m1-photo-count">
          사진을 불러오지 못했어요.{' '}
          <button type="button" className="m1-photo-retry" onClick={onRetry}>
            다시 시도
          </button>
        </p>
      )}
      {status === 'ready' && photos.length > 0 && <p className="m1-photo-count">사진 {photos.length}장 기록됨</p>}
      {onAddPhoto && (
        <Button variant="secondary" onClick={onAddPhoto}>
          사진 추가
        </Button>
      )}
    </section>
  )
}

export default MemorySection
