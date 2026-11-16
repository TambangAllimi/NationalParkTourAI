import { JOURNEY_TABS } from './journeyListOptions.js'

/*
  R-3 상단 탭 (계획 중 / 진행 중 / 종료) + 개수
  탭 바꾸기는 R-3 안의 state예요(새 주소 없음). 한 번에 하나만 활성.
  counts가 null이면(불러오는 중·오류) 개수를 숨겨요.
*/
function JourneyStatusTabs({ activeTab, counts, onChange }) {
  return (
    <div className="r3-tabs" role="tablist" aria-label="여행 상태">
      {JOURNEY_TABS.map((tab) => {
        const active = tab.status === activeTab
        return (
          <button
            key={tab.status}
            type="button"
            role="tab"
            id={`r3-tab-${tab.status}`}
            aria-selected={active}
            aria-controls="r3-panel"
            className={`r3-tab${active ? ' is-active' : ''}`}
            onClick={() => onChange(tab.status)}
          >
            {tab.label}
            {counts && <span className="r3-tab-count"> ({counts[tab.status]})</span>}
          </button>
        )
      })}
    </div>
  )
}

export default JourneyStatusTabs
