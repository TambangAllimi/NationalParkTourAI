import { useEffect, useMemo, useRef, useState } from 'react'
import { apiRequest, getErrorMessage } from '../../api/apiClient.js'
import { ensureGuestSession } from '../../api/authApi.js'
import { createPlaceApi, toPlaceMarkers } from '../../api/placeApi.js'
import NearbyMapCanvas from './NearbyMapCanvas.jsx'

const places = createPlaceApi(apiRequest)
const pageSize = 20

// 값이 없거나 공백뿐이면 '없음'으로 봐요. 보여줄 때는 서버 값을 그대로 써요.
const hasText = (value) => typeof value === 'string' && value.trim() !== ''

function NearbyPlaceDetail({ poiId, onClose }) {
  const [result, setResult] = useState(null)
  const cardRef = useRef(null)

  useEffect(() => {
    const controller = new AbortController()
    places.getPlaceDetail('LOCAL_POI', poiId, { signal: controller.signal })
      .then((data) => setResult({ data }))
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ error })
      })
    return () => controller.abort()
  }, [poiId])

  // 목록 아래쪽에서 골라도 카드가 화면에 보이게 살짝 스크롤해요.
  useEffect(() => {
    cardRef.current?.scrollIntoView?.({ block: 'nearest', behavior: 'smooth' })
  }, [poiId])

  const place = result?.data

  return (
    <section ref={cardRef} className="b2-place-detail" aria-label="선택한 장소" aria-live="polite">
      <div className="b2-place-detail-head">
        {place ? (
          <h2 className="b2-place-detail-name">{place.name}</h2>
        ) : (
          <p className={`b2-place-detail-status${result?.error ? ' is-error' : ''}`}>
            {result?.error
              ? getErrorMessage(result.error, '장소 상세 정보를 불러오지 못했어요.')
              : '장소 정보를 불러오는 중이에요.'}
          </p>
        )}
        <button type="button" className="b2-place-detail-close" onClick={onClose}>상세 닫기</button>
      </div>
      {place && (
        <>
          {hasText(place.address) && <p className="b2-place-detail-address">{place.address}</p>}
          {hasText(place.description) ? (
            <p className="b2-place-detail-description">{place.description}</p>
          ) : (
            <p className="b2-place-detail-empty">등록된 소개글이 없어요.</p>
          )}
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

  if (error) return <p className="b2-empty" role="alert">{getErrorMessage(error, '주변 장소를 불러오지 못했어요.')}</p>
  if (!data) return <p className="b2-empty" role="status">주변 장소를 불러오는 중이에요.</p>
  if (!stops.length) return <p className="b2-empty">지도에 표시할 장소가 없어요.</p>

  const isFirstPage = page === 0
  const isLastPage = !data.hasNext

  return (
    <>
      <NearbyMapCanvas key={page} stops={stops} onSelect={setSelectedId} />
      {selectedId != null && (
        <NearbyPlaceDetail key={selectedId} poiId={selectedId} onClose={() => setSelectedId(null)} />
      )}
      <ol className="b2-place-list" aria-label="지도에 표시된 장소">
        {stops.map((stop) => {
          const selected = stop.key === selectedId
          return (
            <li key={stop.key}>
              <button
                type="button"
                className={`b2-place-row${selected ? ' is-selected' : ''}`}
                aria-pressed={selected}
                onClick={() => setSelectedId(stop.key)}
              >
                <span className="b2-place-row-no" aria-hidden="true">{stop.markerNo}</span>
                <span className="b2-place-row-name">{stop.name}</span>
              </button>
            </li>
          )
        })}
      </ol>
      <nav className="b2-pager" aria-label="주변 장소 페이지">
        <button
          type="button"
          className="b2-pager-button"
          disabled={isFirstPage}
          onClick={() => changePage(page - 1)}
        >
          이전
        </button>
        <span className="b2-pager-current" aria-current="page">{page + 1}페이지</span>
        <button
          type="button"
          className="b2-pager-button"
          disabled={isLastPage}
          onClick={() => changePage(page + 1)}
        >
          다음
        </button>
      </nav>
    </>
  )
}
