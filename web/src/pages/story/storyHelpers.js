/*
  R-2 AI 여행기 도우미 (화면 밖 계산)

  mock 여행기는 R-1에서 확인한 기록(storyInput)만 써요.
  - 장소: storyInput.visits의 placeName만 (계획만 있던 장소 X)
  - 시각: visitTime(일정 시각)만
  - 사진: '사진 N장을 남겼다'까지만 (사진 속 내용은 추측하지 않아요)
  - 메모: 사용자가 쓴 문장을 따옴표로 그대로 (메모에 없는 감정·사건은 만들지 않아요)
  TODO(STY-01): 실제 여행기는 서버 StoryGenerationService(Step F, LLM)가 만들어요. 이 함수는 화면 확인용이에요.
*/

// 화면 진입 방식. 지금 R-1 → R-2는 EDITABLE이에요.
// TODO(R-3/R-5): 저장된 여행기를 다시 열 때 READ_ONLY로 넘겨요.
export const STORY_VIEW_MODE = {
  EDITABLE: 'EDITABLE',
  READ_ONLY: 'READ_ONLY',
}

// '2026-10-24T10:30:00+09:00' 또는 '10:30' → '오전 10시 30분'
export function visitTimeText(time) {
  if (!time) return ''
  const hhmm = time.length > 5 ? time.slice(11, 16) : time
  const [hourText, minuteText] = hhmm.split(':')
  const hour = Number(hourText)
  const minute = Number(minuteText)
  if (Number.isNaN(hour)) return ''
  const ampm = hour < 12 ? '오전' : '오후'
  const hour12 = hour % 12 === 0 ? 12 : hour % 12
  return `${ampm} ${hour12}시${minute ? ` ${minute}분` : ''}`
}

function visitSentence(visit, index, total) {
  const when = visitTimeText(visit.visitTime)
  const order = total === 1 ? '' : index === 0 ? '먼저 ' : index === total - 1 ? '마지막으로 ' : '이어서 '
  const photoCount = visit.photoIds?.length ?? 0
  const photoText = photoCount > 0 ? ` 이곳에서 사진 ${photoCount}장을 남겼다.` : ''
  return `${when ? `${when}, ` : ''}${order}${visit.placeName}에 들렀다.${photoText}`
}

// storyInput → 3~4문단 본문 (문단 사이는 빈 줄)
export function buildMockStory(storyInput) {
  const visits = storyInput?.visits ?? []
  const memo = storyInput?.tripMemo?.trim() ?? ''
  const photoCount = visits.reduce((sum, visit) => sum + (visit.photoIds?.length ?? 0), 0)
  const paragraphs = []

  paragraphs.push(
    `오늘은 「${storyInput?.title ?? '오늘의 여행'}」 일정으로 여행을 다녀왔다. ${
      visits.length > 0
        ? `완료로 기록한 방문지는 모두 ${visits.length}곳이다.`
        : '완료로 기록한 방문지는 없어서, 남겨 둔 메모로 하루를 정리해 본다.'
    }`,
  )

  if (visits.length > 0) {
    const sentences = visits.map((visit, index) => visitSentence(visit, index, visits.length))
    // 메모가 없고 방문지가 3곳 이상이면 두 문단으로 나눠 읽기 쉽게 해요(전체 4문단 이하)
    if (!memo && sentences.length >= 3) {
      const half = Math.ceil(sentences.length / 2)
      paragraphs.push(sentences.slice(0, half).join(' '))
      paragraphs.push(sentences.slice(half).join(' '))
    } else {
      paragraphs.push(sentences.join(' '))
    }
  }

  if (memo) {
    paragraphs.push(`여행을 마치며 이렇게 메모를 남겼다. “${memo}”`)
  }

  paragraphs.push(
    photoCount > 0
      ? `이날 방문한 장소와 연결해 둔 사진은 ${photoCount}장이다. 방문 기록과 사진을 다시 보며 오늘의 일정을 정리해 둔다.`
      : '방문 기록을 다시 보며 오늘의 일정을 정리해 둔다.',
  )

  return paragraphs.join('\n\n')
}

// 본문 → 문단 배열 (빈 줄 기준)
export function splitParagraphs(body) {
  return (body ?? '')
    .split(/\n\s*\n/)
    .map((paragraph) => paragraph.trim())
    .filter(Boolean)
}

/*
  R-2에 보여줄 '실제 방문 사진'
  - storyInput에 들어간 사진(방문 장소에 연결된 사진)만
  - 지금 R-1 기록에서도 MATCHED/MANUAL이고 업로드가 끝난(DONE) 사진만
  → 미연결·확인 필요·업로드 실패 사진은 빠져요. 미리보기는 R-1 주소(previewUrl)를 그대로 써요.
*/
const LINKED_STATUSES = new Set(['MATCHED', 'MANUAL'])

export function getStoryPhotos(storyInput, recordPhotos) {
  const placeById = new Map()
  for (const visit of storyInput?.visits ?? []) {
    for (const photoId of visit.photoIds ?? []) placeById.set(photoId, visit.placeName)
  }
  return (recordPhotos ?? [])
    .filter(
      (photo) =>
        placeById.has(photo.id) &&
        LINKED_STATUSES.has(photo.matchStatus) &&
        (photo.uploadStatus ?? 'DONE') === 'DONE',
    )
    .map((photo) => ({ ...photo, placeName: placeById.get(photo.id) }))
}

/*
  실제 모드 R-2 사진 (서버 storyInput이 없어서 서버 사진 + Journey로 골라요)
  - R-1과 같은 기준: AUTO · MANUAL로 연결됐고, 연결된 일정이 완료(completed)된 사진만
  - 장소 이름은 Journey 일정의 placeName
  서버 여행기 생성(VisitLogAssembler)은 완료 여부와 상관없이 연결된 사진을 쓰는 점이 달라요(팀 확인 필요).
*/
export function getServerStoryPhotos(journey, serverPhotos) {
  const visitedById = new Map(
    (journey?.items ?? []).filter((item) => item.completed).map((item) => [item.itemId, item.placeName]),
  )
  return (serverPhotos ?? [])
    .filter((photo) => LINKED_STATUSES.has(photo.matchStatus) && visitedById.has(photo.journeyItemId))
    .map((photo) => ({ ...photo, placeName: visitedById.get(photo.journeyItemId) }))
}

/*
  평가 '확인' 활성 조건
  TODO(정책 미정): 설계서 STY-04는 rating '1~5 또는 null', reuseIntent 선택(N)이에요.
  지금은 프론트 임시 UX 정책으로 '별점과 재사용 의향을 둘 다 골라야' 확인이 켜져요. 팀 결정 후 바꿔요.
*/
export function canSubmitRating({ rating, reuseIntent }) {
  return rating >= 1 && rating <= 5 && reuseIntent !== null && reuseIntent !== undefined
}
