import { useCallback, useEffect, useRef, useState } from 'react'
import { useLocation, useNavigate, useParams } from 'react-router'

import Header from '../components/common/Header.jsx'
import { peekJourneyRecord } from '../api/journeyRecordApi.js'
import { getJourneyStory, rateJourneyStory, saveJourneyStoryBody } from '../api/journeyStoryApi.js'
import TempNotice from './journey/TempNotice.jsx'
import { tripDateText } from './record/recordHelpers.js'
import StoryActions from './story/StoryActions.jsx'
import StoryBody from './story/StoryBody.jsx'
import StoryKkomiGuide from './story/StoryKkomiGuide.jsx'
import StoryPhotoStrip from './story/StoryPhotoStrip.jsx'
import StoryShareSheet from './story/StoryShareSheet.jsx'
import TripRating from './story/TripRating.jsx'
import { STORY_COPY } from './story/storyCopy.js'
import { STORY_VIEW_MODE, getStoryPhotos } from './story/storyHelpers.js'

import './JourneyPage.css'
import './JourneyStoryPage.css'

/*
  R-2 AI 여행기 및 평가 (Figma 34:687)
  주소: /journey/:journeyId/story

  들어오는 길
  - R-1(여행 종료 후) 'AI 여행기 만들기' → R-1에서 기록 저장 + mock 생성(STY-01 자리) → 성공하면 여기로 (EDITABLE)
  - R-3 종료 탭(여행기 있음) → state { viewMode: 'READ_ONLY', from: 'R3' }
  - TODO(R-5): 저장된 여행기 목록에서도 READ_ONLY로 열어요.
                   READ_ONLY는 본문·사진·기존 평가를 보여주고, '수정하기'를 눌러야 고칠 수 있어요.

  데이터
  - 여행기: journeyStoryApi (STY-02 자리, journeyId 기준 mock 보관함)
  - 사진: R-1 기록에서 읽기만 해요(peekJourneyRecord). R-2는 R-1 기록·M-1 진행 상태를 바꾸지 않아요.
  - 여행기 저장(STY-03)과 평가(STY-04)는 따로예요. 평가를 안 해도 저장한 여행기는 남아요.

  주소 뒤 임시 확인용: ?storySave=ERROR (저장 실패) / ?rating=ERROR (평가 실패)
  (생성 실패 ?story=ERROR 는 R-1에서 확인해요. M-1 주소에 붙이면 R-1 → R-2까지 그대로 넘어가요)
*/
const IDLE = { status: 'idle', error: '' }
// 평가 완료 문구를 보여주는 시간 → 그다음 R-3 종료 탭으로 이동
const RATING_DONE_DELAY_MS = 1200

function JourneyStoryPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const { journeyId } = useParams()
  const searchParams = new URLSearchParams(location.search)
  const saveScenario = searchParams.get('storySave')
  const ratingScenario = searchParams.get('rating')
  // R-1(만들기)·R-3(목록)에서 들어왔으면 뒤로가기는 그 화면으로
  const cameFromScreen = Boolean(location.state?.from)

  const [loaded, setLoaded] = useState(null) // { journeyId, story | null }
  const [viewMode, setViewMode] = useState(location.state?.viewMode ?? STORY_VIEW_MODE.EDITABLE)
  const [isEditing, setIsEditing] = useState(false)
  const [draft, setDraft] = useState('')
  const [save, setSave] = useState(IDLE)
  const [shareOpen, setShareOpen] = useState(false)
  const [notice, setNotice] = useState('')
  // 평가 선택값 (제출 전에도 화면에 남아 있어요. 실패해도 지우지 않아요)
  const [choice, setChoice] = useState(null) // { rating, reuseIntent } — null이면 저장된 값을 써요
  const [rate, setRate] = useState(IDLE)
  const moveTimerRef = useRef(null)

  // 평가 후 R-3 이동 예약은 화면을 떠나면 취소해요
  useEffect(() => () => clearTimeout(moveTimerRef.current), [])

  useEffect(() => {
    let ignore = false
    getJourneyStory(journeyId).then((story) => {
      if (!ignore) setLoaded({ journeyId, story })
    })
    return () => {
      ignore = true
    }
  }, [journeyId])

  const story = loaded?.journeyId === journeyId ? loaded.story : null
  const isLoading = !loaded || loaded.journeyId !== journeyId
  const isReadOnly = viewMode === STORY_VIEW_MODE.READ_ONLY
  const setStory = (next) => setLoaded({ journeyId, story: next })

  // R-1 기록은 읽기만 (사진 미리보기 주소 재사용)
  const recordPhotos = peekJourneyRecord(journeyId)?.photos ?? []
  const photos = story ? getStoryPhotos(story.storyInput, recordPhotos) : []

  const rating = choice?.rating ?? story?.rating ?? null
  const reuseIntent = choice ? choice.reuseIntent : story?.reuseIntent ?? null
  const ratingDirty = !!story && (rating !== story.rating || reuseIntent !== story.reuseIntent)

  const goBack = () => {
    if (cameFromScreen) navigate(-1)
    else navigate(`/journey/${journeyId}/record`, { state: { mode: 'COMPLETED' }, replace: true })
  }

  // ---------- 본문 수정·저장 ----------
  const handleStartEdit = () => {
    if (isReadOnly) setViewMode(STORY_VIEW_MODE.EDITABLE)
    setDraft(story.body)
    setSave(IDLE)
    setIsEditing(true)
  }

  // 취소 → 마지막 저장/생성 본문(story.body)으로 돌아가요
  const handleCancelEdit = () => {
    setIsEditing(false)
    setDraft('')
    setSave(IDLE)
  }

  const handleSave = async () => {
    const content = isEditing ? draft : story.body
    setSave({ status: 'saving', error: '' })
    try {
      const saved = await saveJourneyStoryBody(journeyId, content, { scenario: saveScenario })
      setStory(saved)
      setIsEditing(false)
      setDraft('')
      setSave(IDLE)
    } catch {
      // 고친 내용(draft)은 그대로 두고 다시 저장할 수 있게 해요
      setSave({ status: 'error', error: '여행기를 저장하지 못했어요. 고친 내용은 그대로 있어요. 다시 시도해 주세요.' })
    }
  }

  const saveStatus =
    save.status !== 'idle' ? save.status : story?.saved && story.body === story.savedBody ? 'saved' : 'idle'
  const canSave = isEditing ? draft.trim().length > 0 : saveStatus !== 'saved'

  // ---------- 공유 (mock) ----------
  const closeShare = useCallback(() => setShareOpen(false), [])
  const closeNotice = useCallback(() => setNotice(''), [])
  const handleCopyLink = () => {
    setShareOpen(false)
    // TODO(공유): 공개 범위·공유 링크가 정해지면 navigator.clipboard.writeText(공유 주소)
    setNotice('공유 링크는 아직 준비 중이에요. 공개 범위가 정해지면 연결할게요.')
  }

  // ---------- 평가 ----------
  const handleRate = (value) => {
    setChoice({ rating: value, reuseIntent })
    if (rate.status === 'error') setRate(IDLE)
  }
  const handleReuse = (value) => {
    setChoice({ rating, reuseIntent: value })
    if (rate.status === 'error') setRate(IDLE)
  }
  const handleSubmitRating = async () => {
    setRate({ status: 'saving', error: '' })
    try {
      // 프론트 mock 필드: { rating, reuseIntent } (설계서 StoryRatingRequestDto와 같은 이름)
      const rated = await rateJourneyStory(journeyId, { rating, reuseIntent }, { scenario: ratingScenario })
      setStory(rated)
      setChoice(null)
      setRate({ status: 'done', error: '' })
      // '평가를 남겼어요.'를 잠깐 보여준 뒤 R-3 종료 탭으로 가요. (여행기 '저장'은 이동하지 않아요)
      clearTimeout(moveTimerRef.current)
      moveTimerRef.current = setTimeout(() => {
        navigate('/journeys', { state: { tab: 'COMPLETED' } })
      }, RATING_DONE_DELAY_MS)
    } catch {
      setRate({ status: 'error', error: '평가를 저장하지 못했어요. 고른 값은 그대로 있어요. 다시 시도해 주세요.' })
    }
  }
  const ratingStatus = rate.status === 'idle' && story?.evaluated ? 'done' : rate.status

  return (
    <div className="b1-page r2-page">
      <Header title="AI 여행기 및 평가" onBack={goBack} />

      <main className="b1-content r2-content">
        {isLoading && <p className="b1-status">여행기를 불러오는 중이에요.</p>}

        {!isLoading && !story && (
          <div className="r2-missing">
            <p>아직 만든 여행기가 없어요.</p>
            <p className="r2-empty">여행 기록 화면에서 'AI 여행기 만들기'를 눌러 주세요.</p>
            <button type="button" className="r2-action" onClick={goBack}>
              여행 기록으로 가기
            </button>
          </div>
        )}

        {!isLoading && story && (
          <>
            <section className="r2-title-block">
              <p className="r2-eyebrow">{STORY_COPY.draftLabel}</p>
              <h1 className="r2-title">{story.storyInput?.title}</h1>
              <p className="r2-date">
                {tripDateText(story.storyInput?.tripDate)}
                {story.storyInput?.tripDate ? ' · ' : ''}
                {STORY_COPY.draftHint}
              </p>
            </section>

            <StoryKkomiGuide message={isReadOnly ? STORY_COPY.kkomiReadOnly : STORY_COPY.kkomiReady} />

            <StoryPhotoStrip photos={photos} />

            <StoryBody
              body={story.body}
              isEditing={isEditing}
              draft={draft}
              onDraftChange={setDraft}
              editLabel={isReadOnly ? '수정하기' : '내용 수정'}
              onStartEdit={handleStartEdit}
            >
              {!isReadOnly && (
                <StoryActions
                  isEditing={isEditing}
                  saveStatus={saveStatus}
                  saveError={save.error}
                  canSave={canSave}
                  onSave={handleSave}
                  onCancelEdit={handleCancelEdit}
                  onShare={() => setShareOpen(true)}
                />
              )}
            </StoryBody>

            <TripRating
              rating={rating}
              reuseIntent={reuseIntent}
              status={ratingStatus}
              error={rate.error}
              dirty={ratingDirty}
              readOnly={isReadOnly}
              onRate={handleRate}
              onReuse={handleReuse}
              onSubmit={handleSubmitRating}
            />
          </>
        )}
      </main>

      {shareOpen && <StoryShareSheet onCopyLink={handleCopyLink} onClose={closeShare} />}
      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default JourneyStoryPage
