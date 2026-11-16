import './Button.css'

/*
  variant 생략: 초록 채운 버튼 (기본)
  variant="secondary": 흰 배경 + 초록 테두리 버튼 (D-1a '다른 테마 보기' 등)
  disabled: 요청 중 중복 클릭 막기 (생략하면 기존과 같아요)
*/
function Button({ children, onClick, variant, disabled = false }) {
  const variantClass = variant === 'secondary' ? 'secondary' : ''

  return (
    <button className={`common-button ${variantClass}`} onClick={onClick} disabled={disabled}>
      {children}
    </button>
  )
}

export default Button
