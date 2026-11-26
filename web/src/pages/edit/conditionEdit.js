import { WALK_LEVEL_OPTIONS } from '../discover/discoverOptions.js'
import { QUICK_ANSWER_OPTIONS } from '../refine/refineOptions.js'

/*
  M-2에서 제한적으로 고칠 수 있는 조건 (기능 정의서 M-2)
  - 보행 선호 (walkLevel)       ← D-3 보행량
  - 음식 요청 (foodRequest)     ← D-4 빠른 답변 중 음식 칩(target: foodPref)
  - 집 도착 희망 시각 (availableTimeEnd) ← D-3 가용시간 '귀가'

  숙박 · 날짜 · 동반자 같은 나머지 조건은 여기서 고치지 않아요(D-3 전체 재입력 아님).

  장소 편집과 똑같이 원래 조건은 그대로 두고, 바꾼 값은 조건 draft에만 담아요.
  '처음으로 되돌리기'를 누르면 원래 조건으로 돌아가요.
*/
export const CONDITION_FIELDS = {
  walkLevel: '보행 선호',
  foodRequest: '음식 요청',
  availableTimeEnd: '집 도착 희망 시각',
}

export const FOOD_REQUEST_MAX = 40

// D-4 빠른 답변 중 음식 칩 값 ('점심 한식')
const FOOD_QUICK_ANSWERS = QUICK_ANSWER_OPTIONS.filter((option) => option.target === 'foodPref').map(
  (option) => option.value,
)

// B-1과 같은 conditions · quickAnswers → M-2 조건 기본값
// 실제 모드 conditions에는 서버 음식 선호(foodRequest)가 있어요 → 그 값을 먼저 써요.
export function getInitialConditions(conditions, quickAnswers = []) {
  return {
    walkLevel: conditions?.walkLevel ?? null,
    foodRequest:
      typeof conditions?.foodRequest === 'string'
        ? conditions.foodRequest
        : quickAnswers.filter((answer) => FOOD_QUICK_ANSWERS.includes(answer)).join(', '),
    availableTimeEnd: conditions?.availableTimeEnd ?? '',
  }
}

// 화면 표시 문구
export function formatConditionValue(key, value) {
  if (key === 'walkLevel') {
    return WALK_LEVEL_OPTIONS.find((option) => option.value === value)?.label ?? '선택 안 함'
  }
  if (key === 'foodRequest') return value?.trim() ? value.trim() : '요청 없음'
  if (key === 'availableTimeEnd') return value || '입력 안 함'
  return value
}

/*
  원래 조건과 다른 항목만 골라요.
  [{ key, label, before, after }]  (before/after는 화면 문구)
*/
export function getConditionChanges(original, draft) {
  return Object.keys(CONDITION_FIELDS)
    .filter((key) => normalize(key, original[key]) !== normalize(key, draft[key]))
    .map((key) => ({
      key,
      label: CONDITION_FIELDS[key],
      before: formatConditionValue(key, original[key]),
      after: formatConditionValue(key, draft[key]),
    }))
}

function normalize(key, value) {
  if (key === 'foodRequest') return (value ?? '').trim()
  return value ?? ''
}

/*
  EDT-01/02에 같이 보낼 '바뀐 조건'만 모은 값 (예: { availableTimeEnd: '19:00' })
  TODO(백엔드 계약 확인 필요): 설계서 JourneyEditRequestDto에는 operations만 있어요.
       조건 변경을 operations 옆 필드(예: conditionChanges)로 보낼지, 별도 연산 type으로 보낼지,
       세션 조건(SES-01)을 먼저 고친 뒤 EDT-01을 부를지 정해야 해요.
       maxWalkLevel 4단계 → EASY/NORMAL/HARD 매핑도 아직 미결정이에요.
*/
export function toConditionPayload(draft, changes) {
  return Object.fromEntries(changes.map((change) => [change.key, draft[change.key]]))
}

// 집 도착 희망 시각 검사: 비어 있으면 오류 문구
export function getConditionError(draft) {
  if (!draft.availableTimeEnd) return '집 도착 희망 시각을 입력해 주세요.'
  return null
}
