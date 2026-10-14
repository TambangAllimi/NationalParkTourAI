import { Navigate, Route, Routes } from 'react-router'

import LoginPage from './pages/LoginPage.jsx'
import HomePage from './pages/HomePage.jsx'
import ThemeDetailPage from './pages/ThemeDetailPage.jsx'
import DiscoverPage from './pages/DiscoverPage.jsx'
import RefinePage from './pages/RefinePage.jsx'
import JourneyPage from './pages/JourneyPage.jsx'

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
    </Routes>
  )
}

export default App