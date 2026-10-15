/*
  B-1 나의 Journey 화면에서 쓰는 코드값 → 화면 문구 표

  디자인에서 문구나 아이콘이 바뀌면 이 파일만 고치면 돼요.
  코드값은 API 설계서 04_코드값(Enum)을 따랐어요.
*/

// B-4 카테고리 배지 (PlaceCategory)
// TODO: 아이콘은 Figma SVG(산·그릇·카메라·별·침대) 대신 임시 문자예요. 아이콘 파일이 생기면 icon만 바꿔요.
export const CATEGORY_META = {
  TRAIL: { label: '탐방·자연', icon: '⛰' },
  FOOD: { label: '음식', icon: '🍴' },
  SIGHTSEEING: { label: '관광', icon: '📷' },
  EXPERIENCE: { label: '체험', icon: '★' },
  LODGING: { label: '숙박', icon: '🛏' },
  COMMERCIAL: { label: '상권', icon: '🛍' },
}

// B-1a 출처 배지 (DataSource). 설계서 규칙: PLAN_A_OFFICIAL → 공식정보, 그 외(null 포함) → 참고정보
export const SOURCE_META = {
  OFFICIAL: { label: '공식정보', className: 'official' },
  REFERENCE: { label: '참고정보', className: 'reference' },
}

export function getSourceMeta(source) {
  return source === 'PLAN_A_OFFICIAL' ? SOURCE_META.OFFICIAL : SOURCE_META.REFERENCE
}

// 이동수단 (Journey 전체의 transport). 설계서에 구간별 이동수단은 없어서 Journey 값을 같이 써요.
export const TRANSPORT_META = {
  PRIVATE_CAR: { label: '자차', icon: '🚗' },
  PUBLIC_TRANSPORT: { label: '대중교통', icon: '🚌' },
  GROUP_BUS: { label: '단체버스', icon: '🚌' },
}

// 권역 → '내장산국립공원 · 정읍' 표시용
export const REGION_META = {
  NAEJANGSAN: { park: '내장산국립공원', area: '정읍' },
  DEOGYUSAN: { park: '덕유산국립공원', area: '무주' },
}

export const DURATION_LABELS = {
  DAY_TRIP: '당일 여행',
  ONE_NIGHT: '1박 2일 여행',
}

// 반달이 결과 안내 문구 (Figma B-1)
export const RESULT_MESSAGE = '입력한 조건에 맞춰 일정을 준비했어요.'
