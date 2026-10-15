import { useEffect, useState } from 'react'

import Badge from '../../components/common/Badge.jsx'
import Button from '../../components/common/Button.jsx'
import { previewAddToJourney, addToJourney } from '../../api/localContentApi.js'
import { CATEGORY_META } from '../journey/journeyOptions.js'
import ContentImage from './ContentImage.jsx'
import AddImpact from './AddImpact.jsx'
import { formatHours } from './localContentOptions.js'

/*
  B-3 지역 콘텐츠 상세 바텀시트 (Figma node 11:1129)
  별도 주소(route) 없이 B-2 화면 위에 열려요.

  props
  - content: B-2에서 고른 콘텐츠 (LocalPoiResponseDto)
  - journeyId: 추가할 Journey
  - isAdded: 이미 추가한 콘텐츠인지 (B-2가 기억)
  - onClose(): 닫기 (배경 누르기 · ✕ 버튼 · Esc)
  - onAdded(poiId): 추가 성공을 B-2에 알려요
  - onBackToJourney(): B-1 일정표로 돌아가기
  - onNotice(message): 아직 없는 기능 안내

  이 시트 안의 상태(미리보기 · 추가 진행)는 B-2 목록 상태와 섞이지 않게 여기서만 들고 있어요.
  B-2가 key={content.poiId}로 그려서, 다른 콘텐츠를 열면 상태가 새로 시작돼요.
*/
function LocalContentSheet({ content, journeyId, isAdded, onClose, onAdded, onBackToJourney, onNotice }) {
  const [preview, setPreview] = useState(null)
  const [addStatus, setAddStatus] = useState(isAdded ? 'added' : 'idle') // idle | adding | added

  // 열릴 때 '추가하면 몇 분 늘어나는지' 미리보기를 불러요. (TODO: EDT-01 실제 API)
  useEffect(() => {
    let ignore = false
    previewAddToJourney({ journeyId, poiId: content.poiId })
      .then((data) => {
        if (!ignore) setPreview(data)
      })
      .catch(() => {
        if (!ignore) setPreview(null)
      })
    return () => {
      ignore = true
    }
  }, [journeyId, content.poiId])

  // Esc 키로 닫기 + 시트가 열린 동안 뒤 화면 스크롤 막기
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

  const handleAdd = async () => {
    if (addStatus === 'adding') return

    if (preview?.overAvailableTime) {
      // TODO: EDT-01 응답 alternatives(대체 후보)를 보여주고 고르게 하기 (M-2와 연결)
      onNotice('대체 후보 고르기는 준비 중이에요.')
      return
    }

    setAddStatus('adding')
    try {
      // TODO: EDT-02 실제 API. 지금은 서버를 바꾸지 않고 성공만 돌려줘요.
      await addToJourney({ journeyId, poiId: content.poiId })
      setAddStatus('added')
      onAdded(content.poiId)
    } catch {
      setAddStatus('idle')
      onNotice('추가하지 못했어요. 다시 시도해 주세요.')
    }
  }

  const categoryLabel = CATEGORY_META[content.category]?.label
  const hours = formatHours(content)

  return (
    <div className="b3-layer">
      {/* 배경(dim)을 누르면 닫혀요 */}
      <div className="b3-scrim" onClick={onClose} aria-hidden="true" />

      <section className="b3-sheet" role="dialog" aria-modal="true" aria-labelledby="b3-title">
        <div className="b3-handle-row">
          <span className="b3-handle" aria-hidden="true" />
          <button type="button" className="b3-close" onClick={onClose} aria-label="닫기">
            ✕
          </button>
        </div>

        {/* 내용이 길면 이 부분만 스크롤돼요 */}
        <div className="b3-body">
          <ContentImage imageUrl={content.imageUrl} category={content.category} className="b3-image" />

          <div className="b3-title-row">
            <h2 id="b3-title" className="b3-title">{content.name}</h2>
            {categoryLabel && <Badge className="lc-category-badge">{categoryLabel}</Badge>}
          </div>

          {content.description && <p className="b3-description">{content.description}</p>}

          <ul className="b3-info">
            {hours && (
              <li>
                <span aria-hidden="true">🕐</span>
                {hours}
              </li>
            )}
            {content.address && (
              <li>
                <span aria-hidden="true">📍</span>
                {content.address}
              </li>
            )}
          </ul>

          {addStatus === 'added' ? (
            <div className="b3-added" role="status">
              <strong>Journey에 추가했어요.</strong>
              <span>지금은 화면 확인용이라 실제 일정표에는 아직 반영되지 않아요.</span>
            </div>
          ) : (
            <AddImpact preview={preview} isLoading={!preview} />
          )}
        </div>

        {/* 하단 버튼은 스크롤 영역 밖이라 항상 보여요 */}
        <div className="b3-footer">
          {addStatus === 'added' ? (
            <>
              <Button onClick={onBackToJourney}>일정표로 돌아가기</Button>
              <Button variant="secondary" onClick={onClose}>
                계속 둘러보기
              </Button>
            </>
          ) : (
            <Button onClick={handleAdd}>
              {addStatus === 'adding'
                ? '추가하는 중이에요…'
                : preview?.overAvailableTime
                  ? '대체 후보 보기'
                  : '이 곳을 Journey에 추가할까요?'}
            </Button>
          )}
        </div>
      </section>
    </div>
  )
}

export default LocalContentSheet
