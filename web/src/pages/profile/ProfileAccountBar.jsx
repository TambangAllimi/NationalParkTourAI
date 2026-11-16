import { useEffect, useState } from 'react'

import { USE_MOCK_API } from '../../api/apiClient.js'
import { getMe, hasStoredSession } from '../../api/authApi.js'

/*
  R-4 상단 계정 줄 (취향·AI 여행기 탭 위, 두 탭에서 같이 보여요)

  - 회원: AUTH-03 /auth/me 결과가 guest:false 일 때만 '로그아웃'.
    토큰이 있다는 것만으로는 회원으로 보지 않아요(게스트도 토큰이 있어요).
  - 게스트 · 로그인 안 함 · me 확인 실패: '로그인'.
    게스트 토큰은 지우지 않고 /login 으로 가요. 거기서 회원가입하면
    기존 signupMember가 게스트 토큰을 붙여 보내서 지금까지의 여행 기록이 같은 계정으로 이어져요.
  - Mock 모드: 서버 계정이 없어서 항상 '로그인'(누르면 기존 mock 로그인 화면).
*/
const STATUS = { CHECKING: 'CHECKING', MEMBER: 'MEMBER', GUEST: 'GUEST', NONE: 'NONE' }

function ProfileAccountBar({ onLogin, onLogout }) {
  const [account, setAccount] = useState(() => ({
    status: !USE_MOCK_API && hasStoredSession() ? STATUS.CHECKING : STATUS.NONE,
    loginId: null,
  }))

  useEffect(() => {
    if (account.status !== STATUS.CHECKING) return undefined
    const controller = new AbortController()
    getMe({ signal: controller.signal })
      .then((me) => {
        if (controller.signal.aborted) return
        if (me && me.guest === false) setAccount({ status: STATUS.MEMBER, loginId: me.loginId ?? null })
        else setAccount({ status: me ? STATUS.GUEST : STATUS.NONE, loginId: null })
      })
      .catch(() => {
        // 확인을 못 하면 회원으로 단정하지 않고 '로그인'을 보여줘요
        if (!controller.signal.aborted) setAccount({ status: STATUS.NONE, loginId: null })
      })
    return () => controller.abort()
  }, [account.status])

  if (account.status === STATUS.CHECKING) {
    return (
      <div className="r4-account" aria-busy="true">
        <p className="r4-account-text">계정 정보를 확인하는 중이에요</p>
      </div>
    )
  }

  if (account.status === STATUS.MEMBER) {
    return (
      <div className="r4-account">
        <p className="r4-account-text">
          <strong className="r4-account-name">{account.loginId ? `${account.loginId}님` : '회원'}</strong>
          으로 로그인했어요
        </p>
        <button type="button" className="r4-account-button" onClick={onLogout}>
          로그아웃
        </button>
      </div>
    )
  }

  return (
    <div className="r4-account">
      <p className="r4-account-text">
        {account.status === STATUS.GUEST
          ? '게스트로 이용 중이에요. 가입하면 지금 기록을 이어서 쓸 수 있어요.'
          : '로그인하면 여행 기록을 계정에 남길 수 있어요.'}
      </p>
      <button type="button" className="r4-account-button is-primary" onClick={onLogin}>
        로그인
      </button>
    </div>
  )
}

export default ProfileAccountBar
