import { useEffect, useRef, useState } from 'react'
import { loadNaverMaps, onNaverMapAuthFailure } from '../journey/naverMapLoader.js'

const MARKER_Z = 100
const SELECTED_MARKER_Z = 1000

// 번호 마커 모양. 선택한 마커는 더 크고 색이 반대예요(크기는 CSS와 맞춰요).
function markerIcon(maps, markerNo, selected) {
  const size = selected ? 38 : 30
  return {
    content: `<span class="nearby-map-marker${selected ? ' is-selected' : ''}">${markerNo}</span>`,
    anchor: new maps.Point(size / 2, size / 2),
  }
}

/*
  지도는 stops(한 페이지의 장소)가 바뀔 때만 새로 만들어요.
  selectedId가 바뀌면 이전·새 마커의 모양과 zIndex만 바꿔서, 사용자가 옮긴 위치·줌은 그대로 남아요.
*/
export default function NearbyMapCanvas({ stops, selectedId, onSelect }) {
  const container = useRef(null)
  const markersRef = useRef(new Map()) // stop.key → { marker, markerNo }
  const appliedRef = useRef(null) // 지금 강조된 마커의 key
  const mapsRef = useRef(null)
  const [status, setStatus] = useState('loading')
  const [markersVersion, setMarkersVersion] = useState(0)

  useEffect(() => {
    let active = true
    let map
    const cleanups = []
    const markers = markersRef.current
    const showFallback = () => {
      if (active) setStatus('fallback')
    }
    const unsubscribe = onNaverMapAuthFailure(showFallback)

    loadNaverMaps().then((maps) => {
      if (!active || !container.current) return
      mapsRef.current = maps
      const points = stops.map(({ point }) => new maps.LatLng(point.lat, point.lng))
      map = new maps.Map(container.current, { center: points[0], zoom: 13, zoomControl: true })
      const bounds = new maps.LatLngBounds(points[0], points[0])
      stops.forEach((stop, index) => {
        bounds.extend(points[index])
        const markerNo = index + 1
        const marker = new maps.Marker({
          map,
          position: points[index],
          title: stop.name,
          icon: markerIcon(maps, markerNo, false),
          zIndex: MARKER_Z,
        })
        markers.set(stop.key, { marker, markerNo })
        const listener = maps.Event.addListener(marker, 'click', () => onSelect(stop.key))
        cleanups.push(() => {
          maps.Event.removeListener(listener)
          marker.setMap(null)
        })
      })
      if (points.some((point) => !point.equals(points[0]))) {
        map.fitBounds(bounds, { top: 42, right: 42, bottom: 42, left: 42 })
      }
      appliedRef.current = null
      setStatus('ready')
      setMarkersVersion((version) => version + 1) // 새 마커에 선택 상태를 다시 입혀요
    }).catch(showFallback)

    return () => {
      active = false
      unsubscribe()
      cleanups.forEach((cleanup) => cleanup())
      markers.clear()
      appliedRef.current = null
      map?.destroy?.()
    }
  }, [stops, onSelect])

  // 선택이 바뀌면 이전 마커는 원래대로, 새 마커만 강조하고 맨 위로 올려요.
  useEffect(() => {
    const maps = mapsRef.current
    const markers = markersRef.current
    if (!maps || !markers.size) return
    const next = selectedId != null && markers.has(selectedId) ? selectedId : null
    const prev = appliedRef.current
    if (prev === next) return

    if (prev != null && markers.has(prev)) {
      const { marker, markerNo } = markers.get(prev)
      marker.setIcon(markerIcon(maps, markerNo, false))
      marker.setZIndex(MARKER_Z)
    }
    if (next != null) {
      const { marker, markerNo } = markers.get(next)
      marker.setIcon(markerIcon(maps, markerNo, true))
      marker.setZIndex(SELECTED_MARKER_Z)
    }
    appliedRef.current = next
  }, [selectedId, markersVersion])

  return (
    <section aria-label="주변 장소 지도">
      {status === 'loading' && <p role="status">지도를 불러오는 중이에요.</p>}
      {status === 'fallback' && (
        <p role="status">지도를 불러올 수 없어요. 아래 목록에서 장소를 선택해 주세요.</p>
      )}
      <div className="nearby-map-canvas" ref={container} hidden={status === 'fallback'} />
    </section>
  )
}
