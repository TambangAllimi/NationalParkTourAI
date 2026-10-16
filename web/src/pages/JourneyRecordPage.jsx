import { useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'

import Badge from '../components/common/Badge.jsx'
import Header from '../components/common/Header.jsx'
import { getJourney } from '../api/journeyApi.js'
import {
  getJourneyRecord,
  matchJourneyPhoto,
  saveJourneyRecord,
  uploadJourneyPhotos,
} from '../api/journeyRecordApi.js'
import { generateJourneyStory, peekJourneyStory } from '../api/journeyStoryApi.js'
import { writeJourneyRecord } from '../mocks/data/journeyRecords.js'
import { buildProgressEntries, getInitialCompletedKeys } from './manage/progressStatus.js'
import { getJourneyRuntime } from './manage/journeyRuntimeStore.js'
import { buildJourneyRoute } from './journey/journeyRoute.js'
import MemoryNote from './record/MemoryNote.jsx'
import PhotoMatchSheet from './record/PhotoMatchSheet.jsx'
import PhotoRecordSection from './record/PhotoRecordSection.jsx'
import RecordRoleIntro from './record/RecordRoleIntro.jsx'
import VisitReview from './record/VisitReview.jsx'
import {
  MATCH_STATUS,
  buildStoryInput,
  canCreateStory,
  getVisitedStops,
  groupPhotos,
  tripDateText,
} from './record/recordHelpers.js'

import './JourneyPage.css'
import './JourneyProgressPage.css'
import './JourneyRecordPage.css'

/*
  R-1 오늘의 여행기록 (Figma 34:610)
  주소: /journey/:journeyId/record

  두 모드 (location.state.mode)
  - IN_PROGRESS: M-1 '사진 추가'에서 들어와요. 사진·메모를 남기고 '기록 저장 후 여행으로 돌아가기' → M-1.
                 여행은 계속 진행 중이에요. AI 여행기 버튼은 없어요.
  - COMPLETED  : M-1 '여행 종료' 확인 후 들어와요. 실제 방문 기록을 최종 정리하고 'AI 여행기 만들기'
                 → 기록 저장 → mock 여행기 생성(STY-01 자리) → R-2(/journey/:journeyId/story)
  state가 없으면(주소로 바로 들어오면) M-1 진행 상태 보관함의 journeyStatus로 정해요.
  TODO(API 연동): 서버 Journey status(JRN-02/06)로 모드를 정해요. (IN_PROGRESS / COMPLETED)

  데이터
  - Journey·완료 목록: M-1 진행 상태 보관함(journeyRuntimeStore)에서 읽어요 → M-4 재계획이 적용된 현재 Journey 기준
    보관함이 비어 있으면(주소로 바로 진입) getJourney()로 받고 완료 목록은 처음 상태(출발지만)로 봐요.
  - 사진·메모: journeyRecordApi (지금은 journeyId 기준 in-memory mock). 바꾸면 바로 임시 보관돼서
    M-1에 갔다 와도 남아 있어요. '저장' 버튼은 서버 저장 자리(mock)예요.

  주소 뒤 임시 확인용: ?photoUpload=ERROR / ?recordSave=ERROR / ?story=ERROR (여행기 생성 실패)
  (M-1 주소에 붙이면 M-1 → R-1 → R-2까지 그대로 넘어가요)
*/
const IDLE = { status: 'idle', error: '' }

// 화면 state의 record에서 journeyId 표시값을 뺀 저장용 모양
function toStoredRecord(record) {
  const data = { ...record }
  delete data.journeyId
  return data
}

function JourneyRecordPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { journeyId } = useParams()
  const searchParams = new URLSearchParams(location.search)
  const uploadScenario = searchParams.get('photoUpload')
  const saveScenario = searchParams.get('recordSave')
  const storyScenario = searchParams.get('story')

  // M-1이 맡겨 둔 진행 상태 (없으면 null)
  const runtime = getJourneyRuntime(journeyId)
  const mode = location.state?.mode ?? (runtime?.journeyStatus === 'COMPLETED' ? 'COMPLETED' : 'IN_PROGRESS')
  const isCompleted = mode === 'COMPLETED'
  // M-1(사진 추가·여행 종료) 또는 R-3(종료 여행 '기록 정리하기')에서 들어왔으면 뒤로가기는 그 화면으로
  const cameFromProgress = Boolean(location.state?.from)

  const [loaded, setLoaded] = useState(() =>
    runtime ? { journeyId, journey: runtime.journey, completedKeys: runtime.completedKeys, error: null } : null,
  )
  const [record, setRecord] = useState(null)
  const [upload, setUpload] = useState(IDLE)
  const [save, setSave] = useState(IDLE)
  const [matchTargetId, setMatchTargetId] = useState(null)
  const [storyGen, setStoryGen] = useState(IDLE) // 'idle' | 'generating' | 'error'
  // 업로드 다시 시도용 원본 파일 (화면 실행 중에만)
  const filesRef = useRef(new Map())

  // Journey: 보관함에 없을 때만 불러와요
  useEffect(() => {
    if (loaded?.journeyId === journeyId) return undefined
    let ignore = false
    getJourney(journeyId)
      .then((journey) => {
        if (ignore) return
        const completedKeys = getInitialCompletedKeys(buildProgressEntries(buildJourneyRoute(journey)))
        setLoaded({ journeyId, journey, completedKeys, error: null })
      })
      .catch((error) => {
        if (!ignore) setLoaded({ journeyId, journey: null, completedKeys: [], error })
      })
    return () => {
      ignore = true
    }
  }, [journeyId, loaded])

  // 사진·메모 기록
  useEffect(() => {
    let ignore = false
    getJourneyRecord(journeyId).then((data) => {
      if (!ignore) setRecord({ journeyId, ...data })
    })
    return () => {
      ignore = true
    }
  }, [journeyId])

  // 바뀐 기록은 바로 임시 보관해요(M-1에 갔다 와도 남게). 서버 저장은 아래 '저장' 버튼에서.
  useEffect(() => {
    if (!record || record.journeyId !== journeyId) return
    writeJourneyRecord(journeyId, toStoredRecord(record))
  }, [record, journeyId])

  const journey = loaded?.journeyId === journeyId ? loaded.journey : null
  const completedKeys = useMemo(() => loaded?.completedKeys ?? [], [loaded])
  const visitedStops = useMemo(() => getVisitedStops(journey, completedKeys), [journey, completedKeys])
  const photos = useMemo(() => record?.photos ?? [], [record])
  const { groups, unlinked, resolved } = useMemo(() => groupPhotos(photos, visitedStops), [photos, visitedStops])
  const memo = record?.memo ?? ''
  const storyReady = canCreateStory({ visitedStops, resolvedPhotos: resolved, memo })
  const matchTarget = resolved.find((photo) => photo.id === matchTargetId) ?? null
  const isSaving = save.status === 'saving'
  const isGenerating = storyGen.status === 'generating'
  // 이미 만든 여행기가 있으면 다시 만들지 않고 R-2로 가요(사용자가 고친 본문을 덮어쓰지 않게)
  const existingStory = peekJourneyStory(journeyId)

  const updatePhotos = (updater) => setRecord((prev) => ({ ...prev, photos: updater(prev.photos) }))

  // 사진 고르기 → 바로 미리보기(로컬) → mock 업로드 → '연결 확인 필요'
  const runUpload = async (targets) => {
    setUpload({ status: 'uploading', error: '' })
    try {
      const results = await uploadJourneyPhotos(journeyId, targets, { scenario: uploadScenario })
      const byClientId = new Map(results.map((result) => [result.clientId, result]))
      updatePhotos((list) =>
        list.map((photo) => {
          const result = byClientId.get(photo.id)
          if (!result) return photo
          filesRef.current.delete(photo.id)
          // 자동 매칭(PHO-02)을 하지 않아서 '연결 확인 필요'로 둬요. 촬영 시각도 만들지 않아요.
          return { ...photo, takenAt: result.takenAt, uploadStatus: 'DONE', matchStatus: MATCH_STATUS.NEEDS_CHECK }
        }),
      )
      setUpload(IDLE)
    } catch {
      const failedIds = new Set(targets.map((target) => target.clientId))
      updatePhotos((list) =>
        list.map((photo) => (failedIds.has(photo.id) ? { ...photo, uploadStatus: 'FAILED' } : photo)),
      )
      setUpload({ status: 'error', error: '사진을 올리지 못했어요. 고른 사진은 남아 있어요. 다시 올려 주세요.' })
    }
  }

  const handleAddFiles = (files) => {
    const stamp = Date.now()
    const added = files.map((file, index) => {
      const id = `local-${stamp}-${index}`
      filesRef.current.set(id, file)
      return {
        id,
        previewUrl: URL.createObjectURL(file), // 브라우저 안에서만 보는 미리보기 주소
        takenAt: null,
        journeyItemId: null,
        matchStatus: MATCH_STATUS.NEEDS_CHECK,
        matchMethod: null,
        uploadStatus: 'UPLOADING',
        isSample: false,
      }
    })
    updatePhotos((list) => [...list, ...added])
    runUpload(added.map((photo) => ({ clientId: photo.id, file: filesRef.current.get(photo.id) })))
  }

  const handleRetryUpload = (photoId) => {
    updatePhotos((list) => list.map((photo) => (photo.id === photoId ? { ...photo, uploadStatus: 'UPLOADING' } : photo)))
    runUpload([{ clientId: photoId, file: filesRef.current.get(photoId) ?? null }])
  }

  // 연결 수정: 실제 방문 장소 → 직접 연결 / null → 미연결
  const handleSelectMatch = async (journeyItemId) => {
    const photoId = matchTargetId
    setMatchTargetId(null)
    await matchJourneyPhoto(photoId, journeyItemId)
    updatePhotos((list) =>
      list.map((photo) =>
        photo.id === photoId
          ? journeyItemId == null
            ? { ...photo, journeyItemId: null, matchStatus: MATCH_STATUS.UNMATCHED, matchMethod: null }
            : { ...photo, journeyItemId, matchStatus: MATCH_STATUS.MANUAL, matchMethod: 'MANUAL' }
          : photo,
      ),
    )
  }

  const handleMemoChange = (value) => setRecord((prev) => ({ ...prev, memo: value }))
  const handleIntroConfirm = () => setRecord((prev) => ({ ...prev, introSeen: true }))

  const goBackToProgress = () => {
    if (cameFromProgress) navigate(-1)
    else navigate('/journey/progress', { state: { journeyId }, replace: true })
  }

  const saveRecord = async () => {
    setSave({ status: 'saving', error: '' })
    try {
      const saved = await saveJourneyRecord(journeyId, toStoredRecord(record), { scenario: saveScenario })
      setRecord({ journeyId, ...saved })
      setSave(IDLE)
      return saved
    } catch {
      setSave({ status: 'error', error: '기록을 저장하지 못했어요. 사진과 메모는 그대로 있어요. 다시 시도해 주세요.' })
      return null
    }
  }

  // 여행 중: 저장 → M-1로 (여행 상태·완료 목록은 그대로)
  const handleSaveAndReturn = async () => {
    const saved = await saveRecord()
    if (saved) goBackToProgress()
  }

  const openStory = () =>
    navigate(`/journey/${journeyId}/story${location.search}`, { state: { viewMode: 'EDITABLE', from: 'R1' } })

  /*
    여행 종료 후 'AI 여행기 만들기'
    1) R-1 기록 저장  2) 확인된 기록만으로 storyInput 준비  3) mock 생성(STY-01 자리) 상태 표시  4) 성공 → R-2
    실패해도 R-1 사진·메모·연결 상태는 그대로예요(다시 시도 가능).
    TODO(STY-01): 실제 연동 때 body는 { journeyId }만 보내고 서버 VisitLogAssembler가 기록을 다시 모아요.
  */
  const handleCreateStory = async () => {
    if (existingStory) {
      openStory()
      return
    }
    if (!storyReady) return
    setStoryGen(IDLE)
    const saved = await saveRecord()
    if (!saved) return
    const storyInput = buildStoryInput({ journey, visitedStops, resolvedPhotos: resolved, memo: saved.memo })
    setRecord((prev) => ({ ...prev, storyInput }))
    setStoryGen({ status: 'generating', error: '' })
    try {
      await generateJourneyStory(journeyId, storyInput, { scenario: storyScenario })
      setStoryGen(IDLE)
      openStory()
    } catch {
      setStoryGen({ status: 'error', error: '여행기를 만들지 못했어요. 기록은 그대로 있어요. 다시 시도해 주세요.' })
    }
  }

  const isLoading = !loaded || loaded.journeyId !== journeyId || !record || record.journeyId !== journeyId

  return (
    <div className="b1-page r1-page">
      <Header title="오늘의 여행 기록" onBack={goBackToProgress} />

      <main className="b1-content r1-content">
        {isLoading && !loaded?.error && <p className="b1-status">여행 기록을 불러오는 중이에요.</p>}
        {loaded?.error && <p className="b1-status">여행 정보를 불러오지 못했어요.</p>}

        {!isLoading && journey && (
          <>
            <RecordRoleIntro mode={mode} introSeen={record.introSeen} onConfirm={handleIntroConfirm} />

            <section className="r1-title-block">
              <h1 className="r1-title">{journey.title}</h1>
              <p className="r1-date">
                {tripDateText(journey.startDate ?? journey.items[0]?.arrivalTime)} · 오늘 기록
              </p>
              <Badge className={`m1-journey-badge${isCompleted ? ' is-ended' : ''}`}>
                {isCompleted ? '여행 종료' : '여행 진행 중'}
              </Badge>
            </section>

            <PhotoRecordSection
              groups={groups}
              unlinked={unlinked}
              uploading={upload.status === 'uploading'}
              error={upload.status === 'error' ? upload.error : ''}
              onAddFiles={handleAddFiles}
              onEditMatch={setMatchTargetId}
              onRetryUpload={handleRetryUpload}
            />

            <VisitReview visitedStops={visitedStops} resolvedPhotos={resolved} />

            <MemoryNote value={memo} onChange={handleMemoChange} />

            <div className="r1-cta-area">
              {save.status === 'error' && (
                <p className="r1-error" role="alert">
                  {save.error}
                </p>
              )}
              {isCompleted ? (
                <>
                  {isGenerating && (
                    <p className="r1-generating" role="status">
                      <span className="r1-spinner" aria-hidden="true" />
                      방문 기록으로 여행기를 정리하고 있어요.
                    </p>
                  )}
                  {storyGen.status === 'error' && (
                    <p className="r1-error" role="alert">
                      {storyGen.error}
                    </p>
                  )}
                  <button
                    type="button"
                    className="r1-cta"
                    onClick={handleCreateStory}
                    disabled={(!storyReady && !existingStory) || isSaving || isGenerating}
                  >
                    {isSaving
                      ? '기록 저장 중…'
                      : isGenerating
                        ? '여행기 정리 중…'
                        : existingStory
                          ? 'AI 여행기 보기'
                          : storyGen.status === 'error'
                            ? '다시 시도'
                            : 'AI 여행기 만들기'}
                  </button>
                  <p className="r1-cta-hint">
                    {existingStory
                      ? '이미 만든 여행기가 있어요. 직접 고친 내용은 그대로 남아 있어요.'
                      : storyReady
                        ? '실제 방문한 장소·연결된 사진·메모만으로 여행기를 만들어요.'
                        : '완료한 장소나 메모가 있어야 AI 여행기를 만들 수 있어요.'}
                  </p>
                </>
              ) : (
                <>
                  <button type="button" className="r1-cta" onClick={handleSaveAndReturn} disabled={isSaving}>
                    {isSaving ? '기록 저장 중…' : '기록 저장 후 여행으로 돌아가기'}
                  </button>
                  <p className="r1-cta-hint">여행이 끝난 뒤 AI 여행기를 만들 수 있어요.</p>
                </>
              )}
            </div>
          </>
        )}
      </main>

      {matchTarget && (
        <PhotoMatchSheet
          photo={matchTarget}
          visitedStops={visitedStops}
          onSelect={handleSelectMatch}
          onClose={() => setMatchTargetId(null)}
        />
      )}
    </div>
  )
}

export default JourneyRecordPage
