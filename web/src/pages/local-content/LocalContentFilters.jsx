import Chip from '../../components/common/Chip.jsx'
import { CATEGORY_OPTIONS, LINKED_FILTER_OPTIONS } from './localContentOptions.js'

/*
  B-2 위쪽: 현재 권역 + 카테고리 탭 + DISCOVER 조건 연계 필터
  선택값은 화면(LocalContentPage)이 들고 있고, 여기서는 그리기만 해요.
*/
function LocalContentFilters({ areaName, category, onCategoryChange, filters, onFilterToggle }) {
  return (
    <section className="b2-filters">
      <div className="b2-area">
        <span className="b2-area-label">현재 권역</span>
        <strong className="b2-area-name">{areaName}</strong>
      </div>

      <div className="b2-chips b2-category-chips" role="group" aria-label="카테고리">
        {CATEGORY_OPTIONS.map((option) => (
          <Chip
            key={option.value}
            selected={category === option.value}
            // 이미 고른 탭을 다시 눌러도 그대로 유지돼요.
            onClick={() => onCategoryChange(option.value)}
          >
            {option.label}
          </Chip>
        ))}
      </div>

      <div className="b2-linked">
        <span className="b2-linked-title">DISCOVER 조건 연계</span>
        <div className="b2-chips" role="group" aria-label="조건 연계 필터">
          {LINKED_FILTER_OPTIONS.map((option) => (
            <Chip
              key={option.value}
              selected={filters.includes(option.value)}
              onClick={() => onFilterToggle(option.value)}
            >
              {option.label}
            </Chip>
          ))}
        </div>
      </div>
    </section>
  )
}

export default LocalContentFilters
