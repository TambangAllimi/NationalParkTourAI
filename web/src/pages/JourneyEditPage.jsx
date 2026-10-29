import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import { getJourney } from '../api/journeyApi.js'
import { getErrorMessage } from '../api/apiClient.js'
import { EDIT_PREVIEW_IS_MOCK, applyJourneyEdit, previewJourneyEdit } from '../api/journeyEditApi.js'
import { toPreviewJourneys } from '../api/journeyEditAdapters.js'
import { MOCK_JOURNEY_CONDITIONS } from '../mocks/data/journeys.js'
import ConditionSummary from './journey/ConditionSummary.jsx'
import TempNotice from './journey/TempNotice.jsx'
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

  B-1에서 넘어온 값: location.state = { journeyId, durationType, conditions, quickAnswers }
    - journeyId로 B-1과 같은 Journey(getJourney)를 다시 불러와요. Journey 데이터를 새로 만들지 않아요.
  주소로 바로 들어오면 당일 임시 Journey를 보여줘요.

  상태
    result         원본 Journey (불러온 그대로, 절대 바꾸지 않아요)
    operations     사용자가 누른 편집 목록 (REMOVE / REPLACE / REORDER)
    conditionDraft 수정 중인 조건 { walkLevel, foodRequest, availableTimeEnd } (원래 조건은 B-1 값 그대로)
    conditionOpen  조건 수정 영역 펼침 여부
    replaceItemId  장소 바꾸기 시트를 연 카드 (null이면 닫힘)
    step           'EDIT' | 'CONFIRM'
    preview        변경사항 확인 결과 { state, data, message } (EDT-01)
                   mock 모드: 화면 임시 계산(buildEditedJourney)으로 확인 화면을 그려요
                   실제 모드: 서버 응답 items · before · after로 확인 화면을 그려요 (toPreviewJourneys)
    applying       적용 중 여부 (EDT-02, 지금은 mock)
    leaveOpen      나가기 확인 창
  수정본(draft)은 '원본 + operations'로 매번 계산해요 → 되돌리기 = operations 비우기 + 조건 원래대로
  조건 변경도 장소 편집처럼 draft예요. '적용' 전까지 원래 조건·Journey는 그대로예요.
*/
function JourneyEditPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const journeyId = location.state?.journeyId ?? null
  const conditions = location.state?.conditions ?? MOCK_JOURNEY_CONDITIONS
  const quickAnswers = location.state
    ? location.state.quickAnswers ?? []
    : MOCK_JOURNEY_CONDITIONS.quickAnswers
  const durationType = location.state?.durationType ?? conditions.durationType ?? 'DAY_TRIP'
  const requestKey = journeyId ?? durationType

  const [result, setResult] = useState({ key: null, journey: null, error: null })
  const [operations, setOperations] = useState([])
  // 원래 조건은 처음 받은 값으로 고정해요. (useState 초기값은 처음 한 번만 계산돼요)
  const [originalConditions] = useState(() => getInitialConditions(conditions, quickAnswers))
  const [conditionDraft, setConditionDraft] = useState(originalConditions)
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
  const { journey, error } = result

  // 원본 · 수정본 계산 (원본 journey는 그대로 두고 수정본만 새로 만들어요)
  const originalRoute = useMemo(() => (journey ? buildJourneyRoute(journey) : null), [journey])
  const draft = useMemo(() => (journey ? applyOperations(journey.items, operations) : []), [journey, operations])
  const editedJourney = useMemo(() => (journey ? buildEditedJourney(journey, draft) : null), [journey, draft])
  const editedRoute = useMemo(() => (editedJourney ? buildJourneyRoute(editedJourney) : null), [editedJourney])
  const changes = useMemo(() => (journey ? getEditChanges(journey.items, draft) : []), [journey, draft])
  const marks = useMemo(() => getChangeMarks(changes), [changes])
  const conditionChanges = useMemo(
    () => getConditionChanges(originalConditions, conditionDraft),
    [originalConditions, conditionDraft],
  )
  const conditionError = getConditionError(conditionDraft)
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
    navigate('/journey', { replace: true, state: { journeyId, conditions, quickAnswers } })
  }

  // ---- 1) 수정 화면: 편집은 operations에만 쌓아요 ----
  const addOperation = (operation) => setOperations((prev) => [...prev, operation])

  const handleMove = (itemId, direction) => addOperation({ type: EDIT_TYPE.REORDER, itemId, direction })
  const handleRemove = (itemId) => addOperation({ type: EDIT_TYPE.REMOVE, itemId })
  // 되돌리기: API 호출 없이 장소·조건 모두 원래대로
  const handleReset = () => {
    setOperations([])
    setConditionDraft(originalConditions)
  }

  // 조건 수정도 draft에만 담아요
  const handleConditionChange = (key, value) => {
    setConditionDraft((prev) => ({ ...prev, [key]: value }))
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
      availableTimeEnd: conditionDraft.availableTimeEnd,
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
      // TODO: EDT-02 POST /api/v1/journeys/{journeyId}/edit/apply { operations }
      await applyJourneyEdit({
        journeyId: journey.journeyId,
        operations,
        conditionChanges: toConditionPayload(conditionDraft, conditionChanges),
      })
      // TODO: 지금은 mock 단계라 수정본이 B-1에 영구 반영되지 않아요(B-1은 원래 Journey를 다시 보여줘요).
      //       EDT-02를 연결하면 응답 Journey(또는 JRN-02 재조회)로 B-1이 수정본을 보여줘야 해요.
      goBackToJourney()
    } catch {
      setApplying(false)
      setNotice('적용하지 못했어요. 다시 시도해 주세요.')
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
        {!isLoading && error && <p className="b1-status">일정을 불러오지 못했어요.</p>}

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
              labels={buildConditionLabels(conditions, quickAnswers)}
              returnArrivalTime={beforeReturn}
              returnPlace={journey.origin?.name}
              showReturnDate={originalRoute.dayCount > 1}
            />

            {/* 보행 선호 · 음식 요청 · 집 도착 희망 시각만 제한적으로 고쳐요 (D-3 전체 재입력 아님) */}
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
            availableTimeEnd={EDIT_PREVIEW_IS_MOCK ? conditionDraft.availableTimeEnd : originalConditions.availableTimeEnd}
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
