import './Badge.css'

function Badge({ children, className = '' }) {
  return (
    <span className={`common-badge ${className}`}>
      {children}
    </span>
  )
}

export default Badge
