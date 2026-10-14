import { useCallback, useState } from 'react'

import { SESSION_PREFILL } from '../../mocks/data/sessionPrefill.js'

/*
  D-3 여행 조건 입력의 모든 입력값을 한곳에서 관리하는 훅이에요.

  화면(섹션 컴포넌트)은 값과 바꾸는 함수만 받아서 그려요.
  그래서 나중에 긴 스크롤을 여러 Step 화면으로 나눠도
  섹션 배치만 바꾸면 되고, 이 훅은 그대로 쓸 수 있어요.

  initial: D-1 / D-1a에서 넘어온 값 { themeId, parkId }
*/

const EMPTY_BUDGET = { range: null, amount: '', skipped: false }

function createInitialConditions({ themeId = null, parkId = null } = {}) {
  return {
    // D-1 / D-1a에서 넘어온 값 (화면에는 안 보이고 API로만 보내요)
    themeId,
    region: parkId,

    // 기본 조건 (TODO: USR-04 프리필 API로 교체)
    purpose: '',
    date: '',
    durationType: 'DAY_TRIP',
    companion: null,
    departurePoint: '',
    availableTimeStart: '',
    availableTimeEnd: '',
    walkLevel: null,
    transport: null,
    ...SESSION_PREFILL,

    // 8. 예산 (D-3a): 구간 칩 / 직접 입력 / 지금은 정하지 않음 중 하나
    budget: EMPTY_BUDGET,

    // 9. 숙박 (D-3b): 1박 2일일 때만 화면에 보여요
    accommodationNeeded: true,
    accommodationType: null,
  }
}

export function useTripConditions(initial) {
  const [conditions, setConditions] = useState(() => createInitialConditions(initial))

  // 하나의 값만 바꿀 때 (목적, 날짜, 동반자, 출발지, 시간, 보행량, 이동수단, 당일/1박 등)
  const setField = useCallback((name, value) => {
    setConditions((prev) => ({ ...prev, [name]: value }))
  }, [])

  // 예산: 구간 칩을 고르면 직접 입력은 비워요.
  const selectBudgetRange = (range) => {
    setConditions((prev) => ({ ...prev, budget: { ...EMPTY_BUDGET, range } }))
  }

  // 예산: 직접 입력하면 구간 칩 선택은 풀어요. 숫자만 남겨요.
  const changeBudgetAmount = (text) => {
    const amount = text.replace(/[^0-9]/g, '')
    setConditions((prev) => ({ ...prev, budget: { ...EMPTY_BUDGET, amount } }))
  }

  // 예산: '지금은 정하지 않을래요' → 예산 없음(NULL)
  const skipBudget = () => {
    setConditions((prev) => ({ ...prev, budget: { ...EMPTY_BUDGET, skipped: true } }))
  }

  // 숙박 필요 여부: '필요 없어요'를 고르면 숙박 유형은 지워요.
  const setAccommodationNeeded = (needed) => {
    setConditions((prev) => ({
      ...prev,
      accommodationNeeded: needed,
      accommodationType: needed ? prev.accommodationType : null,
    }))
  }

  return {
    conditions,
    setField,
    selectBudgetRange,
    changeBudgetAmount,
    skipBudget,
    setAccommodationNeeded,
  }
}

/*
  화면 값 → SES-01 요청(SessionConditionRequestDto) 모양으로 바꾸는 함수.
  TODO: 실제 API 연결 시 POST /api/v1/sessions 의 body로 써요.
*/
export function toSessionRequest(conditions) {
  const isOneNight = conditions.durationType === 'ONE_NIGHT'
  const { budget } = conditions

  return {
    userId: null, // TODO: USR-01 게스트 세션 / 로그인 결정 후 채우기
    themeId: conditions.themeId, // TODO: 설계서는 숫자(Long), 지금은 D-1 임시 id 문자열
    region: conditions.region,
    purpose: conditions.purpose,
    companion: conditions.companion,
    date: conditions.date || null,
    durationType: conditions.durationType,
    departurePoint: conditions.departurePoint,
    departureLat: null, // TODO: 출발지 좌표 (지도 API 또는 서버 지오코딩)
    departureLng: null,
    availableTimeStart: conditions.availableTimeStart || null,
    availableTimeEnd: conditions.availableTimeEnd || null,
    transport: conditions.transport,
    maxWalkLevel: conditions.walkLevel, // TODO: 4단계 → EASY/NORMAL/HARD 매핑 미결정
    // TODO: 구간 칩(budget.range)을 정수 하나로 어떻게 보낼지 미결정. 지금은 직접 입력값만 보내요.
    budget: budget.amount ? Number(budget.amount) : null,
    // 당일이면 숙박 영역이 없으니 항상 false
    accommodationNeeded: isOneNight ? conditions.accommodationNeeded === true : false,
    accommodationType:
      isOneNight && conditions.accommodationNeeded ? conditions.accommodationType : null,
    groupMeta: null, // D-3c 단체버스 하위 입력은 보류
  }
}

/*
  5. 가용시간 검증
  출발 시각은 여행 첫날, 귀가 시각은 '여행 기간'의 마지막 날 기준으로 비교해요.
    당일    → 귀가는 같은 날   → 귀가가 출발보다 같거나 빠르면 오류
    1박 2일 → 귀가는 다음 날   → 다음 날 시각이라 항상 출발보다 늦어요
  두 시각 중 하나라도 비어 있으면 아직 검사하지 않아요.
  오류가 있으면 안내 문구를, 없으면 null을 돌려줘요.
*/
const RETURN_DAY_OFFSET = { DAY_TRIP: 0, ONE_NIGHT: 1 }
const MINUTES_PER_DAY = 24 * 60

function toMinutes(time) {
  const [hours, minutes] = time.split(':').map(Number)
  return hours * 60 + minutes
}

export function getAvailableTimeError(conditions) {
  const { availableTimeStart, availableTimeEnd, durationType } = conditions
  if (!availableTimeStart || !availableTimeEnd) return null

  const dayOffset = RETURN_DAY_OFFSET[durationType] ?? 0
  const departure = toMinutes(availableTimeStart)
  const arrival = dayOffset * MINUTES_PER_DAY + toMinutes(availableTimeEnd)

  if (arrival <= departure) {
    return '귀가 시각은 출발 시각보다 늦어야 해요.'
  }

  return null
}
