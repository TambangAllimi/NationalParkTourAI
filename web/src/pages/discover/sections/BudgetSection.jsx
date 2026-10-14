import Input from '../../../components/common/Input.jsx'
import { FormField, ChoiceGroup } from './FormParts.jsx'
import { BUDGET_RANGE_OPTIONS } from '../discoverOptions.js'

/*
  8. 예산 입력 (D-3a)
  구간 칩 / 직접 입력 / '지금은 정하지 않을래요' 중 하나만 선택돼요.
*/
function BudgetSection({ label, budget, onRangeSelect, onAmountChange, onSkip }) {
  return (
    <FormField label={label} className="d3-budget">
      <p className="d3-question">이번 여행, 1인당 예상 예산은 어느 정도인가요?</p>

      <ChoiceGroup
        label="예산 구간"
        options={BUDGET_RANGE_OPTIONS}
        value={budget.range}
        onChange={onRangeSelect}
      />

      <FormField label="직접 입력 (원)" asLabel>
        <Input
          value={budget.amount}
          placeholder="예) 150000"
          onChange={(event) => onAmountChange(event.target.value)}
        />
      </FormField>

      <button
        type="button"
        className={`d3-skip-button ${budget.skipped ? 'selected' : ''}`}
        aria-pressed={budget.skipped}
        onClick={onSkip}
      >
        지금은 정하지 않을래요
      </button>
    </FormField>
  )
}

export default BudgetSection
