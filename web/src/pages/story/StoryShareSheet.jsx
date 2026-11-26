import { useEffect } from 'react'

import '../manage/replan/ReplanRequestSheet.css'

/*
  R-2 공유 선택 바텀시트 ('공유'를 눌렀을 때만 열려요. 별도 주소 없음)
  공유 형식·공개 범위가 정해지지 않아서 실제 SNS 공유·공개 게시는 하지 않아요.
  저장했다고 자동으로 공개되지 않아요.
  - 링크 복사: mock → 준비 중 안내만 (실제 링크가 없어서 클립보드에 아무것도 넣지 않아요)
  - 이미지로 공유: 준비 중 (누를 수 없어요)
  TODO(팀 결정): 공유 형식(링크/이미지)·공개 범위 확정 후 연결
  닫기: 취소 · ✕ · 어두운 배경 · Esc  (시트 틀은 M-3/M-4 .m3-* 재사용)
*/
function StoryShareSheet({ onCopyLink, onClose }) {
  useEffect(() => {
    const handleKeyDown = (event) => {
      if (event.key === 'Escape') onClose()
    }
    const previousOverflow = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    window.addEventListener('keydown', handleKeyDown)
    return () => {
      document.body.style.overflow = previousOverflow
      window.removeEventListener('keydown', handleKeyDown)
    }
  }, [onClose])

  return (
    <div className="m3-layer">
      <div className="m3-scrim" onClick={onClose} aria-hidden="true" />
      <div className="m3-group r2-sheet-group">
        <section className="m3-sheet" role="dialog" aria-modal="true" aria-labelledby="r2-share-title">
          <div className="m3-handle-row">
            <span className="m3-handle" aria-hidden="true" />
            <button type="button" className="m3-close" onClick={onClose} aria-label="닫기">
              ✕
            </button>
          </div>

          <div className="m3-body">
            <h2 id="r2-share-title" className="m3-title">
              여행기 공유
            </h2>
            <p className="m3-description">공유 방식은 준비 중이에요. 고르기 전까지는 아무에게도 공개되지 않아요.</p>

            <div className="r2-share-options">
              <button type="button" className="r2-share-option" onClick={onCopyLink}>
                <span aria-hidden="true">🔗</span>
                <span className="r2-share-label">링크 복사</span>
                <span className="r2-share-sub">예시</span>
              </button>
              <button type="button" className="r2-share-option" disabled>
                <span aria-hidden="true">🖼️</span>
                <span className="r2-share-label">이미지로 공유</span>
                <span className="r2-share-sub">준비 중</span>
              </button>
            </div>
          </div>

          <div className="m3-footer">
            <div className="m3-actions">
              <button type="button" className="m3-secondary r2-share-cancel" onClick={onClose}>
                취소
              </button>
            </div>
          </div>
        </section>
      </div>
    </div>
  )
}

export default StoryShareSheet
