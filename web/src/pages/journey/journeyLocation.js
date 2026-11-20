/*
  B-1 · M-2가 '어떤 여행'을 보여줄지 정하는 곳 (journeyId · sessionId)

  주소: /journey?journeyId=...&sessionId=...   /journey/edit?journeyId=...&sessionId=...
  - 주소(query)에 id를 넣어서 새로고침 · 주소 직접 입력 · 새 탭에서도 같은 여행을 다시 불러와요.
  - 예전처럼 location.state = { journeyId, ... }로만 들어와도 그대로 돼요(주소가 먼저예요).
  - sessionId: 그 여행을 만든 D-3 조건(SES-01) id. 조건 요약을 서버에서 읽을 때만 써요(SES-03).
    JRN-02 응답에는 sessionId가 없어서, D-4에서 만든 여행만 주소로 이어 받아요.
    R-3 목록처럼 sessionId를 모르는 곳에서 들어오면 조건 요약은 Journey 정보만으로 보여줘요.

  다른 여행 값이 섞이지 않게:
  - 주소의 journeyId와 state의 journeyId가 다르면 state(조건·sessionId)는 버려요.
  - 서버는 토큰 주인의 여행·세션만 돌려줘요(남의 것은 403). 다른 계정으로 바뀌어도 그 계정 것만 보여요.
*/
function readParam(params, name) {
  const value = params.get(name)
  return value && value.trim() ? value.trim() : null
}

export function readJourneyTarget(location) {
  const params = new URLSearchParams(location.search)
  const queryJourneyId = readParam(params, 'journeyId')
  const querySessionId = readParam(params, 'sessionId')
  const rawState = location.state ?? null
  const stateJourneyId = rawState?.journeyId ?? null

  const sameTrip = !queryJourneyId || !stateJourneyId || String(stateJourneyId) === queryJourneyId
  const state = sameTrip ? rawState : null
  const journeyId = queryJourneyId ?? (stateJourneyId != null ? String(stateJourneyId) : null)
  const sessionId = querySessionId ?? state?.sessionId ?? null

  return { journeyId, sessionId, state }
}

// '/journey' + { journeyId, sessionId } → '/journey?journeyId=...&sessionId=...'
export function journeyUrl(path, { journeyId, sessionId } = {}) {
  const params = new URLSearchParams()
  if (journeyId) params.set('journeyId', journeyId)
  if (sessionId) params.set('sessionId', sessionId)
  const query = params.toString()
  return query ? `${path}?${query}` : path
}
