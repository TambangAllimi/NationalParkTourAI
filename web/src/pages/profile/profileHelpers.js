import { DURATION_LABELS, REGION_META, TRANSPORT_META } from '../journey/journeyOptions.js'
import { BANDALI_STYLES, PREFERENCE_SECTIONS } from './profileOptions.js'

/*
  R-4 계산 도우미 (화면 없이 값만 계산해요 → 나중에 Figma가 바뀌어도 그대로 써요)
  - LLM 호출 없음. 추천은 지난 여행 데이터로 셀 수 있는 것만 단순 규칙으로 만들어요.
*/
export const PROFILE_VIEW = {
  LOADING: 'LOADING',
  READY: 'READY',
  EMPTY: 'EMPTY',
  ERROR: 'ERROR',
}

const MULTI_FIELDS = PREFERENCE_SECTIONS.filter((section) => section.multiple).map((section) => section.field)

// 이전 화면 값/주소 값 → 탭 id (모르면 취향)
export function normalizeProfileTab(value) {
  return String(value ?? '').toLowerCase() === 'stories' ? 'stories' : 'prefs'
}

export function isSameProfile(a, b) {
  if (!a || !b) return false
  return PREFERENCE_SECTIONS.every(({ field, multiple }) =>
    multiple
      ? [...(a[field] ?? [])].sort().join(',') === [...(b[field] ?? [])].sort().join(',')
      : (a[field] ?? null) === (b[field] ?? null),
  )
}

export function isProfileEmpty(profile) {
  return PREFERENCE_SECTIONS.every(({ field, multiple }) =>
    multiple ? (profile?.[field] ?? []).length === 0 : profile?.[field] == null,
  )
}

// 칩 하나 누르기 → 새 취향 (여러 개: 넣기/빼기, 하나: 바꾸기, 이미 고른 것을 다시 누르면 비우기)
export function toggleProfileValue(profile, field, value) {
  if (MULTI_FIELDS.includes(field)) {
    const list = profile[field] ?? []
    const next = list.includes(value) ? list.filter((item) => item !== value) : [...list, value]
    return { ...profile, [field]: next }
  }
  return { ...profile, [field]: profile[field] === value ? null : value }
}

export function hasProfileValue(profile, field, value) {
  const current = profile?.[field]
  return Array.isArray(current) ? current.includes(value) : current === value
}

/*
  나만의 반달이 고르기 (임시 우선순위 규칙. TODO(디자인·팀 확인): 규칙과 이미지 수 확정)
  1. 사용자가 대표 스타일을 직접 골랐으면 그것
  2. 음식 취향을 골랐고 '가리지 않음'이 아니면 → 먹거리
  3. 여행 성향·관심사에 '사진' → 사진
  4. 여행 성향 '자연 위주' 또는 관심사 '트레킹' → 자연
  5. 그 밖 → 기본
*/
export function getProfileBandali(profile, representativeStyle = null) {
  const pick = (key) => ({ key, ...BANDALI_STYLES[key] })
  if (representativeStyle && BANDALI_STYLES[representativeStyle]) return pick(representativeStyle)

  const styles = profile?.travelStyle ?? []
  const interests = profile?.interests ?? []
  if (profile?.foodPref && profile.foodPref !== '가리지 않음') return pick('FOOD')
  if (styles.includes('사진') || interests.includes('사진')) return pick('PHOTO')
  if (styles.includes('자연 위주') || interests.includes('트레킹')) return pick('NATURE')
  return pick('DEFAULT')
}

/*
  지난 여행 → 추천 취향 (자동 저장 안 해요. 사용자가 눌러야 고른 값에 들어가요)
  completedJourneys: [{ journeyId, transport, visitedCategories: [] }]  (종료한 여행만)

  규칙 (데이터로 설명할 수 있는 것만) — 마친 여행 1번부터 보여줘요 (2026-11-12, 예전엔 2번)
  - 이동 선호: 마친 여행이 모두 같은 이동수단(자차/대중교통) → 그 값
  - 여행 성향 '자연 위주': 마친 여행에서 탐방·자연 장소(TRAIL)를 실제로 방문 (MIN_JOURNEYS번 이상)
  - 여행 성향 '체험': 마친 여행에서 체험 장소(EXPERIENCE)를 실제로 방문 (MIN_JOURNEYS번 이상)
  이유 문구: 여행 1번이면 '지난 여행에서 …', 여러 번이면 '마친 여행 N번 …'
  missingCount(실제 모드): 상세를 못 읽은 마친 여행 수. 1 이상이면 전체 이력을 안 본 셈이라
    - 이동 선호('모두 ~로 이동') 추천은 만들지 않고
    - 장소 추천은 '마친 여행 중 N번 …'처럼 확인한 횟수만 말해요.
  서버의 자동 반영(ADR-0082, 같은 조건 3회 → user_profile 승격)과는 별개예요. 여기서는 [넣기]만 하고 저장은 사용자가 해요.
  체력·음식·관심사는 지금 데이터로 판단할 근거가 없어 추천하지 않아요(보행량 데이터 없음, 음식 장소 종류 모름).
*/
const MIN_JOURNEYS = 1
const MOBILITY_TEXT = { PRIVATE_CAR: '자차로', PUBLIC_TRANSPORT: '대중교통으로' }
const CATEGORY_STYLE_RULES = [
  { category: 'TRAIL', value: '자연 위주', placeText: '탐방·자연 장소' },
  { category: 'EXPERIENCE', value: '체험', placeText: '체험 장소' },
]

export function computeSuggestions(completedJourneys, { missingCount = 0 } = {}) {
  const journeys = completedJourneys ?? []
  const suggestions = []
  if (journeys.length < MIN_JOURNEYS) return suggestions
  const isPartial = missingCount > 0

  const transports = new Set(journeys.map((journey) => journey.transport))
  const [onlyTransport] = transports
  if (!isPartial && transports.size === 1 && MOBILITY_TEXT[onlyTransport]) {
    suggestions.push({
      id: `mobilityPref-${onlyTransport}`,
      field: 'mobilityPref',
      value: onlyTransport,
      reason:
        journeys.length === 1
          ? `지난 여행에서 ${MOBILITY_TEXT[onlyTransport]} 이동했어요`
          : `마친 여행 ${journeys.length}번 모두 ${MOBILITY_TEXT[onlyTransport]} 이동했어요`,
    })
  }

  for (const rule of CATEGORY_STYLE_RULES) {
    const count = journeys.filter((journey) => journey.visitedCategories.includes(rule.category)).length
    if (count >= MIN_JOURNEYS) {
      suggestions.push({
        id: `travelStyle-${rule.value}`,
        field: 'travelStyle',
        value: rule.value,
        reason: isPartial
          ? `마친 여행 중 ${count}번 ${rule.placeText}에 들렀어요`
          : journeys.length === 1
            ? `지난 여행에서 ${rule.placeText}에 들렀어요`
            : `마친 여행 ${journeys.length}번 중 ${count}번 ${rule.placeText}에 들렀어요`,
      })
    }
  }
  return suggestions
}

// 지금 고른 값에 이미 있는 추천은 숨겨요
export function visibleSuggestions(suggestions, draft) {
  return (suggestions ?? []).filter((item) => !hasProfileValue(draft, item.field, item.value))
}

export function applySuggestion(draft, suggestion) {
  if (hasProfileValue(draft, suggestion.field, suggestion.value)) return draft
  return toggleProfileValue(draft, suggestion.field, suggestion.value)
}

export function suggestionLabel(suggestion) {
  const section = PREFERENCE_SECTIONS.find((item) => item.field === suggestion.field)
  const option = section?.options.find((item) => item.value === suggestion.value)
  return `${section?.title ?? ''} · ${option?.label ?? suggestion.value}`
}

/*
  과거 여정 한눈에 보기 (셀 수 있는 값만)
  journeys: 내 여행 목록 + 종료 여행의 방문 수·이동수단 (api/userProfileApi.js getProfileHistory)
  - 보행량(걸음 수)은 데이터가 없어서 계산하지 않아요 → '데이터 연동 예정'으로만 표시
*/
function countBy(list, keyOf) {
  const counts = new Map()
  for (const item of list) {
    const key = keyOf(item)
    if (key == null) continue
    counts.set(key, (counts.get(key) ?? 0) + 1)
  }
  return [...counts.entries()].sort((a, b) => b[1] - a[1])
}

export function computeJourneyStats(journeys) {
  const all = journeys ?? []
  const completed = all.filter((journey) => journey.status === 'COMPLETED')
  const visitedCounts = completed.map((journey) => journey.visitedCount).filter((count) => count != null)
  const avgVisited = visitedCounts.length
    ? Math.round((visitedCounts.reduce((sum, count) => sum + count, 0) / visitedCounts.length) * 10) / 10
    : null

  return {
    totalCount: all.length,
    completedCount: completed.length,
    durationCounts: countBy(completed, (journey) => journey.durationType).map(([type, count]) => ({
      label: DURATION_LABELS[type]?.replace(' 여행', '') ?? type,
      count,
    })),
    regionCounts: countBy(completed, (journey) => journey.region).map(([region, count]) => ({
      label: REGION_META[region]?.park ?? region,
      count,
    })),
    transportCounts: countBy(completed, (journey) => journey.transport).map(([type, count]) => ({
      label: TRANSPORT_META[type]?.label ?? type,
      count,
    })),
    avgVisited,
  }
}

// 'A 2번 · B 1번'
export function countsText(counts) {
  return counts.map(({ label, count }) => `${label} ${count}번`).join(' · ')
}
