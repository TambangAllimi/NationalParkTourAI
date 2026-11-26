import { useCallback, useEffect, useRef, useState } from 'react'

import { USE_MOCK_API } from '../../api/apiClient.js'
import { getSessionPrefill } from '../../api/sessionApi.js'
import { SESSION_PREFILL } from '../../mocks/data/sessionPrefill.js'
import { toPrefillConditions } from './prefillConditions.js'

/*
  D-3 여행 조건 입력의 모든 입력값을 한곳에서 관리하는 훅이에요.

  화면(섹션 컴포넌트)은 값과 바꾸는 함수만 받아서 그려요.
  그래서 나중에 긴 스크롤을 여러 Step 화면으로 나눠도
  섹션 배치만 바꾸면 되고, 이 훅은 그대로 쓸 수 있어요.

  initial: D-1 / D-1a에서 넘어온 값 { themeId, parkId }
           D-4에서 뒤로 돌아온 경우 { restoredConditions, restoredPrefillStatus } ← 있으면 그대로 다시 보여줘요

  기본 취향(동반자 · 보행량 · 이동수단 · 음식)
    mock 모드: mocks/data/sessionPrefill.js 값을 처음부터 채워요(기존 그대로).
    실제 모드: USR-04 GET /api/v1/users/{userId}/prefill 응답으로 채워요(discover/prefillConditions.js).
      - 빈 값으로 시작하고, 응답이 오면 '사용자가 아직 건드리지 않은 칸'만 채워요.
        늦게 와도 사용자가 고르거나 지운 값은 덮어쓰지 않아요.
      - D-4에서 돌아온 경우(restoredConditions)는 부르지 않아요. 복원값이 먼저예요.
      - 실패해도 직접 입력해서 여행을 만들 수 있어요(prefillStatus로 안내만).
*/
export const PREFILL_STATUS = {
  LOADING: 'LOADING',
  LOADED: 'LOADED',
  EMPTY: 'EMPTY',
  ERROR: 'ERROR',
  NONE: 'NONE', // 안내 없음 (D-4에서 돌아왔는데 이전 상태를 모를 때)
}

// 개발/테스트용 기본값: 매번 날짜·출발지·시간을 입력하지 않아도 되게 미리 채워요.
// 날짜는 고정 날짜가 아니라 '오늘(이 기기 날짜) + 7일'로 계산해요. (YYYY-MM-DD)
// TODO: 실제 서비스에서는 빈 값으로 되돌리거나 USR-04 프리필 응답으로 바꿔요.
const TEST_DAYS_AHEAD = 7

function getLocalDateAfter(days) {
  const date = new Date()
  date.setDate(date.getDate() + days)
  const month = String(date.getMonth() + 1).padStart(2, '0')
  const day = String(date.getDate()).padStart(2, '0')
  return `${date.getFullYear()}-${month}-${day}`
}

function createTestTripDefaults() {
  return {
    date: getLocalDateAfter(TEST_DAYS_AHEAD),
    departurePoint: '전북대학교',
    availableTimeStart: '08:00',
    availableTimeEnd: '18:00',
  }
}

function createInitialConditions({ themeId = null, parkId = null, restoredConditions = null } = {}) {
  // D-4에서 돌아왔으면 사용자가 입력했던 값이 기본값보다 먼저예요.
  if (restoredConditions) return { ...restoredConditions }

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
    foodPref: null, // D-3 화면 칸은 없고, 실제 모드 프리필(R-4 음식 취향)을 SES-01로 보낼 때만 써요
    // mock 모드만 임시 취향을 바로 채워요. 실제 모드는 USR-04 응답이 오면 채워요(useTripConditions).
    ...(USE_MOCK_API ? SESSION_PREFILL : {}),
    ...createTestTripDefaults(),

    // 8. 숙박 (D-3b): 1박 2일일 때만 화면에 보여요
    accommodationNeeded: true,
    accommodationType: null,
  }
}

function getInitialPrefillStatus({ restoredConditions = null, restoredPrefillStatus = null } = {}) {
  if (restoredConditions) {
    return [PREFILL_STATUS.LOADED, PREFILL_STATUS.EMPTY, PREFILL_STATUS.ERROR].includes(restoredPrefillStatus)
      ? restoredPrefillStatus
      : PREFILL_STATUS.NONE
  }
  return USE_MOCK_API ? PREFILL_STATUS.LOADED : PREFILL_STATUS.LOADING
}

export function useTripConditions(initial) {
  const [conditions, setConditions] = useState(() => createInitialConditions(initial))
  const [prefillStatus, setPrefillStatus] = useState(() => getInitialPrefillStatus(initial))
  // 사용자가 직접 바꾼 칸 이름 (프리필이 늦게 와도 이 칸은 건드리지 않아요)
  const touchedRef = useRef(new Set())
  const shouldFetchPrefill = !USE_MOCK_API && !initial?.restoredConditions

  useEffect(() => {
    if (!shouldFetchPrefill) return undefined
    const controller = new AbortController()

    getSessionPrefill({ signal: controller.signal })
      .then((dto) => {
        if (controller.signal.aborted) return
        const values = toPrefillConditions(dto)
        const names = Object.keys(values)
        if (names.length === 0) {
          setPrefillStatus(PREFILL_STATUS.EMPTY)
          return
        }
        setConditions((prev) => {
          const next = { ...prev }
          names.forEach((name) => {
            if (!touchedRef.current.has(name)) next[name] = values[name]
          })
          return next
        })
        setPrefillStatus(PREFILL_STATUS.LOADED)
      })
      .catch(() => {
        if (controller.signal.aborted) return
        setPrefillStatus(PREFILL_STATUS.ERROR)
      })

    return () => controller.abort()
  }, [shouldFetchPrefill])

  // 하나의 값만 바꿀 때 (목적, 날짜, 동반자, 출발지, 시간, 보행량, 이동수단, 당일/1박 등)
  const setField = useCallback((name, value) => {
    touchedRef.current.add(name)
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
    prefillStatus,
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
