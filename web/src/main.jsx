import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'

import './styles/tokens.css'
import './index.css'
import './styles/character-fonts.css'
import './textSize/textSizeStore.js'

import App from './App.jsx'

// VITE_USE_MSW=true 일 때만 MSW를 켜요. false(또는 값 없음)면 MSW를 전혀 시작하지 않아요.
// 값은 web/.env.development 에서 바꿔요. (api/apiClient.js USE_MOCK_API와 같은 값)
const useMsw = import.meta.env.DEV && import.meta.env.VITE_USE_MSW === 'true'


async function enableMocking() {
  if (!useMsw) {
    return
  }

  const { worker } = await import('./mocks/browser.js')

  return worker.start({
    onUnhandledRequest: 'bypass',
  })
}

enableMocking().then(() => {
  createRoot(document.getElementById('root')).render(
    <StrictMode>
      <BrowserRouter>
        <App />
      </BrowserRouter>
    </StrictMode>,
  )
}


)