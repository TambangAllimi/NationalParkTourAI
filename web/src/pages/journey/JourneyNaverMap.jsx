import { useEffect, useRef } from 'react'

import { formatTime } from './journeyRoute.js'

/*
  B-1 실제 일정 지도 (네이버 Maps JavaScript SDK)
  JourneyMapArea가 SDK 로딩에 성공했을 때만 보여줘요. 실패하면 B-5 대체 지도(JourneyMapFallback)예요.

  props (B-5 대체 지도와 같은 값을 받아요)
  - maps: window.naver.maps (naverMapLoader.js가 넘겨줌)
  - stops: 선택한 일자의 지점 { key, kind, markerNo, name, point, time, item } (journeyRoute.js)
           2일차부터 첫 지점은 전날 마지막 장소예요(일정표 첫 줄과 같아요).
  - legs:  선택한 일자의 구간 { key, fromKey, toKey, estimated }
  - onError: 지도 만들기 자체가 실패했을 때 → B-5 대체 지도로 바꿔요.

  그리는 규칙
  - 마커 번호 = stop.markerNo (일정표 순서와 같은 번호: ① 출발지, ② 첫 장소 …). 귀가는 🏠.
  - 좌표(point)가 없는 지점은 마커를 그리지 않아요.
  - 출발지와 귀가처럼 좌표가 같은 지점은 마커 하나로 합치고, 눌렀을 때 두 시각을 함께 보여줘요.
  - 연결선은 양 끝 좌표가 모두 있는 구간만 그려요. 실제 길이 아니라 '방문 순서 연결선'(직선)이에요.
    estimated === true 구간은 점선, 아니면 실선.
*/
const LINE_COLOR = '#2E3D2F'
const ESTIMATED_COLOR = '#A0522D'
const MARKER_SIZE = 28

function pointKey(point) {
  return `${point.lat},${point.lng}`
}

// 마커를 눌렀을 때 보여줄 줄: 장소명 + 시각
function stopLines(stop, isCarryOver) {
  if (stop.kind === 'ORIGIN') {
    return { title: `출발지 · ${stop.name}`, time: `출발 ${formatTime(stop.time)}` }
  }
  if (stop.kind === 'RETURN') {
    return { title: `귀가 · ${stop.name}`, time: `귀가 도착 ${formatTime(stop.time)}` }
  }
  if (isCarryOver) {
    return { title: stop.name, time: `출발 ${formatTime(stop.item?.departureTime)}` }
  }
  const arrive = formatTime(stop.time)
  const leave = formatTime(stop.item?.departureTime)
  return { title: stop.name, time: leave ? `${arrive} ~ ${leave}` : arrive }
}

// 서버 값(장소명)이 들어가니 innerHTML 대신 DOM으로 만들어요.
function buildInfoContent(entries) {
  const box = document.createElement('div')
  box.className = 'b1-naver-info'
  entries.forEach(({ title, time }) => {
    const name = document.createElement('strong')
    name.textContent = title
    const when = document.createElement('span')
    when.textContent = time
    box.append(name, when)
  })
  return box
}

function markerHtml(stop) {
  const isReturn = stop.kind === 'RETURN'
  const label = stop.markerNo ?? '🏠'
  return `<span class="b1-naver-marker${isReturn ? ' is-return' : ''}" aria-hidden="true">${label}</span>`
}

function JourneyNaverMap({ maps, stops, legs, onError }) {
  const containerRef = useRef(null)
  const mapRef = useRef(null)

  // 지도는 한 번만 만들어요. 화면을 떠나면 정리해요.
  useEffect(() => {
    try {
      mapRef.current = new maps.Map(containerRef.current, {
        zoom: 11,
        zoomControl: true,
        zoomControlOptions: { position: maps.Position.TOP_RIGHT },
        mapDataControl: false,
        scaleControl: false,
      })
    } catch (error) {
      onError?.(error)
    }
    return () => {
      mapRef.current?.destroy?.()
      mapRef.current = null
    }
  }, [maps, onError])

  // 선택한 일자가 바뀌면 마커·연결선을 다시 그려요.
  useEffect(() => {
    const map = mapRef.current
    if (!map) return undefined

    const overlays = []
    const infoWindow = new maps.InfoWindow({
      content: '',
      borderWidth: 1,
      borderColor: '#D6DDD3',
      backgroundColor: '#FFFFFF',
      anchorSize: new maps.Size(10, 8),
      pixelOffset: new maps.Point(0, -4),
    })

    // 좌표가 같은 지점은 한 마커로 묶어요 (보통 출발지 = 귀가).
    const groups = new Map()
    stops.forEach((stop, index) => {
      if (!stop.point) return
      const key = pointKey(stop.point)
      const entry = stopLines(stop, index === 0 && stop.kind === 'PLACE')
      if (groups.has(key)) {
        groups.get(key).entries.push(entry)
      } else {
        groups.set(key, { stop, entries: [entry] })
      }
    })

    const bounds = []
    groups.forEach(({ stop, entries }) => {
      const position = new maps.LatLng(stop.point.lat, stop.point.lng)
      bounds.push(position)
      const marker = new maps.Marker({
        map,
        position,
        title: entries.map((entry) => entry.title).join(' / '),
        icon: {
          content: markerHtml(stop),
          anchor: new maps.Point(MARKER_SIZE / 2, MARKER_SIZE / 2),
        },
        zIndex: 100 - (stop.markerNo ?? 99),
      })
      maps.Event.addListener(marker, 'click', () => {
        infoWindow.setContent(buildInfoContent(entries))
        infoWindow.open(map, marker)
      })
      overlays.push(marker)
    })

    const pointByKey = new Map(stops.map((stop) => [stop.key, stop.point]))
    legs.forEach((leg) => {
      const from = pointByKey.get(leg.fromKey)
      const to = pointByKey.get(leg.toKey)
      if (!from || !to) return
      overlays.push(
        new maps.Polyline({
          map,
          path: [new maps.LatLng(from.lat, from.lng), new maps.LatLng(to.lat, to.lng)],
          strokeColor: leg.estimated ? ESTIMATED_COLOR : LINE_COLOR,
          strokeWeight: 3,
          strokeOpacity: 0.9,
          strokeStyle: leg.estimated ? 'shortdash' : 'solid',
          strokeLineCap: 'round',
        }),
      )
    })

    if (bounds.length === 1) {
      map.setCenter(bounds[0])
      map.setZoom(14)
    } else if (bounds.length > 1) {
      const area = new maps.LatLngBounds(bounds[0], bounds[0])
      bounds.forEach((position) => area.extend(position))
      map.fitBounds(area, { top: 48, right: 40, bottom: 40, left: 40 })
    }

    return () => {
      infoWindow.close()
      overlays.forEach((overlay) => overlay.setMap(null))
    }
  }, [maps, stops, legs])

  const missingCount = stops.filter((stop) => !stop.point).length
  const hasEstimated = legs.some((leg) => leg.estimated)

  return (
    <section className="b1-map-live" aria-label="지도">
      <div className="b1-fallback-head">
        <p className="b1-fallback-title">방문 순서 연결선{hasEstimated && ' · 일부 추정'}</p>
        <p className="b1-fallback-notice" role="note">
          실제 탐방 경로가 아닌 방문 순서를 이은 선입니다
        </p>
      </div>

      <div ref={containerRef} className="b1-naver-canvas" data-testid="b1-naver-map" />

      <p className="b1-fallback-legend">
        <span className="b1-legend-item">
          <span className="b1-legend-line is-solid" aria-hidden="true" />
          방문 순서 연결선
        </span>
        <span className="b1-legend-item">
          <span className="b1-legend-line is-estimated" aria-hidden="true" />
          추정 구간
        </span>
        {missingCount > 0 && (
          <span className="b1-legend-item">위치 정보가 없는 {missingCount}곳은 표시하지 않았어요</span>
        )}
      </p>
    </section>
  )
}

export default JourneyNaverMap
