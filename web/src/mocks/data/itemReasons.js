/*
  M-5 추천 이유·정보 출처 임시 데이터 (itemId 기준)

  장소 이름·체류시간·카테고리·출처 코드는 여기 다시 적지 않고 journeys.js의 Journey item 값을 그대로 써요.
  여기에는 M-5에만 필요한 '상세 이유'와 '정보 출처 목록'만 있어요.

  - details: 상세 추천 이유 리스트 (화면 확인용 예시 문구예요. 실제는 Step E 결과·DB 필드 기반)
  - tags: 추천에 쓰인 조건 (Figma: '가벼운 보행', '부모님 동반')
  - sources: 정보 출처 목록 { title, organization, description, url }
      url은 모두 example.com 더미 주소예요. 실제 원문 주소가 아니에요.
      TODO(데이터 담당): 공단 공식자료·공공데이터 원문 URL은 journey_item.sourceUrl 값으로 바꿔요.

  추천 이유(summary)는 journeys.js의 recommendReason을 그대로 써요(새로 만들지 않아요).
  recommendReason이 없는 장소는 details도 비워 두고 '준비 중' 또는 기본 문구로 보여줘요.
*/
export const ITEM_REASON_DETAILS = {
  // 내장산·정읍 당일
  1: {
    details: [
      '완경사 데크길 구간이라 오르막이 적어요.',
      '단풍 구간이 짧게 이어져 오래 걷지 않아도 돼요.',
      "요청하신 '보행 시간 짧게' 조건에 맞춰 약 60분으로 잡았어요.",
    ],
    tags: [
      { icon: '👣', label: '가벼운 보행' },
      { icon: '👪', label: '부모님 동반' },
    ],
    sources: [
      {
        title: '내장산국립공원 탐방로 안내',
        organization: '국립공원공단',
        description: '탐방로 구간·난이도·소요시간 공식 안내 자료',
        url: 'https://example.com/knps/naejangsan/trail',
      },
    ],
  },
  2: {
    details: [
      '점심 시간대(12시 무렵)에 도착하도록 순서를 맞췄어요.',
      "요청하신 '한식' 조건에 맞는 곳이에요.",
      '탐방 후 이동 거리가 짧은 곳을 골랐어요.',
    ],
    tags: [
      { icon: '🍚', label: '한식 요청' },
      { icon: '🕛', label: '점심 시간' },
    ],
    sources: [
      {
        title: '정읍 음식점 조사 자료',
        organization: '탐방알리미 팀 조사',
        description: '팀이 직접 정리한 지역 음식점 목록 (참고정보)',
        url: 'https://example.com/team/jeongeup/food',
      },
    ],
  },
  3: {
    details: [],
    tags: [],
    sources: [
      {
        title: '정읍 관광지 공공데이터',
        organization: '공공데이터 (세부 기관 확인 필요)',
        description: '지역 관광지 기본 정보 (참고정보)',
        url: 'https://example.com/public/jeongeup/sightseeing',
      },
    ],
  },
  4: {
    details: [],
    tags: [],
    sources: [
      {
        title: '정읍 체험 프로그램 조사 자료',
        organization: '탐방알리미 팀 조사',
        description: '팀이 직접 정리한 체험 프로그램 목록 (참고정보)',
        url: 'https://example.com/team/jeongeup/experience',
      },
    ],
  },

  // 덕유산·무주 1박 2일
  11: {
    details: [
      '곤돌라로 오르면 정상까지 걷는 구간이 짧아요.',
      "요청하신 '보행 시간 짧게' 조건에 맞는 코스예요.",
    ],
    tags: [{ icon: '👣', label: '가벼운 보행' }],
    sources: [
      {
        title: '덕유산국립공원 탐방로 안내',
        organization: '국립공원공단',
        description: '탐방로 구간·난이도·소요시간 공식 안내 자료',
        url: 'https://example.com/knps/deogyusan/trail',
      },
    ],
  },
  12: {
    details: ['무주 지역 향토 음식이에요.', '탐방 후 점심 시간대에 맞춰 넣었어요.'],
    tags: [{ icon: '🕛', label: '점심 시간' }],
    sources: [
      {
        title: '무주 음식점 공공데이터',
        organization: '공공데이터 (세부 기관 확인 필요)',
        description: '지역 음식점 기본 정보 (참고정보)',
        url: 'https://example.com/public/muju/food',
      },
    ],
  },
  13: {
    details: [],
    tags: [],
    sources: [
      {
        title: '무주 관광지 조사 자료',
        organization: '탐방알리미 팀 조사',
        description: '팀이 직접 정리한 관광지 목록 (참고정보)',
        url: 'https://example.com/team/muju/sightseeing',
      },
    ],
  },
  14: {
    details: [],
    tags: [],
    sources: [
      {
        title: '무주 숙박 조사 자료',
        organization: '탐방알리미 팀 조사',
        description: '팀이 직접 정리한 숙박 목록 (참고정보)',
        url: 'https://example.com/team/muju/lodging',
      },
    ],
  },
  15: {
    details: [
      '계곡을 따라 평탄한 길이 이어져요.',
      '숙소에서 가까워 2일차 아침에 가볍게 걷기 좋아요.',
    ],
    tags: [
      { icon: '👣', label: '가벼운 보행' },
      { icon: '👪', label: '부모님 동반' },
    ],
    sources: [
      {
        title: '덕유산국립공원 구천동 탐방로 안내',
        organization: '국립공원공단',
        description: '탐방로 구간·난이도·소요시간 공식 안내 자료',
        url: 'https://example.com/knps/deogyusan/gucheondong',
      },
    ],
  },
  // 16: 출처가 비어 있는 예시(AT-01) → 출처 목록 없음
  16: {
    details: [],
    tags: [],
    sources: [],
  },
}
