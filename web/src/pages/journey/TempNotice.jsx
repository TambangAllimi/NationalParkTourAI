import { useEffect } from 'react'

/*
  아직 없는 기능을 눌렀을 때 잠깐 보여주는 안내 (임시)
  TODO: 화면·API가 생기면 이 안내 대신 실제 이동/저장으로 바꿔요.
*/
function TempNotice({ message, onClose }) {
  useEffect(() => {
    if (!message) return undefined
    const timer = setTimeout(onClose, 2500)
    return () => clearTimeout(timer)
  }, [message, onClose])

  if (!message) return null

  return (
    <p className="b1-notice" role="status">
      {message}
    </p>
  )
}

export default TempNotice
