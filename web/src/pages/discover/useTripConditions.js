import { useCallback, useState } from 'react'

import { SESSION_PREFILL } from '../../mocks/data/sessionPrefill.js'

/*
  D-3 여행 조건 입력의 모든 입력값을 한곳에서 관리하는 훅이에요.

  화면(섹션 컴포넌트)은 값과 바꾸는 함수만 받아서 그려요.
  그래서 나중에 긴 스크롤을 여러 Step 화면으로 나눠도
  섹션 배치만 바꾸면 되고, 이 훅은 그대로 쓸 수 있어요.

  initial: D-1 / D-1a에서 넘어온 값 { themeId, parkId }
*/

function createInitialConditions({ themeId = null, parkId = null } = {}) {
  return {
    // D-1 / D-1a에서 넘어온 값 (화면에는 안 보이고 API로만 보내요)
    themeId,
    region: parkId,

    // 기본 조건 (TODO: USR-04 프리필 API로 교체)
    // 목적·날짜·출발지·가용시간은 여행마다 달라서 빈 값으로 시작해요. (SESSION_PREFILL에서 뺐어요)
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

    // 8. 숙박 (D-3b): 1박 2일일 때만 화면에 보여요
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
    setAccommodationNeeded,
  }
}

/*
  화면 값 → SES-01 서버 body 변환은 api/sessionAdapters.js toSessionRequest()로 옮겼어요.
  숙박(accommodationNeeded/Type)은 화면 state에만 있고, 지금 서버 DTO에 없어서 보내지 않아요.
  TODO(백엔드 DTO 추가 후): 숙박 값 전송 다시 정하기.
  (예산 입력과 단체버스는 회의 결정으로 D-3에서 삭제된 기능이에요)
*/

/*
  여행마다 달라서 미리 채우지 않는 값 중, Journey를 만들려면 꼭 필요한 값
  비어 있는 항목의 화면 이름 목록을 돌려줘요. (모두 있으면 빈 배열)
*/
const REQUIRED_TRIP_FIELDS = [
  ['date', '날짜'],
  ['departurePoint', '출발지'],
  ['availableTimeStart', '출발 시각'],
  ['availableTimeEnd', '귀가 시각'],
]

export function getMissingTripFields(conditions) {
  return REQUIRED_TRIP_FIELDS.filter(([name]) => !String(conditions[name] ?? '').trim()).map(
    ([, label]) => label,
  )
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
