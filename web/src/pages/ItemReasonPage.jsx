import { useEffect, useState } from 'react'
import { useNavigate, useParams } from 'react-router'

import Header from '../components/common/Header.jsx'
import { getItemReason } from '../api/journeyReasonApi.js'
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
*/
function ItemReasonPage() {
  const navigate = useNavigate()
  const { journeyId, itemId } = useParams()
  const requestKey = `${journeyId}/${itemId}`

  const [result, setResult] = useState({ key: null, reason: null, error: null })
  const [retry, setRetry] = useState(0)

  useEffect(() => {
    let ignore = false

    getItemReason(journeyId, itemId)
      .then((reason) => {
        if (!ignore) setResult({ key: requestKey, reason, error: null })
      })
      .catch((error) => {
        if (!ignore) setResult({ key: requestKey, reason: null, error })
      })

    // TODO: reasonStatus가 PENDING이면 B-1처럼 추천 이유가 채워질 때까지 다시 불러요(폴링).
    return () => {
      ignore = true
    }
  }, [journeyId, itemId, requestKey, retry])

  const isLoading = result.key !== requestKey
  const { reason, error } = result

  const handleRetry = () => {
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
            <p>추천 근거를 불러오지 못했어요.</p>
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
            <SourceCard source={reason.source} sources={reason.sources} />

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
