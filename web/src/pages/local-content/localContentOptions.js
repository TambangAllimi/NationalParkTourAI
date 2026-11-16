import { CATEGORY_META } from '../journey/journeyOptions.js'

/*
  B-2 주변 지역 콘텐츠 선택지 (Figma B-2 node 11:1001)
  디자인에서 탭·필터가 바뀌면 이 파일만 고치면 돼요.
*/

// 카테고리 탭 (PoiCategory). 이름·아이콘은 B-1 카테고리 배지와 같은 표를 써요.
const POI_CATEGORIES = ['FOOD', 'SIGHTSEEING', 'EXPERIENCE', 'LODGING', 'COMMERCIAL']

// '전체' 탭 값. 화면에서만 쓰는 값이라 API에는 보내지 않아요(category 없이 요청).
export const ALL_CATEGORY = 'ALL'

export const CATEGORY_OPTIONS = [
  { value: ALL_CATEGORY, label: '전체' },
  ...POI_CATEGORIES.map((value) => ({
    value,
    label: CATEGORY_META[value].label,
    icon: CATEGORY_META[value].icon,
  })),
]

// 처음 들어오면 '전체'를 골라 모든 지역 콘텐츠를 보여줘요.
export const DEFAULT_CATEGORY = ALL_CATEGORY

// 'DISCOVER 조건 연계' 필터 칩 (Figma: 둘 다 켜진 상태)
// TODO: D-3 조건(보행량·동반자)에 따라 처음 켜짐 여부를 정하기. 지금은 Figma처럼 둘 다 켜요.
export const LINKED_FILTER_OPTIONS = [
  { value: 'LOW_WALK', label: '보행량이 적은 곳' },
  { value: 'FAMILY', label: '가족 동반 추천' },
]

export const DEFAULT_FILTERS = ['LOW_WALK', 'FAMILY']

// 2400 → '약 2.4km', 800 → '약 800m'
export function formatDistance(meters) {
  if (meters == null) return null
  return meters >= 1000 ? `약 ${(meters / 1000).toFixed(1)}km` : `약 ${meters}m`
}

// 숙박은 체크인 시각, 나머지는 영업시간
export function formatHours(content) {
  if (!content.businessHours) return null
  return content.category === 'LODGING'
    ? `체크인 ${content.businessHours}`
    : `영업시간 ${content.businessHours}`
}

// '주차 가능,좌석 넓음' → '주차 가능 · 좌석 넓음'
export function formatTags(tags) {
  return tags ? tags.split(',').map((tag) => tag.trim()).join(' · ') : null
}
