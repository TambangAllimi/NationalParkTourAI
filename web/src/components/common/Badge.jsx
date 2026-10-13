import './Badge.css'

function Badge({ children }) {
  return (
    <span className="common-badge">
      {children}
    </span>
  )
}

export default Badge