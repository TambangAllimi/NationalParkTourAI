import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import Header from '../components/common/Header.jsx'
import TabBar from '../components/common/TabBar.jsx'
import { getMyJourneys } from '../api/journeyListApi.js'
import JourneyListCard from './journey-list/JourneyListCard.jsx'
import JourneyListEmpty from './journey-list/JourneyListEmpty.jsx'
import JourneyStatusTabs from './journey-list/JourneyStatusTabs.jsx'
import { LIST_VIEW, cardDestination, normalizeTab, splitByStatus } from './journey-list/journeyListHelpers.js'

import './JourneyPage.css'
import './JourneyListPage.css'

/*
  R-3 내 여행 (Figma 34:747 목록 / 35:893 빈 상태)
  주소: /journeys   (하단 탭 '내 여행'의 목적지)

  - 탭(계획 중 / 진행 중 / 종료)은 이 화면 안의 state예요. 새 주소를 만들지 않아요.
    처음 탭: 이전 화면이 넘긴 state.tab (예: R-2 평가 후 → 'COMPLETED') → ?status= → 마지막으로 본 탭 → 계획 중
  - 화면 상태: LOADING / READY / EMPTY(그 탭에 여행 없음) / ERROR
  - 카드 이동: journey-list/journeyListHelpers.js cardDestination

  주소 뒤 임시 확인용(화면에 노출 안 함): ?journeys=ERROR, ?empty=planned|progress|completed
*/
// 마지막으로 본 탭 (브라우저 실행 중에만). M-1·B-1에 갔다가 뒤로 돌아와도 같은 탭이 보여요.
let lastTab = null

function JourneyListPage() {
  const navigate = useNavigate()
  const location = useLocation()
  const searchParams = new URLSearchParams(location.search)
  const listScenario = searchParams.get('journeys')
  const emptyScenario = searchParams.get('empty')

  const [activeTab, setActiveTab] = useState(() =>
    normalizeTab(location.state?.tab ?? searchParams.get('status') ?? lastTab),
  )
  const [result, setResult] = useState({ status: LIST_VIEW.LOADING, journeys: [] })
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    let ignore = false
    getMyJourneys({ scenario: listScenario, empty: emptyScenario })
      .then((journeys) => {
        if (!ignore) setResult({ status: LIST_VIEW.READY, journeys })
      })
      .catch(() => {
        if (!ignore) setResult({ status: LIST_VIEW.ERROR, journeys: [] })
      })
    return () => {
      ignore = true
    }
  }, [listScenario, emptyScenario, reloadCount])

  const handleTabChange = (status) => {
    lastTab = status
    setActiveTab(status)
  }

  const handleRetry = () => {
    setResult({ status: LIST_VIEW.LOADING, journeys: [] })
    setReloadCount((count) => count + 1)
  }

  const groups = splitByStatus(result.journeys)
  const tabJourneys = groups[activeTab] ?? []
  const isReady = result.status === LIST_VIEW.READY
  const view = isReady && tabJourneys.length === 0 ? LIST_VIEW.EMPTY : result.status
  const counts = isReady
    ? Object.fromEntries(Object.entries(groups).map(([status, list]) => [status, list.length]))
    : null

  const openJourney = (journey) => {
    const { path, state } = cardDestination(journey)
    navigate(path, { state })
  }

  return (
    <div className="b1-page r3-page">
      <Header variant="brand" title="국립공원 Journey" subtitle="내 여행" />
      <JourneyStatusTabs activeTab={activeTab} counts={counts} onChange={handleTabChange} />

      <main
        className="r3-content"
        id="r3-panel"
        role="tabpanel"
        aria-labelledby={`r3-tab-${activeTab}`}
        aria-busy={view === LIST_VIEW.LOADING}
      >
        {view === LIST_VIEW.LOADING && <p className="b1-status">내 여행을 불러오는 중이에요.</p>}

        {view === LIST_VIEW.ERROR && (
          <div className="r3-error" role="alert">
            <p>내 여행을 불러오지 못했어요.</p>
            <button type="button" className="r3-retry" onClick={handleRetry}>
              다시 시도
            </button>
          </div>
        )}

        {view === LIST_VIEW.EMPTY && <JourneyListEmpty status={activeTab} onCreate={() => navigate('/home')} />}

        {view === LIST_VIEW.READY && (
          <ul className="r3-list">
            {tabJourneys.map((journey) => (
              <JourneyListCard key={journey.journeyId} journey={journey} onOpen={openJourney} />
            ))}
          </ul>
        )}
      </main>

      <div className="r3-tabbar">
        <TabBar activeTab="trip" />
      </div>
    </div>
  )
}

export default JourneyListPage
