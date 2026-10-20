import { ApiError } from './apiClient.js'

/*
  화면 값 ↔ 실제 서버 DTO 변환 (D-3 · D-4)

  화면 state(useTripConditions의 conditions, useRefineInput 값)는 그대로 두고,
  서버로 보낼 때만 이 파일에서 서버 DTO 모양으로 바꿔요.
  서버 DTO에 없는 화면 전용 값(예산·숙박·단체버스 하위 입력)은 여기서 빼요.
*/

/*
  보행량 4단계(화면) → 서버 WalkLevel 3단계
  TODO(팀 합의 전 임시 매핑, 설계서 미결정#5): 최종 매핑이 정해지면 이 표만 바꿔요.
*/
const WALK_LEVEL_TO_API = {
  LIGHT: 'EASY',
  NORMAL: 'NORMAL',
  MORE: 'HARD',
  CHALLENGING: 'HARD',
}

export function mapWalkLevelToApi(walkLevel) {
  return WALK_LEVEL_TO_API[walkLevel] ?? null
}

/*
  themeId: 서버는 Long(숫자). 지금 D-1 mock 테마 id는 'healing' 같은 글자예요.
  숫자로 안전하게 바뀌는 값만 보내고, 아니면 null.
  TODO(THM-01 연동 후): 실제 테마 목록 API의 숫자 themeId를 쓰면 null이 안 돼요. 글자를 임의 숫자로 바꾸지 않아요.
*/
export function toApiThemeId(themeId) {
  if (typeof themeId === 'number') return Number.isSafeInteger(themeId) ? themeId : null
  if (typeof themeId === 'string' && /^\d+$/.test(themeId.trim())) {
    const value = Number(themeId.trim())
    return Number.isSafeInteger(value) ? value : null
  }
  return null
}

// 권역: D-1a는 'naejangsan' 소문자 id → 서버 ParkName 'NAEJANGSAN'
const PARK_NAMES = ['NAEJANGSAN', 'DEOGYUSAN']

export function toApiRegion(region) {
  const upper = typeof region === 'string' ? region.trim().toUpperCase() : null
  return PARK_NAMES.includes(upper) ? upper : null
}

/*
  D-3 conditions → SES-01 POST /api/v1/sessions body
  - userId는 보내지 않아요(서버가 토큰으로 알아요).
  - budget · accommodationNeeded · accommodationType · groupMeta는 지금 서버 DTO에 없어서 보내지 않아요.
    (화면 state에는 그대로 남아 있어요)
  - transport는 화면 값 그대로예요. GROUP_BUS는 아래 assertSessionRequestSupported()가 막아요.
*/
export function toSessionRequest(conditions) {
  return {
    themeId: toApiThemeId(conditions.themeId),
    region: toApiRegion(conditions.region),
    purpose: conditions.purpose || null,
    companion: conditions.companion ?? null,
    foodPref: conditions.foodPref ?? null, // D-3 화면에는 아직 음식 취향 입력이 없어요
    date: conditions.date || null,
    durationType: conditions.durationType ?? null,
    departurePoint: conditions.departurePoint || null,
    departureLat: null, // TODO(지도 API): 출발지 좌표. 지금은 서버 지오코딩에 맡겨요
    departureLng: null,
    availableTimeStart: conditions.availableTimeStart || null,
    availableTimeEnd: conditions.availableTimeEnd || null,
    transport: conditions.transport ?? null,
    maxWalkLevel: mapWalkLevelToApi(conditions.walkLevel),
  }
}

// 실제 서버 TransportType에 아직 없는 값
const UNSUPPORTED_TRANSPORTS = { GROUP_BUS: '단체버스는 백엔드 연동 전입니다.' }

/*
  실제 서버로 보내기 전에 확인 (mock 모드에서는 부르지 않아요 → 기존 mock 흐름 그대로)
  GROUP_BUS를 다른 값으로 바꿔 몰래 보내지 않고, 화면에 보여줄 오류를 던져요.
*/
export function assertSessionRequestSupported(body) {
  const message = UNSUPPORTED_TRANSPORTS[body.transport]
  if (message) {
    throw new ApiError(message, { code: 'UNSUPPORTED_TRANSPORT', userFacing: true })
  }
}

/*
  D-4 입력 → SES-02 POST /api/v1/sessions/extract body
  - userId · themeId는 보내지 않아요.
  - quickAnswers는 서버 코드값(PHOTO_FOCUS 등, refine/refineOptions.js)
  - '추가 요청 없음'이면 빈 요청 → hasExtraRequest()가 false라서 SES-02를 건너뛰어요.
*/
export function toExtractRequest({ sessionId, quickAnswers, userText, noExtraRequest }) {
  const text = (userText ?? '').trim()
  return {
    sessionId,
    userText: noExtraRequest || !text ? null : text,
    quickAnswers: noExtraRequest ? [] : [...quickAnswers],
  }
}

export function hasExtraRequest(extractRequest) {
  return Boolean(extractRequest.userText) || extractRequest.quickAnswers.length > 0
}
