import { useEffect, useRef, useState } from 'react'

import Badge from '../../components/common/Badge.jsx'
import Button from '../../components/common/Button.jsx'
import { USE_MOCK_API, getErrorMessage } from '../../api/apiClient.js'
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

  실제 모드(VITE_USE_MSW=false, B-2 실제 지도에서 열림)
  - 미리보기(EDT-01)가 성공해야 '일정에 적용하기'를 누를 수 있어요. 적용(EDT-02)은 미리보기와 같은 본문을 보내요.
  - 미리보기·적용 실패 메시지는 이 시트 안에 보여줘요. 적용 중에는 버튼을 막아요.
  - 가용시간을 넘는 경우에도 서버가 계산한 결과를 보여주고, 사용자가 확인한 뒤 적용할 수 있어요.
  mock 모드는 예전과 같아요.
*/
function LocalContentSheet({ content, journeyId, isAdded, onClose, onAdded, onBackToJourney, onNotice }) {
  const [preview, setPreview] = useState(null)
  const [previewError, setPreviewError] = useState('')
  const [applyError, setApplyError] = useState('')
  const [addStatus, setAddStatus] = useState(isAdded ? 'added' : 'idle') // idle | adding | added
  const addingRef = useRef(false) // 빠른 연속 클릭 막기 (state 반영 전에도 막혀요)

  // 열릴 때 '추가하면 시간이 얼마나 바뀌는지' 미리보기를 불러요. (실제 모드: EDT-01, 저장 안 함)
  useEffect(() => {
    let ignore = false
    previewAddToJourney({ journeyId, poiId: content.poiId })
      .then((data) => {
        if (!ignore) setPreview(data)
      })
      .catch((error) => {
        if (ignore) return
        setPreview(null)
        if (!USE_MOCK_API) setPreviewError(getErrorMessage(error, '추가 미리보기를 계산하지 못했어요.'))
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
    if (addingRef.current || addStatus !== 'idle') return
    if (!USE_MOCK_API && !preview) return // 미리보기가 성공해야 적용할 수 있어요

    if (USE_MOCK_API && preview?.overAvailableTime) {
      // TODO: EDT-01 응답 alternatives(대체 후보)를 보여주고 고르게 하기 (M-2와 연결)
      onNotice('대체 후보 고르기는 준비 중이에요.')
      return
    }

    addingRef.current = true
    setAddStatus('adding')
    setApplyError('')
    try {
      // 실제 모드: 미리보기와 같은 본문(preview.request)으로 EDT-02 적용. mock: 성공만 돌려줘요.
      await addToJourney({ journeyId, poiId: content.poiId, request: preview?.request })
      setAddStatus('added')
      onAdded(content.poiId)
    } catch (error) {
      setAddStatus('idle')
      if (USE_MOCK_API) onNotice('추가하지 못했어요. 다시 시도해 주세요.')
      else setApplyError(`${getErrorMessage(error, '일정에 추가하지 못했어요.')} 다시 시도해 주세요.`)
    } finally {
      addingRef.current = false
    }
  }

  let addLabel = '이 곳을 Journey에 추가할까요?'
  if (addStatus === 'adding') addLabel = '추가하는 중이에요…'
  else if (USE_MOCK_API) addLabel = preview?.overAvailableTime ? '대체 후보 보기' : addLabel
  else if (!preview) addLabel = previewError ? '미리보기를 확인할 수 없어요' : '미리보기를 계산하는 중이에요'
  else addLabel = preview.overAvailableTime ? '가용시간을 넘어도 일정에 적용하기' : '일정에 적용하기'
  const addDisabled = addStatus === 'adding' || (!USE_MOCK_API && !preview)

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
              <strong>{USE_MOCK_API ? 'Journey에 추가했어요.' : '일정에 추가했어요.'}</strong>
              <span>
                {USE_MOCK_API
                  ? '지금은 화면 확인용이라 실제 일정표에는 아직 반영되지 않아요.'
                  : '일정표로 돌아가면 저장된 일정을 다시 불러와요.'}
              </span>
            </div>
          ) : (
            <>
              <AddImpact preview={preview} isLoading={!preview && !previewError} />
              {previewError && <p className="b3-error" role="alert">{previewError}</p>}
              {applyError && <p className="b3-error" role="alert">{applyError}</p>}
            </>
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
            <Button onClick={handleAdd} disabled={addDisabled}>
              {addLabel}
            </Button>
          )}
        </div>
      </section>
    </div>
  )
}

export default LocalContentSheet
