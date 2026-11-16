import Badge from '../../components/common/Badge.jsx'
import { CATEGORY_META, getSourceMeta } from './journeyOptions.js'

/*
  B-4 카테고리 배지와 B-1a 출처 배지는 서로 다른 정보라 컴포넌트를 나눠 뒀어요.
  - CategoryBadge: 장소 성격 (탐방·음식·관광·체험·숙박·상권)
  - SourceBadge: 정보 출처 (공식정보 / 참고정보). 누르면 추천 근거(M-5)로 가요.
*/
export function CategoryBadge({ category }) {
  const meta = CATEGORY_META[category]
  if (!meta) return null

  return (
    <Badge className="b1-category-badge">
      <span className="b1-badge-icon" aria-hidden="true">{meta.icon}</span>
      {meta.label}
    </Badge>
  )
}

export function SourceBadge({ source, onClick }) {
  const meta = getSourceMeta(source)

  return (
    <button
      type="button"
      className={`b1-source-badge ${meta.className}`}
      onClick={onClick}
      aria-label={`${meta.label} · 정보출처 보기`}
    >
      <span className="b1-badge-icon" aria-hidden="true">ⓘ</span>
      {meta.label}
      <span aria-hidden="true">›</span>
    </button>
  )
}
