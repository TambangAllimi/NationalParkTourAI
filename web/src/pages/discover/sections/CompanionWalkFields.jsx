import { FormField, ChoiceGroup } from './FormParts.jsx'
import { COMPANION_OPTIONS, WALK_LEVEL_OPTIONS } from '../discoverOptions.js'

/*
  동행·보행 영역: 동반자, 보행량
  동반자 '단체'는 선택만 돼요. 단체 추가 입력(D-3c)은 보류예요.
*/

// 3. 동반자
export function CompanionField({ label, value, onChange }) {
  return (
    <FormField label={label}>
      <ChoiceGroup label={label} options={COMPANION_OPTIONS} value={value} onChange={onChange} />
    </FormField>
  )
}

// 6. 보행량 (4단계 동그라미 선택)
export function WalkLevelField({ label, value, onChange }) {
  return (
    <FormField label={label}>
      <div className="d3-steps" role="radiogroup" aria-label={label}>
        {WALK_LEVEL_OPTIONS.map((option) => {
          const selected = option.value === value

          return (
            <button
              key={option.value}
              type="button"
              role="radio"
              aria-checked={selected}
              className={`d3-step ${selected ? 'selected' : ''}`}
              onClick={() => onChange(option.value)}
            >
              <span className="d3-step-handle" />
              <span className="d3-step-label">{option.label}</span>
            </button>
          )
        })}
      </div>
    </FormField>
  )
}
