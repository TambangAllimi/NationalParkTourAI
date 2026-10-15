import { buildJourneyRoute, formatTime } from '../../journey/journeyRoute.js'
import { diffMinutes } from '../../edit/journeyEdit.js'
import { PROGRESS_STATUS, entryName, legText } from '../progressStatus.js'
import { reasonLabel } from './replanOptions.js'

/*
  M-4 기존 일정 vs 변경 제안 비교 (화면 없이 계산만)

  두 Journey를 B-1·M-1과 같은 buildJourneyRoute()로 바꾼 뒤 지점 key('item-1')로 맞춰 봐요.
  itemId가 같으면 같은 자리예요. (M-2·EDT-03처럼 대체해도 자리 itemId는 그대로)

  변경 종류
  - REMOVE  삭제        : 기존에 있던 자리가 변경안에 없음
  - REPLACE 대체        : 같은 자리인데 장소(placeType·placeRefId)가 다름
  - ADD     추가        : 변경안에만 있는 자리
  - REORDER 순서 변경   : 남아 있는 자리끼리 순서가 다름
  - STAY    체류시간 변경: 같은 장소인데 durationMin이 다름
  - TRAVEL  이동시간 변경: 이 지점으로 오는 구간의 시간·교통수단이 다름 (도착 지점에 표시)
  시각만 밀린 건 '변경'으로 세지 않고 작게 '+20분'만 보여줘요.
  완료·진행 중(고정) 지점은 변경으로 표시하지 않아요.
*/
export const CHANGE_TYPE = {
  REMOVE: 'REMOVE',
  REPLACE: 'REPLACE',
  ADD: 'ADD',
  REORDER: 'REORDER',
  STAY: 'STAY',
  TRAVEL: 'TRAVEL',
}

export const CHANGE_LABELS = {
  REMOVE: '삭제',
  REPLACE: '대체',
  ADD: '추가',
  REORDER: '순서 변경',
  STAY: '체류시간 변경',
  TRAVEL: '이동시간 변경',
}

const isSamePlace = (a, b) => a.placeRefId === b.placeRefId && a.placeType === b.placeType

function legByTo(route) {
  return new Map(route.legs.map((leg) => [leg.toKey, leg]))
}

function placeKeys(route) {
  return route.stops.filter((stop) => stop.kind === 'PLACE').map((stop) => stop.key)
}

/*
  before / after: Journey (지금 M-1 Journey / 변경안 Journey)
  statusByKey: M-1 deriveProgress 결과 (완료·진행 중·예정)

  결과
  { beforeRows, afterRows, changes, hasChanges, dayCount,
    returnTime: { before, after, deltaMin },
    totals: { travel: { before, after, estimated } | null, stay: { before, after } | null } }
*/
export function compareJourneys({ before, after, statusByKey }) {
  const beforeRoute = buildJourneyRoute(before)
  const afterRoute = buildJourneyRoute(after)
  const beforeByKey = new Map(beforeRoute.stops.map((stop) => [stop.key, stop]))
  const afterByKey = new Map(afterRoute.stops.map((stop) => [stop.key, stop]))
  const beforeLegs = legByTo(beforeRoute)
  const afterLegs = legByTo(afterRoute)

  const statusOf = (key) => statusByKey[key] ?? PROGRESS_STATUS.PLANNED
  const isLocked = (key) => statusOf(key) !== PROGRESS_STATUS.PLANNED

  const keptBefore = placeKeys(beforeRoute).filter((key) => afterByKey.has(key))
  const keptAfter = placeKeys(afterRoute).filter((key) => beforeByKey.has(key))

  const changes = []
  const beforeMarks = new Map()
  const afterMarks = new Map()
  const mark = (map, key, change) => map.set(key, [...(map.get(key) ?? []), change])

  // 기존에만 있는 자리 → 삭제
  beforeRoute.stops.forEach((stop) => {
    if (stop.kind !== 'PLACE' || afterByKey.has(stop.key) || isLocked(stop.key)) return
    const change = { type: CHANGE_TYPE.REMOVE, key: stop.key, name: stop.name }
    changes.push(change)
    mark(beforeMarks, stop.key, change)
  })

  afterRoute.stops.forEach((stop) => {
    if (isLocked(stop.key) && stop.kind === 'PLACE') return // 고정 장소는 비교하지 않아요
    const prev = beforeByKey.get(stop.key)
    const add = (change) => {
      changes.push({ key: stop.key, name: entryName(stop), ...change })
      mark(afterMarks, stop.key, { key: stop.key, ...change })
    }

    if (stop.kind === 'PLACE') {
      if (!prev) {
        add({ type: CHANGE_TYPE.ADD })
        return
      }
      const replaced = !isSamePlace(prev.item, stop.item)
      if (replaced) {
        add({ type: CHANGE_TYPE.REPLACE, from: prev.name, to: stop.name })
        mark(beforeMarks, stop.key, { type: CHANGE_TYPE.REPLACE, key: stop.key, to: stop.name })
      }
      if (keptBefore.indexOf(stop.key) !== keptAfter.indexOf(stop.key)) {
        add({ type: CHANGE_TYPE.REORDER })
      }
      if (!replaced && prev.item.durationMin !== stop.item.durationMin) {
        add({ type: CHANGE_TYPE.STAY, from: prev.item.durationMin, to: stop.item.durationMin })
      }
    }

    // 이 지점으로 오는 이동 구간
    const beforeLeg = beforeLegs.get(stop.key)
    const afterLeg = afterLegs.get(stop.key)
    if (
      prev &&
      beforeLeg &&
      afterLeg &&
      beforeLeg.fromKey === afterLeg.fromKey &&
      (beforeLeg.travelMin !== afterLeg.travelMin || beforeLeg.transport !== afterLeg.transport)
    ) {
      add({ type: CHANGE_TYPE.TRAVEL, from: legText(beforeLeg), to: legText(afterLeg) })
    }
  })

  const toRow = (stop, marks, otherByKey, side) => {
    const other = otherByKey.get(stop.key)
    const legs = side === 'before' ? beforeLegs : afterLegs
    const leg = legs.get(stop.key)
    const shiftMin = side === 'after' && other ? diffMinutes(other.time, stop.time) : 0
    const ownMarks = marks.get(stop.key) ?? []
    return {
      key: stop.key,
      kind: stop.kind,
      dayNo: stop.dayNo,
      time: formatTime(stop.time),
      name: entryName(stop),
      status: statusOf(stop.key),
      locked: isLocked(stop.key),
      stayMin: stop.item?.durationMin ?? null,
      legText: leg ? legText(leg) : null,
      marks: ownMarks,
      shiftMin,
    }
  }

  const beforeTime = before.timing?.returnArrivalTime ?? null
  const afterTime = after.timing?.returnArrivalTime ?? null
  const returnDelta = diffMinutes(beforeTime, afterTime)

  return {
    beforeRows: beforeRoute.stops.map((stop) => toRow(stop, beforeMarks, afterByKey, 'before')),
    afterRows: afterRoute.stops.map((stop) => toRow(stop, afterMarks, beforeByKey, 'after')),
    changes,
    hasChanges: changes.length > 0 || returnDelta !== 0,
    dayCount: Math.max(beforeRoute.dayCount, afterRoute.dayCount),
    returnTime: { before: formatTime(beforeTime), after: formatTime(afterTime), deltaMin: returnDelta },
    totals: {
      travel: sumRemainingTravel(beforeRoute, afterRoute, statusOf),
      stay: sumRemainingStay(beforeRoute, afterRoute, statusOf),
    },
  }
}

// 남은 이동 합계: 바꿀 수 있는(예정) 지점으로 가는 구간만. 값이 하나라도 없으면 null(안 보여줌)
// 완료·진행 중 지점으로 오는 구간은 이미 지나온 길이라 빼요.
function sumRemainingTravel(beforeRoute, afterRoute, statusOf) {
  const sum = (route) => {
    const legs = route.legs.filter((leg) => statusOf(leg.toKey) === PROGRESS_STATUS.PLANNED)
    if (legs.length === 0 || legs.some((leg) => leg.travelMin == null)) return null
    return {
      min: legs.reduce((total, leg) => total + leg.travelMin, 0),
      estimated: legs.some((leg) => leg.estimated),
    }
  }
  const b = sum(beforeRoute)
  const a = sum(afterRoute)
  if (!b || !a) return null
  return { before: b.min, after: a.min, estimated: a.estimated }
}

// 남은 체류 합계: 예정 장소 중 체류시간이 있는 곳만 (숙소는 체류시간 없음, 진행 중 장소는 고정이라 뺌)
function sumRemainingStay(beforeRoute, afterRoute, statusOf) {
  const sum = (route) =>
    route.stops
      .filter((stop) => stop.kind === 'PLACE' && statusOf(stop.key) === PROGRESS_STATUS.PLANNED)
      .reduce((total, stop) => total + (stop.item.durationMin ?? 0), 0)
  const b = sum(beforeRoute)
  const a = sum(afterRoute)
  if (b === 0 && a === 0) return null
  return { before: b, after: a }
}

// 배지 옆 짧은 설명: '60분 → 80분'
export function changeDetail(change) {
  if (change.type === CHANGE_TYPE.STAY) return `${change.from}분 → ${change.to}분`
  if (change.type === CHANGE_TYPE.TRAVEL) return `${change.from} → ${change.to}`
  if (change.type === CHANGE_TYPE.REPLACE && change.from) return `기존 ${change.from}`
  if (change.type === CHANGE_TYPE.REPLACE && change.to) return `→ ${change.to}`
  return ''
}

// 요청 요약: '휴식 추가 · 보행 줄이기'
export function requestSummary(request) {
  return (request?.reasonCodes ?? []).map(reasonLabel).join(' · ')
}

// '+20분' / '-10분' / '변화 없음'
export function deltaText(deltaMin) {
  if (!deltaMin) return '변화 없음'
  return `${deltaMin > 0 ? '+' : '-'}${Math.abs(deltaMin)}분`
}
