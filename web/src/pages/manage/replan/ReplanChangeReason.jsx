import { requestSummary } from './replanCompare.js'

/*
  M-4 '변경 이유' 카드
  LLM 없이 만들어요.
  - 요청: M-3에서 고른 빠른 사유(칩) + 적은 글 그대로
  - 이렇게 바꿨어요: 변경안 응답의 reasonText (설계서: 서버 템플릿 문구. 지금은 mock 규칙 문구)

  props
  - request: 보낸 ReplanRequestDto { reasonCodes, reasonText }
  - proposalReason: 변경안 reasonText (줄바꿈 \n 으로 여러 줄)
  - interpretedCodes: (실제 모드) 칩 없이 글만 보냈을 때 서버가 해석한 사유 코드 (EDT-05 reasonCodes)
*/
function ReplanChangeReason({ request, proposalReason, interpretedCodes }) {
  const chips = requestSummary(request)
  const userText = request?.reasonText
  const interpreted = !chips ? requestSummary({ reasonCodes: interpretedCodes }) : ''

  return (
    <section className="m4-reason" aria-labelledby="m4-reason-title">
      <h3 id="m4-reason-title" className="m4-section-title">
        변경 이유
      </h3>
      {(chips || userText) && (
        <div className="m4-reason-request">
          <span className="m4-reason-label">요청</span>
          <div className="m4-reason-value">
            {chips && <span>{chips}</span>}
            {userText && <span className="m4-reason-quote">“{userText}”</span>}
            {interpreted && <span>→ 이렇게 이해했어요: {interpreted}</span>}
          </div>
        </div>
      )}
      {proposalReason && <p className="m4-reason-text">{proposalReason}</p>}
    </section>
  )
}

export default ReplanChangeReason
