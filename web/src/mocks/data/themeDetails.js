/*
  테마 카드 임시 데이터 (mock 모드 VITE_USE_MSW=true 에서만 사용)

  - 모양은 THM-01·02 응답(ThemeCardResponseDto)과 같아요. api/themeApi.js 설명 참고.
  - 키·themeId는 서버처럼 숫자예요. 내용은 서버 시드(V12__seed_theme_cards.sql)와 같게 맞췄어요.
  - 소개 문구는 아직 가안이에요. 팀이 확정하면 서버 시드와 함께 바꿔요.
*/

export const THEME_DETAILS = {
  1: {
    themeId: 1,
    themeName: '느긋한 힐링',
    titleEmoji: '🌿',
    region: 'NAEJANGSAN',
    summary: '서두르지 않고, 가을 숲의 결을 따라 머무는 여행',
    introStory:
      '많이 걷지 않아도 괜찮은 완경사 길을 천천히 걸으며 풍경을 만나요. 조용한 찻집에서 여유롭게 하루를 마무리해요.',
    imageUrl: '/images/d1/theme_healing.png',
    tags: ['조각공원 길', '단풍 탐방로', '휴식 공간'],
    estimatedDurationLabel: '약 5시간',
    difficultyLabel: '쉬움',
    items: [
      { seqNo: 1, placeType: 'PARK_COURSE', placeRefId: 4, name: '전망대코스', category: 'TRAIL', stayMinutes: 40 },
      { seqNo: 2, placeType: 'LOCAL_POI', placeRefId: 4997, name: '정원한정식', category: 'FOOD', stayMinutes: 60 },
      { seqNo: 3, placeType: 'LOCAL_POI', placeRefId: 5005, name: '정읍 쌍화차거리', category: 'SIGHTSEEING', stayMinutes: 50 },
    ],
  },
  2: {
    themeId: 2,
    themeName: '가벼운 트레킹',
    titleEmoji: null,
    region: 'DEOGYUSAN',
    summary: '무리 없는 코스로 숲길을 걷는 여행',
    introStory: '무리 없는 코스로 숲길을 걷는 여행',
    imageUrl: '/images/d1/theme_tracking.png',
    tags: ['탐방로 입구', '전망대'],
    estimatedDurationLabel: null,
    difficultyLabel: null,
    items: [
      { seqNo: 1, placeType: 'PARK_COURSE', placeRefId: 23, name: '구천동 어사길 코스', category: 'TRAIL', stayMinutes: 90 },
      { seqNo: 2, placeType: 'LOCAL_POI', placeRefId: 5030, name: '청기와한식', category: 'FOOD', stayMinutes: 60 },
      { seqNo: 3, placeType: 'LOCAL_POI', placeRefId: 4980, name: '인월담', category: 'SIGHTSEEING', stayMinutes: 40 },
    ],
  },
  3: {
    themeId: 3,
    themeName: '사진 명소 산책',
    titleEmoji: null,
    region: 'DEOGYUSAN',
    summary: '계절 풍경을 사진으로 남기는 여행',
    introStory: '계절 풍경을 사진으로 남기는 여행',
    imageUrl: '/images/d1/theme_photo.png',
    tags: ['포토 스팟', '계곡'],
    estimatedDurationLabel: null,
    difficultyLabel: null,
    items: [
      { seqNo: 1, placeType: 'LOCAL_POI', placeRefId: 4940, name: '설천봉', category: 'SIGHTSEEING', stayMinutes: 30 },
      { seqNo: 2, placeType: 'PARK_COURSE', placeRefId: 13, name: '향적봉 1코스', category: 'TRAIL', stayMinutes: 40 },
      { seqNo: 3, placeType: 'LOCAL_POI', placeRefId: 4996, name: '정원산책', category: 'FOOD', stayMinutes: 60 },
    ],
  },
  4: {
    themeId: 4,
    themeName: '가족과 함께',
    titleEmoji: null,
    region: 'NAEJANGSAN',
    summary: '아이와 어르신도 편하게 즐기는 여행',
    introStory: '아이와 어르신도 편하게 즐기는 여행',
    imageUrl: '/images/d1/theme_family.png',
    tags: ['평탄한 길', '쉼터'],
    estimatedDurationLabel: null,
    difficultyLabel: null,
    items: [
      { seqNo: 1, placeType: 'PARK_COURSE', placeRefId: 1, name: '자연관찰로코스', category: 'TRAIL', stayMinutes: 80 },
      { seqNo: 2, placeType: 'LOCAL_POI', placeRefId: 4854, name: '명인관', category: 'FOOD', stayMinutes: 60 },
      { seqNo: 3, placeType: 'LOCAL_POI', placeRefId: 4814, name: '내장산 생태탐방원', category: 'SIGHTSEEING', stayMinutes: 60 },
    ],
  },
  5: {
    themeId: 5,
    themeName: '역사·문화 탐방',
    titleEmoji: null,
    region: 'NAEJANGSAN',
    summary: '사찰과 문화유산을 둘러보는 여행',
    introStory: '사찰과 문화유산을 둘러보는 여행',
    imageUrl: '/images/d1/theme_history.png',
    tags: ['사찰', '문화유산'],
    estimatedDurationLabel: null,
    difficultyLabel: null,
    items: [
      { seqNo: 1, placeType: 'LOCAL_POI', placeRefId: 4811, name: '내장사(정읍)', category: 'SIGHTSEEING', stayMinutes: 40 },
      { seqNo: 2, placeType: 'LOCAL_POI', placeRefId: 4922, name: '벽련암(정읍)', category: 'SIGHTSEEING', stayMinutes: 30 },
      { seqNo: 3, placeType: 'LOCAL_POI', placeRefId: 5054, name: '한국관', category: 'FOOD', stayMinutes: 60 },
      { seqNo: 4, placeType: 'LOCAL_POI', placeRefId: 5017, name: '정읍시립박물관', category: 'SIGHTSEEING', stayMinutes: 60 },
    ],
  },
}
