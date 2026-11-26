import { mapWalkLevelFromApi } from '../../api/sessionAdapters.js'
import { COMPANION_OPTIONS, TRANSPORT_OPTIONS, WALK_LEVEL_OPTIONS } from './discoverOptions.js'

/*
  USR-04 프리필 응답 → D-3 입력값 (실제 모드 전용)

  응답: { profile: { staminaLevel, travelStyle, foodPref, mobilityPref, interests, ... }, lastSession: 세션 조건 | null }
    profile  = R-4 '내 취향'에 저장한 값 (저장 전이면 7필드 모두 null)
    lastSession = 이 사용자가 마지막으로 만든 D-3 조건

  D-3에 채우는 값 (R-4 취향이 먼저, 없으면 지난 여행 조건)
    walkLevel  ← profile.staminaLevel (LIGHT/NORMAL/ACTIVE → 가볍게/보통/많이), 없으면 lastSession.maxWalkLevel
    transport  ← profile.mobilityPref, 없으면 lastSession.transport
    companion  ← lastSession.companion (R-4에는 동반자가 없어요)
    foodPref   ← profile.foodPref (D-3 화면에는 칸이 없고 SES-01 foodPref로만 보내요)
  채우지 않는 값: 목적 · 권역 · 테마(D-1/D-1a 선택), 날짜 · 출발지 · 가용시간 · 당일/1박(이번 여행마다 입력)
  화면 선택지에 없는 값은 버려요(임의로 비슷한 값으로 바꾸지 않아요).
*/
export const PREFILL_FIELDS = ['companion', 'walkLevel', 'transport', 'foodPref']

// R-4 체력 수준 → D-3 보행량. ACTIVE(적극적)는 4단계 중 '많이'로 봐요. TODO(팀 확인): 매핑 확정
const STAMINA_TO_WALK_LEVEL = {
  LIGHT: 'LIGHT',
  NORMAL: 'NORMAL',
  ACTIVE: 'MORE',
}

function pick(value, options) {
  return options.some((option) => option.value === value) ? value : null
}

function text(value) {
  return typeof value === 'string' && value.trim() ? value.trim() : null
}

export function toPrefillConditions(dto) {
  const profile = dto?.profile ?? {}
  const last = dto?.lastSession ?? null

  const values = {
    companion: pick(text(last?.companion), COMPANION_OPTIONS),
    walkLevel:
      pick(STAMINA_TO_WALK_LEVEL[profile.staminaLevel], WALK_LEVEL_OPTIONS) ??
      pick(mapWalkLevelFromApi(last?.maxWalkLevel), WALK_LEVEL_OPTIONS),
    transport: pick(profile.mobilityPref, TRANSPORT_OPTIONS) ?? pick(last?.transport, TRANSPORT_OPTIONS),
    foodPref: text(profile.foodPref),
  }

  return Object.fromEntries(Object.entries(values).filter(([, value]) => value != null))
}
