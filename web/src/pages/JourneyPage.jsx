import { useCallback, useEffect, useMemo, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import { getJourney } from '../api/journeyApi.js'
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
import { MAP_STATUS } from './journey/journeyMapFallback.js'
import JourneyActions from './journey/JourneyActions.jsx'
import TempNotice from './journey/TempNotice.jsx'

import './JourneyPage.css'

/*
  B-1 나의 Journey (Figma node 2004:9)
  주소: /journey

  화면 순서 (탭 없이 한 화면)
    Journey 요약 → 반달이 안내 → 조건 요약 → 지도 영역 → (1박 2일) 일자 선택
    → 시간순 일정표 → 주변 지역 콘텐츠 → 하단 버튼
  지도 영역(JourneyMapArea)은 MAP_STATUS로 정상 지도(지금은 안내 자리) / B-5 fallback을 골라요.

  D-4에서 넘어온 값: location.state = { journeyId, conditions, quickAnswers }
    - journeyId: JRN-01 응답 id → getJourney(journeyId)로 JRN-02 상세를 읽어요.
    - conditions: D-3 입력값 → 조건 요약 칩, (mock) 당일/1박 2일 임시 데이터 고르기
  mock 모드에서 주소로 바로 들어오면 당일 임시 Journey와 임시 조건을 보여줘요.
  실제 모드에서 journeyId 없이 들어오면 '일정을 불러오지 못했어요'가 보여요.

  데이터: api/journeyApi.js getJourney() (mock/실제 전환은 그 파일 안, VITE_USE_MSW)
  일정 순서·이동 정보: journey/journeyRoute.js (B-5 지도와 같이 써요)
*/
// 지금은 지도 SDK도 실제 좌표도 없어서 B-5 fallback을 보여줘요.
// TODO(지도 담당): 실제 지도를 붙이면 로딩 결과에 따라 READY / FALLBACK을 정해요.
const MAP_STATUS_NOW = MAP_STATUS.FALLBACK

function JourneyPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const journeyId = location.state?.journeyId ?? null
  const conditions = location.state?.conditions ?? MOCK_JOURNEY_CONDITIONS
  const quickAnswers = location.state
    ? location.state.quickAnswers ?? []
    : MOCK_JOURNEY_CONDITIONS.quickAnswers
  const durationType = conditions.durationType ?? 'DAY_TRIP'
  const requestKey = journeyId ?? durationType

  const [result, setResult] = useState({ key: null, journey: null, error: null })
  const [dayNo, setDayNo] = useState(1)
  const [notice, setNotice] = useState('')

  useEffect(() => {
    let ignore = false

    getJourney(journeyId, { durationType })
      .then((journey) => {
        if (!ignore) setResult({ key: requestKey, journey, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ key: requestKey, journey: null, error })
      })

    // TODO: reasonStatus가 PENDING이면 추천 이유가 채워질 때까지 GET을 다시 불러요(폴링). 설계서 공통 규약
    return () => {
      ignore = true
    }
  }, [journeyId, durationType, requestKey])

  const isLoading = result.key !== requestKey
  const { journey, error } = result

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
  const conditionLabels = buildConditionLabels(conditions, quickAnswers)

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
  // TODO: 이동 전에 JRN-04 PATCH /api/v1/journeys/{journeyId}/status { status: 'IN_PROGRESS' } 호출
  const handleStart = () => {
    navigate('/journey/progress', {
      state: { journeyId: journey?.journeyId ?? null, durationType: journey?.durationType },
    })
  }
  // TODO: Journey 저장 API·내 여행(R-3) 연결 방식 확인 필요
  const handleSave = () => setNotice('Journey 저장은 준비 중이에요.')
  // [조건 수정] → M-2 Journey 수정 화면. M-2도 journeyId로 같은 Journey를 다시 불러와요.
  const handleEdit = () => {
    navigate('/journey/edit', {
      state: {
        journeyId: journey?.journeyId ?? null,
        durationType: journey?.durationType,
        conditions,
        quickAnswers,
      },
    })
  }

  return (
    <div className="b1-page">
      <Header title="나의 Journey" onBack={() => navigate(-1)} />

      <main className="b1-content">
        {isLoading && <p className="b1-status">일정을 불러오는 중이에요.</p>}
        {!isLoading && error && <p className="b1-status">일정을 불러오지 못했어요.</p>}

        {!isLoading && journey && route && (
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
            />

            <JourneyMapArea
              status={MAP_STATUS_NOW}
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
              onStart={handleStart}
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
