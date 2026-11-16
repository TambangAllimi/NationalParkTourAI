/*
  B-2 주변 지역 콘텐츠 · B-3 상세 바텀시트 임시 데이터

  LOCAL_CONTENTS: PLC-01 GET /api/v1/places/local 응답(LocalPoiResponseDto) 모양
    poiId, name, category, address, lat, lng, businessHours, priceLevel,
    suitableFor, tags, source, sourceUrl, distanceFromAnchorM, imageUrl
  + 화면 확인용으로 덧붙인 값 (설계서 목록 DTO에 없음)
    region: 권역별로 나눠 보여주려고 넣음 (실제는 journeyId로 서버가 걸러줌)
    description: B-3 소개 문구 (TODO: PLC-02 장소 상세 조회 응답에서 받기)
    filterKeys: 'DISCOVER 조건 연계' 필터 확인용 (TODO: 서버 필터 방식 확인 필요)

  Figma B-2(11:1001)에 있는 4곳은 그대로 옮겼고, 나머지는 카테고리 확인용 예시예요.
  좌표(lat/lng)와 이미지(imageUrl)는 비워 뒀어요. 이미지가 없으면 화면에서 자리만 보여줘요.
*/
export const LOCAL_CONTENTS = [
  {
    poiId: 201,
    region: 'NAEJANGSAN',
    name: '정읍 산채한정식',
    category: 'FOOD',
    address: '정읍시 내장산로 인근',
    lat: null,
    lng: null,
    businessHours: '11:00-20:00',
    priceLevel: 2,
    suitableFor: '가족',
    tags: '주차 가능,좌석 넓음',
    source: 'PLAN_B_TEAM',
    sourceUrl: null,
    distanceFromAnchorM: 2400,
    imageUrl: null,
    description: '부모님과 편안히 식사할 수 있는 넓은 좌석의 지역 한식당이에요.',
    filterKeys: ['LOW_WALK', 'FAMILY'],
  },
  {
    poiId: 204,
    region: 'NAEJANGSAN',
    name: '정읍 한우 국밥',
    category: 'FOOD',
    address: '정읍시 시기동',
    lat: null,
    lng: null,
    businessHours: '09:00-21:00',
    priceLevel: 1,
    suitableFor: '누구나',
    tags: '빠른 식사,포장 가능',
    source: 'PLAN_B_PUBLIC',
    sourceUrl: null,
    distanceFromAnchorM: 6300,
    imageUrl: null,
    description: '따뜻한 국밥으로 빠르게 식사하기 좋은 곳이에요.',
    filterKeys: ['LOW_WALK', 'FAMILY'],
  },
  {
    poiId: 202,
    region: 'NAEJANGSAN',
    name: '정읍 쌍화차거리',
    category: 'SIGHTSEEING',
    address: '정읍시 중앙로 일대',
    lat: null,
    lng: null,
    businessHours: '10:00-21:00',
    priceLevel: 1,
    suitableFor: '가족',
    tags: '짧은 보행,가족 동반',
    source: 'PLAN_B_PUBLIC',
    sourceUrl: null,
    distanceFromAnchorM: 5100,
    imageUrl: null,
    description: '쌍화차 찻집이 모여 있는 거리라 잠깐 쉬어 가기 좋아요.',
    filterKeys: ['LOW_WALK', 'FAMILY'],
  },
  {
    poiId: 203,
    region: 'NAEJANGSAN',
    name: '전통 공예 체험관',
    category: 'EXPERIENCE',
    address: '정읍시 공예로 인근',
    lat: null,
    lng: null,
    businessHours: '10:00-18:00',
    priceLevel: 2,
    suitableFor: '가족',
    tags: '예약 권장,약 60분 소요',
    source: 'PLAN_B_TEAM',
    sourceUrl: null,
    distanceFromAnchorM: 7800,
    imageUrl: null,
    description: '앉아서 천천히 만들 수 있는 전통 공예 체험이에요.',
    filterKeys: ['LOW_WALK', 'FAMILY'],
  },
  {
    poiId: 205,
    region: 'NAEJANGSAN',
    name: '내장산 가족숙소',
    category: 'LODGING',
    address: '정읍시 내장산로 숙박단지',
    lat: null,
    lng: null,
    businessHours: '15:00', // 숙박은 체크인 시각
    priceLevel: 3,
    suitableFor: '가족',
    tags: '주차 가능,가족실',
    source: 'PLAN_B_TEAM',
    sourceUrl: null,
    distanceFromAnchorM: 3200,
    imageUrl: null,
    description: '내장산 입구와 가까운 가족실 숙소예요.',
    filterKeys: ['FAMILY'],
  },
  {
    poiId: 206,
    region: 'NAEJANGSAN',
    name: '정읍 샘고을시장',
    category: 'COMMERCIAL',
    address: '정읍시 수성동',
    lat: null,
    lng: null,
    businessHours: '08:00-19:00',
    priceLevel: 1,
    suitableFor: '누구나',
    tags: '먹거리,기념품',
    source: 'PLAN_B_PUBLIC',
    sourceUrl: null,
    distanceFromAnchorM: 6800,
    imageUrl: null,
    description: '지역 먹거리와 기념품을 둘러볼 수 있는 전통시장이에요.',
    filterKeys: ['FAMILY'],
  },
  {
    poiId: 211,
    region: 'DEOGYUSAN',
    name: '무주 어죽 식당',
    category: 'FOOD',
    address: '무주군 무주읍',
    lat: null,
    lng: null,
    businessHours: '10:00-20:00',
    priceLevel: 1,
    suitableFor: '가족',
    tags: '향토 음식,주차 가능',
    source: 'PLAN_B_PUBLIC',
    sourceUrl: null,
    distanceFromAnchorM: 4100,
    imageUrl: null,
    description: '무주 대표 향토 음식인 어죽을 맛볼 수 있어요.',
    filterKeys: ['LOW_WALK', 'FAMILY'],
  },
  {
    poiId: 212,
    region: 'DEOGYUSAN',
    name: '무주 반디랜드',
    category: 'SIGHTSEEING',
    address: '무주군 설천면',
    lat: null,
    lng: null,
    businessHours: '09:00-18:00',
    priceLevel: 1,
    suitableFor: '가족',
    tags: '실내 전시,가족 동반',
    source: 'PLAN_B_TEAM',
    sourceUrl: null,
    distanceFromAnchorM: 8200,
    imageUrl: null,
    description: '반딧불이 생태를 볼 수 있는 실내 전시관이에요.',
    filterKeys: ['FAMILY'],
  },
]

/*
  B-3 'Journey에 추가' 미리보기 임시 값 (poiId별)
  모양은 EDT-01 POST /api/v1/journeys/{id}/edit/preview 응답(JourneyEditPreviewResponseDto) 일부를 따랐어요.
    deltaReturnMin: 추가하면 예상 귀가가 몇 분 늦어지는지 (Figma '+35분')
    overAvailableTime: 가용시간(귀가 마감)을 넘는지. true면 서버가 alternatives(대체 후보)를 함께 줘요
  여기 없는 poiId는 기본값(DEFAULT_ADD_PREVIEW)을 써요.
*/
export const ADD_PREVIEWS = {
  201: { deltaReturnMin: 35, overAvailableTime: false, alternatives: [] },
  202: { deltaReturnMin: 50, overAvailableTime: false, alternatives: [] },
  203: { deltaReturnMin: 90, overAvailableTime: true, alternatives: [] },
  205: { deltaReturnMin: 240, overAvailableTime: true, alternatives: [] },
}

export const DEFAULT_ADD_PREVIEW = { deltaReturnMin: 40, overAvailableTime: false, alternatives: [] }
