import { useEffect, useState } from 'react'

import { formatTime } from '../journey/journeyRoute.js'

import '../manage/replan/ReplanRequestSheet.css'

/*
  사진 연결 수정 바텀시트 (R-1 위에 열려요. 별도 주소 없음)
  선택지: 실제 방문 장소(완료한 장소)만 + '미연결로 두기'
  계획에만 있고 완료하지 않은 장소는 넣지 않아요.
  닫기: 취소 · ✕ · 어두운 배경 · Esc
  시트 틀은 M-3/M-4 시트 스타일(.m3-*)을 같이 써요.

  props
  - photo: 고친 사진 (resolvePhoto 결과)
  - visitedStops: 실제 방문 장소 목록
  - onSelect(journeyItemId | null) / onClose()
*/
const UNLINK = 'UNLINK'

function PhotoMatchSheet({ photo, visitedStops, onSelect, onClose }) {
  const [choice, setChoice] = useState(photo.linked ? photo.journeyItemId : UNLINK)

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
      <div className="m3-group r1-sheet-group">
        <section className="m3-sheet" role="dialog" aria-modal="true" aria-labelledby="r1-match-title">
          <div className="m3-handle-row">
            <span className="m3-handle" aria-hidden="true" />
            <button type="button" className="m3-close" onClick={onClose} aria-label="닫기">
              ✕
            </button>
          </div>

          <div className="m3-body">
            <h2 id="r1-match-title" className="m3-title">
              이 사진을 어디에 연결할까요?
            </h2>
            <p className="m3-description">실제로 방문한(완료한) 장소만 고를 수 있어요.</p>

            {visitedStops.length === 0 && (
              <p className="r1-empty">
                아직 완료한 장소가 없어요. 여행 진행 화면에서 완료 체크를 하면 연결할 수 있어요.
              </p>
            )}

            <div className="r1-match-options" role="radiogroup" aria-labelledby="r1-match-title">
              {visitedStops.map((stop) => (
                <label key={stop.key} className="r1-match-option">
                  <input
                    type="radio"
                    name="r1-match"
                    checked={choice === stop.item.itemId}
                    onChange={() => setChoice(stop.item.itemId)}
                  />
                  <span className="r1-match-time">{formatTime(stop.time)}</span>
                  <span className="r1-match-name">{stop.name}</span>
                </label>
              ))}
              <label className="r1-match-option is-unlink">
                <input
                  type="radio"
                  name="r1-match"
                  checked={choice === UNLINK}
                  onChange={() => setChoice(UNLINK)}
                />
                <span className="r1-match-name">미연결로 두기</span>
              </label>
            </div>
          </div>

          <div className="m3-footer">
            <div className="m3-actions">
              <button type="button" className="m3-secondary" onClick={onClose}>
                취소
              </button>
              <button
                type="button"
                className="m3-primary"
                onClick={() => onSelect(choice === UNLINK ? null : choice)}
              >
                연결하기
              </button>
            </div>
          </div>
        </section>
      </div>
    </div>
  )
}

export default PhotoMatchSheet
