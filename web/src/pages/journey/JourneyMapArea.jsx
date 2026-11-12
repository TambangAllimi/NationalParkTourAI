import { useCallback, useEffect, useState } from 'react'

import JourneyMapFallback from './JourneyMapFallback.jsx'
import JourneyMapPlaceholder from './JourneyMapPlaceholder.jsx'
import JourneyNaverMap from './JourneyNaverMap.jsx'
import { MAP_STATUS } from './journeyMapFallback.js'
import {
  NAVER_MAP_CLIENT_ID,
  isNaverMapAuthFailed,
  loadNaverMaps,
  onNaverMapAuthFailure,
} from './naverMapLoader.js'

/*
  B-1 상단 지도 영역: 네이버 지도 SDK 상태에 따라 실제 지도 / B-5 대체 지도 중 하나를 보여줘요.

  props
  - stops, legs, dayNo, dayCount: 선택한 일자의 경로 (journeyRoute.js, 일정표와 같은 값)

  상태 (MAP_STATUS)
  - LOADING:  SDK 불러오는 중 → JourneyMapPlaceholder(안내 문구)
  - READY:    SDK 준비 완료 + 이 일자에 좌표 있는 지점이 하나 이상 → JourneyNaverMap
  - FALLBACK: Client ID 없음 · 스크립트 로딩 실패 · 인증 실패 · 지도 만들기 실패
              · 이 일자에 좌표가 하나도 없음 → JourneyMapFallback (B-5)
*/
function initialSdkState() {
  if (!NAVER_MAP_CLIENT_ID || isNaverMapAuthFailed()) return { status: MAP_STATUS.FALLBACK, maps: null }
  if (window.naver?.maps?.Map) return { status: MAP_STATUS.READY, maps: window.naver.maps }
  return { status: MAP_STATUS.LOADING, maps: null }
}

function JourneyMapArea({ stops, legs, dayNo, dayCount }) {
  const [sdk, setSdk] = useState(initialSdkState)

  useEffect(() => {
    if (!NAVER_MAP_CLIENT_ID) return undefined
    let ignore = false
    const fallback = (reason) => {
      if (import.meta.env.DEV) console.warn('[B-1 지도] 네이버 지도 대신 대체 지도를 보여줘요:', reason)
      if (!ignore) setSdk({ status: MAP_STATUS.FALLBACK, maps: null })
    }

    loadNaverMaps()
      .then((maps) => {
        if (!ignore) setSdk({ status: MAP_STATUS.READY, maps })
      })
      .catch((error) => fallback(error?.code ?? error))
    // 인증 실패는 스크립트를 받은 뒤에 따로 올 수 있어요.
    const stopListening = onNaverMapAuthFailure(() => fallback('AUTH_FAILED'))

    return () => {
      ignore = true
      stopListening()
    }
  }, [])

  const handleMapError = useCallback(() => setSdk({ status: MAP_STATUS.FALLBACK, maps: null }), [])

  const hasPoint = stops.some((stop) => stop.point)

  if (sdk.status === MAP_STATUS.LOADING) {
    return <JourneyMapPlaceholder stops={stops} legs={legs} dayNo={dayNo} dayCount={dayCount} />
  }
  if (sdk.status === MAP_STATUS.READY && hasPoint) {
    return <JourneyNaverMap maps={sdk.maps} stops={stops} legs={legs} onError={handleMapError} />
  }
  return <JourneyMapFallback stops={stops} legs={legs} />
}

export default JourneyMapArea
