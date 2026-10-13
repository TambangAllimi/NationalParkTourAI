import './Header.css'

function Header({ title, onBack }) {
  return (
    <header className="common-header">
      <button
        type="button"
        className="common-header-back"
        onClick={onBack}
        aria-label="뒤로가기"
      >
        ←
      </button>

      <span className="common-header-title">
        {title}
      </span>
    </header>
  )
}

export default Header