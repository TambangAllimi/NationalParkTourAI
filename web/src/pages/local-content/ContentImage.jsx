import { CATEGORY_META } from '../journey/journeyOptions.js'

/*
  지역 콘텐츠 대표 이미지. imageUrl이 없거나 못 불러오면 카테고리 아이콘 자리만 보여줘요.
  (B-2 카드와 B-3 바텀시트가 같이 써요)
*/
function hideOnError(event) {
  event.currentTarget.style.display = 'none'
}

function ContentImage({ imageUrl, category, className = '' }) {
  return (
    <div className={`lc-image ${className}`}>
      <span className="lc-image-fallback" aria-hidden="true">
        {CATEGORY_META[category]?.icon ?? '🏞'}
      </span>
      {imageUrl && <img src={imageUrl} alt="" onError={hideOnError} />}
    </div>
  )
}

export default ContentImage
