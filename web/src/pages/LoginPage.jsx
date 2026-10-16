import { useNavigate } from 'react-router'

import Button from '../components/common/Button.jsx'

// S-001 로그인 (placeholder). 실제 인증은 아직 없고, 버튼을 누르면 D-1 홈으로 가요.
function LoginPage() {
  const navigate = useNavigate()

  return (
    <div>
      <h1>S-001 로그인</h1>

      <Button onClick={() => navigate('/home')}>로그인</Button>
    </div>
  )
}

export default LoginPage