/*
  B-1 지도 영역 상태 + B-5 fallback 화면 배치

  지도 영역은 세 상태 중 하나를 보여줘요. (JourneyMapArea가 고름)
  - LOADING:  네이버 지도 SDK 불러오는 중. JourneyMapPlaceholder(안내 문구)
  - READY:    실제 지도. JourneyNaverMap (네이버 Maps JavaScript SDK)
  - FALLBACK: B-5 지도 Fallback. 지도를 못 쓸 때 방문 순서만 번호 마커·점선으로 보여줘요.
*/
export const MAP_STATUS = {
  LOADING: 'LOADING',
  READY: 'READY',
  FALLBACK: 'FALLBACK',
}

/*
  fallback 마커 배치 (화면용 위치일 뿐, 실제 좌표가 아니에요)

  - 지점의 위도·경도(stop.point)는 쓰지 않아요. 방문 순서(index)만으로 자리를 정해요.
  - 모양은 Figma B-5(node 22:39)처럼 위에서 아래로 지그재그로 내려가요.
    x 흐름은 Figma 마커 위치(350px 기준 약 14% → 68% → 83% → 47%)를 따랐어요.
  - 위치는 지도 칸 기준 % 값이에요. { x: 0~100, y: 0~100 }
*/
const X_PATTERN = [16, 68, 84, 46]
const TOP = 8
const BOTTOM = 92

export function getFallbackSlots(count) {
  return Array.from({ length: count }, (_, index) => ({
    x: X_PATTERN[index % X_PATTERN.length],
    y: count > 1 ? TOP + ((BOTTOM - TOP) * index) / (count - 1) : (TOP + BOTTOM) / 2,
  }))
}
