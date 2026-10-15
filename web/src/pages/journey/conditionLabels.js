import { TRANSPORT_OPTIONS } from '../discover/discoverOptions.js'
import { WALK_LEVEL_SUMMARY } from '../refine/refineOptions.js'

/*
  조건 요약 칩 문구 만들기 (Figma B-1: 부모님 · 자차 · 가벼운 보행 · 한식 선호 · 20시 이전 귀가)
  conditions: D-3 입력값(useTripConditions의 conditions)
  quickAnswers: D-4에서 고른 빠른 답변
*/
export function buildConditionLabels(conditions, quickAnswers = []) {
  if (!conditions) return []

  const transport = TRANSPORT_OPTIONS.find((option) => option.value === conditions.transport)

  return [
    conditions.companion,
    transport?.label,
    WALK_LEVEL_SUMMARY[conditions.walkLevel],
    ...quickAnswers,
    formatReturnBy(conditions.availableTimeEnd),
  ].filter(Boolean)
}

// '20:00' → '20시 이전 귀가', '20:30' → '20:30 이전 귀가'
function formatReturnBy(time) {
  if (!time) return null
  const [hours, minutes] = time.split(':')
  return minutes === '00' ? `${Number(hours)}시 이전 귀가` : `${time} 이전 귀가`
}
