import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import { USE_MOCK_API, getErrorMessage } from '../api/apiClient.js'
import { changeJourneyStatus, getJourney } from '../api/journeyApi.js'
import { MOCK_JOURNEY_CONDITIONS } from '../mocks/data/journeys.js'

import { buildJourneyRoute, buildDayRows } from './journey/journeyRoute.js'
import { buildConditionLabels } from './journey/conditionLabels.js'
import { REGION_META, RESULT_MESSAGE } from './journey/journeyOptions.js'
import JourneySummary from './journey/JourneySummary.jsx'
import BandaliMessage from './journey/BandaliMessage.jsx'
import ConditionSummary from './journey/ConditionSummary.jsx'
import DaySelector from './journey/DaySelector.jsx'
import JourneyTimeline from './journey/JourneyTimeline.jsx'
import JourneyMapArea from './journey/JourneyMapArea.jsx'
import JourneyActions from './journey/JourneyActions.jsx'
import TempNotice from './journey/TempNotice.jsx'
import JourneyLoadError from './journey/JourneyLoadError.jsx'
import { journeyUrl, readJourneyTarget } from './journey/journeyLocation.js'
import { useJourneyConditions } from './journey/useJourneyConditions.js'

import './JourneyPage.css'

/*
  B-1 나의 Journey (Figma node 2004:9)
  주소: /journey

  화면 순서 (탭 없이 한 화면)
    Journey 요약 → 반달이 안내 → 조건 요약 → 지도 영역 → (1박 2일) 일자 선택
    → 시간순 일정표 → 주변 지역 콘텐츠 → 하단 버튼
  지도 영역(JourneyMapArea)은 네이버 지도 SDK를 불러오면 실제 지도, 설정이 없거나 실패하면 B-5 대체 지도를 보여줘요.
  (Client ID: 로컬 환경 변수 VITE_NAVER_MAP_CLIENT_ID, journey/naverMapLoader.js)

  주소: /journey?journeyId=...&sessionId=...  (journey/journeyLocation.js)
    - journeyId: JRN-01 응답 id → getJourney(journeyId)로 JRN-02 상세를 읽어요. 새로고침 · 주소 직접 입력도 같아요.
    - sessionId: 이 여행을 만든 D-3 조건 id (D-4에서 들어올 때만 있어요)
  D-4에서 넘어온 state = { journeyId, sessionId, conditions, quickAnswers } (주소와 같은 여행일 때만 써요)

  조건 요약
    mock 모드: state의 D-3 입력값 · D-4 빠른 답변, 없으면 임시 조건(MOCK_JOURNEY_CONDITIONS)
    실제 모드: 서버 값만 써요 (journey/useJourneyConditions.js)
               JRN-02(transport) + SES-03 세션 조건(동반자 · 보행량 · 귀가 희망 시각 · 음식 · 여행 성향 · 휴식)
               sessionId가 없으면 Journey 값만, 조회 실패면 오류 + 다시 시도. 임시 조건으로 바꾸지 않아요.
  실제 모드에서 journeyId 없이 들어오면 '어떤 여행인지 확인하지 못했어요' + 내 여행 보기.

  데이터: api/journeyApi.js getJourney() (mock/실제 전환은 그 파일 안, VITE_USE_MSW)
  일정 순서·이동 정보: journey/journeyRoute.js (B-5 지도와 같이 써요)
*/
function JourneyPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { journeyId, sessionId, state: tripState } = readJourneyTarget(location)
  // mock 모드만: D-3/D-4에서 넘어온 화면 값, 없으면 임시 조건 (실제 모드에서는 쓰지 않아요)
  const mockConditions = USE_MOCK_API ? tripState?.conditions ?? MOCK_JOURNEY_CONDITIONS : null
  const mockQuickAnswers = USE_MOCK_API
    ? tripState
      ? tripState.quickAnswers ?? []
      : MOCK_JOURNEY_CONDITIONS.quickAnswers
    : []
  // durationType은 mock Journey 고르기용이에요 (실제 API는 journeyId만 써요)
  const durationType = mockConditions?.durationType ?? tripState?.durationType ?? 'DAY_TRIP'

  const [result, setResult] = useState({ key: null, journey: null, error: null })
  const [dayNo, setDayNo] = useState(1)
  const [notice, setNotice] = useState('')
  // '여행 시작' 요청 중(JRN-04). ref는 같은 순간 두 번 누르는 것까지 막아요.
  const [starting, setStarting] = useState(false)
  const startingRef = useRef(false)
  // 409(상태 충돌) 뒤 서버 상태로 버튼을 다시 맞추거나 '다시 시도'로 Journey를 다시 불러올 때 올려요.
  const [reloadCount, setReloadCount] = useState(0)
  const requestKey = `${journeyId ?? durationType}|${reloadCount}`

  useEffect(() => {
    let ignore = false

    getJourney(journeyId, { durationType })
      .then((journey) => {
        if (!ignore) setResult({ key: requestKey, journey, error: null })
      })
      .catch((error) => {
        if (ignore) return
        // 같은 여행을 다시 부르다 실패하면 보던 일정은 남겨요
        setResult((prev) => ({
          key: requestKey,
          journey: prev.journey && String(prev.journey.journeyId) === String(journeyId) ? prev.journey : null,
          error,
        }))
      })

    // TODO: reasonStatus가 PENDING이면 추천 이유가 채워질 때까지 GET을 다시 불러요(폴링). 설계서 공통 규약
    return () => {
      ignore = true
    }
  }, [journeyId, durationType, requestKey, reloadCount])

  const isLoading = result.key !== requestKey
  // 다시 불러오는 동안(409 뒤 등)에도 보던 Journey는 그대로 둬요. 다른 여행으로 바뀌면 비워요.
  const journey = result.journey && (!journeyId || String(result.journey.journeyId) === journeyId || USE_MOCK_API)
    ? result.journey
    : null
  const error = isLoading ? null : result.error
  const liveConditions = useJourneyConditions({ enabled: !USE_MOCK_API, journey, sessionId })

  const route = useMemo(() => (journey ? buildJourneyRoute(journey) : null), [journey])
  // 지도와 일정표가 함께 쓰는 '선택한 일자' 데이터. 일자를 바꾸면 둘 다 같이 바뀌어요.
  const rows = useMemo(() => (route ? buildDayRows(route, dayNo) : []), [route, dayNo])
  const dayStops = useMemo(
    () => rows.filter((row) => row.type === 'stop').map((row) => row.stop),
    [rows],
  )
  const dayLegs = useMemo(
    () => rows.filter((row) => row.type === 'leg').map((row) => row.leg),
    [rows],
  )
  const conditionView = USE_MOCK_API
    ? { status: 'ready', conditions: mockConditions, quickAnswers: mockQuickAnswers, note: '' }
    : liveConditions
  const conditionLabels = buildConditionLabels(conditionView.conditions, conditionView.quickAnswers)

  const closeNotice = useCallback(() => setNotice(''), [])

  // 장소 카드 '추천 이유·정보출처 확인하기' 또는 출처 배지 → M-5 추천 근거 화면
  const handleOpenReason = (item) => {
    if (!journey) return
    navigate(`/journey/${journey.journeyId}/items/${item.itemId}/reason`)
  }

  // 아직 화면·API가 없는 버튼들: 임시 안내만 보여줘요.
  // B-2 주변 지역 콘텐츠로 이동. 권역과 journeyId를 넘겨요.
  const handleNearby = () => {
    navigate('/journey/nearby', {
      state: { journeyId: journey?.journeyId ?? null, region: journey?.region },
    })
  }
  // M-1 여행 진행 화면으로 이동. M-1은 journeyId로 같은 Journey 데이터를 다시 불러와요.
  const goProgress = () => {
    navigate('/journey/progress', {
      state: { journeyId: journey?.journeyId ?? null, durationType: journey?.durationType },
    })
  }
  // '여행 시작' = JRN-04 PATCH { status: 'IN_PROGRESS' } 성공 후에만 M-1로 가요.
  // - 이미 진행 중(IN_PROGRESS)이면 PATCH 없이 바로 이동 (같은 상태 변경은 409라서)
  // - 실패(409 '이미 진행 중인 여행이 있습니다.' 포함)면 이동하지 않고 안내 + Journey 다시 조회
  const journeyStatus = journey?.status ?? null
  const handleStart = async () => {
    if (!journey || startingRef.current) return
    if (journeyStatus === 'IN_PROGRESS') {
      goProgress()
      return
    }
    startingRef.current = true
    setStarting(true)
    try {
      await changeJourneyStatus(journey.journeyId, 'IN_PROGRESS')
      goProgress()
    } catch (error) {
      setNotice(getErrorMessage(error, '여행을 시작하지 못했어요. 잠시 후 다시 시도해 주세요.'))
      // 상태 충돌이면 서버의 지금 상태로 버튼을 다시 맞춰요
      if (error?.status === 409) setReloadCount((count) => count + 1)
    } finally {
      startingRef.current = false
      setStarting(false)
    }
  }
  // TODO: Journey 저장 API·내 여행(R-3) 연결 방식 확인 필요
  const handleSave = () => setNotice('Journey 저장은 준비 중이에요.')
  // [조건 수정] → M-2 Journey 수정 화면. M-2도 journeyId로 같은 Journey를 다시 불러와요.
  //   주소에 journeyId · sessionId를 넣어 M-2도 새로고침 후 같은 여행을 읽어요.
  //   mock 모드만 화면 조건(conditions · quickAnswers)을 state로 넘겨요. 실제 모드는 M-2가 서버에서 다시 읽어요.
  const handleEdit = () => {
    if (!journey) return
    navigate(journeyUrl('/journey/edit', { journeyId: journey.journeyId, sessionId }), {
      state: {
        journeyId: journey.journeyId,
        sessionId,
        durationType: journey.durationType,
        ...(USE_MOCK_API ? { conditions: mockConditions, quickAnswers: mockQuickAnswers } : {}),
      },
    })
  }

  return (
    <div className="b1-page">
      <Header title="나의 Journey" onBack={() => navigate(-1)} />

      <main className="b1-content">
        {!journey && isLoading && <p className="b1-status">일정을 불러오는 중이에요.</p>}
        {!journey && error && (
          <JourneyLoadError
            error={error}
            onRetry={() => setReloadCount((count) => count + 1)}
            onGoList={() => navigate('/journeys')}
          />
        )}

        {journey && route && (
          <>
            <JourneySummary
              title={journey.title}
              region={journey.region}
              durationType={journey.durationType}
            />
            <BandaliMessage message={RESULT_MESSAGE} />
            <ConditionSummary
              labels={conditionLabels}
              returnArrivalTime={journey.timing?.returnArrivalTime}
              returnPlace={journey.origin?.name}
              showReturnDate={route.dayCount > 1}
              status={conditionView.status}
              note={conditionView.note}
              onRetry={conditionView.retry}
            />

            <JourneyMapArea
              stops={dayStops}
              legs={dayLegs}
              dayNo={dayNo}
              dayCount={route.dayCount}
            />

            {route.dayCount > 1 && (
              <DaySelector dates={route.dates} value={dayNo} onChange={setDayNo} />
            )}

            <JourneyTimeline
              rows={rows}
              reasonStatus={journey.reasonStatus}
              onOpenReason={handleOpenReason}
            />

            <JourneyActions
              areaName={REGION_META[journey.region]?.area}
              onNearby={handleNearby}
              onStart={journeyStatus === 'COMPLETED' ? null : handleStart}
              startPending={starting}
              onSave={handleSave}
              onEdit={handleEdit}
            />
          </>
        )}
      </main>

      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default JourneyPage
