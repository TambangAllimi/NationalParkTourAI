import { FormField, ChoiceGroup } from './FormParts.jsx'
import {
  DURATION_OPTIONS,
  ACCOMMODATION_NEEDED_OPTIONS,
  ACCOMMODATION_TYPE_OPTIONS,
} from '../discoverOptions.js'

/*
  9. 숙박 (D-3b)
  - 당일 / 1박 2일 칩은 '2. 날짜'의 칩과 같은 값(durationType)을 바꿔요.
  - 1박 2일일 때만 '숙박이 필요하신가요?' 상자가 보여요.
  - '필요해요'를 골랐을 때만 숙박 유형이 보여요.
*/
function LodgingSection({
  label,
  durationType,
  onDurationChange,
  accommodationNeeded,
  accommodationType,
  onNeededChange,
  onTypeChange,
}) {
  const isOneNight = durationType === 'ONE_NIGHT'

  return (
    <FormField label={label}>
      <ChoiceGroup
        label="여행 기간"
        options={DURATION_OPTIONS}
        value={durationType}
        onChange={onDurationChange}
      />

      {isOneNight && (
        <div className="d3-lodging-box">
          <p className="d3-lodging-question">숙박이 필요하신가요?</p>

          <ChoiceGroup
            label="숙박 필요 여부"
            options={ACCOMMODATION_NEEDED_OPTIONS}
            value={accommodationNeeded}
            onChange={onNeededChange}
          />

          {accommodationNeeded && (
            <FormField label="숙박 유형">
              <ChoiceGroup
                label="숙박 유형"
                options={ACCOMMODATION_TYPE_OPTIONS}
                value={accommodationType}
                onChange={onTypeChange}
              />
            </FormField>
          )}
        </div>
      )}
    </FormField>
  )
}

export default LodgingSection
