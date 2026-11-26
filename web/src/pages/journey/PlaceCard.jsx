import { CategoryBadge, SourceBadge } from './PlaceBadges.jsx'
import { formatTime } from './journeyRoute.js'

/*
  일정표 장소 카드 한 장 (Figma Place card 13:55)
  item: JourneyItemResponseDto
  reasonStatus: Journey의 추천 이유 생성 상태 (PENDING / DONE / FAILED)
*/
function PlaceCard({ item, reasonStatus, onOpenReason }) {
  const isLodging = item.category === 'LODGING'
  const start = formatTime(item.arrivalTime)
  const end = formatTime(item.departureTime)
  const endsNextDay = item.departureTime?.slice(0, 10) !== item.arrivalTime?.slice(0, 10)

  return (
    <article className="b1-place-card">
      <div className="b1-place-header">
        <h3 className="b1-place-name">{item.placeName}</h3>
        <SourceBadge source={item.source} onClick={() => onOpenReason(item)} />
      </div>

      <p className="b1-place-time">
        {isLodging
          ? `체크인 ${start} · 체크아웃 ${endsNextDay ? '다음 날 ' : ''}${end}`
          : `${start} – ${end}${item.durationMin ? ` · 체류 약 ${item.durationMin}분` : ''}`}
      </p>

      <div className="b1-place-badges">
        <CategoryBadge category={item.category} />
      </div>

      {item.recommendReason && <p className="b1-place-reason">{item.recommendReason}</p>}

      <ReasonLink item={item} reasonStatus={reasonStatus} onOpen={() => onOpenReason(item)} />
    </article>
  )
}

// 추천 이유가 아직 없으면 '준비 중', 생성 실패면 출처만 볼 수 있게 해요. (기능 정의서 B-1)
function ReasonLink({ item, reasonStatus, onOpen }) {
  if (!item.recommendReason && reasonStatus === 'PENDING') {
    return <p className="b1-place-pending">준비 중 . . .</p>
  }

  return (
    <button type="button" className="b1-place-link" onClick={onOpen}>
      {item.recommendReason ? '추천 이유·정보출처 확인하기 →' : '정보출처 확인하기 →'}
    </button>
  )
}

export default PlaceCard
