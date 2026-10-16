/*
  R-2 실제 방문 사진 (R-1에서 방문 장소에 연결한 사진만)
  미연결·확인 필요·업로드 실패 사진은 storyHelpers.getStoryPhotos에서 이미 빠져요.
  사진이 없으면 빈 칸을 만들지 않고 한 줄 안내만 보여줘요.
*/
function StoryPhotoStrip({ photos }) {
  return (
    <section className="r2-section" aria-labelledby="r2-photo-title">
      <h2 id="r2-photo-title" className="r2-section-title">
        실제 방문 사진
      </h2>
      {photos.length === 0 ? (
        <p className="r2-empty">연결된 사진이 없어요.</p>
      ) : (
        <ul className="r2-photo-strip">
          {photos.map((photo) => (
            <li key={photo.id} className="r2-photo">
              <span className="r2-photo-thumb">
                {photo.previewUrl ? (
                  <img src={photo.previewUrl} alt={`${photo.placeName}에서 남긴 사진`} />
                ) : (
                  <span className="r2-photo-sample">예시 사진</span>
                )}
              </span>
              <span className="r2-photo-place">{photo.placeName}</span>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

export default StoryPhotoStrip
