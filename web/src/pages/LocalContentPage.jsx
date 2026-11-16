import { useCallback, useEffect, useMemo, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import { USE_MOCK_API } from '../api/apiClient.js'
import NearbyPlaceMap from './local-content/NearbyPlaceMap.jsx'
import { getLocalContents } from '../api/localContentApi.js'
import { REGION_META } from './journey/journeyOptions.js'
import TempNotice from './journey/TempNotice.jsx'
import LocalContentFilters from './local-content/LocalContentFilters.jsx'
import LocalContentList from './local-content/LocalContentList.jsx'
import LocalContentSheet from './local-content/LocalContentSheet.jsx'
import {
  ALL_CATEGORY,
  DEFAULT_CATEGORY,
  DEFAULT_FILTERS,
} from './local-content/localContentOptions.js'

import './LocalContentPage.css'

/*
  B-2 주변 지역 콘텐츠 (Figma node 11:1001) + B-3 상세 바텀시트 (11:1129)
  주소: /journey/nearby   (B-1 '주변 지역 콘텐츠 더보기'에서 들어와요)

  B-1에서 넘어온 값: location.state = { journeyId, region }
  주소로 바로 들어오면 내장산(정읍) 임시 데이터를 보여줘요.

  상태 흐름
    B-2 목록 상태: contents(불러온 목록), category, filters, addedIds
    B-3 열림 상태: selectedContent  (null이면 닫힘, 값이 있으면 그 콘텐츠로 시트가 열림)
    B-3 안의 상태(미리보기·추가 진행)는 LocalContentSheet가 따로 들고 있어요.
*/
function MockLocalContentPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const journeyId = location.state?.journeyId ?? null
  const region = location.state?.region ?? 'NAEJANGSAN'
  const areaName = REGION_META[region]?.area ?? region

  // ---- B-2 목록 상태 ----
  const [result, setResult] = useState({ region: null, contents: [], error: null })
  const [category, setCategory] = useState(DEFAULT_CATEGORY)
  const [filters, setFilters] = useState(DEFAULT_FILTERS)
  const [addedIds, setAddedIds] = useState([]) // 이번 화면에서 추가한 콘텐츠 (임시)

  // ---- B-3 열림 상태 ----
  const [selectedContent, setSelectedContent] = useState(null)

  const [notice, setNotice] = useState('')
  const closeNotice = useCallback(() => setNotice(''), [])

  useEffect(() => {
    let ignore = false
    getLocalContents({ journeyId, region })
      .then((contents) => {
        if (!ignore) setResult({ region, contents, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ region, contents: [], error })
      })
    return () => {
      ignore = true
    }
  }, [journeyId, region])

  const isLoading = result.region !== region

  // 카테고리·필터는 지금 화면에서 걸러요. TODO: 실제 API는 category를 쿼리로 보내 서버에서 걸러요('전체'면 category 없이 요청).
  const visibleContents = useMemo(
    () =>
      result.contents.filter(
        (content) =>
          (category === ALL_CATEGORY || content.category === category) &&
          filters.every((filter) => content.filterKeys?.includes(filter)),
      ),
    [result.contents, category, filters],
  )

  const toggleFilter = (value) => {
    setFilters((prev) =>
      prev.includes(value) ? prev.filter((item) => item !== value) : [...prev, value],
    )
  }

  const closeSheet = useCallback(() => setSelectedContent(null), [])

  const handleAdded = (poiId) => {
    setAddedIds((prev) => (prev.includes(poiId) ? prev : [...prev, poiId]))
  }

  // TODO: EDT-02 응답의 바뀐 Journey를 B-1에 넘겨서 추가한 장소가 보이게 하기
  const backToJourney = () => navigate(-1)

  return (
    <div className="b2-page">
      <Header title="주변 지역 콘텐츠" onBack={() => navigate(-1)} />

      <main className="b2-content">
        <LocalContentFilters
          areaName={areaName}
          category={category}
          onCategoryChange={setCategory}
          filters={filters}
          onFilterToggle={toggleFilter}
        />

        {isLoading && <p className="b2-empty">콘텐츠를 불러오는 중이에요.</p>}
        {!isLoading && result.error && <p className="b2-empty">콘텐츠를 불러오지 못했어요.</p>}
        {!isLoading && !result.error && (
          <LocalContentList
            contents={visibleContents}
            addedIds={addedIds}
            onSelect={setSelectedContent}
          />
        )}
      </main>

      {selectedContent && (
        <LocalContentSheet
          key={selectedContent.poiId}
          content={selectedContent}
          journeyId={journeyId}
          isAdded={addedIds.includes(selectedContent.poiId)}
          onClose={closeSheet}
          onAdded={handleAdded}
          onBackToJourney={backToJourney}
          onNotice={setNotice}
        />
      )}

      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default function LocalContentPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const region = location.state?.region ?? 'NAEJANGSAN'
  const journeyId = location.state?.journeyId ?? null

  if (USE_MOCK_API) return <MockLocalContentPage />

  return (
    <div className="b2-page">
      <Header title="주변 지역 콘텐츠" onBack={() => navigate(-1)} />
      <main className="b2-content">
        <NearbyPlaceMap
          key={region}
          region={region}
          journeyId={journeyId}
          // B-1에서 들어온 기록으로 돌아가요. B-1은 다시 열릴 때 같은 journeyId로 서버 일정을 읽어요.
          onBackToJourney={() => navigate(-1)}
        />
      </main>
    </div>
  )
}
