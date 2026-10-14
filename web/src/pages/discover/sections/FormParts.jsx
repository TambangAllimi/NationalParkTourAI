import Chip from '../../../components/common/Chip.jsx'

/*
  D-3 섹션들이 같이 쓰는 작은 조각이에요.
  - FormField: 초록 라벨 + 입력 영역 한 묶음
    (글자 입력칸 하나만 있을 때는 asLabel로 <label>을 써서 라벨과 입력칸을 연결해요)
  - ChoiceGroup: 공통 Chip을 여러 개 늘어놓은 단일 선택 그룹
*/

export function FormField({ label, children, className = '', asLabel = false }) {
  const Wrapper = asLabel ? 'label' : 'div'

  return (
    <Wrapper className={`d3-field ${className}`}>
      <span className="d3-field-label">{label}</span>
      {children}
    </Wrapper>
  )
}

export function ChoiceGroup({ options, value, onChange, label }) {
  return (
    <div className="d3-choices" role="group" aria-label={label}>
      {options.map((option) => (
        <Chip
          key={option.label}
          selected={option.value === value}
          onClick={() => onChange(option.value)}
        >
          {option.label}
        </Chip>
      ))}
    </div>
  )
}
