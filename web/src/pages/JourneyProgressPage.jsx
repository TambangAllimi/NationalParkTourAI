import { useCallback, useEffect, useMemo, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Badge from '../components/common/Badge.jsx'
import Header from '../components/common/Header.jsx'
import { USE_MOCK_API } from '../api/apiClient.js'
import { getJourney } from '../api/journeyApi.js'
import { getJourneyWeather } from '../api/journeyLiveApi.js'
import { peekJourneyRecord } from '../api/journeyRecordApi.js'
import JourneyProgressLivePage from './JourneyProgressLivePage.jsx'
import JourneyMapArea from './journey/JourneyMapArea.jsx'
import JourneySummary from './journey/JourneySummary.jsx'
import TempNotice from './journey/TempNotice.jsx'
import { MAP_STATUS } from './journey/journeyMapFallback.js'
import { buildDayRows, buildJourneyRoute } from './journey/journeyRoute.js'
import CurrentNextSchedule from './manage/CurrentNextSchedule.jsx'
import EndJourneyConfirm from './manage/EndJourneyConfirm.jsx'
import { getJourneyRuntime, saveJourneyRuntime } from './manage/journeyRuntimeStore.js'
import MemorySection from './manage/MemorySection.jsx'
import ProgressChecklist from './manage/ProgressChecklist.jsx'
import ReplanEntry from './manage/ReplanEntry.jsx'
import ReplanCompareSheet from './manage/replan/ReplanCompareSheet.jsx'
import ReplanRequestSheet from './manage/replan/ReplanRequestSheet.jsx'
import { compareJourneys } from './manage/replan/replanCompare.js'
import { REPLAN_STEP, useReplanFlow } from './manage/replan/useReplanFlow.js'
import WeatherSummary from './manage/WeatherSummary.jsx'
import {
  PROGRESS_STATUS,
  buildProgressEntries,
  deriveProgress,
  getInitialCompletedKeys,
} from './manage/progressStatus.js'

import './JourneyPage.css'
import './JourneyProgressPage.css'

/*
  M-1 여행 중 진행 화면 (Figma node 26:976)
  주소: /journey/progress   (B-1 '여행 시작'에서 들어와요)

  mock / 실제 전환 (VITE_USE_MSW)
  - mock 모드(true)  : 아래 JourneyProgressMockPage (지금까지의 화면 그대로, 서버 저장 없음)
  - 실제 모드(false) : JourneyProgressLivePage.jsx (JRN-06 live · EDT-04/07 완료 · JRN-04 종료)
  아래 설명은 mock 화면 기준이에요.

  B-1에서 넘어온 값: location.state = { journeyId, durationType }
    - journeyId로 B-1과 같은 Journey 데이터(getJourney)를 다시 불러와요. 데이터를 따로 만들지 않아요.
    - durationType은 임시 데이터 고르기용이에요. (journeyId가 없을 때만 씀)
  주소로 바로 들어오면 당일 임시 Journey를 보여줘요.
  뒤로가기는 R-3 내 여행 목록의 '진행 중' 탭으로 가요. (진행 상태는 보관함에 남아 있어요)

  상태
    journeyStatus  'IN_PROGRESS' | 'COMPLETED'  (여행 종료 확인 후 COMPLETED)
    completedKeys  완료한 지점 key 목록 → 현재/다음 카드와 체크리스트를 여기서 같이 계산
    weather        { state: 'loading' | 'ready' | 'error', data, attemptedAt }

  activeJourney  지금 화면이 보여주는 Journey 하나 (result.journey)
                 지도·현재/다음·체크리스트·이동·귀가 시각이 모두 이 값에서 다시 계산돼요.
                 M-4 '변경안 적용'에 성공했을 때만 바뀌어요(applyReplannedJourney). completedKeys는 그대로 둬요.

  재계획 흐름(M-3 요청 시트 → M-4 비교 시트)은 useReplanFlow 한곳에서 관리해요. 새 주소 없음.
    - M-3 입력값(칩·글)도 여기 있어서 M-4 '다시 요청'으로 돌아가도 남아 있어요.

  지금은 서버에 저장하지 않아요(새로고침하면 처음 상태로 돌아가요).
  주소 뒤에 ?weather=RAIN / ?weather=ERROR 를 붙이면 날씨 상태를 바꿔 볼 수 있어요.
  ?replan=ERROR 를 붙이면 M-3 변경안 요청 실패 상태를 볼 수 있어요.
  ?replanApply=ERROR (항상 실패) / ERROR_ONCE (첫 번째만 실패) 로 M-4 변경안 적용 실패를 볼 수 있어요.
*/

// B-1 지도 영역과 같은 상태값을 써요. 지도 SDK·좌표가 없어서 지금은 B-5 fallback이에요.
// TODO(지도 담당): 실제 지도를 붙이면 로딩 결과에 따라 READY / FALLBACK을 정해요.
const MAP_STATUS_NOW = MAP_STATUS.FALLBACK

function JourneyProgressPage() {
  return USE_MOCK_API ? <JourneyProgressMockPage /> : <JourneyProgressLivePage />
}

function JourneyProgressMockPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const journeyId = location.state?.journeyId ?? null
  const durationType = location.state?.durationType ?? 'DAY_TRIP'
  const requestKey = journeyId ?? durationType
  const searchParams = new URLSearchParams(location.search)
  const weatherScenario = searchParams.get('weather')
  const replanScenario = searchParams.get('replan')
  const replanApplyScenario = searchParams.get('replanApply')

  // R-1 등 다른 화면에 갔다 돌아왔으면 맡겨 둔 진행 상태로 바로 시작해요(처음 mock Journey로 돌아가지 않게).
  const [savedRuntime] = useState(() => getJourneyRuntime(journeyId))
  const [result, setResult] = useState(() =>
    savedRuntime
      ? { key: requestKey, journey: savedRuntime.journey, error: null }
      : { key: null, journey: null, error: null },
  )
  const [completedKeys, setCompletedKeys] = useState(() => savedRuntime?.completedKeys ?? [])
  const [journeyStatus, setJourneyStatus] = useState(() => savedRuntime?.journeyStatus ?? 'IN_PROGRESS')
  const [weather, setWeather] = useState({ state: 'loading', data: null, attemptedAt: null })
  const [weatherRequest, setWeatherRequest] = useState(0)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [notice, setNotice] = useState('')

  // M-4 '변경안 적용' 성공 → activeJourney만 바꿔요.
  // 완료 목록(completedKeys)은 그대로라 완료한 장소는 계속 완료, 진행 중 장소도 그대로예요.
  // (변경안은 완료·진행 중 장소의 itemId를 바꾸지 않아요 → 'item-1' 같은 key가 그대로 맞아요)
  // TODO(EDT-06): 실제 API 연결 후에는 EDT-06 응답 Journey(또는 JRN-06 다시 조회 결과)를 넣어요.
  const applyReplannedJourney = useCallback((nextJourney) => {
    setResult((prev) => ({ ...prev, journey: nextJourney }))
    setNotice('변경안을 적용했어요. 남은 일정이 바뀌었어요.')
  }, [])

  const replan = useReplanFlow({
    journeyId: result.journey?.journeyId ?? journeyId,
    requestScenario: replanScenario,
    applyScenario: replanApplyScenario,
    onApplied: applyReplannedJourney,
  })

  useEffect(() => {
    let ignore = false

    getJourney(journeyId, { durationType })
      .then((journey) => {
        if (ignore) return
        // 진행 상태 보관함에 이 Journey가 있으면(완료 체크·재계획 적용·종료 상태) 그 값을 그대로 써요.
        const saved = getJourneyRuntime(journey.journeyId)
        if (saved) {
          setResult({ key: requestKey, journey: saved.journey, error: null })
          setCompletedKeys(saved.completedKeys)
          setJourneyStatus(saved.journeyStatus)
          return
        }
        setResult({ key: requestKey, journey, error: null })
        setCompletedKeys(getInitialCompletedKeys(buildProgressEntries(buildJourneyRoute(journey))))
      })
      .catch((error) => {
        if (!ignore) setResult({ key: requestKey, journey: null, error })
      })

    // TODO: JRN-06(GET /api/v1/journeys/{id}/live)이 생기면 진행 화면 데이터를 그걸로 받고,
    //       화면이 열려 있는 동안 주기적으로 다시 불러요(설계서).
    return () => {
      ignore = true
    }
  }, [journeyId, durationType, requestKey])

  // 진행 상태가 바뀔 때마다 보관함에 맡겨 둬요(M-1 → R-1 → M-1 왕복 후에도 그대로).
  // TODO(API 연동): 서버 진행 상태(JRN-06/JRN-02)를 쓰게 되면 지워요.
  useEffect(() => {
    const journey = result.journey
    if (!journey || result.key !== requestKey) return
    saveJourneyRuntime(journey.journeyId, { journey, completedKeys, journeyStatus })
  }, [result, requestKey, completedKeys, journeyStatus])

  useEffect(() => {
    let ignore = false

    getJourneyWeather(journeyId, { scenario: weatherScenario })
      .then((data) => {
        if (!ignore) setWeather({ state: 'ready', data, attemptedAt: new Date() })
      })
      .catch(() => {
        // 실패하면 예전 날씨 값은 버리고 오류 상태만 보여줘요.
        if (!ignore) setWeather({ state: 'error', data: null, attemptedAt: new Date() })
      })

    return () => {
      ignore = true
    }
  }, [journeyId, weatherScenario, weatherRequest])

  const isLoading = result.key !== requestKey
  // journey = activeJourney (M-4 적용 전에는 불러온 Journey, 적용 후에는 변경안 Journey)
  const { journey, error } = result
  const isEnded = journeyStatus === 'COMPLETED'

  const route = useMemo(() => (journey ? buildJourneyRoute(journey) : null), [journey])
  const entries = useMemo(() => (route ? buildProgressEntries(route) : []), [route])
  const progress = useMemo(() => deriveProgress(entries, completedKeys), [entries, completedKeys])

  // '오늘' 일자 기준으로 지도·체크리스트를 잘라요. (B-1과 같은 buildDayRows)
  const dayRows = useMemo(
    () => (route ? buildDayRows(route, progress.todayDayNo) : []),
    [route, progress.todayDayNo],
  )
  const dayStops = dayRows.filter((row) => row.type === 'stop').map((row) => row.stop)
  const dayLegs = dayRows.filter((row) => row.type === 'leg').map((row) => row.leg)
  // 체크리스트는 그날 일정만 (2일차의 '전날 숙소'는 빼고, 마지막 날에는 귀가까지)
  const todayEntries = entries.filter((stop) => stop.dayNo === progress.todayDayNo)
  const remainingCount = entries.filter(
    (stop) => progress.statusByKey[stop.key] !== PROGRESS_STATUS.DONE,
  ).length

  const closeNotice = useCallback(() => setNotice(''), [])
  const closeConfirm = useCallback(() => setConfirmOpen(false), [])

  // 재계획에서 고정할 지점: 완료 + 진행 중 (남은 '예정' 지점만 바꿀 수 있어요)
  const lockedKeys = entries
    .filter((stop) => progress.statusByKey[stop.key] !== PROGRESS_STATUS.PLANNED)
    .map((stop) => stop.key)

  // M-4 비교: 지금 Journey vs 변경안 Journey (변경안이 있을 때만 계산)
  const comparison = useMemo(
    () =>
      replan.proposal && journey
        ? compareJourneys({
            before: journey,
            after: replan.proposal.proposedJourney,
            statusByKey: progress.statusByKey,
          })
        : null,
    [replan.proposal, journey, progress.statusByKey],
  )

  // 현재 일정 완료 → 다음 예정 일정이 자동으로 '진행 중'이 돼요.
  const handleComplete = () => {
    const { current } = progress
    if (!current || isEnded) return
    // TODO: 장소(current.kind === 'PLACE')일 때만 EDT-04 PATCH /api/v1/journeys/{id}/items/{itemId}/complete 호출.
    //       출발지·귀가는 journey_item이 아니라서 EDT-04 대상이 아니에요. 지금처럼 로컬 상태로만 처리해요.
    setCompletedKeys((keys) => [...keys, current.key])
  }

  // 가장 최근 완료 항목 완료 취소 → 그 항목이 다시 '진행 중', 그 뒤는 다시 '예정'
  const handleUndo = () => {
    const { lastDone } = progress
    if (!lastDone || isEnded) return
    // TODO: 장소(lastDone.kind === 'PLACE')일 때만 EDT-07 PATCH /api/v1/journeys/{id}/items/{itemId}/uncomplete 호출.
    //       출발지·귀가는 journey_item이 아니라서 로컬 상태로만 처리해요.
    setCompletedKeys((keys) => keys.filter((key) => key !== lastDone.key))
  }

  const handleRetryWeather = () => {
    setWeather((prev) => ({ ...prev, state: 'loading' }))
    setWeatherRequest((count) => count + 1)
  }

  // R-1 오늘의 여행기록으로 이동. mode로 여행 중 / 종료 후를 알려줘요.
  // 진행 상태는 이동 전에 보관함에 맡겨 둬요(돌아왔을 때 그대로 보이게).
  const openRecord = (mode, status = journeyStatus) => {
    if (!journey) return
    saveJourneyRuntime(journey.journeyId, { journey, completedKeys, journeyStatus: status })
    // 주소 뒤 확인용 값(?story=ERROR 등)은 R-1 → R-2까지 그대로 넘겨요
    navigate(`/journey/${journey.journeyId}/record${location.search}`, { state: { mode, from: 'M1' } })
  }
  // '사진 추가' → R-1 여행 중 모드. 사진 추가만으로 여행이 끝나지 않아요.
  const handleAddPhoto = () => openRecord('IN_PROGRESS')
  const recordPhotos = journey ? peekJourneyRecord(journey.journeyId)?.photos ?? [] : []
  // M-3 재계획 요청 바텀시트 열기 (새 주소 없음). 진행 상태(completedKeys)는 그대로 둬요.
  const handleReplan = () => replan.open()
  // M-3 '변경안 확인' → 성공하면 M-4 비교 시트로 (mock 계산에 지금 Journey·고정 지점을 넘겨요)
  const handleSubmitReplan = () => replan.submitRequest({ journey, lockedKeys })
  const replanSummary = {
    current: progress.current,
    next: progress.next,
    // 출발지는 '완료한 일정' 수에서 빼요 (장소·귀가만 셈)
    doneCount: entries.filter(
      (stop) => stop.kind !== 'ORIGIN' && progress.statusByKey[stop.key] === PROGRESS_STATUS.DONE,
    ).length,
    remainingCount,
  }

  const handleConfirmEnd = () => {
    // TODO: JRN-04 PATCH /api/v1/journeys/{journeyId}/status { status: 'COMPLETED' } 성공 후 이동해요.
    setJourneyStatus('COMPLETED')
    setConfirmOpen(false)
    // 여행 종료 확정 → R-1 종료 후 모드 (완료 목록은 그대로 넘어가요)
    openRecord('COMPLETED', 'COMPLETED')
  }

  return (
    <div className="b1-page m1-page">
      {/* 뒤로가기: R-3 내 여행 목록의 '진행 중' 탭으로 가요.
          진행 상태(Journey·completedKeys)는 진행 상태 보관함에 이미 맡겨져 있어서 다시 들어와도 그대로예요. */}
      <Header title="여행 진행" onBack={() => navigate('/journeys', { state: { tab: 'IN_PROGRESS' } })} />

      <main className="b1-content m1-content">
        {isLoading && <p className="b1-status">여행 정보를 불러오는 중이에요.</p>}
        {!isLoading && error && <p className="b1-status">여행 정보를 불러오지 못했어요.</p>}

        {!isLoading && journey && route && (
          <>
            <div className="m1-summary">
              <JourneySummary
                title={journey.title}
                region={journey.region}
                durationType={journey.durationType}
              />
              <Badge className={`m1-journey-badge${isEnded ? ' is-ended' : ''}`}>
                {isEnded ? '여행 종료' : '여행 진행 중'}
              </Badge>
            </div>

            <WeatherSummary
              state={weather.state}
              weather={weather.data}
              attemptedAt={weather.attemptedAt}
              onRetry={handleRetryWeather}
            />

            <JourneyMapArea
              status={MAP_STATUS_NOW}
              stops={dayStops}
              legs={dayLegs}
              dayNo={progress.todayDayNo}
              dayCount={route.dayCount}
            />

            <CurrentNextSchedule
              current={progress.current}
              next={progress.next}
              dayCount={route.dayCount}
              onComplete={isEnded ? null : handleComplete}
            />

            <ProgressChecklist
              entries={todayEntries}
              legs={route.legs}
              statusByKey={progress.statusByKey}
              onComplete={isEnded ? null : handleComplete}
              undoKey={progress.lastDone?.key ?? null}
              onUndo={isEnded ? null : handleUndo}
            />

            <MemorySection photos={recordPhotos} onAddPhoto={isEnded ? null : handleAddPhoto} />

            {isEnded ? (
              <section className="m1-ended" role="status">
                <strong className="m1-ended-title">여행이 종료됐어요</strong>
                <p className="m1-ended-text">사진과 방문한 곳을 정리하고 AI 여행기를 만들 수 있어요.</p>
                <button type="button" className="b1-plain-button" onClick={() => openRecord('COMPLETED')}>
                  여행 기록 보기
                </button>
              </section>
            ) : (
              <>
                <ReplanEntry onReplan={handleReplan} />
                <button type="button" className="b1-plain-button" onClick={() => setConfirmOpen(true)}>
                  여행 종료
                </button>
              </>
            )}
          </>
        )}
      </main>

      {replan.step === REPLAN_STEP.REQUEST && journey && !isEnded && (
        <ReplanRequestSheet
          summary={replanSummary}
          draft={replan.draft}
          status={replan.request.status}
          error={replan.request.error}
          onSubmit={handleSubmitReplan}
          onClose={replan.cancel}
        />
      )}

      {replan.step === REPLAN_STEP.COMPARE && comparison && !isEnded && (
        <ReplanCompareSheet
          summary={replanSummary}
          proposal={replan.proposal}
          comparison={comparison}
          applyStatus={replan.apply.status}
          applyError={replan.apply.error}
          onApply={replan.applyProposal}
          onRequestAgain={replan.requestAgain}
          onCancel={replan.cancel}
        />
      )}

      <EndJourneyConfirm
        open={confirmOpen}
        remainingCount={remainingCount}
        onCancel={closeConfirm}
        onConfirm={handleConfirmEnd}
      />
      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default JourneyProgressPage
