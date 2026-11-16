import './Header.css'

/*
  기본(variant 생략): ← 뒤로가기 + 제목 (D-3 등 하위 화면)
  variant="brand": 브랜드 마크 + 서비스명 + 현재 탭 이름 (홈·내 여행·내 정보 같은 탭 첫 화면)
*/
function Header({ title, onBack, variant, subtitle }) {
  if (variant === 'brand') {
    return (
      <header className="common-header">
        <div className="common-header-brand">
          <span className="common-header-brand-mark" aria-hidden="true">
            J
          </span>

          <div className="common-header-brand-text">
            <span className="common-header-brand-title">
              {title}
            </span>

            {subtitle && (
              <span className="common-header-brand-subtitle">
                {subtitle}
              </span>
            )}
          </div>
        </div>
      </header>
    )
  }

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
