import { useEffect, useMemo, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'

import Badge from '../components/common/Badge.jsx'
import Header from '../components/common/Header.jsx'
import { USE_MOCK_API, getErrorMessage } from '../api/apiClient.js'
import { getJourney, saveJourneyMemo } from '../api/journeyApi.js'
import {
  CAN_UNLINK_PHOTO,
  SERVER_PHOTO_ACCEPT,
  autoMatchServerPhotos,
  getJourneyRecord,
  matchJourneyPhoto,
  saveJourneyRecord,
  updateJourneyPhotoMemo,
  uploadJourneyPhotos,
  uploadServerPhoto,
} from '../api/journeyRecordApi.js'
import { generateJourneyStory, getJourneyStory, peekJourneyStory } from '../api/journeyStoryApi.js'
import { writeJourneyRecord } from '../mocks/data/journeyRecords.js'
import { buildProgressEntries, getInitialCompletedKeys } from './manage/progressStatus.js'
import { getJourneyRuntime } from './manage/journeyRuntimeStore.js'
import { buildJourneyRoute } from './journey/journeyRoute.js'
import MemoryNote from './record/MemoryNote.jsx'
import PhotoMatchSheet from './record/PhotoMatchSheet.jsx'
import PhotoRecordSection from './record/PhotoRecordSection.jsx'
import RecordRoleIntro from './record/RecordRoleIntro.jsx'
import VisitReview from './record/VisitReview.jsx'
import { upsertPhotos, useJourneyPhotos } from './record/useJourneyPhotos.js'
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

  실제 API 모드 (VITE_USE_MSW=false) — 여행 메모와 방문 완료 표시만 서버를 써요
  - Journey: 들어올 때마다 getJourney(JRN-02)로 다시 받아요. M-1 보관함 값이 있어도 쓰지 않아요.
    (M-1 종료 직후 · R-3 종료 탭 재진입 · 새로고침 모두 같은 경로)
  - 방문 장소: data.items[].completed / 모드(여행 중·종료): data.status (COMPLETED면 종료, 그 밖은 여행 중)
  - 메모: data.memo로 입력칸을 채우고, 저장은 JRN-05 PUT .../memo (빈 입력은 null로 지움)
      '기록 저장 후 여행으로 돌아가기'(여행 중) · 'AI 여행기 만들기'(종료: 메모 저장 성공 → 여행기 생성 → R-2)
      종료 화면에는 따로 '메모 저장' 버튼이 없어요(실제·mock 모두). 메모는 'AI 여행기 만들기' 때 한 번 저장돼요.
      이미 여행기가 있으면('AI 여행기 보기') 저장할 길이 없으니 메모 칸은 읽기 전용이에요.
      저장 중엔 버튼·입력칸을 잠그고, 실패하면 입력한 글과 화면을 그대로 두고 다시 시도할 수 있어요.
  - 처음 조회 실패: 메모 칸을 그리지 않고 '다시 시도'만 보여줘요 → 빈 값으로 서버 메모를 덮어쓰지 않아요.
  - 사진 (2026-11-19): 들어올 때 PHO-05 GET으로 서버 사진을 읽어요(자동 매칭 API를 조회용으로 부르지 않아요).
      사진 추가 → 브라우저 미리보기(올리는 중) → PHO-01 업로드 성공한 사진만 서버 사진으로 바꿔요 → PHO-02 자동 연결
      업로드 실패한 사진은 '업로드 실패'로 남고(서버에 저장된 것처럼 보이지 않음) 다시 올리거나 목록에서 뺄 수 있어요.
      '연결·메모 수정' 시트: 실제 방문 장소로 연결(PHO-03) · 사진 메모(PHO-04). 연결 해제·사진 삭제 API는 없어서 막아 둬요.
      다른 여행으로 바뀌면 이전 여행의 늦은 응답은 화면에 넣지 않아요.

  주소 뒤 임시 확인용: ?photoUpload=ERROR / ?recordSave=ERROR / ?story=ERROR (여행기 생성 실패)
  (M-1 주소에 붙이면 M-1 → R-1 → R-2까지 그대로 넘어가요)
*/
const IDLE = { status: 'idle', error: '' }

// 서버 오류 문구 앞의 'file: ' 같은 필드 이름은 빼고 보여줘요
function photoErrorMessage(error, fallback) {
  return getErrorMessage(error, fallback).replace(/^[A-Za-z]+: /, '')
}
// 실제 API 모드: Journey·방문 완료·여행 상태·메모를 서버(JRN-02/05) 기준으로 써요
const SERVER_MODE = !USE_MOCK_API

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

  // M-1이 맡겨 둔 진행 상태 (없으면 null). 실제 모드에서는 서버 조회가 기준이라 읽지 않아요.
  const runtime = SERVER_MODE ? null : getJourneyRuntime(journeyId)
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
  // 실제 모드 메모 입력값 { journeyId, value }. null이면 서버 memo를 그대로 보여줘요.
  const [memoDraft, setMemoDraft] = useState(null)
  // 실제 모드: 이 Journey에 AI 여행기가 이미 있는지 (STY-02) { journeyId, story | null }
  const [serverStory, setServerStory] = useState(null)
  // 저장 중복 요청 막기 (같은 순간 두 번 눌러도 한 번만)
  const savingRef = useRef(false)
  // 'AI 여행기 만들기' 진행 중 (저장 → 생성 → 이동 전체)
  const creatingRef = useRef(false)
  // 업로드 다시 시도용 원본 파일 (화면 실행 중에만)
  const filesRef = useRef(new Map())
  // 실제 모드 사진: 서버 목록(PHO-05) + 아직 서버에 없는 사진(올리는 중 · 업로드 실패, 브라우저 미리보기)
  const serverPhotos = useJourneyPhotos(journeyId, { enabled: SERVER_MODE })
  const replaceServerPhotos = serverPhotos.replacePhotos
  const [pendingPhotos, setPendingPhotos] = useState([]) // [{ ...photo, journeyId }]
  const [photoNote, setPhotoNote] = useState({ journeyId: null, text: '' }) // 자동 연결 실패 안내
  const [photoSave, setPhotoSave] = useState(IDLE) // 연결·메모 저장 상태 (시트 안)
  // 지금 보고 있는 여행 (업로드가 끝났을 때 다른 여행으로 바뀌었는지 확인)
  const journeyIdRef = useRef(journeyId)
  useEffect(() => {
    journeyIdRef.current = journeyId
  }, [journeyId])

  // Journey: 보관함에 없을 때만 불러와요 (실제 모드는 보관함을 안 쓰니 항상 서버 조회)
  // 실제 모드: completedKeys는 서버 items[].completed 기준(getInitialCompletedKeys)이에요.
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
  const mode = SERVER_MODE
    ? journey?.status === 'COMPLETED'
      ? 'COMPLETED'
      : 'IN_PROGRESS'
    : location.state?.mode ?? (runtime?.journeyStatus === 'COMPLETED' ? 'COMPLETED' : 'IN_PROGRESS')
  const isCompleted = mode === 'COMPLETED'
  const completedKeys = useMemo(() => loaded?.completedKeys ?? [], [loaded])
  const visitedStops = useMemo(() => getVisitedStops(journey, completedKeys), [journey, completedKeys])
  const photos = useMemo(
    () =>
      SERVER_MODE
        ? [...serverPhotos.photos, ...pendingPhotos.filter((photo) => photo.journeyId === journeyId)]
        : record?.photos ?? [],
    [record, serverPhotos.photos, pendingPhotos, journeyId],
  )
  const { groups, unlinked, resolved } = useMemo(() => groupPhotos(photos, visitedStops), [photos, visitedStops])
  const serverMemo = journey?.memo ?? ''
  const memo = SERVER_MODE
    ? memoDraft?.journeyId === journeyId
      ? memoDraft.value
      : serverMemo
    : record?.memo ?? ''
  const storyReady = canCreateStory({ visitedStops, resolvedPhotos: resolved, memo })
  const matchTarget = resolved.find((photo) => photo.id === matchTargetId) ?? null
  const isSaving = save.status === 'saving'
  const isGenerating = storyGen.status === 'generating'
  // 이미 만든 여행기가 있으면 다시 만들지 않고 R-2로 가요(사용자가 고친 본문을 덮어쓰지 않게)
  // 실제 모드는 종료된 Journey일 때 STY-02로 확인해요. 확인 전에는 버튼을 잠깐 막아요.
  const storyChecked = !SERVER_MODE || !isCompleted || serverStory?.journeyId === journeyId
  const existingStory = SERVER_MODE
    ? serverStory?.journeyId === journeyId
      ? serverStory.story
      : null
    : peekJourneyStory(journeyId)

  useEffect(() => {
    if (!SERVER_MODE || !isCompleted || serverStory?.journeyId === journeyId) return undefined
    let ignore = false
    getJourneyStory(journeyId)
      .then((story) => {
        if (!ignore) setServerStory({ journeyId, story })
      })
      .catch(() => {
        // 확인에 실패해도 만들기는 할 수 있어요. 이미 있으면 STY-01이 409 → 기존 여행기로 열어요.
        if (!ignore) setServerStory({ journeyId, story: null })
      })
    return () => {
      ignore = true
    }
  }, [isCompleted, journeyId, serverStory])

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

  /*
    실제 모드 업로드: 사진마다 PHO-01 → 성공한 사진만 서버 사진(서버 photoId · fileUrl)으로 바꿔요.
    한 장이라도 성공하면 PHO-02 자동 연결 결과(사진 전체)로 목록을 맞춰요.
    끝났을 때 다른 여행 화면이면 결과를 이 화면에 넣지 않아요(서버에는 원래 여행으로 저장돼요).
  */
  const runServerUpload = async (targets) => {
    const targetJourneyId = journeyId
    setUpload({ status: 'uploading', error: '' })
    setPhotoNote({ journeyId: null, text: '' })
    const results = await Promise.all(
      targets.map(async (target) => {
        try {
          if (!target.file) throw new Error('NO_FILE')
          return { target, photo: await uploadServerPhoto(targetJourneyId, target.file) }
        } catch (error) {
          return { target, error }
        }
      }),
    )
    const byClientId = new Map(results.map((result) => [result.target.clientId, result]))
    setPendingPhotos((list) =>
      list.flatMap((photo) => {
        const result = byClientId.get(photo.id)
        if (!result) return [photo]
        if (result.photo) {
          URL.revokeObjectURL(photo.previewUrl)
          filesRef.current.delete(photo.id)
          return []
        }
        return [
          {
            ...photo,
            uploadStatus: 'FAILED',
            uploadError: photoErrorMessage(result.error, '사진을 올리지 못했어요.'),
          },
        ]
      }),
    )
    if (journeyIdRef.current !== targetJourneyId) return

    const uploaded = results.filter((result) => result.photo).map((result) => result.photo)
    const failed = results.filter((result) => result.error)
    if (uploaded.length > 0) {
      replaceServerPhotos(targetJourneyId, (list) => upsertPhotos(list, uploaded))
      try {
        const matched = await autoMatchServerPhotos(targetJourneyId)
        if (journeyIdRef.current === targetJourneyId) replaceServerPhotos(targetJourneyId, () => matched)
      } catch {
        setPhotoNote({
          journeyId: targetJourneyId,
          text: '사진은 저장했어요. 자동 연결은 하지 못해서, 방문한 장소를 직접 골라 주세요.',
        })
      }
    }
    if (journeyIdRef.current !== targetJourneyId) return
    setUpload(
      failed.length > 0
        ? {
            status: 'error',
            error: `${failed.length}장을 올리지 못했어요. ${photoErrorMessage(failed[0].error, '')} 다시 올리거나 목록에서 빼 주세요.`
              .replace(/\s+/g, ' ')
              .trim(),
          }
        : IDLE,
    )
  }

  const handleAddFiles = (files) => {
    const stamp = Date.now()
    const added = files.map((file, index) => {
      const id = `local-${stamp}-${index}`
      filesRef.current.set(id, file)
      return {
        id,
        journeyId,
        previewUrl: URL.createObjectURL(file), // 브라우저 안에서만 보는 미리보기 주소
        takenAt: null,
        journeyItemId: null,
        matchStatus: MATCH_STATUS.NEEDS_CHECK,
        matchMethod: null,
        memo: '',
        uploadStatus: 'UPLOADING',
        isSample: false,
      }
    })
    const targets = added.map((photo) => ({ clientId: photo.id, file: filesRef.current.get(photo.id) }))
    if (SERVER_MODE) {
      setPendingPhotos((list) => [...list, ...added])
      runServerUpload(targets)
      return
    }
    updatePhotos((list) => [...list, ...added])
    runUpload(targets)
  }

  const handleRetryUpload = (photoId) => {
    const targets = [{ clientId: photoId, file: filesRef.current.get(photoId) ?? null }]
    if (SERVER_MODE) {
      setPendingPhotos((list) =>
        list.map((photo) => (photo.id === photoId ? { ...photo, uploadStatus: 'UPLOADING', uploadError: '' } : photo)),
      )
      runServerUpload(targets)
      return
    }
    updatePhotos((list) => list.map((photo) => (photo.id === photoId ? { ...photo, uploadStatus: 'UPLOADING' } : photo)))
    runUpload(targets)
  }

  // 실제 모드: 업로드에 실패한 사진(서버에 없는 브라우저 미리보기)만 목록에서 빼요. 서버 사진 삭제는 아니에요.
  const handleRemoveFailed = (photoId) => {
    setPendingPhotos((list) =>
      list.filter((photo) => {
        if (photo.id !== photoId) return true
        URL.revokeObjectURL(photo.previewUrl)
        filesRef.current.delete(photo.id)
        return false
      }),
    )
    if (upload.status === 'error') setUpload(IDLE)
  }

  const openPhotoSheet = (photoId) => {
    setPhotoSave(IDLE)
    setMatchTargetId(photoId)
  }
  const closePhotoSheet = () => {
    if (photoSave.status === 'saving') return
    setMatchTargetId(null)
  }

  /*
    연결·메모 저장 (시트의 '저장')
    - mock: journeyItemId null = 미연결로 두기. 임시 보관함에 바로 반영
    - 실제: 연결이 바뀌었으면 PHO-03, 메모가 바뀌었으면 PHO-04. 성공 응답으로만 화면을 바꿔요.
            journeyItemId null = 연결은 그대로(연결 해제 API 없음). 실패하면 시트를 열어 둔 채 오류를 보여줘요.
  */
  const handleSavePhoto = async ({ journeyItemId, memo }) => {
    const target = matchTarget
    if (!target) return
    const currentItemId = target.linked ? target.journeyItemId : null
    const linkChanged = journeyItemId !== currentItemId
    const memoChanged = memo !== (target.memo ?? '')

    if (!SERVER_MODE) {
      // mock은 예전 '연결하기'처럼 고른 연결을 그대로 저장해요(미연결로 두기 포함)
      setMatchTargetId(null)
      await matchJourneyPhoto(target.id, journeyItemId)
      updatePhotos((list) =>
        list.map((photo) => {
          if (photo.id !== target.id) return photo
          const next = { ...photo, memo }
          return journeyItemId == null
            ? { ...next, journeyItemId: null, matchStatus: MATCH_STATUS.UNMATCHED, matchMethod: null }
            : { ...next, journeyItemId, matchStatus: MATCH_STATUS.MANUAL, matchMethod: 'MANUAL' }
        }),
      )
      return
    }

    if (photoSave.status === 'saving') return
    const targetJourneyId = journeyId
    setPhotoSave({ status: 'saving', error: '' })
    try {
      if (linkChanged && journeyItemId != null) {
        const matched = await matchJourneyPhoto(target.photoId, journeyItemId)
        replaceServerPhotos(targetJourneyId, (list) => upsertPhotos(list, [matched]))
      }
      if (memoChanged) {
        const updated = await updateJourneyPhotoMemo(target.photoId, memo)
        replaceServerPhotos(targetJourneyId, (list) => upsertPhotos(list, [updated]))
      }
      setPhotoSave(IDLE)
      setMatchTargetId(null)
    } catch (error) {
      setPhotoSave({
        status: 'error',
        error: photoErrorMessage(error, '사진 정보를 저장하지 못했어요. 고른 값은 그대로 있어요. 다시 시도해 주세요.'),
      })
    }
  }

  const handleMemoChange = (value) => {
    if (save.status === 'error') setSave(IDLE)
    if (SERVER_MODE) setMemoDraft({ journeyId, value })
    else setRecord((prev) => ({ ...prev, memo: value }))
  }
  const retryLoad = () => setLoaded(null)
  const handleIntroConfirm = () => setRecord((prev) => ({ ...prev, introSeen: true }))

  const goBackToProgress = () => {
    if (cameFromProgress) navigate(-1)
    else navigate('/journey/progress', { state: { journeyId }, replace: true })
  }

  // 실제 모드 저장: JRN-05 메모만. 성공 응답(Journey 상세)으로 화면을 맞춰요.
  // 돌려주는 값은 mock saveRecord와 같은 모양 { memo }, 실패하면 null (입력값·화면은 그대로)
  const saveServerMemo = async () => {
    if (savingRef.current || !journey) return null
    savingRef.current = true
    setSave({ status: 'saving', error: '' })
    try {
      const updated = await saveJourneyMemo(journeyId, memo)
      const nextJourney = updated?.journeyId ? updated : { ...journey, memo: memo === '' ? null : memo }
      setLoaded({
        journeyId,
        journey: nextJourney,
        completedKeys: getInitialCompletedKeys(buildProgressEntries(buildJourneyRoute(nextJourney))),
        error: null,
      })
      setMemoDraft(null)
      setSave(IDLE)
      return { memo: nextJourney.memo ?? '' }
    } catch (error) {
      setSave({
        status: 'error',
        error: getErrorMessage(error, '메모를 저장하지 못했어요. 입력한 내용은 그대로 있어요. 다시 시도해 주세요.'),
      })
      return null
    } finally {
      savingRef.current = false
    }
  }

  const saveRecord = async () => {
    if (SERVER_MODE) return saveServerMemo()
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
    // 한 번 누르면 저장(메모 PUT 1회) → 생성 → 이동이 끝날 때까지 다시 시작하지 않아요(연타 방지)
    if (!storyReady || creatingRef.current) return
    creatingRef.current = true
    try {
      await createStoryOnce()
    } finally {
      creatingRef.current = false
    }
  }

  const createStoryOnce = async () => {
    setStoryGen(IDLE)
    const saved = await saveRecord()
    if (!saved) return
    const storyInput = buildStoryInput({ journey, visitedStops, resolvedPhotos: resolved, memo: saved.memo })
    setRecord((prev) => ({ ...prev, storyInput }))
    setStoryGen({ status: 'generating', error: '' })
    try {
      // 실제 모드: STY-01 (본문 없음). 409 DUPLICATE_STORY면 기존 여행기(STY-02)를 받아 와요.
      const story = await generateJourneyStory(journeyId, storyInput, { scenario: storyScenario })
      if (SERVER_MODE) setServerStory({ journeyId, story })
      setStoryGen(IDLE)
      openStory()
    } catch (error) {
      const fallback = '여행기를 만들지 못했어요. 기록은 그대로 있어요. 다시 시도해 주세요.'
      // 502 LLM_CALL_FAILED는 서버 연결 문제가 아니라 AI 생성 실패예요(아무것도 저장되지 않음 → 다시 시도)
      setStoryGen({
        status: 'error',
        error: error?.code === 'LLM_CALL_FAILED' ? fallback : getErrorMessage(error, fallback),
      })
    }
  }

  // 종료 + 이미 여행기 있음: 'AI 여행기 보기'만 있고 메모를 저장할 길이 없어서 편집을 막아요
  const memoLocked = isCompleted && Boolean(existingStory)

  const isLoading = !loaded || loaded.journeyId !== journeyId || !record || record.journeyId !== journeyId
  // 실제 모드 사진 영역 상태: 서버 목록을 다 받기 전 · 실패하면 사진 추가를 막아요(빈 목록으로 오해하지 않게)
  const photoLoad = SERVER_MODE ? { status: serverPhotos.status, onRetry: serverPhotos.retry } : null
  const photoListReady = !SERVER_MODE || serverPhotos.status === 'ready'
  const uploadNote = photoNote.journeyId === journeyId ? photoNote.text : ''

  return (
    <div className="b1-page r1-page">
      <Header title="오늘의 여행 기록" onBack={goBackToProgress} />

      <main className="b1-content r1-content">
        {isLoading && !loaded?.error && <p className="b1-status">여행 기록을 불러오는 중이에요.</p>}
        {loaded?.error && (
          <div className="r1-load-error">
            <p className="b1-status">
              {SERVER_MODE
                ? getErrorMessage(loaded.error, '여행 정보를 불러오지 못했어요.')
                : '여행 정보를 불러오지 못했어요.'}
            </p>
            {SERVER_MODE && (
              <button type="button" className="b1-plain-button" onClick={retryLoad}>
                다시 시도
              </button>
            )}
          </div>
        )}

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
              note={uploadNote}
              loadState={photoLoad}
              canAdd={photoListReady}
              accept={SERVER_MODE ? SERVER_PHOTO_ACCEPT : 'image/*'}
              onAddFiles={handleAddFiles}
              onEditMatch={openPhotoSheet}
              onRetryUpload={handleRetryUpload}
              onRemoveFailed={SERVER_MODE ? handleRemoveFailed : null}
            />

            <VisitReview visitedStops={visitedStops} resolvedPhotos={resolved} />

            <MemoryNote
              value={memo}
              onChange={handleMemoChange}
              disabled={isSaving || isGenerating || memoLocked}
              hint={memoLocked ? '이미 만든 여행기가 있어서 메모는 여기서 고칠 수 없어요.' : ''}
            />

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
                    disabled={(!storyReady && !existingStory) || isSaving || isGenerating || !storyChecked}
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
          allowUnlink={CAN_UNLINK_PHOTO}
          saving={photoSave.status === 'saving'}
          error={photoSave.status === 'error' ? photoSave.error : ''}
          onSave={handleSavePhoto}
          onClose={closePhotoSheet}
        />
      )}
    </div>
  )
}

export default JourneyRecordPage
