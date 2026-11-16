/*
  R-4 내 여행 프로필 화면 문구·선택지 표 (Figma 4015:822 / 4015:915 / 4015:982)
  디자인에서 문구나 선택지가 바뀌면 이 파일만 고치면 돼요.
*/

// 화면 안 탭 (주소는 /profile 하나, ?tab=stories 로 AI 여행기 탭을 바로 열 수 있어요)
export const PROFILE_TABS = [
  { id: 'prefs', label: '취향' },
  { id: 'stories', label: 'AI 여행기' },
]

/*
  취향 섹션 선택지
  - value: 서버로 보내는 값. 체력·이동은 설계서 Enum(StaminaLevel, TransportType)이에요.
  - 여행 성향·음식 취향·관심사는 설계서에 Enum이 없어서(travelStyle·interests는 '콤마 구분 자유텍스트')
    Figma 글자를 그대로 값으로 써요. TODO(백엔드 확인): 허용 값 목록을 정하면 맞춰요.
  - multiple: 여러 개 고르기
*/
export const PREFERENCE_SECTIONS = [
  {
    field: 'staminaLevel',
    title: '체력 수준',
    icon: '🔋',
    multiple: false,
    options: [
      { value: 'LIGHT', label: '가볍게' },
      { value: 'NORMAL', label: '보통' },
      { value: 'ACTIVE', label: '적극적' },
    ],
  },
  {
    field: 'travelStyle',
    title: '여행 성향',
    icon: '🗺',
    multiple: true,
    options: ['힐링', '체험', '자연 위주', '사진'].map((label) => ({ value: label, label })),
  },
  {
    field: 'foodPref',
    title: '음식 취향',
    icon: '🍜',
    multiple: false, // Figma는 하나만 선택된 모습이라 하나만 골라요. TODO(백엔드 확인): foodPref 형식(하나/콤마)
    options: ['한식 선호', '지역 먹거리', '인스타 감성 카페', '가리지 않음'].map((label) => ({ value: label, label })),
  },
  {
    field: 'interests',
    title: '관심사',
    icon: '⭐',
    multiple: true,
    options: ['역사/전통', '문화/관광', '사진', '카페 투어', '트레킹'].map((label) => ({ value: label, label })),
  },
  {
    field: 'mobilityPref',
    title: '이동 선호',
    icon: '🚗',
    multiple: false,
    // 이동 선호는 자차 / 대중교통 두 가지예요 (단체버스는 삭제된 기능, Figma도 2개)
    options: [
      { value: 'PRIVATE_CAR', label: '자차 선호' },
      { value: 'PUBLIC_TRANSPORT', label: '대중교통 선호' },
    ],
  },
]

/*
  나만의 반달이 (미리 만든 이미지 중 하나를 고르기만 해요. 합성·서버 저장 없음)
  먹거리·사진·자연: web/public/images/characters/bandali/R4_food.png · R4_photograph.png · R4_nature.png (2026-11-16)
  TODO(디자인 자산): 기본 이미지(web/public/images/profile/bandali-default.png)는 아직 없어서 자리 표시가 보여요.
*/
export const BANDALI_STYLES = {
  DEFAULT: { label: '기본', image: '/images/profile/bandali-default.png', caption: '저장한 취향을 반영한 반달이예요' },
  FOOD: { label: '먹거리', image: '/images/characters/bandali/R4_food.png', caption: '맛있는 지역 음식을 좋아하는 반달이예요' },
  PHOTO: { label: '사진', image: '/images/characters/bandali/R4_photograph.png', caption: '여행 사진 남기기를 좋아하는 반달이예요' },
  NATURE: { label: '자연', image: '/images/characters/bandali/R4_nature.png', caption: '숲길과 자연을 좋아하는 반달이예요' },
}

// 대표 스타일 직접 고르기 (null = 취향에 맞춰 자동)
export const BANDALI_STYLE_CHOICES = [
  { value: null, label: '자동' },
  { value: 'FOOD', label: '먹거리' },
  { value: 'PHOTO', label: '사진' },
  { value: 'NATURE', label: '자연' },
]

export const PROFILE_COPY = {
  infoTitle: '저장한 취향은 다음 여행을 만들 때 참고해요.',
  infoText: '지금 진행 중인 여행 일정은 바뀌지 않아요.',
  previewNote: '미리보기 중 · 아래 \'내 취향 정보 저장\'을 눌러야 반영돼요',
  notSet: '아직 없음',
  saveButton: '내 취향 정보 저장',
  saving: '저장 중이에요',
  saved: '저장했어요',
  saveFailed: '저장하지 못했어요. 고른 값은 그대로 있어요. 다시 눌러 주세요.',
  loadFailed: '내 취향 정보를 불러오지 못했어요.',
  suggestTitle: '지난 여행으로 보면 이런 취향도 있어요',
  suggestText: '눌러서 고른 값에 넣을 수 있어요. 저장하기 전에는 반영되지 않아요.',
  historyTitle: '과거 여정 한눈에 보기',
  historyEmpty: '아직 마친 여행이 없어요. 여행을 마치면 여기에서 모아 볼 수 있어요.',
  walkPending: '평균 보행량 · 데이터 연동 예정',
}

export const STORIES_COPY = {
  title: '저장한 AI 여행기',
  subtitle: '최신순 · 저장 완료된 기록만 보여요',
  loading: '저장한 여행기를 불러오는 중이에요.',
  error: '저장한 여행기를 불러오지 못했어요.',
  retry: '다시 시도',
  open: '여행기 보기',
  emptyTitle: '아직 저장한 AI 여행기가 없어요.',
  emptyText: '여행을 마치고 AI 여행기를 저장하면 여기에서 다시 볼 수 있어요.',
  emptyAction: '내 여행 보기',
}
