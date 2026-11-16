import './Chip.css'

function Chip({ children, selected = false, onClick }) {
  return (
    <button
      type="button"
      className={`common-chip ${selected ? 'selected' : ''}`}
      onClick={onClick}
    >
      {selected && '✓ '}
      {children}
    </button>
  )
}

export default Chip