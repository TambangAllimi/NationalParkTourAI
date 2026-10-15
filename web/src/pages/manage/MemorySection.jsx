import Button from '../../components/common/Button.jsx'

/*
  M-1 오늘의 추억 (Figma 2038:122)
  사진 미리보기 3칸 + '사진 추가'

  TODO: R-1 여행 중 기록 모드가 생기면 onAddPhoto에서 R-1로 이동하거나
  PHO-01(POST /api/v1/journeys/{id}/photos)로 사진을 올려요. 지금은 안내만 보여줘요.
  사진 추가는 여행 종료와 상관없어요(누른다고 여행이 끝나지 않아요).
*/
function MemorySection({ onAddPhoto }) {
  return (
    <section className="m1-memory" aria-label="오늘의 추억">
      <h2 className="m1-section-title">오늘의 추억</h2>
      <div className="m1-photo-grid" aria-hidden="true">
        <span className="m1-photo-slot" />
        <span className="m1-photo-slot" />
        <span className="m1-photo-slot" />
      </div>
      <Button variant="secondary" onClick={onAddPhoto}>
        사진 추가
      </Button>
    </section>
  )
}

export default MemorySection
