import { mapWalkLevelFromApi } from '../../api/sessionAdapters.js'
import { DURATION_OPTIONS, PARK_LABELS } from '../discover/discoverOptions.js'
import { buildConditionLabels } from '../journey/conditionLabels.js'
import { conditionsFromSession } from '../journey/journeyConditions.js'

/*
  D-4 조건 확인 단계 도우미

  condition: 서버 세션 조건 모양(SessionConditionResponseDto 17필드)
    - 추가 요청을 보냈으면 SES-02 응답 (서버가 최종 반영한 값)
    - 안 보냈으면 마지막 SES-02 응답, 그것도 없으면 D-3 값을 SES-01 body로 바꾼 값
  비어 있는 값은 그대로 비워 둬요. (이전 입력값으로 채워서 반영된 것처럼 보이지 않게)
*/

function text(value) {
  return typeof value === 'string' && value.trim() ? value.trim() : null
}

function dateLabel(condition) {
  const duration = DURATION_OPTIONS.find((option) => option.value === condition.durationType)?.label
  return [text(condition.date), duration].filter(Boolean).join(' · ') || null
}

// 확인 카드에 보여줄 값: 기본 조건 줄(rows) + 취향 칩(chips)
export function toConfirmView(condition) {
  const rows = [
    { label: '여행지', value: PARK_LABELS[condition.region] ?? null },
    { label: '날짜', value: dateLabel(condition) },
    { label: '출발지', value: text(condition.departurePoint) },
    { label: '출발 시각', value: text(condition.availableTimeStart) },
  ].filter((row) => row.value)

  // B-1 조건 요약 칩과 같은 문구 (부모님 · 자차 · 가벼운 보행 · 사진 위주 · 한식 선호 · 18시 이전 귀가)
  const { conditions, quickAnswers } = conditionsFromSession(condition, null)
  const chips = [...new Set(buildConditionLabels(conditions, quickAnswers))]

  return { rows, chips }
}

/*
  '기본 조건 수정'으로 D-3에 돌아갈 때 쓸 값
  D-3 입력값이 먼저예요. D-3에서 비워 둔 칸 중 서버가 자연어로 채운 칸(권역·동반자·이동수단·보행량)만 더해요.
  (서버는 있는 값을 덮어쓰지 않아서, D-3에 값이 있던 칸은 서버 값과 같아요)
  음식·여행 스타일·휴식은 D-3에 입력칸이 없어서 넣지 않아요. D-4 입력값을 그대로 다시 보내면 다시 반영돼요.
*/
export function restoreDiscoverConditions(conditions, condition) {
  if (!condition) return conditions
  const fromServer = {
    region: condition.region ?? null,
    companion: text(condition.companion),
    transport: condition.transport ?? null,
    walkLevel: mapWalkLevelFromApi(condition.maxWalkLevel),
  }
  return Object.entries(fromServer).reduce(
    (next, [name, value]) => (next[name] || !value ? next : { ...next, [name]: value }),
    conditions,
  )
}

// 입력값이 바뀌었는지 비교할 열쇠 (칩 순서는 상관없어요)
export function extractRequestKey(extract) {
  return JSON.stringify({ userText: extract.userText, quickAnswers: [...extract.quickAnswers].sort() })
}
