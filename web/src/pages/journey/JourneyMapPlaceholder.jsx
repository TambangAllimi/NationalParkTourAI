/*
  B-1 상단 지도 영역: 네이버 지도 SDK를 불러오는 동안 잠깐 보여주는 자리
  (불러오면 JourneyNaverMap, 실패하면 B-5 JourneyMapFallback으로 바뀌어요. JourneyMapArea가 골라요)
  별도 탭이나 화면(route)은 없어요.

  props (일정표와 같은 Journey 데이터에서 '선택한 일자'만 잘라서 받아요)
  - stops: 이 일자의 지점 [출발지 또는 전날 숙소, 장소..., (마지막 날) 귀가]
      { key, kind, markerNo, name, point, time, dayNo, item }  ← journeyRoute.js 참고
  - legs: 이 일자의 이동 구간 { fromKey, toKey, transport, travelMin, estimated(true면 점선) }
  - dayNo, dayCount: 선택한 일자 / 전체 일수

  마커·선은 그리지 않고 안내 문구만 보여줘요.
*/
function JourneyMapPlaceholder({ stops, legs, dayNo, dayCount }) {
  // 2일차의 시작점(전날 숙소)은 빼고, 그날 방문하는 장소만 세요.
  const placeCount = stops.filter((stop) => stop.kind === 'PLACE' && stop.dayNo === dayNo).length
  const dayLabel = dayCount > 1 ? `${dayNo}일차 · ` : ''

  return (
    <section className="b1-map-placeholder" aria-label="지도">
      <p className="b1-map-title">지도를 불러오는 중이에요</p>
      <p className="b1-map-detail">
        {dayLabel}방문 장소 {placeCount}곳, 이동 구간 {legs.length}개를 지도에 표시할게요.
      </p>
    </section>
  )
}

export default JourneyMapPlaceholder
