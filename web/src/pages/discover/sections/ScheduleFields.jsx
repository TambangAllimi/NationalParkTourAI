import Input from '../../../components/common/Input.jsx'
import { FormField, ChoiceGroup } from './FormParts.jsx'
import { DURATION_OPTIONS } from '../discoverOptions.js'

/*
  일정 영역: 날짜(+ 당일/1박 2일), 가용시간
*/

// 2. 날짜
export function DateField({ label, date, durationType, onDateChange, onDurationChange }) {
  return (
    <FormField label={label}>
      <Input type="date" value={date} onChange={(event) => onDateChange(event.target.value)} />
      <ChoiceGroup
        label="여행 기간"
        options={DURATION_OPTIONS}
        value={durationType}
        onChange={onDurationChange}
      />
    </FormField>
  )
}

// 5. 가용시간 (출발 시각 - 귀가 시각). error가 있으면 아래에 안내 문구를 보여줘요.
export function AvailableTimeField({ label, start, end, onStartChange, onEndChange, error }) {
  return (
    <FormField label={label}>
      <div className="d3-time-range">
        <label className="d3-time">
          <Input type="time" value={start} onChange={(event) => onStartChange(event.target.value)} />
          <span>출발</span>
        </label>
        <span className="d3-time-divider">-</span>
        <label className="d3-time">
          <Input type="time" value={end} onChange={(event) => onEndChange(event.target.value)} />
          <span>귀가</span>
        </label>
      </div>
      {error && (
        <p className="d3-field-error" role="alert">
          {error}
        </p>
      )}
    </FormField>
  )
}
