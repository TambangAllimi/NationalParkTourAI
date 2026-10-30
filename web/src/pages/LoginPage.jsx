import { useState } from 'react'
import { useNavigate } from 'react-router'

import Button from '../components/common/Button.jsx'
import Input from '../components/common/Input.jsx'

import './LoginPage.css'

/*
  S-001 로그인 (중간발표 · 개발 테스트용 임시 로그인)

  - Figma에 S-001 화면이 없어서 D-1과 같은 디자인 언어(아이보리 배경, 초록 버튼, tokens.css)로 만들었어요.
  - 아직 실제 로그인 API(/api/v1/auth/login)는 부르지 않아요. 로그인 버튼은 지금처럼 D-1 홈(/home)으로만 가요.
  - 서버 인증은 기존대로 API 요청 때 게스트 토큰(ensureGuestSession)을 써요. 이 화면은 그 구조를 건드리지 않아요.
  - Header · TabBar는 쓰지 않아요.
*/

// TODO(실제 서비스 전 제거): 개발/테스트 편의를 위한 기본 아이디·비밀번호예요. 정식 로그인 연동 때 빈 값('')으로 바꿔요.
const TEST_LOGIN_ID = 'test'
// 비밀번호는 Chrome 유출 비밀번호 경고가 뜨지 않도록 흔하지 않은 값을 써요.
const TEST_PASSWORD = 'NpJourneyDev_2026!Local'

// 공통 반달이 아이콘 (D-1·D-1a·B-1과 같은 파일, public/images/characters/bandali/). 파일이 없으면 연한 초록 원만 보여요.
const BANDALI_IMAGE = '/images/characters/bandali/icon.png'

function LoginPage() {
  const navigate = useNavigate()
  const [loginId, setLoginId] = useState(TEST_LOGIN_ID)
  const [password, setPassword] = useState(TEST_PASSWORD)
  const [imageFailed, setImageFailed] = useState(false)

  const canSubmit = loginId.trim() !== '' && password !== ''

  // form으로 감싸서 비밀번호 입력 중 Enter로도 로그인돼요.
  const handleSubmit = (event) => {
    event.preventDefault()
    if (!canSubmit) return
    // TODO: 정식 로그인 연동 시 여기서 /api/v1/auth/login을 호출해요. 지금은 이동만 해요.
    navigate('/home')
  }

  return (
    <div className="s1-page">
      <main className="s1-content">
        <div className="s1-brand">
          <div className="s1-avatar">
            {!imageFailed && <img src={BANDALI_IMAGE} alt="반달이" onError={() => setImageFailed(true)} />}
          </div>
          <h1 className="s1-title">탐방알리미</h1>
          <p className="s1-subtitle">나에게 맞는 국립공원 여행을 시작해보세요.</p>
        </div>

        <form className="s1-form" onSubmit={handleSubmit}>
          <label className="s1-field">
            <span className="s1-label">아이디</span>
            <Input
              value={loginId}
              placeholder="아이디를 입력해 주세요"
              autoComplete="off"
              onChange={(event) => setLoginId(event.target.value)}
            />
          </label>
          <label className="s1-field">
            <span className="s1-label">비밀번호</span>
            <Input
              type="password"
              value={password}
              placeholder="비밀번호를 입력해 주세요"
              autoComplete="new-password"
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>

          <div className="s1-submit">
            <Button disabled={!canSubmit}>로그인</Button>
          </div>
        </form>

        <p className="s1-notice">테스트 환경용 임시 로그인</p>
      </main>
    </div>
  )
}

export default LoginPage
