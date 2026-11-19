import { useCallback, useEffect, useMemo, useState } from 'react'

import { getSession } from '../../api/sessionApi.js'
import {
  conditionsFromJourney,
  conditionsFromSession,
  isSessionOfJourney,
  missingConditionNote,
} from './journeyConditions.js'

/*
  실제 모드 B-1 · M-2 조건 요약 불러오기 (mock 모드는 이 훅을 쓰지 않고 기존 state · 임시 조건을 그대로 써요)

  journey: JRN-02로 불러온 Journey (없으면 아직 기다려요)
  sessionId: 주소 · state로 받은 세션 id (없으면 Journey 정보만으로 보여줘요)

  돌려주는 값
    status: 'loading' | 'ready' | 'partial' | 'error'
      ready   세션 조건까지 불러왔어요
      partial Journey 정보만 있어요(sessionId 없음 · 다른 여행 세션 · 403/404)
      error   잠깐 실패(연결 · 서버 오류) → retry()로 다시 불러요
    conditions, quickAnswers: buildConditionLabels · getInitialConditions에 그대로 넣는 값
    note: 값이 없는 항목 안내 문구
  서버 오류나 빈 응답을 임시(mock) 조건으로 바꾸지 않아요.
*/
const NO_SESSION_NOTE = '동반자·보행량·귀가 희망 시각은 이 여행 정보에 없어서 표시하지 못해요.'
const OTHER_SESSION_NOTE = '이 여행의 상세 조건을 찾지 못해서 일정에 저장된 조건만 보여줘요.'

export function useJourneyConditions({ enabled, journey, sessionId }) {
  const journeyId = journey?.journeyId ?? null
  const [reloadCount, setReloadCount] = useState(0)
  const [result, setResult] = useState({ key: null, value: null, error: null })
  const requestKey = `${journeyId}|${sessionId}|${reloadCount}`
  const needsSession = Boolean(enabled && journeyId && sessionId)

  useEffect(() => {
    if (!needsSession) return undefined
    const controller = new AbortController()

    getSession(sessionId, { signal: controller.signal })
      .then((session) => {
        if (controller.signal.aborted) return
        if (!session) throw new Error('EMPTY_SESSION')
        setResult({ key: requestKey, value: session, error: null })
      })
      .catch((error) => {
        if (controller.signal.aborted) return
        setResult({ key: requestKey, value: null, error })
      })

    return () => controller.abort()
  }, [needsSession, sessionId, requestKey])

  const retry = useCallback(() => setReloadCount((count) => count + 1), [])

  const loaded = result.key === requestKey ? result : null
  const value = useMemo(
    () => resolveConditions({ enabled, journey, sessionId, loaded }),
    [enabled, journey, sessionId, loaded],
  )
  return { ...value, retry }
}

function resolveConditions({ enabled, journey, sessionId, loaded }) {
  if (!enabled || !journey) {
    return { status: 'loading', conditions: null, quickAnswers: [], note: '' }
  }

  if (!sessionId) {
    const { conditions, quickAnswers } = conditionsFromJourney(journey)
    return { status: 'partial', conditions, quickAnswers, note: NO_SESSION_NOTE }
  }

  if (!loaded) {
    return { status: 'loading', conditions: null, quickAnswers: [], note: '' }
  }

  if (loaded.error) {
    // 남의 세션(403) · 없는 세션(404)은 다시 해도 같아요 → Journey 정보만 보여줘요
    if (loaded.error?.status === 403 || loaded.error?.status === 404) {
      const { conditions, quickAnswers } = conditionsFromJourney(journey)
      return { status: 'partial', conditions, quickAnswers, note: OTHER_SESSION_NOTE }
    }
    return { status: 'error', conditions: null, quickAnswers: [], note: '', error: loaded.error }
  }

  if (!isSessionOfJourney(loaded.value, journey)) {
    const { conditions, quickAnswers } = conditionsFromJourney(journey)
    return { status: 'partial', conditions, quickAnswers, note: OTHER_SESSION_NOTE }
  }

  const { conditions, quickAnswers, missing } = conditionsFromSession(loaded.value, journey)
  return { status: 'ready', conditions, quickAnswers, note: missingConditionNote(missing) }
}
