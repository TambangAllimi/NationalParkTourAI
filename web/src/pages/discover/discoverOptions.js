/*
  D-3 여행 조건 입력의 선택지 목록 (Figma node 6:2 · 3:631 기준)

  디자인에서 항목이 바뀌면 이 파일만 고치면 돼요.
  value는 API 설계서(SessionConditionRequestDto, 04_코드값)를 따랐고,
  아직 정해지지 않은 값은 TODO로 표시했어요.
*/

// 2. 날짜 · 9. 숙박: 당일 / 1박 2일 (durationType)
export const DURATION_OPTIONS = [
  { value: 'DAY_TRIP', label: '당일' },
  { value: 'ONE_NIGHT', label: '1박 2일' },
]

// 3. 동반자 (companion). 설계서상 자유 텍스트라 한글 그대로 보내요. (어휘 미확정 AT-06)
export const COMPANION_OPTIONS = [
  { value: '혼자', label: '혼자' },
  { value: '친구', label: '친구' },
  { value: '연인', label: '연인' },
  { value: '부모님', label: '부모님' },
  { value: '단체', label: '단체' },
]

// 6. 보행량 (maxWalkLevel)
// TODO: Figma는 4단계, 설계서 WalkLevel은 EASY/NORMAL/HARD 3단계라 매핑이 미결정(#5)이에요.
export const WALK_LEVEL_OPTIONS = [
  { value: 'LIGHT', label: '가볍게' },
  { value: 'NORMAL', label: '보통' },
  { value: 'MORE', label: '많이' },
  { value: 'CHALLENGING', label: '도전적으로' },
]

// 7. 이동수단 (transport). 단체버스 하위 입력(D-3c)은 보류라 선택지만 있어요.
export const TRANSPORT_OPTIONS = [
  { value: 'PRIVATE_CAR', label: '자차' },
  { value: 'PUBLIC_TRANSPORT', label: '대중교통' },
  { value: 'GROUP_BUS', label: '단체버스' },
]

// 8. 예산 구간 (D-3a)
// TODO: 설계서 budget은 정수(원) 하나라, 구간을 어떤 값으로 보낼지 미결정이에요.
export const BUDGET_RANGE_OPTIONS = [
  { value: 'UNDER_10', label: '10만원 이하' },
  { value: '10_TO_20', label: '10~20만원' },
  { value: '20_TO_30', label: '20~30만원' },
  { value: 'OVER_30', label: '30만원 이상' },
]

// 숙박이 필요하신가요? (D-3b, accommodationNeeded)
export const ACCOMMODATION_NEEDED_OPTIONS = [
  { value: true, label: '필요해요' },
  { value: false, label: '필요 없어요' },
]

// 숙박 유형 (D-3b, accommodationType). 설계서상 문자열이라 한글 그대로 보내요.
export const ACCOMMODATION_TYPE_OPTIONS = [
  { value: '게스트하우스', label: '게스트하우스' },
  { value: '펜션', label: '펜션' },
  { value: '모텔', label: '모텔' },
  { value: '캠핑', label: '캠핑' },
  { value: '정하지 않음', label: '정하지 않음' },
]

// 권역 이름 (ParkName). 목적 칸에 '테마 · 국립공원'으로 보여줄 때 써요.
export const PARK_LABELS = {
  NAEJANGSAN: '내장산국립공원',
  DEOGYUSAN: '덕유산국립공원',
}
