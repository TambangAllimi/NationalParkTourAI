import { useEffect, useState } from 'react'

import Button from '../../components/common/Button.jsx'
import { REPLACEMENT_CANDIDATES_ARE_MOCK, getReplacementCandidates } from '../../api/journeyEditApi.js'
import { CATEGORY_META } from '../journey/journeyOptions.js'

/*
  M-2 장소 바꾸기 바텀시트 (Figma node 26:1208)
  별도 주소(route) 없이 M-2 수정 화면 위에 열려요.
  모양은 B-3 바텀시트 스타일(.b3-*)만 빌려 쓰고, B-3 상태와는 섞지 않아요.

  props
  - item: 바꿀 수정본 항목 (지금 그 자리에 있는 장소)
  - journeyId, region: 후보 불러오기용
  - onSelect(candidate): 후보 선택 → 화면이 REPLACE operation을 쌓고 시트를 닫아요
  - onClose(): 취소 · 배경 누르기 · ✕ · Esc

  후보 목록 상태는 이 시트 안에서만 들고 있어요.
  화면이 key={item.itemId}로 그려서, 다른 카드를 열면 처음부터 다시 불러와요.

  후보 모양: mock은 summary · durationMin이 있고, 실제 EDT-03 응답에는 없어요.
  그래서 summary · 체류시간 · 카테고리 이름은 값이 있을 때만 보여줘요.
*/

// '같은 카테고리 · 음식 · 체류 약 60분' 줄. 없는 값은 빼요.
function candidateMeta(candidate, fallbackCategory) {
  const categoryLabel = CATEGORY_META[candidate.category ?? fallbackCategory]?.label
  const parts = ['같은 카테고리']
  if (categoryLabel) parts.push(categoryLabel)
  if (candidate.durationMin) parts.push(`체류 약 ${candidate.durationMin}분`)
  return parts.join(' · ')
}
function ReplacePlaceSheet({ item, journeyId, region, onSelect, onClose }) {
  const [candidates, setCandidates] = useState({ state: 'loading', list: [] })

  // EDT-03 GET /api/v1/journeys/{journeyId}/items/{itemId}/candidates (mock 모드는 임시 후보)
  useEffect(() => {
    let ignore = false
    getReplacementCandidates({
      journeyId,
      itemId: item.itemId,
      region,
      category: item.category,
      currentPlaceRefId: item.placeRefId,
    })
      .then((list) => {
        if (!ignore) setCandidates({ state: 'ready', list })
      })
      .catch(() => {
        if (!ignore) setCandidates({ state: 'error', list: [] })
      })
    return () => {
      ignore = true
    }
  }, [journeyId, region, item.itemId, item.category, item.placeRefId])

  // Esc 키로 닫기 + 시트가 열린 동안 뒤 화면 스크롤 막기 (B-3와 같은 방식)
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
    <div className="b3-layer m2-sheet-layer">
      <div className="b3-scrim" onClick={onClose} aria-hidden="true" />

      <section className="b3-sheet" role="dialog" aria-modal="true" aria-labelledby="m2-sheet-title">
        <div className="b3-handle-row">
          <span className="b3-handle" aria-hidden="true" />
          <button type="button" className="b3-close" onClick={onClose} aria-label="닫기">
            ✕
          </button>
        </div>

        <div className="b3-body">
          <div className="m2-sheet-head">
            <h2 id="m2-sheet-title" className="m2-sheet-title">장소 바꾸기</h2>
            <p className="m2-sheet-current">현재 · {item.placeName}</p>
          </div>

          {candidates.state === 'loading' && <p className="m2-sheet-status">후보를 찾는 중이에요.</p>}
          {candidates.state === 'error' && <p className="m2-sheet-status">후보를 불러오지 못했어요.</p>}
          {candidates.state === 'ready' && candidates.list.length === 0 && (
            <p className="m2-sheet-status">바꿀 수 있는 후보가 없어요.</p>
          )}

          {candidates.list.length > 0 && (
            <ul className="m2-candidates">
              {candidates.list.map((candidate) => (
                <li key={candidate.placeRefId} className="m2-candidate">
                  <div className="m2-candidate-text">
                    <strong className="m2-candidate-name">{candidate.placeName}</strong>
                    {candidate.summary && <span className="m2-candidate-summary">{candidate.summary}</span>}
                    <span className="m2-candidate-meta">{candidateMeta(candidate, item.category)}</span>
                  </div>
                  <button
                    type="button"
                    className="m2-candidate-select"
                    onClick={() => onSelect(candidate)}
                    aria-label={`${candidate.placeName} 선택`}
                  >
                    선택
                  </button>
                </li>
              ))}
            </ul>
          )}

          <p className="m2-sheet-help">선택한 후보가 기존 장소의 자리를 대체해요.</p>
          {REPLACEMENT_CANDIDATES_ARE_MOCK && (
            <p className="m2-sheet-help">화면 확인용 임시 후보예요. 실제 장소 정보가 아니에요.</p>
          )}
        </div>

        <div className="b3-footer">
          <Button variant="secondary" onClick={onClose}>
            취소
          </Button>
        </div>
      </section>
    </div>
  )
}

export default ReplacePlaceSheet
