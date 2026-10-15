import JourneyMapFallback from './JourneyMapFallback.jsx'
import JourneyMapPlaceholder from './JourneyMapPlaceholder.jsx'
import { MAP_STATUS } from './journeyMapFallback.js'

/*
  B-1 상단 지도 영역: 상태에 따라 정상 지도 / B-5 fallback 중 하나를 보여줘요.

  props
  - status: MAP_STATUS.READY | MAP_STATUS.FALLBACK
  - stops, legs, dayNo, dayCount: 선택한 일자의 경로 (journeyRoute.js)

  TODO(지도 담당): 실제 지도 컴포넌트가 생기면 READY 자리의 JourneyMapPlaceholder만 바꾸고,
  지도 SDK 로딩 실패·좌표 없음일 때 status를 FALLBACK으로 넘겨 주세요.
*/
function JourneyMapArea({ status, stops, legs, dayNo, dayCount }) {
  if (status === MAP_STATUS.FALLBACK) {
    return <JourneyMapFallback stops={stops} legs={legs} />
  }

  return <JourneyMapPlaceholder stops={stops} legs={legs} dayNo={dayNo} dayCount={dayCount} />
}

export default JourneyMapArea
