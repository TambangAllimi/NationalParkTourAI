import Badge from '../../components/common/Badge.jsx'
import { CATEGORY_META } from '../journey/journeyOptions.js'
import ContentImage from './ContentImage.jsx'
import { formatDistance, formatHours, formatTags } from './localContentOptions.js'

// B-2 콘텐츠 카드 한 장 (Figma Content card 11:1032). 카드 전체를 누르면 B-3가 열려요.
function LocalContentCard({ content, isAdded, onSelect }) {
  const distance = formatDistance(content.distanceFromAnchorM)

  return (
    <button type="button" className="b2-card" onClick={() => onSelect(content)}>
      <ContentImage imageUrl={content.imageUrl} category={content.category} className="b2-card-image" />

      <div className="b2-card-body">
        <div className="b2-card-name-row">
          <strong className="b2-card-name">{content.name}</strong>
          <Badge className="lc-category-badge">{CATEGORY_META[content.category]?.label}</Badge>
        </div>

        <div className="b2-card-info">
          {distance && <span>현재 Journey에서 {distance}</span>}
          {formatHours(content) && <span>{formatHours(content)}</span>}
          {content.tags && <span className="b2-card-tags">{formatTags(content.tags)}</span>}
        </div>

        <div className="b2-card-cta-row">
          <span className="b2-card-cta">상세 보기 →</span>
          {isAdded && <span className="b2-card-added">✓ Journey에 추가함</span>}
        </div>
      </div>
    </button>
  )
}

export default LocalContentCard
