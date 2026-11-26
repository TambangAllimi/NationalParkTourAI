import { useNavigate } from 'react-router'

import './TabBar.css'

/*
  C-002 하단 탭바
  - 홈 → D-1 (/home)
  - 내 여행 → R-3 (/journeys)
  - 내 정보 → R-4 (/profile, 취향 / AI 여행기 탭. 예전 R-5 역할은 R-4의 AI 여행기 탭)
  path가 null인 탭이 생기면 onUnavailable(tab)이 불려요(지금은 모든 탭에 path가 있어요).
  activeTab: 'home' | 'trip' | 'profile'
  TODO(디자인): 아이콘은 임시 글자예요(전역 디자인 TODO).
*/
const TABS = [
  { id: 'home', label: '홈', icon: '⌂', path: '/home' },
  { id: 'trip', label: '내 여행', icon: '▣', path: '/journeys' },
  { id: 'profile', label: '내 정보', icon: '○', path: '/profile' },
]

function TabBar({ activeTab = 'home', onUnavailable }) {
  const navigate = useNavigate()

  const handleClick = (tab) => {
    if (tab.id === activeTab) return
    if (tab.path) navigate(tab.path)
    else onUnavailable?.(tab)
  }

  return (
    <nav className="common-tabbar" aria-label="하단 메뉴">
      {TABS.map((tab) => (
        <button
          key={tab.id}
          type="button"
          className={`tab-item ${activeTab === tab.id ? 'active' : ''}`}
          aria-current={activeTab === tab.id ? 'page' : undefined}
          onClick={() => handleClick(tab)}
        >
          <span className="tab-icon" aria-hidden="true">
            {tab.icon}
          </span>
          <span>{tab.label}</span>
        </button>
      ))}
    </nav>
  )
}

export default TabBar
