import { buildJourneyRoute } from '../journey/journeyRoute.js'

/*
  R-1 계산 helper (화면 없이 계산만)

  핵심 원칙: '실제로 확인된 기록'만 써요.
  - 실제 방문 장소 = 현재 Journey(activeJourney)의 장소 중 M-1에서 완료한(completedKeys) 것만
    출발지·귀가는 장소가 아니라서 빼요. 계획만 있고 완료하지 않은 장소는 넣지 않아요.
  - 사진 연결 후보도 실제 방문 장소뿐이에요.
  - 미연결 사진은 어떤 장소 사진으로도 치지 않아요(AI 여행기 근거에서도 빠져요).
*/
// '오늘 기억하고 싶은 순간' 글자 수 제한
// TODO(백엔드 확인): 500자는 설계서 JRN-05의 '권장' 값이에요. 서버 확정값이 아니라서 확정되면 이 값만 바꿔요.
export const MEMO_MAX = 500

export const MATCH_STATUS = {
  MATCHED: 'MATCHED', // 자동 연결 (PHO-02 결과. 서버 값 auto)
  NEEDS_CHECK: 'NEEDS_CHECK', // 연결 확인 필요 (올렸지만 연결 결과 없음. 서버 값 unmatched)
  MANUAL: 'MANUAL', // 직접 연결 (PHO-03. 서버 값 manual)
  UNMATCHED: 'UNMATCHED', // 미연결로 두기 (사용자가 고름. 서버 값 unmatched)
}

export const MATCH_LABELS = {
  MATCHED: '자동 연결',
  NEEDS_CHECK: '연결 확인 필요',
  MANUAL: '직접 연결',
  UNMATCHED: '미연결',
}

// 실제 방문 장소 (시간순). 반환: buildJourneyRoute의 PLACE stop 목록
export function getVisitedStops(journey, completedKeys) {
  if (!journey) return []
  const done = new Set(completedKeys)
  return buildJourneyRoute(journey)
    .stops.filter((stop) => stop.kind === 'PLACE' && done.has(stop.key))
    .sort((a, b) => Date.parse(a.time) - Date.parse(b.time))
}

/*
  화면에 보여줄 사진 상태
  - 연결된 장소가 실제 방문 장소가 아니면(예: mock 예시 사진의 장소를 아직 완료 안 함) '연결 확인 필요'로 봐요.
  - 연결된 사진만 linked = true
*/
export function resolvePhoto(photo, visitedById) {
  const linkedStop = photo.journeyItemId != null ? visitedById.get(photo.journeyItemId) : null
  const isLinkStatus = photo.matchStatus === MATCH_STATUS.MATCHED || photo.matchStatus === MATCH_STATUS.MANUAL
  if (isLinkStatus && linkedStop) {
    return { ...photo, status: photo.matchStatus, stop: linkedStop, linked: true }
  }
  const status = photo.matchStatus === MATCH_STATUS.UNMATCHED ? MATCH_STATUS.UNMATCHED : MATCH_STATUS.NEEDS_CHECK
  return { ...photo, status, stop: null, linked: false }
}

// 장소별 묶기: [{ stop, photos }] (사진이 있는 방문 장소만) + 연결 안 된 사진 목록
export function groupPhotos(photos, visitedStops) {
  const visitedById = new Map(visitedStops.map((stop) => [stop.item.itemId, stop]))
  const resolved = photos.map((photo) => resolvePhoto(photo, visitedById))
  const groups = visitedStops
    .map((stop) => ({ stop, photos: resolved.filter((photo) => photo.linked && photo.stop === stop) }))
    .filter((group) => group.photos.length > 0)
  const unlinked = resolved.filter((photo) => !photo.linked)
  return { groups, unlinked, resolved }
}

// 장소별 연결된 사진 수 (일정 돌아보기용)
export function countLinkedPhotos(resolvedPhotos, itemId) {
  return resolvedPhotos.filter((photo) => photo.linked && photo.journeyItemId === itemId).length
}

/*
  AI 여행기 만들기 가능 여부: 실제 방문 장소 · 연결된 사진 · 메모 중 하나라도 있으면 가능
  사진이 없어도 방문 기록이나 메모가 있으면 돼요. 미연결 사진만으로는 안 돼요.
*/
export function canCreateStory({ visitedStops, resolvedPhotos, memo }) {
  return (
    visitedStops.length > 0 ||
    resolvedPhotos.some((photo) => photo.linked) ||
    memo.trim().length > 0
  )
}

/*
  R-2(AI 여행기, STY-01 POST /api/v1/journeys/{id}/story) 입력 자료 준비
  설계서: 서버 VisitLogAssembler가 match_status≠unmatched 사진을 장소별로 묶고 journey.memo를 더해 VisitLogDto를 만들어요.
  화면에서도 같은 기준으로 '확인된 기록'만 담아 둬요. (R-2 연결 때 확인·미리보기용)
  - visits: 실제 방문 장소만 (계획만 있던 장소 없음)
  - photoIds: 그 장소에 연결된 사진만 (미연결 사진은 넣지 않음)
  - tripMemo: 사용자가 직접 쓴 메모 그대로 (없으면 null)
  사용자가 말하지 않은 사건·감정은 여기에 만들지 않아요. 생성 제약은 서버 StoryGenerationService 몫이에요.
  TODO(R-2): STY-01 요청 body는 설계서상 { journeyId }뿐이라 이 자료는 서버로 보내지 않을 수 있어요(서버가 직접 조립).
*/
export function buildStoryInput({ journey, visitedStops, resolvedPhotos, memo }) {
  return {
    journeyId: journey.journeyId,
    title: journey.title,
    tripDate: journey.startDate ?? journey.items[0]?.arrivalTime ?? null, // R-2 날짜 표시용
    visits: visitedStops.map((stop) => ({
      journeyItemId: stop.item.itemId,
      placeName: stop.name,
      category: stop.item.category,
      visitTime: stop.time, // TODO: 실제 완료 시각 기록이 생기면 그 값 (지금은 일정 시각)
      photoIds: resolvedPhotos
        .filter((photo) => photo.linked && photo.journeyItemId === stop.item.itemId)
        .map((photo) => photo.id),
    })),
    tripMemo: memo.trim() || null,
  }
}

// '오전 10:32 촬영' / 시각을 모르면 '촬영 시각 확인 필요'
export function takenAtText(takenAt) {
  if (!takenAt) return '촬영 시각 확인 필요'
  const hour = Number(takenAt.slice(11, 13))
  const minute = takenAt.slice(14, 16)
  const ampm = hour < 12 ? '오전' : '오후'
  const hour12 = hour % 12 === 0 ? 12 : hour % 12
  return `${ampm} ${hour12}:${minute} 촬영`
}

const WEEKDAYS = ['일', '월', '화', '수', '목', '금', '토']

// '2026-10-24' → '2026.10.24 (토)'
export function tripDateText(dateText) {
  if (!dateText) return ''
  const [y, m, d] = dateText.slice(0, 10).split('-').map(Number)
  const weekday = WEEKDAYS[new Date(Date.UTC(y, m - 1, d)).getUTCDay()]
  return `${dateText.slice(0, 10).replaceAll('-', '.')} (${weekday})`
}
