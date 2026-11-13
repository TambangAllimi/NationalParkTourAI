import { useEffect, useMemo, useState } from 'react'
import { apiRequest, getErrorMessage } from '../../api/apiClient.js'
import { ensureGuestSession } from '../../api/authApi.js'
import { createPlaceApi, toPlaceMarkers } from '../../api/placeApi.js'
import NearbyMapCanvas from './NearbyMapCanvas.jsx'

const places = createPlaceApi(apiRequest)
const pageSize = 20

function NearbyPlaceDetail({ poiId, onClose }) {
  const [result, setResult] = useState(null)

  useEffect(() => {
    const controller = new AbortController()
    places.getPlaceDetail('LOCAL_POI', poiId, { signal: controller.signal })
      .then((data) => setResult({ data }))
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ error })
      })
    return () => controller.abort()
  }, [poiId])

  return (
    <section aria-label="선택한 장소" aria-live="polite">
      <button type="button" onClick={onClose}>상세 닫기</button>
      {!result && <p>장소 정보를 불러오는 중이에요.</p>}
      {result?.error && <p>{getErrorMessage(result.error, '장소 상세 정보를 불러오지 못했어요.')}</p>}
      {result?.data && (
        <>
          <h2>{result.data.name}</h2>
          {result.data.address && <p>{result.data.address}</p>}
          <p>{result.data.description || '등록된 소개글이 없어요.'}</p>
        </>
      )}
    </section>
  )
}

export default function NearbyPlaceMap({ region }) {
  const [page, setPage] = useState(0)
  const [result, setResult] = useState(null)
  const [selectedId, setSelectedId] = useState(null)

  useEffect(() => {
    const controller = new AbortController()
    ensureGuestSession()
      .then(() => places.getMapPlaces({ region, page, size: pageSize, signal: controller.signal }))
      .then((data) => setResult({ page, data }))
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ page, error })
      })
    return () => controller.abort()
  }, [region, page])

  const data = result?.page === page ? result.data : null
  const error = result?.page === page ? result.error : null
  const stops = useMemo(() => toPlaceMarkers(data?.items ?? []).map((place, index) => ({
    key: place.placeRefId,
    name: place.name,
    point: { lat: place.lat, lng: place.lng },
    markerNo: index + 1,
    kind: 'PLACE',
  })), [data])

  function changePage(nextPage) {
    setSelectedId(null)
    setPage(nextPage)
  }

  if (error) return <p role="alert">{getErrorMessage(error, '주변 장소를 불러오지 못했어요.')}</p>
  if (!data) return <p role="status">주변 장소를 불러오는 중이에요.</p>
  if (!stops.length) return <p>지도에 표시할 장소가 없어요.</p>

  return (
    <>
      <NearbyMapCanvas key={page} stops={stops} onSelect={setSelectedId} />
      {selectedId != null && (
        <NearbyPlaceDetail key={selectedId} poiId={selectedId} onClose={() => setSelectedId(null)} />
      )}
      <ol aria-label="지도에 표시된 장소">
        {stops.map((stop) => (
          <li key={stop.key}>
            <button type="button" onClick={() => setSelectedId(stop.key)}>{stop.name}</button>
          </li>
        ))}
      </ol>
      <nav aria-label="주변 장소 페이지">
        <button type="button" disabled={page === 0} onClick={() => changePage(page - 1)}>이전</button>
        <span> {page + 1}페이지 </span>
        <button type="button" disabled={!data.hasNext} onClick={() => changePage(page + 1)}>다음</button>
      </nav>
    </>
  )
}
