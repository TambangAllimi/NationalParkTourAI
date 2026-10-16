import { PROFILE_TABS } from './profileOptions.js'

/*
  R-4 화면 안 탭 (취향 / AI 여행기)
  R-3 상단 탭과 같은 모양(.r3-tab)을 같이 써요. 탭 바꾸기는 R-4 안의 state예요.
*/
function ProfileTabs({ activeTab, onChange }) {
  return (
    <div className="r3-tabs" role="tablist" aria-label="내 정보">
      {PROFILE_TABS.map((tab) => {
        const active = tab.id === activeTab
        return (
          <button
            key={tab.id}
            type="button"
            role="tab"
            id={`r4-tab-${tab.id}`}
            aria-selected={active}
            aria-controls={`r4-panel-${tab.id}`}
            className={`r3-tab${active ? ' is-active' : ''}`}
            onClick={() => onChange(tab.id)}
          >
            {tab.label}
          </button>
        )
      })}
    </div>
  )
}

export default ProfileTabs
