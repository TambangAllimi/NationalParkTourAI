import Chip from '../../components/common/Chip.jsx'
import Input from '../../components/common/Input.jsx'
import { WALK_LEVEL_OPTIONS } from '../discover/discoverOptions.js'
import { formatTime } from '../journey/journeyRoute.js'
import { CONDITION_FIELDS, FOOD_REQUEST_MAX, formatConditionValue } from './conditionEdit.js'

/*
  M-2 조건 일부 수정 (접힌 영역 '여행 조건을 바꾸고 싶다면')
  D-3 전체 폼이 아니라 보행 선호 · 음식 요청 · 집 도착 희망 시각만 고쳐요.

  props
  - open, onToggle(open): 접기·펼치기 (단계를 오가도 열린 상태를 기억하려고 화면이 들고 있어요)
  - original: 원래 조건 (B-1에서 받은 값)
  - draft: 수정 중인 조건
  - changedKeys: 바뀐 항목 key 목록 → 주황 표시
  - error: 집 도착 희망 시각 오류 문구
  - editedReturn: 지금 수정본의 예상 귀가 시각 (희망 시각보다 늦으면 안내)
  - onChange(key, value)
*/
function ConditionEditPanel({ open, onToggle, original, draft, changedKeys, error, editedReturn, onChange }) {
  const changed = (key) => changedKeys.includes(key)
  const returnTime = formatTime(editedReturn)
  const isLate = Boolean(draft.availableTimeEnd && returnTime && returnTime > draft.availableTimeEnd)

  return (
    <details
      className={`m2-condition-edit${changedKeys.length > 0 ? ' is-changed' : ''}`}
      open={open}
      onToggle={(event) => onToggle(event.currentTarget.open)}
    >
      <summary className="m2-condition-edit-summary">
        여행 조건을 바꾸고 싶다면
        {changedKeys.length > 0 && <span className="m2-mark">조건 변경 {changedKeys.length}</span>}
      </summary>

      <div className="m2-condition-body">
        <p className="m2-condition-edit-text">
          보행 선호 · 음식 요청 · 집 도착 희망 시각만 여기서 바꿀 수 있어요. 동반자 · 날짜 · 숙박 · 예산을 바꾸려면 조건 입력(D-3)부터 다시 해야 해요.
        </p>

        {/* 보행 선호 */}
        <div className={`m2-condition-field${changed('walkLevel') ? ' is-changed' : ''}`}>
          <span className="m2-condition-label">{CONDITION_FIELDS.walkLevel}</span>
          <div className="m2-condition-chips" role="group" aria-label={CONDITION_FIELDS.walkLevel}>
            {WALK_LEVEL_OPTIONS.map((option) => (
              <Chip
                key={option.value}
                selected={draft.walkLevel === option.value}
                onClick={() => onChange('walkLevel', option.value)}
              >
                {option.label}
              </Chip>
            ))}
          </div>
          <OriginalValue show={changed('walkLevel')} text={formatConditionValue('walkLevel', original.walkLevel)} />
        </div>

        {/* 음식 요청 */}
        <label className={`m2-condition-field${changed('foodRequest') ? ' is-changed' : ''}`}>
          <span className="m2-condition-label">{CONDITION_FIELDS.foodRequest}</span>
          <Input
            value={draft.foodRequest}
            placeholder="예: 점심 한식, 매운 음식 빼고"
            onChange={(event) => onChange('foodRequest', event.target.value.slice(0, FOOD_REQUEST_MAX))}
          />
          <OriginalValue show={changed('foodRequest')} text={formatConditionValue('foodRequest', original.foodRequest)} />
        </label>

        {/* 집 도착 희망 시각 */}
        <label className={`m2-condition-field${changed('availableTimeEnd') ? ' is-changed' : ''}`}>
          <span className="m2-condition-label">{CONDITION_FIELDS.availableTimeEnd}</span>
          <Input
            type="time"
            value={draft.availableTimeEnd}
            onChange={(event) => onChange('availableTimeEnd', event.target.value)}
          />
          <OriginalValue
            show={changed('availableTimeEnd')}
            text={formatConditionValue('availableTimeEnd', original.availableTimeEnd)}
          />
          {error && (
            <span className="m2-condition-error" role="alert">
              {error}
            </span>
          )}
          {!error && isLate && (
            <span className="m2-condition-warning">
              지금 수정한 일정의 예상 귀가({returnTime})가 희망 시각보다 늦어요.
            </span>
          )}
        </label>

        <p className="m2-condition-note">
          바꾼 조건은 '변경사항 확인' 후 적용할 때 함께 반영돼요. 보행·음식 조건에 맞춘 일정 재계산은 서버 연결(EDT-01) 후에 보여줄 수 있어요.
        </p>
      </div>
    </details>
  )
}

function OriginalValue({ show, text }) {
  if (!show) return null
  return <span className="m2-condition-original">원래 · {text}</span>
}

export default ConditionEditPanel
