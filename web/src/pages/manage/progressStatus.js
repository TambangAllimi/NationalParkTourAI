import { formatTime } from '../journey/journeyRoute.js'
import { TRANSPORT_META } from '../journey/journeyOptions.js'

/*
  M-1 진행 상태 helper

  B-1과 같은 Journey 데이터 → buildJourneyRoute() 결과(route)를 그대로 받아서
  M-1 체크리스트·현재/다음 카드에 필요한 값만 계산해요. 새 Journey 데이터를 만들지 않아요.

  진행 상태는 '완료한 지점 key 목록(completedKeys)' 하나로만 관리해요.
  - 완료 목록에 있으면 → 완료(DONE)
  - 완료 안 된 것 중 가장 앞 → 진행 중(IN_PROGRESS)
  - 나머지 → 예정(PLANNED)
  위치·현재 시각으로 자동 판정하지 않아요. (설계서 JRN-06도 자동 추정은 '팀 논의 필요')
*/
export const PROGRESS_STATUS = {
  DONE: 'DONE',
  IN_PROGRESS: 'IN_PROGRESS',
  PLANNED: 'PLANNED',
}

export const PROGRESS_LABELS = {
  DONE: '완료',
  IN_PROGRESS: '진행 중',
  PLANNED: '예정',
}

/*
  체크리스트 항목: 출발지 + 방문 장소 + 귀가 (journeyRoute.js stops 그대로)
  귀가는 Journey의 origin·timing.returnArrivalTime으로 만든 지점이라 새 데이터를 만들지 않아요.
  마지막 장소를 끝내도 귀가 이동이 남아 있으니, 귀가까지 완료해야 모든 일정이 끝나요.
  출발지·귀가는 journey_item이 아니라서 서버 완료 API(EDT-04) 대상이 아니에요(로컬 상태만).
*/
export function buildProgressEntries(route) {
  return route.stops
}

/*
  처음 완료 목록
  - 출발지: '여행 시작'을 눌렀다는 건 출발했다는 뜻이라 완료로 시작해요. (Figma: 09:00 전주 출발 = 완료)
  - 장소: Journey item의 completed 값(설계서 is_completed)을 그대로 따라요.
*/
export function getInitialCompletedKeys(entries) {
  return entries
    .filter((stop) => stop.kind === 'ORIGIN' || stop.item?.completed)
    .map((stop) => stop.key)
}

export function deriveProgress(entries, completedKeys) {
  const completed = new Set(completedKeys)
  const currentIndex = entries.findIndex((stop) => !completed.has(stop.key))

  const statusByKey = {}
  entries.forEach((stop, index) => {
    if (completed.has(stop.key)) statusByKey[stop.key] = PROGRESS_STATUS.DONE
    else if (index === currentIndex) statusByKey[stop.key] = PROGRESS_STATUS.IN_PROGRESS
    else statusByKey[stop.key] = PROGRESS_STATUS.PLANNED
  })

  const allDone = currentIndex === -1
  const current = allDone ? null : entries[currentIndex]
  const next = allDone ? null : entries[currentIndex + 1] ?? null
  // 완료 취소할 수 있는 건 '가장 최근에 완료한' 항목 하나뿐이에요(진행 중 바로 앞, 다 끝났으면 마지막).
  // 더 이전 항목까지 풀면 진행 순서가 꼬여서 막아 뒀어요.
  // 출발지는 B-1 '여행 시작' 후 들어오는 화면이라 완료로 고정이에요(취소 대상 아님). 장소·귀가만 취소할 수 있어요.
  const lastDoneIndex = (allDone ? entries.length : currentIndex) - 1
  const lastDoneStop = lastDoneIndex >= 0 ? entries[lastDoneIndex] : null
  const lastDone = lastDoneStop && lastDoneStop.kind !== 'ORIGIN' ? lastDoneStop : null
  // '오늘' = 진행 중 일정이 있는 날. 다 끝났으면 마지막 날.
  const todayDayNo = current?.dayNo ?? entries[entries.length - 1]?.dayNo ?? 1

  return { statusByKey, current, next, lastDone, allDone, todayDayNo }
}

// 카드·체크리스트에 쓰는 이름: 출발지는 '전주 출발', 귀가는 '전주 귀가'
export function entryName(stop) {
  if (stop.kind === 'ORIGIN') return `${stop.name} 출발`
  if (stop.kind === 'RETURN') return `${stop.name} 귀가`
  return stop.name
}

// 체크리스트 왼쪽 시각
export function entryTime(stop) {
  return formatTime(stop.time)
}

// 현재 카드 시간: '10:30 ~ 11:30'
export function entryTimeRange(stop) {
  const start = formatTime(stop.time)
  const end = formatTime(stop.item?.departureTime)
  if (stop.kind === 'ORIGIN') return `${start} 출발`
  if (stop.kind === 'RETURN') return `${start} 도착 예정`
  return end ? `${start} ~ ${end}` : start
}

// 이동 구간 문구: '🚗 자차 · 60분' (추정이면 '추정' 표시)
export function legText(leg) {
  const meta = TRANSPORT_META[leg.transport]
  const transport = meta ? `${meta.icon} ${meta.label}` : '이동'
  if (leg.travelMin == null) return transport
  return `${transport} · ${leg.estimated ? '추정 ' : ''}${leg.travelMin}분`
}
