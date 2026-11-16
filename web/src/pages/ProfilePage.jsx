import { useCallback, useState } from 'react'
import { useLocation, useNavigate } from 'react-router'

import { clearAuth } from '../api/apiClient.js'
import Header from '../components/common/Header.jsx'
import TabBar from '../components/common/TabBar.jsx'
import TempNotice from './journey/TempNotice.jsx'
import { cardDestination } from './journey-list/journeyListHelpers.js'
import PreferencesPanel from './profile/PreferencesPanel.jsx'
import ProfileAccountBar from './profile/ProfileAccountBar.jsx'
import ProfileTabs from './profile/ProfileTabs.jsx'
import SavedStoriesPanel from './profile/SavedStoriesPanel.jsx'
import { normalizeProfileTab } from './profile/profileHelpers.js'

import './JourneyPage.css'
import './JourneyListPage.css'
import './ProfilePage.css'

/*
  R-4 내 여행 프로필 (Figma 4015:822 취향 / 4015:915 AI 여행기 / 4015:982 여행기 없음)
  주소: /profile   (하단 탭 '내 정보'의 목적지)

  - 화면 안 탭 2개: 취향(기본) / AI 여행기. 탭은 R-4 안의 state예요.
    처음 탭: 이전 화면이 넘긴 state.tab → ?tab=stories → 마지막으로 본 탭 → 취향
  - 예전 R-5(저장된 AI 여행기)는 별도 화면 대신 'AI 여행기' 탭으로 합쳤어요.
    현재 프론트/Figma 구조를 우선한 통합안이며 최종 IA는 팀 확인 대상이에요.
  - 취향 탭은 다른 탭에 가 있어도 그대로 살아 있어요(고르는 중인 값 유지). AI 여행기 탭은 열 때마다 다시 불러와요.

  주소 뒤 임시 확인용(화면 노출 없음): ?profile=ERROR|EMPTY, ?profileSave=ERROR, ?profileStories=ERROR|EMPTY
*/
// 마지막으로 본 탭 (브라우저 실행 중에만). R-2에서 뒤로 돌아와도 AI 여행기 탭이 보여요.
let lastTab = null

function ProfilePage() {
  const navigate = useNavigate()
  const location = useLocation()
  const searchParams = new URLSearchParams(location.search)

  const [activeTab, setActiveTab] = useState(() =>
    normalizeProfileTab(location.state?.tab ?? searchParams.get('tab') ?? lastTab),
  )
  const [notice, setNotice] = useState('')

  const handleTabChange = (tab) => {
    lastTab = tab
    setActiveTab(tab)
  }

  // 마친 여행 → R-3 카드와 같은 목적지 (여행기 있음 → R-2 읽기, 없음 → R-1 기록)
  const openJourney = (journey) => {
    const { path, state } = cardDestination(journey)
    navigate(path, { state: { ...state, from: 'PROFILE' } })
  }

  // 저장한 여행기 → R-2 읽기 모드 (새로 만들지 않아요)
  const openStory = (story) => {
    navigate(`/journey/${story.journeyId}/story`, { state: { viewMode: 'READ_ONLY', from: 'PROFILE' } })
  }

  const closeNotice = useCallback(() => setNotice(''), [])

  // 게스트·로그인 안 함 → 로그인 화면 (게스트 토큰은 남겨서 가입 때 기록을 이어받아요)
  const goLogin = () => navigate('/login')

  // 회원 → 저장된 토큰·userId를 지우고 로그인 화면으로 (뒤로가기로 R-4에 돌아오지 않게 replace)
  const logout = () => {
    clearAuth()
    navigate('/login', { replace: true })
  }

  return (
    <div className="b1-page r3-page r4-page">
      <Header variant="brand" title="국립공원 Journey" subtitle="내 정보" />
      <ProfileAccountBar onLogin={goLogin} onLogout={logout} />
      <ProfileTabs activeTab={activeTab} onChange={handleTabChange} />

      <main className="r4-content">
        <PreferencesPanel
          hidden={activeTab !== 'prefs'}
          loadScenario={searchParams.get('profile')}
          saveScenario={searchParams.get('profileSave')}
          onNotice={setNotice}
          onOpenJourney={openJourney}
        />
        {activeTab === 'stories' && (
          <SavedStoriesPanel
            scenario={searchParams.get('profileStories')}
            onOpenStory={openStory}
            onGoJourneys={() => navigate('/journeys', { state: { tab: 'COMPLETED' } })}
          />
        )}
      </main>

      <div className="r3-tabbar">
        <TabBar activeTab="profile" />
      </div>
      <TempNotice message={notice} onClose={closeNotice} />
    </div>
  )
}

export default ProfilePage
