import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router'

import Header from '../components/common/Header.jsx'
import { getErrorMessage } from '../api/apiClient.js'
import { REASON_POLLING, getItemReason } from '../api/journeyReasonApi.js'
import { CategoryBadge } from './journey/PlaceBadges.jsx'
import ReasonCard from './reason/ReasonCard.jsx'
import SourceCard from './reason/SourceCard.jsx'
import { REASON_COPY } from './reason/reasonCopy.js'

import './JourneyPage.css'
import './ItemReasonPage.css'

/*
  M-5 추천 이유·정보 출처 (Figma M-5_추천근거상세 2027:177)
  주소: /journey/:journeyId/items/:itemId/reason
    B-1 장소 카드의 '추천 이유·정보출처 확인하기' 또는 출처 배지(공식정보/참고정보)를 누르면 와요.
    주소 모양을 API(GET /api/v1/journeys/{journeyId}/items/{itemId}/reason)와 맞춰 뒀어요.

  위 → 아래: 장소 카드 → 추천 이유(오른쪽 꼬미) → 정보 출처(원문 보기) → 설명 기준 안내
  데이터는 api/journeyReasonApi.js getItemReason() 하나로만 받아요.
    실제 모드: JRN-02 상세에서 같은 itemId 항목의 recommendReason · source · sourceUrl (상세 설명·태그 없음)

  reasonStatus가 PENDING이면 (실제 모드만, JRN-02 계약)
    - REASON_POLL_MS마다 상세를 다시 조회해요. 그동안 '추천 이유를 준비하고 있어요'가 보여요.
    - DONE · FAILED가 되거나 화면을 벗어나면 멈춰요.
    - REASON_POLL_LIMIT_MS가 지나도 PENDING이면 멈추고 FAILED와 같은 기본 안내를 보여줘요.
    - 다시 조회가 한 번 실패해도 보던 화면은 그대로 두고 다음 차례에 다시 시도해요.
*/
const REASON_POLL_MS = 2500
const REASON_POLL_LIMIT_MS = 60000
function ItemReasonPage() {
  const navigate = useNavigate()
  const { journeyId, itemId } = useParams()
  const requestKey = `${journeyId}/${itemId}`

  const [result, setResult] = useState({ key: null, reason: null, error: null })
  const [retry, setRetry] = useState(0)
  // PENDING 다시 조회를 시작한 시각 (60초 제한 계산용)
  const pendingSinceRef = useRef(null)

  useEffect(() => {
    let ignore = false

    getItemReason(journeyId, itemId)
      .then((reason) => {
        if (!ignore) setResult({ key: requestKey, reason, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ key: requestKey, reason: null, error })
      })

    return () => {
      ignore = true
    }
  }, [journeyId, itemId, requestKey, retry])

  // PENDING 동안 다시 조회 (result가 바뀔 때마다 다음 한 번을 예약해요)
  useEffect(() => {
    if (!REASON_POLLING || result.key !== requestKey || result.reason?.reasonStatus !== 'PENDING') {
      return undefined
    }
    if (pendingSinceRef.current == null) pendingSinceRef.current = Date.now()
    const startedAt = pendingSinceRef.current
    let ignore = false

    const timer = window.setTimeout(() => {
      if (Date.now() - startedAt >= REASON_POLL_LIMIT_MS) {
        // 너무 오래 걸리면 멈추고 FAILED와 같은 기본 안내로 보여줘요
        setResult((prev) => ({ ...prev, reason: { ...prev.reason, reasonStatus: 'TIMEOUT' } }))
        return
      }
      getItemReason(journeyId, itemId)
        .then((reason) => {
          if (!ignore) setResult({ key: requestKey, reason, error: null })
        })
        .catch(() => {
          // 보던 화면은 그대로, 다음 차례에 다시 시도
          if (!ignore) setResult((prev) => ({ ...prev, pollFailures: (prev.pollFailures ?? 0) + 1 }))
        })
    }, REASON_POLL_MS)

    return () => {
      ignore = true
      window.clearTimeout(timer)
    }
  }, [result, requestKey, journeyId, itemId])

  const isLoading = result.key !== requestKey
  const { reason, error } = result

  const handleRetry = () => {
    pendingSinceRef.current = null
    setResult({ key: null, reason: null, error: null })
    setRetry((count) => count + 1)
  }

  return (
    <div className="b1-page m5-page">
      <Header title={REASON_COPY.headerTitle} onBack={() => navigate(-1)} />

      <main className="b1-content m5-content">
        {isLoading && <p className="b1-status">추천 근거를 불러오는 중이에요.</p>}

        {!isLoading && error && (
          <div className="m5-error" role="alert">
            <p>
              {error.code === 'ITEM_NOT_FOUND'
                ? '이 일정에서 해당 장소를 찾지 못했어요. 일정이 바뀌었을 수 있어요.'
                : getErrorMessage(error, '추천 근거를 불러오지 못했어요.')}
            </p>
            <button type="button" className="m5-retry" onClick={handleRetry}>
              다시 시도
            </button>
          </div>
        )}

        {!isLoading && reason && (
          <>
            {/* 장소 카드 */}
            <section className="m5-card m5-place" aria-label="장소">
              <h1 className="m5-place-name">{reason.placeName}</h1>
              {reason.durationMin != null && <p className="m5-place-duration">체류 약 {reason.durationMin}분</p>}
              <div className="m5-place-badges">
                <CategoryBadge category={reason.category} />
              </div>
            </section>

            <ReasonCard reason={reason} />
            <SourceCard source={reason.source} sources={reason.sources} exampleLinks={reason.exampleLinks ?? true} />

            {/* 설명 기준 안내 */}
            <section className="m5-basis" aria-labelledby="m5-basis-title">
              <span className="m5-basis-icon" aria-hidden="true">
                i
              </span>
              <div>
                <h2 id="m5-basis-title" className="m5-basis-title">
                  {REASON_COPY.basisTitle}
                </h2>
                <p className="m5-basis-text">{REASON_COPY.basisText}</p>
              </div>
            </section>
          </>
        )}
      </main>
    </div>
  )
}

export default ItemReasonPage
