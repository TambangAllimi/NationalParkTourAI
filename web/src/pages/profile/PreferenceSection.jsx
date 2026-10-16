import Chip from '../../components/common/Chip.jsx'
import { hasProfileValue } from './profileHelpers.js'
import { PROFILE_COPY } from './profileOptions.js'

/*
  취향 섹션 하나 (체력 수준 / 여행 성향 / 음식 취향 / 관심사 / 이동 선호)
  공통 Chip을 그대로 써요. 고른 값이 없으면 '아직 없음'을 같이 보여줘요(USR-02 null 안내).
*/
function PreferenceSection({ section, profile, onToggle }) {
  const selectedCount = section.options.filter((option) => hasProfileValue(profile, section.field, option.value)).length
  const titleId = `r4-pref-${section.field}`
  return (
    <section className="r4-pref" aria-labelledby={titleId}>
      <h3 className="r4-pref-title" id={titleId}>
        <span aria-hidden="true">{section.icon}</span> {section.title}
        {section.multiple && <span className="r4-pref-hint">여러 개 고를 수 있어요</span>}
        {selectedCount === 0 && <span className="r4-pref-empty">{PROFILE_COPY.notSet}</span>}
      </h3>
      <div className="r4-chips">
        {section.options.map((option) => (
          <Chip
            key={option.value}
            selected={hasProfileValue(profile, section.field, option.value)}
            onClick={() => onToggle(section.field, option.value)}
          >
            {option.label}
          </Chip>
        ))}
      </div>
    </section>
  )
}

export default PreferenceSection
