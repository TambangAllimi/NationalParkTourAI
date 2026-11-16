import { Navigate, Route, Routes } from 'react-router'

import LoginPage from './pages/LoginPage.jsx'
import DiscoverPage from './pages/DiscoverPage.jsx'
import JourneyPage from './pages/JourneyPage.jsx'

function App() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/login" replace />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/discover" element={<DiscoverPage />} />
      <Route path="/journey" element={<JourneyPage />} />
    </Routes>
  )
}

export default App