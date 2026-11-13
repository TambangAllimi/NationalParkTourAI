import { useEffect, useRef, useState } from 'react'
import { loadNaverMaps, onNaverMapAuthFailure } from '../journey/naverMapLoader.js'

export default function NearbyMapCanvas({ stops, onSelect }) {
  const container = useRef(null)
  const [status, setStatus] = useState('loading')

  useEffect(() => {
    let active = true
    let map
    const cleanups = []
    const showFallback = () => {
      if (active) setStatus('fallback')
    }
    const unsubscribe = onNaverMapAuthFailure(showFallback)

    loadNaverMaps().then((maps) => {
      if (!active || !container.current) return
      const points = stops.map(({ point }) => new maps.LatLng(point.lat, point.lng))
      map = new maps.Map(container.current, { center: points[0], zoom: 13, zoomControl: true })
      const bounds = new maps.LatLngBounds(points[0], points[0])
      stops.forEach((stop, index) => {
        bounds.extend(points[index])
        const marker = new maps.Marker({
          map,
          position: points[index],
          title: stop.name,
          icon: {
            content: `<span class="nearby-map-marker">${index + 1}</span>`,
            anchor: new maps.Point(15, 15),
          },
        })
        const listener = maps.Event.addListener(marker, 'click', () => onSelect(stop.key))
        cleanups.push(() => {
          maps.Event.removeListener(listener)
          marker.setMap(null)
        })
      })
      if (points.some((point) => !point.equals(points[0]))) {
        map.fitBounds(bounds, { top: 42, right: 42, bottom: 42, left: 42 })
      }
      setStatus('ready')
    }).catch(showFallback)

    return () => {
      active = false
      unsubscribe()
      cleanups.forEach((cleanup) => cleanup())
      map?.destroy?.()
    }
  }, [stops, onSelect])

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
