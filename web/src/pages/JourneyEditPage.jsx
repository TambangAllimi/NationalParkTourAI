import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import { getJourney } from '../api/journeyApi.js'
import { USE_MOCK_API, getErrorMessage } from '../api/apiClient.js'
import { EDIT_PREVIEW_IS_MOCK, applyJourneyEdit, previewJourneyEdit } from '../api/journeyEditApi.js'
import { toPreviewJourneys } from '../api/journeyEditAdapters.js'
import { MOCK_JOURNEY_CONDITIONS } from '../mocks/data/journeys.js'
import ConditionSummary from './journey/ConditionSummary.jsx'
import TempNotice from './journey/TempNotice.jsx'
import JourneyLoadError from './journey/JourneyLoadError.jsx'
import { journeyUrl, readJourneyTarget } from './journey/journeyLocation.js'
import { useJourneyConditions } from './journey/useJourneyConditions.js'
import { buildConditionLabels } from './journey/conditionLabels.js'
import { buildJourneyRoute } from './journey/journeyRoute.js'
import ConditionEditPanel from './edit/ConditionEditPanel.jsx'
import EditChangeSummary from './edit/EditChangeSummary.jsx'
import EditPreview from './edit/EditPreview.jsx'
import EditableJourneyList from './edit/EditableJourneyList.jsx'
import LeaveEditConfirm from './edit/LeaveEditConfirm.jsx'
import ReplacePlaceSheet from './edit/ReplacePlaceSheet.jsx'
import {
  EDIT_TYPE,
  applyOperations,
  buildEditedJourney,
  diffMinutes,
  getChangeMarks,
  getEditChanges,
} from './edit/journeyEdit.js'
import {
  getConditionChanges,
  getConditionError,
  getInitialConditions,
  toConditionPayload,
} from './edit/conditionEdit.js'

// B-1 화면 틀·색 변수(.b1-page), B-3 바텀시트 모양(.b3-*), M-1 확인 창 모양(.m1-confirm-*)을 같이 써요.
import './JourneyPage.css'
import './LocalContentPage.css'
import './JourneyProgressPage.css'
import './JourneyEditPage.css'

/*
  M-2 Journey 협의·수정 (여행 시작 전 일정 수정)
  주소: /journey/edit   (B-1 '조건 수정'에서 들어와요)

  한 주소 안에서 세 부분이 역할을 나눠요.
    1) 수정 화면      EditableJourneyList + EditChangeSummary   (Figma 26:1054)
    2) 장소 바꾸기 시트 ReplacePlaceSheet (주소 없이 위에 열림)   (Figma 26:1208)
    3) 변경사항 확인   EditPreview (step === 'CONFIRM')          (Figma 26:1277)

  주소: /journey/edit?journeyId=...&sessionId=...  (B-1과 같은 규칙, journey/journeyLocation.js)
    - journeyId로 B-1과 같은 Journey(getJourney)를 다시 불러와요. 새로고침 · 주소 직접 입력도 같아요.
  조건 요약 · 조건 수정 초기값
    mock 모드: B-1이 state로 넘긴 화면 조건, 주소로 바로 들어오면 당일 임시 Journey · 임시 조건
    실제 모드: B-1과 같은 서버 조건(useJourneyConditions: JRN-02 + SES-03). 임시 조건은 쓰지 않아요.
               세션 조건이 없으면(sessionId 모름 등) 조건 수정 영역은 숨기고 장소 편집만 해요.
               조건이 늦게 와도 사용자가 이미 고친 조건 draft는 덮어쓰지 않아요(conditionEdits가 null일 때만 원래 조건을 따라가요).

  상태
    result         원본 Journey (불러온 그대로, 절대 바꾸지 않아요)
    operations     사용자가 누른 편집 목록 (REMOVE / REPLACE / REORDER)
    conditionEdits 사용자가 고친 조건 { walkLevel, foodRequest, availableTimeEnd } (null = 아직 안 고침)
    conditionDraft = conditionEdits ?? 원래 조건
    conditionOpen  조건 수정 영역 펼침 여부
    replaceItemId  장소 바꾸기 시트를 연 카드 (null이면 닫힘)
    step           'EDIT' | 'CONFIRM'
    preview        변경사항 확인 결과 { state, data, message } (EDT-01)
                   mock 모드: 화면 임시 계산(buildEditedJourney)으로 확인 화면을 그려요
                   실제 모드: 서버 응답 items · before · after로 확인 화면을 그려요 (toPreviewJourneys)
    applying       적용 중 여부 (EDT-02)
    leaveOpen      나가기 확인 창
  수정본(draft)은 '원본 + operations'로 매번 계산해요 → 되돌리기 = operations 비우기 + 조건 원래대로
  조건 변경도 장소 편집처럼 draft예요. '적용' 전까지 원래 조건·Journey는 그대로예요.
*/
function JourneyEditPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { journeyId, sessionId, state: tripState } = readJourneyTarget(location)
  // mock 모드만: B-1에서 넘어온 화면 조건, 없으면 임시 조건 (실제 모드에서는 쓰지 않아요)
  const mockConditions = USE_MOCK_API ? tripState?.conditions ?? MOCK_JOURNEY_CONDITIONS : null
  const mockQuickAnswers = USE_MOCK_API
    ? tripState
      ? tripState.quickAnswers ?? []
      : MOCK_JOURNEY_CONDITIONS.quickAnswers
    : []
  const durationType = tripState?.durationType ?? mockConditions?.durationType ?? 'DAY_TRIP'
  const [reloadCount, setReloadCount] = useState(0)
  const requestKey = `${journeyId ?? durationType}|${reloadCount}`

  const [result, setResult] = useState({ key: null, journey: null, error: null })
  const [operations, setOperations] = useState([])
  // mock 모드 원래 조건은 처음 받은 값으로 고정해요. (useState 초기값은 처음 한 번만 계산돼요)
  const [mockOriginalConditions] = useState(() =>
    USE_MOCK_API ? getInitialConditions(mockConditions, mockQuickAnswers) : null,
  )
  const [conditionEdits, setConditionEdits] = useState(null)
  const [conditionOpen, setConditionOpen] = useState(false)
  const [replaceItemId, setReplaceItemId] = useState(null)
  const [step, setStep] = useState('EDIT')
  const [preview, setPreview] = useState({ state: 'loading', data: null })
  const [applying, setApplying] = useState(false)
  const [leaveOpen, setLeaveOpen] = useState(false)
  const [notice, setNotice] = useState('')
  // 변경사항 확인을 여러 번 열었을 때 마지막 요청 결과만 쓰려고 번호를 세요
  const previewRequestRef = useRef(0)

  useEffect(() => {
    let ignore = false

    getJourney(journeyId, { durationType })
      .then((journey) => {
        if (!ignore) setResult({ key: requestKey, journey, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ key: requestKey, journey: null, error })
      })

    return () => {
      ignore = true
    }
  }, [journeyId, durationType, requestKey])

  const isLoading = result.key !== requestKey
  const journey = isLoading ? null : result.journey
  const error = isLoading ? null : result.error

  // 실제 모드 조건 (B-1과 같은 출처). 세션 조건을 불러온 경우(ready)만 조건 수정 초기값으로 써요.
  const liveConditions = useJourneyConditions({ enabled: !USE_MOCK_API, journey, sessionId })
  const conditionView = USE_MOCK_API
    ? { status: 'ready', conditions: mockConditions, quickAnswers: mockQuickAnswers, note: '' }
    : liveConditions
  const liveOriginalConditions = useMemo(
    () =>
      !USE_MOCK_API && liveConditions.status === 'ready'
        ? getInitialConditions(liveConditions.conditions, liveConditions.quickAnswers)
        : null,
    [liveConditions.status, liveConditions.conditions, liveConditions.quickAnswers],
  )
  const originalConditions = USE_MOCK_API ? mockOriginalConditions : liveOriginalConditions
  const conditionDraft = conditionEdits ?? originalConditions

  // 원본 · 수정본 계산 (원본 journey는 그대로 두고 수정본만 새로 만들어요)
  const originalRoute = useMemo(() => (journey ? buildJourneyRoute(journey) : null), [journey])
  const draft = useMemo(() => (journey ? applyOperations(journey.items, operations) : []), [journey, operations])
  const editedJourney = useMemo(() => (journey ? buildEditedJourney(journey, draft) : null), [journey, draft])
  const editedRoute = useMemo(() => (editedJourney ? buildJourneyRoute(editedJourney) : null), [editedJourney])
  const changes = useMemo(() => (journey ? getEditChanges(journey.items, draft) : []), [journey, draft])
  const marks = useMemo(() => getChangeMarks(changes), [changes])
  const conditionChanges = useMemo(
    () => (originalConditions && conditionDraft ? getConditionChanges(originalConditions, conditionDraft) : []),
    [originalConditions, conditionDraft],
  )
  // 집 도착 희망 시각을 비운 경우만 막아요 (원래 값이 없는 여행은 장소 편집을 막지 않아요)
  const conditionError = conditionChanges.some((change) => change.key === 'availableTimeEnd')
    ? getConditionError(conditionDraft)
    : null
  // 장소나 조건 중 하나라도 바뀌었으면 변경 있음
  const hasChanges = changes.length > 0 || conditionChanges.length > 0
  const canConfirm = hasChanges && !conditionError

  // 확인 화면용 일정: 실제 모드는 EDT-01 응답 기준, mock 모드는 화면 임시 계산 그대로
  const previewJourneys = useMemo(
    () => (EDIT_PREVIEW_IS_MOCK ? null : toPreviewJourneys(journey, draft, preview.data)),
    [journey, draft, preview.data],
  )
  const confirmOriginalRoute = useMemo(
    () => (previewJourneys ? buildJourneyRoute(previewJourneys.previewOriginal) : originalRoute),
    [previewJourneys, originalRoute],
  )
  const confirmEditedRoute = useMemo(() => {
    if (EDIT_PREVIEW_IS_MOCK) return editedRoute
    return previewJourneys ? buildJourneyRoute(previewJourneys.previewJourney) : null // 응답 전에는 그리지 않아요
  }, [previewJourneys, editedRoute])

  const beforeReturn = journey?.timing?.returnArrivalTime
  const afterReturn = editedJourney?.timing?.returnArrivalTime
  const replaceItem = draft.find((entry) => entry.itemId === replaceItemId) ?? null

  const closeNotice = useCallback(() => setNotice(''), [])
  const closeSheet = useCallback(() => setReplaceItemId(null), [])
  const stayEditing = useCallback(() => setLeaveOpen(false), [])

  // B-1로 돌아가기. B-1에서 들어왔으면 뒤로, 주소로 바로 들어왔으면 B-1로 이동해요.
  const goBackToJourney = () => {
    if (location.key !== 'default') {
      navigate(-1)
      return
    }
    navigate(journeyUrl('/journey', { journeyId, sessionId }), {
      replace: true,
      state: {
        journeyId,
        sessionId,
        ...(USE_MOCK_API ? { conditions: mockConditions, quickAnswers: mockQuickAnswers } : {}),
      },
    })
  }

  // ---- 1) 수정 화면: 편집은 operations에만 쌓아요 ----
  const addOperation = (operation) => setOperations((prev) => [...prev, operation])

  const handleMove = (itemId, direction) => addOperation({ type: EDIT_TYPE.REORDER, itemId, direction })
  const handleRemove = (itemId) => addOperation({ type: EDIT_TYPE.REMOVE, itemId })
  // 되돌리기: API 호출 없이 장소·조건 모두 원래대로
  const handleReset = () => {
    setOperations([])
    setConditionEdits(null)
  }

  // 조건 수정도 draft에만 담아요
  const handleConditionChange = (key, value) => {
    setConditionEdits((prev) => ({ ...(prev ?? originalConditions), [key]: value }))
  }

  // ---- 2) 장소 바꾸기 시트: 고르면 그 자리만 바꾸고 닫아요 ----
  const handleSelectCandidate = (candidate) => {
    addOperation({
      type: EDIT_TYPE.REPLACE,
      itemId: replaceItemId,
      placeType: candidate.placeType,
      placeRefId: candidate.placeRefId,
      placeName: candidate.placeName,
      category: candidate.category,
      durationMin: candidate.durationMin,
      source: candidate.source,
    })
    setReplaceItemId(null)
  }

  // ---- 3) 변경사항 확인 ----
  const handleOpenConfirm = () => {
    if (!canConfirm) return
    setStep('CONFIRM')
    setPreview({ state: 'loading', data: null, message: null })
    window.scrollTo(0, 0)

    const requestNo = previewRequestRef.current + 1
    previewRequestRef.current = requestNo

    // EDT-01 POST /api/v1/journeys/{journeyId}/edit/preview { operations }
    // 실제 모드는 changes · draft로 서버 operations를 만들어요. 조건 변경(conditionChanges)은 보내지 않아요.
    previewJourneyEdit({
      journeyId: journey.journeyId,
      changes,
      draft,
      originalJourney: journey,
      editedJourney,
      availableTimeEnd: conditionDraft?.availableTimeEnd ?? '',
    })
      .then((data) => {
        if (previewRequestRef.current === requestNo) setPreview({ state: 'ready', data, message: null })
      })
      .catch((error) => {
        if (previewRequestRef.current !== requestNo) return
        // 서버 업무 오류·조건만 변경 안내는 그 문구, 그 밖은 확인 화면 기본 문구
        setPreview({ state: 'error', data: null, message: getErrorMessage(error, null) })
      })
  }

  const handleBackToEdit = () => {
    setStep('EDIT') // operations는 그대로 → 수정 상태 유지
    window.scrollTo(0, 0)
  }

  const handleApply = async () => {
    if (applying) return
    setApplying(true)
    try {
      // EDT-02: 실제 모드는 EDT-01과 같은 changes · draft 변환으로 /edit/apply에 저장해요 (journeyEditApi)
      await applyJourneyEdit({
        journeyId: journey.journeyId,
        changes,
        draft,
        operations,
        conditionChanges: conditionDraft ? toConditionPayload(conditionDraft, conditionChanges) : {},
      })
      // B-1로 돌아가면 B-1이 JRN-02를 다시 읽어 저장된 수정본을 보여줘요. (mock 모드는 원래 Journey 그대로)
      goBackToJourney()
    } catch (error) {
      setApplying(false)
      setNotice(getErrorMessage(error, '적용하지 못했어요. 다시 시도해 주세요.'))
    }
  }

  // ---- 뒤로가기 ----
  const handleBack = () => {
    if (step === 'CONFIRM') {
      handleBackToEdit()
      return
    }
    if (hasChanges) {
      setLeaveOpen(true) // 바뀐 게 있으면 먼저 물어봐요
      return
    }
    goBackToJourney()
  }

  return (
    <div className="b1-page m2-page">
      <Header title="Journey 수정" onBack={handleBack} />

      <main className="b1-content m2-content">
        {isLoading && <p className="b1-status">일정을 불러오는 중이에요.</p>}
        {!isLoading && error && (
          <JourneyLoadError
            error={error}
            onRetry={() => setReloadCount((count) => count + 1)}
            onGoList={() => navigate('/journeys')}
          />
        )}

        {!isLoading && journey && editedRoute && step === 'EDIT' && (
          <>
            <section className="m2-heading">
              <div className="m2-heading-row">
                <h1 className="m2-title">여행 전 일정 수정</h1>
                <button
                  type="button"
                  className="m2-reset"
                  onClick={handleReset}
                  disabled={!hasChanges}
                >
                  ↺ 처음으로 되돌리기
                </button>
              </div>
              <p className="m2-subtitle">{journey.title}</p>
            </section>

            <section className="m2-banner">
              <strong className="m2-banner-title">여행 시작 전 · 기존 Journey를 수정하고 있어요</strong>
              <span className="m2-banner-text">변경된 항목은 주황색으로 표시돼요.</span>
            </section>

            <ConditionSummary
              labels={buildConditionLabels(conditionView.conditions, conditionView.quickAnswers)}
              returnArrivalTime={beforeReturn}
              returnPlace={journey.origin?.name}
              showReturnDate={originalRoute.dayCount > 1}
              status={conditionView.status}
              note={conditionView.note}
              onRetry={conditionView.retry}
            />

            {/* 보행 선호 · 음식 요청 · 집 도착 희망 시각만 제한적으로 고쳐요 (D-3 전체 재입력 아님)
                실제 모드는 세션 조건을 불러왔을 때만 보여줘요 */}
            {originalConditions && (
              <ConditionEditPanel
                open={conditionOpen}
                onToggle={setConditionOpen}
                original={originalConditions}
                draft={conditionDraft}
                changedKeys={conditionChanges.map((change) => change.key)}
                error={conditionError}
                editedReturn={afterReturn}
                onChange={handleConditionChange}
              />
            )}

            <p className="m2-hint">↑ ↓ 버튼으로 순서를 바꾸고, 빼기 · 바꾸기로 장소를 조정하세요.</p>

            <EditableJourneyList
              route={editedRoute}
              draft={draft}
              marks={marks}
              onMove={handleMove}
              onRemove={handleRemove}
              onReplace={setReplaceItemId}
            />

            <EditChangeSummary
              changes={changes}
              conditionChanges={conditionChanges}
              beforeReturn={beforeReturn}
              afterReturn={afterReturn}
              deltaMin={diffMinutes(beforeReturn, afterReturn)}
            />

            <div className="m2-footer">
              <button type="button" className="m2-cta" onClick={handleOpenConfirm} disabled={!canConfirm}>
                변경사항 확인
              </button>
            </div>
          </>
        )}

        {/* 실제 모드: 서버는 세션의 원래 집 도착 희망 시각으로 판단해요 (바꾼 값은 아직 서버로 안 가요) */}
        {!isLoading && journey && editedRoute && step === 'CONFIRM' && (
          <EditPreview
            originalRoute={confirmOriginalRoute}
            editedRoute={confirmEditedRoute}
            serverPreview={!EDIT_PREVIEW_IS_MOCK}
            changes={changes}
            conditionChanges={conditionChanges}
            availableTimeEnd={
              EDIT_PREVIEW_IS_MOCK ? conditionDraft?.availableTimeEnd ?? '' : originalConditions?.availableTimeEnd ?? ''
            }
            marks={marks}
            preview={preview}
            applying={applying}
            onBack={handleBackToEdit}
            onApply={handleApply}
          />
        )}
      </main>

      {replaceItem && (
        <ReplacePlaceSheet
          key={replaceItem.itemId}
          item={replaceItem}
          journeyId={journey.journeyId}
          region={journey.region}
          onSelect={handleSelectCandidate}
          onClose={closeSheet}
        />
      )}

      <LeaveEditConfirm
        open={leaveOpen}
        onStay={stayEditing}
        onLeave={() => {
          setLeaveOpen(false)
          goBackToJourney() // 수정본은 버리고 원본 그대로 B-1로
        }}
      />
      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default JourneyEditPage
