import './Input.css'

function Input({
  value,
  placeholder,
  onChange,
  type = 'text',
  autoComplete, // 생략하면 기존과 같아요 (브라우저 기본 자동완성)
}) {
  return (
    <input
      className="common-input"
      type={type}
      value={value}
      placeholder={placeholder}
      onChange={onChange}
      autoComplete={autoComplete}
    />
  )
}

export default Input