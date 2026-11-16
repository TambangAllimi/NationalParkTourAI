/*
  M-2 '장소 바꾸기' 대체 후보 임시 데이터

  설계서 EDT-03(GET /api/v1/journeys/{id}/items/{itemId}/candidates)은
  같은 카테고리·같은 시간대 후보 3~4개를 돌려줘요. 지금은 백엔드가 없어서
  권역(region) × 카테고리(category)별로 화면 확인용 후보 3개씩만 넣어 뒀어요.

  - 이름은 Figma M-2(node 26:1208) 예시처럼 'A 한정식'처럼 일반 이름이에요. 실제 장소가 아니에요.
  - 좌표·영업시간·주소는 넣지 않았어요(임의로 만들지 않아요).
  - durationMin(체류시간)은 시간 변화를 확인하려고 조금씩 다르게 넣은 임시 값이에요.
  - placeRefId는 9000번대 임시 번호예요.
  TODO(백엔드 확인 필요): ReplacementCandidateResponseDto 필드가 설계서에 아직 없어요.
       지금은 JourneyItemResponseDto와 같은 이름(placeType, placeRefId, placeName, category, durationMin, source)에
       화면용 summary만 더했어요.
*/
const candidate = (placeType, placeRefId, placeName, category, durationMin, summary) => ({
  placeType,
  placeRefId,
  placeName,
  category,
  durationMin,
  summary,
  source: null, // 출처 미정 → 참고정보
})

export const REPLACEMENT_CANDIDATES = {
  NAEJANGSAN: {
    TRAIL: [
      candidate('PARK_COURSE', 9101, 'A 숲길 탐방로', 'TRAIL', 60, '완만한 길 · 같은 시간대'),
      candidate('PARK_COURSE', 9102, 'B 계곡 산책로', 'TRAIL', 50, '짧은 코스 · 쉬어 가기 좋음'),
      candidate('PARK_COURSE', 9103, 'C 전망 탐방로', 'TRAIL', 80, '오르막 조금 · 전망 구간'),
    ],
    FOOD: [
      candidate('LOCAL_POI', 9201, 'A 한정식', 'FOOD', 85, '넓은 좌석 · 같은 시간대'),
      candidate('LOCAL_POI', 9202, 'B 향토음식점', 'FOOD', 60, '지역 식재료 · 가까운 거리'),
      candidate('LOCAL_POI', 9203, 'C 지역식당', 'FOOD', 50, '조용한 좌석 · 주차 가능'),
    ],
    SIGHTSEEING: [
      candidate('LOCAL_POI', 9301, 'A 전통시장', 'SIGHTSEEING', 60, '먹거리 구경 · 같은 시간대'),
      candidate('LOCAL_POI', 9302, 'B 지역 전시관', 'SIGHTSEEING', 40, '실내 관람 · 짧은 체류'),
      candidate('LOCAL_POI', 9303, 'C 마을 산책길', 'SIGHTSEEING', 50, '평지 산책 · 사진 찍기 좋음'),
    ],
    EXPERIENCE: [
      candidate('LOCAL_POI', 9401, 'A 공방 체험', 'EXPERIENCE', 60, '손으로 만들기 · 같은 시간대'),
      candidate('LOCAL_POI', 9402, 'B 전통문화 체험', 'EXPERIENCE', 90, '해설 포함 · 실내'),
      candidate('LOCAL_POI', 9403, 'C 농촌 체험', 'EXPERIENCE', 70, '야외 활동 · 가족 단위'),
    ],
  },
  DEOGYUSAN: {
    TRAIL: [
      candidate('PARK_COURSE', 9111, 'A 숲길 탐방로', 'TRAIL', 100, '완만한 길 · 같은 시간대'),
      candidate('PARK_COURSE', 9112, 'B 계곡 산책로', 'TRAIL', 80, '짧은 코스 · 쉬어 가기 좋음'),
      candidate('PARK_COURSE', 9113, 'C 전망 탐방로', 'TRAIL', 140, '오르막 조금 · 전망 구간'),
    ],
    FOOD: [
      candidate('LOCAL_POI', 9211, 'A 한정식', 'FOOD', 80, '넓은 좌석 · 같은 시간대'),
      candidate('LOCAL_POI', 9212, 'B 향토음식점', 'FOOD', 60, '지역 식재료 · 가까운 거리'),
      candidate('LOCAL_POI', 9213, 'C 지역식당', 'FOOD', 50, '조용한 좌석 · 주차 가능'),
    ],
    SIGHTSEEING: [
      candidate('LOCAL_POI', 9311, 'A 전통시장', 'SIGHTSEEING', 70, '먹거리 구경 · 같은 시간대'),
      candidate('LOCAL_POI', 9312, 'B 지역 전시관', 'SIGHTSEEING', 60, '실내 관람 · 짧은 체류'),
      candidate('LOCAL_POI', 9313, 'C 마을 산책길', 'SIGHTSEEING', 80, '평지 산책 · 사진 찍기 좋음'),
    ],
    LODGING: [
      // 숙소는 체류시간 대신 원래 체크아웃 시각을 그대로 써요(durationMin null).
      candidate('LOCAL_POI', 9511, 'A 펜션', 'LODGING', null, '가족실 · 같은 지역'),
      candidate('LOCAL_POI', 9512, 'B 한옥 숙소', 'LODGING', null, '온돌방 · 조용한 마을'),
      candidate('LOCAL_POI', 9513, 'C 산장형 숙소', 'LODGING', null, '탐방로 가까움'),
    ],
  },
}
