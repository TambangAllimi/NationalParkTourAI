import { useCallback, useEffect, useRef, useState } from 'react'

import { getJourneyLive } from '../../api/journeyLiveApi.js'

/*
  M-1 실제 모드: JRN-06 진행 화면 데이터 불러오기 + 주기적 갱신 (한곳에서만 관리해요)

  state
    status        'idle'(journeyId 없음) | 'loading' | 'ready' | 'error'(처음 불러오기 실패)
    live          { journey, currentItem, nextItem, weather }  서버 응답 그대로
    error         처음 불러오기 실패 오류 (화면 전체 오류)
    refreshError  이미 화면이 있는 상태에서 다시 불러오기 실패 (화면은 그대로, 작은 안내만)
    fetchedAt     마지막으로 서버 응답을 받은 시각 (Date, 화면 시계 기준)

  겹침·순서 막기
  - 새 요청을 보내면 이전 요청은 취소(AbortController)하고, 요청 번호(seq)가 최신이 아닌 응답은 버려요.
    → 늦게 도착한 옛 응답이 새 상태를 덮어쓰지 않아요.
  - 주기 갱신(background)은 이미 요청 중이거나 저장(PATCH) 중이면 건너뛰어요.
  - 저장 시작(beginMutation): 진행 중인 조회를 취소해서, 저장 전 상태가 저장 뒤 화면을 덮지 않게 해요.

  주기 갱신 (설계서: 서버 시각은 응답에 없어서 화면이 주기적으로 다시 받아요)
  - 서버 journey.status가 IN_PROGRESS일 때만, 화면이 보일 때만 LIVE_POLL_MS마다 다시 불러요.
  - 탭이 숨겨지면 멈추고, 다시 보이면 바로 한 번 불러온 뒤 이어서 돌아요. 화면을 떠나면 멈춰요.
*/
export const LIVE_POLL_MS = 30000

const INITIAL = { live: null, error: null, refreshError: null, fetchedAt: null }

export function useJourneyLive(journeyId) {
  const [state, setState] = useState(() => ({ ...INITIAL, status: journeyId ? 'loading' : 'idle' }))
  const controllerRef = useRef(null)
  const seqRef = useRef(0)
  const pausedRef = useRef(false)

  const refresh = useCallback(
    async ({ background = false } = {}) => {
      if (!journeyId) return false
      if (background && (controllerRef.current || pausedRef.current)) return false

      controllerRef.current?.abort()
      const controller = new AbortController()
      controllerRef.current = controller
      const seq = ++seqRef.current

      try {
        const live = await getJourneyLive(journeyId, { signal: controller.signal })
        if (seq !== seqRef.current) return false
        setState({ status: 'ready', live, error: null, refreshError: null, fetchedAt: new Date() })
        return true
      } catch (error) {
        if (error?.name === 'AbortError' || seq !== seqRef.current) return false
        // 화면이 이미 있으면 그대로 두고 '갱신 실패'만 알려요. 처음이면 화면 전체 오류.
        setState((prev) =>
          prev.live ? { ...prev, refreshError: error } : { ...INITIAL, status: 'error', error },
        )
        return false
      } finally {
        if (controllerRef.current === controller) controllerRef.current = null
      }
    },
    [journeyId],
  )

  // 처음 불러오기 실패 후 '다시 시도'
  const retry = useCallback(() => {
    setState((prev) => (prev.live ? prev : { ...INITIAL, status: 'loading' }))
    refresh()
  }, [refresh])

  // PATCH 성공 응답으로 화면을 먼저 맞출 때 써요 (그 뒤 refresh로 서버 값을 다시 받아요)
  const updateLive = useCallback((update) => {
    setState((prev) => (prev.live ? { ...prev, live: update(prev.live) } : prev))
  }, [])

  const beginMutation = useCallback(() => {
    pausedRef.current = true
    seqRef.current += 1
    controllerRef.current?.abort()
    controllerRef.current = null
  }, [])

  const endMutation = useCallback(() => {
    pausedRef.current = false
  }, [])

  // 처음 불러오기 (화면을 떠나면 요청 취소)
  useEffect(() => {
    refresh()
    return () => {
      seqRef.current += 1
      controllerRef.current?.abort()
      controllerRef.current = null
    }
  }, [refresh])

  // 진행 중일 때만 주기 갱신. 탭이 숨겨지면 멈춰요.
  const polling = state.live?.journey?.status === 'IN_PROGRESS'
  useEffect(() => {
    if (!polling || !journeyId) return undefined
    let timer = null
    const start = () => {
      if (!timer) timer = window.setInterval(() => refresh({ background: true }), LIVE_POLL_MS)
    }
    const stop = () => {
      window.clearInterval(timer)
      timer = null
    }
    const handleVisibility = () => {
      if (document.hidden) {
        stop()
      } else {
        refresh({ background: true })
        start()
      }
    }

    if (!document.hidden) start()
    document.addEventListener('visibilitychange', handleVisibility)
    return () => {
      stop()
      document.removeEventListener('visibilitychange', handleVisibility)
    }
  }, [polling, journeyId, refresh])

  return { ...state, refresh, retry, updateLive, beginMutation, endMutation }
}
