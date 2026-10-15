import { Navigate, Route, Routes } from 'react-router'

import LoginPage from './pages/LoginPage.jsx'
import HomePage from './pages/HomePage.jsx'
import ThemeDetailPage from './pages/ThemeDetailPage.jsx'
import DiscoverPage from './pages/DiscoverPage.jsx'
import RefinePage from './pages/RefinePage.jsx'
import JourneyPage from './pages/JourneyPage.jsx'
import LocalContentPage from './pages/LocalContentPage.jsx'
import JourneyProgressPage from './pages/JourneyProgressPage.jsx'
import JourneyEditPage from './pages/JourneyEditPage.jsx'
import ItemReasonPage from './pages/ItemReasonPage.jsx'

function App() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/login" replace />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/home" element={<HomePage />} />
      <Route path="/themes/:themeId" element={<ThemeDetailPage />} />
      <Route path="/discover" element={<DiscoverPage />} />
      <Route path="/discover/refine" element={<RefinePage />} />
      <Route path="/journey" element={<JourneyPage />} />
      <Route path="/journey/nearby" element={<LocalContentPage />} />
      <Route path="/journey/progress" element={<JourneyProgressPage />} />
      <Route path="/journey/edit" element={<JourneyEditPage />} />
      {/* M-5 추천 이유·정보 출처 (API GET /api/v1/journeys/{journeyId}/items/{itemId}/reason 과 같은 모양) */}
      <Route path="/journey/:journeyId/items/:itemId/reason" element={<ItemReasonPage />} />
    </Routes>
  )
}

export default App