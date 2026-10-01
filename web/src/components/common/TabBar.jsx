import './TabBar.css'

function TabBar({ activeTab = 'home' }) {
  return (
    <nav className="common-tabbar">

      <div
        className={`tab-item ${activeTab === 'home' ? 'active' : ''}`}
      >
        <span className="tab-icon">⌂</span>
        <span>홈</span>
      </div>

      <div
        className={`tab-item ${activeTab === 'trip' ? 'active' : ''}`}
      >
        <span className="tab-icon">▣</span>
        <span>내 여행</span>
      </div>

      <div
        className={`tab-item ${activeTab === 'profile' ? 'active' : ''}`}
      >
        <span className="tab-icon">○</span>
        <span>내 정보</span>
      </div>

    </nav>
  )
}

export default TabBar