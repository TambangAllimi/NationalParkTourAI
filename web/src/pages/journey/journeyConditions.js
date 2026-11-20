import { mapWalkLevelFromApi } from '../../api/sessionAdapters.js'
import { QUICK_ANSWER_OPTIONS } from '../refine/refineOptions.js'

/*
  실제 모드 B-1 · M-2 조건 요약 만들기 (서버 응답 → 화면 conditions · quickAnswers)

  결과 모양은 mock 모드 값(D-3 conditions + D-4 빠른 답변 글자)과 같아서
  buildConditionLabels · getInitialConditions를 그대로 써요.

  출처
  - Journey(JRN-02): transport, durationType (여행에 실제로 저장된 값)
  - 세션(SES-03):    companion, maxWalkLevel, availableTimeEnd, foodPref, travelStyle, restLevel
    D-4 빠른 답변은 서버에 따로 남지 않고 travelStyle 태그 · restLevel · foodPref로 바뀌어 저장돼요.
    그래서 빠른 답변 칩 대신 그 저장 값으로 칩을 만들어요.
*/
const MISSING_LABELS = {
  companion: '동반자',
  walkLevel: '보행량',
  availableTimeEnd: '귀가 희망 시각',
}

const REST_OFTEN_LABEL = QUICK_ANSWER_OPTIONS.find((option) => option.value === 'REST_OFTEN')?.label ?? '휴식은 자주'

function text(value) {
  return typeof value === 'string' && value.trim() ? value.trim() : null
}

// '사진 위주,경치는 한적' → ['사진 위주', '경치는 한적']
function splitTags(value) {
  return (text(value) ?? '')
    .split(',')
    .map((tag) => tag.trim())
    .filter(Boolean)
}

// '한식' → '한식 선호' ('한식 선호'처럼 이미 붙어 있으면 그대로)
function foodLabel(foodPref) {
  const food = text(foodPref)
  if (!food) return null
  return food.endsWith('선호') ? food : `${food} 선호`
}

// 세션이 이 Journey를 만든 세션이 맞는지 가볍게 확인해요 (주소를 잘못 고친 경우 등)
export function isSessionOfJourney(session, journey) {
  if (!session || !journey) return false
  if (session.durationType && journey.durationType && session.durationType !== journey.durationType) return false
  if (session.region && journey.region && session.region !== journey.region) return false
  return true
}

// Journey만 있을 때 (sessionId 모름 · 세션 조회 불가)
export function conditionsFromJourney(journey) {
  return {
    conditions: {
      companion: null,
      transport: journey?.transport ?? null,
      walkLevel: null,
      availableTimeEnd: '',
      durationType: journey?.durationType ?? null,
      foodRequest: '',
    },
    quickAnswers: [],
    missing: Object.values(MISSING_LABELS),
  }
}

// 세션 + Journey
export function conditionsFromSession(session, journey) {
  const conditions = {
    companion: text(session.companion),
    transport: journey?.transport ?? session.transport ?? null,
    walkLevel: mapWalkLevelFromApi(session.maxWalkLevel),
    availableTimeEnd: text(session.availableTimeEnd) ?? '',
    durationType: journey?.durationType ?? session.durationType ?? null,
    foodRequest: text(session.foodPref) ?? '',
  }
  const quickAnswers = [
    ...splitTags(session.travelStyle),
    session.restLevel === 'OFTEN' ? REST_OFTEN_LABEL : null,
    foodLabel(session.foodPref),
  ].filter(Boolean)
  const missing = Object.entries(MISSING_LABELS)
    .filter(([key]) => !conditions[key])
    .map(([, label]) => label)

  return { conditions, quickAnswers: [...new Set(quickAnswers)], missing }
}

// 값이 없는 항목 안내 한 줄
export function missingConditionNote(missing) {
  if (!missing?.length) return ''
  return `${missing.join('·')} 정보는 저장된 값이 없어요.`
}
