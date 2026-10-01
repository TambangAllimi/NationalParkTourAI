import './Input.css'

function Input({
  value,
  placeholder,
  onChange,
  type = 'text',
}) {
  return (
    <input
      className="common-input"
      type={type}
      value={value}
      placeholder={placeholder}
      onChange={onChange}
    />
  )
}

export default Input