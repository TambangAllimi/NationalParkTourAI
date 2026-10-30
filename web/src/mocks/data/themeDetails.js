/*
  D-1a 테마 상세 임시 데이터 (백엔드 연결 전까지만 사용)

  - 키는 D-1(HomePage) 테마 카드의 id와 같아요. 예: /themes/healing
  - 모양은 API 설계서의 ThemeCardResponseDto를 따랐어요.
    (themeId, themeName, region, introStory, courses ...)
  - 설계서에 아직 없는 화면용 값은 아래처럼 표시해 두었어요.
      imageUrl                  THM-01 주의사항에만 언급, DTO 필드 확인 필요
      tags                      DTO에 없음 (확인 필요)
      previewItems              DTO는 miniTimeline(문자열) + courses(코스 목록)라 형태가 다름
      estimatedDurationLabel    DTO에 없음 (API 설계서 미결정 AT-19)
      difficultyLabel           DTO에 없음 (API 설계서 미결정 AT-19)

  'healing'만 Figma D-1a 문구 그대로예요.
  나머지 4개는 D-1의 임시 문구만 옮겼고, 미니 일정·소요시간·난이도는 비워 뒀어요(화면에서 숨겨짐).
*/

import { THEME_IMAGES } from '../../data/themeImages.js'

// 대표 사진 경로는 data/themeImages.js에서 한 곳으로 관리해요. null이면 D-1a에서 초록 배경만 보여요.

export const THEME_DETAILS = {
  healing: {
    themeId: 'healing',
    themeName: '느긋한 힐링',
    titleEmoji: '🌿',
    region: 'NAEJANGSAN',
    introStory:
      '많이 걷지 않아도 괜찮은 완경사 길을 천천히 걸으며 풍경을 만나요. 조용한 찻집에서 여유롭게 하루를 마무리해요.',
    imageUrl: THEME_IMAGES.healing,
    tags: ['조각공원 길', '단풍 탐방로', '휴식 공간'],
    previewItems: [
      { name: '내장산국립공원 탐방', stayMinutes: 40, category: '탐방·자연' },
      { name: '정읍 산채한정식', stayMinutes: 60, category: '식음' },
      { name: '정읍 쌍화차거리', stayMinutes: 50, category: '관광' },
    ],
    estimatedDurationLabel: '약 5시간',
    difficultyLabel: '쉬움',
  },
  trekking: {
    themeId: 'trekking',
    themeName: '가벼운 트레킹',
    region: null,
    introStory: '(임시 문구) 무리 없는 코스로 숲길을 걷는 여행',
    imageUrl: THEME_IMAGES.trekking,
    tags: ['탐방로 입구', '전망대'],
    previewItems: [],
    estimatedDurationLabel: null,
    difficultyLabel: null,
  },
  photo: {
    themeId: 'photo',
    themeName: '사진 명소 산책',
    region: null,
    introStory: '(임시 문구) 계절 풍경을 사진으로 남기는 여행',
    imageUrl: THEME_IMAGES.photo,
    tags: ['포토 스팟', '계곡'],
    previewItems: [],
    estimatedDurationLabel: null,
    difficultyLabel: null,
  },
  family: {
    themeId: 'family',
    themeName: '가족과 함께',
    region: null,
    introStory: '(임시 문구) 아이와 어르신도 편하게 즐기는 여행',
    imageUrl: THEME_IMAGES.family,
    tags: ['평탄한 길', '쉼터'],
    previewItems: [],
    estimatedDurationLabel: null,
    difficultyLabel: null,
  },
  culture: {
    themeId: 'culture',
    themeName: '역사·문화 탐방',
    region: null,
    introStory: '(임시 문구) 사찰과 문화유산을 둘러보는 여행',
    imageUrl: THEME_IMAGES.culture,
    tags: ['사찰', '문화유산'],
    previewItems: [],
    estimatedDurationLabel: null,
    difficultyLabel: null,
  },
}
