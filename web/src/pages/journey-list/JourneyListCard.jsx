import Badge from '../../components/common/Badge.jsx'
import { STATUS_LABELS } from './journeyListOptions.js'
import { cardActionLabel, dateText, regionText, summaryText } from './journeyListHelpers.js'

/*
  R-3 Journey 카드 (Figma 34:747: 상태 배지 · 제목 · 권역·날짜 · [이어보기])
  카드 전체를 눌러도, 아래 버튼을 눌러도 같은 곳으로 가요.
  TODO(데이터 확인): Figma의 '생성일: 3일 전'은 목록 데이터에 생성일이 없어 보여주지 않아요.
*/
function JourneyListCard({ journey, onOpen }) {
  const statusClass = journey.status.toLowerCase().replace('_', '-')
  return (
    <li className="r3-card">
      <button type="button" className="r3-card-main" onClick={() => onOpen(journey)}>
        <Badge className={`r3-status is-${statusClass}`}>{STATUS_LABELS[journey.status]}</Badge>
        <strong className="r3-card-title">{journey.title}</strong>
        <span className="r3-card-meta">{regionText(journey.region)}</span>
        <span className="r3-card-meta">{dateText(journey)}</span>
        <span className="r3-card-summary">{summaryText(journey)}</span>
      </button>
      <button type="button" className="r3-card-action" onClick={() => onOpen(journey)}>
        {cardActionLabel(journey)}
      </button>
    </li>
  )
}

export default JourneyListCard
