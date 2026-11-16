import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { apiRequest, getErrorMessage } from '../../api/apiClient.js'
import { ensureGuestSession } from '../../api/authApi.js'
import { createPlaceApi, toPlaceMarkers } from '../../api/placeApi.js'
import Chip from '../../components/common/Chip.jsx'
import TempNotice from '../journey/TempNotice.jsx'
import LocalContentSheet from './LocalContentSheet.jsx'
import NearbyMapCanvas from './NearbyMapCanvas.jsx'

const places = createPlaceApi(apiRequest)
const pageSize = 20

// 지도 위 분류 탭. 전체(value '')는 category 파라미터를 보내지 않아요.
const MAP_CATEGORIES = [
  { value: '', label: '전체' },
  { value: 'FOOD', label: '음식' },
  { value: 'SIGHTSEEING', label: '관광' },
  { value: 'EXPERIENCE', label: '체험' },
  { value: 'LODGING', label: '숙박' },
  { value: 'COMMERCIAL', label: '상권' },
]

// 값이 없거나 공백뿐이면 '없음'으로 봐요. 보여줄 때는 서버 값을 그대로 써요.
const hasText = (value) => typeof value === 'string' && value.trim() !== ''

function NearbyPlaceDetail({ poiId, canAdd, onClose, onAdd }) {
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
          {canAdd ? (
            <button
              type="button"
              className="b2-place-detail-add"
              onClick={() => onAdd({ ...place, poiId })}
            >
              일정에 추가
            </button>
          ) : (
            <p className="b2-place-detail-hint">
              일정에 추가하려면 일정표 화면의 &lsquo;주변 지역 콘텐츠&rsquo;로 들어와 주세요.
            </p>
          )}
        </>
      )}
    </section>
  )
}

/*
  journeyId: B-1에서 넘어온 일정 ID (없으면 지도·상세만 보고 추가는 안내만)
  onBackToJourney: B-3 '일정표로 돌아가기' (B-1이 다시 열리며 서버 일정을 새로 읽어요)
*/
export default function NearbyPlaceMap({ region, journeyId = null, onBackToJourney }) {
  const [category, setCategory] = useState('')
  const [page, setPage] = useState(0)
  const [result, setResult] = useState(null)
  const [selectedId, setSelectedId] = useState(null)
  const [sheetContent, setSheetContent] = useState(null) // B-3에 연 장소 (상세 응답 + poiId)
  const [addedIds, setAddedIds] = useState([])
  const [notice, setNotice] = useState('')
  const closeSheet = useCallback(() => setSheetContent(null), [])
  const closeNotice = useCallback(() => setNotice(''), [])
  const handleAdded = useCallback((poiId) => {
    setAddedIds((prev) => (prev.includes(poiId) ? prev : [...prev, poiId]))
  }, [])

  // 탭을 빠르게 바꾸면 이전 요청은 abort되고, 결과도 지금 탭·페이지와 맞을 때만 써요.
  useEffect(() => {
    const controller = new AbortController()
    ensureGuestSession()
      .then(() => places.getMapPlaces({
        region,
        category: category || undefined,
        page,
        size: pageSize,
        signal: controller.signal,
      }))
      .then((data) => {
        if (!controller.signal.aborted) setResult({ category, page, data })
      })
      .catch((error) => {
        if (!controller.signal.aborted) setResult({ category, page, error })
      })
    return () => controller.abort()
  }, [region, category, page])

  const isCurrent = result?.page === page && result?.category === category
  const data = isCurrent ? result.data : null
  const error = isCurrent ? result.error : null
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

  // 분류를 바꾸면 1페이지부터, 선택(상세 카드·마커·목록 강조)은 해제해요.
  function changeCategory(nextCategory) {
    if (nextCategory === category) return
    setSelectedId(null)
    setPage(0)
    setCategory(nextCategory)
  }

  // 로딩·빈 결과·실패 때도 탭은 항상 보여요.
  const tabs = (
    <div className="b2-chips b2-map-categories" role="group" aria-label="장소 분류">
      {MAP_CATEGORIES.map((option) => (
        <Chip
          key={option.value || 'ALL'}
          selected={category === option.value}
          onClick={() => changeCategory(option.value)}
        >
          {option.label}
        </Chip>
      ))}
    </div>
  )

  if (error || !data || !stops.length) {
    let message
    if (error) message = <p className="b2-empty" role="alert">{getErrorMessage(error, '주변 장소를 불러오지 못했어요.')}</p>
    else if (!data) message = <p className="b2-empty" role="status">주변 장소를 불러오는 중이에요.</p>
    else message = <p className="b2-empty">{category ? '이 분류에 표시할 장소가 없어요.' : '지도에 표시할 장소가 없어요.'}</p>
    return (
      <>
        {tabs}
        {message}
      </>
    )
  }

  const isFirstPage = page === 0
  const isLastPage = !data.hasNext

  return (
    <>
      {tabs}
      <NearbyMapCanvas key={`${category || 'ALL'}-${page}`} stops={stops} selectedId={selectedId} onSelect={setSelectedId} />
      {selectedId != null && (
        <NearbyPlaceDetail
          key={selectedId}
          poiId={selectedId}
          canAdd={Boolean(journeyId)}
          onClose={() => setSelectedId(null)}
          onAdd={setSheetContent}
        />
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
      {sheetContent && (
        <LocalContentSheet
          key={sheetContent.poiId}
          content={sheetContent}
          journeyId={journeyId}
          isAdded={addedIds.includes(sheetContent.poiId)}
          onClose={closeSheet}
          onAdded={handleAdded}
          onBackToJourney={onBackToJourney}
          onNotice={setNotice}
        />
      )}
      <TempNotice message={notice} onClose={closeNotice} />
    </>
  )
}
