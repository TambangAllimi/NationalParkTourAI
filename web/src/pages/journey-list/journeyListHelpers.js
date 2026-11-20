import { DURATION_LABELS, REGION_META } from '../journey/journeyOptions.js'
import { journeyUrl } from '../journey/journeyLocation.js'
import { tripDateText } from '../record/recordHelpers.js'
import { CARD_ACTIONS, JOURNEY_TABS } from './journeyListOptions.js'

/*
  R-3 목록 계산 도우미
  JRN-03을 '전체 1번'으로 받든 '탭마다'로 받든 화면은 이 함수들로 같은 모양을 써요.
*/
export const LIST_VIEW = {
  LOADING: 'LOADING',
  READY: 'READY',
  EMPTY: 'EMPTY',
  ERROR: 'ERROR',
}

const STATUSES = JOURNEY_TABS.map((tab) => tab.status)

// 주소 값/이전 화면 값 → 탭 상태 (모르면 계획 중)
export function normalizeTab(value) {
  if (!value) return 'PLANNING'
  const upper = String(value).toUpperCase()
  if (STATUSES.includes(upper)) return upper
  if (upper === 'PROGRESS') return 'IN_PROGRESS'
  if (upper === 'PLANNED') return 'PLANNING'
  return 'PLANNING'
}

export function splitByStatus(journeys) {
  const groups = Object.fromEntries(STATUSES.map((status) => [status, []]))
  for (const journey of journeys) {
    groups[journey.status]?.push(journey)
  }
  return groups
}

// '내장산국립공원 · 정읍'
export function regionText(region) {
  const meta = REGION_META[region]
  return meta ? `${meta.park} · ${meta.area}` : region ?? ''
}

// '2026.10.24 (토) · 당일 여행'
export function dateText(journey) {
  return [tripDateText(journey.startDate), DURATION_LABELS[journey.durationType]].filter(Boolean).join(' · ')
}

// 간단한 일정 요약 (있는 값만 써요)
export function summaryText(journey) {
  if (journey.status === 'IN_PROGRESS' && journey.progress) {
    return `장소 ${journey.progress.placeCount}곳 중 ${journey.progress.doneCount}곳 완료`
  }
  if (journey.status === 'COMPLETED') {
    return `장소 ${journey.itemCount}곳 · ${journey.hasStory ? 'AI 여행기 있음' : 'AI 여행기 아직 없음'}`
  }
  return `장소 ${journey.itemCount}곳`
}

export function cardActionLabel(journey) {
  if (journey.status === 'COMPLETED') {
    return journey.hasStory ? CARD_ACTIONS.COMPLETED_WITH_STORY : CARD_ACTIONS.COMPLETED_NO_STORY
  }
  return CARD_ACTIONS[journey.status]
}

/*
  카드 → 이동할 곳 { path, state }
  - 계획 중 → B-1 (journeyId 유지)
  - 진행 중 → M-1 (journeyId로 진행 상태 보관함을 다시 써요 → 완료 체크·재계획 결과 유지)
  - 종료 + 여행기 있음 → R-2 READ_ONLY
  - 종료 + 여행기 없음 → R-1 COMPLETED
*/
export function cardDestination(journey) {
  const { journeyId } = journey
  if (journey.status === 'PLANNING') {
    // 주소에도 journeyId를 넣어 B-1 새로고침 후에도 같은 여행을 읽어요 (목록에는 sessionId가 없어요)
    return { path: journeyUrl('/journey', { journeyId }), state: { journeyId, from: 'R3' } }
  }
  if (journey.status === 'IN_PROGRESS') {
    return { path: '/journey/progress', state: { journeyId, durationType: journey.durationType, from: 'R3' } }
  }
  if (journey.hasStory) {
    return { path: `/journey/${journeyId}/story`, state: { viewMode: 'READ_ONLY', from: 'R3' } }
  }
  return { path: `/journey/${journeyId}/record`, state: { mode: 'COMPLETED', from: 'R3' } }
}
