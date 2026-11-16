import KkomiGuide from './KkomiGuide.jsx'
import { REASON_COPY } from './reasonCopy.js'

/*
  '이 장소를 추천한 이유' 카드
  위: [제목 + 추천 요약 | 꼬미]  →  아래(카드 전체 너비): 상세 이유 리스트 + 조건 태그
  상세 리스트를 꼬미 옆 좁은 칸에 넣으면 390px에서 너무 길어져서 아래로 내렸어요.

  props: reason (getItemReason 응답)
*/
function ReasonCard({ reason }) {
  const { recommendReason, reasonStatus, details, tags } = reason

  let summary = recommendReason
  // 비어 있을 때: 생성 중(PENDING)이면 준비 중, 끝났는데(DONE·FAILED) 비어 있으면 기존 실패 안내
  if (!summary) summary = reasonStatus === 'PENDING' ? REASON_COPY.pending : REASON_COPY.failed

  return (
    <section className="m5-card m5-reason" aria-labelledby="m5-reason-title">
      <div className="m5-reason-top">
        <div className="m5-reason-text">
          <h2 id="m5-reason-title" className="m5-card-title">
            {REASON_COPY.reasonTitle}
          </h2>
          <p className={`m5-reason-summary${recommendReason ? '' : ' is-empty'}`}>{summary}</p>
        </div>
        <KkomiGuide />
      </div>

      {details.length > 0 && (
        <div className="m5-reason-details">
          <h3 className="m5-sub-title">{REASON_COPY.detailTitle}</h3>
          <ul className="m5-detail-list">
            {details.map((text) => (
              <li key={text}>{text}</li>
            ))}
          </ul>
        </div>
      )}

      {tags.length > 0 && (
        <ul className="m5-tags" aria-label="추천에 쓰인 조건">
          {tags.map((tag) => (
            <li key={tag.label} className="m5-tag">
              <span aria-hidden="true">{tag.icon}</span>
              {tag.label}
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

export default ReasonCard
