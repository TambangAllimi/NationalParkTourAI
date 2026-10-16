/*
  R-4 내 취향 프로필 임시 보관함 (브라우저 실행 중에만 유지, 새로고침하면 처음 값)
  TODO(API 연동): USR-02 GET / USR-03 PUT /api/v1/users/{userId}/profile 로 바꿔요.

  보관함 모양 (프론트 mock 전용)
  {
    savedProfile,          // 마지막으로 '저장'한 취향 (서버에 있는 값 역할)
    draftProfile,          // 화면에서 고치는 중인 값 (저장 전). 다른 화면에 갔다 와도 유지돼요
    suggestedPreferences,  // 지난 여행으로 계산한 추천 (자동 저장 안 해요)
    representativeStyle,   // 나만의 반달이 대표 스타일 (null = 자동). 프론트 전용, 서버로 안 보내요
    savedAt,               // 마지막 저장 시각
  }

  취향 한 벌 모양 (UserProfileRequestDto 기준. 화면에서는 여러 개 고르는 값만 배열로 들고 있어요)
  { staminaLevel, travelStyle: [], foodPref, mobilityPref, interests: [] }
  - 저장할 때 travelStyle·interests는 설계서대로 콤마 구분 글자로 바꿔 보내요(api/userProfileApi.js).
  - 동반자·피로도·단체버스 탑승지·날짜·이번 여행 요청 같은 '이번 여행만' 조건은 여기 넣지 않아요.
*/

// 처음 저장돼 있는 취향 예시 (Figma R-4 4015:822에 선택된 값 그대로)
export const MOCK_SAVED_PROFILE = {
  staminaLevel: 'NORMAL',
  travelStyle: ['체험', '자연 위주'],
  foodPref: '한식 선호',
  mobilityPref: 'PUBLIC_TRANSPORT',
  interests: ['문화/관광'],
}

// 첫 방문(USR-02가 모든 값을 null로 주는 경우) 확인용
export const EMPTY_PROFILE = {
  staminaLevel: null,
  travelStyle: [],
  foodPref: null,
  mobilityPref: null,
  interests: [],
}

const STORE_KEY = 'me' // TODO(AT-14/AT-16): 게스트 userId 규칙이 정해지면 그 값으로 바꿔요
const profileStore = new Map()

export function readUserProfile() {
  return profileStore.get(STORE_KEY) ?? null
}

export function writeUserProfile(patch) {
  const current = profileStore.get(STORE_KEY) ?? {}
  profileStore.set(STORE_KEY, { ...current, ...patch })
}
