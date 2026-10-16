import Button from '../../components/common/Button.jsx'

/*
  M-1 오늘의 추억 (Figma 2038:122)
  사진 미리보기 3칸 + '사진 추가'

  - '사진 추가'를 누르면 R-1 여행 중 기록 모드(/journey/:journeyId/record)로 이동해요.
    사진 추가는 여행 종료와 상관없어요(누른다고 여행이 끝나지 않아요).
  - photos는 R-1 기록 store(mock)에 저장된 사진이에요. 앞의 3장만 미리 보여줘요.
  - onAddPhoto가 없으면(여행 종료 뒤) 버튼을 숨겨요.
  TODO(PHO-01): 실제 업로드가 생기면 서버 사진 URL을 보여줘요.
*/
const PREVIEW_COUNT = 3

function MemorySection({ photos = [], onAddPhoto }) {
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
      {photos.length > 0 && <p className="m1-photo-count">사진 {photos.length}장 기록됨</p>}
      {onAddPhoto && (
        <Button variant="secondary" onClick={onAddPhoto}>
          사진 추가
        </Button>
      )}
    </section>
  )
}

export default MemorySection
