import { useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router'

import Button from '../components/common/Button.jsx'
import Input from '../components/common/Input.jsx'
import TextSizeToggle from '../textSize/TextSizeToggle.jsx'
import { USE_MOCK_API, getErrorMessage } from '../api/apiClient.js'
import { GUEST_TOKEN_EXPIRED, getMe, hasStoredSession, loginMember, signupMember } from '../api/authApi.js'

import './LoginPage.css'

/*
  S-001 로그인 · 회원가입 (같은 /login 화면, ?mode=signup 이면 회원가입)

  - Figma에 S-001 화면이 없어서 D-1과 같은 디자인 언어(아이보리 배경, 초록 버튼, tokens.css)로 만들었어요.
  - 실제 모드(VITE_USE_MSW=false)
      로그인   AUTH-02 → saveAuth → AUTH-03(me)로 계정 확인 → /home
      회원가입 AUTH-01 (게스트 토큰이 있으면 붙여서 같은 userId를 회원으로 전환) → AUTH-03 → /home
      게스트 토큰 만료(401)면 자동으로 새 가입을 하지 않고 안내 + '새 회원으로 가입' 버튼을 보여줘요.
  - mock 모드: 서버를 부르지 않고 기존처럼 /home으로만 가요. 로그인 기본값(테스트용)도 mock에서만 채워요.
  - '게스트로 둘러보기': 로그인 없이 /home. 서버 API를 부를 때 ensureGuestSession()이 게스트 토큰을 만들어요.
  - Header · TabBar는 쓰지 않아요.
*/

// TODO(실제 서비스 전 제거): mock 모드 개발 편의를 위한 기본 아이디·비밀번호예요. 실제 모드에서는 빈 값이에요.
const TEST_LOGIN_ID = USE_MOCK_API ? 'test' : ''
// 비밀번호는 Chrome 유출 비밀번호 경고가 뜨지 않도록 흔하지 않은 값을 써요.
const TEST_PASSWORD = USE_MOCK_API ? 'NpJourneyDev_2026!Local' : ''

// 공통 반달이 아이콘 (D-1·D-1a·B-1과 같은 파일, public/images/characters/bandali/). 파일이 없으면 연한 초록 원만 보여요.
const BANDALI_IMAGE = '/images/characters/bandali/icon.png'

const MODE = { LOGIN: 'login', SIGNUP: 'signup' }

// 서버 검증 규칙(auth.signup.json)과 같아요. 서버도 다시 확인해요.
const LOGIN_ID_RULE = /^[A-Za-z0-9_]{4,20}$/
const PASSWORD_RULE = /^[\x21-\x7E]{8,64}$/

function validateSignup({ loginId, password, passwordConfirm }) {
  if (!LOGIN_ID_RULE.test(loginId)) return '아이디는 영문·숫자·밑줄(_)로 4~20자로 입력해 주세요.'
  if (!PASSWORD_RULE.test(password) || !/[A-Za-z]/.test(password) || !/[0-9]/.test(password)) {
    return '비밀번호는 공백 없이 8~64자로, 영문과 숫자를 각각 1자 이상 넣어 주세요.'
  }
  if (password !== passwordConfirm) return '비밀번호 확인이 일치하지 않아요.'
  return ''
}

function LoginPage() {
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const mode = searchParams.get('mode') === MODE.SIGNUP ? MODE.SIGNUP : MODE.LOGIN
  const isSignup = mode === MODE.SIGNUP

  const [loginId, setLoginId] = useState(TEST_LOGIN_ID)
  const [password, setPassword] = useState(TEST_PASSWORD)
  const [passwordConfirm, setPasswordConfirm] = useState('')
  const [imageFailed, setImageFailed] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState('')
  const [guestExpired, setGuestExpired] = useState(false)
  // 같은 순간 연타(Enter + 클릭 등)를 막아요. state는 다음 그리기 전까지 바뀌지 않아서 ref로 막아요.
  const submittingRef = useRef(false)

  // 회원가입 화면에서 지금 게스트로 쓰던 기록이 있는지 (있으면 같은 계정으로 전환돼요)
  const [hadSession] = useState(() => !USE_MOCK_API && hasStoredSession())

  const canSubmit =
    !submitting && loginId.trim() !== '' && password !== '' && (!isSignup || passwordConfirm !== '')

  const switchMode = (next) => {
    if (submittingRef.current) return
    setError('')
    setGuestExpired(false)
    setPassword(next === MODE.LOGIN ? TEST_PASSWORD : '')
    setPasswordConfirm('')
    setLoginId(next === MODE.LOGIN ? TEST_LOGIN_ID : '')
    setSearchParams(next === MODE.SIGNUP ? { mode: MODE.SIGNUP } : {})
  }

  // 성공 뒤 AUTH-03으로 방금 받은 토큰이 그 회원 계정인지 확인해요.
  // me 조회가 연결 문제로 실패하면 토큰은 저장됐으니 그대로 진행해요.
  const confirmAccount = async (account) => {
    if (USE_MOCK_API) return true
    try {
      const me = await getMe()
      return Boolean(me) && me.guest === false && me.userId === account.userId
    } catch {
      return true
    }
  }

  const run = async (request) => {
    if (submittingRef.current) return
    submittingRef.current = true
    setSubmitting(true)
    setError('')
    try {
      const account = await request()
      if (!(await confirmAccount(account))) {
        setError('계정을 확인하지 못했어요. 다시 로그인해 주세요.')
        return
      }
      navigate('/home', { replace: true })
    } catch (requestError) {
      if (requestError?.code === GUEST_TOKEN_EXPIRED) {
        setGuestExpired(true)
        setError(requestError.message)
      } else {
        setError(
          getErrorMessage(
            requestError,
            isSignup ? '회원가입을 하지 못했어요. 잠시 후 다시 시도해 주세요.' : '로그인하지 못했어요. 잠시 후 다시 시도해 주세요.',
          ),
        )
      }
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  // form으로 감싸서 비밀번호 입력 중 Enter로도 제출돼요.
  const handleSubmit = (event) => {
    event.preventDefault()
    if (!canSubmit) return
    const id = loginId.trim()
    if (isSignup) {
      const invalid = validateSignup({ loginId: id, password, passwordConfirm })
      if (invalid) {
        setError(invalid)
        return
      }
      setGuestExpired(false)
      run(() => signupMember({ loginId: id, password }))
    } else {
      run(() => loginMember({ loginId: id, password }))
    }
  }

  // 게스트 토큰 만료 안내를 본 사용자가 직접 고를 때만: 토큰 없이 새 회원으로 가입
  const handleFreshSignup = () => {
    if (!canSubmit) return
    run(() => signupMember({ loginId: loginId.trim(), password }, { withGuestToken: false }))
  }

  const goGuest = () => {
    if (submittingRef.current) return
    navigate('/home')
  }

  return (
    <div className="s1-page">
      {/* 다른 화면 헤더와 같은 오른쪽 위 자리에 글씨 크기 전환 버튼 */}
      <div className="s1-topbar">
        <TextSizeToggle />
      </div>
      <main className="s1-content">
        <div className="s1-brand">
          <div className="s1-avatar">
            {!imageFailed && <img src={BANDALI_IMAGE} alt="반달이" onError={() => setImageFailed(true)} />}
          </div>
          <h1 className="s1-title">탐방알리미</h1>
          <p className="s1-subtitle">나에게 맞는 국립공원 여행을 시작해보세요.</p>
        </div>

        <form className="s1-form" onSubmit={handleSubmit} noValidate>
          <h2 className="s1-form-title">{isSignup ? '회원가입' : '로그인'}</h2>
          {isSignup && (
            <p className="s1-help">
              {hadSession
                ? '지금 이 기기에서 이용하던 여행은 새 회원 계정으로 그대로 이어져요.'
                : '아이디와 비밀번호로 새 계정을 만들어요.'}
            </p>
          )}
          <label className="s1-field">
            <span className="s1-label">아이디</span>
            <Input
              value={loginId}
              placeholder={isSignup ? '영문·숫자·밑줄 4~20자' : '아이디를 입력해 주세요'}
              autoComplete="off"
              onChange={(event) => setLoginId(event.target.value)}
            />
          </label>
          <label className="s1-field">
            <span className="s1-label">비밀번호</span>
            <Input
              type="password"
              value={password}
              placeholder={isSignup ? '영문·숫자 포함 8자 이상' : '비밀번호를 입력해 주세요'}
              autoComplete="new-password"
              onChange={(event) => setPassword(event.target.value)}
            />
          </label>
          {isSignup && (
            <label className="s1-field">
              <span className="s1-label">비밀번호 확인</span>
              <Input
                type="password"
                value={passwordConfirm}
                placeholder="비밀번호를 한 번 더 입력해 주세요"
                autoComplete="new-password"
                onChange={(event) => setPasswordConfirm(event.target.value)}
              />
            </label>
          )}

          {error && (
            <p className="s1-error" role="alert">
              {error}
            </p>
          )}
          {isSignup && guestExpired && (
            <div className="s1-expired">
              <p className="s1-help">
                새 회원으로 가입할 수는 있지만, 게스트로 만든 여행은 새 계정으로 옮겨지지 않아요.
              </p>
              <button type="button" className="s1-link-button" onClick={handleFreshSignup} disabled={!canSubmit}>
                새 회원으로 가입
              </button>
            </div>
          )}

          <div className="s1-submit">
            <Button disabled={!canSubmit}>
              {submitting ? (isSignup ? '가입하는 중…' : '로그인하는 중…') : isSignup ? '가입하기' : '로그인'}
            </Button>
          </div>
        </form>

        <div className="s1-alt">
          {isSignup ? (
            <p className="s1-alt-row">
              이미 계정이 있나요?
              <button type="button" className="s1-link-button" onClick={() => switchMode(MODE.LOGIN)} disabled={submitting}>
                로그인
              </button>
            </p>
          ) : (
            <p className="s1-alt-row">
              처음이신가요?
              <button type="button" className="s1-link-button" onClick={() => switchMode(MODE.SIGNUP)} disabled={submitting}>
                회원가입
              </button>
            </p>
          )}
          <button type="button" className="s1-guest-button" onClick={goGuest} disabled={submitting}>
            로그인 없이 둘러보기
          </button>
        </div>

        {USE_MOCK_API && <p className="s1-notice">테스트 환경(Mock)용 로그인 · 서버를 부르지 않아요</p>}
      </main>
    </div>
  )
}

export default LoginPage
