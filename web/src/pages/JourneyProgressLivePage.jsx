import { useCallback, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Badge from '../components/common/Badge.jsx'
import Header from '../components/common/Header.jsx'
import { getErrorMessage } from '../api/apiClient.js'
import { changeJourneyStatus } from '../api/journeyApi.js'
import { completeJourneyItem, uncompleteJourneyItem } from '../api/journeyLiveApi.js'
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
import { useJourneyPhotos } from './record/useJourneyPhotos.js'
import ReplanEntry from './manage/ReplanEntry.jsx'
import ReplanCompareSheet from './manage/replan/ReplanCompareSheet.jsx'
import ReplanRequestSheet from './manage/replan/ReplanRequestSheet.jsx'
import { compareReplanProposal, frozenCountOf } from './manage/replan/replanCompare.js'
import { REPLAN_STEP, useReplanFlow } from './manage/replan/useReplanFlow.js'
import { useJourneyLive } from './manage/useJourneyLive.js'
import WeatherSummary from './manage/WeatherSummary.jsx'
import { PROGRESS_STATUS, buildProgressEntries, deriveLiveProgress } from './manage/progressStatus.js'

import './JourneyPage.css'
import './JourneyProgressPage.css'

/*
  M-1 여행 중 진행 화면 — 실제 API 모드 (VITE_USE_MSW=false)
  주소: /journey/progress   location.state = { journeyId }
  (mock 모드 화면은 JourneyProgressPage.jsx의 JourneyProgressMockPage 그대로예요)

  기준 데이터는 서버예요.
  - JRN-06 live: journey.status · items[].completed · currentItem · nextItem · weather
    → 진행 중일 때 화면이 보이는 동안 주기적으로 다시 받아요 (useJourneyLive)
  - 완료 체크 / 완료 취소: EDT-04 / EDT-07 (실제 장소 journey_item만, 누른 줄의 itemId)
      성공 → 응답 항목으로 화면을 먼저 맞추고 live를 다시 받아요.
      실패 → 체크 상태는 그대로. 다시 받기만 실패하면 '저장 실패'가 아니라 '갱신 실패' 안내예요.
  - 여행 종료: JRN-04 { status: 'COMPLETED' } 성공 후에만 R-1로 가요. 실패하면 화면·상태 그대로.
  - 화면에 들어온 것만으로 여행을 시작하지 않아요(계획중이면 안내만).

  서버에 남지 않는 것 (화면 표시용)
  - 출발지: 여행을 시작했으면 완료로 보여요.
  - 귀가: journey_item이 아니라서 완료 체크를 이 화면 상태(localDoneKeys)로만 가져요.

  journeyRuntimeStore (mock 진행 상태 보관함)
  - 이 화면은 보관함 값으로 서버 값을 덮지 않아요. 귀가 체크만 이어받아요.
  - R-1로 갈 때 서버 기준 값을 넘겨 두지만, R-1 실제 모드는 JRN-02를 직접 읽어서 이 값을 쓰지 않아요(2026-11-11).
    지금은 M-1로 돌아왔을 때 귀가 체크를 이어받는 용도로만 남아 있어요.

  재계획(M-3·M-4): EDT-05 제안 → M-4 비교 → EDT-06 적용 (2026-11-12 연결)
  - 비교는 EDT-05 응답(before·after·timing)으로 그려요. 서버 동결 구간(마지막 완료 항목까지)은 고정이에요.
  - 적용 중에는 주기 갱신과 완료 체크를 멈춰요(beginMutation · pending 'replan').
  - 적용 성공 → EDT-06 Journey로 화면을 먼저 바꾸고 JRN-06을 다시 받아요.
      다시 받기만 실패하면 기존 '갱신 실패' 안내만 나와요(적용은 된 상태).
  - 409 → 일정을 다시 받아요. M-4는 적용 버튼을 막고 '다시 요청'을 안내해요.
  - 동결 구간 뒤에 남은 항목이 없으면 재계획 버튼을 숨겨요(서버가 400을 줘요).
*/
const MAP_STATUS_NOW = MAP_STATUS.FALLBACK
const RETURN_KEY = 'return'

const STATUS_BADGE = {
  PLANNING: '시작 전',
  IN_PROGRESS: '여행 진행 중',
  COMPLETED: '여행 종료',
}

function JourneyProgressLivePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const journeyId = location.state?.journeyId ?? null

  // 귀가 체크(화면 상태)만 보관함에서 이어받아요. 장소 완료는 항상 서버 값.
  const [localDoneKeys, setLocalDoneKeys] = useState(() =>
    (getJourneyRuntime(journeyId)?.completedKeys ?? []).filter((key) => key === RETURN_KEY),
  )
  // 'item' | 'end' — 요청 중에는 다른 저장·종료 동작을 모두 막아요. ref는 같은 순간 연타까지 막아요.
  const [pending, setPending] = useState(null)
  const pendingRef = useRef(false)
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [endError, setEndError] = useState('')
  const [notice, setNotice] = useState('')

  const live = useJourneyLive(journeyId)
  const journey = live.live?.journey ?? null
  const journeyStatus = journey?.status ?? null
  const isEnded = journeyStatus === 'COMPLETED'
  const isPlanning = journeyStatus === 'PLANNING'
  const canEdit = journeyStatus === 'IN_PROGRESS'

  const route = useMemo(() => (journey ? buildJourneyRoute(journey) : null), [journey])
  const entries = useMemo(() => (route ? buildProgressEntries(route) : []), [route])
  const currentItemId = live.live?.currentItem?.itemId ?? null
  const nextItemId = live.live?.nextItem?.itemId ?? null
  const progress = useMemo(
    () => deriveLiveProgress(entries, { journeyStatus, currentItemId, nextItemId, localDoneKeys }),
    [entries, journeyStatus, currentItemId, nextItemId, localDoneKeys],
  )

  const dayRows = useMemo(
    () => (route ? buildDayRows(route, progress.todayDayNo) : []),
    [route, progress.todayDayNo],
  )
  const dayStops = dayRows.filter((row) => row.type === 'stop').map((row) => row.stop)
  const dayLegs = dayRows.filter((row) => row.type === 'leg').map((row) => row.leg)
  const isMultiDay = (route?.dayCount ?? 1) > 1
  const openPlaceCount = entries.filter(
    (stop) => stop.kind === 'PLACE' && progress.statusByKey[stop.key] !== PROGRESS_STATUS.DONE,
  ).length

  const closeNotice = useCallback(() => setNotice(''), [])
  const closeConfirm = useCallback(() => {
    if (pendingRef.current) return
    setConfirmOpen(false)
    setEndError('')
  }, [])

  // R-1로 이동. 귀가 체크(화면 상태)를 M-1로 돌아왔을 때 이어받으려고 보관함에 남겨 둬요. (R-1은 서버 값을 직접 읽어요)
  const openRecord = (mode, recordJourney = journey) => {
    if (!recordJourney) return
    const completedKeys = entries
      .filter((stop) => progress.statusByKey[stop.key] === PROGRESS_STATUS.DONE)
      .map((stop) => stop.key)
    saveJourneyRuntime(recordJourney.journeyId, {
      journey: recordJourney,
      completedKeys,
      journeyStatus: recordJourney.status === 'COMPLETED' ? 'COMPLETED' : 'IN_PROGRESS',
    })
    navigate(`/journey/${recordJourney.journeyId}/record${location.search}`, { state: { mode, from: 'M1' } })
  }

  // 체크리스트 줄마다 할 수 있는 동작: 출발지는 없음, 완료면 취소, 아니면 완료 (순서 상관없이)
  const getAction = (stop) => {
    if (!canEdit || stop.kind === 'ORIGIN') return null
    return progress.statusByKey[stop.key] === PROGRESS_STATUS.DONE ? 'undo' : 'complete'
  }

  const handleItemAction = async (stop, action) => {
    if (!canEdit || pendingRef.current || !journey) return

    // 귀가: journey_item이 아니라서 API를 부르지 않고 화면 상태만 바꿔요
    if (stop.kind === 'RETURN') {
      setLocalDoneKeys((keys) =>
        action === 'complete' ? [...new Set([...keys, stop.key])] : keys.filter((key) => key !== stop.key),
      )
      return
    }
    const itemId = stop.kind === 'PLACE' ? stop.item?.itemId : null
    if (itemId == null) return

    pendingRef.current = true
    setPending('item')
    live.beginMutation()
    let saved = null
    try {
      saved =
        action === 'complete'
          ? await completeJourneyItem(journey.journeyId, itemId)
          : await uncompleteJourneyItem(journey.journeyId, itemId)
    } catch (error) {
      setNotice(
        getErrorMessage(
          error,
          action === 'complete'
            ? '완료 체크를 저장하지 못했어요. 잠시 후 다시 시도해 주세요.'
            : '완료 취소를 저장하지 못했어요. 잠시 후 다시 시도해 주세요.',
        ),
      )
    }

    if (saved) {
      // 저장 성공 응답으로 먼저 맞춰요 (다시 받기가 실패해도 저장은 된 상태)
      live.updateLive((prev) => ({
        ...prev,
        journey: {
          ...prev.journey,
          items: prev.journey.items.map((item) => (item.itemId === saved.itemId ? saved : item)),
        },
      }))
    }
    live.endMutation()
    pendingRef.current = false
    setPending(null)
    // 성공이면 서버 현재/다음을 새로 받고, 실패면(예: 종료된 여행 409) 서버 상태로 다시 맞춰요.
    // PATCH는 다시 보내지 않아요.
    live.refresh()
  }

  const handleConfirmEnd = async () => {
    if (pendingRef.current || !journey) return
    pendingRef.current = true
    setPending('end')
    setEndError('')
    live.beginMutation()
    try {
      const summary = await changeJourneyStatus(journey.journeyId, 'COMPLETED')
      const endedJourney = { ...journey, status: summary?.status ?? 'COMPLETED' }
      live.updateLive((prev) => ({ ...prev, journey: { ...prev.journey, status: endedJourney.status } }))
      setConfirmOpen(false)
      openRecord('COMPLETED', endedJourney)
    } catch (error) {
      setEndError(getErrorMessage(error, '여행을 종료하지 못했어요. 잠시 후 다시 시도해 주세요.'))
      // 상태 충돌(이미 종료 등)이면 서버 상태를 다시 받아 화면을 맞춰요
      if (error?.status === 409) live.refresh()
    } finally {
      live.endMutation()
      pendingRef.current = false
      setPending(null)
    }
  }

  // 재계획 적용: 다른 저장(완료 체크·종료)과 겹치지 않게 pending으로 막고, 주기 갱신을 멈춰요.
  const replan = useReplanFlow({
    journeyId,
    onApplyStart: () => {
      pendingRef.current = true
      setPending('replan')
      live.beginMutation()
    },
    onApplyEnd: () => {
      live.endMutation()
      pendingRef.current = false
      setPending(null)
    },
    onApplied: (appliedJourney) => {
      // EDT-06 응답으로 먼저 맞추고, 현재·다음 일정은 JRN-06을 다시 받아 맞춰요.
      if (appliedJourney) live.updateLive((prev) => ({ ...prev, journey: appliedJourney }))
      setNotice('변경안을 적용했어요. 바뀐 남은 일정을 확인해 주세요.')
      live.refresh()
    },
    onApplyError: (error) => {
      if (error?.status !== 409) return
      live.refresh()
      if (error.code === 'INVALID_STATUS_TRANSITION') {
        setNotice(getErrorMessage(error, '종료된 여행은 수정할 수 없어요.'))
      }
    },
  })
  const hasReplanTarget = journey ? frozenCountOf(journey.items) < journey.items.length : false
  const replanSummary = {
    current: progress.current,
    next: progress.next,
    doneCount: entries.filter(
      (stop) => stop.kind !== 'ORIGIN' && progress.statusByKey[stop.key] === PROGRESS_STATUS.DONE,
    ).length,
    remainingCount: progress.remainingCount,
  }
  const comparison = useMemo(
    () =>
      replan.proposal && journey
        ? compareReplanProposal({ journey, proposal: replan.proposal, statusByKey: progress.statusByKey })
        : null,
    [replan.proposal, journey, progress.statusByKey],
  )

  const goList = () => navigate('/journeys', { state: { tab: isEnded ? 'COMPLETED' : 'IN_PROGRESS' } })
  // 오늘의 추억: 서버에 저장된 사진(PHO-05). 다른 여행의 늦은 응답은 훅에서 버려요.
  const photos = useJourneyPhotos(journey?.journeyId ?? null)
  const busy = pending !== null

  return (
    <div className="b1-page m1-page">
      <Header title="여행 진행" onBack={goList} />

      <main className="b1-content m1-content">
        {live.status === 'idle' && (
          <section className="m1-live-notice" role="status">
            <p className="m1-live-notice-text">
              진행할 여행을 찾지 못했어요. 내 여행 목록에서 진행 중인 여행을 골라 주세요.
            </p>
            <div className="m1-live-notice-actions">
              <button type="button" className="b1-plain-button" onClick={goList}>
                내 여행 목록으로
              </button>
            </div>
          </section>
        )}

        {live.status === 'loading' && <p className="b1-status">여행 정보를 불러오는 중이에요.</p>}

        {live.status === 'error' && (
          <section className="m1-live-notice" role="alert">
            <p className="m1-live-notice-text">
              {getErrorMessage(live.error, '여행 정보를 불러오지 못했어요.')}
            </p>
            <div className="m1-live-notice-actions">
              <button type="button" className="b1-plain-button" onClick={live.retry}>
                다시 시도
              </button>
              <button type="button" className="b1-plain-button" onClick={goList}>
                내 여행 목록으로
              </button>
            </div>
          </section>
        )}

        {live.status === 'ready' && journey && route && (
          <>
            <div className="m1-summary">
              <JourneySummary title={journey.title} region={journey.region} durationType={journey.durationType} />
              <Badge className={`m1-journey-badge${isEnded ? ' is-ended' : ''}`}>
                {STATUS_BADGE[journeyStatus] ?? journeyStatus}
              </Badge>
            </div>

            {live.refreshError && (
              <section className="m1-live-notice" role="status">
                <p className="m1-live-notice-text">
                  최신 진행 상태를 다시 불러오지 못했어요. 아래는 마지막으로 받은 정보예요.
                </p>
                <div className="m1-live-notice-actions">
                  <button type="button" className="b1-plain-button" onClick={() => live.refresh()} disabled={busy}>
                    다시 불러오기
                  </button>
                </div>
              </section>
            )}

            {isPlanning && (
              <section className="m1-live-notice" role="status">
                <p className="m1-live-notice-text">
                  아직 시작하지 않은 여행이에요. 나의 Journey에서 &lsquo;여행 시작&rsquo;을 누른 뒤 진행 상태를 기록할 수 있어요.
                </p>
              </section>
            )}

            <WeatherSummary
              state={live.live.weather ? 'ready' : 'none'}
              weather={live.live.weather}
              fetchedAt={live.fetchedAt}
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
              onComplete={canEdit ? (stop) => handleItemAction(stop, 'complete') : null}
              emptyCurrentText="지금 머무는 일정이 없어요"
              emptyNextText="다음 예정 일정이 없어요"
              busy={busy}
            />
            {canEdit && !progress.current && openPlaceCount > 0 && (
              <p className="m1-section-help">
                출발 전이거나 이동 중이면 현재 일정이 비어 있어요. 남은 장소는 아래 목록에서 직접 완료할 수 있어요.
              </p>
            )}

            <ProgressChecklist
              entries={entries}
              legs={route.legs}
              statusByKey={progress.statusByKey}
              getAction={getAction}
              onAction={handleItemAction}
              busy={busy}
              title={isMultiDay ? '전체 Journey' : '오늘 전체 Journey'}
              showDayNo={isMultiDay}
            />

            <MemorySection
              photos={photos.photos}
              status={photos.status}
              onRetry={photos.retry}
              onAddPhoto={canEdit ? () => openRecord('IN_PROGRESS') : null}
            />

            {isEnded && (
              <section className="m1-ended" role="status">
                <strong className="m1-ended-title">여행이 종료됐어요</strong>
                <p className="m1-ended-text">사진과 방문한 곳을 정리하고 AI 여행기를 만들 수 있어요.</p>
                <button type="button" className="b1-plain-button" onClick={() => openRecord('COMPLETED')}>
                  여행 기록 보기
                </button>
              </section>
            )}

            {canEdit && (
              <>
                {hasReplanTarget && <ReplanEntry onReplan={() => replan.open()} />}
                <button
                  type="button"
                  className="b1-plain-button"
                  onClick={() => setConfirmOpen(true)}
                  disabled={busy}
                >
                  여행 종료
                </button>
              </>
            )}
          </>
        )}
      </main>

      {replan.step === REPLAN_STEP.REQUEST && journey && canEdit && (
        <ReplanRequestSheet
          summary={replanSummary}
          draft={replan.draft}
          status={replan.request.status}
          error={replan.request.error}
          onSubmit={() => replan.submitRequest()}
          onClose={replan.cancel}
        />
      )}

      {replan.step === REPLAN_STEP.COMPARE && comparison && canEdit && (
        <ReplanCompareSheet
          summary={replanSummary}
          proposal={replan.proposal}
          comparison={comparison}
          applyStatus={replan.apply.status}
          applyError={replan.apply.error}
          lockedNotice="✓ 마지막으로 완료한 일정까지는 그대로 유지해요. 그 뒤 남은 일정만 새로 짰어요."
          onApply={replan.applyProposal}
          onRequestAgain={replan.requestAgain}
          onCancel={replan.cancel}
        />
      )}

      <EndJourneyConfirm
        open={confirmOpen && canEdit}
        remainingCount={progress.remainingCount}
        onCancel={closeConfirm}
        onConfirm={handleConfirmEnd}
        pending={pending === 'end'}
        error={endError}
      />
      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default JourneyProgressLivePage
